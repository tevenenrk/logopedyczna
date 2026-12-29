package pl.logopedyczna.miny.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import pl.logopedyczna.miny.Exercise
import pl.logopedyczna.miny.detect.AnalyzedFrame
import pl.logopedyczna.miny.detect.FaceFrame
import pl.logopedyczna.miny.detect.Lm
import kotlin.math.hypot
import kotlin.math.max

/** Obraz z kamery na cały ekran razem z filtrem i animacjami. */
class StageView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    /** Sprężyna: filtr wyskakuje z lekkim odbiciem, zamiast pojawiać się skokowo. */
    private class Spring {
        var value = 0f
        private var velocity = 0f

        fun step(target: Float, dt: Float) {
            var left = dt
            while (left > 0) {
                val h = minOf(left, 0.008f)
                velocity += ((target - value) * 190f - velocity * 15f) * h
                value += velocity * h
                left -= h
            }
            if (value < 0) { value = 0f; velocity = 0f }
        }
    }

    private val springs = Array(Exercise.entries.size) { Spring() }
    private val hair = EinsteinHair()
    private val costumes = Costumes()
    private val warp = FaceWarp()
    private val rewards = RewardAnimation()
    private val spot = FaceSpot()
    private val toView = Matrix()
    private val lipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blushPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lipPath = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val pt = FloatArray(2)

    private var frame: AnalyzedFrame? = null
    private var active = Exercise.TONGUE
    private var target = 0f
    private var burstAt = NEVER
    private var rewardAt = NEVER
    private var rewardFor = Exercise.TONGUE
    private var rewardS = 0f
    private var lastDraw = 0L

    /** Zegar w ms; podmieniany w testach. */
    var clock: () -> Long = SystemClock::uptimeMillis

    fun show(frame: AnalyzedFrame) {
        this.frame = frame
        invalidate()
    }

    /** Jak mocno (0..1) ma być widoczny filtr danego ćwiczenia. */
    fun setEffect(exercise: Exercise, amount: Float) {
        active = exercise
        target = amount
    }

    fun playBurst() {
        burstAt = clock()
    }

    fun playReward(exercise: Exercise, durationMs: Float) {
        rewardFor = exercise
        rewardS = durationMs / 1000
        rewardAt = clock()
    }

    fun stopReward() {
        rewardAt = NEVER
    }

    override fun onDraw(canvas: Canvas) {
        val now = clock()
        val dt = if (lastDraw == 0L) 0f else ((now - lastDraw) / 1000f).coerceIn(0f, 0.1f)
        lastDraw = now
        for (e in Exercise.entries) springs[e.ordinal].step(if (e == active) target else 0f, dt)

        canvas.drawColor(Color.BLACK)
        val f = frame ?: return
        val scale = max(width / f.bitmap.width.toFloat(), height / f.bitmap.height.toFloat())
        toView.setScale(scale, scale)
        toView.postTranslate((width - f.bitmap.width * scale) / 2, (height - f.bitmap.height * scale) / 2)

        canvas.save()
        canvas.concat(toView)
        warp.clear()
        val face = f.face
        if (face != null) addBulges(face)
        warp.draw(canvas, f.bitmap)
        if (face != null) {
            drawBlush(canvas, face)
            drawLips(canvas, face)
            drawCostumes(canvas, face, now % 100_000 / 1000f)
            updateSpot(face, scale)
        }
        canvas.restore()

        val burst = (now - burstAt) / 1000f
        if (burstAt != NEVER) rewards.drawBurst(canvas, burst, spot)
        val reward = (now - rewardAt) / 1000f
        val rewarding = rewardAt != NEVER && reward < rewardS
        if (rewarding) rewards.draw(canvas, rewardFor, reward, rewardS, width.toFloat(), height.toFloat(), spot)

        val moving = springs.any { it.value > 0.01f } || target > 0
        if (moving || rewarding || (burstAt != NEVER && burst < RewardAnimation.BURST_S)) postInvalidateOnAnimation()
    }

    private fun drawCostumes(c: Canvas, f: FaceFrame, t: Float) {
        for (e in Exercise.entries) {
            val amount = springs[e.ordinal].value
            if (amount < 0.02f) continue
            when (e) {
                Exercise.TONGUE -> hair.draw(c, f, amount, t)
                Exercise.PUCKER, Exercise.PUFF -> Unit // te zniekształcają sam obraz
                Exercise.SMILE -> costumes.movieStar(c, f, amount, t)
                Exercise.NOSE -> costumes.frog(c, f, amount, t)
                Exercise.TEETH -> costumes.lion(c, f, amount, t)
                Exercise.UPPER_LIP -> costumes.rabbit(c, f, amount, t)
                Exercise.LOWER_LIP -> costumes.bulldog(c, f, amount, t)
            }
        }
    }

    private fun faceWidth(f: FaceFrame) =
        hypot(f.x[Lm.TEMPLE_R] - f.x[Lm.TEMPLE_L], f.y[Lm.TEMPLE_R] - f.y[Lm.TEMPLE_L])

    private fun addBulges(f: FaceFrame) {
        val w = faceWidth(f)
        val mouth = springs[Exercise.PUCKER.ordinal].value
        warp.add(
            (f.x[Lm.MOUTH_L] + f.x[Lm.MOUTH_R]) / 2, (f.y[Lm.MOUTH_L] + f.y[Lm.MOUTH_R]) / 2,
            w * 0.46f, mouth * 1.1f,
        )
        val puff = springs[Exercise.PUFF.ordinal].value
        val lx = cheek(f.x, Lm.MOUTH_L, 58)
        val ly = cheek(f.y, Lm.MOUTH_L, 58)
        val rx = cheek(f.x, Lm.MOUTH_R, 288)
        val ry = cheek(f.y, Lm.MOUTH_R, 288)
        // Policzki stykają się dokładnie na środku twarzy, a trzecia lupa rozpycha cały jej dół.
        val r = hypot(rx - lx, ry - ly) / 2
        warp.add(lx, ly, r, puff * 1.05f)
        warp.add(rx, ry, r, puff * 1.05f)
        warp.add((lx + rx) / 2, (ly + ry) / 2, w * 0.95f, puff * 0.42f)
    }

    /** Środek policzka leży między kącikiem ust a krawędzią żuchwy. */
    private fun cheek(v: FloatArray, corner: Int, jaw: Int) = v[corner] * 0.35f + v[jaw] * 0.65f

    private fun drawLips(c: Canvas, f: FaceFrame) {
        val amount = springs[Exercise.PUCKER.ordinal].value
        if (amount < 0.02f) return
        lipPath.rewind()
        for (ring in arrayOf(Lm.LIPS_OUTER, Lm.LIPS_INNER)) {
            ring.forEachIndexed { i, p ->
                warp.map(f.x[p], f.y[p], pt)
                if (i == 0) lipPath.moveTo(pt[0], pt[1]) else lipPath.lineTo(pt[0], pt[1])
            }
            lipPath.close()
        }
        lipPaint.color = Color.argb((amount.coerceAtMost(1f) * 120).toInt(), 235, 10, 70)
        c.drawPath(lipPath, lipPaint)
    }

    private fun drawBlush(c: Canvas, f: FaceFrame) {
        val amount = springs[Exercise.PUFF.ordinal].value
        if (amount < 0.02f) return
        val r = faceWidth(f) * 0.24f * amount
        for ((corner, jaw) in listOf(Lm.MOUTH_L to 58, Lm.MOUTH_R to 288)) {
            warp.map(cheek(f.x, corner, jaw), cheek(f.y, corner, jaw), pt)
            val (x, y) = pt
            blushPaint.shader = RadialGradient(x, y, r, Color.argb(140, 255, 70, 90), Color.argb(0, 255, 70, 90), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, blushPaint)
        }
    }

    private fun updateSpot(f: FaceFrame, scale: Float) {
        pt[0] = (f.x[Lm.TEMPLE_L] + f.x[Lm.TEMPLE_R]) / 2
        pt[1] = (f.y[Lm.TEMPLE_L] + f.y[Lm.TEMPLE_R]) / 2
        toView.mapPoints(pt)
        spot.x = pt[0]
        spot.y = pt[1]
        pt[0] = (f.x[Lm.MOUTH_L] + f.x[Lm.MOUTH_R]) / 2
        pt[1] = (f.y[Lm.MOUTH_L] + f.y[Lm.MOUTH_R]) / 2
        toView.mapPoints(pt)
        spot.mouthX = pt[0]
        spot.mouthY = pt[1]
        spot.size = faceWidth(f) * scale
    }

    private companion object {
        const val NEVER = -1L
    }
}
