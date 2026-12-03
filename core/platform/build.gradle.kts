plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.secretworld.auto.core.platform"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    // Las API del coche de Android Automotive (CarVehicleSource). Las da el
    // sistema: en un móvil no existen y la app sigue con el GPS.
    useLibrary("android.car")
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.kotlinx.coroutines.core)
}
