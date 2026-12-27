package app.vela.offline

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline `.obf` region files - the successor download to the retired GraphHopper graphs
 * (issue #214; see ObfRouteEngine). One raw `.obf` per region in `filesDir/obf/<id>.obf` plus the
 * same `index.json` bbox registry the graph store keeps, which [app.vela.core.data.ObfRouteEngine]
 * reads to pick a region per trip. No unzip: an obf's blocks are already deflate-compressed, so the
 * asset is served raw and the download IS the install (the manifest's sizeMb and installedMb are
 * the same number, a property the GraphHopper zips never had).
 *
 * The catalog manifest is the same row shape as the routing manifest, so [RegionCatalog.manifest]
 * parses it - this store only owns the bytes on disk.
 */
@Singleton
class ObfStore @Inject constructor(
    @ApplicationContext private val context: Context,
    http: OkHttpClient,
) {
    private val root: File get() = File(app.vela.offline.StorageLocation.root(context), "obf")
    private val revsLock = Any()

    /** The manifest rev the installed file came from (0 for files older than revs). */
    fun installedRev(id: String): Int = synchronized(revsLock) { readRevs().optInt(id, 0) }

    private fun readRevs(): org.json.JSONObject =
        runCatching { org.json.JSONObject(File(root, "revs.json").readText()) }.getOrDefault(org.json.JSONObject())

    private fun writeRev(id: String, rev: Int, folder: File = root) = synchronized(revsLock) {
        folder.mkdirs()
        val revsFile = File(folder, "revs.json")
        val revs = runCatching { JSONObject(revsFile.readText()) }.getOrDefault(JSONObject())
        app.vela.core.util.AtomicFiles.writeText(revsFile, revs.put(id, rev).toString())
    }

    private val indexLock = Any()

    // Region files are hundreds of MB - the shared client's 12 s scrape cap would abort the body
    // mid-read, silently (the standing large-download rule).
    private val downloadHttp: OkHttpClient = http.newBuilder()
        .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    fun installedIds(): Set<String> {
        val folder = root
        return readIndex(folder).keys.filter { File(folder, "$it.obf").length() > 0 }.toSet()
    }

    /** Download and register [region]. Cancellation or a broken response leaves the old file. */
    internal suspend fun download(
        region: RoutingRegion,
        active: () -> Boolean = { true },
        onProgress: (Int) -> Unit,
    ): ObfDownloadResult = withContext(Dispatchers.IO) {
        // Hold one storage path throughout; an SD card disappearing must not redirect the index.
        val folder = root
        val dest = File(folder, "${region.id}.obf")
        if (!active()) return@withContext ObfDownloadResult.CANCELED
        val received = try {
            downloadHttp.newCall(Request.Builder().url(region.url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use ObfDownloadResult.UNAVAILABLE
                // We ask for the full asset, not a range. Its own length is not the region's length.
                if (resp.code == 206 || resp.header("Content-Range") != null) return@use ObfDownloadResult.INTERRUPTED
                val body = resp.body ?: return@use ObfDownloadResult.INTERRUPTED
                ObfDownloadFile.install(dest, body.byteStream(), body.contentLength(), active, onProgress)
            }
        } catch (_: IOException) {
            if (active()) ObfDownloadResult.INTERRUPTED else ObfDownloadResult.CANCELED
        } catch (_: IllegalArgumentException) {
            ObfDownloadResult.UNAVAILABLE
        }
        if (received != ObfDownloadResult.SAVED) return@withContext received
        try {
            synchronized(indexLock) {
                writeIndex(readIndex(folder) + (region.id to doubleArrayOf(region.s, region.w, region.n, region.e)), folder)
            }
            writeRev(region.id, region.rev, folder)
        } catch (_: IOException) {
            return@withContext ObfDownloadResult.STORAGE
        } catch (_: SecurityException) {
            return@withContext ObfDownloadResult.STORAGE
        }
        onProgress(100)
        ObfDownloadResult.SAVED
    }

    /** Install an obf already on disk (a grid cell's part, unpacked from its zip) as [id] over [box]
     *  (`[s, w, n, e]`): moved into place, indexed, its rev recorded. False leaves nothing behind. */
    fun installFile(id: String, tmp: File, box: DoubleArray, rev: Int): Boolean = runCatching {
        root.mkdirs()
        check(tmp.length() > 1024) { "obf is implausibly small" }
        val dest = File(root, "$id.obf")
        OfflineFileTransaction.replace(tmp, dest)
        synchronized(indexLock) { writeIndex(readIndex() + (id to box)) }
        writeRev(id, rev)
        true
    }.getOrElse { false }

    fun delete(id: String) {
        val file = File(root, "$id.obf")
        check(!file.exists() || file.delete()) { "cannot remove routing data" }
        synchronized(indexLock) { writeIndex(readIndex() - id) }
    }

    private fun readIndex(folder: File = root): Map<String, DoubleArray> = runCatching {
        val indexFile = File(folder, "index.json")
        if (!indexFile.exists()) return emptyMap()
        val arr = JSONArray(indexFile.readText())
        (0 until arr.length()).associate { i ->
            val o = arr.getJSONObject(i)
            val b = o.getJSONArray("bbox")
            o.getString("id") to doubleArrayOf(b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3))
        }
    }.getOrDefault(emptyMap())

    private fun writeIndex(entries: Map<String, DoubleArray>, folder: File = root) {
        folder.mkdirs()
        val indexFile = File(folder, "index.json")
        val arr = JSONArray()
        entries.forEach { (id, b) ->
            arr.put(JSONObject().put("id", id).put("bbox", JSONArray().put(b[0]).put(b[1]).put(b[2]).put(b[3])))
        }
        app.vela.core.util.AtomicFiles.writeText(indexFile, arr.toString())
    }
}
