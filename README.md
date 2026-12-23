<div align="center">

<img src="docs/logo.png" width="96" alt="AgommMusic">

# AgommMusic

**Tu música. Sin anuncios. Sin pagar.**

Reproductor de música gratuito y de código abierto para **Android**, **Windows** e **iPhone**.

[![Descargar](https://img.shields.io/badge/Descargar-music.gomezcloud.es-1ed760?style=for-the-badge&logoColor=white)](https://music.gomezcloud.es)

[![Licencia GPLv3](https://img.shields.io/badge/licencia-GPLv3-1ed760?style=flat-square)](LICENSE)
![Android](https://img.shields.io/badge/Android-7%2B-3ddc84?style=flat-square&logo=android&logoColor=white)
![Windows](https://img.shields.io/badge/Windows-10%20%7C%2011-0078d4?style=flat-square&logoColor=white)
![iPhone](https://img.shields.io/badge/iPhone-iOS%2016%2B-555?style=flat-square&logo=apple&logoColor=white)
![Sin anuncios](https://img.shields.io/badge/anuncios-0-ff4d6d?style=flat-square)

<br>

<img src="docs/portada.png" alt="AgommMusic en el móvil" width="100%">

</div>

<br>

## ✨ Qué hace

<table>
<tr>
<td width="50%" valign="top">

🚫 **Sin anuncios, de verdad**<br>
<sub>Ni banners, ni cortes, ni límite de saltos. Gratis para siempre.</sub>

📱 **Con la pantalla apagada**<br>
<sub>Sigue sonando en segundo plano y desde la pantalla de bloqueo.</sub>

🎤 **Letras en directo**<br>
<sub>La letra avanza con la canción, línea a línea.</sub>

⬇️ **Descargas**<br>
<sub>Guarda tus canciones y escúchalas sin datos.</sub>

</td>
<td width="50%" valign="top">

🎧 **Mixes para ti**<br>
<sub>Mixes que cambian cada día, radios y tu resumen del año.</sub>

☁️ **Tu biblioteca en todas partes**<br>
<sub>Playlists, me gusta y artistas iguales en el móvil, el PC y el iPhone.</sub>

👯 **Con tus amigos**<br>
<sub>Jam: una cola entre todos con QR. Y playlists compartidas, colaborativas y Blend.</sub>

🔁 **Trae tus playlists de Spotify y YouTube Music**<br>
<sub>Entra con tu cuenta y elige cuáles, o pega el enlace.</sub>

</td>
</tr>
</table>

<div align="center">
<img src="docs/pantallas.png" alt="Biblioteca, reproductor e inicio" width="100%">
</div>

## 💻 También en el PC

Controla el PC desde el móvil y pasa la música de uno a otro.

<div align="center">
<img src="docs/pc.png" alt="AgommMusic para Windows" width="90%">
</div>

<sub>Los artistas y canciones de las imágenes son solo ejemplos.</sub>

## 📥 Descargar

<div align="center">

| | Plataforma | Requisitos | |
|:-:|---|---|:-:|
| 🤖 | **Android** | Android 7 o superior · Android Auto | [**APK**](https://music.gomezcloud.es/descargar/android) |
| 🪟 | **Windows** | Windows 10 y 11 (64 bits) | [**Instalador**](https://music.gomezcloud.es/descargar/windows) |
| 🍎 | **iPhone** | iOS 16 o superior · [cómo instalarla](https://music.gomezcloud.es/ayuda/iphone) | [**IPA**](https://music.gomezcloud.es/descargar/iphone) |

Siempre la última versión. Después, las apps se actualizan solas.

</div>

## 🛠️ Compilar

```
android/   →  App de Android      · Kotlin, Jetpack Compose, Media3
windows/   →  App de Windows      · Kotlin, Compose Multiplatform
ios/       →  App del iPhone      · Swift, SwiftUI
```

<details>
<summary><b>Android</b></summary>

Abre `android/` en Android Studio, o:

```bash
cd android && ./gradlew assembleDebug
```
</details>

<details>
<summary><b>Windows</b></summary>

```bash
cd windows
./gradlew run       # probarla
./gradlew bundle    # empaquetarla
```

El instalador se crea con `packaging/build-setup.ps1`.
</details>

<details>
<summary><b>iPhone</b></summary>

Genera el proyecto con [XcodeGen](https://github.com/yonaskolb/XcodeGen) y ábrelo en Xcode:

```bash
cd ios && xcodegen
```
</details>

> [!NOTE]
> `release.example.json` es la configuración de ejemplo del servidor. Con ella las apps funcionan, pero sin actualizaciones automáticas ni cuenta: esas dos cosas usan el servidor de la versión oficial.

## 📄 Licencia

AgommMusic es **software libre** con licencia [GNU GPL v3](LICENSE): puedes usarla, estudiarla, compartirla y mejorarla. Usa [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) y otras librerías de código abierto: la lista completa está en [Licencias](https://music.gomezcloud.es/ayuda/licencias).

> [!IMPORTANT]
> AgommMusic no aloja ni vende música: reproduce contenido ya publicado en servicios de terceros, al que tu dispositivo se conecta directamente. No está afiliada a YouTube, Google ni Spotify. Las descargas son solo para uso personal.

<div align="center">
<br>

**[🌐 Web](https://music.gomezcloud.es)** · **[🔒 Privacidad](https://music.gomezcloud.es/ayuda/privacidad)** · **[📜 Condiciones](https://music.gomezcloud.es/ayuda/condiciones)** · **[✉️ soporte@gomezcloud.es](mailto:soporte@gomezcloud.es)**

<sub>Hecho con ❤️ en España</sub>

</div>
