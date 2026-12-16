plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// La app de desarrollo de Android Auto: un móvil con :feature:car. En el
// producto, :feature:car irá dentro de la app de Secret World de Google Play;
// esta existe para probarla sin tocar aquella.
android {
    namespace = "com.secretworld.auto.phone"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.secretworld.auto.android"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.compileSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0-androidauto"
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Se instala a mano para probar, como la demo: firmada con la de depuración.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // Lo que no se usa: el motor de Gemma 3 (MediaPipe) —en el coche entiende
    // Gemma 4, con LiteRT-LM— y las API de sherpa en C y C++.
    packaging {
        jniLibs.excludes += listOf(
            "**/libllm_inference_engine_jni.so",
            "**/libsherpa-onnx-c-api.so",
            "**/libsherpa-onnx-cxx-api.so",
        )
    }
}

// Los modelos de escucha sin manos («Sícret, …»), dentro del APK como en la
// demo: los mismos ficheros, que trae tools/fetch-demo-assets.sh. Sin ellos, la
// app escucha solo al tocar el micrófono, con el reconocedor del sistema.
// Inglés y español; el italiano necesita además asr-nemo-eu (otros 100 MB).
val voiceAssets = layout.buildDirectory.dir("generated/voiceAssets")
val syncVoiceAssets by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/demo/assets/models")) {
        include("kws-en.zip", "vad.zip", "asr-nemo-multi.zip", "denoiser-gtcrn.zip")
    }
    into(voiceAssets.map { it.dir("models") })
}
android.sourceSets["main"].assets.srcDir(voiceAssets.get().asFile)
tasks.named("preBuild") { dependsOn(syncVoiceAssets) }

dependencies {
    implementation(project(":feature:car"))
    // Los itinerarios guardados: los mismos que en el coche.
    implementation(project(":core:data"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // La descarga de Gemma 4 sigue con la app cerrada y espera al wifi.
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.core.ktx)
    // Arrastrar las paradas para cambiarlas de orden.
    implementation(libs.reorderable)
    // El mapa de lo que hay cerca: OpenStreetMap, como en el coche.
    implementation(libs.maplibre)
}
