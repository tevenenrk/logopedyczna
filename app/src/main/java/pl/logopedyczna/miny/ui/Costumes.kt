package pl.logopedyczna.miny.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import pl.logopedyczna.miny.detect.FaceFrame
import pl.logopedyczna.miny.detect.Lm
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Rysowane przebrania: okulary gwiazdy, żaba, lew, królik i buldog.
 * Rysujemy w układzie twarzy: środek między skroniami, jednostka = odległość między skroniami,
 * oś y w stronę brody. Dzięki temu przebranie samo obraca się i skaluje razem z głową.
 */
class Costumes {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    private var originX = 0f
    private var originY = 0f
    private var unit = 1f
    private var ax = 1f
    private var ay = 0f

    private inline fun inFace(c: Canvas, f: FaceFrame, block: () -> Unit) {
        val dx = f.x[Lm.TEMPLE_R] - f.x[Lm.TEMPLE_L]
        val dy = f.y[Lm.TEMPLE_R] - f.y[Lm.TEMPLE_L]
        unit = hypot(dx, dy).coerceAtLeast(1f)
        ax = dx / unit
        ay = dy / unit
        originX = (f.x[Lm.TEMPLE_L] + f.x[Lm.TEMPLE_R]) / 2
        originY = (f.y[Lm.TEMPLE_L] + f.y[Lm.TEMPLE_R]) / 2
        c.save()
        c.translate(originX, originY)
        c.rotate(Math.toDegrees(atan2(dy, dx).toDouble()).toFloat())
        c.scale(unit, unit)
        block()
        c.restore()
    }

    private fun lx(f: FaceFrame, p: Int) = ((f.x[p] - originX) * ax + (f.y[p] - originY) * ay) / unit
    private fun ly(f: FaceFrame, p: Int) = (-(f.x[p] - originX) * ay + (f.y[p] - originY) * ax) / unit

    /** Okulary zjeżdżają z góry na oczy, a uśmiech błyszczy. */
    fun movieStar(c: Canvas, f: FaceFrame, amount: Float, t: Float) = inFace(c, f) {
        val eyeY = (ly(f, Lm.EYE_L) + ly(f, Lm.EYE_R)) / 2 - (1 - amount) * 0.9f
        val eyeL = (lx(f, Lm.EYE_L) + lx(f, 133)) / 2
        val eyeR = (lx(f, Lm.EYE_R) + lx(f, 362)) / 2
        val a = min(1f, amount * 2)
        for ((x, side) in listOf(eyeL to -1f, eyeR to 1f)) {
            path.rewind()
            path.addRoundRect(x - 0.17f, eyeY - 0.10f, x + 0.17f, eyeY + 0.14f, 0.09f, 0.09f, Path.Direction.CW)
            fill.color = color(0xFF14161F, a)
            c.drawPath(path, fill)
            line.color = color(0xFFFFC21A, a)
            line.strokeWidth = 0.022f
            c.drawPath(path, line)
            c.drawLine(x + side * 0.17f, eyeY - 0.03f, side * 0.52f, eyeY - 0.02f, line)
            // Przesuwający się błysk na szkle.
            line.color = color(0xFFFFFFFF, a * 0.55f)
            line.strokeWidth = 0.025f
            val g = (t * 0.7f % 1f) * 0.2f - 0.1f
            c.drawLine(x + g - 0.02f, eyeY + 0.07f, x + g + 0.04f, eyeY - 0.04f, line)
        }
        line.color = color(0xFFFFC21A, a)
        line.strokeWidth = 0.025f
        c.drawLine(eyeL + 0.17f, eyeY - 0.02f, eyeR - 0.17f, eyeY - 0.02f, line)
        val mouthY = (ly(f, Lm.MOUTH_L) + ly(f, Lm.MOUTH_R)) / 2
        for ((i, x) in listOf(lx(f, Lm.MOUTH_L), 0.08f, lx(f, Lm.MOUTH_R)).withIndex()) {
            sparkle(c, x, mouthY - 0.05f + 0.05f * (i % 2), 0.10f * amount * (0.55f + 0.45f * sin(t * 6 + i * 2.1f)))
        }
    }

    private fun sparkle(c: Canvas, x: Float, y: Float, s: Float) {
        if (s <= 0) return
        path.rewind()
        path.moveTo(x, y - s)
        path.quadTo(x, y, x + s, y)
        path.quadTo(x, y, x, y + s)
        path.quadTo(x, y, x - s, y)
        path.quadTo(x, y, x, y - s)
        fill.color = Color.WHITE
        c.drawPath(path, fill)
    }

    /** Żabie oczy na czole i mucha, którą język próbuje złapać. */
    fun frog(c: Canvas, f: FaceFrame, amount: Float, t: Float) = inFace(c, f) {
        val top = ly(f, Lm.FOREHEAD)
        val noseX = lx(f, Lm.NOSE_BASE)
        val noseY = ly(f, Lm.NOSE_BASE)
        val flyX = noseX + cos(t * 3.2f) * 0.33f
        val flyY = noseY - 0.10f + sin(t * 4.7f) * 0.12f
        fill.color = color(0xFF4CB944, 0.9f * min(1f, amount * 2))
        for (s in listOf(-1f, 1f)) {
            c.drawCircle(s * 0.40f, noseY + 0.02f, 0.07f * amount, fill)
            val x = s * 0.27f
            val y = top - 0.02f
            val r = 0.19f * amount
            fill.color = color(0xFF3C9A36, 1f)
            c.drawCircle(x, y, r * 1.18f, fill)
            fill.color = color(0xFF5CCB52, 1f)
            c.drawCircle(x, y, r * 1.08f, fill)
            fill.color = Color.WHITE
            c.drawCircle(x, y, r * 0.78f, fill)
            val look = atan2(flyY - y, flyX - x)
            fill.color = color(0xFF1B1D26, 1f)
            c.drawCircle(x + cos(look) * r * 0.36f, y + sin(look) * r * 0.36f, r * 0.38f, fill)
            fill.color = Color.WHITE
            c.drawCircle(x + cos(look) * r * 0.36f - r * 0.12f, y + sin(look) * r * 0.36f - r * 0.12f, r * 0.12f, fill)
            fill.color = color(0xFF4CB944, 0.9f * min(1f, amount * 2))
        }
        fly(c, flyX, flyY, 0.055f * amount, t)
    }

    fun fly(c: Canvas, x: Float, y: Float, s: Float, t: Float) {
        if (s <= 0) return
        val flap = 0.6f + 0.4f * sin(t * 45)
        fill.color = 0xCCDDF1FF.toInt()
        c.save()
        c.rotate(-35f, x, y)
        c.drawOval(x - s * 1.5f, y - s * (0.4f + 1.1f * flap), x, y, fill)
        c.rotate(70f, x, y)
        c.drawOval(x, y - s * (0.4f + 1.1f * flap), x + s * 1.5f, y, fill)
        c.restore()
        fill.color = 0xFF2A2D3A.toInt()
        c.drawOval(x - s, y - s * 0.7f, x + s, y + s * 0.7f, fill)
        fill.color = 0xFFE5484D.toInt()
        c.drawCircle(x - s * 0.75f, y - s * 0.35f, s * 0.36f, fill)
        c.drawCircle(x - s * 0.75f, y + s * 0.3f, s * 0.36f, fill)
    }

    /** Lwia grzywa z uszami i nosem. */
    fun lion(c: Canvas, f: FaceFrame, amount: Float, t: Float) = inFace(c, f) {
        val top = ly(f, Lm.FOREHEAD)
        // Broda się opuszcza przy otwartej buzi, więc grzywa liczy środek z czoła i nosa.
        val cy = top + 0.58f
        for (layer in 0..1) {
            val n = 26
            for (i in 0 until n) {
                val a = (i + layer * 0.5f) / n * 2 * PI.toFloat()
                val rx = 0.55f
                val ry = 0.70f
                val len = (if (layer == 0) 0.40f else 0.27f) * amount * (1 + 0.07f * sin(t * 4 + i * 1.7f))
                val x = cos(a) * rx
                val y = cy + sin(a) * ry
                c.save()
                c.translate(x, y)
                c.rotate(Math.toDegrees(a.toDouble()).toFloat() + sin(t * 3 + i) * 4)
                path.rewind()
                path.moveTo(-0.05f, -0.085f)
                path.quadTo(len * 0.6f, -0.11f, len, 0f)
                path.quadTo(len * 0.6f, 0.11f, -0.05f, 0.085f)
                path.close()
                fill.color = color(if (layer == 0) 0xFFB5521B else if (i % 2 == 0) 0xFFF29A2E else 0xFFE8842A, min(1f, amount * 2))
                c.drawPath(path, fill)
                c.restore()
            }
        }
        for (s in listOf(-1f, 1f)) {
            fill.color = color(0xFFF2B04E, 1f)
            c.drawCircle(s * 0.42f, top - 0.10f, 0.15f * amount, fill)
            fill.color = color(0xFF8A3E17, 1f)
            c.drawCircle(s * 0.42f, top - 0.09f, 0.085f * amount, fill)
        }
        snout(c, f, amount, 0xFF6B2F18)
    }

    /** Uszy królika i dwa wielkie zęby wystające spod górnej wargi. */
    fun rabbit(c: Canvas, f: FaceFrame, amount: Float, t: Float) = inFace(c, f) {
        val top = ly(f, Lm.FOREHEAD)
        for (s in listOf(-1f, 1f)) {
            c.save()
            c.translate(s * 0.2f, top + 0.05f)
            c.rotate(s * (10 + sin(t * 3 + s) * 5))
            fill.color = color(0xFFF1F1F4, 1f)
            c.drawOval(-0.12f * amount, -0.75f * amount, 0.12f * amount, 0.02f, fill)
            fill.color = color(0xFFFFB3C4, 1f)
            c.drawOval(-0.065f * amount, -0.66f * amount, 0.065f * amount, -0.08f * amount, fill)
            c.restore()
        }
        snout(c, f, amount, 0xFFFF7FA0)
        val x = (lx(f, Lm.MOUTH_L) + lx(f, Lm.MOUTH_R)) / 2
        val y = ly(f, Lm.LIP_BOTTOM_INNER)
        line.color = color(0xFFB9BECB, 1f)
        line.strokeWidth = 0.008f
        for (s in listOf(-1f, 0f)) {
            val left = x + s * 0.085f
            path.rewind()
            path.addRoundRect(left, y - 0.015f, left + 0.085f, y + 0.15f * amount, 0.025f, 0.025f, Path.Direction.CW)
            fill.color = Color.WHITE
            c.drawPath(path, fill)
            c.drawPath(path, line)
        }
    }

    /** Oklapnięte uszy buldoga i kły sterczące z dolnej wargi. */
    fun bulldog(c: Canvas, f: FaceFrame, amount: Float, t: Float) = inFace(c, f) {
        val top = ly(f, Lm.FOREHEAD)
        for (s in listOf(-1f, 1f)) {
            c.save()
            c.translate(s * 0.36f, top + 0.02f)
            c.scale(s * amount, amount)
            c.rotate(sin(t * 3.5f) * 5)
            path.rewind()
            path.moveTo(-0.12f, 0.02f)
            path.cubicTo(-0.02f, -0.22f, 0.24f, -0.16f, 0.30f, 0.05f)
            path.cubicTo(0.36f, 0.28f, 0.30f, 0.48f, 0.20f, 0.46f)
            path.cubicTo(0.10f, 0.42f, 0.10f, 0.14f, -0.12f, 0.02f)
            path.close()
            fill.color = color(0xFF8B5A3C, 1f)
            c.drawPath(path, fill)
            line.color = color(0xFF5E3823, 1f)
            line.strokeWidth = 0.014f
            c.drawPath(path, line)
            c.restore()
        }
        snout(c, f, amount, 0xFF2A2330)
        val y = ly(f, Lm.LIP_TOP_INNER) + 0.01f
        for (p in intArrayOf(Lm.MOUTH_L, Lm.MOUTH_R)) {
            val x = lx(f, p) * 0.62f + lx(f, Lm.LIP_TOP_INNER) * 0.38f
            path.rewind()
            path.moveTo(x - 0.035f, y + 0.02f)
            path.quadTo(x - 0.02f, y - 0.09f * amount, x, y - 0.13f * amount)
            path.quadTo(x + 0.02f, y - 0.09f * amount, x + 0.035f, y + 0.02f)
            path.close()
            fill.color = Color.WHITE
            c.drawPath(path, fill)
            line.color = color(0xFFB9BECB, 1f)
            line.strokeWidth = 0.008f
            c.drawPath(path, line)
        }
    }

    /** Zwierzęcy nos z wąsami. */
    private fun snout(c: Canvas, f: FaceFrame, amount: Float, noseColor: Long) {
        val x = lx(f, 1)
        val y = ly(f, 1) + 0.01f
        line.color = color(0xFFFFFFFF, 0.9f)
        line.strokeWidth = 0.011f
        for (s in listOf(-1f, 1f)) for (k in -1..1) {
            c.drawLine(x + s * 0.17f, y + 0.09f + k * 0.03f, x + s * (0.17f + 0.27f * amount), y + 0.08f + k * 0.075f, line)
        }
        val r = 0.095f * amount
        path.rewind()
        path.moveTo(x - r, y - r * 0.55f)
        path.quadTo(x, y - r * 0.95f, x + r, y - r * 0.55f)
        path.quadTo(x + r * 0.7f, y + r * 0.6f, x, y + r * 0.8f)
        path.quadTo(x - r * 0.7f, y + r * 0.6f, x - r, y - r * 0.55f)
        path.close()
        fill.color = color(noseColor, 1f)
        c.drawPath(path, fill)
        fill.color = 0x99FFFFFF.toInt()
        c.drawOval(x - r * 0.5f, y - r * 0.55f, x, y - r * 0.25f, fill)
    }

    private fun color(argb: Long, alpha: Float) =
        (argb.toInt() and 0xFFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24)
}
