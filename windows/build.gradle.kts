plugins {
    kotlin("jvm") version "2.2.10"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
    id("org.jetbrains.compose") version "1.9.3"
}

group = "com.agomm.music"
version = "1.0.0"

val fx = "21.0.5"
dependencies {
    implementation(compose.desktop.windows_x64)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.5")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    implementation("net.java.dev.jna:jna-platform:5.14.0")
    implementation("sh.calvin.reorderable:reorderable:2.4.3")
    // Barra de título propia (JetBrains Runtime)
    implementation("org.jetbrains.runtime:jbr-api:1.5.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    // Reproductor de audio (AAC / M4A)
    implementation("org.openjfx:javafx-base:$fx:win")
    implementation("org.openjfx:javafx-graphics:$fx:win")
    implementation("org.openjfx:javafx-media:$fx:win")
    // Modo vídeo: el videoclip se dibuja con JavaFX dentro de la ventana
    implementation("org.openjfx:javafx-swing:$fx:win")
    // Los vídeos de YouTube vienen en MP4 fragmentado (JavaFX no lo abre): se pasa a MP4 normal
    implementation("org.mp4parser:isoparser:1.9.56")
    implementation("org.mp4parser:muxer:1.9.56")
}

kotlin { jvmToolchain { languageVersion.set(JavaLanguageVersion.of(25)) } ; compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) } }
java { targetCompatibility = JavaVersion.VERSION_21; sourceCompatibility = JavaVersion.VERSION_21 }

compose.desktop {
    application {
        mainClass = "com.agomm.music.MainKt"
    }
}

tasks.register<Copy>("bundle") {
    dependsOn("jar")
    from(configurations.runtimeClasspath)
    from(tasks.named("jar"))
    into(layout.buildDirectory.dir("bundle/lib"))
}

// Versión y dirección de las actualizaciones (sin claves privadas)
tasks.named<ProcessResources>("processResources") {
    // En el código público no está public.json: se usa release.example.json (sin actualizaciones)
    from(listOf("../AgommRelease/public.json", "../release.example.json").first { file(it).exists() }) { rename { "release.json" } }
}
