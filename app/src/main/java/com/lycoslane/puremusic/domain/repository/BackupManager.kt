package com.lycoslane.puremusic.domain.repository

import android.content.Context
import android.net.Uri
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.preferences.AppPreferences
import com.lycoslane.puremusic.core.preferences.ThemeMode
import com.lycoslane.puremusic.ui.theme.PureAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object BackupManager {

    suspend fun exportBackupJson(
        context: Context,
        uri: Uri,
        preferences: AppPreferences,
        tracks: List<TrackEntity>
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val s = preferences.settings.value
            val root = JSONObject().apply {
                put("version", 1)
                put("exportedAtMs", System.currentTimeMillis())
                put("settings", JSONObject().apply {
                    put("themeMode", s.themeMode.name)
                    put("accent", s.lightAccent.id)
                    put("languageCode", s.languageCode)
                    put("defaultSpeed", s.defaultSpeed.toDouble())
                    put("defaultPitchSemitones", s.defaultPitchSemitones)
                    put("skipIntroOutroSilence", s.skipIntroOutroSilence)
                    put("eqEnabled", s.eqEnabled)
                    put("eqPreset", s.eqPreset)
                })
                val tracksArr = JSONArray()
                tracks.filter { it.playCount > 0 || it.isFavorite || it.trimStartMs > 0 || it.trimEndMs > 0 || it.fadeInMs > 0 || it.fadeOutMs > 0 }
                    .forEach { t ->
                        tracksArr.put(JSONObject().apply {
                            put("filePath", t.filePath)
                            put("playCount", t.playCount)
                            put("lastPlayedAtMs", t.lastPlayedAtMs)
                            put("isFavorite", t.isFavorite)
                            put("trimStartMs", t.trimStartMs)
                            put("trimEndMs", t.trimEndMs)
                            put("fadeInMs", t.fadeInMs)
                            put("fadeOutMs", t.fadeOutMs)
                        })
                    }
                put("tracks", tracksArr)
            }
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

    suspend fun importBackupJson(
        context: Context,
        uri: Uri,
        preferences: AppPreferences
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@runCatching false
            val root = JSONObject(raw)
            val s = root.optJSONObject("settings") ?: return@runCatching false
            val theme = runCatching { ThemeMode.valueOf(s.optString("themeMode")) }.getOrDefault(ThemeMode.SYSTEM)
            val accent = PureAccent.fromId(s.optString("accent", PureAccent.VIOLET.id))
            preferences.update { cur ->
                cur.copy(
                    themeMode = theme,
                    lightAccent = accent,
                    darkAccent = accent,
                    languageCode = s.optString("languageCode", cur.languageCode),
                    defaultSpeed = s.optDouble("defaultSpeed", cur.defaultSpeed.toDouble()).toFloat(),
                    defaultPitchSemitones = s.optInt("defaultPitchSemitones", cur.defaultPitchSemitones),
                    skipIntroOutroSilence = s.optBoolean("skipIntroOutroSilence", cur.skipIntroOutroSilence),
                    eqEnabled = s.optBoolean("eqEnabled", cur.eqEnabled),
                    eqPreset = s.optString("eqPreset", cur.eqPreset)
                )
            }
            true
        }.getOrDefault(false)
    }
}
