package com.nnk218.il2cppdumper.export

import android.content.Context
import android.util.Log
import com.nnk218.il2cppdumper.parser.DumpParser
import com.nnk218.il2cppdumper.parser.ParseConfig
import com.nnk218.il2cppdumper.parser.ParseProgress
import com.nnk218.il2cppdumper.parser.ParseResult
import com.nnk218.il2cppdumper.parser.Parsers
import java.io.File

/**
 * Shared "stage -> parse (native) -> publish" pipeline, used by both the rooted
 * scan flow (MapsScreen) and the non-root manual import flow (HomeScreen) so
 * the output handling stays identical. Parsing goes through the stable
 * [DumpParser] interface.
 */
object DumpRunner {

    const val TAG = "IL2CPPDump"

    /** Parser backend; swappable for tests. */
    var parser: DumpParser = Parsers.provide()

    class Result(val parseResult: ParseResult, val stagedDir: File, val publishedOut: File?)

    /**
     * @param sourceDir  dir holding `global-metadata.dat` + `libil2cpp.so`
     * @param publishDir dir where `out/` is published (root-visible Documents
     *                   when root is available, otherwise app-private)
     */
    fun parse(
        context: Context,
        packageName: String,
        sourceDir: File,
        publishDir: File,
        progress: ParseProgress,
    ): Result {
        val staged = DumpStager.stage(context, packageName, sourceDir)
        val stagedOut = File(staged, DumpStager.OUT_DIR)
        val r = parser.parse(
            binaryPath = Exporter.binaryFile(staged).absolutePath,
            metadataPath = Exporter.metadataFile(staged).absolutePath,
            outDir = stagedOut,
            config = ParseConfig(useNative = true),
            progress = progress,
        )
        var publishedOut: File? = null
        try {
            DumpStager.publishOutputs(packageName, publishDir, staged)
            publishedOut = File(publishDir, DumpStager.OUT_DIR)
        } catch (e: Exception) {
            Log.w(TAG, "publish failed", e)
        }
        return Result(r, staged, publishedOut)
    }
}