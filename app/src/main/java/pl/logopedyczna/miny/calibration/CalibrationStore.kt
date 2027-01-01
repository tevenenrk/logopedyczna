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

    /** Zdjęcia miny w kolejności robienia. */
    fun photos(person: Int, pose: Pose): List<File> =
        folder(person).listFiles { f -> f.name.endsWith(".jpg") && number(pose, f) != null }.orEmpty().sortedBy { number(pose, it) }

    fun delete(photos: List<File>) = photos.forEach { it.delete(); notes(it).delete() }

    fun remove(person: Int) { folder(person).deleteRecursively() }

    private fun number(pose: Pose, photo: File) = photo.nameWithoutExtension.removePrefix(pose.id + "-").toIntOrNull()

    /**
     * Dokłada zdjęcie do miny. Zapisuje samą twarz z marginesem, w oryginalnej rozdzielczości, bez reszty pokoju.
     * Zdjęcie powstaje też wtedy, gdy przy tej minie telefon zgubił twarz, bo to ważna wskazówka.
     */
    fun save(person: Int, pose: Pose, frame: AnalyzedFrame): File {
        val face = frame.face
        val whole = Rect(0, 0, frame.bitmap.width, frame.bitmap.height)
        val crop = if (face != null) cropAround(face).also { lastCrop = it } else
            Rect(lastCrop ?: whole).also { if (!it.intersect(whole)) it.set(whole) }
        val file = File(folder(person).apply { mkdirs() }, "${pose.id}-${(photos(person, pose).lastOrNull()?.let { number(pose, it)!! } ?: 0) + 1}.jpg")
        val cut = Bitmap.createBitmap(frame.bitmap, crop.left, crop.top, crop.width(), crop.height())
        file.outputStream().use { check(cut.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) }
        notes(file).writeText(describe(face, frame, crop))
        return file
    }

    /** Dzieli wszystkie zdjęcia na części, które osobno mieszczą się w [maxBytes]. Zdjęcie i jego opis są zawsze razem. */
    fun parts(maxBytes: Long): List<List<File>> {
        val parts = ArrayList<MutableList<File>>()
        var size = 0L
        for (person in people) for (pose in Pose.entries) for (photo in photos(person, pose)) {
            val pair = listOf(photo, notes(photo)).filter { it.exists() }
            val bytes = pair.sumOf { it.length() }
            if (parts.isEmpty() || size + bytes > maxBytes) { parts += ArrayList<File>(); size = 0 }
            parts.last() += pair
            size += bytes
        }
        return parts
    }

    fun zip(files: List<File>, out: OutputStream) = ZipOutputStream(out).use { zip ->
        for (f in files) {
            zip.putNextEntry(ZipEntry("miny/${f.parentFile!!.name}/${f.name}"))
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
            appendLine(listOf(face.pucker, face.jawOpen, face.smile, face.smile, face.rollLower, face.rollUpper, face.shrugLower).joinToString(" ") { n(it, 4) })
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
