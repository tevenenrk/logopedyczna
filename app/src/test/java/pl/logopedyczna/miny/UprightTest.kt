package pl.logopedyczna.miny

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.logopedyczna.miny.detect.drawUpright

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class UprightTest {
    /** Obraz 80x60 z kolorowymi narożnikami, białym środkiem i dopełnieniem wiersza do 96 pikseli. */
    private fun sensorImage() = Bitmap.createBitmap(96, 60, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b)
        c.drawColor(Color.BLACK)
        fun box(x: Int, y: Int, color: Int) = c.drawRect(x.toFloat(), y.toFloat(), x + 20f, y + 20f, Paint().apply { this.color = color })
        box(0, 0, Color.RED)
        box(60, 0, Color.GREEN)
        box(60, 40, Color.BLUE)
        box(0, 40, Color.YELLOW)
        box(30, 20, Color.WHITE)
        c.drawRect(80f, 0f, 96f, 60f, Paint().apply { color = Color.MAGENTA })
    }

    /** Kolory narożników zgodnie z ruchem zegara od lewego górnego, na końcu środek. */
    private fun corners(rotation: Int, mirror: Boolean): List<Int> {
        val sideways = rotation % 180 != 0
        val out = Bitmap.createBitmap(if (sideways) 60 else 80, if (sideways) 80 else 60, Bitmap.Config.ARGB_8888)
        drawUpright(sensorImage(), 80, 60, rotation, mirror, out)
        val w = out.width
        val h = out.height
        return listOf(out.getPixel(3, 3), out.getPixel(w - 4, 3), out.getPixel(w - 4, h - 4), out.getPixel(3, h - 4), out.getPixel(w / 2, h / 2))
    }

    @Test
    fun `obraz jest obrocony, odbity i wycentrowany`() {
        val (r, g, b, y) = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val w = Color.WHITE
        assertEquals(listOf(r, g, b, y, w), corners(0, false))
        assertEquals(listOf(y, r, g, b, w), corners(90, false))
        assertEquals(listOf(b, y, r, g, w), corners(180, false))
        assertEquals(listOf(g, b, y, r, w), corners(270, false))
        assertEquals("typowy przedni aparat", listOf(b, g, r, y, w), corners(270, true))
    }
}
