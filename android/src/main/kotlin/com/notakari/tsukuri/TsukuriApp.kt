package com.notakari.tsukuri

import android.app.Application
import com.notakari.tsukuri.core.AndroidSystem

class TsukuriApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AndroidSystem.start(this)
    }
}
