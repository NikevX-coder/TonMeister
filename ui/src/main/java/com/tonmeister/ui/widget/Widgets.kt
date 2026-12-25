package com.tonmeister.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.PowerManager
import android.util.LruCache
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import com.tonmeister.domain.appearance.AppearanceRepository
import com.tonmeister.domain.appearance.Palette
import com.tonmeister.domain.playback.PlaybackController
import com.tonmeister.domain.playback.PlaybackState
import com.tonmeister.ui.R
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Lo que muestra un widget. Sin [title] no hay nada en la cola. */
data class WidgetContent(
    val title: String? = null, val artist: String? = null, val artwork: String? = null,
    val playing: Boolean = false, val hasNext: Boolean = false, val durationMs: Long = 0,
)

/** Mantiene al día los widgets de la pantalla de inicio. Usa la misma sesión que la aplicación; sin widgets no hace nada. */
@Singleton
class Widgets @Inject constructor(
    @ApplicationContext private val context: Context,
    private val player: Lazy<PlaybackController>,
    private val appearance: AppearanceRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val manager by lazy { AppWidgetManager.getInstance(context) }
    private val drawing = Mutex()
    private var following: Job? = null
    /** Ya se sabe si el servicio tenía una cola guardada. */
    @Volatile private var restored = false
    /** Dibujar la pintura es lo más caro: solo se repite si cambia la portada, el tema o el tamaño. */
    private val art = LruCache<ArtKey, Bitmap>(8)

    private data class ArtKey(val kind: WidgetKind, val size: SizeF, val palette: Palette, val artwork: String?)

    internal fun launch(block: suspend Widgets.() -> Unit) = scope.launch { block() }

    fun start() { scope.launch { follow() } }

    private fun ids(kind: WidgetKind) = manager.getAppWidgetIds(ComponentName(context, kind.provider))

    @Synchronized private fun follow() {
        if (following?.isActive == true || WidgetKind.entries.all { ids(it).isEmpty() }) return
        following = scope.launch {
            val shown = player.get().state.filter { it.connected || it.current != null }.map { it.content() }.distinctUntilChanged()
            combine(shown, palettes()) { c, p -> c to p }.collectLatest { (content, palette) ->
                // Al arrancar, la última cola tarda un instante en restaurarse: no debe verse vacío mientras tanto.
                if (content.title == null) delay(EMPTY_AFTER_MS)
                draw(content, palette)
                while (content.playing) {
                    delay(PROGRESS_MS)
                    if (screenOn()) draw(content, palette)
                }
            }
        }
    }

    private fun palettes() = appearance.appearance.map { Palette.of(it.theme) }.distinctUntilChanged()
    private fun screenOn() = context.getSystemService(PowerManager::class.java).isInteractive
    private fun PlaybackState.content() = WidgetContent(current?.title, current?.artist, current?.artworkUri, isPlaying || isBuffering, hasNext, durationMs)

    /**
     * Espera a que el servicio arranque y restaure la cola guardada; vuelve vacío si no hay ninguna. Solo espera la primera vez:
     * quien llama retiene los demás avisos del sistema a la aplicación, incluidos los botones de los audífonos.
     */
    private suspend fun ready(): PlaybackState {
        val state = player.get().state
        if (!restored) withTimeoutOrNull(EMPTY_AFTER_MS * 2) { state.first { it.connected && it.current != null } }
        restored = true
        return state.value
    }

    internal suspend fun refresh(provider: Class<out WidgetProvider>) {
        follow()
        val state = ready()
        draw(state.content(), palettes().first(), WidgetKind.entries.filter { it.provider == provider })
    }

    @Synchronized internal fun stopIfUnused() {
        if (WidgetKind.entries.any { ids(it).isNotEmpty() }) return
        following?.cancel()
        art.evictAll()
    }

    internal suspend fun perform(action: WidgetAction) {
        follow()
        val before = ready()
        if (before.current == null) return
        val p = player.get()
        when (action) {
            WidgetAction.TOGGLE -> p.togglePlay()
            WidgetAction.NEXT -> p.next()
            WidgetAction.PREVIOUS -> p.previous()
        }
        // El proceso no debe suspenderse antes de que la orden surta efecto y se dibuje.
        withTimeoutOrNull(COMMAND_MS) { p.state.first { it.isPlaying != before.isPlaying || it.index != before.index } }
        draw(p.state.value.content(), palettes().first())
    }

    private suspend fun draw(content: WidgetContent, palette: Palette, kinds: List<WidgetKind> = WidgetKind.entries) = drawing.withLock {
        val progress = if (content.durationMs > 0) (player.get().positionMs.first() * STEPS / content.durationMs).toInt().coerceIn(0, STEPS) else 0
        kinds.forEach { kind ->
            ids(kind).forEach { id ->
                val sizes = sizes(kind, manager.getAppWidgetOptions(id))
                manager.updateAppWidget(id, RemoteViews(sizes.associateWith { views(kind, it, content, palette, progress) }))
            }
        }
    }

    @Suppress("DEPRECATION") // La alternativa tipada devuelve la misma lista.
    private fun sizes(kind: WidgetKind, options: Bundle): List<SizeF> =
        options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().filter { it.width > 0 && it.height > 0 }.distinct().take(MAX_SIZES).ifEmpty { listOf(kind.size) }

    /** El widget [kind] para una celda de [cell] dp. [progress] va de 0 a 1000. */
    fun views(kind: WidgetKind, cell: SizeF, content: WidgetContent, palette: Palette, progress: Int): RemoteViews {
        val stage = kind.stage(cell)
        val key = ArtKey(kind, stage, palette, content.artwork)
        val picture = art[key] ?: WidgetPainter(context, palette, content.artwork?.let(::decode)).paint(kind, stage).also { art.put(key, it) }
        val empty = content.title == null
        val title = content.title ?: context.getString(R.string.widget_empty_title)
        val artist = if (empty) context.getString(R.string.widget_empty) else content.artist.orEmpty()
        return RemoteViews(context.packageName, kind.layout).apply {
            setViewLayoutWidth(R.id.widget_stage, stage.width, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutHeight(R.id.widget_stage, stage.height, TypedValue.COMPLEX_UNIT_DIP)
            setImageViewBitmap(R.id.widget_art, picture)
            arrange(kind, stage)
            setTextViewText(R.id.widget_title, title)
            setTextViewText(R.id.widget_artist, artist)
            setTextColor(R.id.widget_title, palette.text)
            setTextColor(R.id.widget_artist, palette.muted)
            for (bar in listOf(R.id.widget_bar, R.id.widget_ring)) {
                setProgressBar(bar, STEPS, progress, false)
                setColorStateList(bar, "setProgressTintList", ColorStateList.valueOf(palette.accent))
                setColorStateList(bar, "setProgressBackgroundTintList", ColorStateList.valueOf(palette.outline))
            }
            setImageViewResource(R.id.widget_play, if (content.playing) R.drawable.widget_pause else R.drawable.widget_play)
            setContentDescription(R.id.widget_play, context.getString(if (content.playing) R.string.pause else R.string.play))
            setInt(R.id.widget_play, "setColorFilter", palette.onAccent)
            setColorStateList(R.id.widget_play, "setBackgroundTintList", ColorStateList.valueOf(palette.accent))
            for (b in listOf(R.id.widget_previous, R.id.widget_next)) setInt(b, "setColorFilter", palette.text)
            setInt(R.id.widget_previous, "setImageAlpha", if (empty) 90 else 255)
            setInt(R.id.widget_next, "setImageAlpha", if (content.hasNext) 255 else 90)
            setContentDescription(R.id.widget_stage, context.getString(R.string.widget_open, title))
            val open = open()
            setOnClickPendingIntent(R.id.widget_stage, open)
            // Sin nada en la cola, reproducir lleva a elegir música.
            setOnClickPendingIntent(R.id.widget_play, if (empty) open else command(kind, WidgetAction.TOGGLE))
            setOnClickPendingIntent(R.id.widget_next, command(kind, WidgetAction.NEXT))
            setOnClickPendingIntent(R.id.widget_previous, command(kind, WidgetAction.PREVIOUS))
        }
    }

    /** Coloca el contenido dentro de la forma dibujada por [WidgetPainter]. */
    private fun RemoteViews.arrange(kind: WidgetKind, s: SizeF) {
        fun padding(left: Float, top: Float, right: Float, bottom: Float) {
            val d = context.resources.displayMetrics.density
            setViewPadding(R.id.widget_content, (left * d).toInt(), (top * d).toInt(), (right * d).toInt(), (bottom * d).toInt())
        }
        fun visible(id: Int, on: Boolean) = setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
        val h = s.height
        when (kind) {
            WidgetKind.BRUSH -> {
                val edge = if (h < 116) 10f else 14f
                padding(WidgetPainter.brushCover(s.width, h).right + 10, edge, 40f, edge)
                visible(R.id.widget_previous, s.width >= 290)
                visible(R.id.widget_bar, h >= 136)
                visible(R.id.widget_artist, h >= 116)
            }
            WidgetKind.SPLASH -> padding(s.width * 0.17f, 0f, s.width * 0.17f, h * 0.13f)
            WidgetKind.DRIP -> {
                padding(24f, WidgetPainter.dripCover(s.width, h) + 4, 24f, WidgetPainter.DRIP_ROOM + 8)
                visible(R.id.widget_ring, false)
                visible(R.id.widget_artist, h >= 230)
                visible(R.id.widget_bar, h >= 250)
            }
            WidgetKind.ORBIT -> {
                val side = h * if (h < 200) 0.09f else 0.13f
                padding(side, h * (WidgetPainter.ORBIT_TOP + WidgetPainter.ORBIT_COVER) + 2, side, h * 0.08f)
                visible(R.id.widget_bar, false)
                visible(R.id.widget_artist, h >= 200)
            }
            WidgetKind.CAPSULE -> {
                setViewLayoutWidth(R.id.widget_ring, h - 8, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_ring, h - 8, TypedValue.COMPLEX_UNIT_DIP)
                padding(h + 4, 0f, h * 0.2f, 0f)
                visible(R.id.widget_previous, s.width >= 340)
                visible(R.id.widget_artist, h >= 52)
            }
            WidgetKind.DISC -> Unit
        }
    }

    private fun open() = PendingIntent.getActivity(
        context, 0, context.packageManager.getLaunchIntentForPackage(context.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun command(kind: WidgetKind, action: WidgetAction) = PendingIntent.getBroadcast(
        context, 0, Intent(context, kind.provider).setAction(action.id).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE,
    )

    /** Null si la portada ya no existe o no se puede leer: se usa la marca. */
    private fun decode(uri: String): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        fun read(o: BitmapFactory.Options) = context.contentResolver.openInputStream(uri.toUri())?.use { BitmapFactory.decodeStream(it, null, o) }
        read(bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= COVER_PIXELS) sample *= 2
        read(BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    private companion object {
        const val STEPS = 1000
        const val PROGRESS_MS = 10_000L
        const val EMPTY_AFTER_MS = 2_000L
        const val COMMAND_MS = 1_500L
        const val MAX_SIZES = 4
        const val COVER_PIXELS = 400
    }
}
