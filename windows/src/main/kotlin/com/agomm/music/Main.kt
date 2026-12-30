package com.agomm.music

import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.disk.DiskCache
import coil3.request.crossfade
import com.agomm.music.ui.App
import com.agomm.music.ui.Green
import com.agomm.music.ui.Nav
import com.agomm.music.ui.Screen
import okio.Path.Companion.toOkioPath
import java.io.File

private var startMinimized = false

/**
 * En algún PC, al dormirse la pantalla o cambiar de gráfica, dibujar con Direct3D cierra la app de golpe y Java deja
 * escrito por qué («hs_err_pid…log») en su carpeta. Si ha pasado hace poco, desde entonces se dibuja con OpenGL.
 */
internal object DrawingCrash {
    fun found(dir: java.io.File, now: Long = System.currentTimeMillis()): Boolean = runCatching {
        dir.listFiles { f -> f.name.startsWith("hs_err_pid") && f.name.endsWith(".log") && now - f.lastModified() < 90L * 86400_000 }.orEmpty()
            .any { f -> f.useLines { l -> l.take(120).any { "org.jetbrains.skiko" in it && ("Direct3D" in it || "directx" in it.lowercase()) } } }
    }.getOrDefault(false)
}

fun main(args: Array<String>) {
    startMinimized = "--minimized" in args
    // Registro de errores (sin consola no se verían): %LOCALAPPDATA%\AgommMusic\agommmusic.log
    runCatching {
        val log = java.io.File(AppDirs.base, "agommmusic.log")
        if (log.length() > 2_000_000) log.delete()
        val out = java.io.PrintStream(java.io.FileOutputStream(log, true), true, "UTF-8")
        out.println("---- " + java.time.LocalDateTime.now() + " ----")
        System.setErr(out)
        System.setOut(out)
        Thread.setDefaultUncaughtExceptionHandler { t, e -> out.println("Error en " + t.name); e.printStackTrace(out); runCatching { CrashReport.report(e, t.name) } }
    }
    if (DrawingCrash.found(java.io.File("").absoluteFile)) System.setProperty("skiko.renderApi", "OPENGL")
    // Solo una ventana: si ya está abierta, la mostramos y salimos
    // Enlace agomm://p/… (botón «Abrir en AgommMusic» de una playlist compartida)
    val openLink = args.firstOrNull { AppLinks.ours(it) }
    if (System.getenv("AGOMM_TEST") == null && LinkServer.focusExisting(openLink)) return
    YtSetup.init(java.io.File(AppDirs.data, "youtube.json"), Updater::youtube, Updater::verify) {}
    YouTubeMusic.init(AppDirs.base)
    Lang.init(AppDirs.data)
    LyricsTranslator.init(AppDirs.data); LyricsSound.init(AppDirs.data); Lengths.init(AppDirs.data)
    States.create()
    Trash.init(java.io.File(AppDirs.data, "trash.json"))
    Player.init()
    // Para que el aleatorio deje para más tarde lo de estos días
    kotlin.concurrent.thread(isDaemon = true) { runCatching { Shuffle.learn(PlayLog.entries(System.currentTimeMillis() - Shuffle.MEMORY).groupBy({ it.song.id }, { it.at }).mapValues { it.value.max() }) } }
    JamPc.init()
    LinkServer.start()
    openLink?.let { LinkServer.openRequest = it }
    Recommender.start()
    Discord.start()
    Followed.migrate()
    Downloads.migrate()
    Downloads.oldLyrics()
    Updater.start()
    if (Settings.voice && Assistant.available) AssistantKey.set(true)
    Assistant.standby(4_000) // «Oye Melodía», si está encendido
    Presence.start()
    Chores.start()

    application {
        val state = rememberWindowState(size = DpSize(1320.dp, 860.dp), position = WindowPosition.PlatformDefault)
        var windowVisible by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
        Window(
            visible = windowVisible,
            onCloseRequest = {
                if (Settings.closeToTray) {
                    // Sigue sonando; se vuelve a abrir desde el icono junto al reloj
                    windowVisible = false
                } else {
                    if (Jam.active) { Jam.leave(); Thread.sleep(450) } // que se enteren los demás
                    LinkServer.stop()
                    exitApplication()
                    Runtime.getRuntime().halt(0)
                }
            },
            // Como Spotify: en la barra de tareas se ve lo que suena
            title = Player.current?.takeIf { Player.isPlaying }?.let { it.title + " · " + it.artist + " — AgommMusic" } ?: "AgommMusic",
            icon = painterResource("icon.png"),
            state = state,
            onKeyEvent = ::shortcut
        ) {
            window.minimumSize = java.awt.Dimension(980, 640)
            // Barra de título integrada en la app (antes de que se vea la ventana)
            androidx.compose.runtime.remember(window) { com.agomm.music.ui.WinChrome.install(window); 0 }
            androidx.compose.runtime.DisposableEffect(window) {
                val l = object : java.awt.event.WindowFocusListener {
                    override fun windowGainedFocus(e: java.awt.event.WindowEvent?) { windowFocused = true }
                    override fun windowLostFocus(e: java.awt.event.WindowEvent?) { windowFocused = false }
                }
                window.addWindowFocusListener(l)
                // Los controles de Windows ya traen las teclas del teclado; si no se puede, las teclas a secas
                if (!WindowsControls.start(window)) MediaKeys.start()
                onDispose { window.removeWindowFocusListener(l) }
            }
            // Cada vez que se abre la ventana se busca si hay versión nueva
            val shown = windowVisible && !state.isMinimized
            androidx.compose.runtime.SideEffect { windowShown = shown }
            androidx.compose.runtime.LaunchedEffect(shown) { if (shown) { Updater.onOpen(); AccountSync.syncIfDue() } }
            // Icono junto al reloj de Windows con los controles básicos
            androidx.compose.runtime.DisposableEffect(Unit) {
                val tray = runCatching { setupTray { windowVisible = true; state.isMinimized = false; window.toFront() } }.getOrNull()
                // Al arrancar con Windows se abre minimizada
                if (startMinimized) state.isMinimized = true
                onDispose { tray?.let { t -> runCatching { java.awt.SystemTray.getSystemTray().remove(t) } } }
            }
            androidx.compose.runtime.LaunchedEffect(LinkServer.openRequest) {
                LinkServer.openRequest?.let { AppLinks.open(it); LinkServer.openRequest = null }
            }
            androidx.compose.runtime.LaunchedEffect(LinkServer.focusRequests) {
                if (LinkServer.focusRequests > 0) {
                    windowVisible = true
                    Updater.onOpen()
                    state.isMinimized = false
                    window.toFront()
                    window.requestFocus()
                }
            }
            setSingletonImageLoaderFactory { ctx ->
                ImageLoader.Builder(ctx)
                    .crossfade(true)
                    // Portadas ya decodificadas en memoria: como mucho 96 MB (antes, una parte de toda la memoria)
                    .memoryCache { coil3.memory.MemoryCache.Builder().maxSizeBytes(96L * 1024 * 1024).build() }
                    .diskCache { DiskCache.Builder().directory(File(AppDirs.base, "images").toOkioPath()).maxSizeBytes(150L * 1024 * 1024).build() }
                    .build()
            }
            // Transición suave al cambiar el color de la app
            val accent by androidx.compose.animation.animateColorAsState(com.agomm.music.ui.Accent.target, androidx.compose.animation.core.tween(500))
            androidx.compose.runtime.SideEffect { com.agomm.music.ui.Accent.current = accent }
            com.agomm.music.ui.AgommTheme(accent) {
                com.agomm.music.ui.AmbientBackground { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize()) {
                    com.agomm.music.ui.WindowTitleBar(windowFocused)
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                        // Sin cuenta (o con contraseña temporal) solo se ve la pantalla de entrar
                        if (Account.available && (Account.email == null || Account.mustChange)) com.agomm.music.ui.AccountGate() else App()
                    }
                } }
            }
        }
        if (com.agomm.music.ui.DeskLyrics.on) DeskLyricsWindow()
        if (Nav.miniPlayer) {
            val miniState = rememberWindowState(size = DpSize(400.dp, 150.dp), position = WindowPosition(androidx.compose.ui.Alignment.BottomEnd))
            Window(
                onCloseRequest = { Nav.miniPlayer = false },
                title = "AgommMusic",
                icon = painterResource("icon.png"),
                state = miniState,
                alwaysOnTop = true,
                resizable = false,
                // Sin la barra de Windows: el reproductor lleva sus propios botones y se arrastra entero
                undecorated = true,
                transparent = true
            ) {
                com.agomm.music.ui.AgommTheme(Green) {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                    ) {
                        WindowDraggableArea {
                            com.agomm.music.ui.MiniPlayer {
                                Nav.miniPlayer = false
                                state.isMinimized = false
                            }
                        }
                        com.agomm.music.ui.MiniWindowButtons(
                            onMinimize = { miniState.isMinimized = true },
                            onClose = { Nav.miniPlayer = false },
                            modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopEnd)
                        )
                    }
                }
            }
        }
    }
}


/** La letra encima de todo: sin marco ni fondo, sin salir en la barra de tareas y sin quitarle el teclado a lo que estés haciendo. */
@androidx.compose.runtime.Composable
internal fun DeskLyricsWindow() {
    val desk = com.agomm.music.ui.DeskLyrics
    androidx.compose.ui.window.Window(
        create = {
            androidx.compose.ui.awt.ComposeWindow().apply {
                type = java.awt.Window.Type.UTILITY
                title = "AgommMusic"; isUndecorated = true; isTransparent = true; isResizable = false; isAlwaysOnTop = true; focusableWindowState = false
                val area = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
                setSize(desk.WIDTH, desk.height)
                location = desk.place(java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { it.defaultConfiguration.bounds }) ?: java.awt.Point(area.x + (area.width - desk.WIDTH) / 2, area.y + area.height - desk.height - 24)
                addComponentListener(object : java.awt.event.ComponentAdapter() { override fun componentMoved(e: java.awt.event.ComponentEvent) { if (isShowing) desk.moved(x, y) } })
            }
        },
        dispose = { it.dispose() },
        update = { w -> desk.height.let { h -> if (w.height != h) w.setBounds(w.x, w.y + w.height - h, desk.WIDTH, h) } }
    ) {
        com.agomm.music.ui.AgommTheme(Green) { WindowDraggableArea { com.agomm.music.ui.DeskLyricsView { desk.turn(false) } } }
    }
}

/** Para avisar de la canción nueva (si está activado y la ventana no está delante). */
var trayIcon: java.awt.TrayIcon? = null
var windowFocused by androidx.compose.runtime.mutableStateOf(true)
/** La ventana está abierta y sin minimizar. */
var windowShown by androidx.compose.runtime.mutableStateOf(true)

fun notifySong(song: Song) {
    if (!Settings.songNotifications || windowFocused) return
    notice = null
    trayIcon?.let { it.toolTip = "AgommMusic · " + song.title; it.displayMessage(song.title, song.artist, java.awt.TrayIcon.MessageType.NONE) }
}

/** Ha salido algo en los pódcasts que sigues. Tocar el aviso lleva a ellos. */
fun notifyEpisodes(new: List<Podcasts.Fresh>) {
    if (!Settings.episodeNotifications) return
    val (title, text) = newsLabel(new)
    if (windowFocused) Nav.toast(title) else { notice = System.currentTimeMillis(); noticeTo = Screen.Podcasts; trayIcon?.displayMessage(title, text, java.awt.TrayIcon.MessageType.NONE) }
}
/** Ha sacado algo un artista que sigues. Tocar el aviso lleva al disco (o a Inicio, si son varios). */
fun notifyDiscs(new: List<NewDiscs.New>) {
    if (!Settings.discNotifications) return
    val (title, text) = NewDiscs.label(new)
    if (windowFocused) return Nav.toast(if (new.size == 1) title + ": " + text else title)
    notice = System.currentTimeMillis(); noticeTo = new.singleOrNull()?.let { Screen.AlbumView(it.release.browseId, it.release.title, it.release.thumbnailUrl, it.artist) } ?: Screen.Home
    trayIcon?.displayMessage(title, text, java.awt.TrayIcon.MessageType.NONE)
}
/** Cuándo salió el último aviso de episodios o de estrenos, y adónde lleva. */
private var notice: Long? = null
private var noticeTo: Screen = Screen.Podcasts

/** Icono en la bandeja de Windows: reproducir/pausar, siguiente, abrir y salir. */
private fun setupTray(onOpen: () -> Unit): java.awt.TrayIcon? {
    if (!java.awt.SystemTray.isSupported()) return null
    val img = javax.imageio.ImageIO.read(Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png"))
    val menu = java.awt.PopupMenu()
    fun item(label: String, action: () -> Unit) = java.awt.MenuItem(label).also { mi ->
        mi.addActionListener { javax.swing.SwingUtilities.invokeLater(action) }
        menu.add(mi)
    }
    item(tr("Abrir AgommMusic")) { onOpen() }
    menu.addSeparator()
    item(tr("Reproducir / Pausa")) { Player.toggle() }
    item(tr("Siguiente")) { Player.next() }
    item(tr("Anterior")) { Player.previous() }
    item(tr("Letra en el escritorio")) { com.agomm.music.ui.DeskLyrics.turn(!com.agomm.music.ui.DeskLyrics.on) }
    item(tr("Continuar en el móvil")) { if (LinkServer.isLinked) LinkServer.handOffToPhone() }
    menu.addSeparator()
    item(tr("Salir de AgommMusic")) { if (Jam.active) { Jam.leave(); Thread.sleep(450) }; LinkServer.stop(); Runtime.getRuntime().halt(0) }
    val icon = java.awt.TrayIcon(img, "AgommMusic", menu)
    icon.isImageAutoSize = true
    icon.addActionListener { javax.swing.SwingUtilities.invokeLater {
        onOpen()
        if (System.currentTimeMillis() - (notice ?: 0) < 60_000) { Nav.nowPlaying = false; Nav.go(noticeTo) }
        notice = null
    } }
    java.awt.SystemTray.getSystemTray().add(icon)
    trayIcon = icon
    return icon
}

/** Los atajos de teclado de la ventana (los enseña F1). Devuelve si la tecla era uno. */
internal fun shortcut(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    return when {
        e.key == Key.Spacebar && !Nav.textFocused && Nav.screen != Screen.Search && Nav.addToPlaylist == null -> { Player.toggle(); true }
        e.key == Key.Escape && !Nav.nowPlaying && Nav.pick.list != null -> { Nav.pick.clear(); true }
        e.isCtrlPressed && e.key == Key.A && !Nav.nowPlaying && !Nav.textFocused && Nav.pickAll != null -> { Nav.pickAll?.invoke(); true }
        e.key == Key.Escape && com.agomm.music.ui.Nav.nowPlaying -> { com.agomm.music.ui.Nav.nowPlaying = false; true }
        e.key == Key.MediaPlayPause -> { Player.toggle(); true }
        e.key == Key.MediaNext || (e.isCtrlPressed && e.key == Key.DirectionRight) -> { Player.next(); true }
        e.key == Key.MediaPrevious || (e.isCtrlPressed && e.key == Key.DirectionLeft) -> { Player.previous(); true }
        e.isAltPressed && e.key == Key.DirectionLeft -> { Nav.back(); true }
        e.isAltPressed && e.key == Key.DirectionRight -> { Nav.forward(); true }
        e.isShiftPressed && !Nav.textFocused && Nav.screen != Screen.Search && Player.current != null && (e.key == Key.DirectionRight || e.key == Key.DirectionLeft) -> {
            val to = Player.positionMs + if (e.key == Key.DirectionRight) 10_000 else -10_000
            Player.seek(to.coerceIn(0, (Player.durationMs - 1000).coerceAtLeast(0))); true
        }
        e.isCtrlPressed && e.key == Key.Z && !Nav.textFocused && Nav.screen != Screen.Search -> Nav.doUndo()
        e.isCtrlPressed && e.key == Key.D -> { com.agomm.music.ui.DeskLyrics.turn(!com.agomm.music.ui.DeskLyrics.on); true }
        e.isCtrlPressed && e.key == Key.R -> { Player.cycleRepeat(); true }
        e.isCtrlPressed && e.key == Key.M -> { Player.toggleMute(); true }
        e.isCtrlPressed && e.key == Key.G -> { Player.current?.let { com.agomm.music.ui.toggleLike(it) }; true }
        e.isCtrlPressed && e.key == Key.J && Settings.voice && Assistant.available -> { Assistant.press(); true }
        e.isCtrlPressed && e.key == Key.L -> { Nav.go(Screen.Search); true }
        e.isCtrlPressed && e.key == Key.K -> { com.agomm.music.ui.Nav.showSwitcher = !com.agomm.music.ui.Nav.showSwitcher; true }
        e.key == Key.F1 || (e.isCtrlPressed && e.key == Key.Slash) -> { com.agomm.music.ui.Nav.showShortcuts = true; true }
        e.isCtrlPressed && e.key == Key.DirectionUp -> { Player.changeVolume(Player.volume + 0.05f); true }
        e.isCtrlPressed && e.key == Key.DirectionDown -> { Player.changeVolume(Player.volume - 0.05f); true }
        e.isCtrlPressed && e.key == Key.S -> { Player.cycleShuffle(); true }
        e.isCtrlPressed && e.key == Key.F -> { if (Player.current != null) com.agomm.music.ui.Nav.nowPlaying = true; true }
        else -> false
    }
}
