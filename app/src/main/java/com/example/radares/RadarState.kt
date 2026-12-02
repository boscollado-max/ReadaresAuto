package com.example.radares

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

object RadarState {
    @Volatile var speedKmh: Int = 0
    @Volatile var speedLimit: Int? = null
    @Volatile var radarMeters: Int? = null
    @Volatile var radarLimit: Int? = null
    @Volatile var running: Boolean = false

    val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun notifyChange() {
        main.post { listeners.forEach { it() } }
    }
}
