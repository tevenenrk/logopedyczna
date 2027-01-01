package pl.logopedyczna.miny

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.logopedyczna.miny.detect.MimicDetector

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MimicDetectorTest {
    /** Która mina ma zaliczać które ćwiczenie. */
    private val target = mapOf(
        "jezyk" to Exercise.TONGUE, "dziubek" to Exercise.PUCKER, "policzki" to Exercise.PUFF, "policzki_usta" to Exercise.PUFF,
        "usmiech" to Exercise.SMILE, "nos" to Exercise.NOSE, "zeby" to Exercise.TEETH,
        "gorna" to Exercise.UPPER_LIP, "dolna" to Exercise.LOWER_LIP,
    )

    private fun wrongAnswers(level: Float, poses: List<String>): List<String> {
        val wrong = ArrayList<String>()
        for (person in Fixtures.people) {
            val d = MimicDetector()
            d.levels.fill(level)
            var t = 0L
            val neutral = Fixtures.face("$person-neutral")
            while (!d.isCalibrated) { d.update(neutral, t); t += 33; check(t < 10_000) }
            for (pose in poses) {
                val f = Fixtures.face("$person-$pose")
                var s = FloatArray(0)
                repeat(40) { s = d.update(f, t)!!.scores; t += 33 }
                for (e in Exercise.entries) {
                    val expected = target[pose] == e
                    val ok = if (expected) s[e.ordinal] >= ExerciseSession.ACCEPT else s[e.ordinal] < ExerciseSession.RELEASE
                    if (!ok) wrong += "$person $pose ${e.name}=${s[e.ordinal]}, powinno być ${if (expected) "zaliczone" else "niezaliczone"}"
                }
            }
        }
        return wrong
    }

    @Test
    fun `kazda mina zalicza swoje cwiczenie i zadnego innego`() {
        val wrong = wrongAnswers(1f, listOf("neutral2", "otwarte") + target.keys)
        assertTrue(wrong.joinToString("\n", "\n"), wrong.isEmpty())
    }

    /** Łatwy start ma zaliczać słabe próby, ale nigdy w złą stronę. */
    @Test
    fun `latwy start nie myli kierunku jezyka ani policzkow z dziubkiem, takze z daleka`() {
        val pairs = mapOf("jezyk" to Exercise.NOSE, "jezyk_maly" to Exercise.NOSE, "nos" to Exercise.TONGUE, "zeby" to Exercise.TONGUE,
            "policzki_usta" to Exercise.PUCKER, "dziubek" to Exercise.PUFF)
        for (person in Fixtures.people) for (times in 1..2) {
            val d = MimicDetector()
            d.levels.fill(Settings.EASY_START)
            var t = 0L
            while (!d.isCalibrated) { d.update(Fixtures.smaller(Fixtures.face("$person-neutral"), times), t); t += 33 }
            for ((pose, wrong) in pairs) {
                val f = Fixtures.smaller(Fixtures.face("$person-$pose"), times)
                var s = FloatArray(0)
                repeat(40) { s = d.update(f, t)!!.scores; t += 33 }
                assertTrue("$person $pose ${times}x dalej: $wrong=${s[wrong.ordinal]}", s[wrong.ordinal] < ExerciseSession.ACCEPT)
            }
        }
    }

    @Test
    fun `latwy start nie zalicza zwyklej ani otwartej buzi`() {
        val wrong = wrongAnswers(Settings.EASY_START, listOf("neutral2", "otwarte"))
        assertTrue(wrong.joinToString("\n", "\n"), wrong.isEmpty())
    }

    @Test
    fun `latwy start zalicza niepelna probe, ktorej zwykly poziom nie zalicza`() {
        for (person in Fixtures.people) {
            fun tongue(level: Float): Float {
                val d = MimicDetector()
                d.levels.fill(level)
                var t = 0L
                while (!d.isCalibrated) { d.update(Fixtures.face("$person-neutral"), t); t += 33 }
                val f = Fixtures.face("$person-jezyk_maly")
                var s = 0f
                repeat(40) { s = d.update(f, t)!!.scores[Exercise.TONGUE.ordinal]; t += 33 }
                return s
            }
            assertTrue("$person zwykły ${tongue(1f)}", tongue(1f) < ExerciseSession.ACCEPT)
            assertTrue("$person łatwy ${tongue(Settings.EASY_START)}", tongue(Settings.EASY_START) >= ExerciseSession.ACCEPT)
        }
    }

    @Test
    fun `kalibracja nie zawiesza sie przy stale otwartej buzi`() {
        val d = MimicDetector()
        val open = Fixtures.face("srednia-prosto-otwarte")
        var t = 0L
        while (t < 3000) { d.update(open, t); t += 33 }
        assertTrue("nie powinna brać otwartej buzi od razu", !d.isCalibrated)
        while (t < 7000) { d.update(open, t); t += 33 }
        assertTrue(d.isCalibrated)
    }

    /** Cała zabawa od wykrytej twarzy do nagrody, tak jak w MainActivity. */
    @Test
    fun `wszystkie cwiczenia po trzy powtorzenia koncza sie nagrodami`() {
        val detector = MimicDetector()
        val session = ExerciseSession()
        val events = ArrayList<String>()
        var t = 0L
        fun show(pose: String, ms: Int) {
            val f = Fixtures.face("jasna-prosto-$pose")
            repeat(ms / 33) {
                t += 33
                val before = session.exercise
                session.update(detector.update(f, t)?.scores?.get(before.ordinal), 33)?.let { events += "$before $it" }
            }
        }
        show("neutral", 1500)
        for (e in Exercise.entries) {
            val pose = target.entries.first { it.value == e }.key
            repeat(3) { show(pose, 1200); show("neutral2", 700) }
            show("neutral2", 5000)
        }
        assertEquals(Exercise.entries.flatMap { listOf("$it REP", "$it REP", "$it REWARD", "$it NEXT") }, events)
    }
}
