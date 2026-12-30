import com.agomm.music.*
import java.io.File

/** Lo que escribió el oído nuevo, corregido por cómo suena. args: carpeta con lista.txt (tus nombres), frases.txt y dicho-512.txt. */
fun main(args: Array<String>) {
    val dir = File(args[0]); var bad = 0
    val names = File(dir, "lista.txt").readLines().mapNotNull { l -> when (l.take(2)) { "+P" -> VoiceNames.Kind.LIST; "+A" -> VoiceNames.Kind.ARTIST; "+S" -> VoiceNames.Kind.SONG; else -> null }?.let { VoiceNames.Name(l.drop(3).trim(), it, true) } } +
        VoiceNames.famous.map { VoiceNames.Name(it, VoiceNames.Kind.ARTIST, false) }
    val key = File(dir, "frases.txt").readLines().map { it.split("|") }.associate { it[0] to Voice.plain(it[2]).replace(" ", "") }
    listOf("0", "512").forEach { ac ->
        val good = IntArray(2); val all = IntArray(2)
        File(dir, "dicho-$ac.txt").readLines().map { it.split("\t") }.forEach { (id, t) ->
            val f = VoiceNames.fix(t, names); val k = key.getValue(id.take(3)); val i = if (id[0] == 'd') 0 else 1; all[i]++
            if (k in Voice.plain(f ?: t).replace(" ", "").replace("raphael", "rafael")) good[i]++ else println("  $id  $t  →  $f")
        }
        println("ventana $ac: tuyos ${good[0]}/${all[0]}, de fuera ${good[1]}/${all[1]}")
    }
    // Lo que no es un nombre tuyo ni conocido no se toca
    listOf("Pon Bohemian Rhapsody.", "Pon música para dormir.", "Pon música.", "Siguiente canción.", "Pon jazz.", "Sube el volumen.", "Pon el torito guapo.", "Pon rock de los ochenta.", "Pon música de Navidad.", "Para la música.", "Pon la radio.", "Pon Colgando en tus manos.", "¿Qué está sonando?", "Pon Los 40.", "Pon mis me gusta.", "Pon música alegre.", "Pon canciones de amor.").forEach { t -> val r = VoiceNames.said(t.trim('.', '¿', '?'), names, false); if (r.size > 1) { bad++; println("MAL  cambia lo que no debe: $r") } }
    mapOf("Oye melodía, pon alferi" to "El Fary", "Oye, Melodía. Pon música del Ferry" to "El Fary", "Melodía, pon Jhayko" to "Jhayco", "PON MÚSICA DELFERI" to "El Fary", "Con algo de Raúl Balejandro" to "Rauw Alejandro", "Pongferi" to "El Fary", "Conferi" to "El Fary",
        "Pon Colombia" to "Columbia", "Pon Colombia de Kevedo" to "Columbia de Quevedo", "Pon extremo duro" to "Extremoduro", "Pon la playlist berano" to "Verano", "Quiero escucharme, Lendi" to "Melendi").forEach { (t, k) -> val r = VoiceNames.said(t, names, false); if (!r.first().endsWith(k)) { bad++; println("MAL  $t: $r") } }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(0)
}
