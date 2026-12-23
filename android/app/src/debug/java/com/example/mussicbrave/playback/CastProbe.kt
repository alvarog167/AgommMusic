package com.example.mussicbrave.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Pruebas: `adb shell am broadcast -n com.example.mussicbrave/.playback.CastProbe --es a on` (on, off, up, down). */
class CastProbe : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getStringExtra("a")) {
            "on" -> Casting.connect(CastDevice("prueba", "Tele de prueba", "Chromecast", "10.0.2.2", 8009))
            "off" -> Casting.disconnect()
            "up" -> Casting.changeVolume(0.8f)
        }
        android.util.Log.i("CastProbe", "activo=${Casting.active} aviso=${Casting.notice}")
    }
}
