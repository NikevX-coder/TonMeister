package com.tonmeister.domain.appearance

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow

/** Colores que elige el usuario, en ARGB opaco. El resto de tonos se deduce de ellos en [Palette]. */
data class AppTheme(
    val id: String, val name: String,
    val background: Int, val panel: Int, val accent: Int, val secondary: Int, val detail: Int,
) {
    val custom get() = id.startsWith(CUSTOM)
    companion object { const val CUSTOM = "propio-" }
}

/** Lo que se ve detrás de todo. */
enum class Backdrop { SOLID, GRADIENT, COVER }

data class Appearance(
    val selected: String = Themes.default.id,
    val custom: List<AppTheme> = emptyList(),
    val backdrop: Backdrop = Backdrop.SOLID,
    /** De 0, opaco, a [MAX_TRANSPARENCY]. */
    val transparency: Float = 0f,
    /** Halo de la portada y resplandor de la letra. */
    val glow: Boolean = true,
) {
    val theme get() = (custom + Themes.all).find { it.id == selected } ?: Themes.default

    /** Guarda [theme] y lo elige. */
    fun with(theme: AppTheme) = copy(custom = if (custom.any { it.id == theme.id }) custom.map { if (it.id == theme.id) theme else it } else (custom + theme).take(MAX_CUSTOM), selected = theme.id)
    fun without(id: String) = copy(custom = custom.filter { it.id != id }, selected = if (selected == id) Themes.default.id else selected)

    companion object {
        /** Más allá, el texto de los paneles se confundiría con lo de detrás. */
        const val MAX_TRANSPARENCY = 0.7f
        const val MAX_CUSTOM = 20
        const val MAX_NAME = 30
    }
}

interface AppearanceRepository {
    val appearance: Flow<Appearance>
    suspend fun update(change: (Appearance) -> Appearance)
}

object Themes {
    private fun theme(id: String, name: String, background: Long, panel: Long, accent: Long, secondary: Long, detail: Long) =
        AppTheme(id, name, background.toInt(), panel.toInt(), accent.toInt(), secondary.toInt(), detail.toInt())

    val default = theme("obsidiana", "Obsidiana", 0xFF0B0E13, 0xFF171E29, 0xFF35C8F4, 0xFF8B7CFF, 0xFFC6A56A)
    val all = listOf(
        default,
        theme("negro", "Negro puro", 0xFF000000, 0xFF111317, 0xFFE6EBF2, 0xFF7E8CA3, 0xFFC6A56A),
        theme("aurora", "Aurora", 0xFF07130F, 0xFF10241E, 0xFF3FE0A5, 0xFF7A8CFF, 0xFFD8C98A),
        theme("brasa", "Brasa", 0xFF140C0A, 0xFF261714, 0xFFFF8A5C, 0xFFFF5D8F, 0xFFE8C27A),
        theme("vinilo", "Vinilo", 0xFF130B12, 0xFF251622, 0xFFE58FB8, 0xFF9D7BEA, 0xFFE3C9A0),
        theme("oceano", "Océano", 0xFF071220, 0xFF0F2138, 0xFF5AA9FF, 0xFF3FE0D0, 0xFFD9C08C),
        theme("titanio", "Titanio claro", 0xFFEEF1F5, 0xFFFFFFFF, 0xFF00718F, 0xFF6A56D9, 0xFF7A5B1E),
    )
}

/** Todos los tonos de la interfaz, en ARGB. Los que llevan texto cumplen el contraste mínimo aunque el tema no lo prevea. */
data class Palette(
    val background: Int, val bar: Int, val panel: Int, val panelHigh: Int, val outline: Int, val muted: Int, val soft: Int, val text: Int,
    val accent: Int, val onAccent: Int, val secondary: Int, val detail: Int, val alert: Int, val light: Boolean,
) {
    companion object {
        private const val INK = 0xFF10151D.toInt()
        private const val PAPER = 0xFFF5F8FB.toInt()
        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()

        /** El tema original, fijado a mano. */
        val default = Themes.default.run {
            Palette(
                background, 0xFF10151D.toInt(), panel, 0xFF242E3D.toInt(), 0xFF66758A.toInt(), 0xFF9AA8BA.toInt(), 0xFFDCE4ED.toInt(), PAPER,
                accent, background, secondary, detail, 0xFFFF7D73.toInt(), light = false,
            )
        }

        fun of(t: AppTheme): Palette {
            if (t.copy(id = Themes.default.id, name = Themes.default.name) == Themes.default) return default
            val text = if (contrast(PAPER, t.background) >= contrast(INK, t.background)) PAPER else INK
            // Sobre un gris medio no se lee bien ni el blanco ni el negro: se oscurece o aclara lo justo.
            var background = t.background
            repeat(20) { if (contrast(text, background) < 8) background = mix(background, if (text == PAPER) BLACK else WHITE, 0.15f) }
            // El panel lleva el mismo texto que el fondo: si no lo admite, se acerca a él.
            var panel = t.panel
            repeat(20) { if (contrast(text, panel) < 7) panel = mix(panel, background, 0.2f) }
            var high = add(panel, panel, background, 1.1f)
            if (contrast(high, panel) < 1.12 || contrast(text, high) < 6) high = mix(panel, text, 0.09f)
            val bar = mix(background, panel, 0.45f)
            val grounds = listOf(background, bar, panel, high)
            fun readable(color: Int, minimum: Double): Int {
                var c = color
                repeat(20) { if (grounds.any { contrast(c, it) < minimum }) c = mix(c, text, 0.12f) }
                return c
            }
            val accent = readable(t.accent, 4.5)
            return Palette(
                background, bar, panel, high, outline = mix(panel, text, 0.4f), muted = readable(mix(panel, text, 0.6f), 4.5),
                soft = mix(text, panel, 0.12f), text = text, accent = accent, onAccent = if (contrast(PAPER, accent) >= contrast(INK, accent)) PAPER else INK,
                secondary = readable(t.secondary, 3.0), detail = readable(t.detail, 4.5),
                alert = readable(if (text == PAPER) 0xFFFF7D73.toInt() else 0xFFB3261E.toInt(), 4.5), light = text == INK,
            )
        }

        fun mix(a: Int, b: Int, amount: Float) = channels { (a.at(it) + (b.at(it) - a.at(it)) * amount).roundToInt() }
        private fun add(c: Int, a: Int, b: Int, amount: Float) = channels { (c.at(it) + (a.at(it) - b.at(it)) * amount).roundToInt() }
        private inline fun channels(value: (Int) -> Int) = listOf(16, 8, 0).fold(0xFF shl 24) { c, shift -> c or (value(shift).coerceIn(0, 255) shl shift) }
        private fun Int.at(shift: Int) = this ushr shift and 0xFF

        /** Contraste WCAG, de 1 a 21. */
        fun contrast(a: Int, b: Int): Double {
            val x = luminance(a)
            val y = luminance(b)
            return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
        }

        private fun luminance(c: Int): Double {
            fun linear(shift: Int) = (c.at(shift) / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
        }
    }
}
