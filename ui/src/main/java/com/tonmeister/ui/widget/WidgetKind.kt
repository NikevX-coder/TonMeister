package com.tonmeister.ui.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.SizeF
import com.tonmeister.ui.R
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlin.math.min

/** Los widgets disponibles. [size] es la medida de partida, en dp, si el lanzador no informa la suya. */
enum class WidgetKind(internal val provider: Class<out WidgetProvider>, val label: Int, val description: Int, val preview: Int, internal val layout: Int, internal val size: SizeF) {
    BRUSH(BrushWidget::class.java, R.string.widget_brush, R.string.widget_brush_desc, R.drawable.widget_preview_brush, R.layout.widget_brush, SizeF(320f, 150f)),
    SPLASH(SplashWidget::class.java, R.string.widget_splash, R.string.widget_splash_desc, R.drawable.widget_preview_splash, R.layout.widget_splash, SizeF(160f, 160f)),
    DRIP(DripWidget::class.java, R.string.widget_drip, R.string.widget_drip_desc, R.drawable.widget_preview_drip, R.layout.widget_drip, SizeF(320f, 320f)),
    DISC(DiscWidget::class.java, R.string.widget_disc, R.string.widget_disc_desc, R.drawable.widget_preview_disc, R.layout.widget_disc, SizeF(160f, 160f)),
    ORBIT(OrbitWidget::class.java, R.string.widget_orbit, R.string.widget_orbit_desc, R.drawable.widget_preview_orbit, R.layout.widget_orbit, SizeF(250f, 250f)),
    CAPSULE(CapsuleWidget::class.java, R.string.widget_capsule, R.string.widget_capsule_desc, R.drawable.widget_preview_capsule, R.layout.widget_capsule, SizeF(320f, 76f));

    /** Parte de [cell] que ocupa el dibujo: los círculos no se estiran. */
    internal fun stage(cell: SizeF) = when (this) {
        DISC, ORBIT -> min(cell.width, cell.height).let { SizeF(it, it) }
        SPLASH -> SizeF(min(cell.width, cell.height * 1.25f), min(cell.height, cell.width * 1.25f))
        CAPSULE -> SizeF(cell.width, min(cell.height, 88f))
        BRUSH -> SizeF(cell.width, min(cell.height, 210f))
        DRIP -> cell
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WidgetAccess { fun widgets(): Widgets }

abstract class WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = run(context) { refresh(this@WidgetProvider.javaClass) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = run(context) { refresh(this@WidgetProvider.javaClass) }
    override fun onDisabled(context: Context) = run(context) { stopIfUnused() }

    override fun onReceive(context: Context, intent: Intent) {
        val action = WidgetAction.entries.find { it.id == intent.action } ?: return super.onReceive(context, intent)
        run(context) { perform(action) }
    }

    /** Mantiene vivo el proceso hasta terminar: pudo arrancar solo para esto. */
    private fun run(context: Context, block: suspend Widgets.() -> Unit) {
        val pending = goAsync()
        EntryPointAccessors.fromApplication(context.applicationContext, WidgetAccess::class.java).widgets().launch {
            try { block() } finally { pending?.finish() }
        }
    }
}

internal enum class WidgetAction { TOGGLE, NEXT, PREVIOUS;
    val id = "com.tonmeister.widget.$name"
}

// Android identifica cada widget por su clase.
class BrushWidget : WidgetProvider()
class SplashWidget : WidgetProvider()
class DripWidget : WidgetProvider()
class DiscWidget : WidgetProvider()
class OrbitWidget : WidgetProvider()
class CapsuleWidget : WidgetProvider()
