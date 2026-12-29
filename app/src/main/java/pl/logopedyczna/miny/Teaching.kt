package pl.logopedyczna.miny

/**
 * Nauka apki min konkretnej osoby. Najpierw kilka łatwych, potem dla chętnych trudniejsze.
 * Każdą minę można pominąć, bo dziecko dopiero się ich uczy.
 */
class Teaching(private val onLearned: (Exercise, Float) -> Unit) {
    enum class Phase { SHOW, RECORDING, BASICS_DONE, DONE }

    private var queue = Exercise.entries.filter { it.basic }
    private var index = 0
    private val samples = ArrayList<Float>()
    private var recordingMs = 0L

    var phase = Phase.SHOW
        private set

    /** Ostatnia próba była zbyt podobna do zwykłej buzi. */
    var tooWeak = false
        private set

    val exercise: Exercise get() = queue[index.coerceAtMost(queue.size - 1)]
    val step get() = index + 1
    val steps get() = queue.size

    /** Dorosły widzi, że mina wyszła, i każe ją zapamiętać. */
    fun record() {
        if (phase != Phase.SHOW) return
        samples.clear()
        recordingMs = 0
        tooWeak = false
        phase = Phase.RECORDING
    }

    /** Pomija minę. Niczego nie kasuje: jeśli była już nauczona, zostaje jak jest. */
    fun skip() {
        if (phase != Phase.SHOW && phase != Phase.RECORDING) return
        advance()
    }

    fun continueWithHarder() {
        if (phase != Phase.BASICS_DONE) return
        queue = Exercise.entries.filter { !it.basic }
        index = 0
        phase = Phase.SHOW
    }

    /** [measures] = odczyt z detektora albo null, gdy nie widać twarzy. */
    fun onFrame(measures: FloatArray?, dtMs: Long) {
        if (phase != Phase.RECORDING) return
        recordingMs += dtMs.coerceIn(0, 200)
        if (measures != null) samples += measures[exercise.ordinal]
        if (recordingMs < RECORD_MS) return
        // Mediana, żeby mrugnięcie albo drgnięcie w trakcie nie zepsuło nauki.
        val typical = if (samples.isEmpty()) 0f else samples.sorted()[samples.size / 2]
        if (typical < TOO_WEAK) {
            tooWeak = true
            phase = Phase.SHOW
        } else {
            onLearned(exercise, (typical * 0.95f).coerceIn(MIN_LEVEL, MAX_LEVEL))
            advance()
        }
    }

    private fun advance() {
        tooWeak = false
        index++
        phase = when {
            index < queue.size -> Phase.SHOW
            queue.first().basic -> Phase.BASICS_DONE
            else -> Phase.DONE
        }
    }

    companion object {
        const val RECORD_MS = 1000L
        const val TOO_WEAK = 0.4f
        const val MIN_LEVEL = 0.45f
        const val MAX_LEVEL = 1.5f
    }
}
