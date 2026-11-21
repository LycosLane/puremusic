package com.lycoslane.puremusic

import android.app.Application
import com.lycoslane.puremusic.core.audio.PlayerController
import com.lycoslane.puremusic.core.database.PureMusicDatabase
import com.lycoslane.puremusic.core.preferences.AppPreferences
import com.lycoslane.puremusic.domain.repository.MusicRepository

class PureMusicApplication : Application() {
    val database: PureMusicDatabase by lazy { PureMusicDatabase.getInstance(this) }
    val preferences: AppPreferences by lazy { AppPreferences(this) }
    val repository: MusicRepository by lazy { MusicRepository(this, database.dao()) }
    val playerController: PlayerController by lazy { PlayerController(this, database.dao(), preferences) }
}
