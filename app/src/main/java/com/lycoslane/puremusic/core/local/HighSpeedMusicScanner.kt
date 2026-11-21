package com.lycoslane.puremusic.core.local

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File

/**
 * High-speed direct filesystem scanner inspired by freedatadiet-mobile.
 * Uses direct java.io.File traversal when MANAGE_EXTERNAL_STORAGE is granted,
 * avoiding SAF IPC overhead on 100,000+ track libraries.
 */
object HighSpeedMusicScanner {

    val supportedExtensions = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav")

    fun hasDirectFileAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    fun getAvailableStorageRoots(context: Context): List<File> {
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: return listOfNotNull(Environment.getExternalStorageDirectory())
        return storageManager.storageVolumes
            .mapNotNull { volume ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    volume.directory
                } else {
                    null
                }
            }
            .ifEmpty { listOfNotNull(Environment.getExternalStorageDirectory()) }
    }

    fun scanAudioFilesDirect(rootDir: File): List<File> {
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
        return rootDir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in supportedExtensions }
            .toList()
    }
}
