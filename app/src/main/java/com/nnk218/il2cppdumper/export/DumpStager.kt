package com.nnk218.il2cppdumper.export

import android.content.Context
import com.topjohnwu.superuser.Shell
import java.io.File

object DumpStager {

    const val OUT_DIR = "out"

    /** App-private dir holding root-staged copies of the dump pair. */
    fun stagedDir(context: Context, packageName: String): File =
        File(context.filesDir, "dumps/$packageName")

    /**
     * Copy the dump pair from `dumpDir` into app-private storage so the app
     * process can read them without broad storage permissions. With root this
     * goes through a shell copy (the Documents dump dir isn't readable by the
     * app process on scoped storage); without root it copies directly — which
     * only works when dumpDir is an app-private dir (see Exporter.dumpRoot).
     * Returns the staged dir, or throws on failure.
     */
    fun stage(context: Context, packageName: String, dumpDir: File): File {
        val staged = stagedDir(context, packageName)
        staged.mkdirs()

        val metadata = File(dumpDir, Exporter.EXPORT_METADATA)
        val binary = File(dumpDir, Exporter.EXPORT_BINARY)
        val dstMeta = File(staged, Exporter.EXPORT_METADATA)
        val dstBin = File(staged, Exporter.EXPORT_BINARY)

        if (!metadata.isFile) throw IllegalStateException("missing ${Exporter.EXPORT_METADATA} in dump dir")
        if (!binary.isFile) throw IllegalStateException("missing ${Exporter.EXPORT_BINARY} in dump dir")

        if (dstMeta.length() != metadata.length() || dstBin.length() != binary.length()) {
            if (Shell.isAppGrantedRoot() == true) {
                val cmd = buildString {
                    append("mkdir -p '").append(staged.absolutePath).append("' && ")
                    append("cp -f '").append(metadata.absolutePath).append("' '").append(dstMeta.absolutePath).append("' && ")
                    append("cp -f '").append(binary.absolutePath).append("' '").append(dstBin.absolutePath).append("' && ")
                    append("chmod 644 '").append(dstMeta.absolutePath).append("' '").append(dstBin.absolutePath).append('\'')
                }
                val res = Shell.cmd(cmd).exec()
                if (!res.isSuccess) {
                    val err = res.err.filter { it.isNotBlank() }.joinToString(" | ").ifBlank { "root copy failed" }
                    throw IllegalStateException(err)
                }
            } else {
                metadata.copyTo(dstMeta, overwrite = true)
                binary.copyTo(dstBin, overwrite = true)
            }
        }
        if (!dstMeta.isFile || !dstBin.isFile) throw IllegalStateException("staged files missing")

        val outDir = File(staged, OUT_DIR)
        outDir.mkdirs()
        return staged
    }

    /**
     * Copy the parsed outputs from app-private storage into the user-visible
     * dump dir (<dumpDir>/out). With root this goes through a shell copy (the
     * Documents dir is not writable by the app process on scoped storage);
     * without root it copies directly — which only works when dumpDir is an
     * app-private dir (see Exporter.dumpRoot). Throws on failure.
     */
    fun publishOutputs(packageName: String, dumpDir: File, staged: File) {
        val stagedOut = File(staged, OUT_DIR)
        if (!stagedOut.isDirectory) throw IllegalStateException("no parse output to publish")
        val dstOut = File(dumpDir, OUT_DIR)
        if (Shell.isAppGrantedRoot() != true) {
            dstOut.deleteRecursively()
            stagedOut.copyRecursively(dstOut)
            return
        }
        val cmd = buildString {
            append("mkdir -p '").append(dstOut.parentFile.absolutePath).append("' && ")
            append("rm -rf '").append(dstOut.absolutePath).append("' && ")
            append("cp -r '").append(stagedOut.absolutePath).append("' '").append(dstOut.absolutePath).append("' && ")
            append("chmod -R a+rX '").append(dstOut.absolutePath).append('\'')
        }
        val res = Shell.cmd(cmd).exec()
        if (!res.isSuccess) {
            val err = res.err.filter { it.isNotBlank() }.joinToString(" | ").ifBlank { "publish failed" }
            throw IllegalStateException(err)
        }
    }
}
