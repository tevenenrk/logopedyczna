package pl.logopedyczna.miny

/** Ćwiczenia w kolejności, w jakiej pojawiają się na ekranie. */
enum class Exercise(val title: String, val hint: String, val release: String) {
    TONGUE("Język na brodę", "Wysuń język jak najniżej!", "Super! Schowaj język i jeszcze raz"),
    PUCKER("Dziubek", "Zrób dziubek jak do buziaka!", "Super! Zwykła buzia i jeszcze raz"),
    PUFF("Balonowe policzki", "Nadmij policzki jak balon!", "Super! Wypuść powietrze i jeszcze raz");

    fun next(): Exercise = entries[(ordinal + 1) % entries.size]
}
