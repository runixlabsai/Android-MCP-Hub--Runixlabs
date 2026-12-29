package com.example.security

import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Mints and verifies short-lived HMAC-SHA256 expiring session tokens (JWT-like format).
 */
object SessionTokenManager {
    data class SessionToken(
        val token: String,
        val subject: String,
        val scope: String,
        val expiresAtMs: Long,
        val jti: String,
    )

    fun issueShortLivedToken(
        subject: String,
        scope: String,
        signingSecret: String,
        ttlMinutes: Int = 15,
    ): SessionToken {
        val now = System.currentTimeMillis()
        val exp = now + (ttlMinutes.coerceIn(1, 1440) * 60_000L)
        val jti = PluginSecurityManager.generateHex(8)
        val header = base64Url("""{"alg":"HS256","typ":"MCP-ST"}""")
        val payload = base64Url(
            JSONObject().apply {
                put("sub", subject)
                put("scope", scope)
                put("iat", now / 1000L)
                put("exp", exp / 1000L)
                put("jti", jti)
            }.toString(),
        )
        val sig = PluginSecurityManager.computeHmacSha256(signingSecret, "$header.$payload")
        return SessionToken("$header.$payload.$sig", subject, scope, exp, jti)
    }

    fun verifyToken(token: String, signingSecret: String): JSONObject? = runCatching {
        val parts = token.split(".")
        if (parts.size != 3) return null
        val expected = PluginSecurityManager.computeHmacSha256(signingSecret, "${parts[0]}.${parts[1]}")
        if (!PluginSecurityManager.constantTimeEquals(expected, parts[2])) return null
        val decoded = String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
        val obj = JSONObject(decoded)
        val expSec = obj.optLong("exp", 0L)
        if (System.currentTimeMillis() / 1000L > expSec) return null
        obj
    }.getOrNull()

    private fun base64Url(raw: String): String =
        Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

/**
 * Custom CA / mTLS PEM certificate trust builder for enterprise or self-hosted MCP endpoints.
 */
object MtlsHelper {
    data class CustomSslPair(val socketFactory: SSLSocketFactory, val trustManager: X509TrustManager)

    fun buildSslForCaPem(caPem: String): CustomSslPair? = runCatching {
        if (caPem.isBlank() || !caPem.contains("BEGIN CERTIFICATE")) return null
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(caPem.toByteArray(Charsets.UTF_8))) as X509Certificate
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("custom_ca", cert)
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        val tm = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
        CustomSslPair(ctx.socketFactory, tm)
    }.getOrNull()

    fun certFingerprint(caPem: String): String = runCatching {
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(caPem.toByteArray(Charsets.UTF_8))) as X509Certificate
        PluginSecurityManager.sha256Hex(cert.encoded.joinToString("") { "%02x".format(it) }).take(16)
    }.getOrDefault("")
}

/**
 * Password-encrypted full hub backup & restore using PBKDF2WithHmacSHA256 + AES-256-GCM.
 */
object EncryptedBackupManager {
    private const val ITERATIONS = 100_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12

    fun encryptBackup(plainJson: String, passphrase: String): String {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters." }
        val salt = ByteArray(SALT_LEN).apply { java.security.SecureRandom().nextBytes(this) }
        val iv = ByteArray(IV_LEN).apply { java.security.SecureRandom().nextBytes(this) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        return JSONObject().apply {
            put("format", "mcp-hub-encrypted-backup/v1")
            put("kdf", "PBKDF2WithHmacSHA256")
            put("iterations", ITERATIONS)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        }.toString(2)
    }

    fun decryptBackup(encryptedJson: String, passphrase: String): Result<String> = runCatching {
        val obj = JSONObject(encryptedJson.trim())
        require(obj.optString("format") == "mcp-hub-encrypted-backup/v1") { "Unrecognized backup format." }
        val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
        val ct = Base64.decode(obj.getString("ciphertext"), Base64.NO_WRAP)
        val iter = obj.optInt("iterations", ITERATIONS)
        val key = deriveKey(passphrase, salt, iter)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int = ITERATIONS): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}
