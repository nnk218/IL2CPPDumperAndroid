package com.nnk218.il2cppdumper.export

import android.content.Context
import android.net.Uri
import com.nnk218.il2cppdumper.scan.BinaryDumpResult
import com.nnk218.il2cppdumper.scan.ScanResult
import com.nnk218.il2cppdumper.scan.ScanRunner
import java.io.File

/**
 * Produces the normalized IL2CPP dump pair (`global-metadata.dat` +
 * `libil2cpp.so`) in a dump dir, regardless of source. The parser consumes the
 * same artifacts from either implementation.
 *
 * Implementations:
 *  - [RootMemoryAcquisition]: live memory scan/dump of a running process (root).
 *  - [FileImportAcquisition]: manual import of a user-picked pair (non-root).
 */
interface AcquisitionProvider {
    /** True when this provider needs root (drives scan/dump button gating). */
    val requiresRoot: Boolean

    /** Scan the target process memory for decrypted metadata. */
    suspend fun scanMetadata(context: Context, pid: Int, dumpDir: File, anonOnly: Boolean): ScanResult

    /** Dump the mapped libil2cpp.so of the target process. */
    suspend fun dumpBinary(context: Context, pid: Int, dumpDir: File): BinaryDumpResult

    /** Import a user-picked pair (non-root only; root providers reject it). */
    suspend fun importPair(context: Context, metaUri: Uri, binUri: Uri): String?

    /** True when the normalized pair already exists in [dumpDir]. */
    fun hasPair(dumpDir: File): Boolean =
        File(dumpDir, Exporter.EXPORT_METADATA).isFile &&
            File(dumpDir, Exporter.EXPORT_BINARY).isFile
}

/** Root in-memory acquisition via the bundled scanmem helper. */
class RootMemoryAcquisition : AcquisitionProvider {
    override val requiresRoot: Boolean = true

    override suspend fun scanMetadata(context: Context, pid: Int, dumpDir: File, anonOnly: Boolean): ScanResult =
        ScanRunner.runScan(context, pid, dumpDir, anonOnly)

    override suspend fun dumpBinary(context: Context, pid: Int, dumpDir: File): BinaryDumpResult =
        ScanRunner.dumpBinary(context, pid, dumpDir)

    override suspend fun importPair(context: Context, metaUri: Uri, binUri: Uri): String? =
        "import is only available without root"
}

/** Non-root manual file import. */
class FileImportAcquisition : AcquisitionProvider {
    override val requiresRoot: Boolean = false

    override suspend fun scanMetadata(context: Context, pid: Int, dumpDir: File, anonOnly: Boolean): ScanResult =
        ScanResult(error = "requires root")

    override suspend fun dumpBinary(context: Context, pid: Int, dumpDir: File): BinaryDumpResult =
        BinaryDumpResult(error = "requires root")

    override suspend fun importPair(context: Context, metaUri: Uri, binUri: Uri): String? {
        val destDir = File(Exporter.dumpRoot(context, false), Exporter.IMPORT_PACKAGE)
        val ok = copyUriToFile(context, metaUri, File(destDir, Exporter.EXPORT_METADATA)) &&
            copyUriToFile(context, binUri, File(destDir, Exporter.EXPORT_BINARY))
        return if (ok) null else "copy failed"
    }
}

object AcquisitionProviders {
    /** Pick the provider matching the current root status. */
    fun forContext(context: Context): AcquisitionProvider =
        if (com.topjohnwu.superuser.Shell.isAppGrantedRoot() == true) {
            RootMemoryAcquisition()
        } else {
            FileImportAcquisition()
        }
}
