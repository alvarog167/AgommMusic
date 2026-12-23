import AVFoundation
import MediaToolbox
import SwiftUI

// MARK: - Ecualizador

/// Los mismos preajustes que en Android: dB para 60 Hz, 230 Hz, 910 Hz, 3,6 kHz y 14 kHz.
enum Equalizer {
    static let freqs: [Double] = [60, 230, 910, 3600, 14000]
    static let range = 12.0
    static let presets: [(name: String, levels: [Double])] = [
        ("Plano", [0, 0, 0, 0, 0]), ("Graves", [6, 4, 0, 0, 0]), ("Graves potentes", [9, 6, 1, 0, 1]), ("Agudos", [0, 0, 0, 4, 6]),
        ("Voz", [-2, 0, 4, 3, 0]), ("Pop", [-1, 2, 4, 2, -1]), ("Rock", [5, 3, -1, 3, 5]), ("Reggaeton", [7, 4, 0, 2, 3]),
        ("Electrónica", [6, 3, 0, 2, 5]), ("Acústico", [3, 1, 2, 3, 2]), ("Noche", [-3, -1, 2, 1, -3])
    ]
}

/// Lo que tiene que hacer el sonido ahora mismo. Lo cambia la pantalla y lo lee el hilo del audio.
final class SoundSettings {
    static let shared = SoundSettings()
    private let lock = NSLock()
    private var eq: [Double]?
    private var level = false
    private var version = 1

    func set(eq: [Double]?, level: Bool) {
        lock.lock()
        self.eq = eq
        self.level = level
        version += 1
        lock.unlock()
    }

    /// nil si no ha cambiado desde [seen] o si está ocupado: el hilo del audio no puede esperar.
    func changes(since seen: Int) -> (eq: [Double]?, level: Bool, version: Int)? {
        guard lock.try() else { return nil }
        defer { lock.unlock() }
        return version == seen ? nil : (eq, level, version)
    }
}

/// Filtro de una banda (fórmulas de Robert Bristow-Johnson).
struct Biquad {
    enum Kind { case low, peak, high }
    var b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0

    init(_ kind: Kind, freq: Double, db: Double, rate: Double) {
        let f = min(freq, rate * 0.45)
        let a = pow(10, db / 40), w = 2 * Double.pi * f / rate
        let c = cos(w), s = sin(w)
        var n0 = 1.0, n1 = 0.0, n2 = 0.0, d0 = 1.0, d1 = 0.0, d2 = 0.0
        switch kind {
        case .peak:
            let al = s / (2 * 0.8)
            n0 = 1 + al * a; n1 = -2 * c; n2 = 1 - al * a
            d0 = 1 + al / a; d1 = -2 * c; d2 = 1 - al / a
        case .low, .high:
            let k = kind == .low ? 1.0 : -1.0
            let r = 2 * sqrt(a) * (s / 2 * sqrt(2))
            let up: Double = a + 1, dn: Double = a - 1
            let kd: Double = k * dn * c, ku: Double = k * up * c
            n0 = a * (up - kd + r)
            n1 = 2 * k * a * (dn - ku)
            n2 = a * (up - kd - r)
            d0 = up + kd + r
            d1 = -2 * k * (dn + ku)
            d2 = up + kd - r
        }
        b0 = n0 / d0; b1 = n1 / d0; b2 = n2 / d0; a1 = d1 / d0; a2 = d2 / d0
    }
}

/// Ecualizador, igualado de volumen (compresor suave) y limitador para que nada sature.
/// Los números son los del Android para que suene igual en los dos.
final class SoundProcessor {
    private let rate: Double
    private let settings: SoundSettings
    private var seen = 0
    private var filters: [Biquad] = []
    /// Memoria de cada filtro: [canal][filtro] → (z1, z2)
    private var z: [Double]
    private var level = false
    private var envDb = -90.0
    private var limit = 1.0
    private let attack: Double, release: Double, limitRelease: Double
    private static let maxChannels = 8
    private static let ceiling = pow(10, -1.5 / 20)

    init(rate: Double, settings: SoundSettings = .shared) {
        self.rate = rate
        self.settings = settings
        z = [Double](repeating: 0, count: SoundProcessor.maxChannels * Equalizer.freqs.count * 2)
        attack = exp(-1 / (rate * 0.030))
        release = exp(-1 / (rate * 0.450))
        limitRelease = exp(-1 / (rate * 0.080))
    }

    private func refresh() {
        guard let s = settings.changes(since: seen) else { return }
        seen = s.version
        level = s.level
        filters = s.eq.map { levels in
            levels.enumerated().map { i, db in
                Biquad(i == 0 ? .low : i == levels.count - 1 ? .high : .peak, freq: Equalizer.freqs[i], db: db, rate: rate)
            }
        } ?? []
        if filters.isEmpty { for i in z.indices { z[i] = 0 } }
    }

    /// Cuánto baja el compresor (dB): umbral −24, relación 2,5 y codo de 8 dB.
    static func reduction(_ db: Double) -> Double {
        let over = db + 24, slope = 1 / 2.5 - 1
        if over <= -4 { return 0 }
        if over < 4 { return slope * (over + 4) * (over + 4) / 16 }
        return slope * over
    }

    /// Un canal por puntero; [stride] es la distancia entre muestras del mismo canal.
    func process(_ ch: [UnsafeMutablePointer<Float>], stride: Int, frames: Int) {
        refresh()
        let count = min(ch.count, SoundProcessor.maxChannels)
        guard count > 0, level || !filters.isEmpty else { return }
        let nf = filters.count
        for i in 0..<frames {
            let p = i * stride
            var peak = 0.0
            for c in 0..<count {
                var x = Double(ch[c][p])
                if !x.isFinite { x = 0 }
                for f in 0..<nf {
                    let q = filters[f], m = (c * Equalizer.freqs.count + f) * 2
                    let y = q.b0 * x + z[m]
                    z[m] = q.b1 * x - q.a1 * y + z[m + 1]
                    z[m + 1] = q.b2 * x - q.a2 * y
                    x = y
                }
                ch[c][p] = Float(x)
                peak = max(peak, abs(x))
            }
            var gain = 1.0
            if level {
                let db = 20 * log10(max(peak, 1e-5))
                envDb = db + (envDb - db) * (db > envDb ? attack : release)
                gain = pow(10, (SoundProcessor.reduction(envDb) + 7) / 20)
            }
            // Limitador: baja al instante y se suelta poco a poco
            let need = peak * gain > SoundProcessor.ceiling ? SoundProcessor.ceiling / (peak * gain) : 1
            limit = need < limit ? need : need + (limit - need) * limitRelease
            let g = Float(gain * min(limit, need))
            for c in 0..<count { ch[c][p] *= g }
        }
    }
}

/// Lo que se engancha al audio de AVPlayer.
private final class TapBox {
    var processor: SoundProcessor?
    var channels = 0
    var usable = false
}

enum SoundTap {
    static func mix(for track: AVAssetTrack) -> AVAudioMix? {
        var cb = MTAudioProcessingTapCallbacks(
            version: kMTAudioProcessingTapCallbacksVersion_0,
            clientInfo: Unmanaged.passRetained(TapBox()).toOpaque(),
            init: { _, info, storage in storage.pointee = info },
            finalize: { tap in Unmanaged<TapBox>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).release() },
            prepare: { tap, _, format in
                let box = Unmanaged<TapBox>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).takeUnretainedValue()
                let f = format.pointee
                box.usable = f.mFormatID == kAudioFormatLinearPCM && f.mFormatFlags & kAudioFormatFlagIsFloat != 0 && f.mBitsPerChannel == 32
                box.processor = SoundProcessor(rate: f.mSampleRate)
            },
            unprepare: { tap in Unmanaged<TapBox>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).takeUnretainedValue().processor = nil },
            process: { tap, frames, _, buffers, framesOut, flagsOut in
                guard MTAudioProcessingTapGetSourceAudio(tap, frames, buffers, flagsOut, nil, framesOut) == noErr else { return }
                let box = Unmanaged<TapBox>.fromOpaque(MTAudioProcessingTapGetStorage(tap)).takeUnretainedValue()
                guard box.usable, let p = box.processor else { return }
                let list = UnsafeMutableAudioBufferListPointer(buffers)
                let n = Int(framesOut.pointee)
                if list.count == 1, let b = list.first, let data = b.mData?.assumingMemoryBound(to: Float.self) {
                    // Todos los canales mezclados en el mismo bloque
                    let c = max(1, Int(b.mNumberChannels))
                    p.process((0..<c).map { data + $0 }, stride: c, frames: min(n, Int(b.mDataByteSize) / 4 / c))
                } else {
                    let ch = list.compactMap { $0.mData?.assumingMemoryBound(to: Float.self) }
                    let room = list.map { Int($0.mDataByteSize) / 4 }.min() ?? 0
                    p.process(ch, stride: 1, frames: min(n, room))
                }
            })
        #if compiler(>=6.2)
        var tap: MTAudioProcessingTap?
        #else
        var tap: Unmanaged<MTAudioProcessingTap>?
        #endif
        guard MTAudioProcessingTapCreate(kCFAllocatorDefault, &cb, kMTAudioProcessingTapCreationFlag_PostEffects, &tap) == noErr, let tap else { return nil }
        let params = AVMutableAudioMixInputParameters(track: track)
        #if compiler(>=6.2)
        params.audioTapProcessor = tap
        #else
        params.audioTapProcessor = tap.takeRetainedValue()
        #endif
        let mix = AVMutableAudioMix()
        mix.inputParameters = [params]
        return mix
    }
}

// MARK: - Pantalla del ecualizador

struct EqualizerView: View {
    @ObservedObject private var prefs = Prefs.shared

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Toggle(isOn: $prefs.eqOn) { Text(tr("Ecualizador")).font(.fig(17, .bold)).foregroundColor(.white) }.tint(.accentGreen)
                    .padding(16).background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Color.elevated))
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Equalizer.presets, id: \.name) { p in
                            Chip(text: tr(p.name), on: prefs.eqOn && prefs.eqPreset == p.name) { prefs.eqPreset = p.name; prefs.eqLevels = p.levels; prefs.eqOn = true }
                        }
                    }
                }
                VStack(spacing: 14) {
                    ForEach(Equalizer.freqs.indices, id: \.self) { i in
                        HStack(spacing: 12) {
                            Text(name(Equalizer.freqs[i])).font(.fig(13, .semibold)).foregroundColor(.sub).frame(width: 58, alignment: .leading)
                            Slider(value: Binding(get: { prefs.eqLevels[i] }, set: { v in
                                prefs.eqLevels[i] = (v * 2).rounded() / 2
                                prefs.eqPreset = "Personalizado"
                                if !prefs.eqOn { prefs.eqOn = true }
                            }), in: -Equalizer.range...Equalizer.range).tint(.accentGreen).accessibilityLabel(name(Equalizer.freqs[i]))
                            Text(String(format: "%+.1f dB", prefs.eqLevels[i]).replacingOccurrences(of: ".", with: ",")).font(.fig(13)).foregroundColor(.white).monospacedDigit().frame(width: 66, alignment: .trailing)
                        }
                    }
                }
                .opacity(prefs.eqOn ? 1 : 0.5)
                .padding(16).background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Color.elevated))
                Text(tr("Se nota al momento en la canción que suena. En el modo vídeo también, porque el audio es el mismo.")).font(.fig(13)).foregroundColor(.sub)
            }
            .padding(20)
        }
        .background(Color.panel.ignoresSafeArea())
        .navigationTitle(tr("Ecualizador")).navigationBarTitleDisplayMode(.inline)
    }

    private func name(_ f: Double) -> String { f >= 1000 ? String(format: "%g kHz", f / 1000).replacingOccurrences(of: ".", with: ",") : "\(Int(f)) Hz" }
}
