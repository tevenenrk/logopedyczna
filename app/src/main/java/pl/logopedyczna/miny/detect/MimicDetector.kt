package pl.logopedyczna.miny.detect

import pl.logopedyczna.miny.Exercise
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Zamienia klatkę z twarzą na ocenę 0..1 dla każdej miny.
 *
 * Model MediaPipe sam z siebie rozpoznaje tylko dziubek. Nie zna wysuniętego języka, a jego
 * wskaźnik `cheekPuff` stale zwraca zero, dlatego te dwie miny liczymy sami:
 *  - język: ile "językowego" koloru jest między górną wargą a brodą,
 *  - policzki: o ile dolna część twarzy zrobiła się szersza.
 * Wszystko jest porównywane ze zwykłą miną tej samej osoby, zapamiętaną na początku.
 */
class MimicDetector {
    /** Mnożniki czułości z ustawień (1 = domyślnie, więcej = łatwiej zaliczyć). */
    val sensitivity = FloatArray(Exercise.entries.size) { 1f }

    private class Features(
        val pucker: Float,
        val mouthWidth: Float,
        val lowerWidth: Float,
        val smile: Float,
        val skinRedness: Float,
        val lipRedness: Float,
    )

    private class Baseline(
        val pucker: Float,
        val mouthWidth: Float,
        val lowerWidth: Float,
        val smile: Float,
        val rednessStep: Float,
        val tongueRun: Float,
    )

    private var baseline: Baseline? = null
    private val samples = ArrayList<Features>()
    private val sampleRuns = ArrayList<Float>()
    private var calibrationStart = -1L
    private val smooth = FloatArray(Exercise.entries.size)
    private var lastTime = -1L

    val isCalibrated get() = baseline != null
    val calibrationProgress get() = if (isCalibrated) 1f else samples.size / CALIBRATION_FRAMES.toFloat()

    fun recalibrate() {
        baseline = null
        samples.clear()
        sampleRuns.clear()
        calibrationStart = -1
        smooth.fill(0f)
    }

    /** Zwraca wygładzone oceny (indeks = [Exercise.ordinal]) albo null, gdy trwa jeszcze kalibracja. */
    fun update(f: FaceFrame, timeMs: Long): FloatArray? {
        val dt = if (lastTime < 0) 33L else (timeMs - lastTime).coerceIn(1, 200)
        lastTime = timeMs
        val base = baseline
        if (base == null) {
            calibrate(f, timeMs)
            return null
        }
        val raw = scores(f, base)
        val k = dt / (dt + SMOOTHING_MS)
        for (i in smooth.indices) smooth[i] += (raw[i] - smooth[i]) * k
        return smooth.copyOf()
    }

    private fun calibrate(f: FaceFrame, timeMs: Long) {
        if (calibrationStart < 0) calibrationStart = timeMs
        // Czekamy na zamkniętą buzię na wprost, ale nie w nieskończoność:
        // część dzieci na co dzień oddycha przez otwarte usta.
        val patient = timeMs - calibrationStart < CALIBRATION_PATIENCE_MS
        if (patient && (f.jawOpen > 0.2f || f.smile > 0.5f || f.yawDegrees > 15f)) return
        val feat = features(f)
        samples += feat
        // Próg koloru zależy od różnicy wargi-skóra, więc przebieg liczymy od razu dla tej klatki.
        sampleRuns += tongueRun(f, feat.skinRedness, rednessStep(feat.lipRedness - feat.skinRedness))
        if (samples.size < CALIBRATION_FRAMES) return
        baseline = Baseline(
            pucker = median(samples.map { it.pucker }),
            mouthWidth = median(samples.map { it.mouthWidth }),
            lowerWidth = median(samples.map { it.lowerWidth }),
            smile = median(samples.map { it.smile }),
            rednessStep = rednessStep(median(samples.map { it.lipRedness - it.skinRedness })),
            tongueRun = median(sampleRuns),
        )
    }

    private fun scores(f: FaceFrame, b: Baseline): FloatArray {
        val out = FloatArray(Exercise.entries.size)
        if (f.yawDegrees > MAX_YAW) return out
        val feat = features(f)
        fun gain(e: Exercise, v: Float) = v * sensitivity[e.ordinal]

        val run = tongueRun(f, feat.skinRedness, b.rednessStep) - b.tongueRun
        out[Exercise.TONGUE.ordinal] = smoothstep(0.05f, 0.24f, gain(Exercise.TONGUE, run))

        // Gdy ktoś ma "dziubkowate" usta już na starcie, wskaźnik modelu ma mało miejsca
        // na wzrost, więc większą wagę dostaje zwężenie ust.
        val puckerWeight = 0.65f * ((1 - b.pucker) / 0.5f).coerceIn(0f, 1f)
        val narrowing = 1 - feat.mouthWidth / b.mouthWidth
        out[Exercise.PUCKER.ordinal] =
            puckerWeight * smoothstep(0.15f, 0.7f, gain(Exercise.PUCKER, feat.pucker - b.pucker)) +
            (1 - puckerWeight) * smoothstep(0.04f, 0.25f, gain(Exercise.PUCKER, narrowing))

        val widening = feat.lowerWidth / b.lowerWidth - 1
        val mouthClosed = 1 - smoothstep(0.08f, 0.2f, f.dist(Lm.LIP_TOP_INNER, Lm.LIP_BOTTOM_INNER) / faceScale(f))
        val notSmiling = 1 - smoothstep(0.25f, 0.6f, feat.smile - b.smile)
        out[Exercise.PUFF.ordinal] =
            smoothstep(0.008f, 0.05f, gain(Exercise.PUFF, widening)) * mouthClosed * notSmiling
        return out
    }

    private fun features(f: FaceFrame): Features {
        val scale = faceScale(f)
        val skin = averageRedness(f, Lm.CHEEKS)
        return Features(
            pucker = f.pucker,
            mouthWidth = f.dist(Lm.MOUTH_L, Lm.MOUTH_R) / scale,
            lowerWidth = (f.dist(58, 288) + f.dist(172, 397) + f.dist(136, 365)) / scale,
            smile = f.smile,
            skinRedness = skin,
            lipRedness = averageRedness(f, LOWER_LIP),
        )
    }

    /** Rozmiar twarzy z części, które się nie ruszają przy minach: oczy, skronie i czoło. */
    private fun faceScale(f: FaceFrame) =
        (f.dist(Lm.EYE_L, Lm.EYE_R) + f.dist(21, 251) + f.dist(54, 284)) / 3

    /**
     * Długość koloru języka w dół od górnej wargi (w skali twarzy). Ciemne wnętrze ust odejmuje,
     * żeby samo szerokie "aaa" nie wyglądało jak wysunięty język.
     */
    private fun tongueRun(f: FaceFrame, skinRedness: Float, step: Float): Float {
        val scale = faceScale(f)
        val x0 = f.x[Lm.LIP_TOP_INNER]
        val y0 = f.y[Lm.LIP_TOP_INNER]
        val x1 = f.x[Lm.CHIN]
        val y1 = f.y[Lm.CHIN]
        val sideX = (f.x[Lm.MOUTH_R] - f.x[Lm.MOUTH_L]) * 0.1f
        val sideY = (f.y[Lm.MOUTH_R] - f.y[Lm.MOUTH_L]) * 0.1f
        // Język jest mniej więcej tak jasny jak wargi, a wnętrze ust dużo ciemniejsze. Sama jasność
        // skóry nie wystarcza: przy ciemnej karnacji wnętrze ust jest do niej zbyt podobne.
        val dark = max(averageLuma(f, Lm.CHEEKS) * 0.38f, averageLuma(f, LOWER_LIP) * 0.58f)
        val length = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
        val steps = max(8, (length / scale / SAMPLE_STEP).toInt())
        var sum = 0f
        for (column in -2..2) {
            for (i in 0 until steps) {
                val t = i / steps.toFloat()
                val c = color(f, x0 + (x1 - x0) * t + sideX * column, y0 + (y1 - y0) * t + sideY * column)
                val luma = luma(c)
                if (luma < dark) sum -= 0.5f
                else if (redness(c) > skinRedness + step) sum += 1f
            }
        }
        return sum / 5 * (length / steps) / scale
    }

    private fun rednessStep(lipMinusSkin: Float) = (lipMinusSkin * 0.45f).coerceIn(0.02f, 0.07f)

    private fun averageRedness(f: FaceFrame, points: IntArray) =
        points.map { redness(patch(f, f.x[it], f.y[it])) }.average().toFloat()

    private fun averageLuma(f: FaceFrame, points: IntArray) =
        points.map { luma(patch(f, f.x[it], f.y[it])) }.average().toFloat()

    /** Średnia z kilku pikseli wokół punktu, żeby szum kamery nie psuł pomiaru. */
    private fun patch(f: FaceFrame, x: Float, y: Float): Int {
        var r = 0
        var g = 0
        var b = 0
        for (dy in -1..1) for (dx in -1..1) {
            val c = color(f, x + dx * 2, y + dy * 2)
            r += c shr 16 and 255
            g += c shr 8 and 255
            b += c and 255
        }
        return (r / 9 shl 16) or (g / 9 shl 8) or (b / 9)
    }

    private fun color(f: FaceFrame, x: Float, y: Float) =
        f.pixel(x.toInt().coerceIn(0, f.width - 1), y.toInt().coerceIn(0, f.height - 1))

    private fun luma(c: Int) = 0.3f * (c shr 16 and 255) + 0.59f * (c shr 8 and 255) + 0.11f * (c and 255)

    /** "Czerwoność" niezależna od jasności: język i wargi mają ją wyższą niż skóra. */
    private fun redness(c: Int): Float {
        val r = c shr 16 and 255
        val g = c shr 8 and 255
        val b = c and 255
        return (r - g) / (r + g + b + 1f)
    }

    private fun median(v: List<Float>) = v.sorted()[v.size / 2]

    private companion object {
        const val CALIBRATION_FRAMES = 25
        const val CALIBRATION_PATIENCE_MS = 4000L
        const val SMOOTHING_MS = 90f
        const val MAX_YAW = 28f
        const val SAMPLE_STEP = 0.02f
        val LOWER_LIP = intArrayOf(85, 16, 315)
    }
}
