package com.dynperm.ghost

import android.app.Application
import com.dynperm.ghost.data.ConfigManager

class GhostApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ConfigManager.init(this)
    }
}
