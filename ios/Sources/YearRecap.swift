import SwiftUI
import UIKit

// MARK: - Cálculo

/// «Tu año»: todo un año de escuchas, mes a mes y hora a hora (las mismas cuentas que Android y el PC).
struct YearRecap {
    struct TopArtist { let name: String; let minutes: Int; let plays: Int; let song: Song }
    struct TopSong { let song: Song; let plays: Int }

    let year: Int
    let minutes: Int
    let plays: Int
    let distinctSongs: Int
    let distinctArtists: Int
    let artists: [TopArtist]
    let songs: [TopSong]
    /// Minutos por mes (12) y por hora del día (24).
    let months: [Int]
    let hours: [Int]
    let bestDay: Date?
    let bestDayMinutes: Int
    /// Las 50 más escuchadas.
    let playlist: [Song]

    /// 0 mañanas, 1 tardes, 2 noches, 3 madrugada.
    static let parts = [6..<12, 12..<18, 18..<24, 0..<6]
    var moment: Int {
        let t = YearRecap.parts.map { $0.reduce(0) { $0 + hours[$1] } }
        return t.firstIndex(of: t.max() ?? 0) ?? 0
    }
    var bestMonth: Int { months.firstIndex(of: months.max() ?? 0) ?? 0 }

    /// El año que se enseña: en enero, aún el anterior.
    static func current(_ now: Date = Date(), _ cal: Calendar = .current) -> Int {
        let c = cal.dateComponents([.year, .month], from: now)
        return (c.year ?? 2026) - (c.month == 1 ? 1 : 0)
    }

    /// En diciembre y enero también sale en Inicio.
    static var season: Bool { [12, 1].contains(Calendar.current.component(.month, from: Date())) }

    init(_ all: [PlayEvent], year: Int, calendar cal: Calendar = .current) {
        var monthMs = [Int64](repeating: 0, count: 12), hourMs = [Int64](repeating: 0, count: 24)
        var days: [Date: Int64] = [:]
        var byArtist: [String: [PlayEvent]] = [:], bySong: [String: [PlayEvent]] = [:]
        var total: Int64 = 0, count = 0
        for e in all {
            let date = Date(timeIntervalSince1970: Double(e.at) / 1000)
            let c = cal.dateComponents([.year, .month, .hour], from: date)
            guard c.year == year, let m = c.month, let h = c.hour else { continue }
            total += e.ms
            count += 1
            monthMs[m - 1] += e.ms
            hourMs[h] += e.ms
            days[cal.startOfDay(for: date), default: 0] += e.ms
            bySong[e.song.id, default: []].append(e)
            let a = e.song.primaryArtist
            if !a.isEmpty, a != "Desconocido" { byArtist[a.lowercased(), default: []].append(e) }
        }
        func mins(_ ms: Int64) -> Int { Int(ms / 60_000) }
        func sum(_ l: [PlayEvent]) -> Int64 { l.reduce(Int64(0)) { $0 + $1.ms } }
        // A igualdad de escuchas manda el tiempo, y luego el id: siempre sale el mismo orden
        struct Rank { let song: Song; let plays: Int; let ms: Int64 }
        let ranked: [Rank] = bySong.values.map { (l: [PlayEvent]) -> Rank in Rank(song: l[0].song, plays: l.count, ms: sum(l)) }.sorted { (a: Rank, b: Rank) -> Bool in
            if a.plays != b.plays { return a.plays > b.plays }
            if a.ms != b.ms { return a.ms > b.ms }
            return a.song.id < b.song.id
        }
        struct Group { let key: String; let list: [PlayEvent]; let ms: Int64 }
        let top: [Group] = byArtist.map { (k: String, l: [PlayEvent]) -> Group in Group(key: k, list: l, ms: sum(l)) }.sorted { (a: Group, b: Group) -> Bool in
            a.ms != b.ms ? a.ms > b.ms : a.key < b.key
        }
        let best = days.max { a, b in a.value != b.value ? a.value < b.value : a.key > b.key }
        self.year = year
        minutes = mins(total)
        plays = count
        distinctSongs = bySong.count
        distinctArtists = byArtist.count
        artists = top.prefix(5).map { TopArtist(name: $0.list[0].song.primaryArtist, minutes: mins($0.ms), plays: $0.list.count, song: $0.list[0].song) }
        songs = ranked.prefix(5).map { TopSong(song: $0.song, plays: $0.plays) }
        months = monthMs.map(mins)
        hours = hourMs.map(mins)
        bestDay = best?.key
        bestDayMinutes = mins(best?.value ?? 0)
        playlist = ranked.prefix(50).map { $0.song }
    }
}

private var spanish: Locale { Lang.locale }
private func num(_ n: Int) -> String { n.formatted(.number.locale(spanish).grouping(.automatic)) }
private var momentNames: [String] { [tr("de mañanas"), tr("de tardes"), tr("de noches"), tr("búho nocturno")] }
private var momentTexts: [String] { [
    tr("Lo tuyo es empezar el día con música: tus horas fuertes son por la mañana."),
    tr("Las tardes son tuyas: es cuando más le das al play."),
    tr("Cuando cae el sol subes el volumen: escuchas sobre todo por la noche."),
    tr("De madrugada, cuando todos duermen, tú sigues escuchando.")
] }
private func monthName(_ i: Int) -> String {
    var c = Calendar(identifier: .gregorian)
    c.locale = spanish
    return c.standaloneMonthSymbols[i]
}

// MARK: - Banner

struct YearBanner: View {
    @State private var recap: YearRecap?
    private let year = YearRecap.current()

    var body: some View {
        Button {
            let r = YearRecap(Library.shared.plays, year: year)
            if r.plays == 0 { Toast.shared.show(tr("Aún no hay escuchas de {0} en este iPhone", String(year))) } else { recap = r }
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text(tr("Tu {0} ya está aquí", String(year))).font(.fig(22, .black)).foregroundColor(.white)
                    Text(tr("Tu artista y tu canción del año, tus minutos y más")).font(.fig(13)).foregroundColor(.white.opacity(0.9)).multilineTextAlignment(.leading)
                }
                Spacer()
                Image(systemName: "chevron.right").font(.system(size: 17, weight: .bold)).foregroundColor(.white)
            }
            .padding(18)
            .background(LinearGradient(colors: [Color(hex: 0xFF4632), Color(hex: 0xAF2896), Color(hex: 0x1E3264)], startPoint: .topLeading, endPoint: .bottomTrailing).clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous)))
        }
        .buttonStyle(Bounce()).padding(.horizontal, 16)
        .fullScreenCover(isPresented: Binding(get: { recap != nil }, set: { if !$0 { recap = nil } })) {
            if let recap { YearStory(recap: recap).preferredColorScheme(.dark) }
        }
    }
}

// MARK: - Historias

/// Toca a la derecha o a la izquierda para pasar, mantén pulsado para parar, desliza hacia abajo para cerrar.
struct YearStory: View {
    let recap: YearRecap
    var startAt = 0
    var frozen = false
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var calm
    @State private var page = 0
    @State private var progress = 0.0
    @State private var pressed: Date?
    @State private var card: Image?
    private let clock = Timer.publish(every: 0.05, on: .main, in: .common).autoconnect()
    private static let pages = 9
    private static let seconds = 8.0
    private static let colors: [(UInt32, UInt32)] = [
        (0x1ED760, 0x1E3264), (0xFF4632, 0x7A1E8C), (0x2D46B9, 0x1ED760), (0xF59B23, 0xAF2896), (0x8D67AB, 0x148A08),
        (0xE8115B, 0x1E3264), (0x27856A, 0x509BF5), (0x0D1B4C, 0x8D67AB), (0x1ED760, 0x000000)
    ]
    private var last: Bool { page == YearStory.pages - 1 }

    var body: some View {
        ZStack {
            LinearGradient(colors: [Color(hex: YearStory.colors[page].0), Color(hex: YearStory.colors[page].1)], startPoint: .topLeading, endPoint: .bottomTrailing)
                .ignoresSafeArea()
                .contentShape(Rectangle())
                .overlay { GeometryReader { g in Color.clear.contentShape(Rectangle()).gesture(touch(g.size.width)) } }
            content
                .padding(.horizontal, 28).padding(.vertical, 60)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .id(page)
                .transition(calm ? .opacity : .asymmetric(insertion: .opacity.combined(with: .scale(scale: 0.94)), removal: .opacity))
                .allowsHitTesting(last)
            VStack(spacing: 10) {
                HStack(spacing: 4) {
                    ForEach(0..<YearStory.pages, id: \.self) { i in
                        GeometryReader { g in
                            Capsule().fill(Color.white.opacity(0.3))
                                .overlay(alignment: .leading) { Capsule().fill(Color.white).frame(width: g.size.width * (i < page ? 1 : i > page ? 0 : progress)) }
                        }
                        .frame(height: 3)
                    }
                }
                .accessibilityHidden(true)
                HStack {
                    Text(tr("Tu {0}", String(recap.year))).font(.fig(15, .bold)).foregroundColor(.white)
                    Spacer()
                    Button { dismiss() } label: { Image(systemName: "xmark").font(.system(size: 15, weight: .bold)).foregroundColor(.white).frame(width: 40, height: 40).background(Circle().fill(Color.black.opacity(0.3))) }
                        .accessibilityLabel(tr("Cerrar"))
                }
                Spacer()
            }
            .padding(.horizontal, 12).padding(.top, 8)
        }
        .accessibilityAction(named: tr("Siguiente")) { go(page + 1) }
        .accessibilityAction(named: tr("Anterior")) { go(page - 1) }
        .onAppear { page = startAt; if startAt == YearStory.pages - 1 { progress = 1 } }
        .onReceive(clock) { _ in
            guard !frozen, pressed == nil, !last, !UIAccessibility.isVoiceOverRunning else { return }
            progress += 0.05 / YearStory.seconds
            if progress >= 1 { go(page + 1) }
        }
        .task { card = await YearCard.render(recap) }
    }

    private func go(_ p: Int) {
        let n = min(max(p, 0), YearStory.pages - 1)
        progress = n == YearStory.pages - 1 ? 1 : 0
        withAnimation(.easeInOut(duration: 0.35)) { page = n }
    }

    private func touch(_ width: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { _ in if pressed == nil { pressed = Date() } }
            .onEnded { g in
                let held = Date().timeIntervalSince(pressed ?? Date())
                pressed = nil
                if g.translation.height > 90 { dismiss(); return }
                guard held < 0.35, abs(g.translation.height) < 40 else { return }
                if g.startLocation.x < width / 3 { go(page - 1) } else if !last { go(page + 1) }
            }
    }

    @ViewBuilder private var content: some View {
        switch page {
        case 0:
            VStack(spacing: 14) {
                sub(tr("AgommMusic presenta")).enter(0)
                big(tr("Tu\n{0}", String(recap.year)), 92).enter(0.25)
                sub(tr("Lo que más ha sonado en tu año, en el móvil y en el PC")).enter(0.7)
            }
        case 1:
            VStack(spacing: 12) {
                sub(tr("Este año has escuchado")).enter(0)
                CountUp(to: recap.minutes).enter(0.2)
                big(tr("minutos"), 32).enter(0.4)
                sub(minutesText).enter(1.4)
            }
        case 2:
            if let a = recap.artists.first {
                VStack(spacing: 16) {
                    sub(tr("Tu artista del año")).enter(0)
                    Cover(url: a.song.thumb, corner: 115).frame(width: 230, height: 230).clipShape(Circle()).shadow(color: .black.opacity(0.4), radius: 20, y: 10).enter(0.2)
                    big(a.name, 42).enter(0.6)
                    sub(tr("{0} minutos juntos · {1}", num(a.minutes), times(a.plays))).enter(0.9)
                }
            } else { sub(tr("Sin artistas este año")) }
        case 3:
            VStack(alignment: .leading, spacing: 16) {
                big(tr("Tus artistas top"), 36).frame(maxWidth: .infinity).enter(0)
                ForEach(Array(recap.artists.enumerated()), id: \.offset) { i, a in
                    row(i, a.song.thumb, round: true, a.name, "", "\(num(a.minutes)) min").enter(0.25 + Double(i) * 0.18)
                }
            }
        case 4:
            if let s = recap.songs.first {
                VStack(spacing: 14) {
                    sub(tr("Tu canción del año")).enter(0)
                    Cover(url: s.song.thumb, corner: 12).frame(width: 250, height: 250).shadow(color: .black.opacity(0.4), radius: 20, y: 10).enter(0.2)
                    big(s.song.title, 32).enter(0.6)
                    sub(s.song.artist).enter(0.8)
                    sub(tr("Sonó {0} {1}", num(s.plays), s.plays == 1 ? tr("vez") : tr("veces"))).enter(1.1)
                }
            } else { sub(tr("Sin canciones este año")) }
        case 5:
            VStack(alignment: .leading, spacing: 16) {
                big(tr("Tus canciones top"), 36).frame(maxWidth: .infinity).enter(0)
                ForEach(Array(recap.songs.enumerated()), id: \.offset) { i, s in
                    row(i, s.song.thumb, round: false, s.song.title, s.song.artist, "\(num(s.plays))×").enter(0.25 + Double(i) * 0.18)
                }
            }
        case 6:
            VStack(spacing: 14) {
                sub(tr("Tu mes más musical fue")).enter(0)
                big(monthName(recap.bestMonth).capitalized, 54).enter(0.2)
                Columns(values: recap.months, bright: recap.bestMonth..<(recap.bestMonth + 1), labels: (0..<12).map { String(monthName($0).prefix(1)).uppercased() }).frame(height: 180).enter(0.5)
                if let d = recap.bestDay { sub(tr("Tu día récord: el {0}, con {1} minutos", d.formatted(.dateTime.day().month(.wide).locale(spanish)), num(recap.bestDayMinutes))).enter(1.2) }
            }
        case 7:
            VStack(spacing: 14) {
                sub(tr("Por cómo escuchas, eres")).enter(0)
                big(momentNames[recap.moment].prefix(1).uppercased() + momentNames[recap.moment].dropFirst(), 48).enter(0.25)
                sub(momentTexts[recap.moment]).enter(0.7)
                Columns(values: recap.hours, bright: YearRecap.parts[recap.moment], labels: []).frame(height: 110).enter(0.9)
                HStack { Text("0 h"); Spacer(); Text("12 h"); Spacer(); Text("23 h") }.font(.fig(11)).foregroundColor(.white.opacity(0.7)).enter(0.9)
            }
        default:
            ScrollView(showsIndicators: false) {
                VStack(spacing: 12) {
                    big(tr("Así ha sonado tu {0}", String(recap.year)), 32).enter(0)
                    YearSummary(recap: recap).padding(18).background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Color.black.opacity(0.25))).enter(0.2)
                    Button {
                        dismiss()
                        Player.shared.play(recap.playlist, source: tr("Tus canciones de {0}", String(recap.year)))
                    } label: { pill(tr("Escuchar Tus canciones de {0}", String(recap.year)), true) }.enter(0.5)
                    if let card {
                        ShareLink(item: card, preview: SharePreview(tr("Mi {0} en AgommMusic", String(recap.year)), image: card)) { pill(tr("Compartir"), false) }.enter(0.65)
                    }
                    Button { go(0) } label: { pill(tr("Volver a verlo"), false) }.enter(0.8)
                }
                .buttonStyle(Bounce()).padding(.top, 24)
            }
        }
    }

    private var minutesText: String {
        let days = Double(recap.minutes) / 1440
        let d = days >= 1 ? tr("Eso son {0} días seguidos de música. ", days.formatted(.number.precision(.fractionLength(1)).locale(spanish))) : ""
        return d + "\(times(recap.plays)) de \(songsLabel(recap.distinctSongs)) y \(recap.distinctArtists == 1 ? tr("1 artista") : num(recap.distinctArtists) + tr(" artistas"))."
    }
    private func times(_ n: Int) -> String { n == 1 ? tr("1 escucha") : num(n) + tr(" escuchas") }

    private func big(_ t: String, _ size: CGFloat) -> some View {
        Text(t).font(.fig(size, .black)).foregroundColor(.white).multilineTextAlignment(.center).lineLimit(3).minimumScaleFactor(0.5)
    }
    private func sub(_ t: String) -> some View {
        Text(t).font(.fig(17)).foregroundColor(.white.opacity(0.9)).multilineTextAlignment(.center).lineSpacing(3)
    }
    private func pill(_ t: String, _ main: Bool) -> some View {
        Text(t).font(.fig(15, .bold)).foregroundColor(main ? .black : .white).frame(maxWidth: .infinity).padding(.vertical, 15).background(Capsule().fill(main ? Color.white : Color.white.opacity(0.16)))
    }
    private func row(_ i: Int, _ url: String, round: Bool, _ title: String, _ under: String, _ value: String) -> some View {
        HStack(spacing: 14) {
            Text("\(i + 1)").font(.fig(26, .black)).foregroundColor(.white).frame(width: 26)
            Cover(url: url, corner: round ? 28 : 6).frame(width: 56, height: 56)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.fig(17, .bold)).foregroundColor(.white).lineLimit(1)
                if !under.isEmpty { Text(under).font(.fig(13)).foregroundColor(.white.opacity(0.75)).lineLimit(1) }
            }
            Spacer(minLength: 4)
            Text(value).font(.fig(14)).foregroundColor(.white.opacity(0.85))
        }
    }
}

/// Entra subiendo un poco, cada cosa a su tiempo.
private struct Enter: ViewModifier {
    let delay: Double
    @Environment(\.accessibilityReduceMotion) private var calm
    @State private var shown = false
    func body(content: Content) -> some View {
        content.opacity(shown ? 1 : 0).offset(y: shown || calm ? 0 : 34)
            .onAppear { withAnimation(.spring(response: 0.6, dampingFraction: 0.8).delay(delay)) { shown = true } }
    }
}

private extension View {
    func enter(_ delay: Double) -> some View { modifier(Enter(delay: delay)) }
}

private struct CountUp: View {
    let to: Int
    @State private var value = 0.0
    var body: some View {
        Number(value: value).onAppear { withAnimation(.easeOut(duration: 2).delay(0.3)) { value = Double(to) } }
    }
    private struct Number: View, Animatable {
        var value: Double
        var animatableData: Double { get { value } set { value = newValue } }
        var body: some View { Text(num(Int(value))).font(.fig(76, .black)).monospacedDigit().foregroundColor(.white).lineLimit(1).minimumScaleFactor(0.5) }
    }
}

private struct Columns: View {
    let values: [Int]
    let bright: Range<Int>
    let labels: [String]
    @State private var grown = false
    var body: some View {
        let top = CGFloat(max(values.max() ?? 1, 1))
        HStack(alignment: .bottom, spacing: labels.isEmpty ? 3 : 6) {
            ForEach(values.indices, id: \.self) { i in
                VStack(spacing: 4) {
                    GeometryReader { g in
                        VStack(spacing: 0) {
                            Spacer(minLength: 0)
                            RoundedRectangle(cornerRadius: 3).fill(Color.white.opacity(bright.contains(i) ? 1 : 0.35))
                                .frame(height: max(3, g.size.height * (grown ? CGFloat(values[i]) / top : 0)))
                        }
                    }
                    if labels.indices.contains(i) { Text(labels[i]).font(.fig(11)).foregroundColor(.white) }
                }
            }
        }
        .accessibilityHidden(true)
        .onAppear { withAnimation(.easeOut(duration: 1).delay(0.6)) { grown = true } }
    }
}

private struct YearSummary: View {
    let recap: YearRecap
    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            head(tr("Artistas top"))
            ForEach(Array(recap.artists.enumerated()), id: \.offset) { i, a in line(i, a.name) }
            head(tr("Canciones top")).padding(.top, 8)
            ForEach(Array(recap.songs.enumerated()), id: \.offset) { i, s in line(i, s.song.title) }
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 3) { head(tr("Minutos")); Text(num(recap.minutes)).font(.fig(24, .black)) }.frame(maxWidth: .infinity, alignment: .leading)
                VStack(alignment: .leading, spacing: 3) { head(tr("Eres")); Text(momentNames[recap.moment]).font(.fig(18, .black)) }.frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.top, 8)
        }
        .foregroundColor(.white)
    }
    private func head(_ t: String) -> some View { Text(t).font(.fig(12, .bold)).foregroundColor(.white.opacity(0.75)) }
    private func line(_ i: Int, _ t: String) -> some View { Text("\(i + 1)  \(t)").font(.fig(16, .semibold)).lineLimit(1) }
}

/// Tarjeta de 1080 × 1920 para compartir en historias.
private struct YearCard: View {
    let recap: YearRecap
    let cover: UIImage?

    var body: some View {
        VStack(spacing: 18) {
            Text(tr("Mi {0}", String(recap.year))).font(.fig(44, .black)).foregroundColor(.white)
            Group {
                if let cover { Image(uiImage: cover).resizable().scaledToFill() } else { Color.white.opacity(0.15) }
            }
            .frame(width: 170, height: 170).clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            YearSummary(recap: recap).padding(18).background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Color.black.opacity(0.28)))
            ShareBrand()
        }
        .padding(.horizontal, 28)
        .frame(width: 360, height: 640)
        .background(ShareBack(cover: cover))
    }

    @MainActor
    static func render(_ r: YearRecap) async -> Image? {
        var cover: UIImage?
        if let u = r.artists.first?.song.thumb ?? r.songs.first?.song.thumb { cover = await ImageStore.shared.load(u) }
        let renderer = ImageRenderer(content: YearCard(recap: r, cover: cover))
        renderer.scale = 3
        return renderer.uiImage.map { Image(uiImage: $0) }
    }
}
