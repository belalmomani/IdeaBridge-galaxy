package com.ideabridge.app.engine

import com.ideabridge.app.data.GalaxyEntity
import com.ideabridge.app.data.IdeaEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {
    private fun hex(b: ByteArray) = BackupCrypto.toHex(b)
    private val pw = "كلمة-مرور-قوية".toCharArray()
    private val fast = 1_000 // تكرارات قليلة لسرعة الاختبارات فقط

    @Test fun pbkdf2MatchesTheOfficialReferenceVectors() {
        val password = "password".toByteArray()
        val salt = "salt".toByteArray()
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", hex(Pbkdf2.hmacSha256(password, salt, 1)))
        assertEquals("ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43", hex(Pbkdf2.hmacSha256(password, salt, 2)))
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", hex(Pbkdf2.hmacSha256(password, salt, 4096)))
        assertEquals(
            "348c89dbcbd32b2f32d814b8116e84cf2b17347ebc1800181c4e2a1fb8dd53e1",
            hex(Pbkdf2.hmacSha256("passwordPASSWORDpassword".toByteArray(), "saltSALTsaltSALTsaltSALTsaltSALTsalt".toByteArray(), 4096)),
        )
    }

    @Test fun arabicPasswordsAreDerivedFromTheirUtf8Bytes() {
        val key = Pbkdf2.hmacSha256(Pbkdf2.toBytes(pw), ByteArray(16) { it.toByte() }, 1000)
        assertEquals("6e938e21e9a6031bede77f6930009fab29c36c28d8131a307f7d8b386141c1e2", hex(key))
    }

    @Test fun encryptThenDecryptReturnsTheExactOriginal() {
        val plain = "{\"notes\": [\"ملاحظة سرية جدًا\"]}"
        val envelope = BackupCrypto.encrypt(plain, pw, iterations = fast)
        assertEquals(BackupCrypto.DecryptResult.Ok(plain), BackupCrypto.decrypt(envelope, pw))
    }

    @Test fun theEncryptedFileDoesNotContainThePlainText() {
        val envelope = BackupCrypto.encrypt("ملاحظة سرية جدًا", pw, iterations = fast)
        assertFalse(envelope.contains("سرية"))
        assertTrue(BackupCrypto.isEncrypted(envelope))
        assertFalse(BackupCrypto.isEncrypted("{\"app\":\"IdeaBridge\",\"formatVersion\":1}"))
        assertFalse(BackupCrypto.isEncrypted("not json"))
    }

    @Test fun eachEncryptionUsesAFreshSaltAndIv() {
        val a = BackupCrypto.encrypt("نفس النص", pw, iterations = fast)
        val b = BackupCrypto.encrypt("نفس النص", pw, iterations = fast)
        assertNotEquals(a, b)
    }

    @Test fun aWrongPasswordIsRejected() {
        val envelope = BackupCrypto.encrypt("نص", pw, iterations = fast)
        assertEquals(BackupCrypto.DecryptResult.WrongPasswordOrCorrupt, BackupCrypto.decrypt(envelope, "كلمة-أخرى-خاطئة".toCharArray()))
        assertEquals(BackupCrypto.DecryptResult.WrongPasswordOrCorrupt, BackupCrypto.decrypt(envelope, CharArray(0)))
    }

    @Test fun tamperingWithTheCiphertextIsDetected() {
        val envelope = BackupCrypto.encrypt("نص مهم", pw, iterations = fast)
        val marker = "\"ciphertext\": \""
        val i = envelope.indexOf(marker) + marker.length
        val flipped = if (envelope[i] == '0') '1' else '0'
        val tampered = envelope.substring(0, i) + flipped + envelope.substring(i + 1)
        assertEquals(BackupCrypto.DecryptResult.WrongPasswordOrCorrupt, BackupCrypto.decrypt(tampered, pw))
    }

    @Test fun malformedOrUnsafeEnvelopesAreInvalidNotCrashes() {
        assertEquals(BackupCrypto.DecryptResult.Invalid, BackupCrypto.decrypt("not json", pw))
        assertEquals(BackupCrypto.DecryptResult.Invalid, BackupCrypto.decrypt("{}", pw))
        val envelope = BackupCrypto.encrypt("x", pw, iterations = fast)
        val hugeIterations = envelope.replace("\"iterations\": $fast", "\"iterations\": 2000000000")
        assertEquals(BackupCrypto.DecryptResult.Invalid, BackupCrypto.decrypt(hugeIterations, pw))
        val badHex = envelope.replace("\"salt\": \"", "\"salt\": \"zz")
        assertEquals(BackupCrypto.DecryptResult.Invalid, BackupCrypto.decrypt(badHex, pw))
    }

    @Test fun anEncryptedBackupIsRecognisedByTheParserAndRoundTripsThroughIt() {
        val plain = BackupJson.toJson(
            listOf(GalaxyEntity(1, "ملاحظاتي", 0, 10L)),
            listOf(IdeaEntity(1, "عنوان", "نص", 11L, 12L, 1)),
            emptyList(), 5L,
        )
        val envelope = BackupCrypto.encrypt(plain, pw, iterations = fast)
        assertTrue(BackupParser.parse(envelope) is BackupParser.Result.Encrypted)
        val decrypted = (BackupCrypto.decrypt(envelope, pw) as BackupCrypto.DecryptResult.Ok).plain
        val backup = (BackupParser.parse(decrypted) as BackupParser.Result.Ok).backup
        assertEquals(listOf("عنوان"), backup.notes.map { it.title })
    }
}
