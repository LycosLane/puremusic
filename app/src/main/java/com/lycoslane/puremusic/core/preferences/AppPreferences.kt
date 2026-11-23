package com.lycoslane.puremusic.core.preferences

import android.content.Context
import android.content.SharedPreferences
import com.lycoslane.puremusic.core.audio.EnergyFlow
import com.lycoslane.puremusic.core.audio.EqPresetItem
import com.lycoslane.puremusic.core.audio.EqPresets
import com.lycoslane.puremusic.core.audio.MoodMixConfig
import com.lycoslane.puremusic.ui.theme.PureAccent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class ViewMode { GRID, LIST }
enum class FolderDisplayMode { NAVIGATE_FOLDERS, SHOW_ALL_FOLDERS }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val lightAccent: PureAccent = PureAccent.VIOLET,
    val darkAccent: PureAccent = PureAccent.VIOLET,
    val languageCode: String = LocaleHelper.LANG_ENGLISH,
    val viewMode: ViewMode = ViewMode.GRID,
    val folderDisplayMode: FolderDisplayMode = FolderDisplayMode.NAVIGATE_FOLDERS,
    val showNextUpPreview: Boolean = true,
    val lyricsEnabled: Boolean = false,
    val uiZoom: Float = 1.0f,
    // Global audio defaults (inherited by Folder/Album/Track unless overridden)
    val defaultSpeed: Float = 1.0f,
    val defaultPitchSemitones: Int = 0,
    val skipIntroOutroSilence: Boolean = false,
    val eqEnabled: Boolean = false,
    val eqPreset: String = "flat",
    val eqBandsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val eqPresets: List<EqPresetItem> = EqPresets.defaultPresets,
    val replayGainEnabled: Boolean = false,
    val hearingGuardMaxPercent: Int = 100,
    // Mood Mix
    val moodMix: MoodMixConfig = MoodMixConfig(),
    // Party Mode (DJ Crossfade + Optional Soft BPM Match)
    val partyModeEnabled: Boolean = false,
    val partyCrossfadeSeconds: Int = 10,
    val partyBpmMatchEnabled: Boolean = true,
    // Play tracking threshold
    val playThresholdPercent: Int = 50,
    val playThresholdMinSeconds: Int = 30,
    // Root folders configured by user
    val musicRootPaths: Set<String> = emptySet()
)

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("puremusic_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val theme = runCatching {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)

        val view = runCatching {
            ViewMode.valueOf(prefs.getString("view_mode", ViewMode.GRID.name) ?: ViewMode.GRID.name)
        }.getOrDefault(ViewMode.GRID)

        val folderMode = runCatching {
            FolderDisplayMode.valueOf(
                prefs.getString("folder_display_mode", FolderDisplayMode.NAVIGATE_FOLDERS.name)
                    ?: FolderDisplayMode.NAVIGATE_FOLDERS.name
            )
        }.getOrDefault(FolderDisplayMode.NAVIGATE_FOLDERS)

        val flow = runCatching {
            EnergyFlow.valueOf(prefs.getString("mood_energy_flow", EnergyFlow.STEADY.name) ?: EnergyFlow.STEADY.name)
        }.getOrDefault(EnergyFlow.STEADY)

        val bandsStr = prefs.getString("eq_bands_mb", "0,0,0,0,0") ?: "0,0,0,0,0"
        val bands = bandsStr.split(",").mapNotNull { it.toIntOrNull() }.let {
            if (it.size == 5) it else listOf(0, 0, 0, 0, 0)
        }

        return AppSettings(
            themeMode = theme,
            lightAccent = PureAccent.fromId(prefs.getString("light_accent", PureAccent.VIOLET.id) ?: PureAccent.VIOLET.id),
            darkAccent = PureAccent.fromId(prefs.getString("dark_accent", PureAccent.VIOLET.id) ?: PureAccent.VIOLET.id),
            languageCode = prefs.getString("language_code", LocaleHelper.LANG_ENGLISH) ?: LocaleHelper.LANG_ENGLISH,
            viewMode = view,
            folderDisplayMode = folderMode,
            showNextUpPreview = prefs.getBoolean("show_next_up_preview", true),
            lyricsEnabled = prefs.getBoolean("lyrics_enabled", false),
            uiZoom = prefs.getFloat("ui_zoom", 1.0f).coerceIn(0.8f, 1.6f),
            defaultSpeed = prefs.getFloat("default_speed", 1.0f).coerceIn(0.5f, 3.0f),
            defaultPitchSemitones = prefs.getInt("default_pitch", 0).coerceIn(-12, 12),
            skipIntroOutroSilence = prefs.getBoolean("skip_intro_outro_silence", false),
            eqEnabled = prefs.getBoolean("eq_enabled", false),
            eqPreset = prefs.getString("eq_preset", "flat") ?: "flat",
            eqBandsMb = bands,
            eqPresets = decodeEqPresets(prefs.getString("eq_presets_json", null)),
            replayGainEnabled = prefs.getBoolean("replay_gain_enabled", false),
            hearingGuardMaxPercent = prefs.getInt("hearing_guard_max_pct", 100).coerceIn(50, 100),
            moodMix = MoodMixConfig(
                enabled = prefs.getBoolean("mood_enabled", false),
                discoveryWeight = prefs.getFloat("mood_discovery", 0.5f).coerceIn(0f, 1f),
                energyFlow = flow,
                stayInEra = prefs.getBoolean("mood_stay_in_era", false)
            ),
            partyModeEnabled = prefs.getBoolean("party_mode_enabled", false),
            partyCrossfadeSeconds = prefs.getInt("party_crossfade_sec", 10).coerceIn(2, 15),
            partyBpmMatchEnabled = prefs.getBoolean("party_bpm_match_enabled", true),
            playThresholdPercent = prefs.getInt("play_threshold_pct", 50).coerceIn(10, 95),
            playThresholdMinSeconds = prefs.getInt("play_threshold_sec", 30).coerceIn(5, 120),
            musicRootPaths = prefs.getStringSet("music_roots", emptySet()) ?: emptySet()
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        _settings.update { current ->
            val next = transform(current)
            save(next)
            next
        }
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putString("theme_mode", s.themeMode.name)
            .putString("light_accent", s.lightAccent.id)
            .putString("dark_accent", s.darkAccent.id)
            .putString("language_code", s.languageCode)
            .putString("view_mode", s.viewMode.name)
            .putString("folder_display_mode", s.folderDisplayMode.name)
            .putBoolean("show_next_up_preview", s.showNextUpPreview)
            .putBoolean("lyrics_enabled", s.lyricsEnabled)
            .putFloat("ui_zoom", s.uiZoom)
            .putFloat("default_speed", s.defaultSpeed)
            .putInt("default_pitch", s.defaultPitchSemitones)
            .putBoolean("skip_intro_outro_silence", s.skipIntroOutroSilence)
            .putBoolean("eq_enabled", s.eqEnabled)
            .putString("eq_preset", s.eqPreset)
            .putString("eq_bands_mb", s.eqBandsMb.joinToString(","))
            .putString("eq_presets_json", encodeEqPresets(s.eqPresets))
            .putBoolean("replay_gain_enabled", s.replayGainEnabled)
            .putInt("hearing_guard_max_pct", s.hearingGuardMaxPercent.coerceIn(50, 100))
            .putBoolean("mood_enabled", s.moodMix.enabled)
            .putFloat("mood_discovery", s.moodMix.discoveryWeight)
            .putString("mood_energy_flow", s.moodMix.energyFlow.name)
            .putBoolean("mood_stay_in_era", s.moodMix.stayInEra)
            .putBoolean("party_mode_enabled", s.partyModeEnabled)
            .putInt("party_crossfade_sec", s.partyCrossfadeSeconds.coerceIn(2, 15))
            .putBoolean("party_bpm_match_enabled", s.partyBpmMatchEnabled)
            .putInt("play_threshold_pct", s.playThresholdPercent)
            .putInt("play_threshold_sec", s.playThresholdMinSeconds)
            .putStringSet("music_roots", s.musicRootPaths)
            .apply()
    }

    private fun decodeEqPresets(rawJson: String?): List<EqPresetItem> {
        if (rawJson.isNullOrBlank()) return EqPresets.defaultPresets
        return runCatching {
            val arr = JSONArray(rawJson)
            val parsed = ArrayList<EqPresetItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                val bandsJson = obj.optJSONArray("bandsMb")
                val bands = List(5) { bandIdx ->
                    (bandsJson?.optInt(bandIdx, 0) ?: 0).coerceIn(-1200, 1200)
                }
                parsed.add(
                    EqPresetItem(
                        id = id,
                        name = name,
                        bandsMb = bands,
                        isBuiltIn = obj.optBoolean("isBuiltIn", false)
                    )
                )
            }
            if (parsed.isEmpty()) {
                EqPresets.defaultPresets
            } else {
                val existingIds = parsed.map { it.id }.toSet()
                val missingDefaults = EqPresets.defaultPresets.filter { it.id !in existingIds }
                missingDefaults + parsed
            }
        }.getOrDefault(EqPresets.defaultPresets)
    }

    private fun encodeEqPresets(presets: List<EqPresetItem>): String {
        val arr = JSONArray()
        presets.forEach { preset ->
            arr.put(JSONObject().apply {
                put("id", preset.id)
                put("name", preset.name)
                put("isBuiltIn", preset.isBuiltIn)
                put("bandsMb", JSONArray(preset.bandsMb))
            })
        }
        return arr.toString()
    }
}
