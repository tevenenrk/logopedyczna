package pl.logopedyczna.miny

import android.graphics.BitmapFactory
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.logopedyczna.miny.calibration.Pose
import pl.logopedyczna.miny.detect.FaceFrame
import pl.logopedyczna.miny.detect.MimicDetector
import java.io.File

/**
 * Sprawdza detektor na zdjęciach z kalibracji. Zdjęć prawdziwych osób nie ma w repo, więc test działa
 * tylko z rozpakowanym pakietem: `PAKIET=/ścieżka/miny ./gradlew testDebugUnitTest --tests '*RealFacesTest'`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class RealFacesTest {
    private val up = setOf(Exercise.NOSE, Exercise.TEETH)
    private val dir = System.getenv("PAKIET")?.let { File(it) }

    private fun photos(person: File, pose: Pose): List<FaceFrame> =
        person.listFiles { f -> f.name.startsWith(pose.id + "-") && f.name.endsWith(".jpg") }!!.sorted().mapNotNull { jpg ->
            val notes = File(jpg.path.removeSuffix(".jpg") + ".txt").readLines()
            if (notes.count { !it.startsWith("#") } < 478) null else Fixtures.parse(notes, BitmapFactory.decodeFile(jpg.path))
        }

    @Test
    fun `miny z pakietu zaliczaja swoje cwiczenia, a zwykla buzia zadnego`() {
        assumeTrue("brak pakietu", dir != null)
        val wrong = ArrayList<String>()
        for (person in dir!!.listFiles()!!.sorted()) for (level in listOf(1f, Settings.EASY_START)) for (times in 1..2) {
            val d = MimicDetector()
            d.levels.fill(level)
            var t = 0L
            val neutral = photos(person, Pose.NEUTRAL)
            while (!d.isCalibrated) { d.update(Fixtures.smaller(neutral[(t / 33 % neutral.size).toInt()], times), t); t += 33 }
            for (pose in Pose.entries) for ((i, f) in photos(person, pose).withIndex()) {
                var s = FloatArray(0)
                repeat(40) { s = d.update(Fixtures.smaller(f, times), t)!!.scores; t += 33 }
                for (e in Exercise.entries) {
                    val v = s[e.ordinal]
                    // Z daleka pasek górnych zębów nad językiem ma 2–3 piksele, więc „do nosa” i „do zębów” mogą
                    // się pomylić. Kierunek języka nie może się pomylić nigdy.
                    if (times > 1 && e in up && pose.exercise in up) continue
                    val ok = when {
                        pose.exercise == e -> v >= ExerciseSession.ACCEPT
                        pose.exercise == null -> v < ExerciseSession.RELEASE
                        else -> v < ExerciseSession.ACCEPT
                    }
                    if (!ok) wrong += "${person.name} ${pose.id}-${i + 1} poziom $level, ${times}x dalej: ${e.name}=%.2f".format(v)
                }
            }
        }
        assertTrue(wrong.joinToString("\n", "\n"), wrong.isEmpty())
    }
}
