package pl.logopedyczna.miny

/**
 * Przebieg zabawy: mina musi być chwilę utrzymana, a przed kolejnym powtórzeniem puszczona.
 * Po [repsGoal] powtórzeniach leci animacja-nagroda i zaczyna się następne ćwiczenie.
 */
class ExerciseSession(var repsGoal: Int = 3) {
    enum class Phase { EXERCISE, REWARD }
    enum class Event { REP, REWARD, NEXT }

    /** Ćwiczenia wybrane w ustawieniach; nigdy nie jest pusta. */
    var enabled: List<Exercise> = Exercise.entries
        set(value) {
            field = value.ifEmpty { Exercise.entries }
            if (exercise !in field) select(field.first())
        }

    var exercise = Exercise.TONGUE
        private set
    var phase = Phase.EXERCISE
        private set
    var reps = 0
        private set

    /** Czy czekamy, aż dziecko wróci do zwykłej buzi po zaliczonym powtórzeniu. */
    var waitingForRelease = false
        private set
    private var heldMs = 0f
    private var rewardMs = 0f

    val holdProgress get() = (heldMs / HOLD_MS).coerceIn(0f, 1f)

    /** [score] to ocena bieżącej miny albo null, gdy nie widać twarzy. */
    fun update(score: Float?, dtMs: Long): Event? {
        val dt = dtMs.coerceIn(0, 200).toFloat()
        if (phase == Phase.REWARD) {
            rewardMs += dt
            if (rewardMs < REWARD_MS) return null
            select(next())
            return Event.NEXT
        }
        if (score == null) {
            // Zniknięcie twarzy to nie to samo co puszczenie miny, więc niczego nie zaliczamy.
            heldMs = 0f
            return null
        }
        if (waitingForRelease) {
            if (score < RELEASE) waitingForRelease = false
            return null
        }
        heldMs = if (score >= ACCEPT) heldMs + dt else (heldMs - dt * 2).coerceAtLeast(0f)
        return if (heldMs < HOLD_MS) null else countRep()
    }

    /**
     * Dorosły widzi udaną próbę, której apka nie zauważyła. Jeśli apka właśnie sama ją zaliczyła
     * (albo leci nagroda), nie liczymy jej drugi raz.
     */
    fun confirm(): Event? = if (phase == Phase.REWARD || waitingForRelease) null else countRep()

    private fun countRep(): Event {
        heldMs = 0f
        reps++
        waitingForRelease = true
        if (reps < repsGoal) return Event.REP
        phase = Phase.REWARD
        rewardMs = 0f
        return Event.REWARD
    }

    fun next(): Exercise =
        enabled.firstOrNull { it.ordinal > exercise.ordinal } ?: enabled.first()

    fun select(next: Exercise) {
        exercise = next
        phase = Phase.EXERCISE
        reps = 0
        heldMs = 0f
        waitingForRelease = false
    }

    companion object {
        const val ACCEPT = 0.6f
        const val RELEASE = 0.35f
        const val HOLD_MS = 600f
        const val REWARD_MS = 5000f
    }
}
