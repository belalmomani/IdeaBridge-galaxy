package com.ideabridge.app.engine

import java.nio.CharBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * PBKDF2-HMAC-SHA256 (RFC 8018) بلا اعتماد على إصدار أندرويد (متوفر في كل الإصدارات).
 * يدعم مفتاحًا حتى 32 بايت (كتلة واحدة)، وهو كل ما نحتاجه لمفتاح AES-256.
 */
object Pbkdf2 {
    fun hmacSha256(password: ByteArray, salt: ByteArray, iterations: Int, keyLength: Int = 32): ByteArray {
        require(iterations >= 1) { "iterations must be >= 1" }
        require(keyLength in 1..32) { "keyLength must be 1..32" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val t = u.copyOf()
        for (i in 2..iterations) {
            u = mac.doFinal(u)
            for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
        }
        return t.copyOf(keyLength)
    }

    fun toBytes(password: CharArray): ByteArray {
        val buffer = Charsets.UTF_8.encode(CharBuffer.wrap(password))
        val out = ByteArray(buffer.remaining())
        buffer.get(out)
        return out
    }
}
