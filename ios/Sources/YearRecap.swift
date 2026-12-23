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
    /// Minutos de cada día en el que sonó algo.
    let days: [Date: Int]

    /// Portadas distintas de lo más escuchado, para pintar el número del año.
    var covers: [String] {
        var seen = Set<String>()
        return Array(playlist.map(\.thumb).filter { !$0.isEmpty && seen.insert($0).inserted }.prefix(20))
    }

    /// 0 mañanas, 1 tardes, 2 noches, 3 madrugada.
    static let parts = [6..<12, 12..<18, 18..<24, 0..<6]
    var moment: Int {
        let t = YearRecap.parts.map { $0.reduce(0) { $0 + hours[$1] } }
        return t.firstIndex(of: t.max() ?? 0) ?? 0
    }
    var bestMonth: Int { months.firstIndex(of: months.max() ?? 0) ?? 0 }

    /// El año que se enseña solo: en enero, aún el anterior. Va por la fecha: no hay que tocar nada cada año.
    static func current(_ now: Date = Date(), _ cal: Calendar = .current) -> Int {
        cal.component(.year, from: now) - (cal.component(.month, from: now) == 1 ? 1 : 0)
    }

    /// Los años que se pueden ver: el que toca y los anteriores con música de verdad (al menos una hora).
    static func years(_ all: [PlayEvent], _ now: Date = Date(), _ cal: Calendar = .current) -> [Int] {
        var ms: [Int: Int64] = [:]
        for e in all { ms[cal.component(.year, from: Date(timeIntervalSince1970: Double(e.at) / 1000)), default: 0] += e.ms }
        let c = current(now, cal)
        return [c] + ms.filter { $0.key < c && $0.value >= 3_600_000 }.keys.sorted(by: >)
    }

    /// En diciembre y enero también sale en Inicio.
    static var season: Bool { [12, 1].contains(Calendar.current.component(.month, from: Date())) }

    /// Con [year] nil cuentan todas («Tu resumen» usa también estas cuentas).
    init(_ all: [PlayEvent], year: Int?, calendar cal: Calendar = .current) {
        var monthMs = [Int64](repeating: 0, count: 12), hourMs = [Int64](repeating: 0, count: 24)
        var days: [Date: Int64] = [:]
        var byArtist: [String: [PlayEvent]] = [:], bySong: [String: [PlayEvent]] = [:]
        var total: Int64 = 0, count = 0
        for e in all {
            let date = Date(timeIntervalSince1970: Double(e.at) / 1000)
            let c = cal.dateComponents([.year, .month, .hour], from: date)
            guard year == nil || c.year == year, let m = c.month, let h = c.hour else { continue }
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
        self.year = year ?? 0
        self.days = days.mapValues(mins)
        minutes = mins(total)
        plays = count
        distinctSongs = bySong.count
        distinctArtists = byArtist.count
        artists = top.prefix(5).map { TopArtist(name: $0.list[0].song.primaryArtist, minutes: mins($0.ms), plays: $0.list.count, song: $0.list[0].song) }
        songs = ranked.prefix(10).map { TopSong(song: $0.song, plays: $0.plays) }
        months = monthMs.map(mins)
        hours = hourMs.map(mins)
        bestDay = best?.key
        bestDayMinutes = mins(best?.value ?? 0)
        playlist = ranked.prefix(50).map { $0.song }
    }
}

private var spanish: Locale { Lang.locale }
func num(_ n: Int) -> String { n.formatted(.number.locale(spanish).grouping(.automatic)) }
var momentNames: [String] { [tr("de mañanas"), tr("de tardes"), tr("de noches"), tr("búho nocturno")] }
private var momentTexts: [String] { [
    tr("Lo tuyo es empezar el día con música: tus horas fuertes son por la mañana."),
    tr("Las tardes son tuyas: es cuando más le das al play."),
    tr("Cuando cae el sol subes el volumen: escuchas sobre todo por la noche."),
    tr("De madrugada, cuando todos duermen, tú sigues escuchando.")
] }
private func monthName(_ i: Int, short: Bool = false) -> String {
    var c = Calendar(identifier: .gregorian)
    c.locale = spanish
    guard short else { return c.standaloneMonthSymbols[i] }
    return c.shortStandaloneMonthSymbols[i].replacingOccurrences(of: ".", with: "").capitalized
}

// MARK: - Tarjeta de un año

/// El número del año sobre los colores de su canción. Al tocarlo se ve «Tu <año>».
struct YearTile: View {
    let recap: YearRecap
    var big = true
    @State private var open = false

    var body: some View {
        Button { open = true } label: {
            HStack {
                VStack(alignment: .leading, spacing: 0) {
                    Text(String(recap.year)).font(.fig(big ? 54 : 34, .black)).tracking(big ? -2 : -1).foregroundColor(.white)
                    Text(recap.plays == 0 ? tr("Pon música y aquí irá creciendo") : big ? tr("{0} minutos de música", num(recap.minutes)) : num(recap.minutes) + " min")
                        .font(.fig(14)).foregroundColor(.white.opacity(0.75)).lineLimit(1)
                }
                Spacer(minLength: 0)
                if big { Image(systemName: "play.fill").font(.system(size: 20)).foregroundColor(.white) }
            }
            .padding(.horizontal, big ? 22 : 18)
            .frame(width: big ? nil : 168, height: big ? 124 : 96)
            .background(YearGlow(url: recap.songs.first?.song.thumb))
            .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        }
        .buttonStyle(Bounce(scale: 0.98))
        .accessibilityLabel(tr("Ver tu {0}", String(recap.year)))
        .fullScreenCover(isPresented: $open) { YearStory(recap: recap).preferredColorScheme(.dark) }
    }
}

/// Los colores de una portada, quietos, y perdiéndose hacia el negro.
struct YearGlow: View {
    let url: String?
    var body: some View {
        GeometryReader { g in
            let side = max(g.size.width, g.size.height) * 1.35
            ZStack {
                Color.white.opacity(0.08)
                if let url { Cover(url: url, corner: 0).frame(width: side, height: side).blur(radius: side * 0.13).saturation(1.3) }
                LinearGradient(stops: [.init(color: .black.opacity(0.46), location: 0), .init(color: .black.opacity(0.62), location: 0.6), .init(color: .black.opacity(0.88), location: 1)], startPoint: .top, endPoint: .bottom)
            }
            .frame(width: g.size.width, height: g.size.height)
        }
        .clipped()
        .accessibilityHidden(true)
    }
}

// MARK: - Dibujos

/// El año relleno con las portadas de lo que has escuchado.
struct CoverText: View {
    let text: String
    let covers: [UIImage]
    let size: CGFloat
    var rows = 3

    var body: some View {
        let label = Text(text).font(.fig(size, .black)).tracking(-size * 0.045).lineLimit(1).fixedSize()
        label.foregroundColor(.white)
            .overlay {
                if !covers.isEmpty {
                    Canvas { c, area in
                        // Las cifras no llenan toda la línea: las filas se reparten en lo que sí ocupan
                        let top = area.height * 0.18, side = area.height * 0.66 / CGFloat(rows)
                        for y in 0..<rows {
                            for x in 0...Int(area.width / side) {
                                let i = covers[(x * 3 + y * 5) % covers.count]
                                let box = CGRect(x: CGFloat(x) * side, y: top + CGFloat(y) * side, width: side + 1, height: side + 1)
                                // Las de YouTube son apaisadas y con franjas: se coge el cuadrado del centro
                                let wide = i.size.width > i.size.height * 1.2
                                let k = box.height / (wide ? i.size.height * 0.74 : min(i.size.width, i.size.height))
                                let w = i.size.width * k, h = i.size.height * k
                                c.drawLayer { l in
                                    l.clip(to: Path(box))
                                    l.draw(Image(uiImage: i), in: CGRect(x: box.midX - w / 2, y: box.midY - h / 2, width: w, height: h))
                                }
                            }
                        }
                        // Un poco más claras: con portadas oscuras tampoco se pierde el número
                        c.fill(Path(CGRect(origin: .zero, size: area)), with: .color(.white.opacity(0.22)))
                    }
                    .mask(label)
                }
            }
            .padding(.vertical, -size * 0.2)
            .accessibilityLabel(text)
    }
}

/// Todos los días del año en doce meses pequeños, más claros cuanta más música; el de más, en verde.
struct DayGrid: View {
    let year: Int
    let days: [Date: Int]
    @State private var shown = false

    private struct Month { let name: String; let skip: Int; let days: [Int]; let best: Int? }

    private var months: [Month] {
        let cal = Calendar.current
        let top = days.max { a, b in a.value != b.value ? a.value < b.value : a.key > b.key }?.key
        return (1...12).compactMap { m in
            guard let first = cal.date(from: DateComponents(year: year, month: m, day: 1)), let n = cal.range(of: .day, in: .month, for: first)?.count else { return nil }
            let l = (0..<n).map { d in cal.date(byAdding: .day, value: d, to: first).map { cal.startOfDay(for: $0) } }
            return Month(name: monthName(m - 1, short: true), skip: (cal.component(.weekday, from: first) + 5) % 7, days: l.map { $0.flatMap { days[$0] } ?? 0 }, best: top.flatMap { t in l.firstIndex(of: t) })
        }
    }

    var body: some View {
        let l = months, top = Double(max(days.values.max() ?? 1, 1))
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 16), count: 3), spacing: 14) {
            ForEach(l.indices, id: \.self) { m in
                VStack(alignment: .leading, spacing: 5) {
                    Text(l[m].name).font(.fig(11)).foregroundColor(.white.opacity(0.6))
                    Canvas { c, area in
                        let step = area.width / 6.8, side = step * 0.8
                        for (i, v) in l[m].days.enumerated() {
                            let k = l[m].skip + i
                            let box = CGRect(x: CGFloat(k % 7) * step, y: CGFloat(k / 7) * step, width: side, height: side)
                            let color: Color = v > 0 && i == l[m].best ? .accentGreen : .white.opacity(v <= 0 ? 0.07 : 0.2 + 0.75 * (Double(v) / top).squareRoot())
                            c.fill(Path(roundedRect: box, cornerRadius: side * 0.28, style: .continuous), with: .color(color))
                        }
                    }
                    .aspectRatio(6.8 / 5.8, contentMode: .fit)
                }
                .opacity(shown ? 1 : 0)
                .animation(.easeOut(duration: 0.4).delay(Double(m) * 0.06), value: shown)
            }
        }
        .accessibilityHidden(true)
        .onAppear { shown = true }
    }
}

/// Un reloj de 24 horas: cada hora es un punto, más grande cuanta más música. Las tuyas, en claro.
struct HourDial: View {
    let hours: [Int]
    let part: Range<Int>
    @State private var grown = false

    var body: some View {
        GeometryReader { g in
            let all = min(g.size.width, g.size.height), big = all * 0.058, r = all / 2 - big
            let top = Double(max(hours.max() ?? 1, 1))
            ZStack {
                ForEach(hours.indices, id: \.self) { h in
                    let v = hours[h], side = 2 * big * CGFloat(0.14 + 0.86 * (Double(v) / top).squareRoot())
                    Circle().fill(v > 0 && Double(v) == top ? Color.accentGreen : .white.opacity(part.contains(h) ? 0.92 : 0.3))
                        .frame(width: side, height: side).scaleEffect(grown ? 1 : 0.01).position(at(h, r, g.size))
                }
                ForEach([0, 6, 12, 18], id: \.self) { h in
                    Text("\(h)").font(.fig(all * 0.052, .semibold)).foregroundColor(.white.opacity(0.55)).position(at(h, r - big * 2.6, g.size))
                }
            }
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityHidden(true)
        .onAppear { withAnimation(.easeOut(duration: 0.9)) { grown = true } }
    }

    private func at(_ h: Int, _ r: CGFloat, _ s: CGSize) -> CGPoint {
        let a = Double(h) / 24 * 2 * .pi - .pi / 2
        return CGPoint(x: s.width / 2 + CGFloat(cos(a)) * r, y: s.height / 2 + CGFloat(sin(a)) * r)
    }
}

/// Escuchas, canciones y artistas.
struct YearFacts: View {
    let recap: YearRecap
    var body: some View {
        HStack(alignment: .top, spacing: 30) {
            fact(recap.plays, tr("escuchas")); fact(recap.distinctSongs, tr("canciones")); fact(recap.distinctArtists, tr("artistas"))
        }
    }
    private func fact(_ n: Int, _ t: String) -> some View {
        VStack(alignment: .leading, spacing: 1) { Text(num(n)).font(.fig(24, .black)).foregroundColor(.white); Text(t).font(.fig(13)).foregroundColor(.white.opacity(0.7)) }
            .accessibilityElement(children: .combine)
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
    @State private var card: UIImage?
    @State private var covers: [UIImage] = []
    private let clock = Timer.publish(every: 0.05, on: .main, in: .common).autoconnect()
    private static let pages = 9
    private static let seconds = 8.0
    private var last: Bool { page == YearStory.pages - 1 }

    /// Cada pantalla, con los colores de la portada de la que habla.
    private var glow: String? {
        let c = recap.covers, song = recap.songs.first?.song.thumb
        func n(_ i: Int) -> String? { c.indices.contains(i) ? c[i] : nil }
        switch page {
        case 1: return n(2) ?? song
        case 2: return recap.artists.first?.song.thumb ?? song
        case 3: return recap.artists.dropFirst().first?.song.thumb ?? song
        case 5: return n(1) ?? song
        case 6: return n(3) ?? song
        case 7: return n(4) ?? song
        default: return song
        }
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            YearGlow(url: glow).id(glow).transition(.opacity).ignoresSafeArea()
            GeometryReader { g in Color.clear.contentShape(Rectangle()).gesture(touch(g.size.width)) }.ignoresSafeArea()
            GeometryReader { g in
                Group {
                    if recap.plays == 0 {
                        VStack(alignment: .leading, spacing: 12) {
                            big(tr("Tu {0}", String(recap.year)), 64)
                            sub(tr("Todavía no hay escuchas este año. Pon música y vuelve en un rato."))
                        }
                    } else { content(g.size) }
                }
                .frame(width: g.size.width, height: g.size.height, alignment: .leading)
                .id(page)
                .transition(calm ? .opacity : .asymmetric(insertion: .opacity.combined(with: .offset(x: 26)), removal: .opacity))
            }
            .padding(.horizontal, 28).padding(.top, 72).padding(.bottom, 20)
            .allowsHitTesting(last)
            VStack(spacing: 14) {
                HStack(spacing: 4) {
                    ForEach(0..<YearStory.pages, id: \.self) { i in
                        GeometryReader { g in
                            Capsule().fill(Color.white.opacity(0.25))
                                .overlay(alignment: .leading) { Capsule().fill(Color.white).frame(width: g.size.width * (i < page ? 1 : i > page ? 0 : progress)) }
                        }
                        .frame(height: 3)
                    }
                }
                .opacity(recap.plays == 0 ? 0 : 1)
                .accessibilityHidden(true)
                HStack {
                    Spacer()
                    Button { dismiss() } label: { Image(systemName: "xmark").font(.system(size: 15, weight: .bold)).foregroundColor(.white).frame(width: 40, height: 40).background(Circle().fill(Color.black.opacity(0.3))) }
                        .accessibilityLabel(tr("Cerrar"))
                }
                Spacer()
            }
            .padding(.horizontal, 16).padding(.top, 8)
        }
        .accessibilityAction(named: tr("Siguiente")) { go(page + 1) }
        .accessibilityAction(named: tr("Anterior")) { go(page - 1) }
        .onAppear { page = startAt; if startAt == YearStory.pages - 1 { progress = 1 } }
        .onReceive(clock) { _ in
            guard !frozen, recap.plays > 0, pressed == nil, !last, !UIAccessibility.isVoiceOverRunning else { return }
            progress += 0.05 / YearStory.seconds
            if progress >= 1 { go(page + 1) }
        }
        .task {
            var l: [UIImage] = []
            for u in recap.covers { if let i = await ImageStore.shared.load(u) { l.append(i) } }
            covers = l
            card = await YearCard.render(recap)
        }
    }

    private func go(_ p: Int) {
        guard recap.plays > 0 else { return }
        let n = min(max(p, 0), YearStory.pages - 1)
        progress = n == YearStory.pages - 1 ? 1 : 0
        withAnimation(.easeInOut(duration: 0.4)) { page = n }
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

    @ViewBuilder private func content(_ s: CGSize) -> some View {
        let side = min(s.width * 0.8, s.height * 0.42)
        switch page {
        case 0:
            VStack(alignment: .leading, spacing: 22) {
                big(tr("Tu año"), 44).enter(0)
                CoverText(text: String(recap.year), covers: covers, size: s.width / 2.45).enter(0.18)
                sub(tr("Lo que más ha sonado en tu año, en el móvil y en el PC")).enter(0.5)
            }
        case 1:
            VStack(alignment: .leading, spacing: 2) {
                sub(tr("Has escuchado"), strong: true).enter(0)
                CountUp(to: recap.minutes, size: min(max(s.width / (CGFloat(num(recap.minutes).count) * 0.6), 48), 120)).enter(0.12)
                big(tr("minutos de música"), 30).enter(0.25)
                if recap.minutes >= 1440 {
                    sub(tr("Eso son {0} días seguidos de música. ", (Double(recap.minutes) / 1440).formatted(.number.precision(.fractionLength(1)).locale(spanish)))).padding(.top, 10).enter(0.5)
                }
                YearFacts(recap: recap).padding(.top, 34).enter(0.7)
            }
        case 2:
            if let a = recap.artists.first { hero(tr("Tu artista del año"), a.name, tr("{0} minutos juntos", num(a.minutes)), a.song.thumb, side, side / 2) }
        case 3:
            tops(tr("Tus artistas"), recap.artists.map { Line(title: $0.name, under: num($0.minutes) + " min", cover: $0.song.thumb) }, round: true)
        case 4:
            if let x = recap.songs.first { hero(tr("Tu canción del año"), x.song.title, x.song.artist + "\n" + tr("Sonó {0} {1}", num(x.plays), x.plays == 1 ? tr("vez") : tr("veces")), x.song.thumb, side, 24) }
        case 5:
            tops(tr("Tus canciones"), recap.songs.prefix(5).map { Line(title: $0.song.title, under: "\($0.song.artist) · \(num($0.plays)) \($0.plays == 1 ? tr("vez") : tr("veces"))", cover: $0.song.thumb) }, round: false)
        case 6:
            VStack(alignment: .leading, spacing: 0) {
                sub(tr("Tu mes más musical fue"), strong: true).enter(0)
                big(monthName(recap.bestMonth).capitalized, 52).padding(.bottom, 18).enter(0.12)
                DayGrid(year: recap.year, days: recap.days).frame(maxWidth: s.height * 0.56).enter(0.25)
                if let d = recap.bestDay {
                    HStack(spacing: 12) {
                        RoundedRectangle(cornerRadius: 4, style: .continuous).fill(Color.accentGreen).frame(width: 12, height: 12)
                        sub(tr("Tu día récord: el {0}, con {1} minutos", d.formatted(.dateTime.day().month(.wide).locale(spanish)), num(recap.bestDayMinutes)))
                    }
                    .padding(.top, 14).enter(0.7)
                }
            }
        case 7:
            VStack(alignment: .leading, spacing: 8) {
                HourDial(hours: recap.hours, part: YearRecap.parts[recap.moment]).frame(width: side, height: side).padding(.bottom, 22).enter(0.15)
                sub(tr("Por cómo escuchas, eres"), strong: true).enter(0)
                big(momentNames[recap.moment].prefix(1).uppercased() + momentNames[recap.moment].dropFirst(), 50).enter(0.2)
                sub(momentTexts[recap.moment]).enter(0.35)
            }
        default:
            VStack(spacing: 10) {
                CoverText(text: String(recap.year), covers: covers, size: s.width / 4.6).padding(.top, 10).enter(0)
                big(tr("Llévatelo contigo"), 30).padding(.top, 4).enter(0.12)
                Group {
                    if let card { Image(uiImage: card).resizable().aspectRatio(contentMode: .fit) } else { Color.white.opacity(0.08).aspectRatio(9 / 16, contentMode: .fit) }
                }
                .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                .accessibilityLabel(tr("Tu resumen de {0}", String(recap.year)))
                .frame(maxHeight: .infinity).padding(.vertical, 8).enter(0.15)
                Button {
                    dismiss()
                    Player.shared.play(recap.playlist, source: tr("Tus canciones de {0}", String(recap.year)))
                } label: { pill(tr("Escuchar mis canciones"), true) }.enter(0.35)
                if let card {
                    let i = Image(uiImage: card)
                    ShareLink(item: i, preview: SharePreview(tr("Mi {0} en AgommMusic", String(recap.year)), image: i)) { pill(tr("Compartir"), false) }.enter(0.45)
                }
                Button { go(0) } label: { Text(tr("Volver a verlo")).font(.fig(15)).foregroundColor(.white.opacity(0.7)).padding(.horizontal, 20).padding(.vertical, 8) }.enter(0.55)
            }
            .frame(maxWidth: .infinity)
            .buttonStyle(Bounce())
        }
    }

    /// El artista o la canción del año: su portada y el nombre en grande.
    private func hero(_ label: String, _ name: String, _ detail: String, _ cover: String, _ side: CGFloat, _ corner: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Cover(url: cover, corner: corner).frame(width: side, height: side).padding(.bottom, 20).enter(0.15)
            sub(label, strong: true).enter(0)
            big(name, name.count <= 12 ? 52 : name.count <= 22 ? 42 : name.count <= 40 ? 34 : 28).enter(0.2)
            sub(detail).enter(0.35)
        }
    }

    private struct Line { let title: String; let under: String; let cover: String }

    /// Los cinco primeros: el primero manda y los demás van detrás.
    private func tops(_ title: String, _ rows: [Line], round: Bool) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            big(title, 46).padding(.bottom, 14).enter(0)
            ForEach(rows.indices, id: \.self) { i in
                let side: CGFloat = i == 0 ? 96 : 60
                HStack(spacing: 16) {
                    Cover(url: rows[i].cover, corner: round ? side / 2 : i == 0 ? 16 : 10).frame(width: side, height: side).frame(width: 96, alignment: .leading)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(rows[i].title).font(.fig(i == 0 ? 24 : 18, .bold)).foregroundColor(.white).lineLimit(1)
                        Text(rows[i].under).font(.fig(i == 0 ? 15 : 13)).foregroundColor(.white.opacity(0.7)).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .enter(0.12 + Double(i) * 0.11)
            }
        }
    }

    private func big(_ t: String, _ size: CGFloat) -> some View {
        Text(t).font(.fig(size, .black)).tracking(-size * 0.02).foregroundColor(.white).lineLimit(3).minimumScaleFactor(0.5)
    }
    private func sub(_ t: String, strong: Bool = false) -> some View {
        Text(t.trimmingCharacters(in: .whitespaces)).font(.fig(17, strong ? .semibold : .regular)).foregroundColor(.white.opacity(strong ? 1 : 0.7)).lineSpacing(3)
    }
    private func pill(_ t: String, _ main: Bool) -> some View {
        Text(t).font(.fig(16, .bold)).foregroundColor(main ? .black : .white).frame(maxWidth: .infinity).padding(.vertical, 14).background(Capsule().fill(main ? Color.accentGreen : Color.white.opacity(0.14)))
    }
}

/// Entra subiendo un poco, cada cosa a su tiempo.
private struct Enter: ViewModifier {
    let delay: Double
    @Environment(\.accessibilityReduceMotion) private var calm
    @State private var shown = false
    func body(content: Content) -> some View {
        content.opacity(shown ? 1 : 0).offset(y: shown || calm ? 0 : 28)
            .onAppear { withAnimation(.easeOut(duration: 0.65).delay(delay)) { shown = true } }
    }
}

private extension View {
    func enter(_ delay: Double) -> some View { modifier(Enter(delay: delay)) }
}

private struct CountUp: View {
    let to: Int
    let size: CGFloat
    @State private var value = 0.0
    var body: some View {
        Number(value: value, size: size).onAppear { withAnimation(.easeOut(duration: 1.7).delay(0.2)) { value = Double(to) } }
    }
    private struct Number: View, Animatable {
        var value: Double
        let size: CGFloat
        var animatableData: Double { get { value } set { value = newValue } }
        var body: some View { Text(num(Int(value))).font(.fig(size, .black)).tracking(-size * 0.02).foregroundColor(.white).lineLimit(1).minimumScaleFactor(0.5) }
    }
}

/// Tarjeta de 1080 × 1920 para compartir en historias, igual que en Android y en el PC.
private struct YearCard: View {
    let recap: YearRecap
    let pictures: [String: UIImage]
    let cover: UIImage?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(tr("Mi {0}", String(recap.year))).font(.fig(19, .bold)).foregroundColor(.white.opacity(0.7))
            Text(num(recap.minutes)).font(.fig(58, .heavy)).tracking(-1.5).lineLimit(1).minimumScaleFactor(0.6)
            Text(tr("minutos de música")).font(.fig(15, .medium)).foregroundColor(.white.opacity(0.7))
            list(tr("Mis artistas"), recap.artists.map { ($0.name, $0.song.thumb) }, round: true)
            list(tr("Mis canciones"), recap.songs.prefix(5).map { ($0.song.title, $0.song.thumb) }, round: false)
            Spacer(minLength: 0)
            ShareBrand().frame(maxWidth: .infinity)
        }
        .foregroundColor(.white)
        .padding(.horizontal, 32).padding(.top, 38).padding(.bottom, 24)
        .frame(width: 360, height: 640)
        .background(ShareBack(cover: cover))
    }

    @ViewBuilder private func list(_ title: String, _ rows: [(String, String)], round: Bool) -> some View {
        if !rows.isEmpty {
            Text(title).font(.fig(14, .bold)).padding(.top, 18).padding(.bottom, 7)
            VStack(alignment: .leading, spacing: 6) {
                ForEach(rows.indices, id: \.self) { i in
                    HStack(spacing: 11) {
                        Group { if let p = pictures[rows[i].1] { Image(uiImage: p).resizable().scaledToFill() } else { Color.white.opacity(0.15) } }
                            .frame(width: 27, height: 27).clipShape(RoundedRectangle(cornerRadius: round ? 13.5 : 5, style: .continuous))
                        Text(rows[i].0).font(.fig(15, .semibold)).lineLimit(1)
                    }
                }
            }
        }
    }

    @MainActor
    static func render(_ r: YearRecap) async -> UIImage? {
        var pictures: [String: UIImage] = [:]
        for u in r.artists.map(\.song.thumb) + r.songs.prefix(5).map(\.song.thumb) where !u.isEmpty && pictures[u] == nil { pictures[u] = await ImageStore.shared.load(u) }
        let renderer = ImageRenderer(content: YearCard(recap: r, pictures: pictures, cover: (r.songs.first?.song.thumb).flatMap { pictures[$0] }))
        renderer.scale = 3
        return renderer.uiImage
    }
}
