package com.lycoslane.puremusic.core.preferences

import androidx.test.core.app.ApplicationProvider
import com.lycoslane.puremusic.core.audio.LoopMode
import com.lycoslane.puremusic.core.audio.QueueRepeatMode
import com.lycoslane.puremusic.core.audio.ShuffleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppPreferencesPlaybackStateTest {

    @Test
    fun hideHiddenFilesDefaultsToTrueAndPersistsToggle() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = AppPreferences(context)
        assertTrue(prefs.settings.value.hideHiddenFiles)

        prefs.update { it.copy(hideHiddenFiles = false) }
        val reloaded = AppPreferences(context)
        assertFalse(reloaded.settings.value.hideHiddenFiles)
    }

    @Test
    fun playbackStateRoundTripsQueueIndexPositionAndModes() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = AppPreferences(context)

        val expected = SavedPlaybackState(
            queueTrackIds = listOf(10L, 20L, 30L, 20L),
            currentIndex = 2,
            positionMs = 45_678L,
            loopMode = LoopMode.ALL,
            shuffleMode = ShuffleMode.DYNAMIC,
            queueRepeatMode = QueueRepeatMode.NEXT_10,
            sourcePlaylistId = 7L,
            sourcePlaylistName = "Late Night Jazz"
        )
        prefs.savePlaybackState(expected)

        val reloaded = AppPreferences(context).loadPlaybackState()
        assertEquals(expected, reloaded)
    }
}
