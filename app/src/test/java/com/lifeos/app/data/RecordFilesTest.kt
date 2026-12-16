package com.lifeos.app.data

import com.lifeos.app.data.records.FileTooLargeException
import com.lifeos.app.data.records.RecordFiles
import com.lifeos.app.domain.MedicalRecords
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

class RecordFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val content = "%PDF-1.4 lab report".toByteArray()

    @Test fun encryptedFilesDoNotContainThePlainBytes() {
        val files = RecordFiles(tmp.root) { RecordFiles.keyFromPassphrase("secret") }
        val name = files.save(ByteArrayInputStream(content), "application/pdf")
        assertTrue(name.endsWith(".pdf"))
        val onDisk = File(tmp.root, name).readBytes()
        assertFalse(String(onDisk, Charsets.ISO_8859_1).contains("lab report"))
        assertArrayEquals(content, files.read(name))
    }

    @Test fun plainFilesAreReadToo() {
        val files = RecordFiles(tmp.root) { null }
        val name = files.save(ByteArrayInputStream(content), "image/jpeg")
        assertArrayEquals(content, File(tmp.root, name).readBytes())
        assertArrayEquals(content, files.read(name))
    }

    @Test fun deleteRemovesTheFile() {
        val files = RecordFiles(tmp.root) { null }
        val name = files.save(ByteArrayInputStream(content), "image/png")
        files.delete(name)
        assertFalse(File(tmp.root, name).exists())
    }

    @Test fun tooLargeFilesAreRefused() {
        val files = RecordFiles(tmp.root) { null }
        val huge = object : InputStream() {
            var left = MedicalRecords.MAX_BYTES + 1
            override fun read(): Int = if (left-- > 0) 0 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val n = minOf(len.toLong(), left).toInt(); left -= n; return n
            }
        }
        assertThrows(FileTooLargeException::class.java) { files.save(huge, "image/jpeg") }
        assertTrue(tmp.root.listFiles()!!.isEmpty())
    }

    @Test fun namesThatLeaveTheFolderAreRejected() {
        val files = RecordFiles(tmp.root) { null }
        assertThrows(IllegalArgumentException::class.java) { files.read("../lifeos.db") }
    }
}
