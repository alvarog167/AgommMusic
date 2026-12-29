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

// El oído del asistente (packaging/Oido.cs), con el compilador que trae Windows. Sin él, la app sale sin asistente
val voz by tasks.registering(Exec::class) {
    val net = "C:/Windows/Microsoft.NET/Framework64/v4.0.30319"
    val out = layout.buildDirectory.file("voz/voz/AgommMusicVoz.exe").get().asFile
    onlyIf { file("$net/csc.exe").exists() }
    val code = listOf("Oido", "Eco", "Micro", "Nombre").map { file("packaging/$it.cs") }; val nets = listOf("huellas", "mundo", "red-es", "red-en").map { file("packaging/voz/$it.bin") }
    inputs.files(code, nets, "packaging/logo.ico"); outputs.file(out)
    doFirst { out.parentFile.mkdirs() }
    commandLine("$net/csc.exe", "/nologo", "/target:winexe", "/platform:anycpu", "/optimize+", "/unsafe", "/codepage:65001", "/win32icon:" + file("packaging/logo.ico").path, "/out:" + out.path, "/lib:$net/WPF", "/r:System.Speech.dll", *nets.map { "/resource:${it.path},${it.name}" }.toTypedArray(), *code.map { it.path }.toTypedArray())
}

// Versión y dirección de las actualizaciones (sin claves privadas)
tasks.named<ProcessResources>("processResources") {
    dependsOn(voz)
    from(layout.buildDirectory.dir("voz"))
    // En el código público no está public.json: se usa release.example.json (sin actualizaciones)
    // Una versión de prueba (AgommRelease/release.js) lleva su propio número
    val trial = providers.gradleProperty("agommPrueba").orNull?.toInt() ?: 0
    val code = providers.gradleProperty("agommCode").orNull; val label = providers.gradleProperty("agommName").orNull
    inputs.property("prueba", "$trial $code $label")
    from(listOf("../AgommRelease/public.json", "../release.example.json").first { file(it).exists() }) {
        rename { "release.json" }
        if (trial > 0) filter { l -> l.replace(Regex("\"code\": *\\d+"), "\"beta\": $trial, \"code\": $code").replace(Regex("\"name\": *\"[^\"]*\""), "\"name\": \"$label\"") }
    }
}
