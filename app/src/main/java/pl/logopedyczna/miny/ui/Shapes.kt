package pl.logopedyczna.miny.ui

import android.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Kształty o rozmiarze mniej więcej od -1 do 1, do skalowania na płótnie. */
object Shapes {
    val star = Path().apply {
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) 1f else 0.48f
            val a = (-PI / 2 + i * PI / 5).toFloat()
            if (i == 0) moveTo(cos(a) * r, sin(a) * r) else lineTo(cos(a) * r, sin(a) * r)
        }
        close()
    }
    val heart = Path().apply {
        moveTo(0f, 0.95f)
        cubicTo(-1.5f, -0.15f, -0.95f, -1.15f, 0f, -0.45f)
        cubicTo(0.95f, -1.15f, 1.5f, -0.15f, 0f, 0.95f)
        close()
    }
    val bolt = Path().apply {
        moveTo(0.15f, -1f); lineTo(-0.5f, 0.15f); lineTo(-0.05f, 0.15f)
        lineTo(-0.2f, 1f); lineTo(0.5f, -0.25f); lineTo(0.05f, -0.25f); close()
    }
    val lips = Path().apply {
        moveTo(-1f, 0f)
        cubicTo(-0.6f, -0.35f, -0.35f, -0.75f, 0f, -0.42f)
        cubicTo(0.35f, -0.75f, 0.6f, -0.35f, 1f, 0f)
        cubicTo(0.55f, 0.85f, -0.55f, 0.85f, -1f, 0f)
        close()
    }
}
