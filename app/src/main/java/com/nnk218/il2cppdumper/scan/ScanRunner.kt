package com.nnk218.il2cppdumper.scan

import android.content.Context
import com.nnk218.il2cppdumper.export.Exporter
import com.nnk218.il2cppdumper.util.L
import com.topjohnwu.superuser.Shell
import java.io.File

data class ScanHit(
    val va: Long,
    val version: Int,
    val path: String?,
)

data class ScanResult(
    val totalRegions: Long = 0,
    val scannedRegions: Long = 0,
    val scannedBytes: Long = 0,
    val hits: List<ScanHit> = emptyList(),
    val wroteFiles: List<String> = emptyList(),
    val error: String? = null,
)

data class BinaryDumpResult(
    val path: String? = null,
    val size: Long = 0,
    val elfOk: Boolean = false,
    val error: String? = null,
)

object ScanRunner {

    private const val HELPER_NAME = "scanmem"
    private const val HELPER_DEST = "/data/local/tmp/$HELPER_NAME"

    /** Stage the native helper where root can execute it; returns error or null. */
    private fun prepareHelper(context: Context): String? {
        return try {
            val src = File(context.filesDir, HELPER_NAME)
            val assetSize = context.assets.openFd(HELPER_NAME).length
            if (!src.exists() || src.length() != assetSize) {
                context.assets.open(HELPER_NAME).use { input ->
                    src.outputStream().use { output -> input.copyTo(output) }
                }
                src.setExecutable(true)
            }
            val res = Shell.cmd("cp $src $HELPER_DEST && chmod 755 $HELPER_DEST").exec()
            if (!res.isSuccess) "helper copy failed" else null
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    /**
     * Root-writable staging root under /data/local/tmp. The root helper writes
     * the dump here; files created by root on emulated storage are `0660 root:
     * everybody` (FUSE-locked, unreadable by the app uid), so the pair is then
     * copied into [outDir] by the app itself and becomes app-owned/readable.
     */
    private const val STAGE_ROOT = "/data/local/tmp/il2cppdump"

    private fun stageDir(outDir: File): File = File(STAGE_ROOT, outDir.name)

    /** Copy a staged dump file into [outDir] as the app; returns error or null. */
    private fun stageOut(stage: File, outDir: File, name: String): String? {
        val src = File(stage, name)
        if (!src.isFile || src.length() == 0L) return "missing ${src.path}"
        return try {
            outDir.mkdirs()
            src.copyTo(File(outDir, name), overwrite = true)
            null
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    fun runScan(context: Context, pid: Int, outDir: File, anonOnly: Boolean): ScanResult {
        prepareHelper(context)?.let { return ScanResult(error = it) }
        val stage = stageDir(outDir)
        Shell.cmd("rm -rf '${stage.absolutePath}'").exec()
        val cmd = buildString {
            append(HELPER_DEST).append(' ').append(pid).append(' ')
            append('\'').append(stage.absolutePath).append('\'')
            if (anonOnly) append(" --anon")
        }
        val res = Shell.cmd(cmd).exec()
        val err = res.err.filter { it.isNotBlank() }.joinToString(" | ").ifBlank { null }
        if (!res.isSuccess) return ScanResult(error = err ?: "command failed")
        val copyErr = stageOut(stage, outDir, Exporter.EXPORT_METADATA)
        if (copyErr != null) return ScanResult(error = copyErr)

        var total = 0L
        var scanned = 0L
        var bytes = 0L
        val hits = mutableListOf<ScanHit>()
        val wrote = mutableListOf<String>()
        for (line in res.out) {
            when {
                line.startsWith("MAPS ") -> {
                    val p = line.removePrefix("MAPS ").split(' ')
                    if (p.size >= 3) {
                        total = p[0].toLongOrNull() ?: 0
                        scanned = p[1].toLongOrNull() ?: 0
                        bytes = p[2].toLongOrNull() ?: 0
                    }
                }
                line.startsWith("HIT ") -> {
                    val p = line.removePrefix("HIT ").split(' ')
                    if (p.size >= 2) {
                        val va = p[0].removePrefix("0x").toLongOrNull(16) ?: 0
                        val ver = p[1].toIntOrNull() ?: 0
                        hits += ScanHit(va, ver, p.getOrNull(2)?.ifEmpty { null })
                    }
                }
                line.startsWith("WROTE ") -> {
                    val p = line.removePrefix("WROTE ").split(' ')
                    if (p.isNotEmpty()) wrote += p[0]
                }
            }
        }
        // Report the app-owned final path, not the root staging path.
        val finalMeta = File(outDir, Exporter.EXPORT_METADATA)
        if (wrote.isNotEmpty()) wrote[wrote.size - 1] = finalMeta.absolutePath
        return ScanResult(total, scanned, bytes, hits, wrote, err)
    }

    fun dumpBinary(context: Context, pid: Int, outDir: File): BinaryDumpResult {
        prepareHelper(context)?.let { return BinaryDumpResult(error = it) }
        val stage = stageDir(outDir)
        Shell.cmd("rm -rf '${stage.absolutePath}'").exec()
        val cmd = "$HELPER_DEST $pid '${stage.absolutePath}' --bin"
        val res = Shell.cmd(cmd).exec()
        val err = res.err.filter { it.isNotBlank() }.joinToString(" | ").ifBlank { null }
        if (!res.isSuccess) return BinaryDumpResult(error = err ?: "command failed")
        val copyErr = stageOut(stage, outDir, Exporter.EXPORT_BINARY)
        if (copyErr != null) return BinaryDumpResult(error = copyErr)
        for (line in res.out) {
            if (line.startsWith("BIN ")) {
                val p = line.removePrefix("BIN ").split(' ')
                return BinaryDumpResult(
                    path = File(outDir, Exporter.EXPORT_BINARY).absolutePath,
                    size = p.getOrNull(1)?.toLongOrNull() ?: 0,
                    elfOk = p.getOrNull(2) == "1",
                    error = err,
                )
            }
        }
        L.d("IL2CPPDump", "bin no BIN line, out=${res.out.take(4)} err=$err")
        return BinaryDumpResult(error = err ?: "no output from helper")
    }
}
