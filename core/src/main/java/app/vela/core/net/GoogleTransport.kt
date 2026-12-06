package app.vela.core.net

import okhttp3.Interceptor
import java.io.IOException

/**
 * Where Google-host requests are sent from. `:core` builds the one shared OkHttpClient (CoreModule)
 * and cannot see Cronet, which lives in `:app`; the app installs [interceptor] at startup and this
 * hook hands it ONLY requests to google.com hosts. Everything else (OSRM, Nominatim, Photon,
 * Transitous, tiles, images) stays on OkHttp, where its honest Vela user agent belongs.
 *
 * Why: OkHttp's TLS handshake and HTTP/2 settings say "OkHttp" whatever the user agent claims
 * (SPEC 3.6, measured); Chrome's own network stack says Chrome. Null [interceptor], or a transport
 * that throws an IOException before answering, means plain OkHttp, so a Cronet failure degrades to
 * the old behavior instead of failing the request.
 */
object GoogleTransport {
    @Volatile var interceptor: Interceptor? = null

    /** The hosts the transport carries. */
    fun carries(host: String): Boolean = GoogleUsage.isGoogle(host)

    /**
     * Chrome's image-load headers on a Google image host (googleusercontent.com, ggpht.com,
     * gstatic.com), for the image loader's requests (2026-09-25): in the kosher build that is only
     * custom-map pin icons; place photos are gone. Installed ahead of [hook], so the request
     * carries the headers before the transport sends it.
     */
    val imageHeaders = Interceptor { chain ->
        val r = chain.request()
        val h = r.url.host.lowercase()
        val image = h.endsWith("googleusercontent.com") || h.endsWith("ggpht.com") || h.endsWith("gstatic.com") ||
            h == "streetviewpixels-pa.googleapis.com" // the Street View preview on the map
        if (!image || r.header("Sec-Fetch-Dest") != null) return@Interceptor chain.proceed(r)
        val cal = app.vela.core.config.CalibrationStore.latest
        chain.proceed(
            with(app.vela.core.data.google.BrowserHeaders) {
                r.newBuilder().browserHeaders(
                    ua = cal.userAgent,
                    secChUa = cal.secChUa,
                    referer = "https://www.google.com/",
                    accept = "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8",
                    fetchDest = "image",
                    fetchMode = "no-cors",
                    fetchSite = "cross-site",
                    networkHints = false,
                )
            }.tag(GoogleUsage.Kind::class.java, GoogleUsage.Kind("images")).build(),
        )
    }

    val hook = Interceptor { chain ->
        val t = interceptor
        val request = chain.request()
        if (GoogleUsage.isGoogle(request.url.host)) {
            GoogleUsage.record(
                request.tag(GoogleUsage.Kind::class.java)?.name
                    ?: GoogleUsage.kindOf(request.url.host, request.url.encodedPath, request.url.encodedQuery),
            )
        }
        if (t == null || !carries(request.url.host)) return@Interceptor chain.proceed(request)
        try {
            t.intercept(chain)
        } catch (e: IOException) {
            if (chain.call().isCanceled()) throw e
            chain.proceed(request) // the transport failed before answering: OkHttp carries this one
        }
    }
}
