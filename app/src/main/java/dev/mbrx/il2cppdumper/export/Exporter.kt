package dev.mbrx.il2cppdumper.export

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.core.content.FileProvider
import java.io.File

object Exporter {

    private const val EXPORT_ROOT = "Il2CppDumps"
    private const val EXPORT_METADATA = "global-metadata.dat"
    private const val EXPORT_BINARY = "libil2cpp.so"

    /** Where the scan/dump helper writes its outputs (as root). */
    fun documentsDumpDir(context: Context, packageName: String): File {
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        return File(docs, "$EXPORT_ROOT/$packageName")
    }

    /** Canonical pair the helper produces in a dump dir. */
    fun metadataFile(dir: File): File = File(dir, EXPORT_METADATA)
    fun binaryFile(dir: File): File = File(dir, EXPORT_BINARY)

    /** Chooser intent sharing the given files via FileProvider. */
    fun buildShareIntent(context: Context, files: List<File>): Intent? {
        if (files.isEmpty()) return null
        return try {
            val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
            val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "application/octet-stream"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(send, null)
        } catch (_: Exception) {
            null
        }
    }
}
