# AgommMusic

Reproductor de música gratuito y de código abierto para **Android**, **Windows** e **iPhone**. Sin anuncios, con la pantalla apagada, letras sincronizadas, descargas y tu biblioteca igual en todos tus dispositivos.

**Descargas:** https://music.gomezcloud.es

## Qué hay aquí

| Carpeta | App | Hecha con |
|---|---|---|
| `android/` | Android (y Android Auto) | Kotlin, Jetpack Compose, Media3 (ExoPlayer) |
| `windows/` | Windows | Kotlin, Compose Multiplatform |
| `ios/` | iPhone | Swift, SwiftUI |

## Compilar

- **Android:** abre `android/` en Android Studio, o ejecuta `./gradlew assembleDebug`.
- **Windows:** dentro de `windows/`, `./gradlew run` para probarla o `./gradlew bundle` para empaquetarla. El instalador se crea con `packaging/build-setup.ps1`.
- **iPhone:** genera el proyecto con [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`xcodegen` dentro de `ios/`) y ábrelo en Xcode.

`release.example.json` es la configuración de ejemplo del servidor. Con ella las apps funcionan, pero sin actualizaciones automáticas ni cuenta: esas dos cosas usan el servidor de la versión oficial.

## Licencia

AgommMusic es software libre con licencia [GNU GPL v3](LICENSE). Usa [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPLv3) y otras librerías de código abierto: la lista completa está en https://music.gomezcloud.es/ayuda/licencias.

## Aviso

AgommMusic no aloja ni vende música: reproduce contenido ya publicado en servicios de terceros, al que tu dispositivo se conecta directamente. No está afiliada a YouTube, Google ni Spotify. Las descargas son solo para uso personal.

Contacto: soporte@gomezcloud.es · [Privacidad](https://music.gomezcloud.es/ayuda/privacidad) · [Condiciones](https://music.gomezcloud.es/ayuda/condiciones)
