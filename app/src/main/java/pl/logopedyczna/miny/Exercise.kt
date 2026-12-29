package pl.logopedyczna.miny

/** Ćwiczenia w kolejności, w jakiej pojawiają się na ekranie. [basic] to łatwe miny na początek nauki. */
enum class Exercise(val title: String, val hint: String, val release: String, val basic: Boolean = false) {
    TONGUE("Język na brodę", "Wysuń język jak najniżej!", "Super! Schowaj język i jeszcze raz", basic = true),
    PUCKER("Dziubek", "Zrób dziubek jak do buziaka!", "Super! Zwykła buzia i jeszcze raz", basic = true),
    PUFF("Balonowe policzki", "Nadmij policzki jak balon!", "Super! Wypuść powietrze i jeszcze raz", basic = true),
    SMILE("Szeroki uśmiech", "Uśmiechnij się od ucha do ucha!", "Super! Zwykła buzia i jeszcze raz", basic = true),
    NOSE("Język do nosa", "Sięgnij językiem do nosa!", "Super! Schowaj język i jeszcze raz"),
    TEETH("Język do górnych zębów", "Otwórz buzię i dotknij językiem górnych zębów!", "Super! Zamknij buzię i jeszcze raz"),
    UPPER_LIP("Górna warga na dolną", "Przykryj górną wargą dolną!", "Super! Zwykła buzia i jeszcze raz"),
    LOWER_LIP("Dolna warga na górną", "Przykryj dolną wargą górną!", "Super! Zwykła buzia i jeszcze raz"),
}
