package pl.logopedyczna.miny

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.logopedyczna.miny.ExerciseSession.Event
import pl.logopedyczna.miny.ExerciseSession.Phase

class ExerciseSessionTest {
    private fun ExerciseSession.run(score: Float?, ms: Int): List<Event> =
        (0 until ms / 33).mapNotNull { update(score, 33) }

    @Test
    fun `trzy powtorzenia daja nagrode i nastepne cwiczenie`() {
        val s = ExerciseSession()
        val events = ArrayList<Event>()
        repeat(3) { events += s.run(1f, 800); if (s.phase == Phase.EXERCISE) events += s.run(0f, 200) }
        assertEquals(listOf(Event.REP, Event.REP, Event.REWARD), events)
        assertEquals(Exercise.TONGUE, s.exercise)
        assertEquals(listOf(Event.NEXT), s.run(0f, 5200))
        assertEquals(Exercise.PUCKER, s.exercise)
        assertEquals(0, s.reps)
    }

    @Test
    fun `trzymanie miny bez przerwy liczy sie raz`() {
        val s = ExerciseSession()
        assertEquals(listOf(Event.REP), s.run(1f, 5000))
    }

    @Test
    fun `mrugniecie miny ani zgubienie twarzy nic nie zalicza`() {
        val s = ExerciseSession()
        assertTrue(s.run(1f, 300).isEmpty())
        assertTrue(s.run(0f, 300).isEmpty())
        s.run(1f, 800)
        assertTrue(s.run(null, 1000).isEmpty())
        assertTrue("twarz wróciła, ale miny nikt nie puścił", s.run(1f, 2000).isEmpty())
        assertEquals(1, s.reps)
    }

    @Test
    fun `po ostatnim cwiczeniu wraca pierwsze, a odznaczone sa pomijane`() {
        val s = ExerciseSession()
        s.enabled = listOf(Exercise.PUCKER, Exercise.NOSE)
        assertEquals(Exercise.PUCKER, s.exercise)
        s.select(s.next())
        assertEquals(Exercise.NOSE, s.exercise)
        assertEquals(Exercise.PUCKER, s.next())
    }

    @Test
    fun `dorosly moze zaliczyc probe, ale nie drugi raz te sama`() {
        val s = ExerciseSession()
        assertEquals(ExerciseSession.Event.REP, s.confirm())
        assertEquals("podwójne dotknięcie", null, s.confirm())
        s.update(0.1f, 33)
        assertEquals(ExerciseSession.Event.REP, s.confirm())
        s.update(0.1f, 33)
        assertEquals(ExerciseSession.Event.REWARD, s.confirm())
        assertEquals("w trakcie nagrody", null, s.confirm())
    }
}
