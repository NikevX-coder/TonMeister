plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.tonmeister.playback"
    compileSdk = 36
    defaultConfig {
        minSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Audios sintéticos y utilidades comunes a las pruebas en dispositivo.
    sourceSets.getByName("androidTest") {
        assets.directories += rootProject.file("testing/assets").path
        kotlin.directories += rootProject.file("testing/java").path
    }
    // AudioProcessor, DefaultAudioSink y AnalyticsListener están marcados como UnstableApi en Media3:
    // su firma puede cambiar entre versiones. Se usan solo en este módulo y con la versión fijada.
    lint { disable += "UnsafeOptInUsageError" }
}

dependencies {
    api(project(":domain"))
    implementation(project(":dsp"))
    implementation(project(":dlna"))
    implementation(libs.androidx.core)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.guava)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
