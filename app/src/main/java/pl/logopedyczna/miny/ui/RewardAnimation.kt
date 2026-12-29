package pl.logopedyczna.miny.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import pl.logopedyczna.miny.Exercise
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Położenie twarzy na ekranie, z którego wylatują nagrody. */
class FaceSpot(var x: Float = 0f, var y: Float = 0f, var mouthX: Float = 0f, var mouthY: Float = 0f, var size: Float = 0f)

/** Animacje-nagrody. Wygląd zależy wyłącznie od upływu czasu, bez żadnego pamiętanego stanu. */
class RewardAnimation {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val path = Path()

    /** Krótki wybuch gwiazdek po każdym powtórzeniu; [t] w sekundach. */
    fun drawBurst(c: Canvas, t: Float, spot: FaceSpot) {
        if (t !in 0f..BURST_S || spot.size <= 0) return
        val p = t / BURST_S
        val out = 1 - (1 - p) * (1 - p)
        for (i in 0 until 14) {
            val a = i / 14f * 2 * PI.toFloat() + 0.2f
            val r = spot.size * (0.55f + 0.75f * out)
            shape(c, Shapes.star, spot.x + cos(a) * r, spot.y + sin(a) * r, spot.size * 0.11f * (1 - p * p), t * 260 + i * 40, CONFETTI[i % CONFETTI.size])
        }
    }

    /** Duża nagroda za całą serię; [t] w sekundach od startu, [total] to czas trwania. */
    fun draw(c: Canvas, exercise: Exercise, t: Float, total: Float, w: Float, h: Float, spot: FaceSpot) {
        val fade = min(1f, (total - t) / 0.5f).coerceAtLeast(0f)
        if (fade <= 0) return
        val unit = min(w, h)
        when (exercise) {
            Exercise.TONGUE -> genius(c, t, fade, unit, spot)
            Exercise.PUCKER -> kisses(c, t, fade, unit, h, spot)
            Exercise.PUFF -> balloons(c, t, fade, w, h, unit)
            Exercise.SMILE -> {
                cameraFlashes(c, t, fade, w, h, unit)
                rain(t, w, h, unit) { x, y, s, turn, i -> shape(c, Shapes.star, x, y, s, turn, alpha(CONFETTI[i % CONFETTI.size], fade)) }
            }
            Exercise.NOSE -> flies(c, t, fade, unit, spot)
            Exercise.TEETH -> {
                roars(c, t, fade, unit, spot)
                rain(t, w, h, unit) { x, y, s, turn, _ -> paw(c, x, y, s, turn * 0.15f, fade) }
            }
            Exercise.UPPER_LIP -> rain(t, w, h, unit) { x, y, s, turn, _ -> carrot(c, x, y, s * 1.5f, turn * 0.5f, fade) }
            Exercise.LOWER_LIP -> rain(t, w, h, unit) { x, y, s, turn, _ -> bone(c, x, y, s * 1.4f, turn, fade) }
        }
        banner(c, t, fade, w, h, unit)
    }

    private fun genius(c: Canvas, t: Float, fade: Float, unit: Float, spot: FaceSpot) {
        // Błyskawice trzaskają wokół czupryny.
        for (i in 0 until 7) {
            val flash = sin(t * 9 + i * 2.4f)
            if (flash < 0.1f) continue
            val a = (-PI + (i + 0.5) / 7 * PI).toFloat()
            val r = spot.size * 1.15f
            shape(c, Shapes.bolt, spot.x + cos(a) * r, spot.y + sin(a) * r, spot.size * 0.2f * (0.7f + flash * 0.4f),
                Math.toDegrees(a.toDouble()).toFloat() + 90, alpha(YELLOW, fade * flash.coerceIn(0f, 1f)), outline = true)
        }
        // Genialne pomysły wylatują z głowy.
        for (i in 0 until 16) {
            val age = t - i * 0.24f
            if (age < 0) continue
            val p = age / 2.6f
            if (p > 1) continue
            val a = (-PI / 2 + (scatter(i) - 0.5f) * PI * 1.25f).toFloat()
            val r = spot.size * (0.6f + 1.5f * p)
            val x = spot.x + cos(a) * r
            val y = spot.y + sin(a) * r
            val s = unit * 0.05f * pop(age) * (1 + 0.35f * p)
            val o = fade * (1 - p * p)
            when (i % 4) {
                0 -> label(c, "E = mc²", x, y, s * 1.7f, o)
                1 -> bulb(c, x, y, s * 1.25f, o)
                2 -> atom(c, x, y, s * 1.5f, t, o)
                else -> label(c, listOf("π", "√2", "∞", "2+2=4")[i / 4 % 4], x, y, s * 1.7f, o)
            }
        }
    }

    private fun kisses(c: Canvas, t: Float, fade: Float, unit: Float, h: Float, spot: FaceSpot) {
        for (i in 0 until 34) {
            val rnd = Random(i * 17 + 3)
            val age = t - i * 0.11f
            if (age < 0) continue
            val p = age / 2.6f
            if (p > 1) continue
            val spread = (scatter(i) - 0.5f) * unit * 1.2f
            val x = spot.mouthX + spread * (1 - (1 - p) * (1 - p)) + sin(age * 4 + i) * unit * 0.025f
            val y = spot.mouthY - p * p * h * 0.35f - p * h * (0.12f + 0.3f * rnd.nextFloat())
            val s = unit * (0.035f + 0.045f * rnd.nextFloat()) * pop(age) * (1 + p * 0.7f)
            val o = fade * (1 - p * p * p)
            val tilt = sin(age * 3 + i) * 18
            if (i % 4 == 0) {
                shape(c, Shapes.lips, x, y, s * 1.25f, tilt, alpha(LIP_RED, o), outline = true)
                stroke.color = alpha(DARK_RED, o)
                stroke.strokeWidth = s * 0.09f
                c.drawLine(x - s * 0.95f, y + s * 0.02f, x + s * 0.95f, y + s * 0.02f, stroke)
            } else {
                shape(c, Shapes.heart, x, y, s, tilt, alpha(HEARTS[i % HEARTS.size], o), outline = i % 3 == 0)
            }
        }
    }

    private fun balloons(c: Canvas, t: Float, fade: Float, w: Float, h: Float, unit: Float) {
        for (i in 0 until 16) {
            val rnd = Random(i * 13 + 1)
            val age = t - rnd.nextFloat() * 1.6f
            if (age < 0) continue
            val size = unit * (0.075f + 0.05f * rnd.nextFloat())
            val x = w * ((i + 0.5f) / 16) + sin(age * 2 + i) * unit * 0.03f
            val y = h + size * 1.5f - age * h * (0.3f + 0.12f * rnd.nextFloat())
            val color = CONFETTI[i % CONFETTI.size]
            val popAt = if (i % 3 == 0) 1.5f + rnd.nextFloat() else Float.MAX_VALUE
            if (age < popAt) balloon(c, x, y, size, color, age, fade) else confetti(c, x, y, size, age - popAt, fade, rnd)
        }
    }

    /** Deszcz przedmiotów na cały ekran: [item] dostaje położenie, rozmiar, obrót i numer. */
    private inline fun rain(t: Float, w: Float, h: Float, unit: Float, item: (Float, Float, Float, Float, Int) -> Unit) {
        for (i in 0 until 26) {
            val age = t - scatter(i * 3) * 2.2f
            if (age < 0) continue
            val s = unit * (0.035f + 0.025f * scatter(i * 7))
            val y = -s * 2 + age * h * (0.38f + 0.2f * scatter(i * 5))
            if (y > h + s * 2) continue
            item(w * scatter(i) + sin(age * 2 + i) * unit * 0.03f, y, s, age * 160 + i * 50, i)
        }
    }

    private fun cameraFlashes(c: Canvas, t: Float, fade: Float, w: Float, h: Float, unit: Float) {
        // Łagodne rozbłyski w różnych miejscach zamiast migania całym ekranem.
        for (i in 0 until 9) {
            val age = (t - i * 0.33f) % 3f
            if (age !in 0f..0.5f) continue
            val glow = sin(age / 0.5f * PI.toFloat())
            val x = w * scatter(i * 2 + 1)
            val y = h * (0.08f + 0.6f * scatter(i * 5 + 2))
            fill.color = alpha(Color.WHITE, fade * glow * 0.35f)
            c.drawCircle(x, y, unit * 0.13f * glow, fill)
            fill.color = alpha(Color.WHITE, fade * glow)
            c.drawCircle(x, y, unit * 0.045f * glow, fill)
        }
    }

    private val costumes = Costumes()

    private fun flies(c: Canvas, t: Float, fade: Float, unit: Float, spot: FaceSpot) {
        for (i in 0 until 12) {
            val r = spot.size * (0.6f + 0.6f * scatter(i)) * min(1f, t * 1.5f)
            val a = t * (1.1f + scatter(i * 3)) * (if (i % 2 == 0) 1 else -1) + i
            val size = unit * 0.024f * fade
            costumes.fly(c, spot.x + cos(a) * r, spot.y + sin(a * 1.3f) * r * 0.9f, size, t + i)
        }
        for (i in 0 until 5) {
            val age = t - 0.3f - i * 0.8f
            if (age !in 0f..1.6f) continue
            val side = if (i % 2 == 0) -1 else 1
            label(c, "Kum!", spot.x + side * spot.size * (0.55f + age * 0.15f), spot.y - spot.size * (0.6f + age * 0.3f), unit * 0.09f * pop(age), fade * (1 - age / 1.6f))
        }
    }

    private fun roars(c: Canvas, t: Float, fade: Float, unit: Float, spot: FaceSpot) {
        for (i in 0 until 4) {
            val age = t - i * 1.1f
            if (age !in 0f..1.1f) continue
            stroke.color = alpha(YELLOW, fade * (1 - age / 1.1f))
            stroke.strokeWidth = unit * 0.02f
            for (k in 1..3) c.drawCircle(spot.mouthX, spot.mouthY, spot.size * (0.25f * k + age * 0.8f), stroke)
            label(c, "Wrrr!", spot.mouthX, spot.mouthY + spot.size * 0.75f, unit * 0.13f * pop(age), fade * (1 - age / 1.1f))
        }
    }

    private fun paw(c: Canvas, x: Float, y: Float, s: Float, turn: Float, fade: Float) {
        c.save()
        c.rotate(sin(turn * 0.05f) * 30, x, y)
        fill.color = alpha(PAW, fade * 0.95f)
        c.drawOval(x - s * 0.75f, y - s * 0.2f, x + s * 0.75f, y + s, fill)
        for ((dx, dy) in listOf(-0.85f to -0.25f, -0.32f to -0.75f, 0.32f to -0.75f, 0.85f to -0.25f)) {
            c.drawOval(x + (dx - 0.24f) * s, y + (dy - 0.32f) * s, x + (dx + 0.24f) * s, y + (dy + 0.32f) * s, fill)
        }
        c.restore()
    }

    private fun carrot(c: Canvas, x: Float, y: Float, s: Float, turn: Float, fade: Float) {
        c.save()
        c.rotate(turn, x, y)
        stroke.color = alpha(0xFF3FAE49.toInt(), fade)
        stroke.strokeWidth = s * 0.16f
        for (k in -1..1) c.drawLine(x, y - s * 0.6f, x + k * s * 0.35f, y - s * 1.15f, stroke)
        path.rewind()
        path.moveTo(x - s * 0.38f, y - s * 0.5f)
        path.quadTo(x, y - s * 0.85f, x + s * 0.38f, y - s * 0.5f)
        path.quadTo(x + s * 0.25f, y + s * 0.4f, x, y + s)
        path.quadTo(x - s * 0.25f, y + s * 0.4f, x - s * 0.38f, y - s * 0.5f)
        path.close()
        fill.color = alpha(0xFFFF8A2B.toInt(), fade)
        c.drawPath(path, fill)
        stroke.color = alpha(0xFFD96A12.toInt(), fade)
        stroke.strokeWidth = s * 0.06f
        c.drawLine(x - s * 0.28f, y - s * 0.2f, x - s * 0.02f, y - s * 0.14f, stroke)
        c.drawLine(x + s * 0.2f, y + s * 0.14f, x, y + s * 0.18f, stroke)
        c.restore()
    }

    private fun bone(c: Canvas, x: Float, y: Float, s: Float, turn: Float, fade: Float) {
        c.save()
        c.rotate(turn, x, y)
        fill.color = alpha(0xFFFFF6E0.toInt(), fade)
        c.drawRect(x - s * 0.7f, y - s * 0.17f, x + s * 0.7f, y + s * 0.17f, fill)
        for (dx in listOf(-0.75f, 0.75f)) for (dy in listOf(-0.2f, 0.2f)) c.drawCircle(x + dx * s, y + dy * s, s * 0.26f, fill)
        c.restore()
    }

    private fun balloon(c: Canvas, x: Float, y: Float, r: Float, color: Int, t: Float, fade: Float) {
        stroke.color = alpha(Color.WHITE, fade * 0.9f)
        stroke.strokeWidth = r * 0.05f
        path.rewind()
        path.moveTo(x, y + r * 1.2f)
        path.cubicTo(x + sin(t * 3) * r * 0.5f, y + r * 1.8f, x - sin(t * 3) * r * 0.5f, y + r * 2.3f, x, y + r * 2.9f)
        c.drawPath(path, stroke)
        fill.color = alpha(color, fade * 0.95f)
        c.drawOval(x - r, y - r * 1.2f, x + r, y + r * 1.15f, fill)
        path.rewind()
        path.moveTo(x, y + r * 1.08f)
        path.lineTo(x - r * 0.18f, y + r * 1.33f)
        path.lineTo(x + r * 0.18f, y + r * 1.33f)
        path.close()
        c.drawPath(path, fill)
        fill.color = alpha(Color.WHITE, fade * 0.55f)
        c.save()
        c.rotate(30f, x - r * 0.45f, y - r * 0.55f)
        c.drawOval(x - r * 0.62f, y - r * 0.9f, x - r * 0.28f, y - r * 0.25f, fill)
        c.restore()
    }

    private fun confetti(c: Canvas, x: Float, y: Float, r: Float, t: Float, fade: Float, rnd: Random) {
        if (t > 1.4f) return
        for (k in 0 until 14) {
            val a = rnd.nextFloat() * 2 * PI.toFloat()
            val v = r * (2 + 3 * rnd.nextFloat())
            val px = x + cos(a) * v * min(t * 2, 1f)
            val py = y + sin(a) * v * min(t * 2, 1f) + t * t * r * 3
            fill.color = alpha(CONFETTI[k % CONFETTI.size], fade * (1 - t / 1.4f))
            c.save()
            c.rotate(t * 500 + k * 40, px, py)
            c.drawRect(px - r * 0.14f, py - r * 0.08f, px + r * 0.14f, py + r * 0.08f, fill)
            c.restore()
        }
    }

    private fun bulb(c: Canvas, x: Float, y: Float, s: Float, o: Float) {
        fill.color = alpha(YELLOW, o * 0.35f)
        c.drawCircle(x, y - s * 0.2f, s * 1.35f, fill)
        fill.color = alpha(YELLOW, o)
        c.drawCircle(x, y - s * 0.25f, s * 0.8f, fill)
        c.drawRect(x - s * 0.36f, y + s * 0.3f, x + s * 0.36f, y + s * 0.65f, fill)
        fill.color = alpha(Color.DKGRAY, o)
        c.drawRoundRect(x - s * 0.36f, y + s * 0.62f, x + s * 0.36f, y + s, s * 0.1f, s * 0.1f, fill)
        fill.color = alpha(Color.WHITE, o * 0.8f)
        c.drawCircle(x - s * 0.28f, y - s * 0.5f, s * 0.18f, fill)
    }

    private fun atom(c: Canvas, x: Float, y: Float, s: Float, t: Float, o: Float) {
        stroke.color = alpha(CYAN, o)
        stroke.strokeWidth = s * 0.1f
        for (k in 0 until 3) {
            c.save()
            c.rotate(k * 60f + t * 40, x, y)
            c.drawOval(x - s, y - s * 0.36f, x + s, y + s * 0.36f, stroke)
            val a = t * 5 + k * 2
            fill.color = alpha(Color.WHITE, o)
            c.drawCircle(x + cos(a) * s, y + sin(a) * s * 0.36f, s * 0.13f, fill)
            c.restore()
        }
        fill.color = alpha(LIP_RED, o)
        c.drawCircle(x, y, s * 0.2f, fill)
    }

    private fun label(c: Canvas, value: String, x: Float, y: Float, size: Float, o: Float) =
        outlined(c, value, x, y + size * 0.35f, size, alpha(Color.WHITE, o), alpha(NAVY, o))

    private fun banner(c: Canvas, t: Float, fade: Float, w: Float, h: Float, unit: Float) {
        val s = pop(t - 0.15f)
        if (s <= 0) return
        val bounce = abs(sin(t * 5)) * unit * 0.015f
        outlined(c, "Brawo!", w / 2, h * 0.86f - bounce, unit * 0.19f * s, alpha(YELLOW, fade), alpha(NAVY, fade))
    }

    private fun outlined(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, border: Int) {
        text.textSize = size
        text.style = Paint.Style.STROKE
        text.strokeJoin = Paint.Join.ROUND
        text.strokeWidth = size * 0.16f
        text.color = border
        c.drawText(value, x, y, text)
        text.style = Paint.Style.FILL
        text.color = color
        c.drawText(value, x, y, text)
    }

    private fun shape(c: Canvas, p: Path, x: Float, y: Float, size: Float, rotation: Float, color: Int, outline: Boolean = false) {
        if (size <= 0) return
        c.save()
        c.translate(x, y)
        c.rotate(rotation)
        c.scale(size, size)
        if (outline) {
            stroke.color = alpha(Color.WHITE, Color.alpha(color) / 255f)
            stroke.strokeWidth = 0.22f
            c.drawPath(p, stroke)
        }
        fill.color = color
        c.drawPath(p, fill)
        c.restore()
    }

    /** Równo rozrzuca kolejne elementy po całym zakresie 0..1 (złoty podział). */
    private fun scatter(i: Int) = (i * 0.618034f + 0.3f) % 1f

    /** Wyskakiwanie z lekkim przestrzeleniem: 0 → 1.15 → 1. */
    private fun pop(age: Float): Float {
        val p = (age / 0.35f).coerceIn(0f, 1f) - 1
        return if (age <= 0) 0f else 1 + 2.2f * p * p * p + 1.2f * p * p
    }

    private fun alpha(color: Int, a: Float) =
        (color and 0xFFFFFF) or ((Color.alpha(color) * a.coerceIn(0f, 1f)).toInt() shl 24)

    companion object {
        const val BURST_S = 0.9f
        private const val YELLOW = 0xFFFFD23F.toInt()
        private const val PAW = 0xFF8A4A22.toInt()
        private const val CYAN = 0xFF4CD7F6.toInt()
        private const val NAVY = 0xFF22315C.toInt()
        private const val LIP_RED = 0xFFF0325A.toInt()
        private const val DARK_RED = 0xFF9C1236.toInt()
        private val HEARTS = intArrayOf(0xFFFF4D7D.toInt(), 0xFFFF7FA6.toInt(), 0xFFF0325A.toInt())
        private val CONFETTI = intArrayOf(0xFFFF5D5D.toInt(), YELLOW, 0xFF3ECF8E.toInt(), 0xFF4C9DFF.toInt(), 0xFFB57BFF.toInt(), 0xFFFF9F43.toInt())
    }
}
