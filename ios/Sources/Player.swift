import AVFoundation
import Foundation
import MediaPlayer
import SwiftUI

@MainActor
final class Player: ObservableObject {
    static let shared = Player()

    @Published private(set) var queue: [Song] = []
    @Published private(set) var index = 0
    @Published private(set) var isPlaying = false
    @Published private(set) var loading = false
    @Published private(set) var duration: Double = 0
    @Published private(set) var shuffle = false
    /// Aleatorio inteligente (como en Android): mete canciones recomendadas parecidas en la cola.
    @Published private(set) var smartShuffle = false
    /// Canciones que ha añadido el aleatorio inteligente (en la cola salen con ✨).
    @Published private(set) var smartIds: Set<String> = []
    private var smartTask: Task<Void, Never>?
    @Published private(set) var source = ""
    @Published var sleepAt: Date?
    @Published var sleepEndOfSong = false
    /// Color de la portada que suena.
    @Published private(set) var color: Color = Color(hex: 0x3A3A3A)
    /// La posición va aparte para no redibujar toda la app cada medio segundo.
    let clock = PlayClock()

    var current: Song? { queue.indices.contains(index) ? queue[index] : nil }

    /// Repetir la canción que suena.
    @Published private(set) var repeatOne = UserDefaults.standard.bool(forKey: "repeatOne")

    private var av = AVPlayer()
    private var timeToken: Any?
    /// Fundido: la canción que se va, con su propio reproductor hasta que se apaga.
    private var fading: AVPlayer?
    private var fadeTask: Task<Void, Never>?
    private var original: [Song] = []
    private var loadTask: Task<Void, Never>?
    private var pendingSeek: Double = 0
    private var endObserver: NSObjectProtocol?
    private var failObserver: NSObjectProtocol?
    private var statusObs: NSKeyValueObservation?
    private var timeObs: NSKeyValueObservation?
    private var listened: Double = 0
    private var lastTick: Double = -1
    private var retried = false
    private var artwork: (String, MPMediaItemArtwork)?
    private var radioLoading = false
    private var failStreak = 0
    /// Entre cambiar de canción y tener la nueva puesta no se hace caso a los avisos de tiempo
    /// (los de la canción anterior llegan tarde y dejaban la barra donde iba la otra).
    private var switching = false
    /// Lo último que se le dijo a la pantalla de bloqueo: posición, cuándo y si contaba.
    private var npPos = 0.0
    private var npAt = Date()
    private var npRunning = false

    private init() {
        attach()
        setupCommands()
        let nc = NotificationCenter.default
        nc.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] n in
            let type = n.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            let opt = n.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
            Task { @MainActor in
                if type == AVAudioSession.InterruptionType.began.rawValue { self?.pause() }
                else if AVAudioSession.InterruptionOptions(rawValue: opt).contains(.shouldResume) { self?.resume() }
            }
        }
        // Se quitan los auriculares: pausa
        nc.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] n in
            let why = n.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            if why == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue { Task { @MainActor in self?.pause() } }
        }
        restore()
    }

    /// Engancha los avisos al reproductor que manda ahora.
    private func attach() {
        let p = av
        p.automaticallyWaitsToMinimizeStalling = true
        p.allowsExternalPlayback = false
        timeToken = p.addPeriodicTimeObserver(forInterval: CMTime(seconds: 0.5, preferredTimescale: 600), queue: .main) { [weak self, weak p] time in
            let s = time.seconds
            Task { @MainActor in if let self, let p, self.av === p { self.tick(s) } }
        }
        timeObs = p.observe(\.timeControlStatus) { [weak self] p, _ in
            let waiting = p.timeControlStatus == .waitingToPlayAtSpecifiedRate
            let playing = p.timeControlStatus == .playing
            Task { @MainActor in
                guard let self, self.av === p, self.isPlaying else { return }
                self.loading = waiting
                // Empieza a sonar de verdad: la pantalla de bloqueo cuenta desde aquí
                if playing || waiting { self.updateNowPlaying() }
            }
        }
    }

    private func detach() {
        if let t = timeToken { av.removeTimeObserver(t) }
        timeToken = nil
        timeObs = nil
        statusObs = nil
        let nc = NotificationCenter.default
        if let e = endObserver { nc.removeObserver(e) }
        if let f = failObserver { nc.removeObserver(f) }
        endObserver = nil
        failObserver = nil
    }

    /// Por dónde va de verdad, sin esperar al aviso de cada medio segundo (para la letra).
    var livePosition: Double {
        let t = av.currentTime().seconds
        return switching || av.currentItem == nil || !t.isFinite ? clock.position : t
    }

    // MARK: Fundido entre canciones

    private func fadeIfDue(_ s: Double) {
        let fade = Double(Prefs.shared.crossfade)
        guard fade > 0, !Cast.shared.active, fading == nil, isPlaying, !loading, !repeatOne, !sleepEndOfSong, index + 1 < queue.count,
              duration > fade * 2 + 10 else { return } // canciones muy cortas: sin fundido
        let left = duration - s
        guard left <= fade, left > 0.7 else { return }
        flush()
        detach()
        let old = av
        fading = old
        av = AVPlayer()
        av.volume = 0
        attach()
        index += 1
        load(crossfading: true)
        let new = av
        fadeTask = Task {
            let start = Date()
            while !Task.isCancelled {
                // Curva de igual potencia, para que el volumen total no baje a la mitad del cruce
                let p = min(1, Date().timeIntervalSince(start) / left)
                old.volume = Float(cos(p * .pi / 2))
                new.volume = Float(sin(p * .pi / 2))
                if p >= 1 { break }
                try? await Task.sleep(nanoseconds: 50_000_000)
            }
            if !Task.isCancelled { self.endFade() }
        }
    }

    /// Corta el fundido: se queda solo la canción que manda.
    private func endFade() {
        guard let old = fading else { return }
        fadeTask?.cancel()
        fadeTask = nil
        fading = nil
        old.pause()
        old.replaceCurrentItem(with: nil)
        av.volume = 1
    }

    // MARK: Sonido

    /// Pone o quita el ecualizador y el igualado en la canción que suena.
    func applySound() {
        guard let item = av.currentItem else { return }
        guard Prefs.shared.soundOn else { item.audioMix = nil; return }
        guard item.audioMix == nil else { return }
        Task {
            guard let t = try? await item.asset.loadTracks(withMediaType: .audio).first, Prefs.shared.soundOn, item.audioMix == nil else { return }
            item.audioMix = SoundTap.mix(for: t)
        }
    }

    func toggleRepeat() {
        repeatOne.toggle()
        UserDefaults.standard.set(repeatOne, forKey: "repeatOne")
        Toast.shared.show(repeatOne ? tr("Se repite esta canción") : tr("Sin repetir"))
    }

    // MARK: Sonar

    func play(_ songs: [Song], at i: Int = 0, source: String, startAt: Double = 0, shuffled: Bool = false) {
        guard songs.indices.contains(i) else { return }
        flush()
        original = songs
        self.source = source
        smartTask?.cancel()
        smartIds = []
        if shuffled { shuffle = true }
        if !shuffle { smartShuffle = false }
        if shuffle {
            var rest = songs
            let first = rest.remove(at: i)
            queue = [first] + rest.shuffled()
            index = 0
        } else {
            queue = songs
            index = i
        }
        isPlaying = true
        load(startAt: startAt)
        if smartShuffle { addSmartSongs() }
    }

    func startRadio(_ s: Song) {
        Toast.shared.show(tr("Preparando la radio…"))
        Task {
            let t = await YTMusic.radio(s.id).map(\.song)
            let rest = Hidden.shared.filter(t.filter { $0.id != s.id })
            play([s] + rest, source: tr("Radio de ") + s.title)
        }
    }

    private func activateSession() {
        let s = AVAudioSession.sharedInstance()
        try? s.setCategory(.playback, mode: .default)
        try? s.setActive(true)
    }

    private func load(startAt: Double = 0, crossfading: Bool = false) {
        guard let s = current else { return }
        finished = false
        if !crossfading { endFade() }
        loadTask?.cancel()
        av.pause()
        av.replaceCurrentItem(with: nil)
        loading = true
        retried = false
        duration = 0
        switching = true
        pendingSeek = startAt
        clock.position = startAt
        listened = 0
        lastTick = -1
        activateSession()
        updateNowPlaying()
        Task {
            if let c = await ImageStore.shared.color(s.thumb), self.current?.id == s.id { withAnimation(.easeInOut(duration: 0.6)) { self.color = c } }
        }
        loadTask = Task { await self.open(s) }
        save()
    }

    private func open(_ s: Song) async {
        do {
            let url: URL
            var secs = 0.0
            if let local = Downloads.shared.url(s.id) {
                url = local
                secs = Downloads.shared.seconds(s.id)
            } else {
                let i = try await StreamResolver.shared.info(s.id)
                url = i.url
                secs = i.duration
            }
            guard !Task.isCancelled, current?.id == s.id else { return }
            let asset = AVURLAsset(url: url)
            let item = AVPlayerItem(asset: asset)
            item.audioTimePitchAlgorithm = .spectral
            // En estos archivos AVPlayer a veces calcula el doble de duración: cortamos donde toca
            if secs > 0 {
                duration = secs
                item.forwardPlaybackEndTime = CMTime(seconds: secs, preferredTimescale: 600)
            }
            observe(item, s)
            av.replaceCurrentItem(with: item)
            applySound()
            if pendingSeek > 1 { _ = await av.seek(to: CMTime(seconds: pendingSeek, preferredTimescale: 600)) }
            pendingSeek = 0
            switching = false
            if secs == 0, let d = try? await asset.load(.duration).seconds, d.isFinite { duration = d }
            guard !Task.isCancelled, current?.id == s.id else { return }
            if isPlaying { av.play() }
            loading = isPlaying && av.timeControlStatus != .playing
            applyCast()
            Cast.shared.load(s, at: livePosition)
            updateNowPlaying()
            failStreak = 0
            if !Prefs.shared.privateSession { Library.shared.played(s) }
            preload()
        } catch {
            guard !Task.isCancelled, current?.id == s.id else { return }
            loading = false
            switching = false
            unavailable(s, error.localizedDescription)
        }
    }

    private func observe(_ item: AVPlayerItem, _ s: Song) {
        let nc = NotificationCenter.default
        if let e = endObserver { nc.removeObserver(e) }
        if let f = failObserver { nc.removeObserver(f) }
        endObserver = nc.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.ended() }
        }
        failObserver = nc.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.failed(s) }
        }
        statusObs = item.observe(\.status) { [weak self] i, _ in
            if i.status == .failed { Task { @MainActor in self?.failed(s) } }
        }
    }

    /// Una canción que no está disponible no corta la música: se avisa y se sigue con la siguiente.
    private func unavailable(_ s: Song, _ why: String) {
        loading = false
        failStreak += 1
        Toast.shared.show("«\(s.title)»: " + why)
        if failStreak < 4, isPlaying, index + 1 < queue.count {
            index += 1
            load()
        } else {
            failStreak = 0
            isPlaying = false
            updateNowPlaying()
        }
    }

    /// La dirección pudo caducar: se pide otra una vez y se sigue por donde iba.
    private func failed(_ s: Song) {
        guard current?.id == s.id, !retried else {
            if current?.id == s.id { unavailable(s, tr("no se puede reproducir")) }
            return
        }
        retried = true
        pendingSeek = clock.position
        loading = true
        loadTask = Task {
            await StreamResolver.shared.invalidate(s.id)
            await self.open(s)
        }
    }

    private func preload() {
        let n = index + 1
        if queue.indices.contains(n) {
            let next = queue[n], local = Downloads.shared.url(next.id) != nil
            Task {
                let secs = local ? Downloads.shared.seconds(next.id) : (try? await StreamResolver.shared.info(next.id))?.duration ?? 0
                // Y su letra, para que salga al instante
                if secs > 0 { _ = await LyricsAPI.lyrics(next, duration: secs) }
            }
        }
        if Prefs.shared.autoplay, index >= queue.count - 2 { Task { await self.extend() } }
    }

    /// Las que se han añadido solas: no cuentan como elegidas por ti.
    private var autoAdded = Set<String>()

    /// Al acabar la cola sigue con canciones parecidas.
    private func extend() async {
        guard !radioLoading, let last = queue.last else { return }
        radioLoading = true
        defer { radioLoading = false }
        // Si has puesto una canción o un artista, lo que sigue es su radio (no la de lo último que se añadió solo)
        let chosen = queue.filter { !autoAdded.contains($0.id) }
        let main = (chosen.last ?? last).primaryArtist
        let one = chosen.count == 1 || Double(chosen.filter { $0.artist.localizedCaseInsensitiveContains(main) }.count) >= Double(chosen.count) * 0.8
        let anchor = one ? (chosen.last ?? last) : last
        let have = Set(queue.map(\.id))
        func fresh(_ t: [Track]) -> [Song] { Hidden.shared.filter(t.map(\.song).filter { !have.contains($0.id) }) }
        var more = fresh(await YTMusic.radio(anchor.id))
        if one, !main.isEmpty {
            // Una de cada tres, del mismo artista
            func his(_ s: Song) -> Bool { s.artist.localizedCaseInsensitiveContains(main) }
            var seen = Set<String>()
            var own = (more.filter(his) + fresh(await YTMusic.searchSongs(main)).filter(his)).filter { seen.insert($0.title.lowercased()).inserted }
            var near = more.filter { !his($0) }
            more = []
            while more.count < 25, !(own.isEmpty && near.isEmpty) {
                if (more.count % 3 == 0 && !own.isEmpty) || near.isEmpty { more.append(own.removeFirst()) } else { more.append(near.removeFirst()) }
            }
        }
        if more.isEmpty, anchor.id != last.id { more = fresh(await YTMusic.radio(last.id)) }
        more = Array(more.prefix(25))
        autoAdded.formUnion(more.map(\.id))
        queue.append(contentsOf: more)
        original.append(contentsOf: more)
    }

    private func ended() {
        flush()
        if sleepEndOfSong {
            sleepEndOfSong = false
            isPlaying = false
            updateNowPlaying()
            Toast.shared.show(tr("Temporizador: buenas noches"))
            return
        }
        if repeatOne { load(); return }
        next()
    }

    private func tick(_ s: Double) {
        guard s.isFinite, !switching, !loading || s > 0 else { return }
        if isPlaying, lastTick >= 0, s > lastTick, s - lastTick < 2 { listened += s - lastTick }
        lastTick = s
        if pendingSeek == 0 { clock.position = s }
        // Si la pantalla de bloqueo se ha desviado (cambio de canción, atasco de red…), se corrige
        let shown = npPos + (npRunning ? Date().timeIntervalSince(npAt) : 0)
        if abs(shown - clock.position) > 1.5 || npRunning != npShouldRun { updateNowPlaying() }
        if let at = sleepAt, Date() >= at {
            sleepAt = nil
            pause()
            Toast.shared.show(tr("Temporizador: buenas noches"))
        }
        fadeIfDue(clock.position)
        if Int(s) % 10 == 0 { UserDefaults.standard.set(s, forKey: "pos") }
    }

    private func flush() {
        if let s = current, listened > 0, !Prefs.shared.privateSession { Library.shared.record(s, ms: Int64(listened * 1000)) }
        listened = 0
        lastTick = -1
    }

    // MARK: Controles

    func toggle() { isPlaying ? pause() : resume() }

    func pause() {
        isPlaying = false
        loading = false
        endFade()
        av.pause()
        Cast.shared.pause()
        updateNowPlaying()
        UserDefaults.standard.set(clock.position, forKey: "pos")
    }

    func resume() {
        guard current != nil else { return }
        finished = false
        isPlaying = true
        if av.currentItem == nil { load(startAt: clock.position) } else { activateSession(); av.play(); Cast.shared.play(); updateNowPlaying() }
    }

    func next() {
        guard !queue.isEmpty else { return }
        flush()
        if index + 1 < queue.count {
            index += 1
            isPlaying = true
            load()
        } else {
            Task {
                if Prefs.shared.autoplay { await extend() }
                // Sin reproducción automática se queda preparada desde el principio
                if index + 1 < queue.count { index += 1; isPlaying = true; load() } else { pause(); seek(0); finished = true }
            }
        }
    }

    func previous() {
        if clock.position > 4 || index == 0 { seek(0); return }
        flush()
        index -= 1
        isPlaying = true
        load()
    }

    func jump(to i: Int) {
        guard queue.indices.contains(i) else { return }
        flush()
        index = i
        isPlaying = true
        load()
    }

    /// Con la música en un Chromecast, el iPhone sigue la canción sin hacer ruido.
    func applyCast() { av.isMuted = Cast.shared.active }

    /// [tell]: avisar al Chromecast, si suena en uno.
    func seek(_ s: Double, tell: Bool = true) {
        endFade()
        if tell { Cast.shared.seek(s) }
        clock.position = s
        lastTick = -1
        if av.currentItem == nil || loading && pendingSeek > 0 { pendingSeek = s; return }
        av.seek(to: CMTime(seconds: s, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: CMTime(seconds: 0.3, preferredTimescale: 600)) { [weak self] _ in
            Task { @MainActor in self?.updateNowPlaying() }
        }
    }

    /// Botón de aleatorio: apagado → aleatorio → aleatorio inteligente → apagado.
    func cycleShuffle() {
        if !shuffle { toggleShuffle() }
        else if !smartShuffle { smartShuffle = true; addSmartSongs(); Toast.shared.show(tr("Aleatorio inteligente")) }
        else { disableSmartShuffle(); toggleShuffle() }
    }

    private func addSmartSongs() {
        let base = queue.filter { !smartIds.contains($0.id) }
        guard !base.isEmpty else { return }
        smartTask?.cancel()
        smartTask = Task {
            let count = min(max(base.count / 3, 3), 30)
            var known = Set(queue.map(\.id))
            var extra: [Song] = []
            // Radios de varias canciones de la cola, para que se parezcan a toda la lista
            for seed in base.shuffled().prefix(5) where extra.count < count {
                let t = Hidden.shared.filter(await YTMusic.radio(seed.id).map(\.song).filter { !known.contains($0.id) }).shuffled().prefix(count / 4 + 2)
                for s in t where !known.contains(s.id) { extra.append(s); known.insert(s.id) }
            }
            guard !Task.isCancelled, smartShuffle, !extra.isEmpty else { return }
            extra = Array(extra.prefix(count))
            smartIds.formUnion(extra.map(\.id))
            // Se reparten al azar entre las que quedan por sonar
            var up = Array(queue.suffix(from: min(index + 1, queue.count)))
            for s in extra { up.insert(s, at: Int.random(in: 0...up.count)) }
            queue = Array(queue.prefix(index + 1)) + up
            save()
        }
    }

    private func disableSmartShuffle() {
        smartShuffle = false
        smartTask?.cancel()
        let ids = smartIds
        smartIds = []
        let cur = index
        var kept: [Song] = []
        var newIndex = 0
        for (i, s) in queue.enumerated() where i == cur || !ids.contains(s.id) {
            if i == cur { newIndex = kept.count }
            kept.append(s)
        }
        queue = kept
        index = newIndex
    }

    func toggleShuffle() {
        shuffle.toggle()
        guard let cur = current else { return }
        if shuffle {
            let rest = Array(queue.suffix(from: index + 1)).shuffled()
            queue = Array(queue.prefix(index + 1)) + rest
        } else if let i = original.firstIndex(where: { $0.id == cur.id }) {
            queue = original
            index = i
        }
        save()
    }

    func playNext(_ s: Song) {
        if queue.isEmpty { play([s], source: s.title); return }
        queue.insert(s, at: index + 1)
        Toast.shared.show(tr("Sonará a continuación"))
        save()
    }

    func addToQueue(_ s: Song) {
        if queue.isEmpty { play([s], source: s.title); return }
        queue.append(s)
        Toast.shared.show(tr("Añadida a la cola"))
        save()
    }

    private var jamIds = Set<String>()
    /// Se acabó la cola y está parada al principio de la última.
    private var finished = false

    /// La lista del Jam, en su orden, va justo detrás de lo que suena; lo que ya tenías en la cola queda después.
    func jam(_ songs: [Song]?) {
        guard let songs else { jamIds = []; return } // ha terminado: lo que haya en la cola sigue
        let want = Set(songs.map(\.id))
        defer { jamIds = want }
        if queue.isEmpty {
            shuffle = false
            if !songs.isEmpty { play(songs, source: "Jam") }
            return
        }
        // Con aleatorio o repetir una, los votos no valdrían de nada
        smartTask?.cancel()
        shuffle = false; smartShuffle = false; repeatOne = false
        let next = queue.indices.contains(index + 1) ? queue[index + 1].id : nil
        queue = Array(queue.prefix(index + 1)) + songs + queue.suffix(from: index + 1).filter { !want.contains($0.id) && !jamIds.contains($0.id) }
        original = queue
        save()
        if finished, index + 1 < queue.count { self.next() } else if index + 1 < queue.count, queue[index + 1].id != next { preload() }
    }

    func moveUpcoming(from: IndexSet, to: Int) {
        var up = Array(queue.suffix(from: index + 1))
        up.move(fromOffsets: from, toOffset: to)
        queue = Array(queue.prefix(index + 1)) + up
        save()
    }

    func removeUpcoming(_ offsets: IndexSet) {
        var up = Array(queue.suffix(from: index + 1))
        up.remove(atOffsets: offsets)
        queue = Array(queue.prefix(index + 1)) + up
        save()
    }

    // MARK: Pantalla de bloqueo

    private func setupCommands() {
        let c = MPRemoteCommandCenter.shared()
        c.playCommand.addTarget { [weak self] _ in Task { @MainActor in self?.resume() }; return .success }
        c.pauseCommand.addTarget { [weak self] _ in Task { @MainActor in self?.pause() }; return .success }
        c.togglePlayPauseCommand.addTarget { [weak self] _ in Task { @MainActor in self?.toggle() }; return .success }
        c.nextTrackCommand.addTarget { [weak self] _ in Task { @MainActor in self?.next() }; return .success }
        c.previousTrackCommand.addTarget { [weak self] _ in Task { @MainActor in self?.previous() }; return .success }
        c.changePlaybackPositionCommand.addTarget { [weak self] e in
            let t = (e as? MPChangePlaybackPositionCommandEvent)?.positionTime ?? 0
            Task { @MainActor in self?.seek(t) }
            return .success
        }
    }

    private nonisolated static func makeArtwork(_ img: UIImage) -> MPMediaItemArtwork { MPMediaItemArtwork(boundsSize: img.size) { _ in img } }

    private var npShouldRun: Bool { isPlaying && !loading && av.timeControlStatus == .playing }

    private func updateNowPlaying() {
        guard let s = current else { MPNowPlayingInfoCenter.default().nowPlayingInfo = nil; return }
        // Mientras carga no cuenta: si no, avanzaría sin que suene nada
        let running = npShouldRun
        npPos = clock.position
        npAt = Date()
        npRunning = running
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: s.title, MPMediaItemPropertyArtist: s.artist,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: clock.position,
            MPNowPlayingInfoPropertyPlaybackRate: running ? 1.0 : 0.0,
            MPMediaItemPropertyPlaybackDuration: duration
        ]
        if let (id, a) = artwork, id == s.id { info[MPMediaItemPropertyArtwork] = a } else {
            Task {
                guard let img = await ImageStore.shared.load(s.thumb), self.current?.id == s.id else { return }
                self.artwork = (s.id, Player.makeArtwork(img))
                self.updateNowPlaying()
            }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        MPNowPlayingInfoCenter.default().playbackState = isPlaying ? .playing : .paused
    }

    // MARK: Guardar lo que sonaba

    private struct Saved: Codable {
        var queue: [Song]
        var index: Int
        var source: String
        var shuffle: Bool
    }
    private let file = Dirs.support.appendingPathComponent("queue.json")

    private func save() {
        let s = Saved(queue: Array(queue.prefix(500)), index: min(index, 499), source: source, shuffle: shuffle)
        if let d = try? JSONEncoder().encode(s) { try? d.write(to: file, options: .atomic) }
    }

    private func restore() {
        guard let d = try? Data(contentsOf: file), let s = try? JSONDecoder().decode(Saved.self, from: d), s.queue.indices.contains(s.index) else { return }
        queue = s.queue
        original = s.queue
        index = s.index
        source = s.source
        shuffle = s.shuffle
        clock.position = UserDefaults.standard.double(forKey: "pos")
        if let c = current { Task { if let col = await ImageStore.shared.color(c.thumb) { self.color = col } } }
    }
}

@MainActor
final class PlayClock: ObservableObject {
    @Published var position: Double = 0
}
