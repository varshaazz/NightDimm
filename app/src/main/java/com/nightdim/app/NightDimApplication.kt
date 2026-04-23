package com.nightdim.app

import android.app.Application
import android.app.UiModeManager
import android.content.res.Configuration


class NightDimApplication : Application() {

    override fun onCreate() {
        super.onCreate()


        val uiModeManager = getSystemService(UI_MODE_SERVICE) as UiModeManager
        uiModeManager.nightMode = UiModeManager.MODE_NIGHT_YES
    }
}
