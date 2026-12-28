package com.example.mussicbrave.playback

import com.example.mussicbrave.tr

/** Lo que contesta cuando se le habla por hablar. */
internal object VoiceChat {
    private val turn = HashMap<String, Int>()

    /** Cada vez una distinta, para que no suene a disco rayado. */
    fun line(about: String): String {
        val all = lines(about); val i = turn[about] ?: all.indices.random()
        turn[about] = i + 1
        return all[i % all.size]
    }

    private fun lines(about: String) = when (about) {
        "hello" -> listOf(tr("¡Hola! ¿Qué te pongo?"), tr("¡Hola! ¿Qué quieres escuchar?"), tr("¡Buenas! ¿Qué ponemos?"))
        "how" -> listOf(tr("¡Muy bien, con ganas de música! ¿Qué te pongo?"), tr("¡De lujo! ¿Y tú? Dime qué te apetece escuchar"))
        "afternoon" -> listOf(tr("¡Buenas tardes! ¿Qué te pongo?"))
        "thanks" -> listOf(tr("¡De nada!"), tr("¡Para eso estoy!"), tr("¡A ti!"))
        "who" -> listOf(tr("Soy Melodía, la asistente de AgommMusic. Pongo la música que me pidas y te cuento lo que suena"))
        "joke" -> listOf(
            tr("¿Cuál es el colmo de un músico? Que su hijo dé la nota"), tr("¿Cuál es la fruta más musical? La ó-pera"), tr("¿Qué hace una abeja en el gimnasio? ¡Zum-ba!"),
            tr("Un do menor entra en un bar y el camarero le dice: lo siento, no servimos a menores"), tr("¿Por qué los pájaros no usan Auto-Tune? Porque ya nacen afinados"), tr("¿Qué le dice una guitarra a su dueño? ¡No me toques!")
        )
        "love" -> listOf(tr("¡Y yo a ti! Pero no se lo digas a los demás altavoces"), tr("Me vas a poner colorada. ¡Y yo a ti!"))
        "sing" -> listOf(tr("La, la, la… Mejor se lo dejo a los que saben. ¿Qué te pongo?"), tr("Si canto yo, llueve. ¿A quién te pongo?"))
        "maker" -> listOf(tr("Me hicieron para AgommMusic, con mucho cariño y mucha música"))
        "real" -> listOf(tr("Soy un programa, pero con muy buen oído"))
        "taste" -> listOf(tr("A mí me gusta lo que pones tú"), tr("Me gusta casi todo. Lo que no me gusta es el silencio"))
        "bye" -> listOf(tr("¡Hasta luego!"), tr("¡Hasta pronto!"))
        "good" -> listOf(tr("¡Gracias! Tú también tienes buen gusto"), tr("¡Gracias! Se hace lo que se puede"))
        "bad" -> listOf(tr("Perdona, a veces me lío. Dímelo de otra manera"), tr("Lo siento. Prueba a decirlo con otras palabras"))
        "sorry" -> listOf(tr("No pasa nada"))
        else -> listOf(tr("Eso no sé hacerlo: lo mío es la música. ¿Te pongo algo?"))
    }
}
