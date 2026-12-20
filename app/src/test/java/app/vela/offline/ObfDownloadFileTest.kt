package app.vela.offline

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

class ObfDownloadFileTest {
    @get:Rule val folder = TemporaryFolder()

    private val old = ByteArray(2048) { 7 }
    private val replacement = ByteArray(4096) { 11 }

    @Test fun `short response never replaces the previously installed region`() {
        val dest = folder.newFile("region.obf").apply { writeBytes(old) }
        val result = ObfDownloadFile.install(dest, replacement.inputStream(), 8192, { true }) {}
        assertEquals(ObfDownloadResult.INTERRUPTED, result)
        assertArrayEquals(old, dest.readBytes())
        assertFalse(File(dest.parentFile, "region.obf.tmp").exists())
    }

    @Test fun `lost connection leaves neither an installed file nor a partial`() {
        val dest = File(folder.root, "region.obf")
        val stream = object : InputStream() {
            private var call = 0
            override fun read(): Int = error("Expected a buffered read")
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                if (call++ > 0) throw IOException("Connection reset")
                replacement.copyInto(bytes, offset)
                return replacement.size
            }
        }
        assertEquals(ObfDownloadResult.INTERRUPTED, ObfDownloadFile.install(dest, stream, -1, { true }) {})
        assertFalse(dest.exists())
        assertFalse(File(dest.parentFile, "region.obf.tmp").exists())
    }

    @Test fun `cancel before final install preserves the previous region`() {
        val dest = folder.newFile("region.obf").apply { writeBytes(old) }
        var active = true
        val result = ObfDownloadFile.install(dest, replacement.inputStream(), replacement.size.toLong(), { active }) {
            active = false
        }
        assertEquals(ObfDownloadResult.CANCELED, result)
        assertArrayEquals(old, dest.readBytes())
        assertFalse(File(dest.parentFile, "region.obf.tmp").exists())
    }

    @Test fun `complete checked retry replaces the region but does not report installed early`() {
        val dest = folder.newFile("region.obf").apply { writeBytes(old) }
        val progress = mutableListOf<Int>()
        val result = ObfDownloadFile.install(dest, replacement.inputStream(), replacement.size.toLong(), { true }, progress::add)
        assertEquals(ObfDownloadResult.SAVED, result)
        assertArrayEquals(replacement, dest.readBytes())
        assertTrue(progress.isNotEmpty() && progress.all { it < 100 })
        assertFalse(File(dest.parentFile, "region.obf.tmp").exists())
    }

    @Test fun `a failed overlapping retry cannot remove the first attempts staging file`() {
        val dest = folder.newFile("region.obf").apply { writeBytes(old) }
        var retried = false
        val result = ObfDownloadFile.install(dest, replacement.inputStream(), replacement.size.toLong(), { true }) {
            if (!retried) {
                retried = true
                val overlap = ObfDownloadFile.install(dest, byteArrayOf(1).inputStream(), 4096, { true }) {}
                assertEquals(ObfDownloadResult.INTERRUPTED, overlap)
                assertArrayEquals(old, dest.readBytes())
            }
        }
        assertTrue(retried)
        assertEquals(ObfDownloadResult.SAVED, result)
        assertArrayEquals(replacement, dest.readBytes())
        assertEquals(listOf("region.obf"), folder.root.list()?.sorted())
    }

    @Test fun `a nonprogressing response preserves the installed region`() {
        val dest = folder.newFile("region.obf").apply { writeBytes(old) }
        val stream = object : InputStream() {
            override fun read(): Int = error("Expected a buffered read")
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int = 0
        }
        assertEquals(ObfDownloadResult.INTERRUPTED, ObfDownloadFile.install(dest, stream, -1, { true }) {})
        assertArrayEquals(old, dest.readBytes())
        assertEquals(listOf("region.obf"), folder.root.list()?.sorted())
    }

    @Test fun `storage that cannot create the region directory is a storage failure`() {
        val notADir = folder.newFile()
        val dest = File(notADir, "region.obf")
        assertEquals(ObfDownloadResult.STORAGE, ObfDownloadFile.install(dest, replacement.inputStream(), -1, { true }) {})
        assertFalse(dest.exists())
    }
}
