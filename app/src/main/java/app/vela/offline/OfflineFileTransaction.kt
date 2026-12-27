package app.vela.offline

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Never truncate an installed file. Stage in its own directory, sync, then replace atomically. */
internal object OfflineFileTransaction {
    fun replace(staged: File, destination: File) {
        check(staged.isFile)
        destination.parentFile?.mkdirs()
        // No destructive fallback: a filesystem refusing atomic replacement leaves the old file.
        Files.move(staged.toPath(), destination.toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    fun digest(file: File, active: () -> Boolean = { true }): ByteArray {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65536)
            while (true) {
                check(active()) { "canceled" }
                val count = input.read(buf)
                if (count < 0) break
                check(count > 0)
                hash.update(buf, 0, count)
            }
        }
        return hash.digest()
    }

    fun verifiedCopy(source: File, staged: File, active: () -> Boolean, progress: (Long) -> Unit = {}) {
        val hash = MessageDigest.getInstance("SHA-256")
        val size = source.length()
        var copied = 0L
        source.inputStream().use { input ->
            FileOutputStream(staged).use { output ->
                val buf = ByteArray(65536)
                while (true) {
                    check(active()) { "canceled" }
                    val count = input.read(buf)
                    if (count < 0) break
                    check(count > 0)
                    output.write(buf, 0, count)
                    hash.update(buf, 0, count)
                    copied += count
                    progress(count.toLong())
                }
                output.fd.sync()
            }
        }
        check(active() && copied == size && source.length() == size && staged.length() == copied)
        check(hash.digest().contentEquals(digest(staged, active))) { "copy verification failed" }
        check(digest(staged, active).contentEquals(digest(source, active))) { "source changed during copy" }
    }

    /** Cross-volume move: only new/identical destinations are allowed. Source remains authoritative
     * until external database activation and preference commit. Rollback removes only our new files. */
    class PreparedMove(private val sourceRoot: File, private val targetRoot: File) {
        private val copied = mutableListOf<Pair<File, File>>()
        private val created = mutableListOf<Pair<File, ByteArray>>()
        fun stage(source: File, target: File, active: () -> Boolean, progress: (Long) -> Unit = {}) {
            check(active())
            check(source.isFile && source.canonicalPath.startsWith(sourceRoot.canonicalPath + File.separator))
            check(target.canonicalPath.startsWith(targetRoot.canonicalPath + File.separator))
            check(source.canonicalFile != target.canonicalFile)
            if (target.exists()) {
                // A pre-existing different file can contain newer downloads. Never replace it silently.
                check(target.isFile && source.length() == target.length() &&
                    digest(source, active).contentEquals(digest(target, active))) { "destination already holds different data" }
                progress(source.length())
            } else {
                target.parentFile?.mkdirs()
                val tmp = File.createTempFile(".vela-move-", ".part", target.parentFile)
                try {
                    verifiedCopy(source, tmp, active, progress)
                    val verifiedDigest = digest(tmp, active)
                    check(active() && !target.exists()) { "destination changed" }
                    replace(tmp, target)
                    created += target to verifiedDigest
                } finally { tmp.delete() }
            }
            copied += source to target
        }
        fun verifyAll(active: () -> Boolean) {
            copied.forEach { (source, target) ->
                check(active() && source.isFile && target.isFile && source.length() == target.length() &&
                    digest(source, active).contentEquals(digest(target, active))) { "source or destination changed" }
            }
        }
        fun rollback() {
            created.asReversed().forEach { (file, verifiedDigest) ->
                // If another writer changed the target after staging, retain its newer bytes.
                runCatching { if (file.isFile && digest(file).contentEquals(verifiedDigest)) file.delete() }
            }
            created.clear()
        }
        /** Keep source if either side changed or source removal fails. A duplicate is safer than loss. */
        fun cleanupSource() {
            copied.forEach { (source, target) ->
                runCatching {
                    if (source.isFile && target.isFile && source.length() == target.length() &&
                        digest(source).contentEquals(digest(target))) source.delete()
                }
            }
        }
    }
}
