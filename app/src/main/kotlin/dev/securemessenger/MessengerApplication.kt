package dev.securemessenger

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import dev.securemessenger.data.calls.CallManager
import dev.securemessenger.data.sync.SyncJobService
import javax.inject.Inject

@HiltAndroidApp
class MessengerApplication : Application() {
    @Inject lateinit var callManager: CallManager

    override fun onCreate() {
        super.onCreate()
        SyncJobService.schedule(this)
    }
}
