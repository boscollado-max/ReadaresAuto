package com.example.radares

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var info: TextView
    private val refresh: () -> Unit = {
        val s = RadarState
        info.text = if (s.running)
            "Activo\nVelocidad: ${s.speedKmh} km/h\nLímite: ${s.speedLimit ?: "--"}\n" +
            (s.radarMeters?.let { "Radar a $it m" } ?: "Sin radares cercanos")
        else "Detenido"
    }

    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it[Manifest.permission.ACCESS_FINE_LOCATION] == true) start()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(48, 48, 48, 48)
        }
        info = TextView(this).apply { textSize = 22f; gravity = Gravity.CENTER }
        val startBtn = Button(this).apply { text = "Iniciar"; setOnClickListener { askAndStart() } }
        val stopBtn = Button(this).apply {
            text = "Detener"
            setOnClickListener { startService(Intent(this@MainActivity, RadarService::class.java).setAction("STOP")) }
        }
        root.addView(info); root.addView(startBtn); root.addView(stopBtn)
        setContentView(root)
    }

    override fun onStart() { super.onStart(); RadarState.listeners.add(refresh); refresh() }
    override fun onStop() { super.onStop(); RadarState.listeners.remove(refresh) }

    private fun askAndStart() {
        val need = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED) start()
        else perms.launch(need.toTypedArray())
    }

    private fun start() =
        ContextCompat.startForegroundService(this, Intent(this, RadarService::class.java))
}
