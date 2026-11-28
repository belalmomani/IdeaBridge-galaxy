package com.ideabridge.app.engine

import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * تشفير اختياري لملف النسخة الاحتياطية: مفتاح AES-256 مشتق من كلمة المرور بـ PBKDF2-HMAC-SHA256،
 * وتشفير AES-GCM يكشف أي عبث أو كلمة مرور خاطئة. لا شيء يُرسَل إلى أي مكان، والكلمة لا تُحفظ.
 * إن نسيت الكلمة فلا طريقة لاسترجاع الملف.
 */
object BackupCrypto {
    const val ITERATIONS = 120_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KDF_NAME = "PBKDF2-HMAC-SHA256"
    const val MIN_PASSWORD_LENGTH = 8

    sealed interface DecryptResult {
        data class Ok(val plain: String) : DecryptResult
        data object WrongPasswordOrCorrupt : DecryptResult
        data object Invalid : DecryptResult
    }

    fun isEncrypted(text: String): Boolean = try {
        val o = JSONObject(text)
        o.optString("app") == "IdeaBridge" && o.optBoolean("encrypted", false)
    } catch (e: Exception) {
        false
    }

    fun encrypt(
        plain: String,
        password: CharArray,
        iterations: Int = ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ): String {
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val key = Pbkdf2.hmacSha256(Pbkdf2.toBytes(password), salt, iterations)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            return "{\n" +
                "  \"app\": \"IdeaBridge\",\n" +
                "  \"encrypted\": true,\n" +
                "  \"formatVersion\": ${BackupJson.FORMAT_VERSION},\n" +
                "  \"kdf\": \"$KDF_NAME\",\n" +
                "  \"iterations\": $iterations,\n" +
                "  \"salt\": \"${toHex(salt)}\",\n" +
                "  \"iv\": \"${toHex(iv)}\",\n" +
                "  \"ciphertext\": \"${toHex(cipherText)}\"\n" +
                "}\n"
        } finally {
            key.fill(0)
        }
    }

    fun decrypt(envelope: String, password: CharArray): DecryptResult {
        val o = try { JSONObject(envelope) } catch (e: Exception) { return DecryptResult.Invalid }
        if (o.optString("app") != "IdeaBridge" || !o.optBoolean("encrypted", false)) return DecryptResult.Invalid
        if (o.optInt("formatVersion", -1) != BackupJson.FORMAT_VERSION || o.optString("kdf") != KDF_NAME) return DecryptResult.Invalid
        val iterations = o.optInt("iterations", -1)
        if (iterations !in 1..MAX_ITERATIONS) return DecryptResult.Invalid // يمنع ملفًا مصنوعًا لتجميد الهاتف
        val salt = fromHex(o.optString("salt")) ?: return DecryptResult.Invalid
        val iv = fromHex(o.optString("iv")) ?: return DecryptResult.Invalid
        val cipherText = fromHex(o.optString("ciphertext")) ?: return DecryptResult.Invalid
        if (salt.isEmpty() || iv.size != IV_BYTES || cipherText.size < TAG_BITS / 8) return DecryptResult.Invalid
        if (password.isEmpty()) return DecryptResult.WrongPasswordOrCorrupt

        val key = Pbkdf2.hmacSha256(Pbkdf2.toBytes(password), salt, iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            DecryptResult.Ok(String(cipher.doFinal(cipherText), Charsets.UTF_8))
        } catch (e: GeneralSecurityException) {
            DecryptResult.WrongPasswordOrCorrupt // كلمة خاطئة أو ملف عُبث به: لا يمكن التمييز
        } finally {
            key.fill(0)
        }
    }

    private val HEX = "0123456789abcdef".toCharArray()

    internal fun toHex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(out)
    }

    internal fun fromHex(s: String): ByteArray? {
        if (s.length % 2 != 0) return null
        val out = ByteArray(s.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(s[2 * i], 16)
            val lo = Character.digit(s[2 * i + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}
