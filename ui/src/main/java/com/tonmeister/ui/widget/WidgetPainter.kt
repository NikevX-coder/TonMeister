package com.tonmeister.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.SizeF
import androidx.core.graphics.createBitmap
import com.tonmeister.domain.appearance.Palette
import com.tonmeister.ui.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Dibuja el fondo de cada widget: pintura o círculos, con los colores del tema y la portada recortada a su forma.
 * Todo se mide en dp. Las formas parten de semillas fijas: no cambian de una canción a otra.
 */
internal class WidgetPainter(private val context: Context, private val palette: Palette, private val cover: Bitmap?) {
    private val density = context.resources.displayMetrics.density

    fun paint(kind: WidgetKind, size: SizeF): Bitmap {
        val w = size.width
        val h = size.height
        // El sistema limita la memoria de las imágenes de un widget.
        val scale = min(density, sqrt(MAX_PIXELS / (w * h)))
        val bitmap = createBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        with(canvas) {
            when (kind) {
                WidgetKind.BRUSH -> brush(w, h)
                WidgetKind.SPLASH -> splash(w, h)
                WidgetKind.DRIP -> drip(w, h)
                WidgetKind.DISC -> disc(w)
                WidgetKind.ORBIT -> orbit(w)
                WidgetKind.CAPSULE -> capsule(w, h)
            }
        }
        return bitmap.asShared()
    }

    /** Tres pinceladas superpuestas, con los colores del aro de la marca. */
    private fun Canvas.brush(w: Float, h: Float) {
        stroke(RectF(6f, 2f, w - 22f, h - 14f), palette.secondary, seed = 3, rough = 20f)
        stroke(RectF(12f, 13f, w - 2f, h - 2f), palette.accent, seed = 8, rough = 24f)
        stroke(RectF(2f, 7f, w - 8f, h - 8f), palette.panel, seed = 5, rough = 17f, sheen = true)
        val c = brushCover(w, h)
        withLayer {
            stroke(c, palette.panelHigh, seed = 12, rough = 9f)
            cover(c, BlendMode.SRC_IN)
        }
    }

    private fun Canvas.splash(w: Float, h: Float) {
        val center = w / 2 to h / 2
        blob(center, w / 2, h / 2, palette.secondary, seed = 21)
        blob(center, w / 2, h / 2, palette.accent, seed = 34)
        withLayer {
            blob(center, w / 2 - 3, h / 2 - 3, palette.panelHigh, seed = 55, reach = 0.95f)
            cover(RectF(0f, 0f, w, h), BlendMode.SRC_IN)
            // El título se lee sobre pintura lisa, no sobre la portada.
            val noise = Noise(Random(9))
            val edge = Path().apply {
                moveTo(0f, h)
                for (i in 0..40) lineTo(w * i / 40, h * (SPLASH_COVER + 0.09f * noise(i / 5f)))
                lineTo(w, h)
            }
            drawPath(edge, fill(palette.panel).apply { blendMode = BlendMode.SRC_ATOP })
        }
    }

    private fun Canvas.drip(w: Float, h: Float) {
        val bottom = h - DRIP_ROOM
        drips(RectF(3f, 9f, w - 9f, bottom), DRIP_ROOM - 2, palette.secondary, seed = 40)
        drips(RectF(9f, 3f, w - 3f, bottom), DRIP_ROOM - 5, palette.accent, seed = 17)
        drips(RectF(6f, 6f, w - 6f, bottom - 5), DRIP_ROOM - 10, palette.panel, seed = 29)
        val c = RectF(16f, 15f, w - 16f, dripCover(w, h))
        withLayer {
            stroke(c, palette.panelHigh, seed = 14, rough = 13f)
            cover(c, BlendMode.SRC_IN)
        }
    }

    /** Un disco con su etiqueta; el aro de progreso va por fuera. */
    private fun Canvas.disc(d: Float) {
        val r = d / 2
        circle(r, r, r, palette.panel)
        roundCover(r, r, r * 0.9f)
        val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.7f; color = 0x26000000 }
        var g = r * 0.42f
        while (g < r * 0.88f) { drawCircle(r, r, g, groove); g += 4f }
        circle(r, r, 33f.coerceAtMost(r * 0.6f), palette.panel)
    }

    private fun Canvas.orbit(d: Float) {
        val r = d / 2
        circle(r, r, r, palette.panel)
        roundCover(r, d * (ORBIT_TOP + ORBIT_COVER / 2), d * ORBIT_COVER / 2)
    }

    private fun Canvas.capsule(w: Float, h: Float) {
        drawRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, fill(palette.panel))
        roundCover(h / 2, h / 2, h / 2 - 9)
    }

    private inline fun Canvas.withLayer(paint: Paint? = null, draw: Canvas.() -> Unit) {
        val count = saveLayer(null, paint)
        try { draw() } finally { restoreToCount(count) }
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private fun Canvas.circle(x: Float, y: Float, r: Float, color: Int) = drawCircle(x, y, r, fill(color))

    private fun Canvas.roundCover(x: Float, y: Float, r: Float) = withLayer {
        circle(x, y, r, palette.panelHigh)
        cover(RectF(x - r, y - r, x + r, y + r), BlendMode.SRC_IN)
    }

    /** La portada llena [area] sin deformarse. Sin portada, la marca sobre un tono del tema. */
    private fun Canvas.cover(area: RectF, mode: BlendMode) {
        val b = cover
        if (b == null) {
            drawRect(area, fill(palette.panelHigh).apply { blendMode = mode })
            val side = min(area.width(), area.height()) * 0.56f
            val x = area.centerX() - side / 2
            val y = area.centerY() - side / 2
            context.getDrawable(R.drawable.tm_mark)!!.mutate().run {
                setBounds(x.toInt(), y.toInt(), (x + side).toInt(), (y + side).toInt())
                draw(this@cover)
            }
            return
        }
        val zoom = maxOf(area.width() / b.width, area.height() / b.height)
        val w = (area.width() / zoom).toInt()
        val h = (area.height() / zoom).toInt()
        val x = (b.width - w) / 2
        val y = (b.height - h) / 2
        drawBitmap(b, Rect(x, y, x + w, y + h), area, Paint(Paint.FILTER_BITMAP_FLAG).apply { blendMode = mode })
    }

    /** Cerdas paralelas que empiezan y acaban a distinta altura; al levantar el pincel, a la derecha, quedan huecos secos. */
    private fun Canvas.stroke(r: RectF, color: Int, seed: Int, rough: Float, sheen: Boolean = false) = withLayer {
        val rnd = Random(seed)
        val starts = Noise(rnd)
        val ends = Noise(rnd)
        val p = fill(color).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val path = Path()
        val n = (r.height() / 1.4f).toInt()
        fun left(t: Float) = r.left + rough * (0.6f * starts(t * 5) + 0.7f * abs(2 * t - 1).pow(5))
        fun right(t: Float) = r.right - rough * (1.1f * ends(t * 6) + 0.8f * abs(2 * t - 1).pow(5))
        for (i in 0..n) {
            val t = i / n.toFloat()
            val y = r.top + 1.5f + t * (r.height() - 3)
            p.strokeWidth = 1.8f + rnd.nextFloat() * 1.6f
            path.rewind()
            path.moveTo(left(t) + rnd.nextFloat() * rough * 0.35f, y + rnd.nextFloat() - 0.5f)
            path.quadTo(r.centerX(), y - 1.2f, right(t) - rnd.nextFloat() * rough * 0.6f, y + rnd.nextFloat() - 0.5f)
            drawPath(path, p)
        }
        if (sheen) {
            p.blendMode = BlendMode.SRC_ATOP
            p.color = Palette.mix(color, palette.text, 0.06f)
            repeat(n / 5) {
                val y = r.top + rnd.nextFloat() * r.height()
                val x = r.left + rnd.nextFloat() * r.width() * 0.6f
                p.strokeWidth = 0.4f + rnd.nextFloat() * 0.8f
                drawLine(x, y, x + r.width() * (0.2f + rnd.nextFloat() * 0.4f), y, p)
            }
        }
        p.blendMode = BlendMode.CLEAR
        repeat(n / 2) {
            val t = rnd.nextFloat()
            val y = r.top + t * r.height()
            p.strokeWidth = 0.4f + rnd.nextFloat() * 1.1f
            val x = right(t)
            drawLine(x - rough * (0.3f + rnd.nextFloat().pow(2) * 1.8f), y, x + 4, y, p)
            if (it % 3 == 0) drawLine(left(t) - 4, y, left(t) + rough * rnd.nextFloat(), y, p)
        }
    }

    /** Mancha con brazos rematados en gota y salpicaduras sueltas, dentro de un rectángulo de lados 2·[rx] y 2·[ry]. */
    private fun Canvas.blob(center: Pair<Float, Float>, rx: Float, ry: Float, color: Int, seed: Int, reach: Float = 1f) {
        val rnd = Random(seed)
        val noise = Noise(rnd)
        val p = fill(color)
        val (cx, cy) = center
        // Casi un cuadrado de esquinas muy redondas: deja más sitio dentro que un círculo.
        fun x(a: Float, k: Float) = cx + rx * k * cos(a) * squareness(a)
        fun y(a: Float, k: Float) = cy + ry * k * sin(a) * squareness(a)
        val path = Path()
        val points = 48
        fun edge(i: Int): Pair<Float, Float> {
            val a = i % points * 2 * PI.toFloat() / points
            // Dos tramos de ruido opuestos: la curva cierra sin escalón.
            val k = reach * (0.83f + 0.07f * noise(3 + 3 * cos(a)) + 0.05f * noise(20 + 4 * sin(a)))
            return x(a, k) to y(a, k)
        }
        for (i in 0..points) {
            val (x0, y0) = edge(i)
            val (x1, y1) = edge(i + 1)
            if (i == 0) path.moveTo((x0 + x1) / 2, (y0 + y1) / 2) else path.quadTo(x0, y0, (x0 + x1) / 2, (y0 + y1) / 2)
        }
        drawPath(path, p)
        val unit = min(rx, ry)
        val arms = 11
        repeat(arms) {
            val a = (it + rnd.nextFloat() * 0.7f) * 2 * PI.toFloat() / arms
            val tip = unit * (0.03f + rnd.nextFloat() * 0.045f)
            val k = 0.95f - tip / unit - rnd.nextFloat() * 0.05f
            val base = 0.14f + rnd.nextFloat() * 0.12f
            val neck = tip / unit * 0.75f
            path.rewind()
            path.moveTo(x(a - base, 0.8f * reach), y(a - base, 0.8f * reach))
            path.quadTo(x(a - neck, 0.86f * reach), y(a - neck, 0.86f * reach), x(a - neck, k), y(a - neck, k))
            path.lineTo(x(a + neck, k), y(a + neck, k))
            path.quadTo(x(a + neck, 0.86f * reach), y(a + neck, 0.86f * reach), x(a + base, 0.8f * reach), y(a + base, 0.8f * reach))
            drawPath(path, p)
            drawCircle(x(a, k), y(a, k), tip, p)
            // Gotas que salieron despedidas.
            repeat(rnd.nextInt(3)) {
                val b = a + 0.1f + rnd.nextFloat() * 0.35f
                val r = unit * (0.008f + rnd.nextFloat() * 0.024f)
                val far = 0.98f - r / unit - rnd.nextFloat() * 0.05f
                drawCircle(x(b, far), y(b, far), r, p)
            }
        }
    }

    private fun squareness(a: Float) = (cos(a).pow(2).pow(1.6f) + sin(a).pow(2).pow(1.6f)).pow(-1 / 3.2f)

    /** Capa de pintura fresca que escurre por debajo de [r] hasta [room]. */
    private fun Canvas.drips(r: RectF, room: Float, color: Int, seed: Int) {
        val rnd = Random(seed)
        val p = fill(color)
        drawRoundRect(r, 24f, 24f, p)
        val path = Path()
        var x = r.left + 18 + rnd.nextFloat() * 10
        while (x < r.right - 26) {
            val half = 2.6f + rnd.nextFloat() * 3
            val end = r.bottom + (room - half) * (0.25f + 0.75f * rnd.nextFloat())
            val flare = half + 6
            path.rewind()
            path.moveTo(x - flare, r.bottom - 1)
            path.quadTo(x - half, r.bottom, x - half, min(end, r.bottom + 9))
            path.lineTo(x - half, end)
            path.lineTo(x + half, end)
            path.lineTo(x + half, min(end, r.bottom + 9))
            path.quadTo(x + half, r.bottom, x + flare, r.bottom - 1)
            path.close()
            drawPath(path, p)
            // La gota que se acumula en la punta.
            drawOval(RectF(x - half - 0.7f, end - half * 1.6f, x + half + 0.7f, end + half), p)
            x += half * 2 + 9 + rnd.nextFloat() * 24
        }
    }

    /** Ruido suave de 0 a 1. */
    private class Noise(rnd: Random) {
        private val values = FloatArray(64) { rnd.nextFloat() }
        operator fun invoke(x: Float): Float {
            val i = x.toInt()
            val f = (x - i).let { it * it * (3 - 2 * it) }
            return values[i and 63] * (1 - f) + values[i + 1 and 63] * f
        }
    }

    companion object {
        private const val MAX_PIXELS = 450_000f
        const val DRIP_ROOM = 34f
        const val SPLASH_COVER = 0.58f
        const val ORBIT_TOP = 0.09f
        const val ORBIT_COVER = 0.36f

        /** Hasta dónde baja la portada: el resto es para el texto y los botones. */
        fun dripCover(w: Float, h: Float) = (h - DRIP_ROOM - if (h < 230) 88 else 124).coerceAtMost(w)

        fun brushCover(w: Float, h: Float): RectF {
            val side = min(h - 36, w * 0.32f)
            return RectF(20f, (h - side) / 2, 20 + side * 1.06f, (h + side) / 2)
        }
    }
}
