package com.example.radares

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.speech.tts.TextToSpeech
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors

class RadarService : Service(), LocationListener {

    data class Camera(val id: Long, val lat: Double, val lon: Double, val limit: Int?)

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var lastFetch: Location? = null
    private var lastFetchTime = 0L
    @Volatile private var fetching = false
    @Volatile private var cameras: List<Camera> = emptyList()
    private val alerted = mutableSetOf<Long>()
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var lm: LocationManager

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") { stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("radar", "Radares", NotificationManager.IMPORTANCE_LOW))
        val n: Notification = Notification.Builder(this, "radar")
            .setContentTitle("Avisos de radares activos")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(1, n)

        tts = TextToSpeech(this) {
            if (it == TextToSpeech.SUCCESS) { tts?.language = Locale("es", "ES"); ttsReady = true }
        }
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this)
            RadarState.running = true
        } catch (e: SecurityException) { stopSelf() }
        RadarState.notifyChange()
        return START_STICKY
    }

    override fun onDestroy() {
        try { lm.removeUpdates(this) } catch (_: Exception) {}
        tts?.shutdown()
        executor.shutdownNow()
        RadarState.running = false
        RadarState.speedLimit = null; RadarState.radarMeters = null
        RadarState.notifyChange()
        super.onDestroy()
    }

    override fun onLocationChanged(loc: Location) {
        RadarState.speedKmh = (loc.speed * 3.6f).toInt()
        val now = System.currentTimeMillis()
        val last = lastFetch
        if (!fetching && (last == null || loc.distanceTo(last) > 250 || now - lastFetchTime > 60_000)) {
            fetch(loc)
        }
        evaluateCameras(loc)
        RadarState.notifyChange()
    }

    private fun evaluateCameras(loc: Location) {
        var best: Camera? = null
        var bestDist = Float.MAX_VALUE
        val res = FloatArray(1)
        for (c in cameras) {
            Location.distanceBetween(loc.latitude, loc.longitude, c.lat, c.lon, res)
            val d = res[0]
            if (d > 1000) { alerted.remove(c.id); continue }
            if (loc.hasBearing() && loc.speed > 2f) {
                val target = Location("x").apply { latitude = c.lat; longitude = c.lon }
                var diff = Math.abs(loc.bearingTo(target) - loc.bearing) % 360
                if (diff > 180) diff = 360 - diff
                if (diff > 70) continue // el radar queda detrás o al lado
            }
            if (d < bestDist) { bestDist = d; best = c }
        }
        if (best != null && bestDist <= 600) {
            RadarState.radarMeters = bestDist.toInt()
            RadarState.radarLimit = best.limit
            if (bestDist <= 500 && alerted.add(best.id) && ttsReady) {
                val lim = best.limit ?: RadarState.speedLimit
                val txt = "Radar a ${(bestDist / 50).toInt() * 50} metros" +
                        (if (lim != null) ", límite $lim" else "")
                tts?.speak(txt, TextToSpeech.QUEUE_FLUSH, null, "radar")
            }
        } else {
            RadarState.radarMeters = null
            RadarState.radarLimit = null
        }
    }

    private fun fetch(loc: Location) {
        fetching = true
        lastFetch = loc
        lastFetchTime = System.currentTimeMillis()
        val lat = loc.latitude; val lon = loc.longitude
        executor.execute {
            try {
                val q = "[out:json][timeout:15];(" +
                        "node(around:2500,$lat,$lon)[highway=speed_camera];" +
                        "way(around:25,$lat,$lon)[highway][maxspeed];" +
                        ");out tags center;"
                val conn = URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 8000; conn.readTimeout = 15000
                conn.setRequestProperty("User-Agent", "RadaresAuto/1.0")
                conn.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
                val body = conn.inputStream.bufferedReader().readText()
                val els = JSONObject(body).getJSONArray("elements")
                val cams = mutableListOf<Camera>()
                var road: Int? = null
                for (i in 0 until els.length()) {
                    val e = els.getJSONObject(i)
                    val tags = e.optJSONObject("tags")
                    val limit = parseLimit(tags?.optString("maxspeed"))
                    if (e.getString("type") == "node") {
                        cams.add(Camera(e.getLong("id"), e.getDouble("lat"), e.getDouble("lon"), limit))
                    } else if (road == null) {
                        road = limit
                    }
                }
                cameras = cams
                RadarState.speedLimit = road
                RadarState.notifyChange()
            } catch (_: Exception) {
                lastFetch = null // reintentar en la siguiente posición
            } finally {
                fetching = false
            }
        }
    }

    private fun parseLimit(s: String?): Int? {
        if (s.isNullOrBlank()) return null
        Regex("^(\\d{2,3})").find(s)?.let { return it.groupValues[1].toInt() }
        return when {
            s.endsWith("urban") -> 50
            s.endsWith("rural") -> 90
            s.endsWith("motorway") -> 120
            else -> null
        }
    }

    @Deprecated("compat")
    override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
}
