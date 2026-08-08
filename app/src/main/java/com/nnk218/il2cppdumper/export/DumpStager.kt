package com.nnk218.il2cppdumper.export

import android.content.Context
import java.io.File

object DumpStager {

    const val OUT_DIR = "out"

    /** App-private dir holding root-staged copies of the dump pair. */
    fun stagedDir(context: Context, packageName: String): File =
        File(context.filesDir, "dumps/$packageName")

    /**
     * Copy the dump pair from `dumpDir` into app-private storage so the parse
     * works on app-owned files. All dump pairs are app-owned (see
     * Exporter.dumpRoot / ScanRunner staging), so a plain File copy is always
     * correct — no root shell needed.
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
            metadata.copyTo(dstMeta, overwrite = true)
            binary.copyTo(dstBin, overwrite = true)
        }
        if (!dstMeta.isFile || !dstBin.isFile) throw IllegalStateException("staged files missing")

        val outDir = File(staged, OUT_DIR)
        outDir.mkdirs()
        return staged
    }

    /**
     * Copy the parsed outputs from app-private storage into the user-visible
     * dump dir (<dumpDir>/out). Plain File copy — both sides are app-owned.
     * Throws on failure.
     */
    fun publishOutputs(packageName: String, dumpDir: File, staged: File) {
        val stagedOut = File(staged, OUT_DIR)
        if (!stagedOut.isDirectory) throw IllegalStateException("no parse output to publish")
        val dstOut = File(dumpDir, OUT_DIR)
        dstOut.deleteRecursively()
        stagedOut.copyRecursively(dstOut)
    }
}
