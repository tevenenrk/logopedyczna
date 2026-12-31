package pl.logopedyczna.miny.calibration

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Robi z kalibracji pliki zip: kopia do wysłania w pamięci podręcznej i, od Androida 10, w Pobranych. */
class PackageSaver(private val context: Context) {
    /** [inDownloads] = pliki są też w Pobrane/[FOLDER], gdzie znajdzie je każda aplikacja do plików. */
    class Saved(val files: List<File>, val inDownloads: Boolean)

    private val dir = File(context.cacheDir, "pakiet")

    /** Wolne, wołać poza głównym wątkiem. */
    @Throws(IOException::class)
    fun save(store: CalibrationStore, maxBytes: Long = MAX_PART_BYTES): Saved {
        clear()
        if (!dir.mkdirs() && !dir.isDirectory) throw IOException("Nie można utworzyć $dir")
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date())
        val parts = store.parts(maxBytes)
        val files = parts.mapIndexed { i, part ->
            val suffix = if (parts.size == 1) "" else "_${i + 1}z${parts.size}"
            File(dir, "miny_$stamp$suffix.zip").also { store.zip(part, it.outputStream()) }
        }
        val downloads = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        if (downloads) files.forEach { copyToDownloads(it) }
        return Saved(files, downloads)
    }

    fun clear() { dir.deleteRecursively() }

    fun sendIntent(files: List<File>): Intent {
        val uris = ArrayList<Uri>(files.map { FileProvider.getUriForFile(context, "${context.packageName}.pakiety", it) })
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        send.type = MIME
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(files[0].name, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return send
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun copyToDownloads(file: File) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Brak dostępu do Pobranych")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("Nie można zapisać $uri")).use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    companion object {
        const val FOLDER = "SmieszneMiny"
        const val MIME = "application/zip"

        /** Rozmowy często nie przyjmują plików powyżej 30 MB; zostawiamy zapas. */
        const val MAX_PART_BYTES = 20_000_000L
    }
}
