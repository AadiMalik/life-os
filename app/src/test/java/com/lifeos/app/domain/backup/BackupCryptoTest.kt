package com.lifeos.app.domain.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class BackupCryptoTest {
    private val pw = "Ammi1234".toCharArray()

    private fun seal(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        BackupCrypto.seal(out, pw.copyOf(), iterations = 10_000).use { it.write(data) }
        return out.toByteArray()
    }

    private fun open(sealed: ByteArray, password: CharArray = pw.copyOf()) = BackupCrypto.open(ByteArrayInputStream(sealed), password).readBytes()

    @Test fun roundTripsAnySize() {
        for (size in listOf(0, 1, BackupCrypto.CHUNK - 1, BackupCrypto.CHUNK, BackupCrypto.CHUNK + 1, 3 * BackupCrypto.CHUNK + 17)) {
            val data = Random(size).nextBytes(size)
            assertArrayEquals(data, open(seal(data)))
        }
    }

    @Test fun wrongPasswordAndDamageAreCaught() {
        val sealed = seal(Random(1).nextBytes(200_000))
        assertThrows(WrongPasswordException::class.java) { open(sealed, "wrong-pass".toCharArray()) }
        // A changed byte, a cut-off file, a dropped last chunk.
        assertThrows(WrongPasswordException::class.java) { open(sealed.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }) }
        assertThrows(WrongPasswordException::class.java) { open(sealed.copyOf(sealed.size - 10)) }
        val firstChunkEnd = BackupCrypto.MAGIC.size + 16 + 4 + 8 + 4 + BackupCrypto.CHUNK + 16
        assertThrows(WrongPasswordException::class.java) { open(sealed.copyOf(firstChunkEnd)) }
        assertThrows(WrongPasswordException::class.java) { open(sealed + byteArrayOf(0)) }
    }

    @Test fun otherFilesAreNotBackups() {
        assertThrows(NotABackupException::class.java) { open("%PDF-1.4 hello".toByteArray()) }
        assertThrows(NotABackupException::class.java) { open(ByteArray(0)) }
    }
}
