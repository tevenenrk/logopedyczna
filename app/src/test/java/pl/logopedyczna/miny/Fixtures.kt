package pl.logopedyczna.miny

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import pl.logopedyczna.miny.detect.FaceFrame
import java.io.File

/** Sztuczne twarze 3D (nie ma tu zdjęć prawdziwych osób) razem z tym, co wykrył na nich MediaPipe. */
object Fixtures {
    val dir = File("src/test/resources/twarze")
    val people: List<String> = dir.list()!!.filter { it.endsWith(".txt") }.map { it.substringBeforeLast('-') }.distinct().sorted()

    fun image(name: String): Bitmap = BitmapFactory.decodeFile(File(dir, "$name.jpg").path)

    fun face(name: String, img: Bitmap = image(name)): FaceFrame = parse(File(dir, "$name.txt").readLines(), img)

    /** Ta sama twarz [times] razy mniejsza, jakby dziecko siedziało dalej. */
    fun smaller(f: FaceFrame, times: Int): FaceFrame {
        fun FloatArray.less() = FloatArray(size) { this[it] / times }
        return FaceFrame(
            f.width / times, f.height / times, f.x.less(), f.y.less(), f.z.less(),
            f.pucker, f.jawOpen, f.smile, f.rollLower, f.rollUpper, f.shrugLower,
        ) { x, y -> f.pixel(x * times, y * times) }
    }

    /** Czyta też opisy zdjęć z kalibracji; wiersze z # to komentarze. */
    fun parse(text: List<String>, img: Bitmap): FaceFrame {
        val lines = text.filter { !it.startsWith("#") }
        val blend = lines[0].split(' ').map { it.toFloat() }
        val p = lines.drop(1).filter { it.isNotBlank() }.map { l -> l.split(' ').map { it.toFloat() } }
        return FaceFrame(
            img.width, img.height,
            FloatArray(p.size) { p[it][0] }, FloatArray(p.size) { p[it][1] }, FloatArray(p.size) { p[it][2] },
            blend[0], blend[1], (blend[2] + blend[3]) / 2, blend[4], blend[5], blend.getOrElse(6) { 0f }, img::getPixel,
        )
    }
}
