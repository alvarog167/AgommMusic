import AVFoundation
import SwiftUI
import UIKit

// MARK: - Modo vídeo (como en Android)

/// El videoclip de la canción que suena, sin cortar el audio: va mudo y sigue al reproductor.
/// Los desfases pequeños se corrigen acelerándolo o frenándolo un poco; si se separa mucho, salta.
@MainActor
final class VideoSync: ObservableObject {
    /// 0 = cargando, 1 = se ve, 2 = esta canción no tiene videoclip
    @Published var state = 0
    let av = AVPlayer()
    private var songId: String?
    private var timer: Timer?
    private var statusObs: NSKeyValueObservation?

    init() {
        av.isMuted = true
        av.automaticallyWaitsToMinimizeStalling = true
        av.preventsDisplaySleepDuringVideoPlayback = true
    }

    func show(_ s: Song) {
        guard songId != s.id else { return }
        songId = s.id
        state = 0
        av.replaceCurrentItem(with: nil)
        Task {
            guard let url = try? await StreamResolver.shared.info(s.id).video, songId == s.id else {
                if songId == s.id { state = 2 }
                return
            }
            let item = AVPlayerItem(url: url)
            item.preferredMaximumResolution = CGSize(width: 1280, height: 720)
            statusObs = item.observe(\.status) { [weak self] it, _ in
                let st = it.status
                Task { @MainActor in
                    guard let self, self.songId == s.id else { return }
                    if st == .readyToPlay { self.state = 1 } else if st == .failed { self.state = 2 }
                }
            }
            av.replaceCurrentItem(with: item)
            av.seek(to: CMTime(seconds: Player.shared.clock.position, preferredTimescale: 600)) { _ in }
        }
    }

    func start() {
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 0.25, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.sync() }
        }
    }

    func stop() {
        timer?.invalidate(); timer = nil
        av.pause()
        av.replaceCurrentItem(with: nil)
        songId = nil
    }

    private func sync() {
        let p = Player.shared
        if let s = p.current, s.id != songId { show(s) }
        guard state == 1, av.currentItem?.status == .readyToPlay else { return }
        guard p.isPlaying else { if av.rate != 0 { av.pause() }; return }
        let target = p.clock.position
        let diff = target - av.currentTime().seconds // > 0: el vídeo va por detrás
        if abs(diff) > 1.5 {
            av.seek(to: CMTime(seconds: target + 0.2, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
            av.rate = 1
        } else if abs(diff) > 0.06 {
            av.rate = Float(1 + min(max(diff, -0.12), 0.12))
        } else if av.rate != 1 {
            av.rate = 1
        }
    }
}

private final class PlayerLayerView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
}

private struct VideoLayer: UIViewRepresentable {
    let player: AVPlayer
    func makeUIView(context: Context) -> PlayerLayerView {
        let v = PlayerLayerView()
        v.playerLayer.player = player
        v.playerLayer.videoGravity = .resizeAspect
        v.backgroundColor = .black
        return v
    }
    func updateUIView(_ v: PlayerLayerView, context: Context) {}
}

struct VideoSurface: View {
    let song: Song
    @StateObject private var sync = VideoSync()

    var body: some View {
        ZStack {
            Color.black
            VideoLayer(player: sync.av).opacity(sync.state == 1 ? 1 : 0)
            if sync.state == 0 {
                VStack(spacing: 10) {
                    ProgressView().tint(.white)
                    Text(tr("Cargando el videoclip…")).font(.fig(13)).foregroundColor(.white.opacity(0.7))
                }
            } else if sync.state == 2 {
                VStack(spacing: 4) {
                    Text(tr("Esta canción no tiene videoclip")).font(.fig(16, .semibold)).foregroundColor(.white)
                    Text(tr("Sigue sonando el audio")).font(.fig(13)).foregroundColor(.white.opacity(0.6))
                }
            }
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .onAppear { sync.show(song); sync.start() }
        .onDisappear { sync.stop() }
        .onChange(of: song.id) { _ in sync.show(song) }
    }
}

// MARK: - Me gusta con animación (como en Android)

/// El corazón da un saltito, se pone verde y suelta un anillo de puntitos (al quitarlo se encoge un momento).
struct LikeButton: View {
    let liked: Bool
    var size: CGFloat = 27
    var inactive: Color = .white
    let action: () -> Void
    @State private var scale: CGFloat = 1
    @State private var burst: CGFloat = 1

    var body: some View {
        Button {
            action()
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
        } label: {
            ZStack {
                // Anillo de 8 puntitos verdes y blancos que se alejan y se desvanecen
                ForEach(0..<8, id: \.self) { i in
                    let a = (Double(i) * 45 + 22.5) * .pi / 180
                    let base = size * 0.85
                    let r = base * (0.35 + 0.75 * burst)
                    Circle()
                        .fill(i % 2 == 0 ? Color.accentGreen : .white)
                        .frame(width: base * 0.18 * (1 - 0.6 * burst), height: base * 0.18 * (1 - 0.6 * burst))
                        .offset(x: CGFloat(cos(a)) * r, y: CGFloat(sin(a)) * r)
                        .opacity(Double(1 - burst))
                }
                Image(systemName: liked ? "heart.fill" : "heart")
                    .font(.system(size: size))
                    .foregroundColor(liked ? .accentGreen : inactive)
                    .scaleEffect(scale)
            }
            .frame(width: size + 19, height: size + 19)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(liked ? tr("Quitar de Me gusta") : tr("Me gusta"))
        .onChange(of: liked) { now in
            if now {
                burst = 0
                withAnimation(.easeOut(duration: 0.52)) { burst = 1 }
            }
            withAnimation(.easeOut(duration: 0.11)) { scale = now ? 1.4 : 0.7 }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.11) {
                withAnimation(.interpolatingSpring(stiffness: 500, damping: 8)) { scale = 1 }
            }
        }
    }
}

// MARK: - Icono de aleatorio con destello si es el inteligente

struct ShuffleGlyph: View {
    let active: Bool
    let smart: Bool
    var size: CGFloat = 22

    var body: some View {
        VStack(spacing: 4) {
            Image(systemName: "shuffle").font(.system(size: size, weight: .semibold))
                .foregroundColor(active ? .accentGreen : .white.opacity(0.85))
                .overlay(alignment: .topTrailing) {
                    Image(systemName: "sparkles").font(.system(size: size * 0.5, weight: .bold)).foregroundColor(.accentGreen)
                        .offset(x: size * 0.3, y: -size * 0.3)
                        .scaleEffect(smart ? 1 : 0.01)
                        .rotationEffect(.degrees(smart ? 0 : -180))
                        .opacity(smart ? 1 : 0)
                        .animation(.spring(response: 0.4, dampingFraction: 0.45), value: smart)
                }
                .animation(.easeInOut(duration: 0.2), value: active)
            Circle().fill(active ? Color.accentGreen : .clear).frame(width: 4, height: 4)
        }
    }
}
