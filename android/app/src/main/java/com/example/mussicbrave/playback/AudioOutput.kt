package com.example.mussicbrave.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.mussicbrave.tr

/** Por dónde suena la música ahora: los cascos, el coche, el altavoz… Sirve para dar a cada uno su ecualizador. */
class AudioOutput(val key: String, private val name: String, private val kind: Kind) {
    enum class Kind { SPEAKER, CABLE, USB, BLUETOOTH }

    val label: String get() = name.ifBlank {
        when (kind) { Kind.SPEAKER -> tr("Altavoz del móvil"); Kind.CABLE -> tr("Auriculares con cable"); Kind.USB -> tr("Auriculares USB"); Kind.BLUETOOTH -> "Bluetooth" }
    }

    override fun equals(other: Any?) = other is AudioOutput && other.key == key
    override fun hashCode() = key.hashCode()

    companion object {
        val SPEAKER = AudioOutput("speaker", "", Kind.SPEAKER)

        /** Avisa ya mismo y cada vez que cambia. */
        fun watch(context: Context, onChange: (AudioOutput) -> Unit) {
            val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val main = Handler(Looper.getMainLooper())
            val tell = Runnable { onChange(now(audio)) }
            // Android tarda un instante en llevar el sonido al aparato que se acaba de conectar
            fun soon() { main.removeCallbacks(tell); main.post(tell); main.postDelayed(tell, 1200) }
            audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = soon()
                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = soon()
            }, main)
        }

        private fun now(audio: AudioManager): AudioOutput {
            val routed = if (Build.VERSION.SDK_INT >= 33) runCatching {
                audio.getAudioDevicesForAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            }.getOrNull().orEmpty() else emptyList()
            return pick(routed.ifEmpty { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.map { it.type to it.productName?.toString().orEmpty() })
        }

        /** De los conectados, el que se lleva la música: Bluetooth, luego USB, luego el cable y, si no, el altavoz. */
        internal fun pick(devices: List<Pair<Int, String>>): AudioOutput = devices.mapNotNull { (type, name) -> kindOf(type)?.let { it to name.trim() } }
            .maxByOrNull { it.first.ordinal }.let { best ->
                when (best?.first) {
                    null, Kind.SPEAKER -> SPEAKER
                    // El cable no dice qué auriculares son: Android pone el nombre del propio móvil
                    Kind.CABLE -> AudioOutput("cable", "", Kind.CABLE)
                    Kind.USB -> AudioOutput("usb:" + best.second, best.second, Kind.USB)
                    Kind.BLUETOOTH -> AudioOutput("bt:" + best.second, best.second, Kind.BLUETOOTH)
                }
            }

        private fun kindOf(type: Int): Kind? = when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST -> Kind.BLUETOOTH
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> Kind.USB
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_LINE_ANALOG -> Kind.CABLE
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> Kind.SPEAKER
            else -> null
        }
    }
}
