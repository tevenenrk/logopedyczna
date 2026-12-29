package pl.logopedyczna.miny.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.ceil
import kotlin.math.min

/** Gwiazdki: ile powtórzeń już zrobione. */
class StarsView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private var done = 0
    private var goal = 3
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun set(done: Int, goal: Int) {
        if (this.done == done && this.goal == goal) return
        this.done = done
        this.goal = goal
        contentDescription = "Powtórzenia: $done z $goal"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val rows = if (goal > 5) 2 else 1
        val perRow = ceil(goal / rows.toFloat()).toInt()
        val cell = min(width / perRow.toFloat(), height / rows.toFloat())
        for (i in 0 until goal) {
            val row = i / perRow
            val inRow = min(perRow, goal - row * perRow)
            canvas.save()
            canvas.translate(width / 2f + (i % perRow - (inRow - 1) / 2f) * cell, height / 2f + (row - (rows - 1) / 2f) * cell)
            canvas.scale(cell * 0.46f, cell * 0.46f)
            paint.color = if (i < done) 0xFFFFC21A.toInt() else 0xFFDDE2EE.toInt()
            canvas.drawPath(Shapes.star, paint)
            canvas.restore()
        }
    }
}
