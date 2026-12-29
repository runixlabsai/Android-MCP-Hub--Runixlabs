package com.example.security

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.random.Random

enum class CircuitState { CLOSED, OPEN, HALF_OPEN }

/**
 * Per-plugin sliding-window rate limiter, HMAC replay-nonce guard,
 * and adaptive 3-state circuit breaker (CLOSED -> OPEN -> HALF_OPEN with jittered backoff).
 */
object RateLimiterAndGuard {
    const val DEFAULT_MAX_REQUESTS_PER_MIN = 60
    const val CIRCUIT_BREAKER_THRESHOLD = 4
    const val NONCE_MAX_SKEW_MS = 300_000L // 5 minutes

    private val requestTimestamps = ConcurrentHashMap<String, CopyOnWriteArrayList<Long>>()
    private val seenNonces = ConcurrentHashMap<String, Long>()
    private val consecutiveErrors = ConcurrentHashMap<String, Int>()
    private val circuitOpenUntil = ConcurrentHashMap<String, Long>()
    private val tripCount = ConcurrentHashMap<String, Int>()
    private val halfOpenActive = ConcurrentHashMap<String, Boolean>()

    fun allowRequest(
        pluginId: String,
        maxPerMinute: Int = DEFAULT_MAX_REQUESTS_PER_MIN,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val windowStart = nowMs - 60_000L
        val list = requestTimestamps.getOrPut(pluginId) { CopyOnWriteArrayList() }
        list.removeAll { it < windowStart }
        if (list.size >= maxPerMinute) return false
        list.add(nowMs)
        return true
    }

    fun validateNonceAndTimestamp(
        nonce: String?,
        timestampHeader: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (nonce.isNullOrBlank() && timestampHeader.isNullOrBlank()) return true
        val ts = timestampHeader?.toLongOrNull() ?: nowMs
        if (abs(nowMs - ts) > NONCE_MAX_SKEW_MS) return false
        if (!nonce.isNullOrBlank()) {
            if (seenNonces.size > 512) {
                seenNonces.entries.removeIf { nowMs - it.value > NONCE_MAX_SKEW_MS }
            }
            val prev = seenNonces.putIfAbsent(nonce, nowMs)
            if (prev != null) return false
        }
        return true
    }

    fun recordOutcome(pluginId: String, success: Boolean, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (success) {
            consecutiveErrors.remove(pluginId)
            circuitOpenUntil.remove(pluginId)
            halfOpenActive.remove(pluginId)
            tripCount.remove(pluginId)
            return false
        }
        val count = (consecutiveErrors[pluginId] ?: 0) + 1
        consecutiveErrors[pluginId] = count
        val wasHalfOpen = halfOpenActive.remove(pluginId) == true
        if (wasHalfOpen || count >= CIRCUIT_BREAKER_THRESHOLD) {
            val trips = ((tripCount[pluginId] ?: 0) + 1).coerceAtMost(5)
            tripCount[pluginId] = trips
            val baseCooldownMs = (30_000L * (1L shl (trips - 1))).coerceAtMost(240_000L)
            val jitterMs = Random.nextLong(0L, 5_000L)
            circuitOpenUntil[pluginId] = nowMs + baseCooldownMs + jitterMs
            return true
        }
        return false
    }

    fun isCircuitOpen(pluginId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = circuitOpenUntil[pluginId] ?: return false
        if (nowMs >= until) {
            // Transition to HALF_OPEN probe window: allow a single probe request through
            circuitOpenUntil.remove(pluginId)
            halfOpenActive[pluginId] = true
            return false
        }
        return true
    }

    fun circuitState(pluginId: String, nowMs: Long = System.currentTimeMillis()): CircuitState {
        val until = circuitOpenUntil[pluginId]
        return when {
            until != null && nowMs < until -> CircuitState.OPEN
            halfOpenActive[pluginId] == true -> CircuitState.HALF_OPEN
            else -> CircuitState.CLOSED
        }
    }

    fun forceClose(pluginId: String) {
        consecutiveErrors.remove(pluginId)
        circuitOpenUntil.remove(pluginId)
        halfOpenActive.remove(pluginId)
        tripCount.remove(pluginId)
    }

    fun openCircuitsSnapshot(nowMs: Long = System.currentTimeMillis()): Map<String, CircuitState> {
        val keys = (circuitOpenUntil.keys + halfOpenActive.keys).toSet()
        return keys.associateWith { circuitState(it, nowMs) }.filterValues { it != CircuitState.CLOSED }
    }

    fun getCurrentRpm(pluginId: String, nowMs: Long = System.currentTimeMillis()): Int {
        val windowStart = nowMs - 60_000L
        return requestTimestamps[pluginId]?.count { it >= windowStart } ?: 0
    }
}
