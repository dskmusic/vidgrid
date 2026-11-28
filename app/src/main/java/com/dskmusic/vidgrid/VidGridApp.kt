package com.dskmusic.vidgrid

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.dskmusic.vidgrid.data.ProjectStore
import com.dskmusic.vidgrid.export.ExportService
import com.dskmusic.vidgrid.settings.Prefs
import com.dskmusic.vidgrid.settings.PresetStore

class VidGridApp : Application() {
    companion object {
        lateinit var prefs: Prefs
        lateinit var store: ProjectStore
        lateinit var presets: PresetStore
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        store = ProjectStore(this)
        presets = PresetStore(this)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(ExportService.CHANNEL, getString(R.string.export_channel), NotificationManager.IMPORTANCE_LOW))
    }
}
