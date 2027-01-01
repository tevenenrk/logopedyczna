package pl.logopedyczna.miny

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.logopedyczna.miny.detect.AnalyzedFrame
import pl.logopedyczna.miny.detect.FaceFrame
import pl.logopedyczna.miny.ui.PictogramView
import pl.logopedyczna.miny.ui.StageView
import pl.logopedyczna.miny.ui.StarsView
import java.io.File

/** Rysuje prawdziwy ekran na sztucznych twarzach i zapisuje podglądy w build/podglad. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "pl-w411dp-h891dp-xhdpi", application = Application::class)
class ScreenshotTest {
    private val out = File("build/podglad").apply { mkdirs() }

    private fun shoot(name: String, w: Int, h: Int, fixture: String, e: Exercise, effect: Float, rewardMs: Long? = null, burstMs: Long? = null) {
        val context = RuntimeEnvironment.getApplication().apply { setTheme(R.style.AppTheme) }
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        var now = 10_000L
        val stage = root.findViewById<StageView>(R.id.stage).apply { clock = { now } }
        val picture = root.findViewById<PictogramView>(R.id.pictogram)
        var pictureNow = 0L
        picture.clock = { pictureNow }
        picture.exercise = e
        pictureNow = 1300L
        picture.progress = 0.6f
        root.findViewById<TextView>(R.id.title).text = e.title
        root.findViewById<TextView>(R.id.message).apply { text = e.hint; if (rewardMs != null) visibility = View.INVISIBLE }
        root.findViewById<StarsView>(R.id.stars).set(if (rewardMs != null) 3 else 1, 3)
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)

        val (bmp, face) = fromFurtherAway(fixture, if (w > h) 1280 else 720)
        stage.show(AnalyzedFrame(bmp, face, null, 0))
        stage.setEffect(e, effect)
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        root.draw(canvas)
        if (rewardMs != null) stage.playReward(e, ExerciseSession.REWARD_MS)
        if (burstMs != null) stage.playBurst()
        val end = now + (rewardMs ?: burstMs ?: 1500)
        while (now < end) { now = minOf(end, now + 33); root.draw(canvas) }
        File(out, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val colors = HashSet<Int>()
        for (y in 0 until h step 40) for (x in 0 until w step 40) colors += image.getPixel(x, y)
        assertTrue("$name: pusty obraz", colors.size > 50)
    }

    /** Twarze testowe wypełniają kadr; tu oddalamy je na zwykłą odległość wyciągniętej ręki. */
    private fun fromFurtherAway(fixture: String, width: Int): Pair<Bitmap, FaceFrame> {
        val small = Fixtures.image(fixture)
        val f = Fixtures.face(fixture, small)
        val s = 0.95f
        val dx = (width - small.width * s) / 2
        val dy = 960 - small.height * s
        val big = Bitmap.createBitmap(width, 960, Bitmap.Config.ARGB_8888)
        Canvas(big).apply {
            drawColor(small.getPixel(3, 3))
            translate(dx, dy)
            scale(s, s)
            drawBitmap(small, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        fun FloatArray.moved(d: Float) = FloatArray(size) { this[it] * s + d }
        return big to FaceFrame(width, 960, f.x.moved(dx), f.y.moved(dy), f.z.moved(0f), f.pucker, f.jawOpen, f.smile, f.rollLower, f.rollUpper, f.shrugLower, big::getPixel)
    }

    @Test fun zwykla() = shoot("0-zwykla", 822, 1782, "jasna-prosto-neutral", Exercise.TONGUE, 0f)
    @Test fun jezyk() = shoot("1-jezyk", 822, 1782, "jasna-prosto-jezyk", Exercise.TONGUE, 1f)
    @Test fun dziubek() = shoot("2-dziubek", 822, 1782, "srednia-prosto-dziubek", Exercise.PUCKER, 1f)
    @Test fun policzki() = shoot("3-policzki", 822, 1782, "jasna-prosto-policzki", Exercise.PUFF, 1f)
    @Test fun nagrodaJezyk() = shoot("4-nagroda-jezyk", 822, 1782, "srednia-obrot-jezyk", Exercise.TONGUE, 1f, rewardMs = 2400)
    @Test fun nagrodaDziubek() = shoot("5-nagroda-dziubek", 822, 1782, "jasna-prosto-dziubek", Exercise.PUCKER, 1f, rewardMs = 2400)
    @Test fun nagrodaPoliczki() = shoot("6-nagroda-policzki", 822, 1782, "ciemna-prosto-policzki", Exercise.PUFF, 1f, rewardMs = 2600)
    @Test fun powtorzenie() = shoot("7-powtorzenie", 822, 1782, "jasna-obrot-policzki", Exercise.PUFF, 1f, burstMs = 400)
    @Test fun usmiech() = shoot("a1-usmiech", 822, 1782, "jasna-prosto-usmiech", Exercise.SMILE, 1f)
    @Test fun nos() = shoot("a2-nos", 822, 1782, "jasna-prosto-nos", Exercise.NOSE, 1f)
    @Test fun zeby() = shoot("a3-zeby", 822, 1782, "srednia-prosto-zeby", Exercise.TEETH, 1f)
    @Test fun gorna() = shoot("a4-gorna", 822, 1782, "jasna-obrot-gorna", Exercise.UPPER_LIP, 1f)
    @Test fun dolna() = shoot("a5-dolna", 822, 1782, "srednia-prosto-dolna", Exercise.LOWER_LIP, 1f)
    @Test fun nagrodaUsmiech() = shoot("b1-nagroda", 822, 1782, "jasna-prosto-usmiech", Exercise.SMILE, 1f, rewardMs = 2500)
    @Test fun nagrodaNos() = shoot("b2-nagroda", 822, 1782, "jasna-prosto-nos", Exercise.NOSE, 1f, rewardMs = 2500)
    @Test fun nagrodaZeby() = shoot("b3-nagroda", 822, 1782, "srednia-prosto-zeby", Exercise.TEETH, 1f, rewardMs = 2500)
    @Test fun nagrodaGorna() = shoot("b4-nagroda", 822, 1782, "jasna-obrot-gorna", Exercise.UPPER_LIP, 1f, rewardMs = 2500)
    @Test fun nagrodaDolna() = shoot("b5-nagroda", 822, 1782, "srednia-prosto-dolna", Exercise.LOWER_LIP, 1f, rewardMs = 2500)
    @Test @Config(qualifiers = "pl-w891dp-h411dp-xhdpi")
    fun poziomo() = shoot("8-poziomo", 1782, 822, "jasna-prosto-jezyk", Exercise.TONGUE, 1f)
}
