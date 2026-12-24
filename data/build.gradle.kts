plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.tonmeister.data"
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
}

room { schemaDirectory("$projectDir/schemas") }

dependencies {
    api(project(":domain"))
    implementation(project(":integrations"))
    implementation(libs.media3.inspector)
    implementation(libs.media3.extractor)
    implementation(libs.coroutines.guava)
    implementation(libs.androidx.core)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.work)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.coroutines.test)
}
