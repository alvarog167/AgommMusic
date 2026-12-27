package com.example.mussicbrave

import android.media.AudioDeviceInfo.*
import com.example.mussicbrave.playback.AudioOutput
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioOutputTest {
    private fun key(vararg d: Pair<Int, String>) = AudioOutput.pick(d.toList()).key

    @Test
    fun elQueSuena() {
        val movil = TYPE_BUILTIN_SPEAKER to "Pixel"
        assertEquals("speaker", key()); assertEquals("speaker", key(movil, TYPE_TELEPHONY to "Pixel"))
        assertEquals("cable", key(movil, TYPE_WIRED_HEADPHONES to "Pixel"))
        assertEquals("bt:Coche", key(movil, TYPE_BLUETOOTH_A2DP to "Coche", TYPE_WIRED_HEADSET to "Pixel"))
        assertEquals("usb:DAC", key(movil, TYPE_USB_DEVICE to "DAC "))
        assertEquals("el manos libres solo es para llamadas", "speaker", key(movil, TYPE_BLUETOOTH_SCO to "Coche"))
    }
}
