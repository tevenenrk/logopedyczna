package pl.logopedyczna.miny.detect

import pl.logopedyczna.miny.Exercise
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Zamienia klatkę z twarzą na ocenę 0..1 dla każdej miny.
 *
 * Model MediaPipe sam z siebie dobrze rozpoznaje tylko dziubek i uśmiech. Pozostałe miny liczymy sami:
 *  - język i wargi: gdzie wokół ust widać "językowy" kolor,
 *  - policzki: usta zaciśnięte i zwężone, ale płaskie, albo wyraźnie szerszy dół twarzy.
 * Wszystko jest porównywane ze zwykłą miną tej samej osoby, zapamiętaną na początku.
 */
class MimicDetector {
    /**
     * [measures]: jak wyraźna jest mina, gdzie 0 = zwykła buzia, a 1 = typowa, dobrze zrobiona mina.
     * [scores]: to samo po uwzględnieniu poziomu i czułości danej osoby, 0..1.
     */
    class Reading(val measures: FloatArray, val scores: FloatArray)

    /** Mnożniki czułości z ustawień (1 = domyślnie, więcej = łatwiej zaliczyć). */
    val sensitivity = FloatArray(COUNT) { 1f }

    /** Jaki [Reading.measures] oznacza u tej osoby pełną minę (1 = typowo, mniej = łatwiej). */
    val levels = FloatArray(COUNT) { 1f }

    private class Features(
        val pucker: Float,
        val mouthWidth: Float,
        val lowerWidth: Float,
        val smile: Float,
        val rollLower: Float,
        val rollUpper: Float,
        val shrugLower: Float,
        val lipHeight: Float,
        val redness: Redness,
    )

    /** Kolory odniesienia: skóra i wargi, ich "czerwoność" oraz jasność. */
    private class Redness(val skin: Float, val lip: Float, val skinLuma: Float, val lipLuma: Float) {
        /**
         * Poniżej tej jasności piksel to ciemne wnętrze ust. Język jest mniej więcej tak jasny jak wargi.
         * Sama jasność skóry nie wystarcza: przy ciemnej karnacji wnętrze ust jest do niej zbyt podobne.
         */
        val dark get() = max(skinLuma * 0.38f, lipLuma * 0.58f)

        /** Wargi mogą się schować albo zniknąć pod językiem, więc pamiętamy je ze zwykłej buzi. */
        fun withLipsOf(base: Redness) =
            Redness(skin, skin + base.lip - base.skin, skinLuma, skinLuma * base.lipLuma / (base.skinLuma + 1f))
    }

    /** Ile "językowego" koloru widać (w skali twarzy): w dół do brody, nad ustami i pod nimi. */
    private class Colour(val down: Float, val above: Float, val aboveCentre: Float, val below: Float)

    private class Baseline(val f: Features, val rednessStep: Float, val colour: Colour)

    private var baseline: Baseline? = null
    private val samples = ArrayList<Pair<Features, Colour>>()
    private var calibrationStart = -1L
    private val smooth = FloatArray(COUNT)
    private var lastTime = -1L

    val isCalibrated get() = baseline != null

    fun recalibrate() {
        baseline = null
        samples.clear()
        calibrationStart = -1
        smooth.fill(0f)
    }

    /** Zwraca wygładzony odczyt (indeks = [Exercise.ordinal]) albo null, gdy trwa jeszcze kalibracja. */
    fun update(f: FaceFrame, timeMs: Long): Reading? {
        val dt = if (lastTime < 0) 33L else (timeMs - lastTime).coerceIn(1, 200)
        lastTime = timeMs
        val base = baseline
        if (base == null) {
            calibrate(f, timeMs)
            return null
        }
        val raw = measure(f, base)
        val k = dt / (dt + SMOOTHING_MS)
        for (i in smooth.indices) smooth[i] += (raw[i] - smooth[i]) * k
        return Reading(smooth.copyOf(), FloatArray(COUNT) { score(it, smooth[it]) })
    }

    private fun score(i: Int, measure: Float) =
        smoothstep(NOISE[i] * levels[i], levels[i], measure * sensitivity[i])

    private fun calibrate(f: FaceFrame, timeMs: Long) {
        if (calibrationStart < 0) calibrationStart = timeMs
        // Czekamy na zamkniętą buzię na wprost, ale nie w nieskończoność:
        // część dzieci na co dzień oddycha przez otwarte usta.
        val patient = timeMs - calibrationStart < CALIBRATION_PATIENCE_MS
        if (patient && (f.jawOpen > 0.2f || f.smile > 0.5f || f.yawDegrees > 15f)) return
        val feat = features(f)
        samples += feat to colour(f, feat.redness, rednessStep(feat.redness))
        if (samples.size < CALIBRATION_FRAMES) return
        fun median(pick: (Features) -> Float) = samples.map { pick(it.first) }.sorted()[samples.size / 2]
        fun medianColour(pick: (Colour) -> Float) = samples.map { pick(it.second) }.sorted()[samples.size / 2]
        val redness = Redness(median { it.redness.skin }, median { it.redness.lip }, median { it.redness.skinLuma }, median { it.redness.lipLuma })
        baseline = Baseline(
            Features(
                median { it.pucker }, median { it.mouthWidth }, median { it.lowerWidth }, median { it.smile },
                median { it.rollLower }, median { it.rollUpper }, median { it.shrugLower }, median { it.lipHeight }, redness,
            ),
            rednessStep(redness),
            Colour(medianColour { it.down }, medianColour { it.above }, medianColour { it.aboveCentre }, medianColour { it.below }),
        )
    }

    private fun measure(f: FaceFrame, base: Baseline): FloatArray {
        val out = FloatArray(COUNT)
        if (f.yawDegrees > MAX_YAW) return out
        val b = base.f
        val now = features(f)
        val red = now.redness.withLipsOf(b.redness)
        val step = base.rednessStep
        val colour = colour(f, red, step)
        val gap = f.dist(Lm.LIP_TOP_INNER, Lm.LIP_BOTTOM_INNER) / faceScale(f)
        val mouth = if (gap < MIN_GAP) null else mouthInside(f, red, now.redness.lipLuma)
        val closed = 1 - smoothstep(0.08f, 0.2f, gap)
        val notSmiling = 1 - smoothstep(0.25f, 0.6f, now.smile - b.smile)
        val notPuckering = 1 - smoothstep(0.35f, 0.7f, now.pucker - b.pucker)
        fun set(e: Exercise, v: Float) { out[e.ordinal] = v.coerceIn(0f, 2f) }

        // Kierunek języka poznajemy po tym, którą wargę zakrywa. Wysunięty w dół leży na dolnej wardze.
        // Uniesiony odsłania pod sobą dolne zęby albo ciemną szparę. Nigdy nie zaliczamy obu naraz.
        val coversLower = mouth?.coversLower ?: 0.6f // usta prawie zamknięte: nie widać, skąd wychodzi język
        val down = colour.down - base.colour.down
        set(Exercise.TONGUE, down / 0.24f * coversLower * notPuckering)

        // Gdy ktoś ma "dziubkowate" usta już na starcie, wskaźnik modelu ma mało miejsca
        // na wzrost, więc większą wagę dostaje zwężenie ust.
        val puckerWeight = 0.65f * ((1 - b.pucker) / 0.5f).coerceIn(0f, 1f)
        val widthChange = now.mouthWidth / b.mouthWidth - 1
        // Przy nadętych policzkach usta też się zwężają i model myli je z dziubkiem. Różnica:
        // dziubek wywija wargi, więc robią się prawie dwa razy wyższe, a zaciśnięte zostają płaskie
        // i zwijają się do środka.
        val flatLimit = 1.45f + 0.6f * smoothstep(0.15f, 0.45f, now.rollUpper)
        val flatLips = 1 - smoothstep(flatLimit - 0.08f, flatLimit + 0.08f, now.lipHeight / b.lipHeight)
        val sealed = smoothstep(0.42f, 0.68f, now.pucker) * flatLips * closed
        set(
            Exercise.PUCKER,
            (puckerWeight * ((now.pucker - b.pucker) / 0.7f).coerceIn(0f, 1.3f) +
                (1 - puckerWeight) * (-widthChange / 0.25f).coerceIn(0f, 1.3f)) * (1 - sealed),
        )

        val upperLeft = colour.above / (base.colour.above + 0.001f)
        val lowerLeft = colour.below / (base.colour.below + 0.001f)
        val lipsVisible = smoothstep(0.45f, 0.75f, upperLeft) * smoothstep(0.45f, 0.75f, lowerLeft)
        // Samo poszerzenie dołu twarzy jest słabą wskazówką: siatka punktów prawie nie idzie za policzkami.
        set(Exercise.PUFF, max((now.lowerWidth / b.lowerWidth - 1.02f) / 0.035f * flatLips * lipsVisible, sealed) * closed * notSmiling)

        set(
            Exercise.SMILE,
            // Szeroko otwarta buzia i uniesiony język też rozciągają usta, ale to nie uśmiech.
            (0.6f * ((now.smile - b.smile) / 0.6f).coerceIn(0f, 1.3f) + 0.4f * (widthChange / 0.2f).coerceIn(0f, 1.3f)) *
                (1 - smoothstep(0.25f, 0.5f, f.jawOpen)) * (1 - 0.7f * (mouth?.lifted ?: 0f)),
        )

        if (mouth != null) {
            val up = 1 - coversLower
            set(Exercise.NOSE, up * mouth.coversUpper * mouth.lifted * 1.1f)
            // Nad językiem widać jeszcze górne zęby. Język leżący w głębi buzi jest ciemny i się nie liczy.
            set(Exercise.TEETH, up * mouth.lifted * (1 - mouth.coversUpper) * 1.1f)
        }

        // Schowana warga znika z obrazu.
        val lipsOnly = (1 - smoothstep(0.05f, 0.12f, gap)) * notSmiling * notPuckering
        val lowerPushedUp = smoothstep(0.3f, 0.45f, now.shrugLower)
        set(Exercise.UPPER_LIP, (0.88f - lowerLeft) / 0.3f * (1 - lowerPushedUp) * lipsOnly)
        set(Exercise.LOWER_LIP, (0.77f - upperLeft) / 0.36f * smoothstep(0.35f, 0.65f, lowerLeft) * (1 - smoothstep(0.3f, 0.8f, out[Exercise.UPPER_LIP.ordinal])) * lipsOnly)
        return out
    }

    private fun features(f: FaceFrame): Features {
        val scale = faceScale(f)
        return Features(
            pucker = f.pucker,
            mouthWidth = f.dist(Lm.MOUTH_L, Lm.MOUTH_R) / scale,
            lowerWidth = (f.dist(58, 288) + f.dist(172, 397) + f.dist(136, 365)) / scale,
            smile = f.smile,
            rollLower = f.rollLower,
            rollUpper = f.rollUpper,
            shrugLower = f.shrugLower,
            lipHeight = f.dist(Lm.LIP_TOP, Lm.LIP_BOTTOM) / scale,
            redness = Redness(
                averageRedness(f, Lm.CHEEKS), averageRedness(f, LOWER_LIP), averageLuma(f, Lm.CHEEKS), averageLuma(f, LOWER_LIP),
            ),
        )
    }

    /** Rozmiar twarzy z części, które się nie ruszają przy minach: oczy, skronie i czoło. */
    private fun faceScale(f: FaceFrame) =
        (f.dist(Lm.EYE_L, Lm.EYE_R) + f.dist(21, 251) + f.dist(54, 284)) / 3

    private fun colour(f: FaceFrame, r: Redness, step: Float) = Colour(
        // Ciemne wnętrze ust odejmuje, żeby samo szerokie "aaa" nie wyglądało jak wysunięty język.
        down = redRun(f, r, step, Lm.LIP_TOP_INNER, Lm.CHIN, darkValue = -0.5f),
        // Przy samym nosie są dziurki, więc nie dochodzimy do końca.
        above = redRun(f, r, step, Lm.LIP_TOP_INNER, Lm.NOSE_BASE, to = 0.9f),
        aboveCentre = redRun(f, r, step, Lm.LIP_TOP_INNER, Lm.NOSE_BASE, to = 0.9f, spacing = 0.04f),
        below = redRun(f, r, step, Lm.LIP_BOTTOM_INNER, Lm.CHIN),
    )

    /**
     * Co widać między wargami, 0..1: czy język dotyka dolnej i górnej wargi ([coversLower], [coversUpper])
     * i czy jest uniesiony do przodu, a nie leży w głębi buzi ([lifted]).
     */
    private class MouthInside(val coversLower: Float, val coversUpper: Float, val lifted: Float)

    private fun mouthInside(f: FaceFrame, r: Redness, lipLuma: Float): MouthInside {
        val a = Lm.LIP_TOP_INNER
        val b = Lm.LIP_BOTTOM_INNER
        val sideX = (f.x[Lm.MOUTH_R] - f.x[Lm.MOUTH_L]) * 0.05f
        val sideY = (f.y[Lm.MOUTH_R] - f.y[Lm.MOUTH_L]) * 0.05f
        val limit = r.skin + rednessStep(r)
        val red = FloatArray(ROWS)
        val light = FloatArray(ROWS) // względem warg
        for (i in 0 until ROWS) {
            val t = (i + 0.5f) / ROWS
            for (column in -2..2) {
                val c = patch(f, f.x[a] + (f.x[b] - f.x[a]) * t + sideX * column, f.y[a] + (f.y[b] - f.y[a]) * t + sideY * column)
                red[i] += redness(c) / 5
                light[i] += luma(c) / lipLuma / 5
            }
        }
        /** Jak bardzo w rzędzie [i] widać język jaśniejszy niż [dark], a nie zęby, skórę czy ciemne wnętrze. */
        fun tongue(i: Int, dark: Float) = smoothstep(limit - 0.01f, limit + 0.01f, red[i]) * smoothstep(dark, dark + 0.14f, light[i])

        // Wystarczy wąski pasek zębów albo szpary, żeby język nie leżał na dolnej wardze.
        val lower = (ROWS * 6 / 10 until ROWS - 1).minOf { (tongue(it, 0.48f) + tongue(it + 1, 0.48f)) / 2 }
        val middle = ROWS / 4 until ROWS / 2
        val tongueRed = middle.maxOf { red[it] }
        val tongueLight = middle.maxOf { light[it] }
        // Zęby są mniej czerwone niż język pod nimi, nawet gdy to tylko cienki pasek w jego odblasku.
        val upperRed = (1 until ROWS / 4).minOf { red[it] } / (tongueRed + 0.001f)
        // Między zębami a językiem leżącym w głębi buzi jest ciemno.
        val upperLight = (0 until ROWS / 4).minOf { light[it] } / (tongueLight + 0.001f)
        return MouthInside(
            coversLower = smoothstep(0.35f, 0.75f, lower),
            coversUpper = smoothstep(0.76f, 0.86f, upperRed),
            lifted = smoothstep(0.35f, 0.75f, middle.map { tongue(it, 0.58f) }.average().toFloat()) * smoothstep(0.69f, 0.79f, upperLight),
        )
    }

    /**
     * Długość koloru języka na odcinku między punktami [a] i [b] (od [from] do [to] jego długości),
     * w skali twarzy. Uśrednia pięć równoległych linii odległych o [spacing] szerokości ust;
     * ciemny piksel liczy się jako [darkValue].
     */
    private fun redRun(
        f: FaceFrame, r: Redness, step: Float, a: Int, b: Int,
        from: Float = 0f, to: Float = 1f, darkValue: Float = 0f, spacing: Float = 0.1f,
    ): Float {
        val scale = faceScale(f)
        val dx = f.x[b] - f.x[a]
        val dy = f.y[b] - f.y[a]
        val sideX = (f.x[Lm.MOUTH_R] - f.x[Lm.MOUTH_L]) * spacing
        val sideY = (f.y[Lm.MOUTH_R] - f.y[Lm.MOUTH_L]) * spacing
        val length = sqrt(dx * dx + dy * dy) * (to - from)
        val steps = max(8, (length / scale / SAMPLE_STEP).toInt())
        var sum = 0f
        for (column in -2..2) {
            for (i in 0 until steps) {
                val t = from + (to - from) * (i + 0.5f) / steps
                val c = color(f, f.x[a] + dx * t + sideX * column, f.y[a] + dy * t + sideY * column)
                if (luma(c) < r.dark) sum += darkValue
                else if (redness(c) > r.skin + step) sum += 1f
            }
        }
        return sum / 5 * (length / steps) / scale
    }

    private fun rednessStep(r: Redness) = ((r.lip - r.skin) * 0.28f).coerceIn(0.015f, 0.05f)

    private fun averageRedness(f: FaceFrame, points: IntArray) =
        points.map { redness(patch(f, f.x[it], f.y[it])) }.average().toFloat()

    private fun averageLuma(f: FaceFrame, points: IntArray) =
        points.map { luma(patch(f, f.x[it], f.y[it])) }.average().toFloat()

    /**
     * Średnia z kilku pikseli wokół punktu, żeby szum kamery nie psuł pomiaru. Plamka rośnie z twarzą:
     * u dziecka siedzącego dalej stała zamazałaby cienką szparę pod językiem.
     */
    private fun patch(f: FaceFrame, x: Float, y: Float): Int {
        val step = faceScale(f) * 0.01f
        var r = 0
        var g = 0
        var b = 0
        for (dy in -1..1) for (dx in -1..1) {
            val c = color(f, x + dx * step, y + dy * step)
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

    private companion object {
        val COUNT = Exercise.entries.size
        const val CALIBRATION_FRAMES = 25
        const val CALIBRATION_PATIENCE_MS = 4000L
        const val SMOOTHING_MS = 90f
        const val MAX_YAW = 28f
        const val SAMPLE_STEP = 0.02f
        const val MIN_GAP = 0.06f
        const val ROWS = 20
        val LOWER_LIP = intArrayOf(85, 16, 315)

        /** Jaką część pełnej miny traktujemy jeszcze jako zwykłe drgnięcie twarzy. */
        val NOISE = FloatArray(COUNT) {
            when (Exercise.entries[it]) {
                Exercise.TONGUE, Exercise.PUCKER, Exercise.NOSE -> 0.2f
                Exercise.PUFF -> 0.16f
                Exercise.SMILE -> 0.25f
                Exercise.TEETH, Exercise.UPPER_LIP, Exercise.LOWER_LIP -> 0.3f
            }
        }
    }
}
