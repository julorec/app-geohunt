package com.example.hardware

import android.graphics.Bitmap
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class TileDrawLookup(
    val bitmap: ImageBitmap,
    val srcOffset: IntOffset,
    val srcSize: IntSize,
    val isExact: Boolean
)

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

    // 36 MB memory-bounded cache (~144 full 256x256 ARGB tiles)
    private val cache = object : LruCache<String, ImageBitmap>(36 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
        }
    }
    private val inFlight = Collections.synchronizedSet(mutableSetOf<String>())

    private val _tileUpdateTick = MutableStateFlow(0)
    val tileUpdateTick: StateFlow<Int> = _tileUpdateTick.asStateFlow()

    private val osmFrSubdomains = arrayOf("a", "b", "c")

    /**
     * Returns either the exact cached tile, or the best available cached ancestor sub-region
     * while the target tile downloads asynchronously (zero blank flashes, zero API key required).
     */
    fun getOrRequestTileLookup(zoom: Int, x: Int, y: Int): TileDrawLookup? {
        val clampedZoom = zoom.coerceIn(0, 20)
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

        // Walk up up to 4 ancestor zoom levels to provide instant smooth fallback while loading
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
                // 100% keyless OSM France tiles (supports zoom 1..20 with crisp French/European detail)
                val subdomain = osmFrSubdomains[((x + y) % 3 + 3) % 3]
                val osmFrUrl = "https://$subdomain.tile.openstreetmap.fr/osmfr/$key.png"
                var decoded = fetchAndRemapTile(osmFrUrl)

                // Automatic keyless fallback to official OSM Standard tiles (zoom 1..19)
                if (decoded == null && zoom <= 19) {
                    val osmStdUrl = "https://tile.openstreetmap.org/$key.png"
                    decoded = fetchAndRemapTile(osmStdUrl)
                }

                if (decoded != null) {
                    cache.put(key, decoded)
                    _tileUpdateTick.value = _tileUpdateTick.value + 1
                }
            } catch (_: Exception) {
                // Graceful offline fallback: tactical radar grid stays visible
            } finally {
                inFlight.remove(key)
            }
        }
    }

    private fun fetchAndRemapTile(url: String): ImageBitmap? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "ManhuntGPS-Android/1.7 (tactical-gps-game)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                if (bytes.isEmpty()) return@use null
                val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use null
                val styled = TacticalTileRemapper.remapToTacticalDark(raw)
                if (styled !== raw) {
                    raw.recycle()
                }
                styled.asImageBitmap()
            }
        }.getOrNull()
    }
}

internal object TacticalTileRemapper {
    // Target dark tactical palette (RGB triples matching high-contrast night cartography)
    private const val LAND_R = 22f
    private const val LAND_G = 34f
    private const val LAND_B = 43f // #16222B

    private const val PARK_R = 12f
    private const val PARK_G = 58f
    private const val PARK_B = 32f // #0C3A20

    private const val FOREST_R = 8f
    private const val FOREST_G = 44f
    private const val FOREST_B = 23f // #082C17

    private const val WATER_R = 6f
    private const val WATER_G = 14f
    private const val WATER_B = 24f // #060E18

    private const val BUILDING_R = 37f
    private const val BUILDING_G = 49f
    private const val BUILDING_B = 71f // #253147

    private const val FOOTPATH_R = 76f
    private const val FOOTPATH_G = 96f
    private const val FOOTPATH_B = 124f // #4C607C

    private const val MINOR_ROAD_R = 93f
    private const val MINOR_ROAD_G = 113f
    private const val MINOR_ROAD_B = 142f // #5D718E

    private const val MAJOR_ROAD_R = 117f
    private const val MAJOR_ROAD_G = 139f
    private const val MAJOR_ROAD_B = 169f // #758BA9

    private const val LABEL_R = 220f
    private const val LABEL_G = 229f
    private const val LABEL_B = 240f // #DCE5F0

    fun remapToTacticalDark(source: Bitmap, isVoyager: Boolean = false): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return source
        val total = width * height
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        for (i in 0 until total) {
            pixels[i] = remapPixel(pixels[i], isVoyager = isVoyager)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    fun remapPixel(argb: Int, isVoyager: Boolean = false): Int {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF

        val lum = (299 * r + 587 * g + 114 * b) / 1000f
        val minC = min(r, min(g, b)).toFloat()
        val maxC = max(r, max(g, b)).toFloat()
        val sat = maxC - minC

        // 1. Monotonic neutral base layer:
        //    - Dark labels (lum <= 185) fade smoothly & monotonically into dark slate so subpixel
        //      font anti-aliasing stays silky-smooth with zero ringing.
        //    - Mid-high neutrals map cleanly to buildings (#253147) and terrain (#16222B).
        val bldgEdge0 = if (isVoyager) 231f else 222f
        val bldgEdge1 = if (isVoyager) 242f else 234f

        var outR: Float
        var outG: Float
        var outB: Float

        when {
            lum <= 65f -> {
                outR = LABEL_R; outG = LABEL_G; outB = LABEL_B
            }
            lum < 185f -> {
                val lin = ((lum - 65f) / 120f).coerceIn(0f, 1f)
                val t = lin.toDouble().pow(0.85).toFloat()
                outR = lerp(LABEL_R, BUILDING_R, t)
                outG = lerp(LABEL_G, BUILDING_G, t)
                outB = lerp(LABEL_B, BUILDING_B, t)
            }
            lum <= bldgEdge0 -> {
                outR = BUILDING_R; outG = BUILDING_G; outB = BUILDING_B
            }
            lum < bldgEdge1 -> {
                val t = smoothstep(bldgEdge0, bldgEdge1, lum)
                outR = lerp(BUILDING_R, LAND_R, t)
                outG = lerp(BUILDING_G, LAND_G, t)
                outB = lerp(BUILDING_B, LAND_B, t)
            }
            else -> {
                outR = LAND_R; outG = LAND_G; outB = LAND_B
            }
        }

        // 2. Pure white residential / minor roads (#FFFFFF) separated cleanly from warm beige land
        val whiteRoadEdge0 = if (isVoyager) 247.5f else 243f
        val whiteRoadW = smoothstep(whiteRoadEdge0, 254.5f, minC) *
            (1f - smoothstep(4f, 11f, sat))
        if (whiteRoadW > 0.001f) {
            outR = lerp(outR, MINOR_ROAD_R, whiteRoadW)
            outG = lerp(outG, MINOR_ROAD_G, whiteRoadW)
            outB = lerp(outB, MINOR_ROAD_B, whiteRoadW)
        }

        // Preserve readability of dark labels drawn on top of parks, water, or colored roads
        val labelProtect = 1f - smoothstep(95f, 165f, lum)

        // 3. Water / Ponds / Rivers (OSM #AAD3DF / #B5D0D0)
        val waterW = smoothstep(14f, 32f, (b - r).toFloat()) *
            smoothstep(-4f, 8f, (b - g).toFloat()) *
            (1f - labelProtect)
        if (waterW > 0.001f) {
            outR = lerp(outR, WATER_R, waterW)
            outG = lerp(outG, WATER_G, waterW)
            outB = lerp(outB, WATER_B, waterW)
        }

        // 4. Parks / Green spaces / Forests (OSM #C8FACC/#ADD19E/#CDEBB0)
        val greenExcess = min(g - r, g - b).toFloat()
        val greenW = smoothstep(6f, 18f, greenExcess) *
            smoothstep(110f, 165f, lum) *
            (1f - waterW) *
            (1f - labelProtect)
        if (greenW > 0.001f) {
            val forestShade = 1f - smoothstep(195f, 232f, lum)
            val targetGreenR = lerp(PARK_R, FOREST_R, forestShade)
            val targetGreenG = lerp(PARK_G, FOREST_G, forestShade)
            val targetGreenB = lerp(PARK_B, FOREST_B, forestShade)
            outR = lerp(outR, targetGreenR, greenW)
            outG = lerp(outG, targetGreenG, greenW)
            outB = lerp(outB, targetGreenB, greenW)
        }

        // 5. Dashed footpaths / trails (OSM salmon #FA8072) vs major colored roads (#FCD6A4, #F9B29C, #E892A2, #F7FABF)
        val footW = smoothstep(44f, 76f, (r - g).toFloat()) *
            (1f - smoothstep(152f, 178f, g.toFloat())) *
            (1f - smoothstep(125f, 155f, b.toFloat())) *
            smoothstep(105f, 145f, lum) *
            (1f - labelProtect)
        if (footW > 0.001f) {
            outR = lerp(outR, FOOTPATH_R, footW)
            outG = lerp(outG, FOOTPATH_G, footW)
            outB = lerp(outB, FOOTPATH_B, footW)
        }

        val warmRoadW = smoothstep(18f, 38f, (r - b).toFloat()) *
            smoothstep(190f, 222f, r.toFloat()) *
            smoothstep(135f, 168f, lum) *
            (1f - greenW) *
            (1f - footW) *
            (1f - waterW) *
            (1f - labelProtect)
        if (warmRoadW > 0.001f) {
            outR = lerp(outR, MAJOR_ROAD_R, warmRoadW)
            outG = lerp(outG, MAJOR_ROAD_G, warmRoadW)
            outB = lerp(outB, MAJOR_ROAD_B, warmRoadW)
        }

        val ri = outR.toInt().coerceIn(0, 255)
        val gi = outG.toInt().coerceIn(0, 255)
        val bi = outB.toInt().coerceIn(0, 255)
        return (a shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = max(0f, min(1f, (x - edge0) / (edge1 - edge0)))
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}



