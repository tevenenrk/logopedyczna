package pl.logopedyczna.miny

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.content.FileProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import pl.logopedyczna.miny.calibration.Calibration
import pl.logopedyczna.miny.calibration.CalibrationStore
import pl.logopedyczna.miny.calibration.Pose
import pl.logopedyczna.miny.detect.AnalyzedFrame
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs

/** Dwoje dorosłych pokazuje miny, a z telefonu wychodzi pakiet; kamerę zastępują twarze testowe. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "pl-w411dp-h891dp-xhdpi", application = Application::class)
class CalibrationTest {
    private val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
    private val store = CalibrationStore(File(activity.filesDir, "kalibracja"))
    private var time = 1000L

    private val images = mapOf(
        Pose.NEUTRAL to "neutral", Pose.OPEN to "otwarte", Pose.PUFF_LIGHT to "policzki", Pose.PUFF_FULL to "policzki",
        Pose.DOWN_LIGHT to "jezyk_maly", Pose.DOWN_FULL to "jezyk", Pose.UP_LIGHT to "nos", Pose.UP_FULL to "nos",
        Pose.TEETH to "zeby", Pose.PUCKER to "dziubek", Pose.SMILE to "usmiech",
        Pose.UPPER_LIP to "gorna", Pose.LOWER_LIP to "dolna", Pose.NEUTRAL_END to "neutral2",
    )

    /** FileProvider pamięta katalogi na cały proces, a Robolectric daje każdemu testowi nowe. */
    @Before
    fun forgetPreviousDirectories() {
        val cache = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
        (cache.get(null) as MutableMap<*, *>).clear()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun show(name: String, ms: Int, faceVisible: Boolean = true) {
        val bmp = Fixtures.image(name)
        val face = if (faceVisible) Fixtures.face(name, bmp) else null
        repeat(ms / 100) {
            time += 100
            activity.onFrame(AnalyzedFrame(bmp, face, face?.let { activity.detector.update(it, time) }, time))
        }
        idle()
    }

    private fun view(id: Int): View = activity.findViewById(id)
    private fun text(id: Int) = (view(id) as TextView).text.toString()
    private fun click(id: Int) {
        assertTrue(view(id).isEnabled)
        view(id).performClick(); idle()
    }

    private fun dialogClick(id: Int) { ShadowDialog.getLatestDialog().findViewById<View>(id).performClick(); idle() }

    private fun save(view: View, name: String) {
        val b = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File("build/podglad").mkdirs()
        File("build/podglad/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openCalibration() {
        view(R.id.permission_panel).visibility = View.GONE
        click(R.id.settings)
        dialogClick(R.id.calibration)
    }

    /** Pakiet powstaje w tle; po nim Android ma zapytać, czym go wysłać. */
    private fun waitForChooser(): Intent {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            shadowOf(activity.application).nextStartedActivity?.let { if (it.action == Intent.ACTION_CHOOSER) return it }
            check(System.currentTimeMillis() < end) { "pakiet nie powstał" }
            Thread.sleep(20); idle()
        }
    }

    @Test
    fun `dwie osoby, wszystkie miny, a w pakiecie kazde zdjecie przy swojej minie i osobie`() {
        openCalibration()
        assertEquals("bez zdjęć nie ma czego wysyłać", View.GONE, ShadowDialog.getLatestDialog().findViewById<View>(R.id.calib_package).visibility)
        dialogClick(R.id.calib_new)
        assertFalse("bez twarzy nie da się zacząć", view(R.id.teach_primary).isEnabled)

        for ((nr, person) in listOf("jasna-prosto", "ciemna-obrot").withIndex()) {
            for (pose in Pose.entries) {
                val img = "$person-${images[pose]}"
                show(img, 200)
                assertEquals("Osoba ${nr + 1}, mina ${pose.ordinal + 1} z 14", text(R.id.teach_title))
                assertEquals(pose.hint, text(R.id.teach_text))
                if (nr == 0 && pose == Pose.UP_FULL) save(activity.window.decorView, "d1-mina")
                click(R.id.teach_primary)
                show(img, 1500)
                assertEquals("2", text(R.id.countdown))
                if (nr == 0 && pose == Pose.UP_FULL) save(activity.window.decorView, "d2-odliczanie")
                show(img, 2500)
                assertEquals(Calibration.SHOTS, (view(R.id.calib_thumbs) as ViewGroup).childCount)
                if (nr == 0 && pose == Pose.UP_FULL) save(activity.window.decorView, "d3-podglad")
                click(R.id.teach_primary)
            }
            assertEquals("Gotowe, dziękuję!", text(R.id.teach_text))
            if (nr == 0) { save(activity.window.decorView, "d4-koniec"); click(R.id.teach_primary) } else click(R.id.teach_secondary)
        }
        assertEquals(View.VISIBLE, view(R.id.settings).visibility)
        assertEquals(listOf(1, 2), store.people)
        save(ShadowDialog.getLatestDialog().window!!.decorView, "d5-pakiet")

        dialogClick(R.id.calib_send)
        val chooser = waitForChooser()
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content://pl.logopedyczna.miny.pakiety/pakiet/miny-kalibracja.zip", uri.toString())
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)

        val pack = File(activity.cacheDir, "pakiet/miny-kalibracja.zip")
        println("PAKIET ${pack.length() / 1024} kB")
        ZipFile(pack).use { zip ->
            val names = zip.entries().toList().map { it.name }.toSet()
            val expected = (1..2).flatMap { p -> Pose.entries.flatMap { pose -> (1..3).flatMap { n ->
                listOf("miny/osoba-$p/${pose.id}-$n.jpg", "miny/osoba-$p/${pose.id}-$n.txt")
            } } }.toSet()
            assertEquals(expected, names)
            // Opis z pakietu wskazuje na zdjęciu to samo miejsce, co na oryginalnej klatce.
            for ((p, person) in listOf(1 to "jasna-prosto", 2 to "ciemna-obrot")) for (pose in Pose.entries) {
                val base = "miny/osoba-$p/${pose.id}-2"
                val photo = zip.getInputStream(zip.getEntry("$base.jpg")).use { BitmapFactory.decodeStream(it) }
                val face = Fixtures.parse(zip.getInputStream(zip.getEntry("$base.txt")).bufferedReader().readLines(), photo)
                val whole = Fixtures.face("$person-${images[pose]}")
                assertEquals(478, face.x.size)
                for (i in intArrayOf(1, 33, 152, 50)) {
                    val a = face.pixel(face.x[i].toInt(), face.y[i].toInt())
                    val b = whole.pixel(whole.x[i].toInt(), whole.y[i].toInt())
                    for (s in intArrayOf(0, 8, 16)) assertTrue("$base punkt $i", abs((a shr s and 255) - (b shr s and 255)) < 40)
                }
            }
        }
    }

    @Test
    fun `mozna pominac, powtorzyc, przerwac i dokonczyc pozniej, a potem usunac`() {
        openCalibration()
        dialogClick(R.id.calib_new)
        show("jasna-prosto-neutral", 200)
        click(R.id.teach_primary)
        show("jasna-prosto-neutral", 4000)
        val before = store.photos(1, Pose.NEUTRAL).map { it.length() }
        click(R.id.teach_secondary) // powtórz
        show("jasna-prosto-usmiech", 4000)
        val after = store.photos(1, Pose.NEUTRAL).map { it.length() }
        assertEquals(3, after.size)
        assertTrue("powtórka zastępuje stare zdjęcia", before != after)
        click(R.id.teach_primary)
        show("jasna-prosto-otwarte", 100)
        click(R.id.teach_secondary) // pomiń

        // Telefon gubi twarz w trakcie miny: zdjęcia i tak mają powstać.
        show("jasna-prosto-policzki", 100)
        click(R.id.teach_primary)
        show("jasna-prosto-policzki", 1000)
        show("jasna-prosto-policzki", 3000, faceVisible = false)
        val lost = store.photos(1, Pose.PUFF_LIGHT)
        assertEquals(3, lost.size)
        assertEquals("# brak twarzy\n", File(lost[0].path.replace(".jpg", ".txt")).readText())
        click(R.id.teach_close)
        assertEquals(View.VISIBLE, view(R.id.next).visibility)

        openCalibration()
        val row = (ShadowDialog.getLatestDialog().findViewById<View>(R.id.calib_people) as ViewGroup).getChildAt(0)
        assertEquals("Osoba 1: 2 z 14 min", row.findViewById<TextView>(R.id.calib_person).text.toString())
        row.findViewById<Button>(R.id.calib_continue).performClick(); idle()
        assertEquals("wraca do pominiętej miny", Pose.OPEN.hint, text(R.id.teach_text))
        assertEquals("Osoba 1, mina 1 z 12", text(R.id.teach_title))
        click(R.id.teach_close)

        val pack = File(activity.cacheDir, "pakiet/miny-kalibracja.zip")
        openCalibration()
        dialogClick(R.id.calib_send)
        waitForChooser()
        assertTrue(pack.exists())
        dialogClick(R.id.calib_remove_all)
        (ShadowDialog.getLatestDialog() as android.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); idle()
        assertTrue(store.isEmpty)
        assertFalse("gotowy pakiet też znika", pack.exists())
    }

    @Test
    fun `odliczanie trwa trzy sekundy i konczy sie trzema zdjeciami`() {
        val c = Calibration(1, listOf(Pose.PUFF_FULL))
        assertNull(c.onFrame(5000))
        c.start()
        assertEquals(3, c.secondsLeft)
        val shots = (1..60).mapNotNull { t -> c.onFrame(100)?.let { t * 100 to it } }
        assertEquals(listOf(3000 to 1, 3400 to 2, 3800 to 3), shots)
        assertEquals(Calibration.Phase.REVIEW, c.phase)
        c.next()
        assertEquals(Calibration.Phase.DONE, c.phase)
        assertNull(c.pose)
    }
}
