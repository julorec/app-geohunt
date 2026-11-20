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
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Collections
import java.util.concurrent.TimeUnit

data class TileDrawLookup(
    val bitmap: ImageBitmap,
    val srcOffset: IntOffset,
    val srcSize: IntSize,
    val isExact: Boolean
)

/**
 * Fetches crisp, keyless OpenStreetMap-based Retina (@2x, 512x512) cartography tiles
 * (CARTO Voyager clean OSM primary, CARTO Positron secondary, OSM Standard fallback)
 * without destructive pixel-by-pixel color remapping.
 */
class OsmTileManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        })
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    // 64 MB memory-bounded cache (~64 full 512x512 @2x ARGB Retina tiles)
    private val cache = object : LruCache<String, ImageBitmap>(64 * 1024) {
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

    private fun fetchNativeTile(url: String): ImageBitmap? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "ManhuntGPS-Android/1.10 (tactical-gps-game)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                if (bytes.isEmpty()) return@use null
                val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use null
                raw.asImageBitmap()
            }
        }.getOrNull()
    }

    companion object {
        private val cartoSubdomains = arrayOf("a", "b", "c", "d")
        private val osmFrSubdomains = arrayOf("a", "b", "c")

        internal fun buildTileCandidateUrls(zoom: Int, x: Int, y: Int): List<String> {
            val cartoSub = cartoSubdomains[((x + y) % 4 + 4) % 4]
            val osmSub = osmFrSubdomains[((x + y) % 3 + 3) % 3]
            val key = "$zoom/$x/$y"
            return buildList {
                // 1. Clean minimalist low-contrast OpenStreetMap HD @2x (CARTO Voyager)
                add("https://$cartoSub.basemaps.cartocdn.com/rastertiles/voyager/$key@2x.png")
                // 2. Ultra-clean neutral low-contrast OSM HD @2x fallback (CARTO Positron)
                add("https://$cartoSub.basemaps.cartocdn.com/light_all/$key@2x.png")
                // 3. Keyless OpenStreetMap France fallback
                add("https://$osmSub.tile.openstreetmap.fr/osmfr/$key.png")
                // 4. Keyless official OpenStreetMap Standard fallback
                if (zoom <= 19) {
                    add("https://tile.openstreetmap.org/$key.png")
                }
            }
        }
    }
}
