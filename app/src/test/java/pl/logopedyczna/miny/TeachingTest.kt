package pl.logopedyczna.miny

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class TeachingTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("test", Context.MODE_PRIVATE)
    private val settings = Settings(prefs)

    private fun Teaching.hold(e: Exercise, measure: Float) {
        val m = FloatArray(Exercise.entries.size).also { it[e.ordinal] = measure }
        repeat(35) { onFrame(m, 33) }
    }

    @Test
    fun `nauka zapamietuje to co dziecko umie, a reszta dostaje latwy start`() {
        settings.addProfile("Zosia")
        val t = Teaching(settings::saveLearned)
        assertEquals(Exercise.TONGUE, t.exercise)
        t.record(); t.hold(Exercise.TONGUE, 0.7f)
        assertEquals(Exercise.PUCKER, t.exercise)
        t.record(); t.hold(Exercise.PUCKER, 0.1f)
        assertTrue("za słaba mina nie może zostać zapamiętana", t.tooWeak && t.exercise == Exercise.PUCKER)
        t.skip(); t.skip()
        t.record(); t.hold(Exercise.SMILE, 1.2f)
        assertEquals(Teaching.Phase.BASICS_DONE, t.phase)

        assertEquals(0.665f, settings.level(Exercise.TONGUE), 0.001f)
        assertEquals(LevelKind.LEARNED, settings.levelKind(Exercise.TONGUE))
        assertEquals(1.14f, settings.level(Exercise.SMILE), 0.001f)
        for (e in listOf(Exercise.PUCKER, Exercise.NOSE)) assertEquals(LevelKind.EASY_START, settings.levelKind(e))

        t.continueWithHarder()
        assertEquals(Exercise.NOSE, t.exercise)
        repeat(4) { t.skip() }
        assertEquals(Teaching.Phase.DONE, t.phase)
    }

    @Test
    fun `pominiecie przy ponownej nauce nie kasuje tego, co apka juz umie`() {
        settings.addProfile("Zosia")
        settings.saveLearned(Exercise.TONGUE, 0.8f)
        settings.raiseAfterReward(Exercise.PUCKER)
        val t = Teaching(settings::saveLearned)
        repeat(4) { t.skip() }
        assertEquals(LevelKind.LEARNED, settings.levelKind(Exercise.TONGUE))
        assertEquals(0.8f, settings.level(Exercise.TONGUE), 0f)
        assertEquals(0.7f, settings.level(Exercise.PUCKER), 0.001f)
    }

    @Test
    fun `latwy start sam rosnie po nagrodach, a nauczony poziom zostaje`() {
        settings.addProfile("Zosia")
        settings.saveLearned(Exercise.PUCKER, 0.7f)
        val easy = List(6) { settings.raiseAfterReward(Exercise.NOSE); settings.level(Exercise.NOSE) }
        listOf(0.7f, 0.8f, 0.9f, 1f, 1f, 1f).forEachIndexed { i, v -> assertEquals(v, easy[i], 0.001f) }
        settings.raiseAfterReward(Exercise.PUCKER)
        assertEquals(0.7f, settings.level(Exercise.PUCKER), 0f)
    }

    @Test
    fun `kazda osoba ma swoje ustawienia i mozna ja usunac`() {
        settings.reps = 4
        val zosia = settings.addProfile("Zosia")
        settings.reps = 7
        settings.saveLearned(Exercise.PUFF, 0.5f)
        val tata = settings.addProfile("Tata")
        assertEquals(3, settings.reps)
        assertEquals(LevelKind.EASY_START, settings.levelKind(Exercise.PUFF))
        settings.active = zosia
        assertEquals(7, settings.reps)
        assertEquals(0.5f, settings.level(Exercise.PUFF), 0f)

        settings.removeProfile(zosia)
        assertNull(settings.active)
        assertEquals(listOf(tata), settings.profiles)
        assertEquals(4, settings.reps)
        assertEquals(Settings.EASY_START, settings.level(Exercise.PUFF), 0f)
        assertTrue("po usunięciu nic nie zostaje", prefs.all.keys.none { it.startsWith("osoba_${zosia.id}_") })
    }

    @Test
    fun `zaliczona przez doroslego proba obniza poprzeczke, ale niewidoczna nie`() {
        assertEquals("bez profilu też zaliczamy próby", Settings.EASY_START, settings.level(Exercise.PUFF), 0f)
        settings.learnFromAttempt(Exercise.PUFF, 0.5f)
        assertEquals("bez profilu niczego nie zapisujemy", Settings.EASY_START, settings.level(Exercise.PUFF), 0f)
        settings.addProfile("Zosia")
        settings.learnFromAttempt(Exercise.PUFF, 0.1f)
        settings.learnFromAttempt(Exercise.PUFF, 0.9f)
        assertEquals(Settings.EASY_START, settings.level(Exercise.PUFF), 0f)
        settings.learnFromAttempt(Exercise.PUFF, 0.5f)
        assertEquals(0.475f, settings.level(Exercise.PUFF), 0.001f)
        settings.learnFromAttempt(Exercise.PUFF, 0.3f)
        assertEquals(Teaching.MIN_LEVEL, settings.level(Exercise.PUFF), 0f)
    }
}
