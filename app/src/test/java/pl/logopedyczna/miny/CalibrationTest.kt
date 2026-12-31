package pl.logopedyczna.miny

import android.app.AlertDialog
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.FileProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import pl.logopedyczna.miny.calibration.Burst
import pl.logopedyczna.miny.calibration.CalibrationStore
import pl.logopedyczna.miny.calibration.PackageSaver
import pl.logopedyczna.miny.calibration.Pose
import pl.logopedyczna.miny.detect.AnalyzedFrame
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs

/** Dorośli robią zdjęcia min, a z telefonu wychodzi pakiet; kamerę zastępują twarze testowe. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "pl-w411dp-h891dp-xhdpi", application = Application::class)
class CalibrationTest {
    private val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
    private val store = CalibrationStore(File(activity.filesDir, "kalibracja"))
    private var time = 1000L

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

    private fun save(view: View, name: String) {
        val b = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File("build/podglad").mkdirs()
        File("build/podglad/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openCalibration() {
        view(R.id.permission_panel).visibility = View.GONE
        click(R.id.settings)
        ShadowDialog.getLatestDialog().findViewById<View>(R.id.calibration).performClick(); idle()
    }

    private fun chip(p: Pose) = (view(R.id.calib_poses) as ViewGroup).getChildAt(p.ordinal) as TextView
    private fun choose(p: Pose) { chip(p).performClick(); idle() }
    private fun choosePerson(position: Int) {
        val spinner = view(R.id.calib_person) as Spinner
        // Robolectric nie rozkłada listy, więc wołamy to, co woła wybór z listy.
        spinner.onItemSelectedListener!!.onItemSelected(spinner, null, position, 0); idle()
    }
    private fun message() = ShadowDialog.getLatestDialog().findViewById<TextView>(android.R.id.message).text.toString()

    private fun waitForSaved() {
        val end = System.currentTimeMillis() + 20_000
        while (!text(R.id.calib_save).startsWith("Zapisz pakiet")) {
            check(System.currentTimeMillis() < end) { "pakiet nie powstał" }
            Thread.sleep(20); idle()
        }
    }

    @Test
    fun `dowolna osoba i mina w dowolnej kolejnosci, bez oceniania, a w pakiecie wszystko na swoim miejscu`() {
        openCalibration()
        assertTrue(message().contains("Apka nie ocenia miny"))
        ShadowDialog.getLatestDialog().dismiss(); idle()
        assertFalse("bez zdjęć nie ma czego zapisywać", view(R.id.calib_save).isEnabled)

        // Osoba 1: policzki dwa razy, potem język. Inna mina niż wybrana też przechodzi: apka nie ocenia.
        show("jasna-prosto-policzki", 200)
        choose(Pose.PUFF_FULL)
        save(activity.window.decorView, "d1-mina")
        click(R.id.calib_shoot)
        show("jasna-prosto-policzki", 1500)
        save(activity.window.decorView, "d2-odliczanie")
        assertEquals("2", text(R.id.countdown))
        show("jasna-prosto-policzki", 2500)
        click(R.id.calib_shoot); show("jasna-prosto-policzki", 4000)
        assertEquals("Policzki mocno · 6", chip(Pose.PUFF_FULL).text.toString())
        choose(Pose.DOWN_FULL)
        click(R.id.calib_shoot); show("jasna-prosto-neutral", 4000)
        assertEquals("Język w dół, mocno · 3", chip(Pose.DOWN_FULL).text.toString())

        // Osoba 2: telefon nie widzi twarzy, a zdjęcia i tak powstają.
        choosePerson(1)
        assertEquals("Policzki mocno", chip(Pose.PUFF_FULL).text.toString())
        choose(Pose.UP_FULL)
        click(R.id.calib_shoot); show("ciemna-obrot-nos", 4000, faceVisible = false)
        save(activity.window.decorView, "d3-druga-osoba")

        // Powrót do osoby 1 pokazuje jej zdjęcia, a kolejne się dokładają.
        choosePerson(0)
        assertEquals("Policzki mocno · 6", chip(Pose.PUFF_FULL).text.toString())
        choose(Pose.OPEN)
        click(R.id.calib_shoot); show("jasna-prosto-otwarte", 4000)
        click(R.id.calib_undo)
        assertEquals("cofnięta seria znika", "Otwarta buzia", chip(Pose.OPEN).text.toString())
        assertFalse(view(R.id.calib_undo).isEnabled)

        click(R.id.calib_save)
        waitForSaved()
        assertTrue(message(), message().startsWith("Zapisany w telefonie, w Pobrane/SmieszneMiny"))
        save(ShadowDialog.getLatestDialog().window!!.decorView, "d4-pakiet")

        val pack = File(activity.cacheDir, "pakiet").listFiles()!!.single()
        val expected = (1..6).map { "miny/osoba-1/04-policzki-mocno-$it" } + (1..3).map { "miny/osoba-1/06-jezyk-dol-mocno-$it" } +
            (1..3).map { "miny/osoba-2/08-jezyk-gora-mocno-$it" }
        ZipFile(pack).use { zip ->
            assertEquals(expected.flatMap { listOf("$it.jpg", "$it.txt") }.toSet(), zip.entries().toList().map { it.name }.toSet())
            fun lines(n: String) = zip.getInputStream(zip.getEntry(n)).bufferedReader().readLines()
            assertEquals(listOf("# brak twarzy"), lines("miny/osoba-2/08-jezyk-gora-mocno-1.txt"))
            // Opis wskazuje na wyciętym zdjęciu to samo miejsce, co na całej klatce.
            for ((base, img) in listOf("04-policzki-mocno-5" to "jasna-prosto-policzki", "06-jezyk-dol-mocno-2" to "jasna-prosto-neutral")) {
                val photo = zip.getInputStream(zip.getEntry("miny/osoba-1/$base.jpg")).use { BitmapFactory.decodeStream(it) }
                val face = Fixtures.parse(lines("miny/osoba-1/$base.txt"), photo)
                val whole = Fixtures.face(img)
                assertEquals(478, face.x.size)
                for (i in intArrayOf(1, 33, 152, 50)) {
                    val a = face.pixel(face.x[i].toInt(), face.y[i].toInt())
                    val b = whole.pixel(whole.x[i].toInt(), whole.y[i].toInt())
                    for (s in intArrayOf(0, 8, 16)) assertTrue("$base punkt $i", abs((a shr s and 255) - (b shr s and 255)) < 40)
                }
            }
        }

        // Wysyłanie prosto z okna.
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); idle()
        var chooser: Intent
        do { chooser = shadowOf(activity.application).nextStartedActivity } while (chooser.action != Intent.ACTION_CHOOSER)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content://pl.logopedyczna.miny.pakiety/pakiet/${pack.name}", uri.toString())

        // Zamknięcie wraca do ćwiczeń, a zdjęcia czekają na następny raz.
        click(R.id.calib_close)
        assertEquals(View.VISIBLE, view(R.id.next).visibility)
        assertEquals(View.VISIBLE, view(R.id.card).visibility)
        openCalibration()
        assertEquals(listOf(1, 2), store.people)
        assertEquals("Język w górę, mocno · 3", chip(Pose.UP_FULL).text.toString())
        for (left in listOf(listOf(1), emptyList())) {
            click(R.id.calib_remove)
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); idle()
            assertEquals(left, store.people)
        }
        assertFalse("gotowy pakiet też znika z apki", pack.exists())
    }

    @Test
    fun `duzy pakiet dzieli sie na czesci, z ktorych kazda miesci sie w limicie i otwiera sie osobno`() {
        val bmp = Fixtures.image("jasna-prosto-policzki")
        val face = Fixtures.face("jasna-prosto-policzki", bmp)
        for (person in 1..2) for (pose in listOf(Pose.PUFF_FULL, Pose.SMILE)) repeat(12) {
            store.save(person, pose, AnalyzedFrame(bmp, face, null, 0))
        }
        assertEquals("po 9 jest 10, nie na odwrót", "04-policzki-mocno-12.jpg", store.photos(1, Pose.PUFF_FULL).last().name)
        val limit = 400_000L
        val saver = PackageSaver(activity)
        val saved = saver.save(store, limit)
        assertTrue("${saved.files.size}", saved.files.size > 1)
        val names = saved.files.flatMap { f ->
            assertTrue("${f.name} ma ${f.length()} B", f.length() < limit * 1.05)
            ZipFile(f).use { z -> z.entries().toList().map { it.name } }.also { n ->
                assertEquals("zdjęcie i opis razem", n.count { it.endsWith(".jpg") }, n.count { it.endsWith(".txt") })
            }
        }
        assertEquals(96, names.size)
        assertEquals(96, names.toSet().size)
        assertTrue(saved.files[0].name, saved.files[0].name.endsWith("_1z${saved.files.size}.zip"))
        val send = saver.sendIntent(saved.files)
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        assertEquals(saved.files.size, send.clipData!!.itemCount)
        assertEquals("zwykły pakiet zostaje w całości", 1, saver.save(store).files.size)
    }

    @Test
    fun `odliczanie trwa trzy sekundy i konczy sie trzema zdjeciami`() {
        val b = Burst()
        assertEquals(3, b.secondsLeft)
        assertEquals(listOf(3000, 3400, 3800), (1..60).filter { b.onFrame(100) }.map { it * 100 })
        assertTrue(b.finished)
    }
}
