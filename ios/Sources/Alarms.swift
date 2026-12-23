import AVFoundation
import SwiftUI
import UserNotifications

// MARK: - Alarmas

/// iOS no deja que una app se ponga a sonar sola estando cerrada. Lo que sí deja es un aviso con sonido propio:
/// a la hora suena un trozo de tu canción (hasta 29 s, y se repite cada minuto) y al tocarlo empieza la música.
@MainActor
final class Alarms: ObservableObject {
    static let shared = Alarms()

    struct Alarm: Codable, Identifiable, Equatable {
        var id = UUID().uuidString
        var hour = 8
        var minute = 0
        /// 1 = domingo … 7 = sábado. Vacío = solo una vez.
        var days: Set<Int> = []
        var on = true
        var source = ""
        var songs: [Song] = []
        /// Cuándo suena la de una sola vez.
        var once: Date?

        var time: String { String(format: "%02d:%02d", hour, minute) }
        var daysText: String {
            if days.isEmpty { return tr("Una vez") }
            if days.count == 7 { return tr("Todos los días") }
            if days == [2, 3, 4, 5, 6] { return tr("De lunes a viernes") }
            if days == [1, 7] { return tr("Fines de semana") }
            return [2, 3, 4, 5, 6, 7, 1].filter(days.contains).map { Lang.day($0) }.joined(separator: " ")
        }

        /// La próxima vez que toca.
        func next(after now: Date, calendar c: Calendar = .current) -> Date? {
            let t = DateComponents(hour: hour, minute: minute, second: 0)
            if days.isEmpty { return c.nextDate(after: now, matching: t, matchingPolicy: .nextTime) }
            return days.compactMap { d in
                var x = t
                x.weekday = d
                return c.nextDate(after: now, matching: x, matchingPolicy: .nextTime)
            }.min()
        }
    }

    static let maxAlarms = 5
    private static let repeats = 4
    @Published private(set) var list: [Alarm] = []
    /// Alarma a medio crear desde el menú de una canción o playlist.
    @Published var draft: Alarm?
    private let center = UNUserNotificationCenter.current()
    private var planning: Task<Void, Never>?

    private init() {
        if let d = UserDefaults.standard.data(forKey: "alarms"), let l = try? JSONDecoder().decode([Alarm].self, from: d) { list = l }
    }

    private func save() {
        list.sort { ($0.hour, $0.minute) < ($1.hour, $1.minute) }
        if let d = try? JSONEncoder().encode(list) { UserDefaults.standard.set(d, forKey: "alarms") }
        replan()
    }

    func allowed() async -> Bool { (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false }

    func put(_ a: Alarm) {
        var a = a
        a.songs = Array(a.songs.prefix(100))
        a.once = a.days.isEmpty ? a.next(after: Date()) : nil
        if let i = list.firstIndex(where: { $0.id == a.id }) { list[i] = a } else if list.count < Alarms.maxAlarms { list.append(a) }
        save()
        // El aviso suena con el archivo de la primera canción: hace falta tenerla descargada
        if a.on, let s = a.songs.first { Task { await Alarms.makeSound(s); replan() } }
    }

    func delete(_ a: Alarm) { list.removeAll { $0.id == a.id }; save() }
    func setOn(_ a: Alarm, _ on: Bool) { var a = a; a.on = on; put(a) }
    func wipe() { list = []; save() }

    // MARK: Avisos

    /// Rehace los avisos: el de cada día se repite solo cada semana, y los del minuto siguiente se ponen para la próxima vez.
    func replan() {
        let now = Date()
        var touched = false
        for i in list.indices where list[i].on && list[i].days.isEmpty && (list[i].once ?? .distantPast) < now.addingTimeInterval(-600) { list[i].on = false; touched = true }
        if touched, let d = try? JSONEncoder().encode(list) { UserDefaults.standard.set(d, forKey: "alarms") }
        let todo = list.filter(\.on), before = planning
        planning = Task {
            await before?.value
            let old = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix("alarma_") }
            center.removePendingNotificationRequests(withIdentifiers: old)
            for a in todo {
                let c = UNMutableNotificationContent()
                c.title = "⏰ " + a.time
                c.body = tr("Toca para poner ") + (a.source.isEmpty ? tr("tu música") : "«\(a.source)»")
                c.userInfo = ["alarm": a.id]
                c.sound = a.songs.first.flatMap { Alarms.sound($0) } ?? .default
                let cal = Calendar.current
                func at(_ d: Date) -> UNCalendarNotificationTrigger { UNCalendarNotificationTrigger(dateMatching: cal.dateComponents([.year, .month, .day, .hour, .minute, .second], from: d), repeats: false) }
                func add(_ id: String, _ t: UNNotificationTrigger) async { try? await center.add(UNNotificationRequest(identifier: "alarma_\(a.id)_\(id)", content: c, trigger: t)) }
                let next = a.days.isEmpty ? a.once : a.next(after: Date())
                if a.days.isEmpty { if let next, next > Date() { await add("una", at(next)) } } else {
                    for d in a.days { await add("d\(d)", UNCalendarNotificationTrigger(dateMatching: DateComponents(hour: a.hour, minute: a.minute, second: 0, weekday: d), repeats: true)) }
                }
                if let next { for i in 1...Alarms.repeats { let d = next.addingTimeInterval(Double(i) * 60); if d > Date() { await add("r\(i)", at(d)) } } }
            }
        }
    }

    /// Se ha tocado el aviso, o ha llegado con la app abierta.
    func ring(_ id: String) {
        guard let a = list.first(where: { $0.id == id }) else { return }
        center.removeAllDeliveredNotifications()
        if a.days.isEmpty, let i = list.firstIndex(where: { $0.id == id }) { list[i].on = false; save() } else { replan() }
        if a.songs.isEmpty { Player.shared.resume() } else { Player.shared.play(a.songs, source: a.source.isEmpty ? tr("Alarma") : a.source) }
        Nav.shared.showPlayer = true
    }

    // MARK: El sonido del aviso

    nonisolated private static func soundFile(_ id: String) -> URL {
        let dir = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask)[0].appendingPathComponent("Sounds", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("alarma_\(id).caf")
    }

    nonisolated static func sound(_ s: Song) -> UNNotificationSound? {
        let f = soundFile(s.id)
        return FileManager.default.fileExists(atPath: f.path) ? UNNotificationSound(named: UNNotificationSoundName(f.lastPathComponent)) : nil
    }

    static func makeSound(_ s: Song) async {
        guard sound(s) == nil else { return }
        let d = Downloads.shared
        if d.url(s.id) == nil {
            d.download([s])
            for _ in 0..<240 where d.url(s.id) == nil && d.progress[s.id] != nil { try? await Task.sleep(nanoseconds: 500_000_000) }
        }
        guard let u = d.url(s.id) else { return }
        let out = soundFile(s.id)
        await Task.detached { try? Alarms.clip(u, to: out) }.value
    }

    /// 29 segundos de la canción en un formato que iOS acepta para los avisos (como mucho 30).
    nonisolated static func clip(_ from: URL, to: URL, seconds: Double = 29) throws {
        let input = try AVAudioFile(forReading: from)
        let fmt = input.processingFormat
        // Desde el segundo 30, que al principio suele haber silencio; si es corta, desde el principio
        let start = Double(input.length) / fmt.sampleRate > 30 + seconds ? AVAudioFramePosition(30 * fmt.sampleRate) : 0
        input.framePosition = start
        let tmp = to.deletingLastPathComponent().appendingPathComponent(UUID().uuidString + ".caf")
        defer { try? FileManager.default.removeItem(at: tmp) }
        do {
            let output = try AVAudioFile(forWriting: tmp, settings: [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: fmt.sampleRate, AVNumberOfChannelsKey: fmt.channelCount,
                                                                     AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false], commonFormat: fmt.commonFormat, interleaved: fmt.isInterleaved)
            var left = AVAudioFrameCount(seconds * fmt.sampleRate)
            guard let buf = AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: 32768) else { return }
            while left > 0 {
                try input.read(into: buf, frameCount: min(left, buf.frameCapacity))
                if buf.frameLength == 0 { break }
                try output.write(from: buf)
                left -= min(left, buf.frameLength)
            }
        }
        try? FileManager.default.removeItem(at: to)
        try FileManager.default.moveItem(at: tmp, to: to)
    }
}

/// Recibe los avisos: los de alarma ponen la música; el resto solo se enseñan.
final class NoticeCenter: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NoticeCenter()
    func userNotificationCenter(_ c: UNUserNotificationCenter, willPresent n: UNNotification, withCompletionHandler done: @escaping (UNNotificationPresentationOptions) -> Void) {
        guard let id = n.request.content.userInfo["alarm"] as? String else { done([.banner, .sound]); return }
        Task { @MainActor in Alarms.shared.ring(id); done([.banner]) }
    }
    func userNotificationCenter(_ c: UNUserNotificationCenter, didReceive r: UNNotificationResponse, withCompletionHandler done: @escaping () -> Void) {
        let id = r.notification.request.content.userInfo["alarm"] as? String
        Task { @MainActor in
            if let id { Alarms.shared.ring(id) }
            done()
        }
    }
}

// MARK: - Pantallas

struct AlarmsView: View {
    @ObservedObject private var alarms = Alarms.shared
    @State private var editing: Alarms.Alarm?

    var body: some View {
        List {
            Section {
                ForEach(alarms.list) { a in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(a.time).font(.fig(34, .black)).foregroundColor(a.on ? .white : .sub)
                            Text(a.daysText + (a.source.isEmpty ? "" : " · " + a.source)).font(.fig(13)).foregroundColor(.sub).lineLimit(1)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle()).onTapGesture { editing = a }
                        Toggle("", isOn: Binding(get: { a.on }, set: { alarms.setOn(a, $0) })).labelsHidden().tint(.accentGreen).accessibilityLabel(tr("Alarma de las ") + a.time)
                    }
                    .listRowBackground(Color.elevated)
                    .swipeActions { Button(role: .destructive) { alarms.delete(a) } label: { Image(systemName: "trash") } }
                }
                if alarms.list.count < Alarms.maxAlarms {
                    Button { editing = Alarms.Alarm(source: tr("Tus me gusta"), songs: Library.shared.liked) } label: { Label(tr("Nueva alarma"), systemImage: "plus").font(.fig(16, .bold)).foregroundColor(.accentGreen) }.listRowBackground(Color.elevated)
                }
            } footer: { AlarmWarning() }
        }
        .scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
        .navigationTitle(tr("Alarmas")).navigationBarTitleDisplayMode(.inline)
        .sheet(item: $editing) { AlarmEditor(alarm: $0).preferredColorScheme(.dark) }
    }
}

struct AlarmWarning: View {
    var body: some View {
        Text(tr("No suena con el iPhone en silencio ni con un modo de concentración que no deje pasar a AgommMusic: iOS no lo permite. Si no puedes llegar tarde, pon también la del Reloj. A la hora suena un trozo de la canción y, al tocar el aviso, empieza la música.")).font(.fig(13)).foregroundColor(.sub)
    }
}

struct AlarmEditor: View {
    @State var alarm: Alarms.Alarm
    @ObservedObject private var alarms = Alarms.shared
    @ObservedObject private var lib = Library.shared
    @Environment(\.dismiss) private var dismiss
    @State private var denied = false

    private var time: Binding<Date> {
        Binding(get: { Calendar.current.date(bySettingHour: alarm.hour, minute: alarm.minute, second: 0, of: Date()) ?? Date() }, set: {
            let c = Calendar.current.dateComponents([.hour, .minute], from: $0)
            alarm.hour = c.hour ?? 8
            alarm.minute = c.minute ?? 0
        })
    }

    var body: some View {
        NavigationStack {
            List {
                DatePicker(tr("Hora"), selection: time, displayedComponents: .hourAndMinute).datePickerStyle(.wheel).labelsHidden().frame(maxWidth: .infinity).listRowBackground(Color.clear)
                Section(tr("Se repite")) {
                    HStack {
                        ForEach([2, 3, 4, 5, 6, 7, 1], id: \.self) { d in
                            let on = alarm.days.contains(d)
                            Button { if on { alarm.days.remove(d) } else { alarm.days.insert(d) } } label: {
                                Text(Lang.day(d)).font(.fig(14, .bold)).foregroundColor(on ? .black : .white).frame(width: 36, height: 36).background(Circle().fill(on ? Color.accentGreen : Color.white.opacity(0.1)))
                            }
                            .buttonStyle(Bounce()).accessibilityLabel([tr("Domingo"), tr("Lunes"), tr("Martes"), tr("Miércoles"), tr("Jueves"), tr("Viernes"), tr("Sábado")][d - 1]).accessibilityAddTraits(on ? .isSelected : [])
                            if d != 1 { Spacer(minLength: 0) }
                        }
                    }
                    .listRowBackground(Color.elevated)
                }
                Section {
                    Menu {
                        if !lib.liked.isEmpty { Button(tr("Tus me gusta")) { pick(tr("Tus me gusta"), lib.liked) } }
                        ForEach(lib.playlists.filter { !$0.songs.isEmpty }) { p in Button(p.name) { pick(p.name, p.songs) } }
                    } label: {
                        HStack { Text(tr("Música")).font(.fig(16)).foregroundColor(.white); Spacer(); Text(alarm.songs.isEmpty ? tr("Elegir") : alarm.source).font(.fig(16)).foregroundColor(.accentGreen).lineLimit(1) }
                    }
                    .listRowBackground(Color.elevated)
                    if let s = alarm.songs.first { Text(tr("Suena primero «{0}» (se descarga para tenerla lista)", s.title)).font(.fig(13)).foregroundColor(.sub).listRowBackground(Color.elevated) }
                } footer: { AlarmWarning() }
                if denied { Text(tr("Activa las notificaciones de AgommMusic en Ajustes del iPhone: sin ellas la alarma no puede sonar.")).font(.fig(14)).foregroundColor(Color(hex: 0xFF6B6B)).listRowBackground(Color.clear) }
                if alarms.list.contains(where: { $0.id == alarm.id }) { Button(tr("Borrar alarma"), role: .destructive) { alarms.delete(alarm); dismiss() }.listRowBackground(Color.elevated) }
            }
            .scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
            .navigationTitle(tr("Alarma")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("Cancelar")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("Guardar")) {
                        Task {
                            guard await alarms.allowed() else { denied = true; return }
                            alarm.on = true
                            alarms.put(alarm)
                            dismiss()
                            Toast.shared.show(tr("Alarma puesta a las ") + alarm.time)
                        }
                    }
                    .disabled(alarm.songs.isEmpty)
                }
            }
        }
        .tint(.accentGreen)
    }

    private func pick(_ n: String, _ s: [Song]) { alarm.source = n; alarm.songs = Array(s.shuffled().prefix(100)) }
}
