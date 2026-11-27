package com.pomodoro.app

import android.app.Application
import com.pomodoro.app.data.Store
import com.pomodoro.app.engine.Pomodoro

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Pomodoro.createChannels(this)
    }
}
