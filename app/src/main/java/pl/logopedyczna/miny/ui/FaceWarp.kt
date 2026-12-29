package pl.logopedyczna.miny.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.sqrt

/** Lupa jak w śmiesznych filtrach: powiększa obraz wokół wybranych punktów, płynnie gasnąc ku brzegom. */
class FaceWarp {
    private class Bulge(val x: Float, val y: Float, val radius: Float, val strength: Float)

    private val bulges = ArrayList<Bulge>()
    private val verts = FloatArray((COLS + 1) * (ROWS + 1) * 2)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    fun clear() = bulges.clear()

    /** Powyżej [MAX_STRENGTH] obraz zacząłby się zawijać sam na siebie. */
    fun add(x: Float, y: Float, radius: Float, strength: Float) {
        if (strength > 0.005f && radius > 1f) bulges += Bulge(x, y, radius, strength.coerceAtMost(MAX_STRENGTH))
    }

    /**
     * Dokąd po zniekształceniu trafia punkt obrazu; [out] = x, y. Lupy działają po kolei, każda
     * na wyniku poprzedniej, więc nawet nachodząc na siebie nie zawiną obrazu.
     */
    fun map(x: Float, y: Float, out: FloatArray, offset: Int = 0) {
        var ox = x
        var oy = y
        for (b in bulges) {
            val dx = ox - b.x
            val dy = oy - b.y
            val t = sqrt(dx * dx + dy * dy) / b.radius
            if (t >= 1) continue
            val fall = (1 - t * t) * (1 - t * t)
            ox += dx * b.strength * fall
            oy += dy * b.strength * fall
        }
        out[offset] = ox
        out[offset + 1] = oy
    }

    fun draw(canvas: Canvas, bitmap: Bitmap) {
        if (bulges.isEmpty()) {
            canvas.drawBitmap(bitmap, 0f, 0f, paint)
            return
        }
        var i = 0
        for (row in 0..ROWS) for (col in 0..COLS) {
            map(bitmap.width * col / COLS.toFloat(), bitmap.height * row / ROWS.toFloat(), verts, i)
            i += 2
        }
        canvas.drawBitmapMesh(bitmap, COLS, ROWS, verts, 0, null, 0, paint)
    }

    companion object {
        const val MAX_STRENGTH = 1.2f
        private const val COLS = 48
        private const val ROWS = 64
    }
}
