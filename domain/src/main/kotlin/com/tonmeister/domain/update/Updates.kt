package com.tonmeister.domain.update

import com.tonmeister.domain.metadata.Remote

data class AppRelease(val version: AppVersion, val notes: String, val pageUrl: String, val apkUrl: String, val sizeBytes: Long)

/** Versiones publicadas de la aplicación. Solo se consulta cuando el usuario lo pide. */
interface ReleaseSource {
    val repositoryUrl: String
    suspend fun releases(): Remote<List<AppRelease>>
}

/** Versión semántica: 0.2.0-beta es anterior a 0.2.0. */
data class AppVersion(val numbers: List<Int>, val pre: List<String>) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int {
        for (i in 0 until maxOf(numbers.size, other.numbers.size)) {
            val c = (numbers.getOrElse(i) { 0 }).compareTo(other.numbers.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        if (pre.isEmpty() || other.pre.isEmpty()) return other.pre.size.coerceAtMost(1) - pre.size.coerceAtMost(1)
        for ((a, b) in pre.zip(other.pre)) {
            val x = a.toIntOrNull()
            val y = b.toIntOrNull()
            val c = when {
                x != null && y != null -> x.compareTo(y)
                x != null -> -1
                y != null -> 1
                else -> a.compareTo(b)
            }
            if (c != 0) return c
        }
        return pre.size.compareTo(other.pre.size)
    }

    override fun toString() = numbers.joinToString(".") + if (pre.isEmpty()) "" else pre.joinToString(".", "-")

    companion object {
        private val pattern = Regex("^v?(\\d{1,6}(?:\\.\\d{1,6}){0,3})(?:-([0-9A-Za-z.-]+))?(?:\\+.*)?$")

        fun parse(text: String): AppVersion? = pattern.find(text.trim())?.let { m ->
            AppVersion(m.groupValues[1].split('.').map(String::toInt), m.groupValues[2].split('.').filter { it.isNotEmpty() })
        }
    }
}

/** La publicación más reciente si supera a la instalada. */
fun List<AppRelease>.newerThan(installed: AppVersion): AppRelease? = maxByOrNull { it.version }?.takeIf { it.version > installed }
