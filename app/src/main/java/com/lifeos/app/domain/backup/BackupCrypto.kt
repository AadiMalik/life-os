package com.lifeos.app.domain.backup

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : IOException("wrong password or damaged backup")
class NotABackupException : IOException("not a Life OS backup")

/**
 * A backup file is sealed with a key made from the user's backup password (PBKDF2-SHA256),
 * so it can be restored on any phone and is unreadable to Google Drive or anyone else.
 *
 * Layout: "LOSBAK1\n" + salt(16) + iterations(int) + nonce prefix(8), then chunks of
 * [length int][AES-256-GCM ciphertext + tag]. Each chunk's nonce is the prefix + its number, and
 * its associated data says whether it is the last one, so chunks cannot be reordered, dropped
 * or cut off without the restore noticing. Chunks keep memory low for big backups.
 */
object BackupCrypto {
    val MAGIC = "LOSBAK1\n".toByteArray()
    const val ITERATIONS = 210_000
    const val CHUNK = 64 * 1024
    const val MIN_PASSWORD = 8
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally { spec.clearPassword() }
    }

    /** Writes the header and returns a stream that seals everything written to it; close it to finish. */
    fun seal(out: OutputStream, password: CharArray, iterations: Int = ITERATIONS): OutputStream {
        val salt = ByteArray(16).also(random::nextBytes)
        val prefix = ByteArray(8).also(random::nextBytes)
        val d = DataOutputStream(out)
        d.write(MAGIC); d.write(salt); d.writeInt(iterations); d.write(prefix)
        return SealingStream(d, deriveKey(password, salt, iterations), prefix)
    }

    /** Reads the header (throws [NotABackupException]) and returns the opened content. */
    fun open(input: InputStream, password: CharArray): InputStream {
        val d = DataInputStream(input)
        val magic = ByteArray(MAGIC.size)
        try { d.readFully(magic) } catch (_: EOFException) { throw NotABackupException() }
        if (!magic.contentEquals(MAGIC)) throw NotABackupException()
        val salt = ByteArray(16).also(d::readFully)
        val iterations = d.readInt()
        if (iterations !in 10_000..10_000_000) throw NotABackupException()
        val prefix = ByteArray(8).also(d::readFully)
        return OpeningStream(d, deriveKey(password, salt, iterations), prefix)
    }

    private fun nonce(prefix: ByteArray, n: Int) = ByteBuffer.allocate(12).put(prefix).putInt(n).array()
    private fun aad(last: Boolean) = byteArrayOf(if (last) 1 else 0)

    private class SealingStream(private val out: DataOutputStream, private val key: SecretKey, private val prefix: ByteArray) : OutputStream() {
        private val buf = ByteArray(CHUNK)
        private var used = 0
        private var n = 0
        private var closed = false

        override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var o = off; var left = len
            while (left > 0) {
                // A full buffer is only written once more data comes, so the last chunk is known at close.
                if (used == CHUNK) emit(false)
                val k = minOf(left, CHUNK - used)
                System.arraycopy(b, o, buf, used, k)
                used += k; o += k; left -= k
            }
        }

        private fun emit(last: Boolean) {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, n))) }
            c.updateAAD(aad(last))
            val sealed = c.doFinal(buf, 0, used)
            out.writeInt(sealed.size); out.write(sealed)
            n++; used = 0
        }

        override fun close() {
            if (closed) return
            closed = true
            emit(true)
            out.flush()
            out.close()
        }
    }

    private class OpeningStream(private val input: DataInputStream, private val key: SecretKey, private val prefix: ByteArray) : InputStream() {
        private var chunk = ByteArray(0)
        private var pos = 0
        private var n = 0
        private var done = false

        private fun next(): Boolean {
            if (done) return false
            val len = try { input.readInt() } catch (_: EOFException) { throw WrongPasswordException() } // cut off before the last chunk
            if (len !in 16..CHUNK + 16) throw WrongPasswordException()
            val sealed = ByteArray(len).also { try { input.readFully(it) } catch (_: EOFException) { throw WrongPasswordException() } }
            // Try "not last" first, then "last": the tag only matches the right one.
            for (last in listOf(false, true)) {
                try {
                    val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, n))) }
                    c.updateAAD(aad(last))
                    chunk = c.doFinal(sealed); pos = 0; n++
                    if (last) { done = true; if (input.read() != -1) throw WrongPasswordException() }
                    return true
                } catch (_: AEADBadTagException) { }
            }
            throw WrongPasswordException()
        }

        override fun read(): Int {
            while (pos >= chunk.size) if (!next()) return -1
            return chunk[pos++].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= chunk.size) if (!next()) return -1
            val k = minOf(len, chunk.size - pos)
            System.arraycopy(chunk, pos, b, off, k)
            pos += k
            return k
        }

        override fun close() = input.close()
    }
}
