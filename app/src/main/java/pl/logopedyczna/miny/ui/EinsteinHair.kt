package pl.logopedyczna.miny.ui

import android.graphics.Bitmap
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
import kotlin.math.sin
import kotlin.random.Random

/**
 * Siwa, rozczochrana czupryna, brwi i wąsy. Kosmyki rysujemy raz do bitmapy, a potem tylko
 * rozciągamy ją siatką: tak włosy wyrastają i falują, a telefon się nie męczy.
 * Jednostka = szerokość twarzy między skroniami, środek układu = punkt między skroniami.
 */
class EinsteinHair {
    private val hair = Bitmap.createBitmap(HAIR_W, HAIR_H, Bitmap.Config.ARGB_8888)
    private val brow = Bitmap.createBitmap(180, 100, Bitmap.Config.ARGB_8888)
    private val moustache = Bitmap.createBitmap(300, 130, Bitmap.Config.ARGB_8888)
    private val verts = FloatArray((COLS + 1) * (ROWS + 1) * 2)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private val strandPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strandPath = Path()

    init {
        paintHair()
        paintBrow()
        paintMoustache()
    }

    fun draw(canvas: Canvas, f: FaceFrame, amount: Float, timeS: Float) {
        if (amount <= 0.01f) return
        val dx = f.x[Lm.TEMPLE_R] - f.x[Lm.TEMPLE_L]
        val dy = f.y[Lm.TEMPLE_R] - f.y[Lm.TEMPLE_L]
        val unit = hypot(dx, dy)
        val roll = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
        paint.alpha = (amount * 2.5f).coerceIn(0f, 1f).times(255).toInt()

        canvas.save()
        canvas.translate((f.x[Lm.TEMPLE_L] + f.x[Lm.TEMPLE_R]) / 2, (f.y[Lm.TEMPLE_L] + f.y[Lm.TEMPLE_R]) / 2)
        canvas.rotate(roll)
        canvas.scale(unit, unit)
        var i = 0
        for (row in 0..ROWS) for (col in 0..COLS) {
            val x = (col / COLS.toFloat() - 0.5f) * HAIR_UNITS_W
            val y = row / ROWS.toFloat() * HAIR_UNITS_H - HAIR_TOP
            // Im dalej od głowy, tym mocniej kosmyk się wydłuża i kołysze.
            val r = hypot(x, y)
            val out = ((r - 0.5f) / 0.6f).coerceIn(0f, 1f)
            val grow = 1 - out * (1 - amount) * 0.65f
            val sway = out * out * 0.035f
            verts[i++] = x * grow + sin(timeS * 3.1f + y * 5) * sway
            verts[i++] = y * grow + sin(timeS * 4.3f + x * 6) * sway * 0.7f
        }
        canvas.drawBitmapMesh(hair, COLS, ROWS, verts, 0, null, 0, paint)
        canvas.restore()

        val pop = amount.coerceIn(0f, 1.25f)
        val lift = sin(timeS * 5) * 0.012f * unit
        sprite(canvas, brow, mid(f.x, Lm.BROW_L), mid(f.y, Lm.BROW_L) + lift, unit * 0.42f * pop, roll, true)
        sprite(canvas, brow, mid(f.x, Lm.BROW_R), mid(f.y, Lm.BROW_R) + lift, unit * 0.42f * pop, roll, false)
        // Wąsy tuż pod nosem, żeby nie zasłaniały języka.
        val mx = f.x[Lm.NOSE_BASE] * 0.6f + f.x[Lm.LIP_TOP] * 0.4f
        val my = f.y[Lm.NOSE_BASE] * 0.6f + f.y[Lm.LIP_TOP] * 0.4f
        sprite(canvas, moustache, mx, my, unit * 0.46f * pop, roll, false)
    }

    private fun mid(v: FloatArray, ends: IntArray) = (v[ends[0]] + v[ends[1]]) / 2

    private fun sprite(c: Canvas, b: Bitmap, x: Float, y: Float, width: Float, roll: Float, flip: Boolean) {
        c.save()
        c.translate(x, y)
        c.rotate(roll)
        val s = width / b.width
        c.scale(if (flip) -s else s, s)
        c.drawBitmap(b, -b.width / 2f, -b.height / 2f, paint)
        c.restore()
    }

    private fun paintHair() {
        val rnd = Random(1879)
        val c = Canvas(hair)
        c.scale(HAIR_W / HAIR_UNITS_W, HAIR_H / HAIR_UNITS_H)
        c.translate(HAIR_UNITS_W / 2, HAIR_TOP)
        // Trzy warstwy od ciemnej do jasnej dają wrażenie gęstej czupryny.
        for (layer in 0..2) repeat(620) {
            val a = (-PI + (rnd.nextFloat() * 1.24f - 0.12f) * PI).toFloat()
            val side = kotlin.math.abs(cos(a))
            val depth = rnd.nextFloat()
            val rx = 0.49f + 0.13f * depth
            val ry = 0.43f + 0.25f * depth
            val x0 = cos(a) * rx
            val y0 = sin(a) * ry
            val length = (0.20f + 0.26f * rnd.nextFloat()) * (0.8f + 0.55f * side) * (1.08f - layer * 0.12f)
            val dir = a + (rnd.nextFloat() - 0.5f) * 0.9f
            strand(c, rnd, x0, y0, dir, length, 0.024f, grey(rnd, 150 + layer * 38))
        }
    }

    private fun paintBrow() {
        val rnd = Random(7)
        val c = Canvas(brow)
        repeat(110) {
            val t = rnd.nextFloat()
            val x = 25 + t * 120
            val y = 66 - sin(t * PI.toFloat()) * 18 + rnd.nextFloat() * 12
            strand(c, rnd, x, y, -1.25f + t * 0.95f + rnd.nextFloat() * 0.4f, 24 + rnd.nextFloat() * 20, 6f, grey(rnd, 195 + it / 4))
        }
    }

    private fun paintMoustache() {
        val rnd = Random(3)
        val c = Canvas(moustache)
        repeat(260) {
            val side = if (it % 2 == 0) 1 else -1
            val t = rnd.nextFloat()
            val x = 150 + side * t * 85
            val y = 32 + t * 20 + rnd.nextFloat() * 16
            val down = PI.toFloat() / 2 - side * (0.35f + t * 0.75f)
            strand(c, rnd, x, y, down, 32 + rnd.nextFloat() * 20, 7f, grey(rnd, 170 + it / 4))
        }
    }

    /** Kosmyk: zwężający się na obu końcach, lekko pokręcony kształt. */
    private fun strand(c: Canvas, rnd: Random, x: Float, y: Float, dir: Float, length: Float, width: Float, color: Int) {
        val bend = (rnd.nextFloat() - 0.5f) * 1.1f
        val mx = x + cos(dir) * length * 0.55f
        val my = y + sin(dir) * length * 0.55f
        val ex = mx + cos(dir + bend) * length * 0.45f
        val ey = my + sin(dir + bend) * length * 0.45f
        val nx = -sin(dir) * width
        val ny = cos(dir) * width
        strandPath.rewind()
        strandPath.moveTo(x, y)
        strandPath.quadTo(mx + nx, my + ny, ex, ey)
        strandPath.quadTo(mx - nx, my - ny, x, y)
        strandPath.close()
        strandPaint.color = color
        c.drawPath(strandPath, strandPaint)
    }

    private fun grey(rnd: Random, base: Int): Int {
        val v = (base + rnd.nextInt(-22, 23)).coerceIn(0, 252)
        return Color.rgb(v, v, (v + 3).coerceAtMost(255))
    }

    private companion object {
        const val HAIR_UNITS_W = 2.6f
        const val HAIR_UNITS_H = 1.9f
        const val HAIR_TOP = 1.3f
        const val HAIR_W = 1040
        const val HAIR_H = 760
        const val COLS = 16
        const val ROWS = 12
    }
}
