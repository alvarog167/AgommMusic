package com.example.mussicbrave

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.AppEqualizer
import com.example.mussicbrave.playback.AudioOutput
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Un ecualizador para cada aparato. Al acabar deja los ajustes como estaban. */
@RunWith(AndroidJUnit4::class)
class EcualizadorTest {
    @Test
    fun cadaUnoElSuyo() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val p = c.getSharedPreferences("app_equalizer", Context.MODE_PRIVATE); val before = p.all
        try {
            p.edit().clear().commit()
            AppEqualizer.init(c)
            val casa = AudioOutput.SPEAKER; val coche = AudioOutput("bt:Coche", "Coche", AudioOutput.Kind.BLUETOOTH)
            val now = { AppEqualizer.state.value.let { if (it.enabled) it.preset else "no" } }
            AppEqualizer.setPerDevice(false); AppEqualizer.outputChanged(casa); AppEqualizer.setPreset("Voz")
            AppEqualizer.outputChanged(coche); assertEquals("sin activarlo, el mismo para todos", "Voz", now())
            AppEqualizer.outputChanged(casa); AppEqualizer.setPerDevice(true)
            AppEqualizer.outputChanged(coche); assertEquals("uno nuevo empieza igual", "Voz", now())
            AppEqualizer.setPreset("Rock"); val rock = AppEqualizer.state.value.levels
            AppEqualizer.outputChanged(casa); assertEquals("Voz", now())
            AppEqualizer.setEnabled(false)
            AppEqualizer.outputChanged(coche); assertEquals("Rock", now()); assertEquals(rock, AppEqualizer.state.value.levels)
            AppEqualizer.outputChanged(casa); assertEquals("no", now())
        } finally {
            AppEqualizer.setPerDevice(false)
            p.edit().clear().apply { before.forEach { (k, v) -> if (v is String) putString(k, v) else if (v is Boolean) putBoolean(k, v) } }.commit()
        }
    }
}
