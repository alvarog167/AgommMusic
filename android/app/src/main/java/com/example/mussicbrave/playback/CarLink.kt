package com.example.mussicbrave.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Si el móvil está conectado a Android Auto. Lo dice la propia app de Android Auto: avisa cuando cambia, y entonces se le
 * pregunta. Es lo mismo que hace CarConnection, de androidx.car.app, sin traerse la biblioteca entera.
 */
internal object CarLink {
    private const val CHANGED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
    private const val STATE = "CarConnectionState"
    private val HOST: Uri = Uri.parse("content://androidx.car.app.connection")

    private val main = Handler(Looper.getMainLooper())
    private val asking = AtomicBoolean()
    private var watching = false

    /** Empieza a estar pendiente. Se puede llamar más de una vez. */
    fun start(c: Context) {
        val app = c.applicationContext
        if (!watching) {
            watching = true
            // El aviso viene de otra app. No se cree lo que traiga: solo sirve para volver a preguntar
            ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = look(app)
            }, IntentFilter(CHANGED), ContextCompat.RECEIVER_EXPORTED)
        }
        look(app)
    }

    /** Pregunta cómo está ahora, sin hacer esperar a la pantalla. */
    fun look(c: Context) {
        val app = c.applicationContext
        if (!asking.compareAndSet(false, true)) { main.postDelayed({ if (!asking.get()) look(app) }, 500); return }
        Thread({
            val now = try { connected(app) } finally { asking.set(false) }
            main.post { Assistant.drive(app, now) }
        }, "coche").start()
    }

    private fun connected(c: Context): Boolean {
        if (c.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) return true // la app va instalada en el propio coche
        return runCatching {
            c.contentResolver.query(HOST, arrayOf(STATE), null, null, null)?.use { q ->
                val i = q.getColumnIndex(STATE); i >= 0 && q.moveToFirst() && q.getInt(i) != 0
            }
        }.getOrNull() == true // sin Android Auto en el móvil no hay a quién preguntar
    }
}
