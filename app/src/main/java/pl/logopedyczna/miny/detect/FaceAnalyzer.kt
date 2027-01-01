package pl.logopedyczna.miny.detect

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult

/** Gotowy wynik dla jednej klatki. [bitmap] jest już obrócona i odbita jak w lustrze. */
class AnalyzedFrame(
    val bitmap: Bitmap,
    val face: FaceFrame?,
    /** Odczyt min albo null: brak twarzy lub trwa zapamiętywanie zwykłej buzi. */
    val reading: MimicDetector.Reading?,
    val timeMs: Long,
)

/**
 * Każdą klatkę z kamery najpierw analizuje, a dopiero potem oddaje do pokazania. Dzięki temu
 * filtr zawsze pasuje do obrazu, na którym leży, nawet na wolniejszym telefonie.
 * Wszystko dzieje się na jednym wątku analizy CameraX.
 */
class FaceAnalyzer(
    private val context: Context,
    private val mirror: Boolean,
    val detector: MimicDetector,
    private val onFrame: (AnalyzedFrame) -> Unit,
) : ImageAnalysis.Analyzer {
    @Volatile
    var recalibrateRequested = false

    private var landmarker: FaceLandmarker? = null
    private var closed = false
    private var raw: Bitmap? = null
    private val ring = arrayOfNulls<Bitmap>(4)
    private var ringIndex = 0
    private var lastTimestamp = 0L
    private var lastFaceMs = 0L

    override fun analyze(image: ImageProxy) {
        if (closed) return image.close()
        val upright = image.use { toUprightBitmap(it) }
        val now = SystemClock.uptimeMillis().coerceAtLeast(lastTimestamp + 1)
        lastTimestamp = now
        val result = (landmarker ?: createLandmarker().also { landmarker = it })
            .detectForVideo(BitmapImageBuilder(upright).build(), now)
        val face = toFaceFrame(result, upright)

        // Długa przerwa bez twarzy zwykle oznacza, że przed telefonem usiadło inne dziecko.
        if (recalibrateRequested || (face != null && now - lastFaceMs > NEW_PERSON_AFTER_MS)) {
            recalibrateRequested = false
            detector.recalibrate()
        }
        if (face != null) lastFaceMs = now
        val reading = face?.let { detector.update(it, now) }
        onFrame(AnalyzedFrame(upright, face, reading, now))
    }

    /** Wołać na wątku analizy. */
    fun close() {
        closed = true
        landmarker?.close()
        landmarker = null
    }

    private fun createLandmarker(): FaceLandmarker = FaceLandmarker.createFromOptions(
        context,
        FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumFaces(1)
            .setOutputFaceBlendshapes(true)
            .build(),
    )

    private fun toUprightBitmap(image: ImageProxy): Bitmap {
        val plane = image.planes[0]
        val stride = plane.rowStride / plane.pixelStride
        val source = raw?.takeIf { it.width == stride && it.height == image.height }
            ?: Bitmap.createBitmap(stride, image.height, Bitmap.Config.ARGB_8888).also { raw = it }
        plane.buffer.rewind()
        // Ostatni wiersz bufora bywa krótszy niż stride, a copyPixelsFromBuffer wymaga pełnego.
        val needed = source.byteCount
        if (plane.buffer.remaining() >= needed) {
            source.copyPixelsFromBuffer(plane.buffer)
        } else {
            val full = java.nio.ByteBuffer.allocate(needed)
            full.put(plane.buffer)
            full.rewind()
            source.copyPixelsFromBuffer(full)
        }

        val rotation = image.imageInfo.rotationDegrees
        val sideways = rotation % 180 != 0
        val w = if (sideways) image.height else image.width
        val h = if (sideways) image.width else image.height
        ringIndex = (ringIndex + 1) % ring.size
        val target = ring[ringIndex]?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { ring[ringIndex] = it }
        drawUpright(source, image.width, image.height, rotation, mirror, target)
        return target
    }

    private fun toFaceFrame(result: FaceLandmarkerResult, bitmap: Bitmap): FaceFrame? {
        val points = result.faceLandmarks().firstOrNull() ?: return null
        val blend = result.faceBlendshapes().orElse(null)?.firstOrNull().orEmpty()
        fun score(name: String) = blend.firstOrNull { it.categoryName() == name }?.score() ?: 0f
        val w = bitmap.width
        val h = bitmap.height
        return FaceFrame(
            w, h,
            FloatArray(points.size) { points[it].x() * w },
            FloatArray(points.size) { points[it].y() * h },
            FloatArray(points.size) { points[it].z() * w },
            pucker = score("mouthPucker"),
            jawOpen = score("jawOpen"),
            smile = (score("mouthSmileLeft") + score("mouthSmileRight")) / 2,
            rollLower = score("mouthRollLower"),
            rollUpper = score("mouthRollUpper"),
            shrugLower = score("mouthShrugLower"),
            pixel = bitmap::getPixel,
        )
    }

    private companion object {
        const val NEW_PERSON_AFTER_MS = 3000L
    }
}

/**
 * Obraca obraz z matrycy do pionu i opcjonalnie odbija jak w lustrze.
 * [source] może być szerszy niż [width], bo wiersze z kamery bywają dopełnione pustymi pikselami.
 */
internal fun drawUpright(source: Bitmap, width: Int, height: Int, rotation: Int, mirror: Boolean, target: Bitmap) {
    val m = Matrix()
    m.postTranslate(-width / 2f, -height / 2f)
    m.postRotate(rotation.toFloat())
    if (mirror) m.postScale(-1f, 1f)
    m.postTranslate(target.width / 2f, target.height / 2f)
    Canvas(target).drawBitmap(source, m, Paint(Paint.FILTER_BITMAP_FLAG))
}
