package com.agomm.music

import com.sun.jna.Function
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Guid.GUID
import com.sun.jna.ptr.PointerByReference

/** Por dónde suena el PC ahora: el altavoz o los cascos que tiene elegidos Windows. */
data class AudioOutput(val key: String, val name: String) {
    companion object {
        @Suppress("FunctionName")
        private interface Ole : Library {
            fun CoInitializeEx(reserved: Pointer?, mode: Int): Int
            fun CoUninitialize()
            fun CoCreateInstance(clsid: Pointer, outer: Pointer?, context: Int, iid: Pointer, out: PointerByReference): Int
            fun CoTaskMemFree(p: Pointer)
            fun PropVariantClear(p: Pointer): Int
        }
        private val ole by lazy { Native.load("ole32", Ole::class.java) }
        private fun guid(s: String) = GUID("{$s}").apply { write() }
        // Se guardan aquí para que Java no se los lleve: Windows recibe su dirección
        private val enumerator = guid("BCDE0395-E52F-467C-8E3D-C4579291692E")
        private val iEnumerator = guid("A95664D2-9614-4F35-A746-DE8DB63617E6")
        private val friendlyName by lazy { Memory(20).apply { write(0, guid("A45C254E-DF1C-4EFD-8020-67D146A850E0").pointer.getByteArray(0, 16), 0, 16); setInt(16, 14) } }

        private fun Pointer.com(slot: Int, vararg args: Any?): Int =
            Function.getFunction(getPointer(0).getPointer(slot * Native.POINTER_SIZE.toLong()), Function.ALT_CONVENTION).invokeInt(arrayOf(this, *args))
        private inline fun <T> Pointer.used(block: (Pointer) -> T): T = try { block(this) } finally { com(2) } // Release

        /** null si no hay ninguno o no se puede saber. */
        fun now(): AudioOutput? = runCatching {
            val com = ole.CoInitializeEx(null, 0) >= 0
            try {
                val ref = PointerByReference()
                if (ole.CoCreateInstance(enumerator.pointer, null, 1, iEnumerator.pointer, ref) < 0) return null
                ref.value.used { all ->
                    if (all.com(4, 0, 1, ref) < 0) return null // GetDefaultAudioEndpoint: salida, multimedia
                    ref.value.used { device ->
                        if (device.com(5, ref) < 0) return null // GetId
                        val id = ref.value.getWideString(0).also { ole.CoTaskMemFree(ref.value) }
                        var name = ""
                        if (device.com(4, 0, ref) >= 0) ref.value.used { props -> // OpenPropertyStore
                            val v = Memory(24).apply { clear() }
                            if (props.com(5, friendlyName, v) >= 0) { // GetValue
                                if (v.getShort(0).toInt() == 31) name = v.getPointer(8)?.getWideString(0).orEmpty()
                                ole.PropVariantClear(v)
                            }
                        }
                        AudioOutput(id, name.trim())
                    }
                }
            } finally { if (com) ole.CoUninitialize() }
        }.getOrNull()
    }
}
