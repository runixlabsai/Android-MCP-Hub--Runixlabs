package com.example.protocol

import com.example.data.model.ParsedPluginManifest
import com.example.data.model.PluginManifestParser
import com.example.security.PluginSecurityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets

data class LocalServerStatus(
    val running: Boolean = false,
    val port: Int = 3847,
    val startedAtMs: Long = 0L,
    val handledRequests: Int = 0,
    val lastError: String = "",
)

interface LocalHubRequestHandler {
    suspend fun getBootstrapToken(): String
    suspend fun isApprovalRequired(): Boolean
    suspend fun getPluginsSnapshotJson(): JSONArray
    suspend fun getToolsSnapshotJson(): JSONArray
    suspend fun handlePluginSelfRegister(manifest: ParsedPluginManifest, autoApprove: Boolean): JSONObject
    suspend fun handlePluginHeartbeat(pluginId: String, apiKeyPlain: String, signatureHeader: String, rawBody: String): Pair<Int, JSONObject>
    suspend fun handleMcpToolCall(pluginName: String, argsJson: String, callerLabel: String): Pair<Boolean, String>
    suspend fun recordInboundLog(method: String, source: String, statusCode: Int, ok: Boolean, durationMs: Long, req: String, resp: String, traceParent: String = "")
    suspend fun validateApiKeyOrBootstrap(authHeader: String): String?
    suspend fun getMeshPeersSnapshotJson(): JSONArray
    suspend fun handleMeshGossip(rawBody: String): JSONObject
}

/**
 * Real lightweight loopback HTTP server (127.0.0.1) speaking MCP JSON-RPC 2.0
 * and exposing the Universal Plugin Registry self-enrollment REST API.
 */
class LocalMcpServer(
    private val scope: CoroutineScope,
    private val handler: LocalHubRequestHandler,
) {
    private val _status = MutableStateFlow(LocalServerStatus())
    val status: StateFlow<LocalServerStatus> = _status.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    fun start(port: Int) {
        stop()
        val safePort = port.coerceIn(1024, 65535)
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val bindAddr = InetAddress.getByName("127.0.0.1")
                val socket = ServerSocket(safePort, 32, bindAddr)
                serverSocket = socket
                _status.value = LocalServerStatus(
                    running = true,
                    port = safePort,
                    startedAtMs = System.currentTimeMillis(),
                    handledRequests = 0,
                    lastError = "",
                )
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) { handleConnection(client) }
                }
            } catch (e: Exception) {
                if (_status.value.running || serverSocket == null) {
                    _status.value = _status.value.copy(
                        running = false,
                        port = safePort,
                        lastError = e.message ?: "Unable to bind loopback port $safePort",
                    )
                }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        _status.value = _status.value.copy(running = false)
    }

    private suspend fun handleConnection(socket: Socket) {
        val start = System.currentTimeMillis()
        socket.use { s ->
            s.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullPath = parts[1].substringBefore("?")

            val headers = mutableMapOf<String, String>()
            var line: String?
            while (reader.readLine().also { line = it } != null && !line.isNullOrEmpty()) {
                val idx = line!!.indexOf(':')
                if (idx > 0) {
                    headers[line!!.substring(0, idx).trim().lowercase()] = line!!.substring(idx + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 256_000) ?: 0
            val bodyChars = CharArray(contentLength)
            var totalRead = 0
            while (totalRead < contentLength) {
                val read = reader.read(bodyChars, totalRead, contentLength - totalRead)
                if (read == -1) break
                totalRead += read
            }
            val body = String(bodyChars, 0, totalRead)

            _status.value = _status.value.copy(handledRequests = _status.value.handledRequests + 1)

            if (method == "OPTIONS") {
                writeHttpResponse(s, 204, "No Content", "")
                return
            }

            val authHeader = headers["authorization"].orEmpty()
                .ifBlank { headers["x-hub-bootstrap-token"]?.let { "Bearer $it" }.orEmpty() }
            val sigHeader = headers["x-hub-signature"].orEmpty()
            val nonceHeader = headers["x-hub-nonce"]
            val timestampHeader = headers["x-hub-timestamp"]
            val traceParentHeader = headers["traceparent"].orEmpty()

            if (!com.example.security.RateLimiterAndGuard.validateNonceAndTimestamp(nonceHeader, timestampHeader)) {
                val errBody = JSONObject().put("error", "Replay protection triggered: invalid nonce or expired timestamp").toString()
                writeHttpResponse(s, 403, "Forbidden", errBody)
                handler.recordInboundLog("$method $fullPath", "127.0.0.1", 403, false, System.currentTimeMillis() - start, body.ifBlank { "{}" }, errBody, traceParentHeader)
                return
            }

            val (statusCode, responseObj) = try {
                route(method, fullPath, body, authHeader, sigHeader)
            } catch (e: Exception) {
                500 to JSONObject().put("error", e.message ?: "Internal hub error")
            }

            val respStr = responseObj.toString()
            writeHttpResponse(s, statusCode, statusPhrase(statusCode), respStr)

            if (fullPath != "/health") {
                handler.recordInboundLog(
                    method = "$method $fullPath",
                    source = "127.0.0.1",
                    statusCode = statusCode,
                    ok = statusCode in 200..299,
                    durationMs = System.currentTimeMillis() - start,
                    req = body.ifBlank { "{}" },
                    resp = respStr,
                    traceParent = traceParentHeader,
                )
            }
        }
    }

    private suspend fun route(
        method: String,
        path: String,
        body: String,
        authHeader: String,
        sigHeader: String,
    ): Pair<Int, JSONObject> {
        // Public health check endpoint
        if (method == "GET" && path == "/health") {
            val st = _status.value
            val uptime = if (st.startedAtMs > 0) (System.currentTimeMillis() - st.startedAtMs) / 1000L else 0L
            return 200 to JSONObject().apply {
                put("status", "ok")
                put("hub", "Android-MCP-Hub--Runixlabs")
                put("schema", PluginManifestParser.SCHEMA_VERSION)
                put("uptimeSeconds", uptime)
                put("handledRequests", st.handledRequests)
            }
        }

        // Universal Plugin Self-Registration Endpoint (requires Bootstrap Enrollment Token)
        if (method == "POST" && path == "/plugins/register") {
            val bootstrap = handler.getBootstrapToken()
            val provided = authHeader.removePrefix("Bearer ").trim()
            if (bootstrap.isBlank() || provided.isBlank() || !PluginSecurityManager.constantTimeEquals(bootstrap, provided)) {
                return 401 to JSONObject().put("error", "Invalid or missing hub bootstrap token")
            }
            val parsed = PluginManifestParser.parse(body, enrollmentSource = "HTTP Loopback")
                .getOrElse { return 400 to JSONObject().put("error", it.message ?: "Invalid plugin manifest") }
            val autoApprove = !handler.isApprovalRequired()
            val result = handler.handlePluginSelfRegister(parsed, autoApprove = autoApprove)
            val code = if (autoApprove) 201 else 202
            return code to result
        }

        // Plugin Heartbeat Endpoint (requires Plugin API Key + optional HMAC signature)
        if (method == "POST" && path.startsWith("/plugins/") && path.endsWith("/heartbeat")) {
            val pluginId = path.removePrefix("/plugins/").removeSuffix("/heartbeat").trim('/')
            val apiKey = authHeader.removePrefix("Bearer ").trim()
            return handler.handlePluginHeartbeat(pluginId, apiKey, sigHeader, body)
        }

        // Authenticated endpoints below
        val caller = handler.validateApiKeyOrBootstrap(authHeader)
            ?: return 401 to JSONObject().put("error", "Unauthorized: provide a valid plugin API key or bootstrap token")

        if (!com.example.security.RateLimiterAndGuard.allowRequest(caller)) {
            return 429 to JSONObject().put("error", "Rate limit exceeded for '$caller'")
        }

        if (method == "GET" && path == "/plugins") {
            return 200 to JSONObject().put("plugins", handler.getPluginsSnapshotJson())
        }

        if (method == "GET" && path == "/mesh/peers") {
            return 200 to JSONObject().put("peers", handler.getMeshPeersSnapshotJson())
        }

        if (method == "POST" && path == "/mesh/gossip") {
            return 200 to handler.handleMeshGossip(body)
        }

        if (method == "POST" && path == "/mcp") {
            return handleJsonRpc(body, caller)
        }

        return 404 to JSONObject().put("error", "Unknown endpoint: $method $path")
    }

    private suspend fun handleJsonRpc(body: String, caller: String): Pair<Int, JSONObject> {
        val req = runCatching { JSONObject(body) }.getOrElse {
            return 400 to rpcError(JSONObject.NULL, -32700, "Parse error: invalid JSON")
        }
        val id = req.opt("id") ?: JSONObject.NULL
        val method = req.optString("method")
        val params = req.optJSONObject("params") ?: JSONObject()

        return when (method) {
            "initialize" -> 200 to rpcResult(
                id,
                JSONObject().apply {
                    put("protocolVersion", "2025-03-26")
                    put(
                        "capabilities",
                        JSONObject().apply {
                            put("tools", JSONObject().put("listChanged", true))
                            put("resources", JSONObject().put("subscribe", true))
                            put("prompts", JSONObject().put("listChanged", true))
                        },
                    )
                    put(
                        "serverInfo",
                        JSONObject().apply {
                            put("name", "Android-MCP-Hub--Runixlabs")
                            put("version", "2.0.0")
                        },
                    )
                },
            )
            "ping" -> 200 to rpcResult(id, JSONObject())
            "tools/list" -> 200 to rpcResult(id, JSONObject().put("tools", handler.getToolsSnapshotJson()))
            "tools/call" -> {
                val toolName = params.optString("name")
                val argsJson = params.optJSONObject("arguments")?.toString() ?: "{}"
                val (ok, output) = handler.handleMcpToolCall(toolName, argsJson, caller)
                if (ok) {
                    200 to rpcResult(
                        id,
                        JSONObject().put(
                            "content",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("type", "text")
                                    put("text", output)
                                },
                            ),
                        ),
                    )
                } else {
                    200 to rpcError(id, -32000, output)
                }
            }
            "resources/list" -> 200 to rpcResult(
                id,
                JSONObject().put(
                    "resources",
                    JSONArray().put(
                        JSONObject().apply {
                            put("uri", "hub://registry/manifest")
                            put("name", "Universal Plugin Manifest Schema")
                            put("mimeType", "application/json")
                        },
                    ),
                ),
            )
            "resources/read" -> {
                val uri = params.optString("uri", "hub://registry/manifest")
                val contentText = if (uri == "hub://registry/manifest") PluginManifestParser.sampleManifestJson() else "{}"
                200 to rpcResult(
                    id,
                    JSONObject().put(
                        "contents",
                        JSONArray().put(
                            JSONObject().apply {
                                put("uri", uri)
                                put("mimeType", "application/json")
                                put("text", contentText)
                            },
                        ),
                    ),
                )
            }
            "prompts/list" -> 200 to rpcResult(
                id,
                JSONObject().put(
                    "prompts",
                    JSONArray().put(
                        JSONObject().apply {
                            put("name", "integration_blueprint")
                            put("description", "Template for connecting an external program to Android-MCP-Hub--Runixlabs")
                        },
                    ),
                ),
            )
            "prompts/get" -> {
                val sysName = params.optJSONObject("arguments")?.optString("systemName", "External App") ?: "External App"
                200 to rpcResult(
                    id,
                    JSONObject().apply {
                        put("description", "Integration blueprint for $sysName")
                        put(
                            "messages",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("role", "user")
                                    put("content", JSONObject().put("type", "text").put("text", "Register $sysName using schema mcp-hub-plugin/v1 via POST /plugins/register."))
                                },
                            ),
                        )
                    },
                )
            }
            else -> 200 to rpcError(id, -32601, "Method not found: $method")
        }
    }

    private fun rpcResult(id: Any, result: JSONObject): JSONObject = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }

    private fun rpcError(id: Any, code: Int, message: String): JSONObject = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id)
        put("error", JSONObject().put("code", code).put("message", message))
    }

    private fun writeHttpResponse(socket: Socket, code: Int, phrase: String, body: String) {
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $code $phrase\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, X-Hub-Bootstrap-Token, X-Hub-Signature, X-Hub-Nonce, X-Hub-Timestamp, traceparent\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = socket.getOutputStream()
        out.write(headers.toByteArray(StandardCharsets.UTF_8))
        if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
        out.flush()
    }

    private fun statusPhrase(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        202 -> "Accepted"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        429 -> "Too Many Requests"
        else -> "Internal Server Error"
    }
}
