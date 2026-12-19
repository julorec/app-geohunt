package com.example.hardware

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Cache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class TileDrawLookup(
    val bitmap: ImageBitmap,
    val srcOffset: IntOffset,
    val srcSize: IntSize,
    val isExact: Boolean
)

/**
 * Fetches crisp, 100% keyless, clean low-contrast cartography tiles:
 * 1. Esri World Topo Map (minimalist, low-contrast, zero POI clutter, z=2..19, no API key)
 * 2. OpenStreetMap Humanitarian (HOT) (muted low-contrast OSM style, z=2..18, no API key)
 * 3. OpenStreetMap Standard & OSM France fallbacks (100% keyless)
 *
 * Automatically rejects HTTP 200 placeholder/watermark images (e.g., Esri "Map data not yet available"
 * or API-key watermark responses) so the fallback chain always renders real map data.
 */
class OsmTileManager(
    cacheDir: File? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val osmHostSemaphores = ConcurrentHashMap<String, Semaphore>()

    private val client = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 16
            maxRequestsPerHost = 4
        })
        .apply {
            if (cacheDir != null) {
                runCatching {
                    cacheDir.mkdirs()
                    cache(Cache(cacheDir, DISK_CACHE_MAX_BYTES))
                }
            }
        }
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    // 48 MB memory-bounded cache (~192 full 256x256 ARGB tiles)
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
        }
    }
    private val inFlight = Collections.synchronizedSet(mutableSetOf<String>())

    private val _tileUpdateTick = MutableStateFlow(0)
    val tileUpdateTick: StateFlow<Int> = _tileUpdateTick.asStateFlow()

    /**
     * Returns either the exact cached tile, or the best available cached ancestor sub-region
     * while the target tile downloads asynchronously (zero blank flashes, zero API key required).
     */
    fun getOrRequestTileLookup(zoom: Int, x: Int, y: Int): TileDrawLookup? {
        val clampedZoom = zoom.coerceIn(0, 19)
        val maxIndex = 1 shl clampedZoom
        if (y < 0 || y >= maxIndex) return null
        val wrappedX = ((x % maxIndex) + maxIndex) % maxIndex
        val key = "$clampedZoom/$wrappedX/$y"

        cache.get(key)?.let { bmp ->
            return TileDrawLookup(
                bitmap = bmp,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bmp.width, bmp.height),
                isExact = true
            )
        }

        requestTileAsync(clampedZoom, wrappedX, y, key)

        // Walk up up to 4 ancestor zoom levels for instant smooth fallback while loading
        for (depth in 1..4) {
            val parentZ = clampedZoom - depth
            if (parentZ < 0) break
            val parentX = wrappedX shr depth
            val parentY = y shr depth
            val parentBmp = cache.get("$parentZ/$parentX/$parentY") ?: continue
            val divisions = 1 shl depth
            val subX = wrappedX - (parentX shl depth)
            val subY = y - (parentY shl depth)
            val cellW = parentBmp.width / divisions
            val cellH = parentBmp.height / divisions
            if (cellW > 0 && cellH > 0) {
                return TileDrawLookup(
                    bitmap = parentBmp,
                    srcOffset = IntOffset(subX * cellW, subY * cellH),
                    srcSize = IntSize(cellW, cellH),
                    isExact = false
                )
            }
        }
        return null
    }

    fun getOrRequestTile(zoom: Int, x: Int, y: Int): ImageBitmap? {
        return getOrRequestTileLookup(zoom, x, y)?.takeIf { it.isExact }?.bitmap
    }

    private fun requestTileAsync(zoom: Int, x: Int, y: Int, key: String) {
        if (!inFlight.add(key)) return
        scope.launch {
            try {
                var decoded: ImageBitmap? = null
                for (url in buildTileCandidateUrls(zoom, x, y)) {
                    decoded = fetchNativeTile(url)
                    if (decoded != null) break
                }

                if (decoded != null) {
                    cache.put(key, decoded)
                    _tileUpdateTick.value = _tileUpdateTick.value + 1
                }
            } catch (_: Exception) {
                // Graceful offline fallback: subtle grid remains visible
            } finally {
                inFlight.remove(key)
            }
        }
    }

    private suspend fun fetchNativeTile(url: String): ImageBitmap? {
        val host = runCatching { java.net.URI(url).host?.lowercase(Locale.US) }.getOrNull()
        val isOsmHost = host != null && (host.contains("openstreetmap.org") || host.contains("openstreetmap.fr"))
        val executeFetch: () -> ImageBitmap? = {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "ManhuntGPS-Android/1.12 (tactical-gps-game)")
                    .header("Accept", "image/png,image/jpeg,image/webp,*/*;q=0.8")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val contentType = resp.header("Content-Type")
                    val etag = resp.header("ETag")
                    val bytes = resp.body?.bytes() ?: return@use null
                    if (isBlockedPlaceholderTile(contentType, etag, bytes)) return@use null
                    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use null
                    raw.asImageBitmap()
                }
            }.getOrNull()
        }
        return if (isOsmHost && host != null) {
            val sem = osmHostSemaphores.getOrPut(host) { Semaphore(OSM_MAX_CONCURRENT_PER_HOST) }
            sem.withPermit { executeFetch() }
        } else {
            executeFetch()
        }
    }

    companion object {
        private const val DISK_CACHE_MAX_BYTES = 48L * 1024L * 1024L
        private const val OSM_MAX_CONCURRENT_PER_HOST = 2
        private val osmSubdomains = arrayOf("a", "b", "c")

        // Known Esri "Map data not yet available" HTTP 200 placeholder tile signature
        internal const val ESRI_NO_DATA_ETAG = "1s4u7l9lo7u68"
        internal const val ESRI_NO_DATA_BYTE_SIZE = 2521
        internal const val ESRI_NO_DATA_MD5 = "f27d9de7f80c13501f470595e327aa6d"

        internal fun isBlockedPlaceholderTile(
            contentType: String?,
            etag: String?,
            bytes: ByteArray
        ): Boolean {
            if (bytes.isEmpty()) return true
            val normalizedType = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US)
            if (normalizedType != null && !normalizedType.startsWith("image/")) {
                return true
            }
            val normalizedEtag = etag
                ?.trim()
                ?.removePrefix("W/")
                ?.removePrefix("w/")
                ?.trim('"')
                ?.lowercase(Locale.US)
            if (normalizedEtag == ESRI_NO_DATA_ETAG) return true
            if (normalizedEtag != null && normalizedEtag.startsWith("wm-")) return true
            if (bytes.size == ESRI_NO_DATA_BYTE_SIZE && md5Hex(bytes) == ESRI_NO_DATA_MD5) {
                return true
            }
            return false
        }

        private fun md5Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("MD5").digest(bytes)
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
            }
            return sb.toString()
        }

        internal fun buildTileCandidateUrls(zoom: Int, x: Int, y: Int): List<String> {
            val osmSub = osmSubdomains[((x + y) % 3 + 3) % 3]
            return buildList {
                // 1. Esri World Topo Map: ultra-clean, low-contrast, zero POI clutter, z=2..19, 100% keyless
                // Note: ArcGIS REST tile order is /tile/{z}/{y}/{x}
                add("https://services.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/$zoom/$y/$x")
                // 2. OpenStreetMap Humanitarian (HOT): clean muted pastel OSM style (supports up to z=18)
                if (zoom <= 18) {
                    add("https://$osmSub.tile.openstreetmap.fr/hot/$zoom/$x/$y.png")
                }
                // 3. Official OpenStreetMap Standard (keyless, up to z=19)
                if (zoom <= 19) {
                    add("https://tile.openstreetmap.org/$zoom/$x/$y.png")
                }
                // 4. OpenStreetMap France fallback
                add("https://$osmSub.tile.openstreetmap.fr/osmfr/$zoom/$x/$y.png")
            }
        }
    }
}
