package pl.logopedyczna.miny

import android.content.Context
import androidx.core.content.edit

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("ustawienia", Context.MODE_PRIVATE)

    var reps: Int
        get() = prefs.getInt("powtorzenia", 3)
        set(v) = prefs.edit { putInt("powtorzenia", v) }

    /** Mnożnik czułości: 0,5 = trudniej zaliczyć, 1 = domyślnie, 2 = łatwiej. */
    fun sensitivity(e: Exercise) = prefs.getFloat("czulosc_${e.name}", 1f)

    fun setSensitivity(e: Exercise, v: Float) = prefs.edit { putFloat("czulosc_${e.name}", v) }
}
