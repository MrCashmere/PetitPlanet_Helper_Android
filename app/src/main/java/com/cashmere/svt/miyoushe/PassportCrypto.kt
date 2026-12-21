package com.cashmere.svt.miyoushe

import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher

object PassportCrypto {
    private const val MAX_PKCS1_BLOCK_BYTES = 117
    private val keyCache = ConcurrentHashMap<String, PublicKey>()

    fun encryptField(plain: String, publicKeyBase64: String = ExternalApiConfig.rsaPublicKey): String {
        val bytes = plain.toByteArray(Charsets.UTF_8)
        require(bytes.isNotEmpty()) { "待加密字段为空" }
        val key = publicKey(publicKeyBase64)
        val maxBytes = if (key is java.security.interfaces.RSAPublicKey) {
            (key.modulus.bitLength() / 8) - 11
        } else {
            MAX_PKCS1_BLOCK_BYTES
        }
        require(bytes.size <= maxBytes) { "字段长度超过加密上限" }
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return Base64.getEncoder().encodeToString(cipher.doFinal(bytes))
    }

    fun base64Utf8(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

    private fun publicKey(base64Spki: String): PublicKey {
        val normalized = base64Spki.trim()
        require(normalized.isNotEmpty() && !normalized.startsWith("PLACEHOLDER_")) { "尚未配置通行证公钥" }
        return keyCache.getOrPut(normalized) {
            val der = Base64.getDecoder().decode(normalized)
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
        }
    }
}
