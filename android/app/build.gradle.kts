plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Dirección y clave pública de las actualizaciones (sin claves privadas)
val rel = groovy.json.JsonSlurper().parseText(providers.fileContents(rootProject.layout.projectDirectory.file((findProperty("agommRelease") as String?) ?: listOf("../AgommRelease/public.json", "../release.example.json").first { rootProject.file(it).exists() })).asText.get()) as Map<*, *>

android {
    namespace = "com.example.mussicbrave"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.mussicbrave"
        minSdk = 24
        targetSdk = 37
        versionCode = (findProperty("agommCode") as String?)?.toInt() ?: (rel["code"] as Number).toInt()
        versionName = (findProperty("agommName") as String?) ?: rel["name"] as String
        buildConfigField("String", "REL_URL", "\"${rel["url"]}\"")
        buildConfigField("String", "REL_PATH", "\"${rel["path"]}\"")
        buildConfigField("String", "REL_KEY", "\"${rel["key"]}\"")
        buildConfigField("String", "REL_PUB", "\"${rel["pub"]}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // Misma firma que las versiones anteriores: se actualiza encima sin perder tu biblioteca
            signingConfig = signingConfigs.getByName("debug")
            // R8: optimiza Compose/Kotlin (la interfaz va más fluida y la app pesa mucho menos).
            // El resto (NewPipe, Coil, OkHttp, la app) se deja tal cual: ver proguard-rules.pro
            isMinifyEnabled = true
            // Los móviles son todos ARM: sin las otras versiones la app pesa menos
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    // La pieza que reconoce el nombre del asistente, comprimida: 3 MB menos que descargar en cada actualización
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.coil.compose)
    implementation(libs.androidx.media)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.hls) // la radio que se emite a trozos
    implementation(libs.newpipe.extractor)
    implementation(libs.okhttp)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // Reordenar listas arrastrando (playlists y cola)
    implementation("sh.calvin.reorderable:reorderable:2.4.3")
    // Reconocer el nombre del asistente en el propio móvil
    implementation("com.google.ai.edge.litert:litert:1.0.1")
    // Escáner de QR incluido en la app (no depende de Play Services) para vincular con el PC
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303") // el de Android no funciona fuera del móvil
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}