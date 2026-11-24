package com.lycoslane.puremusic.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object CoverBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(64)
    private val paletteCache = LruCache<String, Color>(64)

    fun getCached(path: String): ImageBitmap? = cache.get(path)

    fun getCachedAccent(path: String): Color? = paletteCache.get(path)

    fun evict(path: String) {
        cache.remove(path)
        paletteCache.remove(path)
    }

    suspend fun load(path: String): ImageBitmap? {
        cache.get(path)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists()) return@runCatching null
                BitmapFactory.decodeFile(path)?.asImageBitmap()?.also { bmp ->
                    cache.put(path, bmp)
                }
            }.getOrNull()
        }
    }

    suspend fun extractAccent(path: String): Color? {
        paletteCache.get(path)?.let { return it }
        val bmp = load(path) ?: return null
        return withContext(Dispatchers.Default) {
            runCatching {
                val palette = Palette.from(bmp.asAndroidBitmap()).generate()
                val argb = palette.vibrantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                argb?.let { Color(it).also { color -> paletteCache.put(path, color) } }
            }.getOrNull()
        }
    }
}

@Composable
fun rememberCoverBitmap(coverPath: String?): ImageBitmap? {
    if (coverPath.isNullOrBlank()) return null
    var bitmap by remember(coverPath) { mutableStateOf(CoverBitmapCache.getCached(coverPath)) }
    LaunchedEffect(coverPath) {
        if (bitmap == null) {
            bitmap = CoverBitmapCache.load(coverPath)
        }
    }
    return bitmap
}

@Composable
fun rememberCoverAccentColor(coverPath: String?, fallback: Color): Color {
    if (coverPath.isNullOrBlank()) return fallback
    var accent by remember(coverPath) { mutableStateOf(CoverBitmapCache.getCachedAccent(coverPath) ?: fallback) }
    LaunchedEffect(coverPath) {
        accent = CoverBitmapCache.extractAccent(coverPath) ?: fallback
    }
    return accent
}
