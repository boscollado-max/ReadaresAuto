package com.example.radares

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

class RadarCarService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = RadarScreen(carContext)
    }
}

class RadarScreen(ctx: CarContext) : Screen(ctx) {
    private val listener: () -> Unit = { invalidate() }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { RadarState.listeners.add(listener); invalidate() }
            override fun onStop(owner: LifecycleOwner) { RadarState.listeners.remove(listener) }
        })
    }

    override fun onGetTemplate(): Template {
        val s = RadarState
        val limitTxt = s.speedLimit?.let { "Límite: $it km/h" } ?: "Límite: --"
        val radarTxt = s.radarMeters?.let {
            "⚠ RADAR a $it m" + (s.radarLimit?.let { l -> " (límite $l)" } ?: "")
        } ?: "Sin radares cercanos"
        val status = if (s.running) "Velocidad: ${s.speedKmh} km/h"
                     else "Abre la app en el móvil y pulsa «Iniciar»"
        val pane = Pane.Builder()
            .addRow(Row.Builder().setTitle(limitTxt).addText(status).build())
            .addRow(Row.Builder().setTitle(radarTxt).build())
            .build()
        return PaneTemplate.Builder(pane)
            .setHeaderAction(Action.APP_ICON)
            .setTitle("Radares")
            .build()
    }
}
