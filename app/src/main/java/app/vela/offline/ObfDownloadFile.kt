package app.vela.offline

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal enum class ObfDownloadResult { SAVED, CANCELED, INTERRUPTED, STORAGE, UNAVAILABLE }

/** Install only a complete, checked response. Until the final same-directory move the old file
 *  remains usable, and a partial file never has the name of an installed region. */
internal object ObfDownloadFile {
    private const val MIN_BYTES = 1024L

    fun install(
        dest: File,
        input: InputStream,
        expectedBytes: Long,
        active: () -> Boolean,
        onProgress: (Int) -> Unit,
    ): ObfDownloadResult {
        var staging: File? = null
        return try {
            if (!active()) return ObfDownloadResult.CANCELED
            val folder = dest.parentFile ?: return ObfDownloadResult.STORAGE
            if (!folder.isDirectory && !folder.mkdirs()) return ObfDownloadResult.STORAGE
            val available = folder.usableSpace
            if (available > 0 && expectedBytes > available) return ObfDownloadResult.STORAGE
            // Only this attempt owns this file; another retry may be staging the same region.
            val tmp = File.createTempFile("obf-", ".tmp", folder).also { staging = it }
            FileOutputStream(tmp).use { output ->
                val buf = ByteArray(1 shl 16)
                var read = 0L
                var lastPct = -1
                while (true) {
                    if (!active()) return ObfDownloadResult.CANCELED
                    val count = try {
                        input.read(buf)
                    } catch (_: IOException) {
                        return if (active()) ObfDownloadResult.INTERRUPTED else ObfDownloadResult.CANCELED
                    }
                    if (count < 0) break
                    if (count == 0) return if (active()) ObfDownloadResult.INTERRUPTED else ObfDownloadResult.CANCELED
                    read += count
                    if (expectedBytes > 0 && read > expectedBytes) return ObfDownloadResult.INTERRUPTED
                    output.write(buf, 0, count)
                    if (expectedBytes > 0) {
                        val pct = (100 * read / expectedBytes).toInt().coerceAtMost(99)
                        if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                    }
                }
                if (read <= MIN_BYTES || expectedBytes > 0 && read != expectedBytes) {
                    return ObfDownloadResult.INTERRUPTED
                }
                output.fd.sync()
            }
            if (!active()) return ObfDownloadResult.CANCELED
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            ObfDownloadResult.SAVED
        } catch (_: IOException) {
            ObfDownloadResult.STORAGE
        } catch (_: SecurityException) {
            ObfDownloadResult.STORAGE
        } finally {
            staging?.let { runCatching { it.delete() } }
        }
    }
}
