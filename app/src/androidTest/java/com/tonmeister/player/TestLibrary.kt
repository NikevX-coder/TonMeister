package com.tonmeister.player

import androidx.test.platform.app.InstrumentationRegistry
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.PlaybackState
import com.tonmeister.testing.TestMedia
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Biblioteca sintética compartida por las pruebas de la aplicación. */
object TestLibrary {
    val app: TestAccess by lazy {
        EntryPointAccessors.fromApplication(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext, TestAccess::class.java)
    }
    private val files = listOf(
        "mp3.mp3", "flac_16_44.flac", "flac_24_192.flac", "aac.m4a", "alac.m4a", "vorbis.ogg", "wav_16_44.wav", "largo.mp3", "corrupto.flac",
    )
    private var tracks: Map<String, Track>? = null

    fun load(): Map<String, Track> = tracks ?: runBlocking {
        TestMedia.grantAudioPermission()
        TestMedia.clear()
        files.forEach(TestMedia::insert)
        app.scanner().scan(false)
        // Una ejecución interrumpida puede dejar títulos corregidos: se vuelve siempre a los originales.
        app.library().tracksByFolder(TestMedia.FOLDER).first().forEach { app.metadata().revert(it.id) }
        app.library().tracksByFolder(TestMedia.FOLDER).first().associateBy { it.title }
    }.also { tracks = it }

    fun await(what: String, timeoutMs: Long = 15_000, condition: (PlaybackState) -> Boolean): PlaybackState = runBlocking {
        try {
            withTimeout(timeoutMs) { app.player().state.first(condition) }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("No ocurrió: $what. Estado: ${app.player().state.value}")
        }
    }
}
