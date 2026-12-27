package app.vela.offline

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineFileTransactionTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `prepare retains source and rollback removes only newly copied target`() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val source = File(from, "maps").apply { writeText("original") }
        val existing = File(from, "preserved").apply { writeText("same") }
        val target = File(to, "maps")
        val existingTarget = File(to, "preserved").apply { writeText("same") }
        val transaction = OfflineFileTransaction.PreparedMove(from, to)
        transaction.stage(source, target, { true })
        transaction.stage(existing, existingTarget, { true })
        transaction.verifyAll { true }
        assertEquals("original", source.readText())
        assertEquals("original", target.readText())
        transaction.rollback()
        assertFalse(target.exists())
        assertEquals("same", existingTarget.readText())
        assertEquals("original", source.readText())
    }

    @Test fun `rollback preserves a changed destination`() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val source = File(from, "map").apply { writeText("original") }
        val target = File(to, "map")
        val transaction = OfflineFileTransaction.PreparedMove(from, to)
        transaction.stage(source, target, { true })
        target.writeText("newer")
        transaction.rollback()
        assertEquals("original", source.readText())
        assertEquals("newer", target.readText())
    }

    @Test fun `different destination never gets overwritten`() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val source = File(from, "map").apply { writeText("old") }
        val target = File(to, "map").apply { writeText("new") }
        val transaction = OfflineFileTransaction.PreparedMove(from, to)
        assertTrue(runCatching { transaction.stage(source, target, { true }) }.isFailure)
        transaction.rollback()
        assertEquals("old", source.readText())
        assertEquals("new", target.readText())
    }

    @Test fun `cancel during a large file leaves previous files untouched`() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val source = File(from, "map").apply { writeBytes(ByteArray(256 * 1024) { 7 }) }
        val target = File(to, "map")
        val transaction = OfflineFileTransaction.PreparedMove(from, to)
        var active = true
        assertTrue(runCatching {
            transaction.stage(source, target, { active }) { active = false }
        }.isFailure)
        assertTrue(source.exists())
        assertFalse(target.exists())
        assertTrue(to.listFiles()!!.isEmpty())
    }

    @Test fun `source mutation blocks verification and prevents deleting old copy`() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val source = File(from, "map").apply { writeText("old") }
        val target = File(to, "map")
        val transaction = OfflineFileTransaction.PreparedMove(from, to)
        transaction.stage(source, target, { true })
        source.writeText("new")
        assertTrue(runCatching { transaction.verifyAll { true } }.isFailure)
        transaction.cleanupSource()
        assertEquals("new", source.readText())
        assertEquals("old", target.readText())
    }

    @Test fun `cleanup after successful activation removes only verified source`() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        val source = File(from, "map").apply { writeText("original") }
        val unrelated = File(from, "keep").apply { writeText("other") }
        val target = File(to, "map")
        val transaction = OfflineFileTransaction.PreparedMove(from, to)
        transaction.stage(source, target, { true })
        transaction.verifyAll { true }
        transaction.cleanupSource()
        assertFalse(source.exists())
        assertEquals("original", target.readText())
        assertEquals("other", unrelated.readText())
    }

    @Test fun `atomic replacement refuses missing input without deleting destination`() {
        val dir = tmp.newFolder("files")
        val dest = File(dir, "map").apply { writeText("known") }
        assertTrue(runCatching { OfflineFileTransaction.replace(File(dir, "missing"), dest) }.isFailure)
        assertEquals("known", dest.readText())
        val staged = File(dir, "staged").apply { writeText("new") }
        OfflineFileTransaction.replace(staged, dest)
        assertEquals("new", dest.readText())
    }
}
