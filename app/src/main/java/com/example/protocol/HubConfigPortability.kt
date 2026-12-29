package com.example.protocol

import com.example.data.local.PluginEntity
import com.example.data.local.PolicyRuleEntity
import com.example.data.local.RoutingRuleEntity
import com.example.data.local.SloRuleEntity
import com.example.data.model.ParsedPluginManifest
import com.example.data.model.PluginManifestParser
import com.example.data.model.RouteStep
import com.example.security.PluginSecurityManager
import org.json.JSONArray
import org.json.JSONObject

data class StdioServerEntry(
    val name: String,
    val command: String,
    val args: List<String>,
    val env: Map<String, String>,
)

data class BundleImportAnalysis(
    val manifests: List<ParsedPluginManifest>,
    val routes: List<RoutingRuleEntity>,
    val policies: List<PolicyRuleEntity> = emptyList(),
    val sloRules: List<SloRuleEntity> = emptyList(),
    val stdioEntries: List<StdioServerEntry> = emptyList(),
    val signatureValid: Boolean? = null,
    val workspaceName: String = "",
)

object HubConfigPortability {
    const val SIGNED_PROFILE_SCHEMA = "mcp-hub-signed-profile/v1"

    /**
     * Generates standard desktop-compatible mcpServers JSON snippet plus hub plugins & routing rules.
     * Deliberately strips plaintext secrets/API keys so exported files are safe to share.
     */
    fun exportBundleJson(
        port: Int,
        plugins: List<PluginEntity>,
        routes: List<RoutingRuleEntity>,
    ): String = buildCoreBundleJson(port, plugins, routes, emptyList(), emptyList(), "").toString(2)

    /**
     * Exports an HMAC-SHA256 signed multi-device workspace bundle containing plugins,
     * routes, Zero-Trust policies, and SLO rules (secrets stripped).
     */
    fun exportSignedWorkspaceBundle(
        port: Int,
        plugins: List<PluginEntity>,
        routes: List<RoutingRuleEntity>,
        policies: List<PolicyRuleEntity>,
        sloRules: List<SloRuleEntity>,
        workspaceName: String,
        signingSecret: String,
    ): String {
        val payloadObj = buildCoreBundleJson(port, plugins, routes, policies, sloRules, workspaceName)
        val canonical = payloadObj.toString()
        val sig = PluginSecurityManager.computeHmacSha256(signingSecret, canonical)
        return JSONObject().apply {
            put("schema", SIGNED_PROFILE_SCHEMA)
            put("workspaceName", workspaceName)
            put("signedAtMs", System.currentTimeMillis())
            put("algorithm", "HMAC-SHA256")
            put("payload", payloadObj)
            put("signature", sig)
        }.toString(2)
    }

    private fun buildCoreBundleJson(
        port: Int,
        plugins: List<PluginEntity>,
        routes: List<RoutingRuleEntity>,
        policies: List<PolicyRuleEntity>,
        sloRules: List<SloRuleEntity>,
        workspaceName: String,
    ): JSONObject {
        val mcpServers = JSONObject()
        val hubPlugins = JSONArray()

        plugins.filter { !it.isBuiltIn }.forEach { p ->
            if (p.endpointUrl.startsWith("http")) {
                mcpServers.put(
                    p.id,
                    JSONObject().apply {
                        put("url", p.endpointUrl)
                        put("transport", p.transport)
                    },
                )
            }
            hubPlugins.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("version", p.version)
                    put("description", p.description)
                    put("vendor", p.vendor)
                    put("transport", p.transport)
                    put("endpoint", p.endpointUrl)
                    put("authType", p.authType)
                    put("authHeaderName", p.authHeaderName)
                    put("scopes", JSONArray(p.requestedScopesCsv.split(",").filter { it.isNotBlank() }))
                },
            )
        }

        mcpServers.put(
            "mcp_master_hub",
            JSONObject().apply {
                put("url", "http://127.0.0.1:$port/mcp")
                put("transport", "STREAMABLE_HTTP")
            },
        )

        val routesArr = JSONArray()
        routes.forEach { r ->
            routesArr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("description", r.description)
                    put("triggerType", r.triggerType)
                    put("triggerKey", r.triggerKey)
                    put("sourcePluginId", r.sourcePluginId)
                    put("enabled", r.enabled)
                    put("steps", JSONArray(r.stepsJson))
                },
            )
        }

        val policiesArr = JSONArray()
        policies.forEach { pol ->
            policiesArr.put(
                JSONObject().apply {
                    put("id", pol.id)
                    put("name", pol.name)
                    put("ruleType", pol.ruleType)
                    put("targetPattern", pol.targetPattern)
                    put("ruleValue", pol.ruleValue)
                    put("workspaceId", pol.workspaceId)
                    put("enabled", pol.enabled)
                },
            )
        }

        val sloArr = JSONArray()
        sloRules.forEach { s ->
            sloArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("pluginId", s.pluginId)
                    put("maxErrorRatePct", s.maxErrorRatePct)
                    put("maxP95Ms", s.maxP95Ms)
                    put("enabled", s.enabled)
                },
            )
        }

        return JSONObject().apply {
            put("schema", PluginManifestParser.SCHEMA_VERSION)
            if (workspaceName.isNotBlank()) put("workspaceName", workspaceName)
            put("exportedAtMs", System.currentTimeMillis())
            put("mcpServers", mcpServers)
            put("plugins", hubPlugins)
            put("routingRules", routesArr)
            if (policiesArr.length() > 0) put("policies", policiesArr)
            if (sloArr.length() > 0) put("sloRules", sloArr)
        }
    }

    fun buildDesktopMcpServersSnippet(port: Int, bootstrapToken: String): String {
        val tokenHint = bootstrapToken.ifBlank { "<BOOTSTRAP_TOKEN>" }
        return JSONObject().apply {
            put(
                "mcpServers",
                JSONObject().put(
                    "mcp-master-hub",
                    JSONObject().apply {
                        put("url", "http://127.0.0.1:$port/mcp")
                        put(
                            "headers",
                            JSONObject().put("Authorization", "Bearer $tokenHint"),
                        )
                    },
                ),
            )
        }.toString(2)
    }

    /**
     * Generates a ready-to-run Streamable HTTP + Bearer Auth bridge script so desktop/Termux
     * stdio MCP servers can connect safely to Android-MCP-Hub--Runixlabs over HTTP/LAN.
     */
    fun generateStdioHttpBridgeScript(
        entry: StdioServerEntry,
        port: Int = 8787,
    ): String {
        val cmdJson = JSONArray(listOf(entry.command) + entry.args).toString()
        val envLines = entry.env.entries.joinToString("\n") { (k, v) ->
            "    \"$k\": \"${v.replace("\\", "\\\\").replace("\"", "\\\"")}\","
        }
        return """
            #!/usr/bin/env python3
            \"\"\"Android-MCP-Hub--Runixlabs Stdio -> Streamable HTTP Bridge for '${entry.name}'.
            Run on desktop or Termux, then register http://<HOST>:$port/mcp in Android-MCP-Hub--Runixlabs.
            Set BRIDGE_TOKEN env var before starting (never hardcode real secrets).
            \"\"\"
            import hashlib, hmac, json, os, subprocess, threading
            from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

            PORT = int(os.environ.get("BRIDGE_PORT", "$port"))
            TOKEN = os.environ.get("BRIDGE_TOKEN", "")
            CMD = $cmdJson
            EXTRA_ENV = {
            $envLines
            }

            env = dict(os.environ)
            env.update(EXTRA_ENV)
            proc = subprocess.Popen(
                CMD,
                stdin=subprocess.PIPE,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                text=True,
                bufsize=1,
                env=env,
            )
            lock = threading.Lock()

            class Handler(BaseHTTPRequestHandler):
                def do_POST(self):
                    if TOKEN:
                        auth = self.headers.get("Authorization", "")
                        if not hmac.compare_digest(auth, f"Bearer {TOKEN}"):
                            self.send_response(401)
                            self.end_headers()
                            self.wfile.write(b'{"error":"Unauthorized"}')
                            return
                    length = int(self.headers.get("Content-Length", "0"))
                    body = self.rfile.read(length).decode("utf-8")
                    if self.path == "/health":
                        self.send_response(200)
                        self.send_header("Content-Type", "application/json")
                        self.end_headers()
                        self.wfile.write(json.dumps({"ok": proc.poll() is None, "server": "${entry.name}"}).encode())
                        return
                    with lock:
                        proc.stdin.write(body.strip() + "\n")
                        proc.stdin.flush()
                        line = proc.stdout.readline() or '{"jsonrpc":"2.0","error":{"code":-32603,"message":"Empty stdout"}}'
                    digest = hashlib.sha256(line.encode("utf-8")).hexdigest()
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("X-Payload-SHA256", digest)
                    self.end_headers()
                    self.wfile.write(line.encode("utf-8"))

            if __name__ == "__main__":
                print(f"Bridging '${entry.name}' on http://127.0.0.1:{PORT}/mcp")
                ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
        """.trimIndent()
    }

    fun analyzeImportedBundle(
        rawJson: String,
        verifySecret: String? = null,
    ): Result<BundleImportAnalysis> = runCatching {
        val outer = JSONObject(rawJson.trim())
        var signatureValid: Boolean? = null
        var workspaceName = outer.optString("workspaceName", "")

        val root = if (outer.optString("schema") == SIGNED_PROFILE_SCHEMA && outer.has("payload")) {
            val payloadObj = outer.getJSONObject("payload")
            val sig = outer.optString("signature", "")
            if (!verifySecret.isNullOrBlank()) {
                val expected = PluginSecurityManager.computeHmacSha256(verifySecret, payloadObj.toString())
                signatureValid = PluginSecurityManager.constantTimeEquals(expected, sig)
            } else {
                signatureValid = false
            }
            if (workspaceName.isBlank()) workspaceName = payloadObj.optString("workspaceName", "")
            payloadObj
        } else {
            outer
        }

        val manifests = mutableListOf<ParsedPluginManifest>()
        val routes = mutableListOf<RoutingRuleEntity>()
        val policies = mutableListOf<PolicyRuleEntity>()
        val slos = mutableListOf<SloRuleEntity>()
        val stdioEntries = mutableListOf<StdioServerEntry>()

        val pluginsArr = root.optJSONArray("plugins")
        if (pluginsArr != null) {
            for (i in 0 until pluginsArr.length()) {
                PluginManifestParser.parse(pluginsArr.getJSONObject(i).toString(), "Config Import")
                    .getOrNull()?.let { manifests.add(it) }
            }
        }

        val mcpServers = root.optJSONObject("mcpServers")
        if (mcpServers != null) {
            mcpServers.keys().forEach { key ->
                if (key == "mcp_master_hub" || key == "mcp-master-hub") return@forEach
                val srv = mcpServers.optJSONObject(key) ?: return@forEach
                val url = srv.optString("url")
                val command = srv.optString("command").trim()
                if (url.isNotBlank() && manifests.none { it.id == key }) {
                    val obj = JSONObject().apply {
                        put("id", key)
                        put("name", key.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() })
                        put("endpoint", url)
                        put("transport", srv.optString("transport", "STREAMABLE_HTTP"))
                    }
                    PluginManifestParser.parse(obj.toString(), "mcpServers Import")
                        .getOrNull()?.let { manifests.add(it) }
                } else if (command.isNotBlank()) {
                    val argsArr = srv.optJSONArray("args")
                    val argsList = buildList {
                        if (argsArr != null) {
                            for (i in 0 until argsArr.length()) add(argsArr.optString(i))
                        }
                    }
                    val envObj = srv.optJSONObject("env")
                    val envMap = buildMap {
                        if (envObj != null) {
                            envObj.keys().forEach { ek -> put(ek, envObj.optString(ek)) }
                        }
                    }
                    stdioEntries.add(StdioServerEntry(key, command, argsList, envMap))
                }
            }
        }

        if (manifests.isEmpty() && stdioEntries.isEmpty() && root.has("name") && (root.has("endpoint") || root.has("endpointUrl"))) {
            PluginManifestParser.parse(rawJson, "Manifest Import").getOrNull()?.let { manifests.add(it) }
        }

        val routesArr = root.optJSONArray("routingRules")
        if (routesArr != null) {
            for (i in 0 until routesArr.length()) {
                val obj = routesArr.getJSONObject(i)
                val stepsRaw = obj.optJSONArray("steps")?.toString() ?: "[]"
                if (RouteStep.listFromJson(stepsRaw).isNotEmpty()) {
                    routes.add(
                        RoutingRuleEntity(
                            id = obj.optString("id", "route_${System.nanoTime()}"),
                            name = obj.optString("name", "Imported Route"),
                            description = obj.optString("description", ""),
                            triggerType = obj.optString("triggerType", "MANUAL"),
                            triggerKey = obj.optString("triggerKey", ""),
                            sourcePluginId = obj.optString("sourcePluginId", "hub_core"),
                            stepsJson = stepsRaw,
                            enabled = obj.optBoolean("enabled", true),
                        ),
                    )
                }
            }
        }

        val policiesArr = root.optJSONArray("policies")
        if (policiesArr != null) {
            for (i in 0 until policiesArr.length()) {
                val p = policiesArr.getJSONObject(i)
                policies.add(
                    PolicyRuleEntity(
                        id = p.optString("id", "pol_${System.nanoTime()}"),
                        name = p.optString("name", "Imported Policy"),
                        ruleType = p.optString("ruleType", "HOST_ALLOWLIST"),
                        targetPattern = p.optString("targetPattern", "*"),
                        ruleValue = p.optString("ruleValue", ""),
                        workspaceId = p.optString("workspaceId", "all"),
                        enabled = p.optBoolean("enabled", false),
                    ),
                )
            }
        }

        val sloArr = root.optJSONArray("sloRules")
        if (sloArr != null) {
            for (i in 0 until sloArr.length()) {
                val s = sloArr.getJSONObject(i)
                slos.add(
                    SloRuleEntity(
                        id = s.optString("id", "slo_${System.nanoTime()}"),
                        name = s.optString("name", "Imported SLO"),
                        pluginId = s.optString("pluginId", "*"),
                        maxErrorRatePct = s.optInt("maxErrorRatePct", 10),
                        maxP95Ms = s.optLong("maxP95Ms", 1000L),
                        enabled = s.optBoolean("enabled", true),
                    ),
                )
            }
        }

        BundleImportAnalysis(
            manifests = manifests,
            routes = routes,
            policies = policies,
            sloRules = slos,
            stdioEntries = stdioEntries,
            signatureValid = signatureValid,
            workspaceName = workspaceName,
        )
    }

    fun parseImportedBundle(rawJson: String): Result<Pair<List<ParsedPluginManifest>, List<RoutingRuleEntity>>> =
        analyzeImportedBundle(rawJson).map { it.manifests to it.routes }
}
