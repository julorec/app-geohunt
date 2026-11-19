package com.example.hardware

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
                                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                if (bmp != null) {
                                    cache.put(key, bmp.asImageBitmap())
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
