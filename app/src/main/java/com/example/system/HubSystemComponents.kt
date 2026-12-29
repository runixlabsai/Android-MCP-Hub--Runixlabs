package com.example.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.HubDatabase
import com.example.data.model.ConnectionStatus
import com.example.data.model.TrustStatus
import java.util.concurrent.TimeUnit

object HubNotificationHelper {
    const val CHANNEL_ID = "mcp_hub_health_alerts"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Android-MCP-Hub--Runixlabs Health & Security Alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Alerts for pending plugin approvals, circuit breakers, and offline nodes."
            }
            nm.createNotificationChannel(ch)
        }
    }

    fun postAlert(context: Context, id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return
            }
        }
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_hub)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(id, notif)
    }
}

class HubQuickSettingsTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "Android-MCP-Hub--Runixlabs"
            subtitle = "Tap to open"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

class HubStatusWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context, "Tap to inspect Hub", "READY", appWidgetIds, appWidgetManager)
    }

    companion object {
        fun pushUpdate(context: Context, statusText: String, badgeText: String) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, HubStatusWidget::class.java))
            if (ids.isNotEmpty()) {
                updateAllWidgets(context, statusText, badgeText, ids, mgr)
            }
        }

        private fun updateAllWidgets(
            context: Context,
            statusText: String,
            badgeText: String,
            ids: IntArray,
            mgr: AppWidgetManager,
        ) {
            val pi = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_hub_status).apply {
                    setTextViewText(R.id.widget_status, statusText)
                    setTextViewText(R.id.widget_badge, badgeText)
                    setOnClickPendingIntent(R.id.widget_root, pi)
                }
                mgr.updateAppWidget(id, views)
            }
        }
    }
}

class HubHealthWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val db = HubDatabase.getInstance(applicationContext)
        val plugins = db.pluginDao().getAllOnce()
        val pending = plugins.count { it.trustStatus == TrustStatus.PENDING_REVIEW.name }
        val errors = plugins.count { it.connectionStatus == ConnectionStatus.ERROR.name }
        val trusted = plugins.count { it.trustStatus == TrustStatus.TRUSTED.name }
        val powerSave = HubGatewayService.isPowerSaveMode(applicationContext)

        // Fire due scheduled route triggers (skip heavy dispatches during battery saver unless critical)
        val now = System.currentTimeMillis()
        val dueTriggers = db.scheduledTriggerDao().getAllOnce().filter { trigger ->
            trigger.enabled && (now - trigger.lastFiredMs >= trigger.intervalMinutes.coerceAtLeast(15) * 60_000L)
        }
        if (dueTriggers.isNotEmpty() && !powerSave) {
            dueTriggers.forEach { trigger ->
                db.scheduledTriggerDao().recordFire(trigger.id, now)
                HubNotificationHelper.postAlert(
                    applicationContext,
                    1100 + (trigger.id.hashCode() and 0xFF),
                    "Scheduled Trigger Fired",
                    "Rule '${trigger.ruleName}' triggered on ${trigger.intervalMinutes}m schedule.",
                )
            }
        }

        HubStatusWidget.pushUpdate(
            applicationContext,
            "$trusted trusted · $errors err · $pending pending",
            when {
                errors > 0 -> "WARN"
                powerSave -> "SAVE"
                else -> "LIVE"
            },
        )
        if (!powerSave) {
            if (pending > 0) {
                HubNotificationHelper.postAlert(
                    applicationContext,
                    1001,
                    "Android-MCP-Hub--Runixlabs Security Review",
                    "$pending plugin(s) are awaiting approval.",
                )
            } else if (errors > 0) {
                HubNotificationHelper.postAlert(
                    applicationContext,
                    1002,
                    "Android-MCP-Hub--Runixlabs Health Alert",
                    "$errors connected plugin(s) reported errors.",
                )
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "mcp_hub_periodic_health"

        fun schedule(context: Context, intervalMinutes: Long = 30L) {
            val safeInterval = intervalMinutes.coerceAtLeast(15L)
            val req = PeriodicWorkRequestBuilder<HubHealthWorker>(safeInterval, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
