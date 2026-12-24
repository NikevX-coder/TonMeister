plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

// Consultas reales a los proveedores: solo con -Ptonmeister.live. Las pruebas normales no usan Internet.
tasks.test { if (providers.gradleProperty("tonmeister.live").isPresent) systemProperty("tonmeister.live", "true") else exclude("**/Live*") }

dependencies {
    api(project(":domain"))
    api(libs.okhttp)
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
