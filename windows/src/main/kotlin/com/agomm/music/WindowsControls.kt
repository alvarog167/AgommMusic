package com.agomm.music

import androidx.compose.runtime.snapshotFlow
import com.sun.jna.CallbackReference
import com.sun.jna.Function
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.Guid.GUID
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Lo que suena, en los controles de Windows: el panel del volumen, la pantalla de bloqueo, las teclas del teclado
 * y los botones de los cascos. Es el «SystemMediaTransportControls» de Windows, al que se llama directamente.
 */
object WindowsControls {
    @Suppress("FunctionName")
    private interface Combase : Library {
        fun RoInitialize(mode: Int): Int
        fun WindowsCreateString(text: WString, length: Int, out: PointerByReference): Int
        fun WindowsDeleteString(text: Pointer?): Int
        fun RoGetActivationFactory(name: Pointer, iid: Pointer, out: PointerByReference): Int
        fun RoActivateInstance(name: Pointer, out: PointerByReference): Int
    }
    private val ro by lazy { Native.load("combase", Combase::class.java) }

    private fun ok(hr: Int) { if (hr < 0) throw IOException("Windows: 0x" + Integer.toHexString(hr)) }
    private fun guid(s: String) = GUID("{$s}").apply { write() }
    private val keep = ArrayList<Any>() // Windows recibe sus direcciones: Java no debe llevárselos
    private val interop = guid("ddb0472d-c911-4a1f-86d9-dc3d71a95f5a")
    private val iControls = guid("99fa3ff4-1742-42a6-902e-087d41f965ec")
    private val iControls2 = guid("ea98d2f6-7f3c-4af2-a586-72889808efb1")
    private val iUris = guid("44a9796f-723e-4fdf-a218-033e75b0c084")
    private val iStreams = guid("857309dc-3fbf-4e7d-986f-ef3b1a07a964")
    private val iTimeline = guid("5125316a-c3a2-475b-8507-93534dc88f15")
    private const val ON_BUTTON = "0557e996-7b23-5bae-aa81-ea0d671143a4"
    private const val ON_SEEK = "44e34f15-bdc0-50a7-ace4-39e91fb753f1"
    private const val UNKNOWN = "00000000-0000-0000-c000-000000000046"
    private const val AGILE = "94ea2b94-e9cc-49e0-c0ff-ee64ca8f5b90"

    private fun Pointer.com(slot: Int, vararg args: Any?): Int =
        Function.getFunction(getPointer(0).getPointer(slot * Native.POINTER_SIZE.toLong()), Function.ALT_CONVENTION).invokeInt(arrayOf(this, *args))
    private fun Pointer.release() { com(2) }
    private fun Pointer.ask(iid: GUID): Pointer { val r = PointerByReference(); ok(com(0, iid.pointer, r)); return r.value }

    private inline fun <T> hstring(text: String, use: (Pointer?) -> T): T {
        val r = PointerByReference()
        ok(ro.WindowsCreateString(WString(text), text.length, r))
        try { return use(r.value) } finally { ro.WindowsDeleteString(r.value) }
    }
    private fun factory(name: String, iid: GUID): Pointer = hstring(name) { n -> val r = PointerByReference(); ok(ro.RoGetActivationFactory(n!!, iid.pointer, r)); r.value }

    // ------------------------------------------------------------------ Un aviso de Windows, atendido desde Java

    private interface Ask : StdCallLibrary.StdCallCallback { fun callback(me: Pointer, iid: Pointer, out: Pointer): Int }
    private interface Count : StdCallLibrary.StdCallCallback { fun callback(me: Pointer): Int }
    private interface Tell : StdCallLibrary.StdCallCallback { fun callback(me: Pointer, sender: Pointer?, args: Pointer?): Int }

    private fun handler(iid: String, on: (Pointer) -> Unit): Pointer {
        val mine = setOf(iid, UNKNOWN, AGILE).map { guid(it).pointer.getByteArray(0, 16).toList() }.toSet()
        val table = Memory(4L * Native.POINTER_SIZE); val self = Memory(Native.POINTER_SIZE.toLong())
        val calls = listOf(
            object : Ask { override fun callback(me: Pointer, iid: Pointer, out: Pointer): Int { val yes = iid.getByteArray(0, 16).toList() in mine; out.setPointer(0, if (yes) me else null); return if (yes) 0 else 0x80004002.toInt() } },
            object : Count { override fun callback(me: Pointer) = 2 }, // vive lo que viva la app
            object : Count { override fun callback(me: Pointer) = 1 },
            object : Tell { override fun callback(me: Pointer, sender: Pointer?, args: Pointer?): Int { runCatching { args?.let(on) }; return 0 } }
        )
        calls.forEachIndexed { i, c -> table.setPointer(i.toLong() * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(c)) }
        self.setPointer(0, table)
        keep += table; keep += self; keep.addAll(calls)
        return self
    }

    // ------------------------------------------------------------------ Lo que se cuenta

    private var controls: Pointer? = null
    private var display: Pointer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Se engancha a la ventana de la app. Devuelve false si este Windows no puede. */
    fun start(window: java.awt.Window): Boolean {
        if (controls != null) return true
        if (!System.getProperty("os.name").orEmpty().contains("Windows", true)) return false
        return runCatching {
            ro.RoInitialize(0) // si ya lo estaba, da igual
            val ref = PointerByReference()
            val c = factory("Windows.Media.SystemMediaTransportControls", interop).let { f ->
                try { ok(f.com(6, Native.getComponentPointer(window), iControls.pointer, ref)); ref.value } finally { f.release() }
            }
            for (slot in intArrayOf(11, 13, 15, 17, 25, 27)) ok(c.com(slot, 1.toByte())) // encendido, play, parar, pausa, anterior y siguiente
            val token = Memory(8)
            ok(c.com(32, handler(ON_BUTTON) { args -> val b = IntByReference(); if (args.com(6, b) >= 0) javax.swing.SwingUtilities.invokeLater { pressed(b.value) } }, token))
            ok(c.com(8, ref)); val d = ref.value
            ok(d.com(7, 1)) // es música
            runCatching {
                val c2 = c.ask(iControls2)
                try { ok(c2.com(13, handler(ON_SEEK) { args -> val at = com.sun.jna.ptr.LongByReference(); if (args.com(6, at) >= 0) javax.swing.SwingUtilities.invokeLater { Player.seek(at.value / 10_000) } }, token)) } finally { c2.release() }
            }.onFailure { System.err.println("Controles de Windows, barra: $it") }
            controls = c; display = d
            follow()
            true
        }.onFailure { System.err.println("Controles de Windows: $it") }.getOrDefault(false)
    }

    private fun pressed(button: Int) {
        when (button) {
            0 -> if (!Player.isPlaying) Player.toggle()
            1, 2 -> if (Player.isPlaying) Player.toggle()
            6 -> Player.next()
            7 -> Player.previous()
        }
    }

    private fun follow() {
        scope.launch { snapshotFlow { Player.current }.collectLatest { s -> delay(120); runCatching { song(s) }.onFailure { System.err.println("Controles de Windows, canción: $it") } } }
        scope.launch { snapshotFlow { Player.isPlaying to (Player.current == null) }.collectLatest { (on, none) -> runCatching { ok(controls!!.com(7, if (none) 0 else if (on) 3 else 4)) } } }
        // La barra de tiempo: Windows la mueve solo entre aviso y aviso
        scope.launch {
            var told = Triple("", 0L, false); var at = 0L; var on = 0L
            while (true) {
                val id = Player.current?.id.orEmpty(); val pos = Player.positionMs; val now = System.currentTimeMillis()
                val state = Triple(id, Player.durationMs, Player.isPlaying)
                val guess = if (told.third) at + (now - on) else at
                if (id.isNotEmpty() && state.second > 0 && (state != told || kotlin.math.abs(guess - pos) > 1500 || now - on > 10_000)) { told = state; at = pos; on = now; runCatching { timeline(pos, state.second) } }
                delay(500)
            }
        }
    }

    private fun song(s: Song?) {
        val d = display ?: return
        ok(d.com(16)); ok(d.com(7, 1)) // borrar lo anterior; es música
        if (s != null) {
            val ref = PointerByReference()
            ok(d.com(12, ref)); val music = ref.value
            try { hstring(s.title) { ok(music.com(7, it)) }; hstring(s.artist) { ok(music.com(11, it)) } } finally { music.release() }
            if (s.thumbnailUrl.startsWith("http")) runCatching { cover(s.thumbnailUrl).let { try { ok(d.com(11, it)) } finally { it.release() } } }
        }
        ok(d.com(17)) // enseñarlo
    }

    private fun cover(url: String): Pointer {
        val ref = PointerByReference()
        val uris = factory("Windows.Foundation.Uri", iUris)
        val uri = try { hstring(url) { ok(uris.com(6, it, ref)) }; ref.value } finally { uris.release() }
        try {
            val streams = factory("Windows.Storage.Streams.RandomAccessStreamReference", iStreams)
            try { ok(streams.com(7, uri, ref)); return ref.value } finally { streams.release() }
        } finally { uri.release() }
    }

    private fun timeline(position: Long, duration: Long) {
        val c2 = (controls ?: return).ask(iControls2)
        try {
            val ref = PointerByReference()
            hstring("Windows.Media.SystemMediaTransportControlsTimelineProperties") { ok(ro.RoActivateInstance(it!!, ref)) }
            val any = ref.value
            try {
                val t = any.ask(iTimeline)
                try {
                    ok(t.com(7, 0L)); ok(t.com(9, duration * 10_000)); ok(t.com(11, 0L)); ok(t.com(13, duration * 10_000)); ok(t.com(15, position.coerceIn(0, duration) * 10_000))
                    ok(c2.com(12, t))
                } finally { t.release() }
            } finally { any.release() }
        } finally { c2.release() }
    }
}
