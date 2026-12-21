package com.cashmere.svt.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private object RemoteImageCache {
    private const val MAX_BYTES = 16 * 1024 * 1024
    private val cache = object : LruCache<String, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }

    fun get(url: String): Bitmap? = cache.get(url)

    fun put(url: String, bitmap: Bitmap) {
        if (bitmap.byteCount <= MAX_BYTES / 2) cache.put(url, bitmap)
    }
}

@Composable
fun RemoteImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alpha: Float = 1f,
    fallback: @Composable () -> Unit = {}
) {
    val cleanUrl = url.trim().takeIf { it.startsWith("https://", ignoreCase = true) }.orEmpty()
    var bitmap by remember(cleanUrl) {
        mutableStateOf<ImageBitmap?>(if (cleanUrl.isEmpty()) null else RemoteImageCache.get(cleanUrl)?.asImageBitmap())
    }
    var failed by remember(cleanUrl) { mutableStateOf(false) }

    LaunchedEffect(cleanUrl) {
        if (cleanUrl.isEmpty() || bitmap != null) return@LaunchedEffect
        failed = false
        val loaded = withContext(Dispatchers.IO) {
            RemoteImageCache.get(cleanUrl)?.let { return@withContext it }
            runCatching {
                val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    instanceFollowRedirects = true
                }
                try {
                    if (conn.responseCode !in 200..299) null
                    else conn.inputStream.use { stream ->
                        BitmapFactory.decodeStream(stream)?.also { RemoteImageCache.put(cleanUrl, it) }
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
        if (loaded != null) bitmap = loaded.asImageBitmap() else failed = true
    }

    val current = bitmap
    if (current != null && !failed) {
        Image(
            bitmap = current,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            alpha = alpha
        )
    } else {
        Box(modifier) { fallback() }
    }
}
