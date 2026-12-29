package pl.logopedyczna.miny

import android.app.AlertDialog
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import pl.logopedyczna.miny.detect.AnalyzedFrame
import java.io.File

/** Dorosły dodaje osobę i uczy apkę min, klikając w prawdziwy ekran; kamerę zastępują twarze testowe. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "pl-w411dp-h891dp-xhdpi", application = Application::class)
class TeachingScreenTest {
    private val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
    private var time = 1000L

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun show(pose: String, ms: Int) {
        val bmp = Fixtures.image("jasna-prosto-$pose")
        val face = Fixtures.face("jasna-prosto-$pose", bmp)
        repeat(ms / 33) {
            time += 33
            activity.onFrame(AnalyzedFrame(bmp, face, activity.detector.update(face, time), time))
        }
        idle()
    }

    private fun text(id: Int) = activity.findViewById<TextView>(id).text.toString()
    private fun click(id: Int) { assertTrue(activity.findViewById<View>(id).performClick()); idle() }

    private fun save(view: View, name: String) {
        val b = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File("build/podglad").mkdirs()
        File("build/podglad/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `dorosly dodaje osobe, uczy umianych min i pomija reszte`() {
        activity.findViewById<View>(R.id.permission_panel).visibility = View.GONE
        click(R.id.settings)
        val first = ShadowDialog.getLatestDialog()
        first.findViewById<View>(R.id.teach).performClick(); idle()
        val nameDialog = ShadowDialog.getLatestDialog() as AlertDialog
        findEdit(nameDialog.window!!.decorView)!!.setText("Zosia")
        nameDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); idle()

        val settings = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(settings.isShowing && settings !== first && !first.isShowing)
        assertEquals("Naucz apkę min: Zosia", settings.findViewById<TextView>(R.id.teach).text.toString())
        save(settings.window!!.decorView, "c1-ustawienia")
        settings.findViewById<View>(R.id.teach).performClick(); idle()

        assertFalse("bez zwykłej buzi nie ma czego uczyć", activity.findViewById<View>(R.id.teach_primary).isEnabled)
        show("neutral", 1500)
        show("jezyk", 500)
        save(activity.window.decorView, "c2-nauka")
        click(R.id.teach_primary)
        show("jezyk", 1100)
        assertEquals("Dziubek", text(R.id.title))

        show("dziubek", 500)
        save(activity.window.decorView, "c4-dziubek")
        show("neutral2", 700)
        click(R.id.teach_primary)
        show("neutral2", 1100)
        assertEquals(activity.getString(R.string.teach_weak), text(R.id.teach_help))
        repeat(3) { click(R.id.teach_secondary) }
        assertEquals("Podstawowe miny gotowe!", text(R.id.teach_text))
        save(activity.window.decorView, "c3-podstawowe")
        click(R.id.teach_secondary)
        assertEquals("Język do nosa", text(R.id.title))
        click(R.id.teach_close)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.teach_panel).visibility)

        val saved = Settings(activity.getSharedPreferences("ustawienia", 0))
        assertEquals("Zosia", saved.active?.name)
        assertEquals(LevelKind.LEARNED, saved.levelKind(Exercise.TONGUE))
        assertEquals(LevelKind.EASY_START, saved.levelKind(Exercise.PUCKER))
        assertEquals(saved.level(Exercise.TONGUE), activity.detector.levels[Exercise.TONGUE.ordinal], 0f)
        assertEquals(Settings.EASY_START, activity.detector.levels[Exercise.PUCKER.ordinal], 0f)

        // I od razu da się ćwiczyć.
        show("neutral2", 700)
        show("jezyk", 1200)
        assertEquals(Exercise.TONGUE.release, text(R.id.message))
    }

    private fun findEdit(v: View): EditText? = when (v) {
        is EditText -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findEdit(v.getChildAt(it)) }
        else -> null
    }
}
