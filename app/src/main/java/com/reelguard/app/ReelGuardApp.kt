package com.reelguard.app

import android.app.Application
import androidx.room.Room
import com.reelguard.app.analysis.ProtectionCheckWorker
import com.reelguard.app.data.ClockSource
import com.reelguard.app.data.db.ReelGuardDatabase
import com.reelguard.app.data.settingsDataStore
import com.reelguard.app.security.KeystorePepper

class ReelGuardApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(
            context = this,
            database = Room.databaseBuilder(this, ReelGuardDatabase::class.java, ReelGuardDatabase.NAME).build(),
            dataStore = settingsDataStore,
            clock = ClockSource.System,
            pepper = KeystorePepper(),
        )
        container.notifier.createChannels()
        container.load()
        ProtectionCheckWorker.schedule(this)
    }
}
