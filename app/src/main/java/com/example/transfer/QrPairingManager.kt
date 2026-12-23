package com.example.transfer

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Encodes and decodes zero-configuration QR pairing payloads containing local endpoint
 * info and the receiver's ephemeral ECDH public key.
 */
data class PairingPayload(
    val version: Int = 1,
    val ip: String,
    val port: Int,
    val deviceName: String,
    val publicKeyBase64: String,
    val fingerprint: String,
    val pin: String
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("v", version)
            put("ip", ip)
            put("port", port)
            put("name", deviceName.take(40))
            put("pk", publicKeyBase64)
            put("fp", fingerprint)
            put("pin", pin)
        }.toString()
    }

    companion object {
        fun parse(raw: String): PairingPayload? {
            return runCatching {
                val json = JSONObject(raw)
                val ip = json.getString("ip").trim()
                val port = json.getInt("port")
                if (!QrPairingManager.isAllowedLocalIpv4(ip) || port !in 1024..65535) {
                    return null
                }
                val pk = json.getString("pk").trim()
                if (pk.isBlank() || pk.length > 512) return null
                PairingPayload(
                    version = json.optInt("v", 1),
                    ip = ip,
                    port = port,
                    deviceName = json.optString("name", "BeamDrop Peer").take(40),
                    publicKeyBase64 = pk,
                    fingerprint = json.optString("fp", ""),
                    pin = json.optString("pin", "")
                )
            }.getOrNull()
        }
    }
}

object QrPairingManager {
    private val reader by lazy {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true
                )
            )
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        val darkColor = Color.rgb(11, 16, 22)
        val lightColor = Color.WHITE
        for (y in 0 until sizePx) {
            val rowOffset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[rowOffset + x] = if (matrix.get(x, y)) darkColor else lightColor
            }
        }
        return Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }

    fun decodeFromBitmap(bitmap: Bitmap): String? {
        return runCatching {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            reader.decodeWithState(binaryBitmap).text
        }.getOrNull().also {
            reader.reset()
        }
    }

    fun decodeFromYuv(data: ByteArray, width: Int, height: Int): String? {
        return runCatching {
            val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            reader.decodeWithState(binaryBitmap).text
        }.getOrNull().also {
            reader.reset()
        }
    }

    /**
     * Restricts QR pairing connections strictly to private LAN and Wi-Fi Direct link-local ranges.
     */
    fun isAllowedLocalIpv4(ip: String): Boolean {
        val parts = ip.split(".")
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val (a, b) = octets[0] to octets[1]
        return when {
            a == 10 -> true
            a == 192 && b == 168 -> true
            a == 172 && b in 16..31 -> true
            a == 169 && b == 254 -> true
            else -> false
        }
    }

    fun getLocalWifiIpAddress(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching "192.168.49.1"
            var fallback: String? = null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (!isAllowedLocalIpv4(ip)) continue
                        if (name.contains("p2p") || name.contains("wlan") || name.contains("ap")) {
                            return@runCatching ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback ?: "192.168.49.1"
        }.getOrDefault("192.168.49.1")
    }
}
