pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // App Remote no está en Maven: se obtiene de las versiones oficiales de Spotify en GitHub, sin copiarlo al repositorio.
        exclusiveContent {
            forRepository {
                ivy {
                    url = uri("https://github.com/spotify/android-sdk/releases/download/")
                    patternLayout { artifact("v[revision]-appremote_v2.1.0-auth/spotify-app-remote-release-[revision].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.spotify.android", "app-remote") }
        }
    }
}

rootProject.name = "Tonmeister"

include(":app", ":ui", ":domain", ":dsp", ":integrations", ":data", ":playback", ":spotify", ":dlna")
