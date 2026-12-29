package com.example

import com.example.data.local.PluginEntity
import com.example.data.local.PolicyRuleEntity
import com.example.data.local.RoutingRuleEntity
import com.example.data.local.SloRuleEntity
import com.example.data.model.RouteStep
import com.example.performance.JsonSecurityAndSchemaGate
import com.example.protocol.DiffKind
import com.example.protocol.HubConfigPortability
import com.example.protocol.JsonDiffUtil
import com.example.protocol.StdioServerEntry
import com.example.security.CircuitState
import com.example.security.OAuthPkceManager
import com.example.security.PolicyEngine
import com.example.security.PolicyRuleType
import com.example.security.RateLimiterAndGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HubCoreLogicTest {

    @Test
    fun `policy engine enforces deny allowlist window lease and hitl approval`() {
        val deny = PolicyRuleEntity(
            id = "p1",
            name = "Block Relay Delete",
            ruleType = PolicyRuleType.DENY_TOOL.name,
            targetPattern = "http_relay",
            ruleValue = "",
            workspaceId = "all",
            enabled = true,
        )
        val denyRes = PolicyEngine.evaluate(listOf(deny), "default", "hub_core", "http_relay", "{}")
        assertFalse(denyRes.allowed)
        assertFalse(denyRes.requiresApproval)

        val hostAllow = PolicyRuleEntity(
            id = "p2",
            name = "Corp Hosts Only",
            ruleType = PolicyRuleType.HOST_ALLOWLIST.name,
            targetPattern = "http_relay",
            ruleValue = "example.com,api.trusted.org",
            workspaceId = "default",
            enabled = true,
        )
        assertTrue(
            PolicyEngine.evaluate(
                listOf(hostAllow),
                "default",
                "hub_core",
                "http_relay",
                """{"url":"https://sub.api.trusted.org/v1"}""",
            ).allowed,
        )
        assertFalse(
            PolicyEngine.evaluate(
                listOf(hostAllow),
                "default",
                "hub_core",
                "http_relay",
                """{"url":"https://evil.example.net/exfil"}""",
            ).allowed,
        )

        val calNoon = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
        }.timeInMillis
        val calNight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 0)
        }.timeInMillis
        val windowRule = PolicyRuleEntity(
            id = "p3",
            name = "Business Hours",
            ruleType = PolicyRuleType.TIME_WINDOW.name,
            targetPattern = "*",
            ruleValue = "09-18",
            workspaceId = "all",
            enabled = true,
        )
        assertTrue(PolicyEngine.evaluate(listOf(windowRule), "default", "hub_core", "ping", "{}", calNoon).allowed)
        assertFalse(PolicyEngine.evaluate(listOf(windowRule), "default", "hub_core", "ping", "{}", calNight).allowed)

        val expiredLease = PolicyRuleEntity(
            id = "p4",
            name = "Short Lease",
            ruleType = PolicyRuleType.CAPABILITY_LEASE.name,
            targetPattern = "kv_write",
            ruleValue = "",
            workspaceId = "all",
            expiresAtMs = 1_000L,
            enabled = true,
        )
        assertFalse(PolicyEngine.evaluate(listOf(expiredLease), "default", "hub_core", "kv_write", "{}", 2_000L).allowed)
        assertTrue(PolicyEngine.evaluate(listOf(expiredLease), "default", "hub_core", "kv_write", "{}", 500L).allowed)

        val hitl = PolicyRuleEntity(
            id = "p5",
            name = "Manual Gate",
            ruleType = PolicyRuleType.REQUIRE_APPROVAL.name,
            targetPattern = "http_relay",
            ruleValue = "",
            workspaceId = "all",
            enabled = true,
        )
        val hitlRes = PolicyEngine.evaluate(listOf(hitl), "default", "hub_core", "http_relay", "{}")
        assertFalse(hitlRes.allowed)
        assertTrue(hitlRes.requiresApproval)
    }

    @Test
    fun `rate limiter circuit breaker and replay nonce guard work accurately`() {
        val pluginId = "test_cb_plugin_${System.nanoTime()}"
        val t0 = 1_000_000L

        assertTrue(RateLimiterAndGuard.allowRequest(pluginId, maxPerMinute = 2, nowMs = t0))
        assertTrue(RateLimiterAndGuard.allowRequest(pluginId, maxPerMinute = 2, nowMs = t0 + 100))
        assertFalse(RateLimiterAndGuard.allowRequest(pluginId, maxPerMinute = 2, nowMs = t0 + 200))
        assertTrue(RateLimiterAndGuard.allowRequest(pluginId, maxPerMinute = 2, nowMs = t0 + 61_000L))

        assertEquals(CircuitState.CLOSED, RateLimiterAndGuard.circuitState(pluginId, t0))
        repeat(RateLimiterAndGuard.CIRCUIT_BREAKER_THRESHOLD - 1) {
            assertFalse(RateLimiterAndGuard.recordOutcome(pluginId, success = false, nowMs = t0))
        }
        assertTrue(RateLimiterAndGuard.recordOutcome(pluginId, success = false, nowMs = t0))
        assertEquals(CircuitState.OPEN, RateLimiterAndGuard.circuitState(pluginId, t0 + 1_000L))
        assertTrue(RateLimiterAndGuard.isCircuitOpen(pluginId, t0 + 1_000L))

        // After cooldown + max jitter (35s for first trip), enters HALF_OPEN
        assertFalse(RateLimiterAndGuard.isCircuitOpen(pluginId, t0 + 40_000L))
        assertEquals(CircuitState.HALF_OPEN, RateLimiterAndGuard.circuitState(pluginId, t0 + 40_000L))

        // Success closes the circuit
        assertFalse(RateLimiterAndGuard.recordOutcome(pluginId, success = true, nowMs = t0 + 40_100L))
        assertEquals(CircuitState.CLOSED, RateLimiterAndGuard.circuitState(pluginId, t0 + 40_100L))

        // forceClose resets tripped state
        repeat(RateLimiterAndGuard.CIRCUIT_BREAKER_THRESHOLD) {
            RateLimiterAndGuard.recordOutcome(pluginId, success = false, nowMs = t0)
        }
        assertEquals(CircuitState.OPEN, RateLimiterAndGuard.circuitState(pluginId, t0 + 100))
        RateLimiterAndGuard.forceClose(pluginId)
        assertEquals(CircuitState.CLOSED, RateLimiterAndGuard.circuitState(pluginId, t0 + 100))

        // Nonce replay + timestamp skew
        val nonce = "nonce_${System.nanoTime()}"
        assertTrue(RateLimiterAndGuard.validateNonceAndTimestamp(nonce, t0.toString(), t0))
        assertFalse(RateLimiterAndGuard.validateNonceAndTimestamp(nonce, t0.toString(), t0 + 1_000L))
        assertFalse(
            RateLimiterAndGuard.validateNonceAndTimestamp(
                "nonce_skew_${System.nanoTime()}",
                (t0 - RateLimiterAndGuard.NONCE_MAX_SKEW_MS - 10_000L).toString(),
                t0,
            ),
        )
    }

    @Test
    fun `json security schema ssrf and dlp gates detect violations`() {
        val deepJson = "{\"a\":".repeat(18) + "1" + "}".repeat(18)
        assertNotNull(JsonSecurityAndSchemaGate.checkJsonBomb(deepJson))
        assertNull(JsonSecurityAndSchemaGate.checkJsonBomb("""{"ok":true,"nested":{"v":1}}"""))

        val schema = """{"required":["url","retries"],"properties":{"url":{"type":"string"},"retries":{"type":"integer"}}}"""
        assertNull(JsonSecurityAndSchemaGate.validateAgainstSchema("""{"url":"https://example.com","retries":2}""", schema))
        assertNotNull(JsonSecurityAndSchemaGate.validateAgainstSchema("""{"url":"https://example.com"}""", schema))
        assertNotNull(JsonSecurityAndSchemaGate.validateAgainstSchema("""{"url":"https://example.com","retries":"two"}""", schema))

        assertTrue(JsonSecurityAndSchemaGate.isSsrfBlocked("http://169.254.169.254/latest/meta-data/"))
        assertTrue(JsonSecurityAndSchemaGate.isSsrfBlocked("http://metadata.google.internal/computeMetadata/v1/"))
        assertFalse(JsonSecurityAndSchemaGate.isSsrfBlocked("http://127.0.0.1:3847/mcp", allowLoopback = true))

        val findings = JsonSecurityAndSchemaGate.scanDlpFindings("SSN 123-45-6789 and -----BEGIN RSA PRIVATE KEY-----")
        assertTrue(findings.contains("SSN"))
        assertTrue(findings.contains("PRIVATE_KEY"))
        assertTrue(JsonSecurityAndSchemaGate.scanDlpFindings("clean telemetry payload").isEmpty())
    }

    @Test
    fun `config portability detects stdio entries generates bridge and verifies signed bundle`() {
        val desktopJson = """
            {
              "mcpServers": {
                "android-priv-desktop-adb": {
                  "command": "npx",
                  "args": ["-y", "adb-mcp-server"],
                  "env": {"ADB_HOST": "127.0.0.1"}
                },
                "remote-http": {
                  "url": "https://mcp.example.com/mcp",
                  "transport": "STREAMABLE_HTTP"
                }
              }
            }
        """.trimIndent()
        val analysis = HubConfigPortability.analyzeImportedBundle(desktopJson).getOrThrow()
        assertEquals(1, analysis.stdioEntries.size)
        assertEquals("android-priv-desktop-adb", analysis.stdioEntries.first().name)
        assertEquals("npx", analysis.stdioEntries.first().command)
        assertEquals(listOf("-y", "adb-mcp-server"), analysis.stdioEntries.first().args)
        assertEquals("127.0.0.1", analysis.stdioEntries.first().env["ADB_HOST"])
        assertEquals(1, analysis.manifests.size)

        val script = HubConfigPortability.generateStdioHttpBridgeScript(
            StdioServerEntry("demo-srv", "python3", listOf("srv.py"), mapOf("MODE" to "safe")),
            port = 8799,
        )
        assertTrue(script.contains("ThreadingHTTPServer"))
        assertTrue(script.contains("BRIDGE_TOKEN"))
        assertTrue(script.contains("8799"))

        val plugin = PluginEntity(
            id = "ext_demo",
            name = "Demo External",
            version = "1.0.0",
            description = "Demo",
            vendor = "Test",
            transport = "STREAMABLE_HTTP",
            endpointUrl = "https://mcp.example.com/mcp",
            authType = "BEARER",
            authHeaderName = "Authorization",
            authSecretValue = "",
            trustStatus = "TRUSTED",
            connectionStatus = "CONNECTED",
            requestedScopesCsv = "kv:read",
            approvedScopesCsv = "kv:read",
            isBuiltIn = false,
        )
        val route = RoutingRuleEntity(
            id = "r_demo",
            name = "Demo Route",
            description = "Test route",
            triggerType = "MANUAL",
            triggerKey = "",
            sourcePluginId = "hub_core",
            stepsJson = RouteStep.listToJson(
                listOf(RouteStep("s1", "Ping", "hub_core", "hub_status", "{}")),
            ),
            enabled = true,
        )
        val policy = PolicyRuleEntity(
            id = "pol_demo",
            name = "Approve Relay",
            ruleType = PolicyRuleType.REQUIRE_APPROVAL.name,
            targetPattern = "http_relay",
            ruleValue = "",
            workspaceId = "all",
            enabled = true,
        )
        val slo = SloRuleEntity(
            id = "slo_demo",
            name = "Latency SLO",
            pluginId = "ext_demo",
            maxErrorRatePct = 5,
            maxP95Ms = 800L,
            enabled = true,
        )

        val secret = "hub-signing-secret-123"
        val signedBundle = HubConfigPortability.exportSignedWorkspaceBundle(
            port = 3847,
            plugins = listOf(plugin),
            routes = listOf(route),
            policies = listOf(policy),
            sloRules = listOf(slo),
            workspaceName = "prod-workspace",
            signingSecret = secret,
        )

        val verified = HubConfigPortability.analyzeImportedBundle(signedBundle, verifySecret = secret).getOrThrow()
        assertEquals(true, verified.signatureValid)
        assertEquals("prod-workspace", verified.workspaceName)
        assertEquals(1, verified.manifests.size)
        assertEquals(1, verified.routes.size)
        assertEquals(1, verified.policies.size)
        assertEquals(1, verified.sloRules.size)

        val tampered = signedBundle.replace("prod-workspace", "evil-workspace")
        val badVerify = HubConfigPortability.analyzeImportedBundle(tampered, verifySecret = secret).getOrThrow()
        assertEquals(false, badVerify.signatureValid)
    }

    @Test
    fun `json diff util classifies same added removed and changed fields`() {
        val left = """{"status":"ok","count":1,"oldField":"x","nested":{"a":1}}"""
        val right = """{"status":"ok","count":2,"newField":"y","nested":{"a":1,"b":3}}"""
        val diffs = JsonDiffUtil.diff(left, right).associateBy { it.path }

        assertEquals(DiffKind.SAME, diffs["status"]?.kind)
        assertEquals(DiffKind.CHANGED, diffs["count"]?.kind)
        assertEquals(DiffKind.REMOVED, diffs["oldField"]?.kind)
        assertEquals(DiffKind.ADDED, diffs["newField"]?.kind)
        assertEquals(DiffKind.SAME, diffs["nested.a"]?.kind)
        assertEquals(DiffKind.ADDED, diffs["nested.b"]?.kind)
    }

    @Test
    fun `oauth pkce generates url safe verifier s256 challenge and authorize url`() {
        val verifier = OAuthPkceManager.generateCodeVerifier()
        val challenge = OAuthPkceManager.computeS256Challenge(verifier)
        assertTrue(verifier.length >= 43)
        assertFalse(verifier.contains("="))
        assertFalse(verifier.contains("+"))
        assertFalse(verifier.contains("/"))
        assertFalse(challenge.contains("="))
        assertEquals(challenge, OAuthPkceManager.computeS256Challenge(verifier))

        val url = OAuthPkceManager.buildAuthorizeUrlPure(
            authEndpoint = "https://auth.example.com/authorize",
            clientId = "mcp-hub-client",
            scope = "read",
            state = "state123",
            codeChallenge = challenge,
        )
        assertTrue(url.contains("code_challenge=$challenge"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("redirect_uri=${OAuthPkceManager.DEFAULT_REDIRECT_URI}"))
        assertTrue(url.contains("state=state123"))
    }

    @Test
    fun `route step preserves saga compensation fields across json roundtrip`() {
        val original = listOf(
            RouteStep(
                id = "step_1",
                label = "Reserve Slot",
                targetPluginId = "ext_api",
                targetToolName = "reserve",
                argumentsTemplateJson = """{"id":42}""",
                outputKey = "reservation",
                conditionContains = "ok",
                maxRetries = 2,
                parallelGroup = 1,
                compensationPluginId = "ext_api",
                compensationToolName = "release",
                compensationArgsJson = """{"id":42,"reason":"rollback"}""",
            ),
        )
        val encoded = RouteStep.listToJson(original)
        val decoded = RouteStep.listFromJson(encoded)
        assertEquals(1, decoded.size)
        assertEquals("ext_api", decoded.first().compensationPluginId)
        assertEquals("release", decoded.first().compensationToolName)
        assertEquals("""{"id":42,"reason":"rollback"}""", decoded.first().compensationArgsJson)
        assertEquals(2, decoded.first().maxRetries)
        assertEquals(1, decoded.first().parallelGroup)
    }
}
