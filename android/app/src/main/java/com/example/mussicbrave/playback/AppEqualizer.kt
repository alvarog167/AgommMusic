package com.example.mussicbrave.playback

import android.content.Context
import android.media.audiofx.Equalizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/**
 * Ecualizador propio (como el de Spotify): funciona en todos los móviles, aunque no traigan
 * ecualizador del sistema. Se aplica al reproductor principal y al del fundido entre canciones.
 *
 * Guarda los ajustes por frecuencia (no por número de banda) para que un preajuste suene igual
 * aunque cada móvil tenga bandas distintas.
 */
object AppEqualizer {

    /** Estado que ve la pantalla del ecualizador. Niveles en dB, una entrada por banda. */
    data class State(
        val enabled: Boolean = false,
        val preset: String = "Plano",
        val frequencies: List<Int> = DEFAULT_FREQS, // Hz
        val levels: List<Float> = DEFAULT_FREQS.map { 0f },
        val minDb: Float = -12f,
        val maxDb: Float = 12f
    )

    private val DEFAULT_FREQS = listOf(60, 230, 910, 3600, 14000)

    /** Preajustes en dB para graves → agudos (se adaptan a las bandas de cada móvil). */
    val PRESETS: Map<String, List<Float>> = linkedMapOf(
        "Plano" to listOf(0f, 0f, 0f, 0f, 0f),
        "Graves" to listOf(6f, 4f, 0f, 0f, 0f),
        "Graves potentes" to listOf(9f, 6f, 1f, 0f, 1f),
        "Agudos" to listOf(0f, 0f, 0f, 4f, 6f),
        "Voz" to listOf(-2f, 0f, 4f, 3f, 0f),
        "Pop" to listOf(-1f, 2f, 4f, 2f, -1f),
        "Rock" to listOf(5f, 3f, -1f, 3f, 5f),
        "Reggaeton" to listOf(7f, 4f, 0f, 2f, 3f),
        "Electrónica" to listOf(6f, 3f, 0f, 2f, 5f),
        "Acústico" to listOf(3f, 1f, 2f, 3f, 2f),
        "Noche" to listOf(-3f, -1f, 2f, 1f, -3f)
    )

    private const val PREFS = "app_equalizer"
    private val effects = HashMap<String, Equalizer>()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val p = appContext!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val freqs = p.getString("freqs", null)?.let { parseInts(it) } ?: DEFAULT_FREQS
        val levels = p.getString("levels", null)?.let { parseFloats(it) }?.takeIf { it.size == freqs.size } ?: freqs.map { 0f }
        _state.value = State(
            enabled = p.getBoolean("enabled", false),
            preset = p.getString("preset", "Plano")!!,
            frequencies = freqs,
            levels = levels
        )
        _perDevice.value = p.getBoolean("per_device", false)
        AudioOutput.watch(appContext!!, ::outputChanged)
    }

    internal fun outputChanged(to: AudioOutput) {
        if (to == _output.value && ready) return
        ready = true
        _output.value = to
        if (_perDevice.value) load(to)
    }

    // ------------------------------------------------------------------ Uno para cada aparato

    private val _output = MutableStateFlow(AudioOutput.SPEAKER)
    /** Por dónde suena ahora. */
    val output: StateFlow<AudioOutput> = _output
    private val _perDevice = MutableStateFlow(false)
    /** Cada aparato (cascos, coche, altavoz) recuerda su ecualizador. */
    val perDevice: StateFlow<Boolean> = _perDevice
    private var ready = false

    /** Al activarlo, lo que hay puesto queda para el aparato que suena; los demás empiezan igual hasta que los cambies. */
    fun setPerDevice(on: Boolean) {
        val p = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
        p.edit().putBoolean("per_device", on).apply()
        _perDevice.value = on
        if (!on) return
        p.edit().putString("base", pack(_state.value)).apply()
        if (p.contains(slot(_output.value))) load(_output.value) else save()
    }

    private fun slot(o: AudioOutput) = "device_" + o.key

    private fun load(o: AudioOutput) {
        val p = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
        val saved = p.getString(slot(o), null) ?: p.getString("base", null) ?: return
        runCatching {
            val j = org.json.JSONObject(saved)
            val freqs = parseInts(j.getString("freqs"))!!; val levels = parseFloats(j.getString("levels"))!!
            val now = _state.value
            update(now.copy(enabled = j.getBoolean("enabled"), preset = j.getString("preset"), levels = now.frequencies.map { interpolate(freqs, levels, it) }))
        }
    }

    private fun pack(s: State) = org.json.JSONObject().put("enabled", s.enabled).put("preset", s.preset)
        .put("freqs", JSONArray(s.frequencies).toString()).put("levels", JSONArray(s.levels.map { it.toDouble() }).toString()).toString()

    /** Engancha el ecualizador a la sesión de audio de un reproductor ("main" / "secondary"). */
    fun attach(context: Context, slot: String, audioSessionId: Int) {
        init(context)
        if (audioSessionId <= 0) return
        effects.remove(slot)?.let { runCatching { it.release() } }
        try {
            val eq = Equalizer(0, audioSessionId)
            effects[slot] = eq
            // Las bandas reales de este móvil
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val freqs = (0 until bands).map { eq.getCenterFreq(it.toShort()) / 1000 }
            val current = _state.value
            if (freqs != current.frequencies) {
                // Adaptamos lo guardado (o el preajuste) a las bandas reales
                val adapted = PRESETS[current.preset]?.let { mapToBands(it, freqs) }
                    ?: freqs.map { f -> interpolate(current.frequencies, current.levels, f) }
                _state.value = current.copy(frequencies = freqs, levels = adapted)
            }
            _state.value = _state.value.copy(minDb = range[0] / 100f, maxDb = range[1] / 100f)
            apply(eq)
            save()
        } catch (e: Throwable) {
            Log.w("AppEqualizer", "Ecualizador no disponible", e)
        }
    }

    fun detachAll() {
        effects.values.forEach { runCatching { it.release() } }
        effects.clear()
    }

    fun setEnabled(on: Boolean) = update(_state.value.copy(enabled = on))

    fun setPreset(name: String) {
        val values = PRESETS[name] ?: return
        update(_state.value.copy(enabled = true, preset = name, levels = mapToBands(values, _state.value.frequencies)))
    }

    fun setBand(index: Int, db: Float) {
        val s = _state.value
        val levels = s.levels.toMutableList().also { if (index in it.indices) it[index] = db.coerceIn(s.minDb, s.maxDb) }
        update(s.copy(enabled = true, preset = "Personalizado", levels = levels))
    }

    private fun update(new: State) {
        _state.value = new
        effects.values.forEach(::apply)
        save()
    }

    private fun apply(eq: Equalizer) {
        runCatching {
            val s = _state.value
            s.levels.forEachIndexed { i, db ->
                if (i < eq.numberOfBands) eq.setBandLevel(i.toShort(), (db * 100).toInt().toShort())
            }
            eq.enabled = s.enabled
        }
    }

    private fun save() {
        val ctx = appContext ?: return
        val s = _state.value
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", s.enabled)
            .putString("preset", s.preset)
            .putString("freqs", JSONArray(s.frequencies).toString())
            .putString("levels", JSONArray(s.levels.map { it.toDouble() }).toString())
            .apply { if (_perDevice.value && ready) putString(slot(_output.value), pack(s)) }
            .apply()
    }

    /** Un preajuste de 5 puntos (60 Hz … 14 kHz) llevado a las bandas que tenga el móvil. */
    private fun mapToBands(values: List<Float>, freqs: List<Int>): List<Float> =
        freqs.map { f -> interpolate(DEFAULT_FREQS, values, f) }

    /** Interpolación en escala logarítmica de frecuencia (como se oye). */
    private fun interpolate(xs: List<Int>, ys: List<Float>, f: Int): Float {
        if (xs.isEmpty()) return 0f
        if (f <= xs.first()) return ys.first()
        if (f >= xs.last()) return ys.last()
        val lf = Math.log(f.toDouble())
        for (i in 0 until xs.lastIndex) {
            val a = Math.log(xs[i].toDouble()); val b = Math.log(xs[i + 1].toDouble())
            if (lf in a..b) return (ys[i] + (ys[i + 1] - ys[i]) * ((lf - a) / (b - a))).toFloat()
        }
        return 0f
    }

    private fun parseInts(raw: String) = runCatching { JSONArray(raw).let { a -> (0 until a.length()).map { a.getInt(it) } } }.getOrNull()
    private fun parseFloats(raw: String) = runCatching { JSONArray(raw).let { a -> (0 until a.length()).map { a.getDouble(it).toFloat() } } }.getOrNull()
}
