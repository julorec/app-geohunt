package com.example.hardware

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

class OsmTileManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val cache = object : LruCache<String, ImageBitmap>(140) {}
    private val inFlight = Collections.synchronizedSet(mutableSetOf<String>())

    private val _tileUpdateTick = MutableStateFlow(0)
    val tileUpdateTick: StateFlow<Int> = _tileUpdateTick.asStateFlow()

    fun getOrRequestTile(zoom: Int, x: Int, y: Int): ImageBitmap? {
        val maxIndex = 1 shl zoom
        if (y < 0 || y >= maxIndex) return null
        val wrappedX = ((x % maxIndex) + maxIndex) % maxIndex
        val key = "$zoom/$wrappedX/$y"
        cache.get(key)?.let { return it }

        if (inFlight.add(key)) {
            scope.launch {
                try {
                    val req = Request.Builder()
                        .url("https://tile.openstreetmap.org/$key.png")
                        .header("User-Agent", "ManhuntGPS-Android/1.0 (tactical-gps-game)")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val bytes = resp.body?.bytes()
                            if (bytes != null && bytes.isNotEmpty()) {
                                val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                if (raw != null) {
                                    val styled = TacticalTileRemapper.remapToTacticalDark(raw)
                                    if (styled !== raw) {
                                        raw.recycle()
                                    }
                                    cache.put(key, styled.asImageBitmap())
                                    _tileUpdateTick.value = _tileUpdateTick.value + 1
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Graceful offline fallback: tactical radar grid stays visible
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        return null
    }
}

internal object TacticalTileRemapper {
    // Target dark tactical palette (RGB triples)
    private const val LAND_R = 22f
    private const val LAND_G = 34f
    private const val LAND_B = 43f // #16222B

    private const val PARK_R = 11f
    private const val PARK_G = 56f
    private const val PARK_B = 30f // #0B381E

    private const val FOREST_R = 8f
    private const val FOREST_G = 43f
    private const val FOREST_B = 22f // #082B16

    private const val WATER_R = 5f
    private const val WATER_G = 12f
    private const val WATER_B = 20f // #050C14

    private const val BUILDING_R = 35f
    private const val BUILDING_G = 45f
    private const val BUILDING_B = 66f // #232D42

    private const val CASING_R = 56f
    private const val CASING_G = 71f
    private const val CASING_B = 97f // #384761

    private const val FOOTPATH_R = 74f
    private const val FOOTPATH_G = 93f
    private const val FOOTPATH_B = 120f // #4A5D78

    private const val MINOR_ROAD_R = 88f
    private const val MINOR_ROAD_G = 106f
    private const val MINOR_ROAD_B = 132f // #586A84

    private const val MAJOR_ROAD_R = 107f
    private const val MAJOR_ROAD_G = 126f
    private const val MAJOR_ROAD_B = 155f // #6B7E9B

    private const val LABEL_R = 210f
    private const val LABEL_G = 220f
    private const val LABEL_B = 232f // #D2DCE8

    fun remapToTacticalDark(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return source
        val total = width * height
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        for (i in 0 until total) {
            pixels[i] = remapPixel(pixels[i])
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    fun remapPixel(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF

        val lum = (299 * r + 587 * g + 114 * b) / 1000f

        // 1. Neutral / Luminance-based base layer (labels, casings, buildings, terrain, minor roads)
        var outR: Float
        var outG: Float
        var outB: Float

        when {
            lum <= 65f -> {
                outR = LABEL_R; outG = LABEL_G; outB = LABEL_B
            }
            lum <= 112f -> {
                val t = smoothstep(65f, 112f, lum)
                outR = lerp(LABEL_R, CASING_R, t)
                outG = lerp(LABEL_G, CASING_G, t)
                outB = lerp(LABEL_B, CASING_B, t)
            }
            lum <= 172f -> {
                val t = smoothstep(112f, 172f, lum)
                outR = lerp(CASING_R, BUILDING_R, t)
                outG = lerp(CASING_G, BUILDING_G, t)
                outB = lerp(CASING_B, BUILDING_B, t)
            }
            lum <= 226f -> {
                outR = BUILDING_R; outG = BUILDING_G; outB = BUILDING_B
            }
            lum <= 234f -> {
                val t = smoothstep(226f, 234f, lum)
                outR = lerp(BUILDING_R, LAND_R, t)
                outG = lerp(BUILDING_G, LAND_G, t)
                outB = lerp(BUILDING_B, LAND_B, t)
            }
            lum <= 245f -> {
                outR = LAND_R; outG = LAND_G; outB = LAND_B
            }
            lum <= 251f -> {
                val t = smoothstep(245f, 251f, lum)
                outR = lerp(LAND_R, MINOR_ROAD_R, t)
                outG = lerp(LAND_G, MINOR_ROAD_G, t)
                outB = lerp(LAND_B, MINOR_ROAD_B, t)
            }
            else -> {
                outR = MINOR_ROAD_R; outG = MINOR_ROAD_G; outB = MINOR_ROAD_B
            }
        }

        // 2. Water / Ponds / Rivers (OSM #AAD3DF)
        val waterW = smoothstep(12f, 30f, (b - r).toFloat()) *
            smoothstep(-6f, 6f, (b - g).toFloat())
        if (waterW > 0.001f) {
            outR = lerp(outR, WATER_R, waterW)
            outG = lerp(outG, WATER_G, waterW)
            outB = lerp(outB, WATER_B, waterW)
        }

        // 3. Parks / Green spaces / Forests (OSM #C8FACC, #ADD19E, #CDEBB0, #AAE0CB)
        val greenExcess = min(g - r, g - b).toFloat()
        val greenW = smoothstep(7f, 22f, greenExcess) *
            smoothstep(85f, 150f, lum) *
            (1f - waterW)
        if (greenW > 0.001f) {
            val forestShade = 1f - smoothstep(185f, 222f, lum)
            val targetGreenR = lerp(PARK_R, FOREST_R, forestShade)
            val targetGreenG = lerp(PARK_G, FOREST_G, forestShade)
            val targetGreenB = lerp(PARK_B, FOREST_B, forestShade)
            outR = lerp(outR, targetGreenR, greenW)
            outG = lerp(outG, targetGreenG, greenW)
            outB = lerp(outB, targetGreenB, greenW)
        }

        // 4. Dashed footpaths / trails (OSM salmon #FA8072) vs major colored roads (#FCD6A4, #F9B29C, #E892A2, #F7FABF)
        val footW = smoothstep(42f, 76f, (r - g).toFloat()) *
            (1f - smoothstep(152f, 178f, g.toFloat())) *
            (1f - smoothstep(125f, 155f, b.toFloat())) *
            smoothstep(90f, 130f, lum)
        if (footW > 0.001f) {
            outR = lerp(outR, FOOTPATH_R, footW)
            outG = lerp(outG, FOOTPATH_G, footW)
            outB = lerp(outB, FOOTPATH_B, footW)
        }

        val warmRoadW = smoothstep(16f, 34f, (r - b).toFloat()) *
            smoothstep(185f, 218f, r.toFloat()) *
            (1f - greenW) *
            (1f - footW) *
            (1f - waterW)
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

