package com.example.security

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit

data class PendingOAuthSession(
    val pluginId: String,
    val clientId: String,
    val tokenEndpoint: String,
    val redirectUri: String,
    val codeVerifier: String,
    val state: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

/**
 * RFC 7636 OAuth 2.1 + PKCE (S256) flow helper for remote MCP servers.
 * Launches system browser via ACTION_VIEW and exchanges authorization codes on
 * mcphub://oauth/callback without requiring embedded WebViews or broad permissions.
 */
object OAuthPkceManager {
    const val DEFAULT_REDIRECT_URI = "mcphub://oauth/callback"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var pendingSession: PendingOAuthSession? = null

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeS256Challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun startPkceFlow(
        pluginId: String,
        authEndpoint: String,
        tokenEndpoint: String,
        clientId: String,
        scope: String,
    ): String {
        val verifier = generateCodeVerifier()
        val challenge = computeS256Challenge(verifier)
        val state = generateCodeVerifier().take(24)
        pendingSession = PendingOAuthSession(
            pluginId = pluginId,
            clientId = clientId,
            tokenEndpoint = tokenEndpoint,
            redirectUri = DEFAULT_REDIRECT_URI,
            codeVerifier = verifier,
            state = state,
        )
        return Uri.parse(authEndpoint.trim()).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId.trim())
            .appendQueryParameter("redirect_uri", DEFAULT_REDIRECT_URI)
            .appendQueryParameter("scope", scope.trim().ifBlank { "read" })
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()
    }

    suspend fun handleCallback(code: String, state: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val session = pendingSession ?: return@withContext Result.failure(IllegalStateException("No active OAuth PKCE session."))
        pendingSession = null
        if (!PluginSecurityManager.constantTimeEquals(session.state, state)) {
            return@withContext Result.failure(SecurityException("OAuth state mismatch (CSRF guard)."))
        }
        if (System.currentTimeMillis() - session.createdAtMs > 600_000L) {
            return@withContext Result.failure(IllegalStateException("OAuth session expired (>10m)."))
        }
        runCatching {
            val form = FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", session.redirectUri)
                .add("client_id", session.clientId)
                .add("code_verifier", session.codeVerifier)
                .build()
            val req = Request.Builder()
                .url(session.tokenEndpoint)
                .header("Accept", "application/json")
                .post(form)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Token exchange failed (HTTP ${resp.code}): ${raw.take(180)}")
                val obj = JSONObject(raw)
                val accessToken = obj.optString("access_token")
                require(accessToken.isNotBlank()) { "Token response did not contain access_token." }
                session.pluginId to accessToken
            }
        }
    }

    fun buildAuthorizeUrlPure(
        authEndpoint: String,
        clientId: String,
        scope: String,
        state: String,
        codeChallenge: String,
        redirectUri: String = DEFAULT_REDIRECT_URI,
    ): String {
        val sep = if (authEndpoint.contains("?")) "&" else "?"
        return "$authEndpoint${sep}response_type=code&client_id=$clientId&redirect_uri=$redirectUri&scope=$scope&state=$state&code_challenge=$codeChallenge&code_challenge_method=S256"
    }
}
