import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// keystore.properties no se versiona. Sin ese archivo el APK Release se genera sin firmar.
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use(::load) }

// El Client ID propio va en secrets.properties, que Git ignora; -P o gradle.properties tienen prioridad.
val spotifyClientId = providers.gradleProperty("tonmeister.spotify.clientId").getOrElse("").trim().ifEmpty {
    val secrets = providers.fileContents(rootProject.layout.projectDirectory.file("secrets.properties")).asText.orNull.orEmpty()
    Properties().apply { load(secrets.reader()) }.getProperty("tonmeister.spotify.clientId", "").trim()
}

android {
    namespace = "com.tonmeister.player"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tonmeister.player"
        minSdk = 35
        targetSdk = 36
        versionCode = 6
        versionName = "0.6.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField(
            "String",
            "CONTACT",
            "\"${providers.gradleProperty("tonmeister.contact").getOrElse("")}\"",
        )
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"${spotifyClientId}\"")
        buildConfigField("String", "REPOSITORY", "\"${providers.gradleProperty("tonmeister.repository").get()}\"")
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Audios sintéticos y utilidades comunes a las pruebas en dispositivo.
    sourceSets.getByName("androidTest") {
        assets.directories += rootProject.file("testing/assets").path
        kotlin.directories += rootProject.file("testing/java").path
        // El mismo equipo DLNA simulado que usa :dlna.
        kotlin.directories += rootProject.file("testing/dlna").path
    }

    lint { checkDependencies = true }

    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":integrations"))
    implementation(project(":playback"))
    implementation(project(":spotify"))
    implementation(libs.androidx.work)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    debugImplementation(libs.compose.tooling)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.espresso)
}
