package pl.logopedyczna.miny

import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray

/** Osoba, która ćwiczy. O dziecku pamiętamy tylko imię i kilka liczb, nigdy obraz. */
data class Profile(val id: String, val name: String)

/** Skąd apka wie, jak wyraźna ma być mina danej osoby. */
enum class LevelKind { STANDARD, EASY_START, LEARNED }

/**
 * Ustawienia zapisane w telefonie. Wszystko oprócz listy osób jest osobne dla każdej z nich;
 * bez profilu ([active] = null) obowiązują wartości standardowe.
 */
class Settings(private val prefs: SharedPreferences) {
    val profiles: List<Profile>
        get() {
            val a = JSONArray(prefs.getString("osoby", "[]"))
            return List(a.length()) { a.getJSONObject(it).let { o -> Profile(o.getString("id"), o.getString("imie")) } }
        }

    var active: Profile?
        get() = prefs.getString("aktywna", null)?.let { id -> profiles.firstOrNull { it.id == id } }
        set(v) = prefs.edit { putString("aktywna", v?.id) }

    fun addProfile(name: String): Profile {
        val id = ((profiles.maxOfOrNull { it.id.toInt() } ?: 0) + 1).toString()
        val profile = Profile(id, name)
        save(profiles + profile)
        active = profile
        return profile
    }

    fun removeProfile(profile: Profile) {
        save(profiles - profile)
        prefs.edit {
            prefs.all.keys.filter { it.startsWith("osoba_${profile.id}_") }.forEach { remove(it) }
            if (prefs.getString("aktywna", null) == profile.id) remove("aktywna")
        }
    }

    private fun save(list: List<Profile>) = prefs.edit {
        val a = JSONArray()
        list.forEach { a.put(org.json.JSONObject().put("id", it.id).put("imie", it.name)) }
        putString("osoby", a.toString())
    }

    private fun key(name: String) = active?.let { "osoba_${it.id}_$name" } ?: name

    var reps: Int
        get() = prefs.getInt(key("powtorzenia"), 3)
        set(v) = prefs.edit { putInt(key("powtorzenia"), v) }

    /** Mnożnik czułości: 0,5 = trudniej zaliczyć, 1 = domyślnie, 2 = łatwiej. */
    fun sensitivity(e: Exercise) = prefs.getFloat(key("czulosc_${e.name}"), 1f)

    fun setSensitivity(e: Exercise, v: Float) = prefs.edit { putFloat(key("czulosc_${e.name}"), v) }

    fun isEnabled(e: Exercise) = prefs.getBoolean(key("wlaczone_${e.name}"), true)

    fun setEnabled(e: Exercise, v: Boolean) = prefs.edit { putBoolean(key("wlaczone_${e.name}"), v) }

    fun levelKind(e: Exercise) = when {
        prefs.getBoolean(key("nauczona_${e.name}"), false) -> LevelKind.LEARNED
        level(e) < 1f -> LevelKind.EASY_START
        else -> LevelKind.STANDARD
    }

    /**
     * Jak wyraźna mina jest u tej osoby pełną miną; 1 = typowo. Póki apka nie nauczy się miny od
     * dziecka, obowiązuje łatwy start: na początek zaliczamy już same próby. Bez profilu zawsze tak jest,
     * bo nie wiadomo, kto akurat ćwiczy.
     */
    fun level(e: Exercise): Float =
        if (active == null) EASY_START else prefs.getFloat(key("poziom_${e.name}"), EASY_START)

    fun saveLearned(e: Exercise, level: Float) = prefs.edit {
        putFloat(key("poziom_${e.name}"), level)
        putBoolean(key("nauczona_${e.name}"), true)
    }

    /** Po każdej nagrodzie łatwy start robi się odrobinę trudniejszy, aż do zwykłego poziomu. */
    fun raiseAfterReward(e: Exercise) {
        if (active == null || levelKind(e) != LevelKind.EASY_START) return
        val raised = (level(e) + RAISE_STEP).let { if (it > 0.99f) 1f else it }
        prefs.edit { putFloat(key("poziom_${e.name}"), raised) }
    }

    /**
     * Dorosły zaliczył próbę, której apka nie zauważyła: następna taka sama ma już wystarczyć.
     * [strength] to najwyraźniejsza mina z tej próby. Przy zupełnie niewidocznej niczego nie zmieniamy,
     * bo apka zaczęłaby zaliczać zwykłą buzię.
     */
    fun learnFromAttempt(e: Exercise, strength: Float) {
        if (active == null || strength < VISIBLE) return
        val enough = (strength * 0.95f).coerceAtLeast(Teaching.MIN_LEVEL)
        if (enough < level(e)) prefs.edit { putFloat(key("poziom_${e.name}"), enough) }
    }

    companion object {
        private const val VISIBLE = 0.25f
        const val EASY_START = 0.6f
        const val RAISE_STEP = 0.1f
    }
}
