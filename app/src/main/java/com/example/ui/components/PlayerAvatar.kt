package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.ObsidianBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.min

object AvatarCodec {
    private val bitmapCache = object : LruCache<String, ImageBitmap>(64) {}

    fun encodeUriToBase64(context: Context, uri: Uri): String? {
        return runCatching {
            val sourceBitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxDim = maxOf(info.size.width, info.size.height)
                    if (maxDim > 256) {
                        val scale = 256f / maxDim.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                var sampleSize = 1
                while (maxDim / (sampleSize * 2) >= 256) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@runCatching null
            }

            val size = min(sourceBitmap.width, sourceBitmap.height).coerceAtLeast(1)
            val xOffset = ((sourceBitmap.width - size) / 2).coerceAtLeast(0)
            val yOffset = ((sourceBitmap.height - size) / 2).coerceAtLeast(0)
            val cropped = Bitmap.createBitmap(sourceBitmap, xOffset, yOffset, size, size)
            val targetPx = 96
            val scaled = if (size != targetPx) {
                Bitmap.createScaledBitmap(cropped, targetPx, targetPx, true)
            } else {
                cropped
            }

            val out = ByteArrayOutputStream()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, 68, out)
            } else {
                @Suppress("DEPRECATION")
                scaled.compress(Bitmap.CompressFormat.WEBP, 68, out)
            }
            val bytes = out.toByteArray()
            if (scaled != cropped) scaled.recycle()
            if (cropped != sourceBitmap) cropped.recycle()
            sourceBitmap.recycle()

            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    fun getCachedBitmap(avatarData: String?): ImageBitmap? {
        if (avatarData.isNullOrBlank()) return null
        val cacheKey = "${avatarData.length}_${avatarData.hashCode()}"
        return bitmapCache.get(cacheKey)
    }

    fun decodeBase64Bitmap(avatarData: String?): ImageBitmap? {
        if (avatarData.isNullOrBlank()) return null
        val cacheKey = "${avatarData.length}_${avatarData.hashCode()}"
        bitmapCache.get(cacheKey)?.let { return it }

        val cleanBase64 = avatarData.substringAfter("base64,", avatarData)
        return runCatching {
            val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            if (bmp != null) {
                bitmapCache.put(cacheKey, bmp)
            }
            bmp
        }.getOrNull()
    }
}

@Composable
fun PlayerAvatarCircle(
    callsign: String,
    avatarData: String?,
    borderColor: Color,
    size: Dp = 40.dp,
    borderWidth: Dp = 2.dp,
    modifier: Modifier = Modifier
) {
    val imageBitmap by produceState(
        initialValue = AvatarCodec.getCachedBitmap(avatarData),
        key1 = avatarData
    ) {
        if (avatarData.isNullOrBlank()) {
            value = null
            return@produceState
        }
        val cached = AvatarCodec.getCachedBitmap(avatarData)
        if (cached != null) {
            value = cached
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            AvatarCodec.decodeBase64Bitmap(avatarData)
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (imageBitmap != null) ObsidianBg else ElevatedSlate)
            .border(borderWidth, borderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val bmp = imageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "Photo de $callsign",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        } else {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = "Avatar par défaut de $callsign",
                tint = borderColor,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}
