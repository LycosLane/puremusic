package com.lycoslane.puremusic.domain.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.lycoslane.puremusic.core.audio.EqPresets
import com.lycoslane.puremusic.core.database.PureMusicDao
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.network.OnlineMetadataClient
import com.lycoslane.puremusic.core.preferences.AppPreferences
import com.lycoslane.puremusic.core.preferences.FolderDisplayMode
import com.lycoslane.puremusic.core.preferences.LocaleHelper
import com.lycoslane.puremusic.core.preferences.ThemeMode
import com.lycoslane.puremusic.ui.theme.PureAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object BackupManager {

    private const val TAG = "BackupManager"
    private const val MAX_BACKUP_BYTES = 10 * 1024 * 1024
    private val validLanguages = setOf(LocaleHelper.LANG_ENGLISH, LocaleHelper.LANG_GERMAN)

    suspend fun exportBackupJson(
        context: Context,
        uri: Uri,
        preferences: AppPreferences,
        tracks: List<TrackEntity>
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val s = preferences.settings.value
            val root = JSONObject().apply {
                put("version", 2)
                put("exportedAtMs", System.currentTimeMillis())
                put("settings", JSONObject().apply {
                    put("themeMode", s.themeMode.name)
                    put("accent", s.lightAccent.id)
                    put("languageCode", s.languageCode)
                    put("folderDisplayMode", s.folderDisplayMode.name)
                    put("hideHiddenFiles", s.hideHiddenFiles)
                    put("defaultSpeed", s.defaultSpeed.toDouble())
                    put("defaultPitchSemitones", s.defaultPitchSemitones)
                    put("skipIntroOutroSilence", s.skipIntroOutroSilence)
                    put("eqEnabled", s.eqEnabled)
                    put("eqPreset", s.eqPreset)
                    put("eqBandsMb", JSONArray(s.eqBandsMb))
                    put("hearingGuardMaxPercent", s.hearingGuardMaxPercent)
                    put("replayGainEnabled", s.replayGainEnabled)
                })
                val tracksArr = JSONArray()
                tracks.filter {
                    it.playCount > 0 || it.skipCount > 0 || it.isFavorite ||
                        it.trimStartMs > 0 || it.trimEndMs > 0 || it.fadeInMs > 0 || it.fadeOutMs > 0
                }.forEach { t ->
                    tracksArr.put(JSONObject().apply {
                        put("filePath", t.filePath)
                        put("playCount", t.playCount)
                        put("skipCount", t.skipCount)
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
                out.flush()
            } ?: return@runCatching false
            true
        }.onFailure {
            Log.w(TAG, "exportBackupJson failed for $uri", it)
        }.getOrDefault(false)
    }

    suspend fun importBackupJson(
        context: Context,
        uri: Uri,
        preferences: AppPreferences,
        dao: PureMusicDao? = null
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use {
                OnlineMetadataClient.readBoundedBytes(it, MAX_BACKUP_BYTES)
            } ?: return@runCatching false
            val raw = String(bytes, Charsets.UTF_8)
            val root = JSONObject(raw)
            val s = root.optJSONObject("settings") ?: return@runCatching false
            val theme = runCatching { ThemeMode.valueOf(s.optString("themeMode")) }.getOrDefault(ThemeMode.SYSTEM)
            val folderMode = runCatching {
                FolderDisplayMode.valueOf(s.optString("folderDisplayMode"))
            }.getOrDefault(FolderDisplayMode.NAVIGATE_FOLDERS)
            val accent = PureAccent.fromId(
                if (s.isNull("accent")) PureAccent.VIOLET.id else s.optString("accent", PureAccent.VIOLET.id)
            )
            preferences.update { cur ->
                val rawLang = if (s.isNull("languageCode")) cur.languageCode else s.optString("languageCode", cur.languageCode)
                val safeLang = if (rawLang in validLanguages) rawLang else cur.languageCode

                val rawSpeed = s.optDouble("defaultSpeed", cur.defaultSpeed.toDouble())
                val safeSpeed = if (rawSpeed.isNaN() || rawSpeed.isInfinite()) {
                    cur.defaultSpeed
                } else {
                    rawSpeed.toFloat().coerceIn(0.5f, 3.0f)
                }

                val rawPreset = if (s.isNull("eqPreset")) cur.eqPreset else s.optString("eqPreset", cur.eqPreset).ifBlank { cur.eqPreset }
                val bandsJson = s.optJSONArray("eqBandsMb")
                val parsedBands = if (bandsJson != null && bandsJson.length() == 5) {
                    List(5) { idx -> bandsJson.optInt(idx, 0).coerceIn(-1500, 1500) }
                } else {
                    EqPresets.defaultBandsFor(rawPreset)
                        ?: cur.eqPresets.firstOrNull { it.id == rawPreset }?.bandsMb
                        ?: cur.eqBandsMb
                }

                cur.copy(
                    themeMode = theme,
                    lightAccent = accent,
                    darkAccent = accent,
                    languageCode = safeLang,
                    folderDisplayMode = folderMode,
                    hideHiddenFiles = s.optBoolean("hideHiddenFiles", cur.hideHiddenFiles),
                    defaultSpeed = safeSpeed,
                    defaultPitchSemitones = s.optInt("defaultPitchSemitones", cur.defaultPitchSemitones).coerceIn(-12, 12),
                    skipIntroOutroSilence = s.optBoolean("skipIntroOutroSilence", cur.skipIntroOutroSilence),
                    eqEnabled = s.optBoolean("eqEnabled", cur.eqEnabled),
                    eqPreset = rawPreset,
                    eqBandsMb = parsedBands,
                    hearingGuardMaxPercent = s.optInt("hearingGuardMaxPercent", cur.hearingGuardMaxPercent).coerceIn(50, 100),
                    replayGainEnabled = s.optBoolean("replayGainEnabled", cur.replayGainEnabled)
                )
            }

            val tracksArr = root.optJSONArray("tracks")
            if (dao != null && tracksArr != null && tracksArr.length() > 0) {
                val existingByPath = dao.getAllTracksOnce().associateBy { it.filePath }
                val toUpdate = ArrayList<TrackEntity>()
                for (i in 0 until tracksArr.length()) {
                    val obj = tracksArr.optJSONObject(i) ?: continue
                    val path = obj.optString("filePath")
                    val existing = existingByPath[path] ?: continue
                    var safeTrimStart = obj.optLong("trimStartMs", existing.trimStartMs).coerceAtLeast(0L)
                    var safeTrimEnd = obj.optLong("trimEndMs", existing.trimEndMs).coerceAtLeast(0L)
                    if (existing.durationMs > 0L) {
                        val maxTotal = (existing.durationMs - 500L).coerceAtLeast(0L)
                        if (safeTrimStart + safeTrimEnd > maxTotal) {
                            safeTrimStart = safeTrimStart.coerceAtMost(maxTotal)
                            safeTrimEnd = (maxTotal - safeTrimStart).coerceAtLeast(0L)
                        }
                    }
                    toUpdate.add(
                        existing.copy(
                            playCount = maxOf(existing.playCount, obj.optInt("playCount", existing.playCount).coerceAtLeast(0)),
                            skipCount = maxOf(existing.skipCount, obj.optInt("skipCount", existing.skipCount).coerceAtLeast(0)),
                            lastPlayedAtMs = maxOf(existing.lastPlayedAtMs, obj.optLong("lastPlayedAtMs", existing.lastPlayedAtMs).coerceAtLeast(0L)),
                            isFavorite = obj.optBoolean("isFavorite", existing.isFavorite),
                            trimStartMs = safeTrimStart,
                            trimEndMs = safeTrimEnd,
                            fadeInMs = obj.optLong("fadeInMs", existing.fadeInMs).coerceIn(0L, 10_000L),
                            fadeOutMs = obj.optLong("fadeOutMs", existing.fadeOutMs).coerceIn(0L, 10_000L)
                        )
                    )
                }
                if (toUpdate.isNotEmpty()) {
                    dao.updateTracks(toUpdate)
                }
            }
            true
        }.onFailure {
            Log.w(TAG, "importBackupJson failed for $uri", it)
        }.getOrDefault(false)
    }
}
