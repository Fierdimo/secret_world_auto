plugins {
    alias(libs.plugins.android.library)
}

// Android Auto: Secret World en la pantalla del coche, desde el móvil. Es una
// librería para poder meterla en la app de Secret World que ya está en Google
// Play; mientras tanto la lleva la app de desarrollo :phone.
android {
    namespace = "com.secretworld.auto.feature.car"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:platform"))
    // La pantalla del teléfono enseña y lanza la descarga de Gemma 4.
    api(project(":feature:voice"))
    implementation(libs.androidx.car.app)
    // El micrófono del coche (CarAudioRecord) en Android Auto.
    implementation(libs.androidx.car.app.projected)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.coil)
    implementation(libs.coil.network)
    implementation(libs.okhttp)
}
