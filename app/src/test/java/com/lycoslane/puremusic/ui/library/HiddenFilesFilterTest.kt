package com.lycoslane.puremusic.ui.library

import com.lycoslane.puremusic.core.database.TrackEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenFilesFilterTest {

    private fun track(
        filePath: String,
        folderPath: String,
        title: String = "Track",
        contentUri: String? = null
    ) = TrackEntity(
        id = 1L,
        filePath = filePath,
        contentUri = contentUri,
        folderPath = folderPath,
        fileSizeBytes = 1024L,
        lastModifiedMs = 0L,
        title = title,
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        addedAtMs = 0L
    )

    @Test
    fun detectsHiddenFoldersAndNestedSubfolders() {
        assertTrue(isHiddenFolderPath(".thumbnails"))
        assertTrue(isHiddenFolderPath("Music/.Trash-1000"))
        assertTrue(isHiddenFolderPath("Music/.hidden/Jazz"))
        assertFalse(isHiddenFolderPath("Music/Jazz/Miles Davis"))
        assertFalse(isHiddenFolderPath("Music/Vol. 1/CD2"))
    }

    @Test
    fun detectsHiddenFileNamesInPathsAndPercentEncodedSafUris() {
        assertTrue(isHiddenFileName("/storage/emulated/0/Music/._01_track.mp3"))
        assertTrue(isHiddenFileName("content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F._song.flac"))
        assertTrue(isHiddenFileName("content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F%2Ehidden.mp3"))
        assertFalse(isHiddenFileName("content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F01%20-%20Blue%20in%20Green.flac"))
    }

    @Test
    fun doesNotHideTrackSolelyBecauseId3TitleStartsWithDot() {
        val visibleTrack = track(
            filePath = "content://docs/document/primary%3AMusic%2F01_ready_for_it.mp3",
            folderPath = "Music/Album",
            title = "...Ready For It?"
        )
        assertFalse(isHiddenTrack(visibleTrack))

        val hiddenFileTrack = track(
            filePath = "content://docs/document/primary%3AMusic%2F._01_ready_for_it.mp3",
            folderPath = "Music/Album",
            title = "Normal Title"
        )
        assertTrue(isHiddenTrack(hiddenFileTrack))

        val hiddenFolderTrack = track(
            filePath = "content://docs/document/primary%3AMusic%2F.sync%2F01.mp3",
            folderPath = "Music/.sync",
            title = "Normal Title"
        )
        assertTrue(isHiddenTrack(hiddenFolderTrack))
    }
}
