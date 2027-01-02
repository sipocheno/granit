package ru.granit.diary.data

import java.io.ByteArrayInputStream
import java.net.URL
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.SessionCredentials

class UpdateAndBackupTest {

    @Test
    fun isNewerVersionComparesSemverCorrectly() {
        assertTrue(UpdateChecker.isNewerVersion("v0.1.4", "0.1.3"))
        assertTrue(UpdateChecker.isNewerVersion("0.2.0", "0.1.9"))
        assertTrue(UpdateChecker.isNewerVersion("1.0", "0.9.9"))
        assertFalse(UpdateChecker.isNewerVersion("v0.1.4", "0.1.4"))
        assertFalse(UpdateChecker.isNewerVersion("0.1.3", "0.1.4"))
        assertFalse(UpdateChecker.isNewerVersion("v0.1.4-beta", "0.1.4"))
    }

    @Test
    fun sessionBackupRoundTripAndWrongPassword() {
        val original = SessionCredentials(
            providerId = PortalIds.SPB,
            cookies = mapOf("X-JWT-Token" to "sample-token", "session" to "abc123"),
            userAgent = "GranitTest/1.0",
            selectedStudentId = "student-42",
            isDemoMode = false,
            updatedAtEpochMillis = 1_700_000_000_000L,
            extras = mapOf("region" to "spb"),
        )
        val encrypted = SessionBackupCrypto.encrypt(original, "s3cr3t!")
        assertFalse(encrypted.contains("sample-token"))
        assertFalse(encrypted.contains("abc123"))

        val restored = SessionBackupCrypto.decrypt(encrypted, "s3cr3t!").getOrThrow()
        assertEquals(original.providerId, restored.providerId)
        assertEquals(original.cookies, restored.cookies)
        assertEquals(original.userAgent, restored.userAgent)
        assertEquals(original.selectedStudentId, restored.selectedStudentId)
        assertEquals(original.extras, restored.extras)

        val wrong = SessionBackupCrypto.decrypt(encrypted, "wrong-pass")
        assertTrue(wrong.isFailure)
    }

    @Test
    fun sha256ParsingAndComputationMatch() {
        val temp = kotlin.io.path.createTempFile("granit-sha", ".bin").toFile()
        try {
            temp.writeText("granit-test", Charsets.UTF_8)
            val hash = UpdateChecker.computeSha256Hex(temp)
            assertEquals(64, hash.length)
            assertEquals(hash, UpdateChecker.parseSha256Text("$hash  app-release.apk\n"))
            assertEquals(hash, UpdateChecker.parseSha256Text(hash.uppercase()))
            assertEquals(null, UpdateChecker.parseSha256Text("invalid-checksum"))
        } finally {
            temp.delete()
        }
    }

    @Test
    fun updateCheckerRejectsHttpDowngradeAndOversizedBody() {
        assertEquals("https", UpdateChecker.requireHttpsUrl("https://example.com/app.apk").protocol)
        assertThrows(IllegalStateException::class.java) {
            UpdateChecker.requireHttpsUrl("http://example.com/app.apk")
        }
        val base = URL("https://example.com/releases/latest")
        assertEquals(
            "https://example.com/files/app.apk",
            UpdateChecker.resolveRedirectUrl(base, "/files/app.apk").toString(),
        )
        assertThrows(IllegalStateException::class.java) {
            UpdateChecker.resolveRedirectUrl(base, "http://example.com/files/app.apk")
        }
        assertEquals(
            "abcd",
            UpdateChecker.readBoundedBytes(ByteArrayInputStream("abcd".toByteArray()), 4).toString(Charsets.UTF_8),
        )
        assertThrows(IllegalStateException::class.java) {
            UpdateChecker.readBoundedBytes(ByteArrayInputStream("abcde".toByteArray()), 4)
        }
    }
}
