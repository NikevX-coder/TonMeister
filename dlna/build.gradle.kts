plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    // Equipo simulado, común a estas pruebas y a las de :playback en dispositivo.
    sourceSets.named("test") { kotlin.srcDir(rootProject.file("testing/dlna")) }
}

dependencies {
    testImplementation(libs.junit)
}
