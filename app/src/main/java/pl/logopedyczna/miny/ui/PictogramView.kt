package pl.logopedyczna.miny.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import pl.logopedyczna.miny.Exercise
import pl.logopedyczna.miny.detect.smoothstep
import kotlin.math.min

/** Rysunkowa buzia, która w kółko pokazuje, jaką minę zrobić. Obwódka to postęp trzymania miny. */
class PictogramView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var exercise = Exercise.TONGUE
        set(value) {
            if (field != value) started = clock()
            field = value
            invalidate()
        }
    var progress = 0f
        set(value) {
            field = value
            invalidate()
        }
    var clock: () -> Long = SystemClock::uptimeMillis
    private var started = 0L

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val t = (clock() - started) % CYCLE_MS / 1000f
        // Zwykła buzia → mina → chwila przerwy, w pętli.
        val m = smoothstep(0.35f, 0.75f, t) * (1 - smoothstep(2.0f, 2.35f, t))
        val r = min(width, height) / 2f
        c.translate(width / 2f, height / 2f)
        c.scale(r, r)

        line.strokeWidth = 0.09f
        line.color = RING
        c.drawCircle(0f, 0f, 0.94f, line)
        line.color = GREEN
        c.drawArc(-0.94f, -0.94f, 0.94f, 0.94f, -90f, 360 * progress, false, line)

        val puff = if (exercise == Exercise.PUFF) m else 0f
        fill.color = SKIN
        c.drawOval(-0.62f, -0.74f, 0.62f, 0.72f, fill)
        c.drawCircle(-0.36f - 0.14f * puff, 0.26f, 0.24f + 0.14f * puff, fill)
        c.drawCircle(0.36f + 0.14f * puff, 0.26f, 0.24f + 0.14f * puff, fill)
        fill.color = BLUSH
        c.drawCircle(-0.4f - 0.12f * puff, 0.2f, 0.11f + 0.1f * puff, fill)
        c.drawCircle(0.4f + 0.12f * puff, 0.2f, 0.11f + 0.1f * puff, fill)

        fill.color = HAIR
        path.rewind()
        path.moveTo(-0.62f, -0.12f)
        path.cubicTo(-0.75f, -1.0f, 0.75f, -1.0f, 0.62f, -0.12f)
        path.cubicTo(0.45f, -0.5f, 0.1f, -0.3f, -0.12f, -0.52f)
        path.cubicTo(-0.25f, -0.35f, -0.5f, -0.4f, -0.62f, -0.12f)
        path.close()
        c.drawPath(path, fill)
        fill.color = INK
        c.drawCircle(-0.22f, -0.1f, 0.065f, fill)
        c.drawCircle(0.22f, -0.1f, 0.065f, fill)

        when (exercise) {
            Exercise.TONGUE -> tongue(c, m)
            Exercise.PUCKER -> pucker(c, m)
            Exercise.PUFF -> closedMouth(c, 1 - 0.55f * m)
            Exercise.SMILE -> smile(c, m)
            Exercise.NOSE -> tongueToNose(c, m)
            Exercise.TEETH -> tongueToTeeth(c, m)
            Exercise.UPPER_LIP -> lipOverLip(c, m, upper = true)
            Exercise.LOWER_LIP -> lipOverLip(c, m, upper = false)
        }
        if (isShown) postInvalidateOnAnimation()
    }

    private fun closedMouth(c: Canvas, width: Float) {
        line.color = LIPS
        line.strokeWidth = 0.075f
        path.rewind()
        path.moveTo(-0.2f * width, 0.3f)
        path.quadTo(0f, 0.3f + 0.1f * width, 0.2f * width, 0.3f)
        c.drawPath(path, line)
    }

    private fun tongue(c: Canvas, m: Float) {
        if (m < 0.05f) return closedMouth(c, 1f)
        fill.color = MOUTH
        c.drawOval(-0.23f, 0.28f - 0.12f * m, 0.23f, 0.28f + 0.14f * m, fill)
        fill.color = TONGUE
        c.drawRoundRect(-0.14f, 0.27f, 0.14f, 0.33f + 0.4f * m, 0.14f, 0.14f, fill)
        line.color = LIPS
        line.strokeWidth = 0.025f
        c.drawLine(0f, 0.32f, 0f, 0.32f + 0.26f * m, line)
    }

    private fun pucker(c: Canvas, m: Float) {
        if (m < 0.05f) return closedMouth(c, 1f)
        fill.color = LIPS
        val w = 0.2f - 0.06f * m
        c.drawOval(-w, 0.3f - 0.14f * m, w, 0.3f + 0.15f * m, fill)
        fill.color = MOUTH
        c.drawCircle(0f, 0.3f, 0.045f * m, fill)
    }

    private fun smile(c: Canvas, m: Float) {
        if (m < 0.05f) return closedMouth(c, 1f)
        val w = 0.2f + 0.16f * m
        path.rewind()
        path.moveTo(-w, 0.3f - 0.1f * m)
        path.quadTo(0f, 0.3f + 0.02f * m, w, 0.3f - 0.1f * m)
        path.quadTo(0f, 0.3f + 0.42f * m, -w, 0.3f - 0.1f * m)
        path.close()
        fill.color = WHITE
        c.drawPath(path, fill)
        line.color = LIPS
        line.strokeWidth = 0.05f
        c.drawPath(path, line)
    }

    private fun tongueToNose(c: Canvas, m: Float) {
        nose(c)
        if (m < 0.05f) return closedMouth(c, 1f)
        fill.color = MOUTH
        c.drawOval(-0.23f, 0.34f - 0.1f * m, 0.23f, 0.34f + 0.12f * m, fill)
        fill.color = TONGUE
        c.drawRoundRect(-0.12f, 0.38f - 0.26f * m, 0.12f, 0.42f, 0.12f, 0.12f, fill)
        line.color = LIPS
        line.strokeWidth = 0.025f
        c.drawLine(0f, 0.38f, 0f, 0.38f - 0.14f * m, line)
    }

    private fun tongueToTeeth(c: Canvas, m: Float) {
        if (m < 0.05f) return closedMouth(c, 1f)
        val bottom = 0.3f + 0.32f * m
        val top = 0.3f - 0.14f * m
        fill.color = MOUTH
        c.drawRoundRect(-0.27f, top, 0.27f, bottom, 0.2f, 0.2f, fill)
        fill.color = TONGUE
        c.drawRoundRect(-0.13f, bottom - (bottom - top) * 0.86f, 0.13f, bottom - 0.02f, 0.13f, 0.13f, fill)
        fill.color = WHITE
        c.drawRoundRect(-0.19f, top + 0.01f, 0.19f, top + 0.09f * m + 0.01f, 0.03f, 0.03f, fill)
    }

    /** Większe usta niż w innych minach i strzałka, bo te dwie miny łatwo pomylić. */
    private fun lipOverLip(c: Canvas, m: Float, upper: Boolean) {
        nose(c)
        val seam = 0.34f
        val w = 0.27f
        // Dolna warga, potem górna; ta zakrywająca rośnie, a zakrywana chowa się pod nią.
        val lowerTop = seam - if (upper) 0f else 0.15f * m
        val lowerBottom = seam + if (upper) 0.12f * (1 - m) else 0.13f
        val upperTop = seam - if (upper) 0.13f else 0.12f * (1 - m)
        val upperBottom = seam + if (upper) 0.17f * m else 0f
        val drawLower = {
            fill.color = LIPS_LIGHT
            path.rewind()
            path.moveTo(-w, seam)
            path.quadTo(0f, 2 * lowerTop - seam, w, seam)
            path.quadTo(0f, 2 * lowerBottom - seam, -w, seam)
            path.close()
            c.drawPath(path, fill)
        }
        val drawUpper = {
            fill.color = LIPS
            path.rewind()
            path.moveTo(-w, seam)
            path.cubicTo(-0.16f, upperTop - 0.03f, -0.06f, upperTop - 0.04f, 0f, upperTop + 0.03f * (seam - upperTop) / 0.13f)
            path.cubicTo(0.06f, upperTop - 0.04f, 0.16f, upperTop - 0.03f, w, seam)
            path.quadTo(0f, 2 * upperBottom - seam, -w, seam)
            path.close()
            c.drawPath(path, fill)
        }
        if (upper) { drawLower(); drawUpper() } else { drawUpper(); drawLower() }

        val d = if (upper) 1f else -1f
        val y = seam + d * 0.05f * m
        line.color = ARROW
        line.strokeWidth = 0.055f
        for (x in floatArrayOf(-0.44f, 0.44f)) {
            c.drawLine(x, y - d * 0.13f, x, y + d * 0.13f, line)
            c.drawLine(x, y + d * 0.13f, x - 0.075f, y + d * 0.05f, line)
            c.drawLine(x, y + d * 0.13f, x + 0.075f, y + d * 0.05f, line)
        }
    }

    private fun nose(c: Canvas) {
        line.color = NOSE
        line.strokeWidth = 0.04f
        c.drawArc(-0.07f, 0.02f, 0.07f, 0.12f, 20f, 140f, false, line)
    }

    private companion object {
        const val CYCLE_MS = 2700L
        const val SKIN = 0xFFFFD2AE.toInt()
        const val BLUSH = 0x66FF6F7D
        const val HAIR = 0xFF8A4B2A.toInt()
        const val INK = 0xFF2B2B3A.toInt()
        const val LIPS = 0xFFD9365E.toInt()
        const val LIPS_LIGHT = 0xFFF08AA4.toInt()
        const val ARROW = 0xFF3F5BD9.toInt()
        const val NOSE = 0xFFD99A6E.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val MOUTH = 0xFF5A1330.toInt()
        const val TONGUE = 0xFFFF7D93.toInt()
        const val RING = 0xFFE4E8F2.toInt()
        const val GREEN = 0xFF2DBE7E.toInt()
    }
}
