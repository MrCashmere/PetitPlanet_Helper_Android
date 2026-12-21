package com.cashmere.svt.miyoushe

import java.security.MessageDigest
import java.security.SecureRandom

object MiyousheSign {
    private const val RANDOM_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val RANDOM_LENGTH = 6
    private const val NONCE_MIN = 100000
    private const val NONCE_MAX = 200000
    private val rng = SecureRandom()

    fun md5Hex(text: String): String {
        return try {
            val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
            buildString(digest.size * 2) {
                for (b in digest) {
                    val v = b.toInt() and 0xFF
                    if (v < 16) append('0')
                    append(v.toString(16))
                }
            }
        } catch (_: Throwable) {
            ""
        }
    }

    fun randomString(length: Int): String {
        val bytes = ByteArray(length)
        rng.nextBytes(bytes)
        return buildString(length) {
            for (b in bytes) {
                append(RANDOM_CHARS[(b.toInt() and 0xFF) % RANDOM_CHARS.length])
            }
        }
    }

    fun randomDeviceId(): String {
        val bytes = ByteArray(16)
        rng.nextBytes(bytes)
        return buildString(32) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                if (v < 16) append('0')
                append(v.toString(16).uppercase())
            }
        }
    }

    // Sort serialized key=value pairs as full strings so prefix keys (a vs ab) stay canonical.
    fun canonicalizeQuery(query: String): String {
        val stripped = query.removePrefix("?")
        if (stripped.isEmpty()) return ""
        return stripped.split('&').sorted().joinToString("&")
    }

    fun buildDs1(
        salt: String = ExternalApiConfig.ds1WebSalt,
        timestampSeconds: Long = System.currentTimeMillis() / 1000L,
        nonce: String = randomString(RANDOM_LENGTH)
    ): String {
        val digest = md5Hex("salt=$salt&t=$timestampSeconds&r=$nonce")
        return if (digest.isEmpty()) "" else "$timestampSeconds,$nonce,$digest"
    }

    fun buildDs2(
        query: String = "",
        body: String = "",
        salt: String = ExternalApiConfig.ds2Salt,
        timestampSeconds: Long = System.currentTimeMillis() / 1000L,
        nonce: Int = NONCE_MIN + rng.nextInt(NONCE_MAX - NONCE_MIN + 1)
    ): String {
        val q = canonicalizeQuery(query)
        val digest = md5Hex("salt=$salt&t=$timestampSeconds&r=$nonce&b=$body&q=$q")
        return if (digest.isEmpty()) "" else "$timestampSeconds,$nonce,$digest"
    }
}
