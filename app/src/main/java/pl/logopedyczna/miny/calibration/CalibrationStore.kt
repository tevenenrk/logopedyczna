package pl.logopedyczna.miny.calibration

import android.graphics.Bitmap
import android.graphics.Rect
import pl.logopedyczna.miny.Exercise
import pl.logopedyczna.miny.detect.AnalyzedFrame
import pl.logopedyczna.miny.detect.FaceFrame
import java.io.File
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Zdjęcia z kalibracji w prywatnym katalogu aplikacji: `osoba-1/04-policzki-mocno-2.jpg`, a obok
 * plik .txt z tym, co na tym zdjęciu widział telefon. Inne aplikacje ich nie widzą.
 */
class CalibrationStore(private val dir: File) {
    private var lastCrop: Rect? = null

    val people: List<Int>
        get() = dir.listFiles().orEmpty().mapNotNull { it.name.removePrefix(PERSON).toIntOrNull() }.sorted()

    val isEmpty get() = people.isEmpty()

    /** Numer dla nowej osoby. Katalog powstaje dopiero z pierwszym zdjęciem. */
    fun newPerson() = (people.maxOrNull() ?: 0) + 1

    fun photos(person: Int, pose: Pose): List<File> =
        folder(person).listFiles { f -> f.name.startsWith(pose.id + "-") && f.name.endsWith(".jpg") }.orEmpty().sorted()
            // „01-zwykla-1” ma pasować do miny „01-zwykla”, a nie do „01-zwykla-cos-1”.
            .filter { it.nameWithoutExtension.removePrefix(pose.id + "-").toIntOrNull() != null }

    fun missing(person: Int): List<Pose> = Pose.entries.filter { photos(person, it).isEmpty() }

    /** Usuwa stare zdjęcia miny przed jej powtórzeniem. */
    fun clear(person: Int, pose: Pose) = photos(person, pose).forEach { it.delete(); notes(it).delete() }

    fun remove(person: Int) { folder(person).deleteRecursively() }

    fun removeAll() { dir.deleteRecursively() }

    fun bytes(): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /**
     * Zapisuje samą twarz z marginesem, w oryginalnej rozdzielczości, bez reszty pokoju.
     * Zdjęcie powstaje też wtedy, gdy przy tej minie telefon zgubił twarz, bo to ważna wskazówka.
     */
    fun save(person: Int, pose: Pose, shot: Int, frame: AnalyzedFrame) {
        val face = frame.face
        val whole = Rect(0, 0, frame.bitmap.width, frame.bitmap.height)
        val crop = if (face != null) cropAround(face).also { lastCrop = it } else
            Rect(lastCrop ?: whole).also { if (!it.intersect(whole)) it.set(whole) }
        val file = File(folder(person).apply { mkdirs() }, "${pose.id}-$shot.jpg")
        val cut = Bitmap.createBitmap(frame.bitmap, crop.left, crop.top, crop.width(), crop.height())
        file.outputStream().use { check(cut.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) }
        notes(file).writeText(describe(face, frame, crop))
    }

    /** Pakiet do wysłania: katalogi osób ze zdjęciami. */
    fun export(out: OutputStream) = ZipOutputStream(out).use { zip ->
        zip.setLevel(1) // JPEG i tak się już nie skompresuje
        for (person in people) for (f in folder(person).listFiles().orEmpty().sorted()) {
            zip.putNextEntry(ZipEntry("miny/${folder(person).name}/${f.name}"))
            f.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }

    private fun folder(person: Int) = File(dir, PERSON + person)
    private fun notes(photo: File) = File(photo.parentFile, photo.nameWithoutExtension + ".txt")

    private fun cropAround(f: FaceFrame): Rect {
        val mx = (f.x.max() - f.x.min()) * MARGIN
        val my = (f.y.max() - f.y.min()) * MARGIN
        val r = Rect(
            (f.x.min() - mx).toInt().coerceIn(0, f.width - 2), (f.y.min() - my).toInt().coerceIn(0, f.height - 2),
            0, 0,
        )
        r.right = (f.x.max() + mx).toInt().coerceIn(r.left + 2, f.width)
        r.bottom = (f.y.max() + my).toInt().coerceIn(r.top + 2, f.height)
        return r
    }

    /** Ten sam format co twarze testowe: wskaźniki modelu, potem punkty (x y z) względem wyciętego zdjęcia. */
    private fun describe(face: FaceFrame?, frame: AnalyzedFrame, crop: Rect): String {
        if (face == null) return "# brak twarzy\n"
        fun n(v: Float, digits: Int) = String.format(Locale.ROOT, "%.${digits}f", v)
        return buildString {
            appendLine(listOf(face.pucker, face.jawOpen, face.smile, face.smile, face.rollLower, face.rollUpper).joinToString(" ") { n(it, 4) })
            for (i in face.x.indices) appendLine("${n(face.x[i] - crop.left, 1)} ${n(face.y[i] - crop.top, 1)} ${n(face.z[i], 1)}")
            frame.reading?.let { r ->
                appendLine("# " + Exercise.entries.joinToString(" ") { "${it.name}=${n(r.measures[it.ordinal], 2)}" })
            }
        }
    }

    private companion object {
        const val PERSON = "osoba-"
        const val QUALITY = 92
        const val MARGIN = 0.45f
    }
}
