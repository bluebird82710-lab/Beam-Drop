package com.example.crypto

import android.util.Base64
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encryption engine using ephemeral ECDH (P-256), HKDF-SHA256 key derivation,
 * and authenticated AES-256-GCM chunked framing with per-chunk unique nonces and AAD binding.
 */
object E2eeEngine {
    private const val EC_CURVE = "secp256r1"
    private const val GCM_TAG_BITS = 128
    private const val NONCE_BYTES = 12
    private const val AES_KEY_BYTES = 32
    private val HKDF_INFO = "BeamDrop-E2EE-v1-AES256GCM".toByteArray(StandardCharsets.UTF_8)

    data class SessionKeys(
        val aesKey: SecretKey,
        val baseNonce: ByteArray,
        val sasCode: String,
        val fingerprint: String
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SessionKeys) return false
            return sasCode == other.sasCode &&
                fingerprint == other.fingerprint &&
                baseNonce.contentEquals(other.baseNonce)
        }

        override fun hashCode(): Int {
            var result = baseNonce.contentHashCode()
            result = 31 * result + sasCode.hashCode()
            result = 31 * result + fingerprint.hashCode()
            return result
        }
    }

    fun generateIdentityKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(EC_CURVE), SecureRandom())
        return generator.generateKeyPair()
    }

    fun encodePublicKey(publicKey: PublicKey): String {
        return Base64.encodeToString(publicKey.encoded, Base64.NO_WRAP)
    }

    fun decodePublicKey(base64Key: String): PublicKey {
        val bytes = Base64.decode(base64Key, Base64.NO_WRAP)
        val spec = X509EncodedKeySpec(bytes)
        return KeyFactory.getInstance("EC").generatePublic(spec)
    }

    fun fingerprintOf(publicKey: PublicKey): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKey.encoded)
        return digest.take(8).joinToString(":") { "%02X".format(it) }
    }

    fun deriveSessionKeys(localKeyPair: KeyPair, remotePublicKey: PublicKey, sessionSalt: ByteArray): SessionKeys {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localKeyPair.private)
        agreement.doPhase(remotePublicKey, true)
        val sharedSecret = agreement.generateSecret()

        val okm = hkdfSha256(sharedSecret, sessionSalt, HKDF_INFO, AES_KEY_BYTES + NONCE_BYTES + 4)
        val aesKeyBytes = okm.copyOfRange(0, AES_KEY_BYTES)
        val baseNonce = okm.copyOfRange(AES_KEY_BYTES, AES_KEY_BYTES + NONCE_BYTES)
        val sasInt = ByteBuffer.wrap(okm, AES_KEY_BYTES + NONCE_BYTES, 4).int and 0x7FFFFFFF
        val sasCode = "%06d".format(sasInt % 1_000_000)

        val combined = localKeyPair.public.encoded + remotePublicKey.encoded
        val sortedHash = MessageDigest.getInstance("SHA-256").digest(combined.sortedArray())
        val fingerprint = sortedHash.take(6).joinToString(":") { "%02X".format(it) }

        return SessionKeys(
            aesKey = SecretKeySpec(aesKeyBytes, "AES"),
            baseNonce = baseNonce,
            sasCode = sasCode,
            fingerprint = fingerprint
        )
    }

    fun encryptChunk(
        session: SessionKeys,
        transferId: String,
        chunkIndex: Long,
        plaintext: ByteArray,
        offset: Int = 0,
        length: Int = plaintext.size
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val nonce = deriveChunkNonce(session.baseNonce, chunkIndex)
        cipher.init(Cipher.ENCRYPT_MODE, session.aesKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(buildAad(transferId, chunkIndex))
        return cipher.doFinal(plaintext, offset, length)
    }

    fun decryptChunk(
        session: SessionKeys,
        transferId: String,
        chunkIndex: Long,
        ciphertextWithTag: ByteArray
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val nonce = deriveChunkNonce(session.baseNonce, chunkIndex)
        cipher.init(Cipher.DECRYPT_MODE, session.aesKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(buildAad(transferId, chunkIndex))
        return cipher.doFinal(ciphertextWithTag)
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(64 * 1024).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Prevents directory traversal by stripping separators, relative path segments, and
     * control characters from peer-provided filenames.
     */
    fun sanitizeFileName(rawName: String): String {
        val stripped = rawName
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("[\\u0000-\\u001F\\u007F:*?\"<>|]"), "_")
            .trim()
            .trim('.')
        val safe = if (stripped.isEmpty() || stripped == "." || stripped == "..") {
            "beamdrop_${System.currentTimeMillis()}"
        } else {
            stripped.take(180)
        }
        return safe
    }

    /**
     * Resolves a destination file inside [baseDir] and enforces canonical containment.
     */
    fun resolveSafeDestinationFile(baseDir: File, rawFileName: String): File {
        if (!baseDir.exists()) {
            baseDir.mkdirs()
        }
        val safeName = sanitizeFileName(rawFileName)
        val candidate = File(baseDir, safeName)
        val baseCanonical = baseDir.canonicalPath + File.separator
        val candidateCanonical = candidate.canonicalPath
        require(candidateCanonical.startsWith(baseCanonical)) {
            "Rejected unsafe file destination outside vault directory"
        }
        return candidate
    }

    private fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val nonce = baseNonce.copyOf(NONCE_BYTES)
        val indexBytes = ByteBuffer.allocate(8).putLong(chunkIndex).array()
        for (i in 0 until 8) {
            nonce[NONCE_BYTES - 8 + i] = (nonce[NONCE_BYTES - 8 + i].toInt() xor indexBytes[i].toInt()).toByte()
        }
        return nonce
    }

    private fun buildAad(transferId: String, chunkIndex: Long): ByteArray {
        val idBytes = transferId.toByteArray(StandardCharsets.UTF_8)
        return ByteBuffer.allocate(idBytes.size + 8)
            .put(idBytes)
            .putLong(chunkIndex)
            .array()
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, outputLength: Int): ByteArray {
        val prkMac = Mac.getInstance("HmacSHA256")
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        prkMac.init(SecretKeySpec(actualSalt, "HmacSHA256"))
        val prk = prkMac.doFinal(ikm)

        val okm = ByteArray(outputLength)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < outputLength) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val copyLen = minOf(t.size, outputLength - offset)
            System.arraycopy(t, 0, okm, offset, copyLen)
            offset += copyLen
            counter++
        }
        return okm
    }
}
