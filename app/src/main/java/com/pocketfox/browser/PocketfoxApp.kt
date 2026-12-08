package com.pocketfox.browser

import android.app.Application

class PocketfoxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.applyTheme(this)
    }
}
