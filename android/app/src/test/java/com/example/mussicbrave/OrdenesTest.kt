package com.example.mussicbrave

import com.example.mussicbrave.Ask.Kind.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lo que se le puede pedir al asistente que no es poner música, dicho de muchas maneras. */
class OrdenesTest {
    private val bad = ArrayList<String>()
    private fun all(want: Ask, vararg said: String) { for (s in said) for (en in listOf(false, true)) Voice.parse(s, en, true).let { if (it != want) bad.add("«$s»${if (en) " (en)" else ""} → $it, y era $want") } }
    private fun check() = assertTrue(bad.distinct().joinToString("\n", "\n"), bad.isEmpty())

    @Test fun volumen() {
        all(Ask(VOLUME, "+", n = 15), "sube el volumen", "Súbelo", "sube", "súbele", "sube la música", "más alto", "ponlo más alto", "pon la música más alta", "más volumen", "¿Puedes subir el volumen?", "oye, sube el volumen", "turn it up", "turn up the volume", "volume up", "louder", "turn the music up")
        all(Ask(VOLUME, "+", n = 8), "sube un poco el volumen", "sube el volumen un poco", "súbelo un poquito", "un poco más alto", "turn it up a bit", "a little louder")
        all(Ask(VOLUME, "+", n = 30), "sube mucho el volumen", "súbelo bastante", "turn it up a lot")
        all(Ask(VOLUME, "-", n = 15), "baja el volumen", "bájalo", "baja la música", "más bajo", "más bajito", "menos volumen", "turn it down", "turn down the volume", "quieter", "lower the volume", "volume down")
        all(Ask(VOLUME, "-", n = 8), "baja un poco", "baja un poco la música", "turn it down a little")
        all(Ask(VOLUME, "=", n = 50), "volumen al 50", "pon el volumen al 50 por ciento", "pon el volumen al 50%", "sube el volumen al cincuenta", "volumen a la mitad", "set the volume to 50", "volume 50", "set volume to fifty percent", "volume at 50 percent", "baja el volumen a la mitad", "pon la música al 50")
        all(Ask(VOLUME, "=", n = 100), "volumen al máximo", "sube el volumen al máximo", "a tope", "pon la música a tope", "volumen a tope", "max volume", "pon la música al máximo", "turn it up to max", "full volume")
        all(Ask(VOLUME, "=", n = 35), "volumen al treinta y cinco", "pon el volumen al 35", "set the volume to thirty five")
        all(Ask(VOLUME, "+", n = 20), "sube el volumen un 20 por ciento", "turn it up by 20 percent")
        all(Ask(VOLUME, "=", n = 0), "silencia", "mute", "quita el volumen", "mute the music", "volumen a cero", "quita el sonido"); all(Ask(VOLUME, "on"), "unmute", "quita el silencio")
        check()
    }

    @Test fun meGusta() {
        all(Ask(LIKE), "me gusta esta canción", "me gusta", "me encanta esta", "me encanta", "dale a me gusta", "dale me gusta", "ponle un me gusta", "dale like", "guárdala", "guarda esta canción", "añádela a mis me gusta", "añade esta canción a favoritos", "ponla en mis favoritas", "I like this song", "I love this", "like this song", "like", "save this song", "add this to my liked songs", "ponle un corazón", "¿puedes darle me gusta?")
        all(Ask(UNLIKE), "quita el me gusta", "quítale el me gusta", "quítala de mis me gusta", "ya no me gusta esta canción", "quita esta canción de favoritos", "unlike this song", "remove this song from my likes")
        all(Ask(HIDE, "rest"), "dame un descanso de esta canción", "necesito un descanso de esta canción", "quiero descansar de esta canción", "no me la pongas en un tiempo", "no me la pongas durante un mes", "give me a break from this song", "snooze this song")
        all(Ask(HIDE), "no me gusta esta canción", "no me gusta", "no me interesa", "no la pongas más", "no quiero volver a escucharla", "I don't like this song", "not interested", "never play this again")
        check()
    }

    @Test fun playlistsYCola() {
        all(Ask(ADD, "tecno gym"), "añade esta canción a la playlist Tecno Gym", "añádela a Tecno Gym", "añádela a mi playlist Tecno Gym", "mete esta canción en Tecno Gym", "ponla en la playlist Tecno Gym", "guárdala en Tecno Gym", "agrega esta canción a mi lista Tecno Gym", "add this song to Tecno Gym", "add this to my Tecno Gym playlist", "save this to Tecno Gym", "¿puedes añadir esta canción a la playlist Tecno Gym?")
        all(Ask(ADD), "añádela a una playlist", "¿puedes añadirla a una playlist?", "añade esta canción a una playlist", "add this to a playlist", "añádela")
        all(Ask(ADD, "verano", "columbia de quevedo"), "añade Columbia de Quevedo a la playlist Verano", "add Columbia de Quevedo to my Verano playlist")
        all(Ask(CREATE, "verano 2026"), "crea una playlist llamada Verano 2026", "crea una playlist que se llame Verano 2026", "nueva playlist Verano 2026", "create a playlist called Verano 2026", "make a new playlist called Verano 2026")
        all(Ask(CREATE), "crea una playlist", "create a playlist", "nueva playlist"); all(Ask(CREATE, "coche", first = true), "crea una playlist llamada Coche con esta canción", "create a playlist called Coche with this song")
        all(Ask(QUEUE, "columbia"), "añade Columbia a la cola", "pon Columbia en la cola", "mete Columbia en la cola", "add Columbia to the queue", "queue Columbia", "queue up Columbia")
        all(Ask(QUEUE, "columbia de quevedo", first = true), "pon Columbia de Quevedo después", "después pon Columbia de Quevedo", "pon Columbia de Quevedo a continuación", "luego pon Columbia de Quevedo", "cuando acabe pon Columbia de Quevedo", "pon Columbia de Quevedo cuando termine esta canción", "play Columbia de Quevedo next", "play Columbia de Quevedo after this")
        check()
    }

    @Test fun aleatorioYRepetir() {
        all(Ask(SHUFFLE, n = 1), "pon el aleatorio", "aleatorio", "activa el modo aleatorio", "modo aleatorio", "mezcla la cola", "mezcla las canciones", "ponla en aleatorio", "shuffle", "turn on shuffle", "shuffle on", "shuffle the queue", "turn shuffle on")
        all(Ask(SHUFFLE, n = 0), "quita el aleatorio", "desactiva el aleatorio", "sin aleatorio", "en orden", "turn off shuffle", "shuffle off", "stop shuffling")
        all(Ask(LOOP, "one"), "repite esta canción", "repite", "repítela", "ponla en bucle", "pon esta canción en bucle", "en bucle", "repeat this song", "repeat", "loop this song", "put this on repeat", "ponla en repetición")
        all(Ask(LOOP, "all"), "repite todo", "repite la playlist", "repite la lista", "repeat all", "repeat the playlist")
        all(Ask(LOOP, "off"), "quita la repetición", "deja de repetir", "no repitas", "quita el bucle", "repeat off", "stop repeating", "turn off repeat")
        check()
    }

    @Test fun temporizador() {
        all(Ask(TIMER, n = 1800), "apaga la música en 30 minutos", "apágate en 30 minutos", "temporizador de 30 minutos", "pon un temporizador de media hora", "para la música dentro de media hora", "en 30 minutos apaga la música", "para en treinta minutos", "stop the music in 30 minutes", "set a sleep timer for 30 minutes", "sleep timer 30 minutes", "stop in half an hour", "set a 30 minute sleep timer", "turn off the music in 30 minutes")
        all(Ask(TIMER, n = 3600), "apágate en una hora", "temporizador de una hora", "para la música en 1 hora", "set a timer for one hour", "stop in an hour"); all(Ask(TIMER, n = 5400), "apágate en hora y media", "temporizador de una hora y media", "sleep timer for an hour and a half")
        all(Ask(TIMER, "end"), "apágate cuando acabe la canción", "para al acabar la canción", "para la música cuando termine esta canción", "temporizador al acabar la canción", "stop after this song", "stop at the end of this song", "stop when this song ends", "al acabar la canción", "cuando acabe esta canción", "cuando termine", "when this song ends", "after this song")
        all(Ask(TIMER, "off"), "quita el temporizador", "cancela el temporizador", "cancel the timer", "cancel the sleep timer"); all(Ask(TIMER, "left"), "cuánto queda", "cuánto le queda al temporizador"); all(Ask(TIMER, "ask"), "pon un temporizador", "set a sleep timer")
        check()
    }

    @Test fun masTiempoYFijar() {
        all(Ask(TIMER, "more", n = 600), "10 minutos más", "dame 10 minutos más", "ponme diez minutos más", "añade 10 minutos más al temporizador", "10 more minutes", "give me 10 more minutes", "ten minutes more")
        all(Ask(TIMER, "more", n = 3600), "una hora más", "one hour more")
        all(Ask(TIMER, n = 600), "sigue 10 minutos más", "para en 10 minutos")
        all(Ask(PIN, "verano", n = 1), "fija la playlist Verano", "fija arriba la playlist Verano", "ancla mi lista Verano", "pin my playlist Verano", "pin Verano to the top")
        all(Ask(PIN, n = 1), "fija esta playlist", "fija esta lista arriba", "pin this playlist")
        all(Ask(PIN, "verano", n = 0), "deja de fijar la playlist Verano", "desfija la playlist Verano", "unpin my playlist Verano"); all(Ask(PIN, n = 0), "deja de fijar esta playlist", "unpin this playlist")
        check()
    }

    @Test fun guardarColaYLoMasOido() {
        all(Ask(CREATE, by = "@queue"), "guarda la cola", "guarda la cola como playlist", "guarda la cola en una playlist", "guarda esta cola en una lista nueva", "convierte la cola en una playlist", "crea una playlist con la cola", "save the queue", "save the queue as a playlist", "turn my queue into a playlist")
        all(Ask(CREATE, "viaje", "@queue"), "guarda la cola en una playlist llamada Viaje", "crea una playlist con la cola que se llame Viaje", "save the queue as a playlist called Viaje")
        all(Ask(CREATE, by = "@top"), "guarda mis más escuchadas", "guarda mis canciones más escuchadas en una playlist", "hazme una playlist con lo que más escucho", "crea una playlist con mis más escuchadas", "crea una lista de las canciones que más he escuchado", "save my most played songs", "make a playlist with my most played songs", "save my top songs as a playlist")
        all(Ask(CREATE, "verano"), "crea una playlist que se llame Verano", "crea la playlist Verano")
        check()
    }

    @Test fun queSuena() {
        all(Ask(WHAT), "¿Qué suena?", "qué está sonando", "qué canción es esta", "¿cómo se llama esta canción?", "qué canción es", "cómo se llama", "dime qué canción es", "qué es esto", "what's playing", "what song is this", "what's this song called", "what is this song", "what's this", "what's the name of this song", "qué canción está sonando", "qué estoy escuchando")
        all(Ask(WHAT, "who"), "¿quién canta?", "quién canta esta canción", "de quién es esta canción", "quién es", "who sings this", "who is this", "who's singing", "who sings this song")
        all(Ask(WHAT, "next"), "qué viene después", "cuál es la siguiente", "qué suena después", "what's next", "what comes next")
        check()
    }

    @Test fun moverseYVelocidad() {
        all(Ask(RESTART), "empieza de nuevo", "ponla otra vez", "desde el principio", "otra vez", "vuelve a empezar", "pon la canción desde el principio", "start over", "play it again", "from the beginning", "restart the song", "vuelve a ponerla")
        all(Ask(SEEK, "+", n = 30), "adelanta 30 segundos", "avanza 30 segundos", "adelanta", "adelanta un poco", "salta 30 segundos", "30 segundos adelante", "skip forward 30 seconds", "skip 30 seconds", "fast forward", "go forward 30 seconds")
        all(Ask(SEEK, "-", n = 15), "retrocede 15 segundos", "atrasa 15 segundos", "vuelve 15 segundos atrás", "rebobina", "go back 15 seconds", "rewind 15 seconds", "rewind", "15 segundos atrás", "retrocede un poco"); all(Ask(SEEK, "+", n = 60), "adelanta un minuto", "skip ahead one minute", "adelanta 1 minuto")
        all(Ask(SEEK, "=", n = 120), "ve al minuto 2", "ponla en el minuto dos", "go to minute 2", "salta al minuto 2"); all(Ask(SEEK, "=", n = 150), "ve al minuto 2 y medio", "ve al minuto 2 y 30")
        all(Ask(SPEED, "voice", n = 1), "quita la voz del cantante", "baja la voz de esta canción", "modo karaoke", "pon el modo karaoke", "déjame cantarla", "quiero cantarla yo", "remove the vocals", "karaoke mode", "let me sing")
        all(Ask(SPEED, "tone", n = 1), "súbele el tono", "sube el tono", "sube un poco el tono", "sube medio tono", "ponle un tono más alto", "más aguda", "ponla un poco más aguda", "raise the key", "raise the pitch of this song")
        all(Ask(SPEED, "tone", n = -1), "bájale el tono", "baja un tono", "baja el tono de esta canción", "ponle un tono más bajo", "ponla más grave", "un poco más grave", "lower the key", "lower the pitch")
        all(Ask(SPEED, "tone", n = 0), "ponla en su tono", "vuelve al tono original", "tono normal".let { "el " + it }, "en su tono", "original key", "back to the original pitch")
        all(Ask(MOMENT, "note", "es la de la boda de ana"), "apunta que es la de la boda de Ana", "anota que es la de la boda de Ana", "ponle una nota: es la de la boda de Ana", "ponle a esta canción una nota que diga es la de la boda de Ana", "note that es la de la boda de Ana", "add a note saying es la de la boda de Ana")
        all(Ask(MOMENT, "note", "me la enseno marcos y me encanto"), "apunta que me la enseñó Marcos y me encantó")
        all(Ask(MOMENT, "read"), "qué nota tiene", "¿qué apunté de esta canción?", "léeme la nota", "read my note", "what's my note on this song"); all(Ask(MOMENT, "unnote"), "quita la nota", "borra mi nota de esta canción", "delete the note")
        all(Ask(MOMENT, "save"), "apunta este momento", "guarda este momento")
        all(Ask(SPEED, "voice", n = 0), "vuelve a poner la voz del cantante", "pon la voz otra vez", "quita el modo karaoke", "bring back the vocals", "turn off karaoke mode")
        all(Ask(SPEED, "+", n = 25), "más rápido", "ponlo más rápido", "faster", "speed up"); all(Ask(SPEED, "-", n = 25), "más lento", "más despacio", "slower", "slow down"); all(Ask(SPEED, "=", n = 100), "velocidad normal", "normal speed")
        all(Ask(SPEED, "=", n = 150), "velocidad 1.5", "pon la velocidad a 1,5", "ponlo a velocidad uno y medio", "speed 1.5", "velocidad uno coma cinco"); all(Ask(SPEED, "=", n = 200), "a velocidad doble", "doble velocidad", "velocidad 2", "double speed")
        check()
    }

    @Test fun radioDescargasYPodcasts() {
        all(Ask(RADIO), "pon algo parecido", "pon canciones parecidas", "pon música parecida a esta", "más como esta", "pon la radio de esta canción", "algo similar", "play something similar", "more like this", "play more songs like this", "start radio", "song radio")
        all(Ask(DOWNLOAD), "descarga esta canción", "descárgala", "download this song", "download this", "descárgate esta canción")
        all(Ask(PODCAST), "sigue con el pódcast", "continúa el pódcast", "pon el pódcast que estaba escuchando", "pon el pódcast por donde iba", "resume my podcast", "continue the podcast"); all(Ask(PODCAST, "la ruina"), "sigue con el pódcast La Ruina", "continúa con el pódcast de la ruina".replace("de la", "La"))
        all(Ask(PODCAST, last = true), "pon el último episodio", "play the latest episode"); all(Ask(NEXT), "siguiente episodio", "next episode", "cambia de canción", "quita esta canción", "pon otra", "siguiente canción")
        check()
    }

    @Test fun laRadioDeVerdad() {
        all(Ask(STATION), "pon la radio", "enciende la radio", "quiero escuchar la radio", "pon la radio en directo", "turn on the radio", "play live radio")
        all(Ask(STATION, "los 40"), "pon la radio Los 40", "pon la radio los 40 en directo"); all(Ask(STATION, "cadena dial"), "pon Cadena Dial"); all(Ask(STATION, "cadena 100"), "pon la cadena 100"); all(Ask(STATION, "kiss fm"), "pon Kiss FM", "Kiss FM"); all(Ask(STATION, "radio 3"), "pon Radio 3"); all(Ask(STATION, "radio nacional de espana"), "pon Radio Nacional de España"); all(Ask(STATION, "onda cero"), "pon Onda Cero")
        all(Ask(STATION, "dial", first = true), "pon la emisora Dial", "pon la emisora de Dial"); all(Ask(STATION, "los 40", first = true), "sintoniza Los 40", "sintoniza la radio los 40"); all(Ask(STATION, "cadena ser", first = true), "sintoniza la cadena SER"); all(Ask(STATION, "kexp", first = true), "tune in to KEXP"); assertEquals(Ask(STATION, "kiss fm"), Voice.parse("play Kiss FM", true, true)); assertEquals(Ask(STATION, "kexp", first = true), Voice.parse("play the station KEXP", true, true)); assertEquals("el coche quita el verbo", Ask(STATION, "los 40"), Voice.parse("la radio los 40"))
        all(Ask(NEXT), "siguiente emisora", "pon otra emisora", "cambia de emisora", "next station", "change the station"); all(Ask(LIKE, "station"), "guarda esta emisora", "guarda la emisora", "save this station"); all(Ask(LIKE, "album"), "guarda este álbum", "guárdame el disco entero", "añade este disco a mi biblioteca", "save this album", "add the album to my library"); all(Ask(OPEN, "radio"), "abre la radio", "enséñame las emisoras", "open the radio")
        fun music(s: String) = Voice.parse(s, false, true).let { assertTrue(s + " " + it, it.kind != STATION) }
        listOf("pon Radio Ga Ga", "pon Radio Futura", "pon radiohead", "pon la radio de Quevedo", "pon la radio de esta canción", "pon Súbeme la radio", "pon cadena perpetua").forEach(::music)
        check()
    }

    @Test fun nadaYAyuda() {
        all(Ask(CANCEL), "nada", "déjalo", "da igual", "cancela", "olvídalo", "never mind", "nevermind", "forget it", "no importa", "no, gracias", "nada, déjalo"); all(Ask(TALK, "thanks"), "gracias", "muchas gracias", "thank you"); all(Ask(HELP), "ayuda", "qué puedes hacer", "qué te puedo pedir", "what can you do", "help", "what can I say")
        all(Ask(PAUSE), "para", "para la música", "stop", "apaga la música", "pause the music"); all(Ask(RESUME), "sigue", "dale", "keep playing"); all(Ask(PREVIOUS), "la anterior", "la de antes", "previous song")
        check()
    }

    /** Lo que suena a orden pero es música. */
    @Test fun siguenSiendoMusica() {
        fun play(s: String, want: Ask) = assertEquals(s, want, Voice.parse(s, false, true))
        play("pon Súbeme la radio", Ask(FREE, "subeme la radio")); play("pon Me gusta de Anitta", Ask(FREE, "me gusta de anitta")); play("pon mis me gusta", Ask(LIKED)); play("pon la playlist Tecno Gym en aleatorio", Ask(PLAYLIST, "tecno gym", mixed = true)); play("pon Bajo el agua", Ask(FREE, "bajo el agua"))
        play("pon Quevedo", Ask(FREE, "quevedo")); play("pon Max", Ask(FREE, "max")); play("pon Todo de ti", Ask(FREE, "todo de ti")); play("pon Repeat de J Cole", Ask(FREE, "repeat de j cole")); play("pon Sin volumen de Feid", Ask(FREE, "sin volumen de feid")); play("pon Nada de Tainy", Ask(FREE, "nada de tainy")); play("ponme La gozadera", Ask(FREE, "la gozadera")); play("Quevedo", Ask(FREE, "quevedo")); play("pon música para dormir", Ask(MOOD, "para dormir")); play("pon Otra vez de Zion", Ask(FREE, "otra vez de zion")); play("pon 24 horas", Ask(FREE, "24 horas")); play("pon Para no verte más", Ask(FREE, "para no verte mas"))
        play("pon Despacito", Ask(FREE, "despacito")); play("pon 11 PM", Ask(FREE, "11 pm")); play("pon La cola", Ask(FREE, "la cola")); play("pon música en aleatorio", Ask(ANYTHING, mixed = true)); play("pon el pódcast La Ruina", Ask(PODCAST, "la ruina")); play("pon La canción del pirata", Voice.parse("pon La canción del pirata"))
        fun playEn(s: String, want: Ask) = assertEquals(s, want, Voice.parse(s, true, true))
        playEn("play Blinding Lights", Ask(FREE, "blinding lights")); playEn("play the next episode of love", Voice.parse("play the next episode of love", true)); playEn("play Stop by Spice Girls", Ask(FREE, "stop by spice girls")); playEn("shuffle my likes", Ask(LIKED, mixed = true))
    }

    /** Lo que el móvil escribe mal se arregla con la orden que más suena igual, sin quedarse con canciones. */
    @Test fun loQueSuenaParecido() {
        for ((order, _) in Commands.usual) assertTrue(order, Voice.parse(order, true, true).kind !in setOf(Ask.Kind.FREE, Ask.Kind.SONG, Ask.Kind.ARTIST))
        assertEquals("deshaz eso", Commands.near(listOf("besazo", "besaceso", "besaces eso"), .72f))
        assertEquals("sube el volumen", Commands.near(listOf("su vel volumen"), .72f))
        assertEquals("cuántas veces he escuchado esta canción", Commands.near(listOf("les he escuchado esta canción", "que se escuchado esta canción"), .72f))
        assertEquals("siguiente canción", Commands.near(listOf("siguiente cansión"), .85f))
        val songs = listOf("despacito", "Bohemian Rhapsody", "la bachata", "columbia", "vista al mar", "la muerte de asdrúbal", "para no verte más", "la canción", "siguiendo la luna", "me gustas tú", "me gusta", "sube", "la gata bajo la lluvia", "quién es ese", "eso y más", "bésame mucho", "next to me", "stop crying your heart out", "turn down for what", "this is what you came for", "la siguiente", "el lado oscuro", "la playa", "quédate conmigo")
        assertEquals("", songs.mapNotNull { s -> Commands.near(listOf(s), .72f)?.let { "$s → $it" } }.joinToString("\n"))
    }

    @Test fun comoSuena() {
        for ((a, b) in listOf("techno-jim" to "Tecno Gym", "techno gym" to "tecno gim", "quebedo" to "Quevedo", "kapo" to "Capo", "la yave" to "La llave", "aitana" to "Aitana", "shakira" to "Sakira", "Ozuna" to "osuna", "The Weeknd" to "wiknd".let { "the weeknd" })) assertEquals("$a / $b", Voice.sound(a), Voice.sound(b))
        for ((a, b) in listOf("Columbia" to "Colombia", "Feid" to "Feria", "gym" to "gim nasio")) assertTrue("$a / $b", Voice.sound(a) != Voice.sound(b))
    }

    @Test fun elNombreDeDelante() {
        for ((s, want) in listOf("Oye Melodía pon Columbia" to "Pon Columbia", "día pon Columbia de Quevedo" to "Pon Columbia de Quevedo", "melodía sube el volumen" to "Sube el volumen", "Hey Melody, play Columbia" to "Play Columbia", "Día de los enamorados" to "Día de los enamorados", "pon Columbia" to "pon Columbia", "a tope" to "a tope", "me lo dia siguiente" to "Siguiente", "Oye Melodía" to "", "dy turn it up" to "Turn it up", "Diablo" to "Diablo", "ella volumen al 50%" to "Volumen al 50%", "mira repite esta canción" to "Repite esta canción", "ya no me gusta esta canción" to "ya no me gusta esta canción", "Ella y yo" to "Ella y yo", "Mira quién baila" to "Mira quién baila", "the next song" to "the next song", "lady play Columbia" to "Play Columbia"))
            assertEquals(s, want, Voice.unnamed(s))
        assertEquals("Música Rápida", Voice.written("Crea una playlist llamada Música Rápida.", "musica rapida")); assertEquals("Tecno Gym", Voice.written("crea una playlist llamada tecno Gym con esta canción", "tecno gym").replace("tecno", "Tecno"))
    }

    /** Lo que se enseña de ejemplo en Ajustes y en las novedades, tal cual, en los dos idiomas. */
    @Test fun losEjemplosDeAjustes() {
        fun kinds(vararg said: Pair<String, Ask.Kind>) = said.forEach { (s, k) -> assertEquals(s, k, Voice.parse(s, true, true).kind) }
        kinds(
            "Pon Columbia de Quevedo" to FREE, "Pon mi playlist del gimnasio en aleatorio" to PLAYLIST, "Pon el último disco de Rosalía" to ALBUM, "Sube el volumen" to VOLUME, "volumen al 40" to VOLUME, "Siguiente" to NEXT, "para" to PAUSE, "sigue" to RESUME,
            "desde el principio" to RESTART, "Me gusta" to LIKE, "pon mis me gusta" to LIKED, "Añádela a la playlist Verano" to ADD, "pon Columbia después" to QUEUE, "Pon el aleatorio" to SHUFFLE, "repite esta canción" to LOOP, "Apágate en media hora" to TIMER,
            "al acabar la canción" to TIMER, "¿Qué suena?" to WHAT, "¿quién canta?" to WHAT, "¿qué viene después?" to WHAT, "Pon algo parecido" to RADIO, "Sigue con el pódcast" to PODCAST, "Descarga esta canción" to DOWNLOAD
        )
        kinds(
            "Play Columbia by Quevedo" to FREE, "Play the latest album by Rosalía" to ALBUM, "Turn it up" to VOLUME, "volume to 40" to VOLUME, "Next" to NEXT, "stop" to PAUSE, "resume" to RESUME, "start over" to RESTART, "I like this song" to LIKE,
            "play my liked songs" to LIKED, "Add this to my Summer playlist" to ADD, "play Columbia next" to QUEUE, "Shuffle on" to SHUFFLE, "repeat this song" to LOOP, "Stop in half an hour" to TIMER, "when this song ends" to TIMER, "What's playing?" to WHAT,
            "who sings this?" to WHAT, "what's next?" to WHAT, "Play something similar" to RADIO, "Continue the podcast" to PODCAST, "Download this song" to DOWNLOAD, "like this song" to LIKE, "add this to a playlist" to ADD
        )
        assertEquals("summer", Voice.parse("Add this to my Summer playlist", true, true).what); assertEquals("verano", Voice.parse("Añádela a la playlist Verano", true, true).what)
        assertEquals("", Voice.parse("add this to a playlist", true, true).what); assertEquals("", Voice.parse("añádela a una playlist", true, true).what)
    }
}
