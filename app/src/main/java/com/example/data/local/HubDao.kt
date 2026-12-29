package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PluginDao {
    @Query("SELECT * FROM plugins ORDER BY isBuiltIn DESC, CASE trustStatus WHEN 'PENDING_REVIEW' THEN 0 WHEN 'TRUSTED' THEN 1 WHEN 'QUARANTINED' THEN 2 ELSE 3 END, name ASC")
    fun observeAll(): Flow<List<PluginEntity>>

    @Query("SELECT * FROM plugins WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PluginEntity?

    @Query("SELECT * FROM plugins")
    suspend fun getAllOnce(): List<PluginEntity>

    @Query("SELECT * FROM plugins WHERE apiKeyHash = :hash LIMIT 1")
    suspend fun getByApiKeyHash(hash: String): PluginEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(plugin: PluginEntity)

    @Update
    suspend fun update(plugin: PluginEntity)

    @Query("DELETE FROM plugins WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteById(id: String)

    @Query("UPDATE plugins SET trustStatus = :status, approvedScopesCsv = :approvedScopes, connectionStatus = :connStatus WHERE id = :id")
    suspend fun updateTrust(id: String, status: String, approvedScopes: String, connStatus: String)

    @Query("UPDATE plugins SET apiKeyPrefix = :prefix, apiKeyHash = :hash, hmacSecret = :hmacSecret WHERE id = :id")
    suspend fun rotateCredentials(id: String, prefix: String, hash: String, hmacSecret: String)

    @Query("UPDATE plugins SET connectionStatus = :status, lastLatencyMs = :latencyMs, lastHeartbeatMs = :heartbeatMs, lastError = :error WHERE id = :id")
    suspend fun updateHealth(id: String, status: String, latencyMs: Long, heartbeatMs: Long, error: String)
}

@Dao
interface CapabilityDao {
    @Query("SELECT * FROM capabilities ORDER BY pluginId ASC, kind ASC, name ASC")
    fun observeAll(): Flow<List<CapabilityEntity>>

    @Query("SELECT * FROM capabilities WHERE pluginId = :pluginId ORDER BY kind ASC, name ASC")
    fun observeForPlugin(pluginId: String): Flow<List<CapabilityEntity>>

    @Query("SELECT * FROM capabilities WHERE pluginId = :pluginId")
    suspend fun getForPluginOnce(pluginId: String): List<CapabilityEntity>

    @Query("SELECT * FROM capabilities")
    suspend fun getAllOnce(): List<CapabilityEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CapabilityEntity>)

    @Query("DELETE FROM capabilities WHERE pluginId = :pluginId")
    suspend fun deleteForPlugin(pluginId: String)

    @Query("UPDATE capabilities SET invocationCount = invocationCount + 1, lastInvokedMs = :now WHERE pluginId = :pluginId AND name = :name")
    suspend fun recordInvocation(pluginId: String, name: String, now: Long)

    @Query("UPDATE capabilities SET hasBreakingChange = 0, breakingChangeSummary = '' WHERE id = :id")
    suspend fun clearBreakingFlag(id: Long)
}

@Dao
interface RoutingRuleDao {
    @Query("SELECT * FROM routing_rules ORDER BY enabled DESC, runCount DESC, name ASC")
    fun observeAll(): Flow<List<RoutingRuleEntity>>

    @Query("SELECT * FROM routing_rules WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RoutingRuleEntity?

    @Query("SELECT * FROM routing_rules")
    suspend fun getAllOnce(): List<RoutingRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: RoutingRuleEntity)

    @Query("UPDATE routing_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE routing_rules SET runCount = runCount + 1, lastRunStatus = :status, lastDurationMs = :durationMs, lastRunMs = :now WHERE id = :id")
    suspend fun recordRun(id: String, status: String, durationMs: Long, now: Long)

    @Query("DELETE FROM routing_rules WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TrafficLogDao {
    @Query("SELECT * FROM traffic_logs ORDER BY timestampMs DESC, id DESC LIMIT 300")
    fun observeRecent(): Flow<List<TrafficLogEntity>>

    @Insert
    suspend fun insert(log: TrafficLogEntity): Long

    @Insert
    suspend fun insertAll(logs: List<TrafficLogEntity>)

    @Query("SELECT * FROM traffic_logs WHERE method LIKE '%' || :query || '%' OR requestJson LIKE '%' || :query || '%' OR responseJson LIKE '%' || :query || '%' OR targetName LIKE '%' || :query || '%' ORDER BY timestampMs DESC LIMIT 100")
    suspend fun searchLogs(query: String): List<TrafficLogEntity>

    @Query("DELETE FROM traffic_logs")
    suspend fun clearAll()

    @Query("DELETE FROM traffic_logs WHERE id NOT IN (SELECT id FROM traffic_logs ORDER BY timestampMs DESC, id DESC LIMIT :keepCount)")
    suspend fun pruneTo(keepCount: Int)

    @Query("DELETE FROM traffic_logs WHERE id NOT IN (SELECT id FROM traffic_logs ORDER BY timestampMs DESC, id DESC LIMIT 400)")
    suspend fun pruneOld()

    @Query("SELECT COUNT(*) FROM traffic_logs")
    suspend fun countAll(): Int
}

@Dao
interface SharedKvDao {
    @Query("SELECT * FROM shared_kv ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<SharedKvEntity>>

    @Query("SELECT * FROM shared_kv WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): SharedKvEntity?

    @Query("SELECT * FROM shared_kv")
    suspend fun getAllOnce(): List<SharedKvEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SharedKvEntity)

    @Query("DELETE FROM shared_kv WHERE `key` = :key")
    suspend fun delete(key: String)
}

@Dao
interface MeshPeerDao {
    @Query("SELECT * FROM mesh_peers ORDER BY priority ASC, name ASC")
    fun observeAll(): Flow<List<MeshPeerEntity>>

    @Query("SELECT * FROM mesh_peers")
    suspend fun getAllOnce(): List<MeshPeerEntity>

    @Query("SELECT * FROM mesh_peers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MeshPeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(peer: MeshPeerEntity)

    @Query("DELETE FROM mesh_peers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE mesh_peers SET status = :status, latencyMs = :latencyMs, syncedPluginsCount = :syncedCount, lastGossipMs = :now, lastError = :error WHERE id = :id")
    suspend fun updateGossip(id: String, status: String, latencyMs: Long, syncedCount: Int, now: Long, error: String)
}

@Dao
interface PolicyRuleDao {
    @Query("SELECT * FROM policy_rules ORDER BY enabled DESC, createdAtMs DESC")
    fun observeAll(): Flow<List<PolicyRuleEntity>>

    @Query("SELECT * FROM policy_rules")
    suspend fun getAllOnce(): List<PolicyRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PolicyRuleEntity)

    @Query("UPDATE policy_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE policy_rules SET hitCount = hitCount + 1 WHERE name = :name")
    suspend fun incrementHitByName(name: String)

    @Query("DELETE FROM policy_rules WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DeadLetterDao {
    @Query("SELECT * FROM dead_letters ORDER BY createdAtMs DESC LIMIT 200")
    fun observeAll(): Flow<List<DeadLetterEntity>>

    @Insert
    suspend fun insert(item: DeadLetterEntity): Long

    @Query("UPDATE dead_letters SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query("DELETE FROM dead_letters WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM dead_letters")
    suspend fun clearAll()
}

@Dao
interface MetricRollupDao {
    @Query("SELECT * FROM metric_rollups ORDER BY bucketStartMs DESC LIMIT 180")
    fun observeRecent(): Flow<List<MetricRollupEntity>>

    @Query("SELECT * FROM metric_rollups WHERE bucketKey = :bucketKey LIMIT 1")
    suspend fun getByKey(bucketKey: String): MetricRollupEntity?

    @Query("SELECT * FROM metric_rollups WHERE pluginId = :pluginId ORDER BY bucketStartMs DESC LIMIT 30")
    suspend fun getRecentForPlugin(pluginId: String): List<MetricRollupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: MetricRollupEntity)

    @Query("DELETE FROM metric_rollups WHERE bucketStartMs < :cutoffMs")
    suspend fun pruneBefore(cutoffMs: Long)
}

@Dao
interface SloRuleDao {
    @Query("SELECT * FROM slo_rules ORDER BY breached DESC, name ASC")
    fun observeAll(): Flow<List<SloRuleEntity>>

    @Query("SELECT * FROM slo_rules")
    suspend fun getAllOnce(): List<SloRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: SloRuleEntity)

    @Query("UPDATE slo_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE slo_rules SET breached = :breached, lastEvaluatedMs = :now, lastBreachDetail = :detail WHERE id = :id")
    suspend fun updateStatus(id: String, breached: Boolean, now: Long, detail: String)

    @Query("DELETE FROM slo_rules WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CanaryConfigDao {
    @Query("SELECT * FROM canary_configs ORDER BY enabled DESC, name ASC")
    fun observeAll(): Flow<List<CanaryConfigEntity>>

    @Query("SELECT * FROM canary_configs")
    suspend fun getAllOnce(): List<CanaryConfigEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: CanaryConfigEntity)

    @Query("UPDATE canary_configs SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE canary_configs SET canaryWeightPct = :weight WHERE id = :id")
    suspend fun updateWeight(id: String, weight: Int)

    @Query("UPDATE canary_configs SET primaryCalls = primaryCalls + 1 WHERE id = :id")
    suspend fun recordPrimaryCall(id: String)

    @Query("UPDATE canary_configs SET canaryCalls = canaryCalls + 1, canaryErrors = canaryErrors + :isErr WHERE id = :id")
    suspend fun recordCanaryCall(id: String, isErr: Int)

    @Query("UPDATE canary_configs SET rolledBack = 1, enabled = 0 WHERE id = :id")
    suspend fun triggerRollback(id: String)

    @Query("DELETE FROM canary_configs WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ScheduledTriggerDao {
    @Query("SELECT * FROM scheduled_triggers ORDER BY enabled DESC, intervalMinutes ASC")
    fun observeAll(): Flow<List<ScheduledTriggerEntity>>

    @Query("SELECT * FROM scheduled_triggers")
    suspend fun getAllOnce(): List<ScheduledTriggerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(trigger: ScheduledTriggerEntity)

    @Query("UPDATE scheduled_triggers SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE scheduled_triggers SET lastFiredMs = :now, fireCount = fireCount + 1 WHERE id = :id")
    suspend fun recordFire(id: String, now: Long)

    @Query("DELETE FROM scheduled_triggers WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ConnectionMemoryDao {
    @Query("SELECT * FROM connection_memory ORDER BY active DESC, lastSeenMs DESC")
    fun observeAll(): Flow<List<ConnectionMemoryEntity>>

    @Query("SELECT * FROM connection_memory")
    suspend fun getAllOnce(): List<ConnectionMemoryEntity>

    @Query("SELECT * FROM connection_memory WHERE pluginId = :pluginId LIMIT 1")
    suspend fun getById(pluginId: String): ConnectionMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ConnectionMemoryEntity)

    @Query("UPDATE connection_memory SET active = 0, lastSeenMs = :now WHERE pluginId = :pluginId")
    suspend fun markArchived(pluginId: String, now: Long)

    @Query("DELETE FROM connection_memory WHERE pluginId = :pluginId")
    suspend fun deleteById(pluginId: String)
}

@Dao
interface ConfigSnapshotDao {
    @Query("SELECT * FROM config_snapshots ORDER BY createdAtMs DESC LIMIT 30")
    fun observeAll(): Flow<List<ConfigSnapshotEntity>>

    @Insert
    suspend fun insert(snapshot: ConfigSnapshotEntity): Long

    @Query("DELETE FROM config_snapshots WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface GovernanceActionDao {
    @Query("SELECT * FROM governance_actions ORDER BY createdAtMs DESC LIMIT 100")
    fun observeAll(): Flow<List<GovernanceActionEntity>>

    @Insert
    suspend fun insert(action: GovernanceActionEntity): Long

    @Query("UPDATE governance_actions SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query("UPDATE governance_actions SET status = :status, outcomeStatus = :outcomeStatus, outcomeNote = :outcomeNote WHERE id = :id")
    suspend fun updateOutcome(id: Long, status: String, outcomeStatus: String, outcomeNote: String)

    @Query("DELETE FROM governance_actions")
    suspend fun clearAll()
}

@Dao
interface EventSubscriptionDao {
    @Query("SELECT * FROM event_subscriptions ORDER BY enabled DESC, topic ASC")
    fun observeAll(): Flow<List<EventSubscriptionEntity>>

    @Query("SELECT * FROM event_subscriptions WHERE enabled = 1")
    suspend fun getEnabledOnce(): List<EventSubscriptionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(sub: EventSubscriptionEntity)

    @Query("UPDATE event_subscriptions SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE event_subscriptions SET triggeredCount = triggeredCount + 1, lastTriggeredMs = :now WHERE id = :id")
    suspend fun recordTrigger(id: String, now: Long)

    @Query("DELETE FROM event_subscriptions WHERE id = :id")
    suspend fun deleteById(id: String)
}
