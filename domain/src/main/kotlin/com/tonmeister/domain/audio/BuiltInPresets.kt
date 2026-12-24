package com.tonmeister.domain.audio

import com.tonmeister.domain.audio.AudioSettings.Companion.GRAPHIC_FREQUENCIES

/** Perfiles de fábrica. Compensan con preamplificación su mayor realce para no depender del limitador. */
object BuiltInPresets {
    private fun preset(id: Long, name: String, preamp: Double, vararg gains: Double): AudioProfile {
        require(gains.size == GRAPHIC_FREQUENCIES.size)
        return AudioProfile(id, name, true, AudioSettings(preampDb = preamp, graphicGainsDb = gains.toList()))
    }

    val FLAT = preset(-1, "Neutro", 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)

    val all = listOf(
        FLAT,
        preset(-2, "Cálido", -4.0, 2.0, 2.5, 2.5, 1.5, 0.5, 0.0, -0.5, -1.0, -1.5, -2.0),
        preset(-3, "Graves", -7.0, 5.0, 5.0, 3.5, 1.5, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
        preset(-4, "Voz", -4.0, -3.0, -2.0, -1.0, 0.0, 1.0, 2.5, 3.0, 2.0, 0.5, 0.0),
        preset(-5, "Clásica", -3.0, 1.0, 1.0, 0.5, 0.0, 0.0, 0.0, -0.5, 0.5, 1.5, 2.0),
        preset(-6, "Rock", -5.0, 3.5, 3.0, 1.5, 0.0, -1.0, -0.5, 1.0, 2.5, 3.0, 3.0),
        preset(-7, "Aire", -4.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 1.5, 3.0, 3.5),
        preset(-8, "Volumen bajo", -8.0, 6.0, 5.0, 3.0, 1.0, 0.0, 0.0, 0.0, 1.0, 2.5, 3.5),
    )
}
