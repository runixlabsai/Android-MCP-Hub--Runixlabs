package com.example.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class IssuedPluginCredentials(
    val apiKeyPlain: String,
    val prefix: String,
    val apiKeyHash: String,
    val hmacSecret: String,
)

object PluginSecurityManager {
    private val secureRandom = SecureRandom()

    fun generateHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun generateBootstrapToken(): String = "mcph_boot_${generateHex(16)}"

    fun issueCredentials(): IssuedPluginCredentials {
        val raw = "mcph_${generateHex(18)}"
        val prefix = raw.take(12) + "…"
        val hash = sha256Hex(raw)
        val hmac = "hmac_${generateHex(20)}"
        return IssuedPluginCredentials(
            apiKeyPlain = raw,
            prefix = prefix,
            apiKeyHash = hash,
            hmacSecret = hmac,
        )
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8),
        )
    }

    fun computeHmacSha256(secret: String, payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(payload.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun verifyHmacSha256(secret: String, payload: String, providedHexSignature: String): Boolean {
        if (secret.isBlank() || providedHexSignature.isBlank()) return false
        val cleaned = providedHexSignature.removePrefix("sha256=").trim().lowercase()
        val expected = computeHmacSha256(secret, payload).lowercase()
        return constantTimeEquals(expected, cleaned)
    }

    fun parseScopesCsv(csv: String): Set<String> =
        csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun hasScope(approvedScopesCsv: String, requiredScope: String): Boolean {
        return parseScopesCsv(approvedScopesCsv).contains(requiredScope)
    }
}
