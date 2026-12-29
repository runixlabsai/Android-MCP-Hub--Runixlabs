package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.HubWorkspace
import com.example.security.PluginSecurityManager
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.hubDataStore by preferencesDataStore(name = "mcp_hub_prefs")

data class HubSettings(
    val serverPort: Int = 3847,
    val autoStartServer: Boolean = true,
    val requireApprovalForEnrollment: Boolean = true,
    val bootstrapToken: String = "",
    val themePreference: ThemePreference = ThemePreference.DARK,
    val activeWorkspaceId: String = HubWorkspace.PERSONAL.id,
    val redactLogs: Boolean = true,
    val biometricLockEnabled: Boolean = false,
    val healthCheckIntervalMinutes: Long = 30L,
    val periodicHealthEnabled: Boolean = true,
    val sandboxGlobalMode: Boolean = false,
    val responseCacheEnabled: Boolean = true,
    val foregroundGatewayEnabled: Boolean = false,
    val logRetentionLimit: Int = 400,
    val aiAutonomousWatchdog: Boolean = false,
    val schemaValidationEnabled: Boolean = true,
    val ssrfShieldEnabled: Boolean = true,
    val hedgedFailoverEnabled: Boolean = true,
)

class HubPreferences(private val context: Context) {
    private object Keys {
        val SERVER_PORT = intPreferencesKey("server_port")
        val AUTO_START = booleanPreferencesKey("auto_start_server")
        val REQUIRE_APPROVAL = booleanPreferencesKey("require_approval_enrollment")
        val BOOTSTRAP_TOKEN = stringPreferencesKey("bootstrap_token")
        val THEME_PREF = stringPreferencesKey("theme_preference")
        val ACTIVE_WORKSPACE = stringPreferencesKey("active_workspace_id")
        val REDACT_LOGS = booleanPreferencesKey("redact_logs")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val HEALTH_INTERVAL = intPreferencesKey("health_interval_min")
        val PERIODIC_HEALTH = booleanPreferencesKey("periodic_health_enabled")
        val SANDBOX_GLOBAL = booleanPreferencesKey("sandbox_global_mode")
        val RESPONSE_CACHE = booleanPreferencesKey("response_cache_enabled")
        val FOREGROUND_GATEWAY = booleanPreferencesKey("foreground_gateway_enabled")
        val LOG_RETENTION = intPreferencesKey("log_retention_limit")
        val AI_WATCHDOG = booleanPreferencesKey("ai_autonomous_watchdog")
        val SCHEMA_VALIDATION = booleanPreferencesKey("schema_validation_enabled")
        val SSRF_SHIELD = booleanPreferencesKey("ssrf_shield_enabled")
        val HEDGED_FAILOVER = booleanPreferencesKey("hedged_failover_enabled")
    }

    val settingsFlow: Flow<HubSettings> = context.hubDataStore.data.map { prefs ->
        HubSettings(
            serverPort = prefs[Keys.SERVER_PORT] ?: 3847,
            autoStartServer = prefs[Keys.AUTO_START] ?: true,
            requireApprovalForEnrollment = prefs[Keys.REQUIRE_APPROVAL] ?: true,
            bootstrapToken = prefs[Keys.BOOTSTRAP_TOKEN] ?: "",
            themePreference = runCatching {
                ThemePreference.valueOf(prefs[Keys.THEME_PREF] ?: ThemePreference.DARK.name)
            }.getOrDefault(ThemePreference.DARK),
            activeWorkspaceId = prefs[Keys.ACTIVE_WORKSPACE] ?: HubWorkspace.PERSONAL.id,
            redactLogs = prefs[Keys.REDACT_LOGS] ?: true,
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            healthCheckIntervalMinutes = (prefs[Keys.HEALTH_INTERVAL] ?: 30).toLong(),
            periodicHealthEnabled = prefs[Keys.PERIODIC_HEALTH] ?: true,
            sandboxGlobalMode = prefs[Keys.SANDBOX_GLOBAL] ?: false,
            responseCacheEnabled = prefs[Keys.RESPONSE_CACHE] ?: true,
            foregroundGatewayEnabled = prefs[Keys.FOREGROUND_GATEWAY] ?: false,
            logRetentionLimit = prefs[Keys.LOG_RETENTION] ?: 400,
            aiAutonomousWatchdog = prefs[Keys.AI_WATCHDOG] ?: false,
            schemaValidationEnabled = prefs[Keys.SCHEMA_VALIDATION] ?: true,
            ssrfShieldEnabled = prefs[Keys.SSRF_SHIELD] ?: true,
            hedgedFailoverEnabled = prefs[Keys.HEDGED_FAILOVER] ?: true,
        )
    }

    suspend fun ensureBootstrapToken(): String {
        val current = context.hubDataStore.data.first()[Keys.BOOTSTRAP_TOKEN]
        if (!current.isNullOrBlank()) return current
        val fresh = PluginSecurityManager.generateBootstrapToken()
        context.hubDataStore.edit { it[Keys.BOOTSTRAP_TOKEN] = fresh }
        return fresh
    }

    suspend fun rotateBootstrapToken(): String {
        val fresh = PluginSecurityManager.generateBootstrapToken()
        context.hubDataStore.edit { it[Keys.BOOTSTRAP_TOKEN] = fresh }
        return fresh
    }

    suspend fun setServerPort(port: Int) {
        context.hubDataStore.edit { it[Keys.SERVER_PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun setAutoStart(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.AUTO_START] = enabled }
    }

    suspend fun setRequireApproval(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.REQUIRE_APPROVAL] = enabled }
    }

    suspend fun setThemePreference(pref: ThemePreference) {
        context.hubDataStore.edit { it[Keys.THEME_PREF] = pref.name }
    }

    suspend fun setActiveWorkspace(workspaceId: String) {
        context.hubDataStore.edit { it[Keys.ACTIVE_WORKSPACE] = workspaceId }
    }

    suspend fun setRedactLogs(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.REDACT_LOGS] = enabled }
    }

    suspend fun setBiometricLock(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setPeriodicHealth(enabled: Boolean, intervalMinutes: Long) {
        context.hubDataStore.edit {
            it[Keys.PERIODIC_HEALTH] = enabled
            it[Keys.HEALTH_INTERVAL] = intervalMinutes.coerceIn(15L, 360L).toInt()
        }
    }

    suspend fun setSandboxGlobalMode(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.SANDBOX_GLOBAL] = enabled }
    }

    suspend fun setResponseCacheEnabled(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.RESPONSE_CACHE] = enabled }
    }

    suspend fun setForegroundGatewayEnabled(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.FOREGROUND_GATEWAY] = enabled }
    }

    suspend fun setLogRetentionLimit(limit: Int) {
        context.hubDataStore.edit { it[Keys.LOG_RETENTION] = limit.coerceIn(100, 5000) }
    }

    suspend fun setAiAutonomousWatchdog(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.AI_WATCHDOG] = enabled }
    }

    suspend fun setSchemaValidationEnabled(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.SCHEMA_VALIDATION] = enabled }
    }

    suspend fun setSsrfShieldEnabled(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.SSRF_SHIELD] = enabled }
    }

    suspend fun setHedgedFailoverEnabled(enabled: Boolean) {
        context.hubDataStore.edit { it[Keys.HEDGED_FAILOVER] = enabled }
    }
}
