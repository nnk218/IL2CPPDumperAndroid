package com.nnk218.il2cppdumper.scan

import android.content.Context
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

    fun runScan(context: Context, pid: Int, outDir: File, anonOnly: Boolean): ScanResult {
        prepareHelper(context)?.let { return ScanResult(error = it) }
        val cmd = buildString {
            append(HELPER_DEST).append(' ').append(pid).append(' ')
            append('\'').append(outDir.absolutePath).append('\'')
            if (anonOnly) append(" --anon")
        }
        val res = Shell.cmd(cmd).exec()
        val err = res.err.filter { it.isNotBlank() }.joinToString(" | ").ifBlank { null }
        if (!res.isSuccess) return ScanResult(error = err ?: "command failed")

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
        return ScanResult(total, scanned, bytes, hits, wrote, err)
    }

    fun dumpBinary(context: Context, pid: Int, outDir: File): BinaryDumpResult {
        prepareHelper(context)?.let { return BinaryDumpResult(error = it) }
        val cmd = "$HELPER_DEST $pid '${outDir.absolutePath}' --bin"
        val res = Shell.cmd(cmd).exec()
        val err = res.err.filter { it.isNotBlank() }.joinToString(" | ").ifBlank { null }
        if (!res.isSuccess) return BinaryDumpResult(error = err ?: "command failed")
        for (line in res.out) {
            if (line.startsWith("BIN ")) {
                val p = line.removePrefix("BIN ").split(' ')
                return BinaryDumpResult(
                    path = p.getOrNull(0),
                    size = p.getOrNull(1)?.toLongOrNull() ?: 0,
                    elfOk = p.getOrNull(2) == "1",
                    error = err,
                )
            }
        }
        android.util.Log.d("IL2CPPDump", "bin no BIN line, out=${res.out.take(4)} err=$err")
        return BinaryDumpResult(error = err ?: "no output from helper")
    }
}
