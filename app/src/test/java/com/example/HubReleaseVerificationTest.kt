package com.example

import android.content.Context
import android.content.res.XmlResourceParser
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.HubDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HubReleaseVerificationTest {

    @Test
    fun `version metadata and app name are release ready`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Android-MCP-Hub--Runixlabs", context.getString(R.string.app_name))
        assertEquals("2.0", BuildConfig.VERSION_NAME)
        assertTrue(BuildConfig.VERSION_CODE >= 2)
    }

    @Test
    fun `network security config blocks external cleartext and allows only loopback`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser = context.resources.getXml(R.xml.network_security_config)
        var baseCleartext: String? = null
        val allowedDomains = mutableListOf<String>()
        var inCleartextDomain = false

        var event = parser.eventType
        while (event != XmlResourceParser.END_DOCUMENT) {
            when (event) {
                XmlResourceParser.START_TAG -> when (parser.name) {
                    "base-config" -> baseCleartext = parser.getAttributeValue(null, "cleartextTrafficPermitted")
                    "domain-config" -> inCleartextDomain = parser.getAttributeValue(null, "cleartextTrafficPermitted") == "true"
                    "domain" -> if (inCleartextDomain) {
                        val text = parser.nextText().trim()
                        if (text.isNotEmpty()) allowedDomains.add(text)
                    }
                }
                XmlResourceParser.END_TAG -> if (parser.name == "domain-config") inCleartextDomain = false
            }
            event = parser.next()
        }
        parser.close()

        assertEquals("false", baseCleartext)
        assertFalse(allowedDomains.isEmpty())
        val permittedLoopbacks = setOf("localhost", "127.0.0.1", "10.0.2.2", "10.0.3.2")
        assertTrue(
            "Unexpected cleartext domains: $allowedDomains",
            allowedDomains.all { it in permittedLoopbacks },
        )
    }

    @Test
    fun `backup rules exclude database sharedpref and datastore`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(R.xml.backup_rules, R.xml.data_extraction_rules).forEach { resId ->
            val parser = context.resources.getXml(resId)
            val excludedDomains = mutableSetOf<String>()
            var event = parser.eventType
            while (event != XmlResourceParser.END_DOCUMENT) {
                if (event == XmlResourceParser.START_TAG && parser.name == "exclude") {
                    parser.getAttributeValue(null, "domain")?.let { excludedDomains.add(it) }
                }
                event = parser.next()
            }
            parser.close()
            assertTrue("Expected database exclusion in $resId", "database" in excludedDomains)
            assertTrue("Expected sharedpref exclusion in $resId", "sharedpref" in excludedDomains)
            assertTrue("Expected datastore file exclusion in $resId", "file" in excludedDomains)
        }
    }

    @Test
    fun `room migration 5 to 6 preserves existing rows and adds new columns`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null) // in-memory SQLite
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE connection_memory (pluginId TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)",
                    )
                    db.execSQL(
                        "CREATE TABLE governance_actions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, actionType TEXT NOT NULL)",
                    )
                    db.execSQL("INSERT INTO connection_memory (pluginId, name) VALUES ('p1', 'Test Plugin')")
                    db.execSQL("INSERT INTO governance_actions (actionType) VALUES ('RESET_CIRCUIT')")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        HubDatabase.MIGRATION_5_6.migrate(db)

        db.query("SELECT pluginId, name, provenFixesCsv FROM connection_memory WHERE pluginId = 'p1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Test Plugin", c.getString(1))
            assertEquals("", c.getString(2))
        }
        db.query("SELECT actionType, outcomeStatus, outcomeNote FROM governance_actions").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("RESET_CIRCUIT", c.getString(0))
            assertEquals("", c.getString(1))
            assertEquals("", c.getString(2))
        }
        helper.close()
    }
}
