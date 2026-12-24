package com.tonmeister.domain.library

import java.text.Normalizer
import java.util.Locale

object TextNormalizer {
    private val marks = Regex("\\p{Mn}+")
    private val nonWord = Regex("[^\\p{L}\\p{N}]+")

    /** Clave de comparación: sin acentos, mayúsculas ni puntuación. Conserva alfabetos no latinos. */
    fun key(text: String): String {
        val base = marks.replace(Normalizer.normalize(text, Normalizer.Form.NFKD), "")
            .lowercase(Locale.ROOT).replace("&", " and ")
        // Nombres hechos solo de símbolos ("!!!", "+/-"): se conservan para no fusionarlos entre sí.
        return nonWord.replace(base, " ").trim().ifEmpty { base.trim() }
    }

    fun clean(text: String?): String? =
        text?.trim { it.isWhitespace() || it == '\u0000' }?.takeIf { it.isNotEmpty() && it != "<unknown>" }
}
