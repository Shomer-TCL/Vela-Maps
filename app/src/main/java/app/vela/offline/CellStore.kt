package app.vela.offline

import android.content.Context
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.CRC32
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Grid cells (SPEC 7.6, app side since 2026-09-28): half-degree pieces of a region, each a zip of
 * up to three parts, `<cell>.obf` (routing), `<cell>.db` (the place pack) and `places-<cell>.pmtiles`
 * (the places slice), so the area picker can pull directions and places for the framed area alone
 * instead of a whole state. The parts install into the SAME stores a region download fills
 * ([ObfStore], [PoiPackStore], [PlacesTileStore]) under the cell's id, so routing, offline search and
 * the places layer read them with no new code path; this store only knows which cells are on the
 * phone (`cells/index.json`) so they can be listed and deleted together. The cell manifest is
 * `cells-manifest.json` on the `grid-cells` release, one row per region with its cells.
 */
@Singleton
class CellStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val obfStore: ObfStore,
    private val poiPackStore: PoiPackStore,
    private val placesStore: PlacesTileStore,
) {
    data class Cell(
        val id: String, val regionId: String, val regionName: String, val url: String,
        val sizeMb: Double, val installedMb: Double, val rev: Int,
        val s: Double, val w: Double, val n: Double, val e: Double, val parts: List<String>,
        val partsDeclared: Boolean = true,
    ) {
        fun intersects(bs: Double, bw: Double, bn: Double, be: Double) = s < bn && n > bs && w < be && e > bw
    }

    data class Installed(val id: String, val regionId: String, val regionName: String, val s: Double, val w: Double, val n: Double, val e: Double, val rev: Int, val mb: Double)

    private val root: File get() = File(StorageLocation.root(context), FOLDER)
    private val indexFile: File get() = File(root, "index.json")
    private val indexLock = Any()
    private val downloadHttp: OkHttpClient = http.newBuilder()
        .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    @Volatile private var cached: List<Cell>? = null
    @Volatile private var cachedAtMs = 0L
    @Volatile private var lastMissMs = 0L

    /** Every cell the manifest lists, memoized like the archive catalogs (the picker asks on each idle). */
    suspend fun manifest(manifestUrl: String): List<Cell> {
        cached?.let { if (SystemClock.elapsedRealtime() - cachedAtMs < MANIFEST_TTL_MS) return it }
        if (SystemClock.elapsedRealtime() - lastMissMs < MISS_MEMO_MS) return emptyList()
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                val json = http.newCall(Request.Builder().url(manifestUrl).build()).execute()
                    .use { r -> if (!r.isSuccessful) error("HTTP ${r.code}"); r.body!!.string() }
                parseManifest(json)
            }.getOrDefault(emptyList())
        }
        if (fetched.isEmpty()) { lastMissMs = SystemClock.elapsedRealtime(); return emptyList() }
        cached = fetched; cachedAtMs = SystemClock.elapsedRealtime()
        return fetched
    }

    /** The cells whose box touches [s],[w],[n],[e], the framed area of the picker. */
    fun cellsFor(cells: List<Cell>, s: Double, w: Double, n: Double, e: Double): List<Cell> = cells.filter { it.intersects(s, w, n, e) }

    fun installed(): List<Installed> = synchronized(indexLock) { readIndex() }
    fun installedIds(): Set<String> = installed().map { it.id }.toSet()

    /**
     * Download one cell's zip and install each part into its store under the cell's id. 0..100
     * progress over the zip's bytes; [active] false mid-stream aborts. True when every declared
     * part installed. A failed download never publishes unvalidated partial archive members.
     */
    suspend fun download(cell: Cell, active: () -> Boolean = { true }, onProgress: (Int) -> Unit): Boolean = withContext(Dispatchers.IO) {
        if (!Regex("[A-Za-z0-9._-]+").matches(cell.id) || cell.id == "." || cell.id == "..") return@withContext false
        val dataRoot = StorageLocation.root(context)
        val folder = File(dataRoot, FOLDER).apply { mkdirs() }
        val staging = runCatching { java.nio.file.Files.createTempDirectory(folder.toPath(), ".cell-").toFile() }.getOrNull()
            ?: return@withContext false
        val box = doubleArrayOf(cell.s, cell.w, cell.n, cell.e)
        val staged = linkedMapOf<String, File>()
        val backups = mutableListOf<Pair<File, File?>>()
        val previous = installed().firstOrNull { it.id == cell.id }
        val maxBytes = (cell.installedMb.coerceAtLeast(0.0) * 2 * 1024 * 1024)
            .toLong().coerceIn(512L * 1024 * 1024, 20L * 1024 * 1024 * 1024)
        var expanded = 0L
        var installedStarted = false
        val complete = try {
            val zip = File(staging, "archive.zip")
            downloadHttp.newCall(Request.Builder().url(cell.url).build()).execute().use { resp ->
                if (!resp.isSuccessful || resp.code == 206 || resp.header("Content-Range") != null) error("incomplete response")
                val body = resp.body ?: error("empty response")
                val total = body.contentLength()
                var read = 0L
                var lastPct = -1
                body.byteStream().use { input ->
                    zip.outputStream().use { out ->
                        val buf = ByteArray(65536)
                        while (true) {
                            check(active()) { "canceled" }
                            val n = input.read(buf)
                            if (n < 0) break
                            check(n > 0)
                            read += n
                            check(read <= maxBytes)
                            out.write(buf, 0, n)
                            if (total > 0) (85 * read / total).toInt().coerceAtMost(85).let { p ->
                                if (p != lastPct) { lastPct = p; onProgress(p) }
                            }
                        }
                    }
                }
                check(total < 0 || total == read) { "truncated cell archive" }
            }
            // ZipFile requires a usable central directory; every recognized member's exact length
            // and CRC are separately verified. An incomplete response never reaches installFile.
            ZipFile(zip).use { archive ->
                val entries = archive.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val part = when (entry.name.substringAfterLast('/')) {
                        "${cell.id}.obf" -> "obf"
                        "${cell.id}.db" -> "pack"
                        "places-${cell.id}.pmtiles" -> "places"
                        else -> null
                    }
                    if (part != null) check(part !in staged) { "duplicate cell part" }
                    val file = part?.let { File(staging, it) }
                    val out = file?.outputStream()
                    val crc = CRC32()
                    var entryBytes = 0L
                    try {
                        archive.getInputStream(entry).use { input ->
                            val buf = ByteArray(65536)
                            while (true) {
                                check(active()) { "canceled" }
                                val n = input.read(buf)
                                if (n < 0) break
                                check(n > 0)
                                entryBytes += n
                                expanded += n
                                check(expanded <= maxBytes) { "cell archive exceeds size limit" }
                                crc.update(buf, 0, n)
                                out?.write(buf, 0, n)
                            }
                        }
                    } finally { out?.close() }
                    check(entryBytes == entry.size && crc.value == entry.crc) { "invalid archive entry" }
                    if (part != null && file != null) staged[part] = file
                }
            }
            zip.delete()
            onProgress(90)
            val expected = if (cell.partsDeclared) cell.parts else staged.keys
            check(downloadComplete(active(), expected, staged.keys)) { "missing cell parts" }
            for ((part, file) in staged) {
                check(when (part) {
                    "obf" -> file.length() > 1024
                    "pack" -> file.length() > 16 && file.inputStream().use { input ->
                        val magic = ByteArray(15); input.read(magic) == 15 && String(magic) == "SQLite format 3"
                    }
                    "places" -> file.length() > 127 && file.inputStream().use { input ->
                        val magic = ByteArray(7); input.read(magic) == 7 && String(magic) == "PMTiles"
                    }
                    else -> false
                }) { "invalid cell part" }
            }
            // Make recoverable copies before replacing any member. If the volume fills up or the
            // operation is interrupted at this point, every original remains in place.
            for (part in staged.keys) {
                val target = when (part) {
                    "obf" -> File(dataRoot, "obf/${cell.id}.obf")
                    "pack" -> File(dataRoot, "poipacks/${cell.id}.db")
                    else -> File(dataRoot, "places/${cell.id}.pmtiles")
                }
                val backup = if (target.isFile) File(staging, "$part.previous").also {
                    OfflineFileTransaction.verifiedCopy(target, it, active)
                } else null
                backups += target to backup
            }
            check(active() && StorageLocation.root(context).canonicalFile == dataRoot.canonicalFile)
            installedStarted = true
            for ((part, file) in staged) {
                check(active() && StorageLocation.root(context).canonicalFile == dataRoot.canonicalFile)
                check(when (part) {
                    "obf" -> obfStore.installFile(cell.id, file, box, cell.rev)
                    "pack" -> poiPackStore.installFile(cell.id, file, cell.rev)
                    "places" -> placesStore.installFile(cell.id, file, box, cell.rev)
                    else -> false
                }) { "cell part could not be installed" }
            }
            check(active())
            synchronized(indexLock) {
                val listed = Installed(cell.id, cell.regionId, cell.regionName, cell.s, cell.w, cell.n, cell.e, cell.rev, cell.installedMb)
                writeIndex(readIndex().filter { it.id != cell.id } + listed)
            }
            true
        } catch (error: Exception) {
            if (installedStarted && StorageLocation.root(context).canonicalFile == dataRoot.canonicalFile) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    val oldBox = previous?.let { doubleArrayOf(it.s, it.w, it.n, it.e) } ?: box
                    val oldRev = previous?.rev ?: 0
                    // Restore prior registrations by id, without overwriting other concurrent index entries.
                    for ((target, backup) in backups.asReversed()) runCatching {
                        val recovery = backup?.let {
                            File(staging, it.name + ".restore").also { restore ->
                                OfflineFileTransaction.verifiedCopy(it, restore, { true })
                            }
                        }
                        when {
                            target.parentFile?.name == "obf" -> if (recovery != null) check(obfStore.installFile(cell.id, recovery, oldBox, oldRev)) else obfStore.delete(cell.id)
                            target.parentFile?.name == "poipacks" -> if (recovery != null) check(poiPackStore.installFile(cell.id, recovery, oldRev)) else poiPackStore.delete(cell.id)
                            else -> if (recovery != null) check(placesStore.installFile(cell.id, recovery, oldBox, oldRev)) else placesStore.delete(cell.id)
                        }
                        backup?.delete()
                    }
                }
            }
            if (error is kotlinx.coroutines.CancellationException) throw error
            false
        } finally {
            // Do not erase recovery copies if restoration itself failed or the card vanished.
            if (backups.none { (_, backup) -> backup?.exists() == true } || !installedStarted) staging.deleteRecursively()
        }
        if (complete) staging.deleteRecursively()
        if (complete) onProgress(100)
        complete
    }

    /** Remove one cell's parts from every store and forget it. */
    fun delete(id: String) {
        obfStore.delete(id)
        poiPackStore.delete(id)
        placesStore.delete(id)
        synchronized(indexLock) { writeIndex(readIndex().filter { it.id != id }) }
    }

    /** Remove every installed cell of [regionId]. */
    fun deleteRegion(regionId: String) = installed().filter { it.regionId == regionId }.forEach { delete(it.id) }

    /** Forget every cell: the delete-all sweep has already removed the parts. */
    fun clearIndex() = synchronized(indexLock) {
        check(!indexFile.exists() || indexFile.delete()) { "cell index removal failed" }
    }

    private fun readIndex(): List<Installed> = runCatching {
        if (!indexFile.exists()) return emptyList()
        val arr = JSONArray(indexFile.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i); val b = o.getJSONArray("bbox")
            Installed(o.getString("id"), o.optString("region", o.getString("id").substringBefore('.')), o.optString("name", ""),
                b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3), o.optInt("rev"), o.optDouble("mb", 0.0))
        }
    }.getOrDefault(emptyList())

    private fun writeIndex(cells: List<Installed>) {
        root.mkdirs()
        val arr = JSONArray()
        cells.forEach { c ->
            arr.put(JSONObject().put("id", c.id).put("region", c.regionId).put("name", c.regionName)
                .put("bbox", JSONArray().put(c.s).put(c.w).put(c.n).put(c.e)).put("rev", c.rev).put("mb", c.mb))
        }
        app.vela.core.util.AtomicFiles.writeText(indexFile, arr.toString())
    }

    companion object {
        const val FOLDER = "cells"
        private const val MANIFEST_TTL_MS = 10 * 60_000L
        private const val MISS_MEMO_MS = 10 * 60_000L

        internal fun downloadComplete(responseFinished: Boolean, expected: Collection<String>, installed: Set<String>): Boolean =
            responseFinished && expected.isNotEmpty() && installed.containsAll(expected)

        // Catalogs can legitimately have revision 0. A first partial still needs to compare older.
        internal fun listedRevision(complete: Boolean, rev: Int, previousRev: Int?): Int =
            if (complete) rev else previousRev ?: -1

        /** `{regions:[{id,name,rev,cells:[{id,bbox,url,sizeMb,installedMb,rev,parts?}]}]}` flattened to cells. */
        internal fun parseManifest(json: String): List<Cell> {
            val regions = JSONObject(json).optJSONArray("regions") ?: return emptyList()
            val out = ArrayList<Cell>()
            for (i in 0 until regions.length()) {
                val r = regions.getJSONObject(i)
                val cells = r.optJSONArray("cells") ?: continue
                for (k in 0 until cells.length()) {
                    val c = cells.getJSONObject(k)
                    val b = c.getJSONArray("bbox")
                    val declaredParts = c.optJSONArray("parts")
                    val parts = declaredParts?.let { p -> (0 until p.length()).map { p.getString(it) } } ?: listOf("obf", "pack", "places")
                    out += Cell(
                        c.getString("id"), r.getString("id"), r.optString("name", r.getString("id")), c.getString("url"),
                        c.optDouble("sizeMb", 0.0), c.optDouble("installedMb", c.optDouble("sizeMb", 0.0)), c.optInt("rev", r.optInt("rev")),
                        b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3), parts, partsDeclared = declaredParts != null,
                    )
                }
            }
            return out
        }
    }
}
