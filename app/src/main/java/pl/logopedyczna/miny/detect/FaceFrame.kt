package pl.logopedyczna.miny.detect

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** Numery punktów siatki twarzy MediaPipe, z których korzysta aplikacja. */
object Lm {
    const val FOREHEAD = 10
    const val CHIN = 152
    const val TEMPLE_L = 234
    const val TEMPLE_R = 454
    const val EYE_L = 33
    const val EYE_R = 263
    const val MOUTH_L = 61
    const val MOUTH_R = 291
    const val LIP_TOP_INNER = 13
    const val LIP_BOTTOM_INNER = 14
    const val LIP_TOP = 0
    const val LIP_BOTTOM = 17
    const val NOSE_BASE = 2
    val BROW_L = intArrayOf(70, 107)
    val BROW_R = intArrayOf(300, 336)
    val CHEEKS = intArrayOf(50, 280, 205, 425)
    val LIPS_OUTER = intArrayOf(61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185)
    val LIPS_INNER = intArrayOf(78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308, 415, 310, 311, 312, 13, 82, 81, 80, 191)
}

/**
 * Jedna klatka z wykrytą twarzą. Punkty są w pikselach obrazu, [z] ma tę samą skalę co [x].
 * [pixel] zwraca kolor ARGB; pytany jest tylko o współrzędne wewnątrz obrazu.
 */
class FaceFrame(
    val width: Int,
    val height: Int,
    val x: FloatArray,
    val y: FloatArray,
    val z: FloatArray,
    val pucker: Float,
    val jawOpen: Float,
    val smile: Float,
    val rollLower: Float,
    val rollUpper: Float,
    /** Dolna warga wypchnięta do góry. */
    val shrugLower: Float,
    val pixel: (Int, Int) -> Int,
) {
    fun dist(a: Int, b: Int): Float {
        val dx = x[a] - x[b]
        val dy = y[a] - y[b]
        val dz = z[a] - z[b]
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /** Obrót głowy w bok, w stopniach (0 = na wprost). */
    val yawDegrees: Float
        get() {
            val dx = x[Lm.EYE_R] - x[Lm.EYE_L]
            val dy = y[Lm.EYE_R] - y[Lm.EYE_L]
            return abs(Math.toDegrees(atan2(z[Lm.EYE_R] - z[Lm.EYE_L], sqrt(dx * dx + dy * dy)).toDouble())).toFloat()
        }
}

fun smoothstep(from: Float, to: Float, v: Float): Float {
    val t = ((v - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}
