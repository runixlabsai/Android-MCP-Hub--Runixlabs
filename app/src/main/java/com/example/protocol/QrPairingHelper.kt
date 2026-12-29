package com.example.protocol

import android.graphics.Bitmap
import android.graphics.Color
import com.example.security.PluginSecurityManager
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject

/**
 * Generates crisp scannable pairing QR codes for instant onboarding of external CLIs and apps.
 */
object QrPairingHelper {
    fun buildPairingPayload(port: Int, bootstrapToken: String, workspaceId: String): String {
        val fingerprint = PluginSecurityManager.sha256Hex("mcphub:$port:$bootstrapToken").take(16)
        return JSONObject().apply {
            put("schema", "mcp-hub-pair/v1")
            put("endpoint", "http://127.0.0.1:$port/plugins/register")
            put("mcpUrl", "http://127.0.0.1:$port/mcp")
            put("workspace", workspaceId)
            put("bootstrapToken", bootstrapToken)
            put("fingerprint", fingerprint)
            put("expiresAtMs", System.currentTimeMillis() + 600_000L)
        }.toString()
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        bmp
    }.getOrNull()
}
