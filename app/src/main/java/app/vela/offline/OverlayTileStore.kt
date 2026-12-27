package app.vela.offline

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Open BUILDING-FOOTPRINT overlays (Microsoft US Building Footprints, ODbL) as **PMTiles** — the
 * gap-fill sibling of [ObfStore]. Each region is ONE `.pmtiles` archive (no unzip, unlike the
 * routing graph's folder) downloaded into `filesDir/overlays/<id>.pmtiles`, with an `index.json`
 * (`[{id, bbox:[S,W,N,E]}]`) the map view reads to add a `pmtiles://` source + a fill layer BENEATH the
 * OSM building layer, so footprints only fill where OSM is thin (a suburb the Microsoft→OSM import missed).
 *
 * Reuses [RoutingRegion] as the manifest row (same `{id,name,url,sizeMb,bbox}` shape) — the overlay manifest
 * (`OVERLAY_MANIFEST_URL`) is built by the same CI pattern as the routing one.
 */
@Singleton
class OverlayTileStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
) {
    private val overlaysRoot: File get() = File(app.vela.offline.StorageLocation.root(context), "overlays")
    private val indexFile: File get() = File(overlaysRoot, "index.json")

    // Serialize downloads so two callers requesting the SAME region can't interleave writes into the one
    // `<id>.pmtiles.tmp` (the 7-byte magic check could then pass on a corrupt archive) and can't race the
    // index read-modify-write. Voice/routing serialize at the ViewModel; do it in the store so every caller
    // is covered (audit 2026-07-06). indexLock also guards delete()'s index mutation vs a download.
    private val downloadMutex = kotlinx.coroutines.sync.Mutex()
    private val indexLock = Any()

    // A ~200 MB PMTiles download blows past the shared client's 12s callTimeout (that bound exists to
    // cap a hung *scrape*, not a large file) — the call aborts mid-stream, runCatching swallows it, and
    // the overlay silently never installs. Derive an unbounded-call client for the body download, same
    // fix KokoroInstaller uses for voice models. Manifest fetches stay on the short-timeout shared client.
    private val downloadHttp: OkHttpClient = http.newBuilder()
        .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    /** id → the `.pmtiles` file, for the regions actually present on disk. */
    fun installed(): Map<String, File> {
        val root = overlaysRoot
        return readIndex(File(root, "index.json")).keys.mapNotNull { id ->
            File(root, "$id.pmtiles").takeIf { it.isFile }?.let { id to it }
        }.toMap()
    }

    fun installedIds(): Set<String> = installed().keys

    private fun fileFor(id: String) = File(overlaysRoot, "$id.pmtiles")

    /** Installed regions + bbox (`[S,W,N,E]`), so the map view can add only the overlays that exist. */
    fun installedRegions(): List<Pair<String, DoubleArray>> {
        val root = overlaysRoot
        return readIndex(File(root, "index.json")).filterKeys { File(root, "$it.pmtiles").isFile }.map { it.key to it.value }
    }

    /** Fetch the catalog of available overlays from [manifestUrl] (same shape as the routing manifest). */
    suspend fun manifest(manifestUrl: String): List<RoutingRegion> = withContext(Dispatchers.IO) {
        runCatching {
            val json = http.newCall(Request.Builder().url(manifestUrl).build()).execute()
                .use { r -> if (!r.isSuccessful) error("HTTP ${r.code}"); r.body!!.string() }
            val arr = JSONObject(json).getJSONArray("regions")
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val b = o.getJSONArray("bbox") // [S, W, N, E]
                RoutingRegion(
                    o.getString("id"), o.getString("name"), o.getString("url"), o.optInt("sizeMb"),
                    b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3),
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Download [region]'s `.pmtiles` into `overlays/<id>.pmtiles` (atomic via a .tmp) + register it. 0..100. */
    suspend fun download(region: RoutingRegion, onProgress: (Int) -> Unit): Boolean = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
        // A duplicate request queued behind the first is a no-op, not a re-download.
        val root = overlaysRoot
        val index = File(root, "index.json")
        val file = File(root, "${region.id}.pmtiles")
        if (region.id in readIndex(index) && file.isFile) { onProgress(100); return@withLock true }
        root.mkdirs()
        val tmp = File(root, "${region.id}.pmtiles.tmp")
        runCatching {
            downloadHttp.newCall(Request.Builder().url(region.url).build()).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val total = resp.body!!.contentLength()
                var lastPct = -1
                val counting = CountingInputStream(resp.body!!.byteStream()) { read ->
                    ensureActive()
                    if (total > 0) (100 * read / total).toInt().coerceAtMost(99).let { p -> if (p != lastPct) { lastPct = p; onProgress(p) } }
                }
                val copied = tmp.outputStream().use { counting.copyTo(it) }
                check(total < 0 || copied == total) { "incomplete overlay response" }
            }
            // PMTiles v3 archives start with the 7-byte magic "PMTiles"; guard against an HTML error page
            // slipping through as a "download" (which would blank the map source, not just fail quietly).
            check(tmp.length() > 127 && tmp.inputStream().use { s -> ByteArray(7).let { s.read(it); String(it) } } == "PMTiles")
                { "downloaded overlay isn't a PMTiles archive" }
            ensureActive()
            synchronized(indexLock) {
                ensureActive()
                check(overlaysRoot == root) { "overlay storage changed during download" }
                // A bad index is not an empty index: installing must not replace it with one row.
                val current = parseIndex(index)
                java.nio.file.Files.move(
                    tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
                writeIndex(current + (region.id to doubleArrayOf(region.s, region.w, region.n, region.e)), index, install = true)
            }
            onProgress(100)
            true
        }.getOrElse {
            tmp.delete()
            if (it is kotlinx.coroutines.CancellationException) throw it
            false
        }
        }
    }

    fun delete(id: String) {
        val file = fileFor(id)
        check(!file.exists() || file.delete()) { "cannot remove overlay archive" }
        synchronized(indexLock) { writeIndex(readIndex() - id) }
    }

    private fun readIndex(file: File = indexFile): Map<String, DoubleArray> =
        runCatching { parseIndex(file) }.getOrDefault(emptyMap())

    private fun parseIndex(file: File): Map<String, DoubleArray> {
        if (!file.exists()) return emptyMap()
        val arr = JSONArray(file.readText())
        return (0 until arr.length()).associate { i ->
            val o = arr.getJSONObject(i); val b = o.getJSONArray("bbox")
            o.getString("id") to doubleArrayOf(b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3))
        }
    }

    private fun writeIndex(map: Map<String, DoubleArray>, file: File = indexFile, install: Boolean = false) {
        file.parentFile?.mkdirs()
        val arr = JSONArray()
        map.forEach { (id, b) ->
            arr.put(JSONObject().put("id", id).put("bbox", JSONArray().put(b[0]).put(b[1]).put(b[2]).put(b[3])))
        }
        if (!install) {
            app.vela.core.util.AtomicFiles.writeText(file, arr.toString())
            return
        }
        val staged = File.createTempFile("overlay-index-", ".tmp", file.parentFile)
        try {
            java.io.FileOutputStream(staged).use { out ->
                out.write(arr.toString().toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            java.nio.file.Files.move(
                staged.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            staged.delete()
        }
    }
}
