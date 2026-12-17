package com.lifeos.app.data.records

import com.lifeos.app.domain.MedicalRecords
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class FileTooLargeException(max: Long = MedicalRecords.MAX_BYTES) : IOException("File is larger than $max bytes")

/**
 * Medical record files in the app's private folder. When [key] gives a key (the database is
 * encrypted), each file is sealed with AES-GCM: "LOS1" + 12-byte IV + ciphertext. Otherwise it is
 * stored as is, like the database on phones that cannot encrypt. Reading handles both.
 */
class RecordFiles(private val dir: File, private val maxBytes: Long = MedicalRecords.MAX_BYTES, private val key: () -> SecretKey?) {

    /** Copies [input] in and returns the stored file's name. */
    fun save(input: InputStream, mime: String): String = save(readLimited(input), mime)

    fun save(bytes: ByteArray, mime: String): String {
        if (bytes.size > maxBytes) throw FileTooLargeException(maxBytes)
        val name = "${UUID.randomUUID()}.${MedicalRecords.extensionFor(mime)}"
        dir.mkdirs()
        val k = key()
        val out = if (k == null) bytes else {
            val iv = ByteArray(IV).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance(ALGO).apply { init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(TAG_BITS, iv)) }
            MAGIC + iv + cipher.doFinal(bytes)
        }
        val tmp = File(dir, "$name.part")
        tmp.writeBytes(out)
        if (!tmp.renameTo(File(dir, name))) throw IOException("Could not save the file")
        return name
    }

    fun read(name: String): ByteArray {
        val data = file(name).readBytes()
        if (data.size < MAGIC.size || !data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) return data
        val k = key() ?: throw IOException("This file is encrypted but the key is not available")
        val cipher = Cipher.getInstance(ALGO).apply {
            init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(TAG_BITS, data, MAGIC.size, IV))
        }
        val start = MAGIC.size + IV
        return cipher.doFinal(data, start, data.size - start)
    }

    fun delete(name: String) { file(name).delete() }

    /** Every stored file's name (for backups). */
    fun names(): List<String> = dir.listFiles()?.map { it.name }?.filter { NAME.matches(it) }?.sorted().orEmpty()

    /** Puts a file back under its old name (restoring a backup), sealed with this phone's key. */
    fun restore(name: String, bytes: ByteArray) {
        val target = file(name)
        dir.mkdirs()
        val k = key()
        val out = if (k == null) bytes else {
            val iv = ByteArray(IV).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance(ALGO).apply { init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(TAG_BITS, iv)) }
            MAGIC + iv + cipher.doFinal(bytes)
        }
        val tmp = File(dir, "$name.part")
        tmp.writeBytes(out)
        if (!tmp.renameTo(target)) throw IOException("Could not save the file")
    }

    /** Whether the file is on this phone. */
    fun exists(name: String) = runCatching { file(name).exists() }.getOrDefault(false)

    /** For "erase this phone". */
    fun deleteAll() { dir.deleteRecursively() }

    /** Only plain names made by [save]: never a path that could leave the folder. */
    private fun file(name: String): File {
        require(NAME.matches(name)) { "Bad record file name" }
        return File(dir, name)
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw FileTooLargeException(maxBytes)
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        private val MAGIC = "LOS1".toByteArray()
        private val NAME = Regex("[A-Za-z0-9-]+\\.[a-z]+")
        private const val IV = 12
        private const val TAG_BITS = 128
        private const val ALGO = "AES/GCM/NoPadding"

        /** The file key comes from the database passphrase, so both are protected by the same Keystore key. */
        fun keyFromPassphrase(passphrase: String): SecretKey =
            SecretKeySpec(MessageDigest.getInstance("SHA-256").digest("lifeos-record-files:$passphrase".toByteArray()), "AES")
    }
}
