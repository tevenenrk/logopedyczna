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
    private val poses = listOf("neutral2", "otwarte", "usmiech", "dziubek", "policzki", "jezyk", "jezyk_maly")

    private fun scoresFor(person: String): Map<String, FloatArray> {
        val d = MimicDetector()
        var t = 0L
        val neutral = Fixtures.face("$person-neutral")
        while (!d.isCalibrated) { d.update(neutral, t); t += 33; check(t < 10_000) }
        return poses.associateWith { pose ->
            val f = Fixtures.face("$person-$pose")
            var s = FloatArray(0)
            repeat(40) { s = d.update(f, t)!!; t += 33 }
            s
        }
    }

    @Test
    fun `kazda mina zalicza swoje cwiczenie i nie zalicza sie bez niej`() {
        val wrong = ArrayList<String>()
        for (person in Fixtures.people) {
            val all = scoresFor(person)
            println("%-16s".format(person) + all.entries.joinToString("  ") { (k, v) -> k + v.joinToString("/", "[", "]") { "%.2f".format(it) } })
            fun check(pose: String, e: Exercise, expected: Boolean) {
                val s = all.getValue(pose)[e.ordinal]
                val ok = if (expected) s >= ExerciseSession.ACCEPT else s < ExerciseSession.RELEASE
                if (!ok) wrong += "$person $pose ${e.name}=$s, powinno być ${if (expected) "zaliczone" else "niezaliczone"}"
            }
            check("jezyk", Exercise.TONGUE, true)
            check("dziubek", Exercise.PUCKER, true)
            check("policzki", Exercise.PUFF, true)
            for (e in Exercise.entries) check("neutral2", e, false)
            for (pose in listOf("otwarte", "usmiech", "dziubek", "policzki")) check(pose, Exercise.TONGUE, false)
            for (pose in listOf("otwarte", "usmiech", "policzki", "jezyk")) check(pose, Exercise.PUCKER, false)
            for (pose in listOf("otwarte", "usmiech", "dziubek", "jezyk")) check(pose, Exercise.PUFF, false)
        }
        assertTrue(wrong.joinToString("\n", "\n"), wrong.isEmpty())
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
    fun `trzy cwiczenia po trzy powtorzenia koncza sie nagrodami`() {
        val detector = MimicDetector()
        val session = ExerciseSession()
        val events = ArrayList<String>()
        var t = 0L
        fun show(pose: String, ms: Int) {
            val f = Fixtures.face("jasna-prosto-$pose")
            repeat(ms / 33) {
                t += 33
                val before = session.exercise
                session.update(detector.update(f, t)?.get(before.ordinal), 33)?.let { events += "$before $it" }
            }
        }
        show("neutral", 1500)
        for (pose in listOf("jezyk", "dziubek", "policzki")) {
            repeat(3) { show(pose, 1200); show("neutral2", 700) }
            show("neutral2", 5000)
        }
        assertEquals(Exercise.entries.flatMap { listOf("$it REP", "$it REP", "$it REWARD", "$it NEXT") }, events)
    }
}
