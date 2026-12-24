package com.tonmeister.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.navigation.NavBackStackEntry

const val PLAYER = "player"

private typealias Scope = AnimatedContentTransitionScope<NavBackStackEntry>

private const val DURATION = 340
private val easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private fun <T> move(): FiniteAnimationSpec<T> = tween(DURATION, easing = easing)

/**
 * Transiciones según la relación entre pantallas. Respetan «Quitar animaciones» de Android.
 * - Entre secciones: se desplazan hacia el lado que ocupan en la barra.
 * - Al abrir un detalle: entra desde la derecha; al volver, sale por ella.
 * - El reproductor sube desde la barra y baja al cerrarse.
 */
object Motion {
    private fun Scope.from() = initialState.destination.route
    private fun Scope.to() = targetState.destination.route

    /** 1 si la pantalla nueva está más a la derecha; -1 si está a la izquierda. */
    private fun Scope.direction(pop: Boolean): Int {
        val a = TopDestination.entries.indexOfFirst { it.route == from() }
        val b = TopDestination.entries.indexOfFirst { it.route == to() }
        return if (a >= 0 && b >= 0) (if (b >= a) 1 else -1) else if (pop) -1 else 1
    }

    fun enter(scope: Scope, pop: Boolean): EnterTransition = with(scope) {
        when {
            to() == PLAYER && !pop -> slideInVertically(move()) { it } + fadeIn(tween(DURATION / 2))
            from() == PLAYER && pop -> fadeIn(move()) + scaleIn(move(), 0.96f)
            else -> direction(pop).let { d -> slideInHorizontally(move()) { it / 5 * d } + fadeIn(tween(DURATION - 80, 80)) }
        }
    }

    fun exit(scope: Scope, pop: Boolean): ExitTransition = with(scope) {
        when {
            from() == PLAYER && pop -> slideOutVertically(move()) { it } + fadeOut(tween(DURATION))
            to() == PLAYER && !pop -> fadeOut(move()) + scaleOut(move(), 0.96f)
            else -> direction(pop).let { d -> slideOutHorizontally(move()) { -it / 5 * d } + fadeOut(tween(120)) }
        }
    }
}
