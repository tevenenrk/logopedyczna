package pl.logopedyczna.miny.calibration

import pl.logopedyczna.miny.Exercise

/**
 * Miny, które pokazuje dorosły. Słabsze wersje są ważne: tak wyglądają pierwsze próby dziecka.
 * [id] trafia do nazw plików w pakiecie, więc nie wolno go zmieniać.
 */
enum class Pose(val id: String, val title: String, val hint: String, val exercise: Exercise? = null) {
    NEUTRAL("01-zwykla", "Zwykła buzia", "Zwykła, spokojna buzia. Usta zamknięte."),
    OPEN("02-otwarta", "Otwarta buzia", "Otwórz buzię jak do „aaa”. Język leży na dole."),
    PUFF_LIGHT("03-policzki-lekko", "Policzki lekko", "Nadmij policzki tylko trochę.", Exercise.PUFF),
    PUFF_FULL("04-policzki-mocno", "Policzki mocno", "Nadmij policzki najmocniej, jak umiesz!", Exercise.PUFF),
    DOWN_LIGHT("05-jezyk-dol-lekko", "Język w dół, trochę", "Wysuń język tylko na dolną wargę.", Exercise.TONGUE),
    DOWN_FULL("06-jezyk-dol-mocno", "Język w dół, mocno", "Wysuń język jak najniżej na brodę!", Exercise.TONGUE),
    UP_LIGHT("07-jezyk-gora-lekko", "Język w górę, trochę", "Połóż język tylko na górnej wardze.", Exercise.NOSE),
    UP_FULL("08-jezyk-gora-mocno", "Język w górę, mocno", "Sięgnij językiem jak najbliżej nosa!", Exercise.NOSE),
    TEETH("09-jezyk-zeby", "Język do zębów", "Otwórz buzię i dotknij językiem górnych zębów.", Exercise.TEETH),
    PUCKER("10-dziubek", "Dziubek", "Zrób dziubek jak do buziaka.", Exercise.PUCKER),
    SMILE("11-usmiech", "Szeroki uśmiech", "Uśmiechnij się od ucha do ucha.", Exercise.SMILE),
    UPPER_LIP("12-gorna-na-dolna", "Górna warga na dolną", "Przykryj górną wargą dolną.", Exercise.UPPER_LIP),
    LOWER_LIP("13-dolna-na-gorna", "Dolna warga na górną", "Przykryj dolną wargą górną.", Exercise.LOWER_LIP),
    NEUTRAL_END("14-zwykla-koniec", "Znowu zwykła buzia", "Na koniec jeszcze raz zwykła, spokojna buzia."),
}

/** Jedna seria zdjęć: odliczanie, a potem kilka klatek. Niczego nie ocenia ani nie odrzuca. */
class Burst {
    private var elapsed = 0L
    private var shots = 0

    val finished get() = shots == SHOTS

    /** Ile sekund zostało do pierwszego zdjęcia; 0 = właśnie robimy zdjęcia. */
    val secondsLeft get() = if (shots > 0) 0 else ((COUNTDOWN_MS - elapsed + 999) / 1000).toInt().coerceAtLeast(1)

    /** Czy tę klatkę trzeba zapisać jako zdjęcie. */
    fun onFrame(dtMs: Long): Boolean {
        if (finished) return false
        elapsed += dtMs.coerceIn(0, 500)
        if (elapsed < COUNTDOWN_MS + shots * SHOT_EVERY_MS) return false
        shots++
        return true
    }

    companion object {
        const val COUNTDOWN_MS = 3000L
        const val SHOTS = 3
        const val SHOT_EVERY_MS = 400L
    }
}
