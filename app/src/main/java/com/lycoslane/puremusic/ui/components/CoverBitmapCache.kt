package com.lycoslane.puremusic.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object CoverBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(64)

    fun getCached(path: String): ImageBitmap? = cache.get(path)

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
