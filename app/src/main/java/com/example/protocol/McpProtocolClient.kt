package com.example.protocol

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import com.example.data.local.PluginEntity
import com.example.data.model.AuthType
import com.example.data.model.CapabilityKind
import com.example.data.model.ManifestCapability
import com.example.data.model.ParsedPluginManifest
import com.example.data.model.PluginManifestParser
import com.example.data.model.TransportType
import com.example.security.MtlsHelper
import com.example.security.PluginSecurityManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class McpCallResult(
    val success: Boolean,
    val statusCode: Int,
    val durationMs: Long,
    val requestJson: String,
    val responseJson: String,
    val errorMessage: String = "",
)

data class DeviceTelemetry(
    val batteryPercent: Int,
    val memoryUsedMb: Long,
    val memoryMaxMb: Long,
    val networkOnline: Boolean,
)

class McpProtocolClient(private val context: Context) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val reqId = AtomicInteger(1)
    private val maxBodyChars = 512_000

    private val lastHandshakeMs = java.util.concurrent.atomic.AtomicLong(0L)

    private val sharedPool = ConnectionPool(16, 5, TimeUnit.MINUTES)
    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 16
    }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(sharedPool)
        .dispatcher(sharedDispatcher)
        .retryOnConnectionFailure(true)
        .eventListenerFactory {
            object : okhttp3.EventListener() {
                @Volatile private var connectStartNs = 0L
                override fun connectStart(call: okhttp3.Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy) {
                    connectStartNs = System.nanoTime()
                }
                override fun connectEnd(call: okhttp3.Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy, protocol: okhttp3.Protocol?) {
                    if (connectStartNs > 0L) {
                        val ms = (System.nanoTime() - connectStartNs) / 1_000_000L
                        lastHandshakeMs.set(ms.coerceAtLeast(1L))
                    }
                }
            }
        }
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    // Cached custom-CA OkHttpClient instances sharing the global HTTP/2 pool
    private val customClientCache = ConcurrentHashMap<String, Pair<String, OkHttpClient>>()

    // Persistent warm WebSocket pool with JSON-RPC request-ID multiplexing
    private class WarmWsSession(
        val socket: WebSocket,
        val pending: ConcurrentHashMap<Int, CompletableDeferred<String>> = ConcurrentHashMap(),
        @Volatile var open: Boolean = true,
    )
    private val warmSockets = ConcurrentHashMap<String, WarmWsSession>()

    fun warmSocketCount(): Int = warmSockets.values.count { it.open }
    fun idleConnectionCount(): Int = sharedPool.idleConnectionCount()
    fun totalConnectionCount(): Int = sharedPool.connectionCount()
    fun runningCallCount(): Int = sharedDispatcher.runningCallsCount()
    fun queuedCallCount(): Int = sharedDispatcher.queuedCallsCount()
    fun lastHandshakeDurationMs(): Long = lastHandshakeMs.get()

    fun closeWarmSockets() {
        warmSockets.values.forEach { session ->
            session.open = false
            runCatching { session.socket.close(1000, "hub_shutdown") }
            session.pending.values.forEach { it.cancel() }
            session.pending.clear()
        }
        warmSockets.clear()
    }

    private fun clientFor(plugin: PluginEntity, timeoutMs: Long = 0L): OkHttpClient {
        val base = if (plugin.caCertPem.isBlank()) {
            httpClient
        } else {
            val fp = plugin.certFingerprint.ifBlank { PluginSecurityManager.sha256Hex(plugin.caCertPem).take(12) }
            val cached = customClientCache[plugin.id]
            if (cached != null && cached.first == fp) {
                cached.second
            } else {
                val customSsl = MtlsHelper.buildSslForCaPem(plugin.caCertPem)
                if (customSsl == null) httpClient else {
                    val built = httpClient.newBuilder()
                        .sslSocketFactory(customSsl.socketFactory, customSsl.trustManager)
                        .build()
                    customClientCache[plugin.id] = fp to built
                    built
                }
            }
        }
        return if (timeoutMs > 0L) {
            base.newBuilder().callTimeout(timeoutMs.coerceIn(2_000L, 45_000L), TimeUnit.MILLISECONDS).build()
        } else base
    }

    suspend fun gossipPeerHub(endpointUrl: String, bearerToken: String = ""): Triple<Boolean, Long, JSONObject> =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val base = endpointUrl.trim().trimEnd('/')
            try {
                val healthReq = Request.Builder().url("$base/health").header("Accept", "application/json").build()
                var ok = false
                var healthObj = JSONObject()
                httpClient.newCall(healthReq).execute().use { resp ->
                    ok = resp.isSuccessful
                    val body = resp.body?.string().orEmpty()
                    healthObj = runCatching { JSONObject(body) }.getOrDefault(JSONObject().put("status", resp.code))
                }
                var syncedCount = 0
                if (ok && bearerToken.isNotBlank()) {
                    val pluginsReq = Request.Builder()
                        .url("$base/plugins")
                        .header("Accept", "application/json")
                        .header("Authorization", "Bearer ${bearerToken.trim()}")
                        .build()
                    runCatching {
                        httpClient.newCall(pluginsReq).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val obj = JSONObject(resp.body?.string().orEmpty())
                                syncedCount = obj.optJSONArray("plugins")?.length() ?: 0
                            }
                        }
                    }
                }
                val lat = System.currentTimeMillis() - start
                Triple(ok, lat, healthObj.put("syncedPluginsCount", syncedCount))
            } catch (e: Exception) {
                Triple(
                    false,
                    System.currentTimeMillis() - start,
                    JSONObject().put("error", e.message ?: "Peer unreachable"),
                )
            }
        }

    fun readDeviceTelemetry(): DeviceTelemetry {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val battery = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 } ?: 100

        val runtime = Runtime.getRuntime()
        val usedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)).coerceAtLeast(1L)
        val maxMb = (runtime.maxMemory() / (1024 * 1024)).coerceAtLeast(usedMb)

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(activeNet)
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

        return DeviceTelemetry(
            batteryPercent = battery,
            memoryUsedMb = usedMb,
            memoryMaxMb = maxMb,
            networkOnline = online,
        )
    }

    suspend fun fetchRemoteManifest(url: String, bearerToken: String = ""): Result<ParsedPluginManifest> =
        withContext(Dispatchers.IO) {
            runCatching {
                val builder = Request.Builder()
                    .url(url.trim())
                    .header("Accept", "application/json")
                if (bearerToken.isNotBlank()) {
                    builder.header("Authorization", "Bearer ${bearerToken.trim()}")
                }
                httpClient.newCall(builder.build()).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}: ${body.take(240)}")
                    }
                    PluginManifestParser.parse(body, enrollmentSource = "Remote Discovery").getOrThrow()
                }
            }
        }

    suspend fun pingAndInitialize(plugin: PluginEntity): McpCallResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", reqId.getAndIncrement())
            put("method", "initialize")
            put(
                "params",
                JSONObject().apply {
                    put("protocolVersion", plugin.protocolVersion.ifBlank { "2025-03-26" })
                    put("capabilities", JSONObject())
                    put(
                        "clientInfo",
                        JSONObject().apply {
                            put("name", "Android-MCP-Hub--Runixlabs")
                            put("version", "1.0.0")
                        },
                    )
                },
            )
        }.toString()

        when (runCatching { TransportType.valueOf(plugin.transport) }.getOrDefault(TransportType.STREAMABLE_HTTP)) {
            TransportType.WEBSOCKET -> sendWebSocketRpc(plugin, payload)
            TransportType.REST_ADAPTER -> pingRestEndpoint(plugin)
            else -> sendHttpRpc(plugin, payload)
        }
    }

    suspend fun listCapabilities(plugin: PluginEntity): Pair<McpCallResult, List<ManifestCapability>> =
        withContext(Dispatchers.IO) {
            val found = mutableListOf<ManifestCapability>()
            val toolsPayload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", reqId.getAndIncrement())
                put("method", "tools/list")
                put("params", JSONObject())
            }.toString()

            val toolsResult = when (runCatching { TransportType.valueOf(plugin.transport) }.getOrDefault(TransportType.STREAMABLE_HTTP)) {
                TransportType.WEBSOCKET -> sendWebSocketRpc(plugin, toolsPayload)
                else -> sendHttpRpc(plugin, toolsPayload)
            }
            if (toolsResult.success) {
                parseCapabilitiesFromRpc(toolsResult.responseJson, "tools", CapabilityKind.TOOL, found)
            }

            // Best-effort resources/list & prompts/list
            val resPayload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", reqId.getAndIncrement())
                put("method", "resources/list")
                put("params", JSONObject())
            }.toString()
            val resResult = if (toolsResult.success && plugin.transport != TransportType.WEBSOCKET.name) {
                sendHttpRpc(plugin, resPayload)
            } else null
            if (resResult?.success == true) {
                parseCapabilitiesFromRpc(resResult.responseJson, "resources", CapabilityKind.RESOURCE, found)
            }

            val promptsPayload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", reqId.getAndIncrement())
                put("method", "prompts/list")
                put("params", JSONObject())
            }.toString()
            val promptsResult = if (toolsResult.success && plugin.transport != TransportType.WEBSOCKET.name) {
                sendHttpRpc(plugin, promptsPayload)
            } else null
            if (promptsResult?.success == true) {
                parseCapabilitiesFromRpc(promptsResult.responseJson, "prompts", CapabilityKind.PROMPT, found)
            }

            toolsResult to found
        }

    private fun parseCapabilitiesFromRpc(
        responseJson: String,
        arrayKey: String,
        kind: CapabilityKind,
        out: MutableList<ManifestCapability>,
    ) {
        runCatching {
            val root = JSONObject(responseJson)
            val result = root.optJSONObject("result") ?: return
            val arr = result.optJSONArray(arrayKey) ?: return
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", obj.optString("uri")).trim()
                if (name.isEmpty()) continue
                val schema = obj.optJSONObject("inputSchema")?.toString()
                    ?: """{"type":"object","properties":{}}"""
                out.add(
                    ManifestCapability(
                        kind = kind,
                        name = name,
                        description = obj.optString("description", ""),
                        inputSchemaJson = schema,
                    ),
                )
            }
        }
    }

    suspend fun callRemoteTool(
        plugin: PluginEntity,
        toolName: String,
        argumentsJson: String,
        httpMethod: String = "POST",
        pathSuffix: String = "",
        traceContext: TraceContextIds? = null,
        callTimeoutMs: Long = 0L,
    ): McpCallResult = withContext(Dispatchers.IO) {
        val transport = runCatching { TransportType.valueOf(plugin.transport) }.getOrDefault(TransportType.STREAMABLE_HTTP)
        if (transport == TransportType.REST_ADAPTER) {
            return@withContext callRestAdapter(plugin, argumentsJson, httpMethod, pathSuffix, traceContext, callTimeoutMs)
        }
        val idNum = reqId.getAndIncrement()
        val argsObj = runCatching { JSONObject(argumentsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", idNum)
            put("method", "tools/call")
            put(
                "params",
                JSONObject().apply {
                    put("name", toolName)
                    put("arguments", argsObj)
                },
            )
        }.toString()

        if (transport == TransportType.WEBSOCKET) {
            sendWebSocketRpc(plugin, payload, traceContext, idNum, callTimeoutMs)
        } else {
            sendHttpRpc(plugin, payload, traceContext, callTimeoutMs)
        }
    }

    suspend fun executeOutboundRelay(
        url: String,
        method: String,
        bodyJson: String,
        traceContext: TraceContextIds? = null,
    ): McpCallResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val safeMethod = method.uppercase().ifBlank { "GET" }
            try {
                val reqBuilder = Request.Builder()
                    .url(url.trim())
                    .header("Accept", "application/json, text/plain, */*")
                if (traceContext != null) {
                    reqBuilder.header("traceparent", traceContext.traceParentHeader)
                }
                if (safeMethod in setOf("POST", "PUT", "PATCH")) {
                    val body = bodyJson.ifBlank { "{}" }.toRequestBody(jsonMediaType)
                    reqBuilder.method(safeMethod, body)
                } else {
                    reqBuilder.method(safeMethod, null)
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val duration = System.currentTimeMillis() - start
                    val text = resp.body?.string().orEmpty()
                    McpCallResult(
                        success = resp.isSuccessful,
                        statusCode = resp.code,
                        durationMs = duration,
                        requestJson = JSONObject().apply {
                            put("method", safeMethod)
                            put("url", url)
                            if (bodyJson.isNotBlank()) put("body", bodyJson)
                        }.toString(),
                        responseJson = wrapAsJsonIfNeeded(text, resp.code),
                        errorMessage = if (resp.isSuccessful) "" else "HTTP ${resp.code}",
                    )
                }
            } catch (e: Exception) {
                McpCallResult(
                    success = false,
                    statusCode = 0,
                    durationMs = System.currentTimeMillis() - start,
                    requestJson = """{"method":"$safeMethod","url":"$url"}""",
                    responseJson = """{"error":"${escapeJson(e.message ?: "Request failed")}"}""",
                    errorMessage = e.message ?: "Request failed",
                )
            }
        }

    private fun pingRestEndpoint(plugin: PluginEntity): McpCallResult {
        val start = System.currentTimeMillis()
        if (plugin.endpointUrl.isBlank()) {
            return McpCallResult(false, 0, 0, "{}", """{"error":"Missing endpoint URL"}""", "Missing endpoint URL")
        }
        return try {
            val builder = Request.Builder().url(plugin.endpointUrl)
            applyAuthAndHeaders(builder, plugin, "")
            clientFor(plugin).newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                McpCallResult(
                    success = resp.code in 200..499,
                    statusCode = resp.code,
                    durationMs = System.currentTimeMillis() - start,
                    requestJson = """{"method":"GET","url":"${escapeJson(plugin.endpointUrl)}"}""",
                    responseJson = wrapAsJsonIfNeeded(body.take(2000), resp.code),
                    errorMessage = if (resp.isSuccessful) "" else "HTTP ${resp.code}",
                )
            }
        } catch (e: Exception) {
            McpCallResult(
                success = false,
                statusCode = 0,
                durationMs = System.currentTimeMillis() - start,
                requestJson = """{"method":"GET","url":"${escapeJson(plugin.endpointUrl)}"}""",
                responseJson = """{"error":"${escapeJson(e.message ?: "Network error")}"}""",
                errorMessage = e.message ?: "Network error",
            )
        }
    }

    private fun callRestAdapter(
        plugin: PluginEntity,
        argumentsJson: String,
        httpMethod: String,
        pathSuffix: String,
        traceContext: TraceContextIds? = null,
        callTimeoutMs: Long = 0L,
    ): McpCallResult {
        val start = System.currentTimeMillis()
        val url = if (pathSuffix.isNotBlank()) {
            plugin.endpointUrl.trimEnd('/') + "/" + pathSuffix.trimStart('/')
        } else {
            plugin.endpointUrl
        }
        val method = httpMethod.uppercase().ifBlank { "POST" }
        return try {
            val builder = Request.Builder().url(url).header("Accept", "application/json, */*")
            val bodyPayload = argumentsJson.ifBlank { "{}" }
            if (traceContext != null) builder.header("traceparent", traceContext.traceParentHeader)
            applyAuthAndHeaders(builder, plugin, bodyPayload)
            if (method in setOf("POST", "PUT", "PATCH")) {
                builder.method(method, bodyPayload.toRequestBody(jsonMediaType))
            } else {
                builder.method(method, null)
            }
            clientFor(plugin, callTimeoutMs).newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty().take(maxBodyChars)
                McpCallResult(
                    success = resp.isSuccessful,
                    statusCode = resp.code,
                    durationMs = System.currentTimeMillis() - start,
                    requestJson = bodyPayload,
                    responseJson = wrapAsJsonIfNeeded(text, resp.code),
                    errorMessage = if (resp.isSuccessful) "" else "HTTP ${resp.code}",
                )
            }
        } catch (e: Exception) {
            McpCallResult(
                success = false,
                statusCode = 0,
                durationMs = System.currentTimeMillis() - start,
                requestJson = argumentsJson,
                responseJson = """{"error":"${escapeJson(e.message ?: "REST call failed")}"}""",
                errorMessage = e.message ?: "REST call failed",
            )
        }
    }

    private fun sendHttpRpc(
        plugin: PluginEntity,
        payloadJson: String,
        traceContext: TraceContextIds? = null,
        callTimeoutMs: Long = 0L,
    ): McpCallResult {
        val start = System.currentTimeMillis()
        if (plugin.endpointUrl.isBlank()) {
            return McpCallResult(false, 0, 0, payloadJson, """{"error":"Endpoint URL is empty"}""", "Endpoint URL is empty")
        }
        return try {
            val builder = Request.Builder()
                .url(plugin.endpointUrl)
                .header("Accept", "application/json, text/event-stream")
                .header("Content-Type", "application/json")
                .post(payloadJson.toRequestBody(jsonMediaType))
            if (traceContext != null) builder.header("traceparent", traceContext.traceParentHeader)
            applyAuthAndHeaders(builder, plugin, payloadJson)

            clientFor(plugin, callTimeoutMs).newCall(builder.build()).execute().use { resp ->
                val duration = System.currentTimeMillis() - start
                val raw = resp.body?.string().orEmpty().take(maxBodyChars)
                val normalized = extractSseDataIfNeeded(raw, resp)
                val rpcHasError = runCatching { JSONObject(normalized).has("error") }.getOrDefault(false)
                val ok = resp.isSuccessful && !rpcHasError
                McpCallResult(
                    success = ok,
                    statusCode = resp.code,
                    durationMs = duration,
                    requestJson = payloadJson,
                    responseJson = normalized.ifBlank { """{"status":${resp.code}}""" },
                    errorMessage = when {
                        !resp.isSuccessful -> "HTTP ${resp.code}"
                        rpcHasError -> runCatching {
                            JSONObject(normalized).optJSONObject("error")?.optString("message").orEmpty()
                        }.getOrDefault("JSON-RPC error")
                        else -> ""
                    },
                )
            }
        } catch (e: Exception) {
            McpCallResult(
                success = false,
                statusCode = 0,
                durationMs = System.currentTimeMillis() - start,
                requestJson = payloadJson,
                responseJson = """{"error":"${escapeJson(e.message ?: "Connection failed")}"}""",
                errorMessage = e.message ?: "Connection failed",
            )
        }
    }

    private suspend fun sendWebSocketRpc(
        plugin: PluginEntity,
        payloadJson: String,
        traceContext: TraceContextIds? = null,
        rpcId: Int = -1,
        callTimeoutMs: Long = 10_000L,
    ): McpCallResult {
        val start = System.currentTimeMillis()
        val timeout = if (callTimeoutMs > 0L) callTimeoutMs.coerceIn(3_000L, 30_000L) else 10_000L
        val key = "${plugin.id}:${plugin.endpointUrl}"
        var session = warmSockets[key]?.takeIf { it.open }
        val responseDeferred = CompletableDeferred<String>()

        if (session == null) {
            val openDeferred = CompletableDeferred<WarmWsSession?>()
            val request = try {
                val builder = Request.Builder().url(plugin.endpointUrl)
                if (traceContext != null) builder.header("traceparent", traceContext.traceParentHeader)
                applyAuthAndHeaders(builder, plugin, payloadJson)
                builder.build()
            } catch (e: Exception) {
                return McpCallResult(false, 0, 0, payloadJson, """{"error":"${escapeJson(e.message ?: "Invalid WebSocket URL")}"}""", e.message ?: "Invalid WebSocket URL")
            }

            lateinit var holder: WarmWsSession
            val ws = clientFor(plugin).newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        holder = WarmWsSession(webSocket)
                        warmSockets[key] = holder
                        openDeferred.complete(holder)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val msgId = runCatching { JSONObject(text).optInt("id", -1) }.getOrDefault(-1)
                        val pending = warmSockets[key]?.pending
                        val target = if (msgId >= 0) pending?.remove(msgId) else pending?.entries?.firstOrNull()?.let { pending.remove(it.key) }
                        target?.complete(text.take(maxBodyChars))
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        warmSockets.remove(key)?.apply {
                            open = false
                            pending.values.forEach { it.completeExceptionally(Exception("WebSocket closed: $reason")) }
                            pending.clear()
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (!openDeferred.isCompleted) openDeferred.complete(null)
                        warmSockets.remove(key)?.apply {
                            open = false
                            pending.values.forEach { it.completeExceptionally(t) }
                            pending.clear()
                        }
                    }
                },
            )
            session = withTimeoutOrNull(timeout) { openDeferred.await() }
            if (session == null) {
                ws.cancel()
                return McpCallResult(false, 0, System.currentTimeMillis() - start, payloadJson, """{"error":"WebSocket handshake failed or timed out"}""", "WebSocket handshake failed")
            }
        }

        val mapKey = if (rpcId >= 0) rpcId else reqId.getAndIncrement()
        session.pending[mapKey] = responseDeferred
        if (!session.socket.send(payloadJson)) {
            session.pending.remove(mapKey)
            warmSockets.remove(key)
            return McpCallResult(false, 0, System.currentTimeMillis() - start, payloadJson, """{"error":"WebSocket send failed"}""", "WebSocket send failed")
        }

        return try {
            val text = withTimeoutOrNull(timeout) { responseDeferred.await() }
            if (text == null) {
                session.pending.remove(mapKey)
                McpCallResult(false, 408, System.currentTimeMillis() - start, payloadJson, """{"error":"WebSocket timed out"}""", "WebSocket timed out")
            } else {
                McpCallResult(true, 101, System.currentTimeMillis() - start, payloadJson, wrapAsJsonIfNeeded(text, 101))
            }
        } catch (e: Exception) {
            session.pending.remove(mapKey)
            McpCallResult(false, 0, System.currentTimeMillis() - start, payloadJson, """{"error":"${escapeJson(e.message ?: "WebSocket error")}"}""", e.message ?: "WebSocket error")
        }
    }

    private fun applyAuthAndHeaders(builder: Request.Builder, plugin: PluginEntity, payloadBody: String) {
        val authType = runCatching { AuthType.valueOf(plugin.authType) }.getOrDefault(AuthType.NONE)
        val secret = plugin.authSecretValue.trim()
        val headerName = plugin.authHeaderName.ifBlank { "Authorization" }
        when (authType) {
            AuthType.BEARER -> if (secret.isNotBlank()) {
                val valStr = if (secret.startsWith("Bearer ", ignoreCase = true)) secret else "Bearer $secret"
                builder.header(headerName, valStr)
            }
            AuthType.API_KEY_HEADER -> if (secret.isNotBlank()) {
                builder.header(headerName, secret)
            }
            AuthType.HMAC_SIGNED -> if (plugin.hmacSecret.isNotBlank()) {
                val sig = PluginSecurityManager.computeHmacSha256(plugin.hmacSecret, payloadBody)
                builder.header("X-Hub-Signature", "sha256=$sig")
                if (plugin.apiKeyPrefix.isNotBlank()) {
                    builder.header("X-Hub-Plugin-Id", plugin.id)
                }
            }
            AuthType.NONE -> Unit
        }

        runCatching {
            val headersObj = JSONObject(plugin.customHeadersJson.ifBlank { "{}" })
            headersObj.keys().forEach { key ->
                val v = headersObj.optString(key)
                if (key.isNotBlank() && v.isNotBlank()) builder.header(key, v)
            }
        }
    }

    private fun extractSseDataIfNeeded(raw: String, resp: Response): String {
        val contentType = resp.header("Content-Type").orEmpty()
        if (contentType.contains("event-stream", ignoreCase = true) || raw.trimStart().startsWith("data:")) {
            val dataLines = raw.lineSequence()
                .filter { it.startsWith("data:") }
                .map { it.removePrefix("data:").trim() }
                .filter { it.isNotEmpty() && it != "[DONE]" }
                .toList()
            if (dataLines.isNotEmpty()) return dataLines.last()
        }
        return raw.trim()
    }

    private fun wrapAsJsonIfNeeded(raw: String, statusCode: Int): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return trimmed
        return JSONObject().apply {
            put("status", statusCode)
            put("body", trimmed.take(4000))
        }.toString()
    }

    fun buildCurlRegistrationExample(port: Int, bootstrapToken: String): String {
        val maskedToken = bootstrapToken.ifBlank { "YOUR_BOOTSTRAP_TOKEN" }
        return """
            curl -X POST http://127.0.0.1:$port/plugins/register \
              -H "Content-Type: application/json" \
              -H "Authorization: Bearer $maskedToken" \
              -d '{
                "schema": "mcp-hub-plugin/v1",
                "id": "my_local_agent",
                "name": "My Local Agent",
                "transport": "STREAMABLE_HTTP",
                "endpoint": "http://127.0.0.1:4001/mcp",
                "scopes": ["hub:status", "kv:read"],
                "capabilities": { "tools": [{ "name": "ping_agent", "description": "Health check" }] }
              }'
        """.trimIndent()
    }

    fun buildDeviceStatusJson(uptimeSeconds: Long, port: Int, pluginCount: Int, includeMemory: Boolean): String {
        val t = readDeviceTelemetry()
        return JSONObject().apply {
            put("hub", "Android-MCP-Hub--Runixlabs")
            put("androidApi", Build.VERSION.SDK_INT)
            put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}")
            put("loopbackEndpoint", "http://127.0.0.1:$port/mcp")
            put("uptimeSeconds", uptimeSeconds)
            put("registeredPlugins", pluginCount)
            put("batteryPercent", t.batteryPercent)
            put("networkOnline", t.networkOnline)
            if (includeMemory) {
                put("memoryUsedMb", t.memoryUsedMb)
                put("memoryMaxMb", t.memoryMaxMb)
            }
            put("timestampMs", System.currentTimeMillis())
        }.toString(2)
    }

    fun escapeJson(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
}
