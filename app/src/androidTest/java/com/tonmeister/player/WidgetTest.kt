package com.tonmeister.player

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tonmeister.domain.appearance.Appearance
import com.tonmeister.domain.appearance.Palette
import com.tonmeister.domain.appearance.Themes
import com.tonmeister.player.TestLibrary.await
import com.tonmeister.ui.R
import com.tonmeister.ui.widget.WidgetContent
import com.tonmeister.ui.widget.WidgetKind
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Los widgets tal como los recibe una pantalla de inicio: enlazados por Android y pulsados de verdad. */
@RunWith(AndroidJUnit4::class)
class WidgetTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = TestLibrary.app
    private val player = app.player()
    private val tracks = TestLibrary.load()
    private val manager = AppWidgetManager.getInstance(context)
    private lateinit var host: AppWidgetHost

    @Before fun reset() {
        player.clearQueue()
        await("vacío") { it.connected && it.queue.isEmpty() }
        instrumentation.runOnMainSync { host = AppWidgetHost(context, 4711).apply { startListening() } }
    }

    @After fun clean() {
        player.clearQueue()
        instrumentation.runOnMainSync { host.stopListening(); host.deleteHost() }
        runBlocking { app.appearance().update { Appearance() } }
    }

    private fun <T> main(block: () -> T): T {
        var r: Result<T>? = null
        instrumentation.runOnMainSync { r = runCatching(block) }
        return r!!.getOrThrow()
    }

    private fun place(kind: WidgetKind, size: SizeF): AppWidgetHostView {
        val id = host.allocateAppWidgetId()
        val info = manager.installedProviders.single { it.loadLabel(context.packageManager) == context.getString(kind.label) && it.provider.packageName == context.packageName }
        val options = Bundle().apply { putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(size)) }
        instrumentation.uiAutomation.adoptShellPermissionIdentity("android.permission.BIND_APPWIDGET")
        try {
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, ComponentName(context, info.provider.className), options))
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
        return main { host.createView(context, id, info) }
    }

    private fun eventually(what: String, condition: () -> Boolean) {
        repeat(100) { if (main(condition)) return; Thread.sleep(100) }
        throw AssertionError("No ocurrió: $what")
    }

    private fun View.title() = findViewById<TextView>(R.id.widget_title)?.text?.toString()
    private fun View.press(id: Int) = main { findViewById<View>(id).performClick() }

    @Test fun los_seis_se_enlazan_y_siguen_a_la_musica() {
        val start = SystemClock.elapsedRealtime()
        val views = WidgetKind.entries.associateWith { place(it, SizeF(300f, 300f)) }
        views.forEach { (k, v) -> eventually("$k vacío") { v.findViewById<View>(R.id.widget_stage) != null } }
        // Uno tras otro bloquearían los demás avisos de Android a la aplicación.
        assertTrue("Los seis no deben hacer cola", SystemClock.elapsedRealtime() - start < 10_000)
        player.play(listOf("Tono largo", "Tono MP3").map(tracks::getValue))
        await("suena") { it.isPlaying }
        views.filterKeys { it != WidgetKind.DISC }.forEach { (k, v) -> eventually("$k con título") { v.title() == "Tono largo" } }
        views.forEach { (k, v) -> eventually("$k ofrece pausar") { v.findViewById<View>(R.id.widget_play).contentDescription == context.getString(R.string.pause) } }
    }

    @Test fun los_botones_mandan_en_el_reproductor() {
        val v = place(WidgetKind.BRUSH, SizeF(320f, 160f))
        player.play(listOf("Tono largo", "Tono MP3").map(tracks::getValue))
        await("suena") { it.isPlaying }
        eventually("título") { v.title() == "Tono largo" }
        v.press(R.id.widget_play); await("pausa") { !it.isPlaying }
        eventually("ofrece reproducir") { v.findViewById<View>(R.id.widget_play).contentDescription == context.getString(R.string.play) }
        v.press(R.id.widget_play); await("reanuda") { it.isPlaying }
        v.press(R.id.widget_next); await("siguiente") { it.index == 1 }
        eventually("título nuevo") { v.title() == "Tono MP3" }
        v.press(R.id.widget_previous); await("anterior") { it.index == 0 }
    }

    @Test fun usa_los_colores_del_tema() {
        val v = place(WidgetKind.CAPSULE, SizeF(320f, 76f))
        for (theme in listOf(Themes.all.last(), Themes.default)) {
            runBlocking { app.appearance().update { it.copy(selected = theme.id) } }
            eventually(theme.name) { v.findViewById<TextView>(R.id.widget_title)?.currentTextColor == Palette.of(theme).text }
        }
    }

    /** Ningún botón ni texto se sale o se corta, de la medida mínima a la máxima. Deja imágenes en la caché para revisarlas. */
    @Test fun el_contenido_cabe_en_cualquier_tamano() {
        val sizes = mapOf(
            WidgetKind.BRUSH to listOf(SizeF(320f, 150f), SizeF(250f, 100f), SizeF(400f, 230f)),
            WidgetKind.SPLASH to listOf(SizeF(160f, 160f), SizeF(110f, 110f), SizeF(180f, 220f)),
            WidgetKind.DRIP to listOf(SizeF(320f, 320f), SizeF(200f, 200f), SizeF(400f, 460f)),
            WidgetKind.DISC to listOf(SizeF(160f, 160f), SizeF(90f, 90f), SizeF(300f, 200f)),
            WidgetKind.ORBIT to listOf(SizeF(250f, 250f), SizeF(170f, 170f), SizeF(320f, 340f)),
            WidgetKind.CAPSULE to listOf(SizeF(320f, 76f), SizeF(200f, 48f), SizeF(400f, 120f)),
        )
        val density = context.resources.displayMetrics.density
        val dir = File(context.cacheDir, "widgets").apply { mkdirs() }
        val full = WidgetContent("Título de la canción", "Artista", tracks.values.firstNotNullOfOrNull { it.artworkPath }?.let { "file://$it" }, playing = true, hasNext = true, durationMs = 1)
        val cases = listOf("lleno" to full, "marca" to full.copy(artwork = null), "vacio" to WidgetContent())
        val problems = mutableListOf<String>()
        sizes.forEach { (kind, list) ->
            list.forEachIndexed { n, size ->
                cases.forEach { (name, content) ->
                    val palette = Palette.of(if (name == "vacio") Themes.all.last() else Themes.default)
                    val w = (size.width * density).toInt()
                    val h = (size.height * density).toInt()
                    main {
                        val v = app.widgets().views(kind, size, content, palette, 380).apply(context, null)
                        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                        v.layout(0, 0, w, h)
                        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        v.draw(Canvas(b))
                        File(dir, "${kind.name.lowercase()}_${n}_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        fun check(x: View) {
                            if (x.visibility != View.VISIBLE) return
                            if (x is ViewGroup) (0 until x.childCount).forEach { check(x.getChildAt(it)) }
                            else if (x is TextView || x is ImageView && x.isClickable) {
                                val r = Rect(0, 0, x.width, x.height)
                                (v as ViewGroup).offsetDescendantRectToMyCoords(x, r)
                                val visible = Rect(0, 0, x.width, x.height).also { x.getLocalVisibleRect(it) }
                                val cut = (x as? TextView)?.layout?.let { it.height > x.height } == true
                                val id = context.resources.getResourceEntryName(x.id)
                                if (r.left < 0 || r.top < 0 || r.right > w || r.bottom > h || cut || x.width == 0 || visible.isEmpty) problems += "$kind $size $id $r"
                                val parent = x.parent as View
                                if (x.left < 0 || x.top < 0 || x.right > parent.width || x.bottom > parent.height) problems += "$kind $size $id sale de su grupo"
                            }
                        }
                        check(v)
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), problems.distinct())
    }
}
