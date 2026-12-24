package com.tonmeister.domain.playback

/** Suma el tiempo realmente escuchado; un salto en la barra de progreso no cuenta como escucha. */
class ListenTracker(private val now: () -> Long) {
    data class Listen(val trackId: Long, val startedAt: Long, val listenedMs: Long)

    private var trackId: Long? = null
    private var startedAt = 0L
    private var accumulated = 0L
    private var resumedAt: Long? = null

    fun onPlayingChanged(playing: Boolean) {
        val t = now()
        resumedAt?.let { accumulated += t - it }
        resumedAt = if (playing) t else null
    }

    /** Cierra la pista anterior y devuelve su registro si se escuchó lo suficiente. */
    fun onTrack(newTrackId: Long?, previousDurationMs: Long): Listen? {
        val playing = resumedAt != null
        onPlayingChanged(playing)
        val done = trackId?.takeIf { accumulated >= threshold(previousDurationMs) }
            ?.let { Listen(it, startedAt, accumulated) }
        trackId = newTrackId
        startedAt = now()
        accumulated = 0
        return done
    }

    companion object {
        /** 30 s, o la mitad de la pista si dura menos de un minuto. */
        fun threshold(durationMs: Long): Long = if (durationMs in 1 until 60_000) durationMs / 2 else 30_000
    }
}
