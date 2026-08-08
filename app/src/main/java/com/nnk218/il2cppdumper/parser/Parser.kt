package com.nnk218.il2cppdumper.parser

import java.io.File
import java.util.Locale

enum class ParsePhase {
    METADATA,
    BINARY,
    REGISTRATIONS,
    CONTEXT,
    SCRIPT,
    DUMP_CS,
    DUMMY_DLL,
}

/** Maps the native parse phase int (mirrors ParsePhase order) to the enum. */
internal fun nativePhaseToParsePhase(phase: Int): ParsePhase = when (phase) {
    0 -> ParsePhase.METADATA
    1 -> ParsePhase.BINARY
    2 -> ParsePhase.REGISTRATIONS
    3 -> ParsePhase.CONTEXT
    4 -> ParsePhase.SCRIPT
    5 -> ParsePhase.DUMP_CS
    else -> ParsePhase.DUMMY_DLL
}

fun interface ParseProgress {
    fun onProgress(phase: ParsePhase, fraction: Float)
}

data class ParseConfig(
    val dumpCs: Boolean = true,
    val dummyDll: Boolean = true,
    val dumpAttributes: Boolean = false,
    val dumpEvents: Boolean = false,
    val useNative: Boolean = false,
)

data class ParseResult(
    val methodCount: Int,
    val stringCount: Int,
    val metadataCount: Int,
    val metaMethodCount: Int,
    val addressCount: Int,
)

object Parser {

    const val FILE_SCRIPT = "script.json"
    const val FILE_STRING_LITERAL = "stringliteral.json"
    const val FILE_STRINGS = "Strings.txt"
    const val FILE_DUMP_CS = "dump.cs"
    const val DIR_DUMMY_DLL = "DummyDll"

    private fun report(progress: ParseProgress?, phase: ParsePhase, fraction: Float) {
        progress?.onProgress(phase, fraction)
    }

    fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig = ParseConfig(),
        progress: ParseProgress? = null,
    ): ParseResult {
        // Opt-in native backend: byte-identical C++ port of this pipeline
        // (verified against the oracle golds). Default stays on the Kotlin
        // parser so JVM conformance tests never touch JNI. If the native
        // backend throws (corrupt pair, unknown version), fall back to the
        // Kotlin path below.
        if (config.useNative) {
            try {
                val counts = com.nnk218.il2cppdumper.native.NativeParser.parse(
                    binaryPath, metadataPath, outDir.absolutePath,
                    config.dumpCs, config.dummyDll, config.dumpAttributes, config.dumpEvents,
                    progress?.let { p ->
                        com.nnk218.il2cppdumper.native.NativeParseProgress { phase, fraction ->
                            p.onProgress(nativePhaseToParsePhase(phase), fraction)
                        }
                    },
                )
                return ParseResult(
                    counts[0].toInt(), counts[1].toInt(), counts[2].toInt(),
                    counts[3].toInt(), counts[4].toInt(),
                )
            } catch (e: Exception) {
                android.util.Log.w("IL2CPPDump", "native parse failed, falling back to Kotlin parser", e)
            }
        }
        report(progress, ParsePhase.METADATA, 0.02f)
        val meta = Metadata(File(metadataPath).readBytes())

        report(progress, ParsePhase.BINARY, 0.08f)
        var version = meta.refinedVersion
        val bin = Elf64Binary(File(binaryPath).readBytes())
        bin.applyRelocations()
        report(progress, ParsePhase.BINARY, 0.16f)

        report(progress, ParsePhase.REGISTRATIONS, 0.20f)
        var codeReg = 0L
        var metaReg = 0L
        val (cs, ms) = bin.symbolSearch()
        codeReg = cs
        metaReg = ms
        var foundByScan = false
        if (!(codeReg != 0L && metaReg != 0L)) {
            var muCount = 0
            if (meta.usagePairs.isNotEmpty()) {
                var maxDst = -1L
                for (pair in meta.usagePairs) if (pair[0] > maxDst) maxDst = pair[0]
                muCount = maxDst.toInt() + 1
            }
            val sh = SectionHelper(bin, version, meta.methods.size, meta.typeDefs.size, meta.images.size, muCount)
            codeReg = sh.findCodeRegistration()
            metaReg = sh.findMetadataRegistration()
            if (codeReg == 0L || metaReg == 0L) {
                throw IllegalStateException("could not locate registrations in binary")
            }
            foundByScan = true
        }
        if (foundByScan) {
            val t = autoPlusInit(bin, meta, version, codeReg, metaReg)
            version = t.first
            codeReg = t.second
            metaReg = t.third
        }
        bin.version = version
        report(progress, ParsePhase.REGISTRATIONS, 0.45f)

        report(progress, ParsePhase.CONTEXT, 0.50f)
        val ctx = Il2CppContext(bin, meta, version)
        if (!init(ctx, bin, version, codeReg, metaReg)) {
            throw IllegalStateException("failed to decode registrations")
        }
        report(progress, ParsePhase.CONTEXT, 0.55f)

        report(progress, ParsePhase.SCRIPT, 0.58f)
        outDir.deleteRecursively()
        outDir.mkdirs()
        val counts = writeScriptOutputs(ctx, bin, meta, version, outDir)
        report(progress, ParsePhase.SCRIPT, 0.80f)

        if (config.dumpCs) {
            report(progress, ParsePhase.DUMP_CS, 0.84f)
            val gen = DumpCsGenerator(ctx, bin, meta, version)
            java.io.File(outDir, FILE_DUMP_CS).bufferedWriter(Charsets.UTF_8).use { w ->
                gen.generateTo(w, mapOf("DumpAttribute" to config.dumpAttributes, "DumpEvent" to config.dumpEvents))
            }
            report(progress, ParsePhase.DUMP_CS, 0.92f)
        }

        if (config.dummyDll) {
            report(progress, ParsePhase.DUMMY_DLL, 0.94f)
            val files = generateDummyDll(ctx, bin, meta, version, config.dumpAttributes, config.dumpEvents)
            val dummyDir = File(outDir, DIR_DUMMY_DLL)
            dummyDir.mkdirs()
            for ((name, content) in files) {
                writeText(dummyDir, name, content)
            }
            report(progress, ParsePhase.DUMMY_DLL, 1.0f)
        } else {
            report(progress, ParsePhase.DUMP_CS, 1.0f)
        }

        return ParseResult(counts[0], counts[1], counts[2], counts[3], counts[4])
    }

    private fun writeScriptOutputs(
        ctx: Il2CppContext,
        bin: Elf64Binary,
        meta: Metadata,
        version: Double,
        outDir: File,
    ): IntArray {
        val jsonOut = buildScript(ctx, bin, meta, version)
        writeText(outDir, FILE_SCRIPT, JsonWriter.dump(jsonOut))
        val literals = ArrayList<LinkedHashMap<String, Any>>()
        for (s in jsonOut["ScriptString"] as List<*>) {
            val entry = s as LinkedHashMap<*, *>
            val address = entry["Address"] as? Long ?: 0L
            literals.add(linkedMapOf(
                "value" to (entry["Value"] as? String ?: ""),
                "address" to String.format(Locale.ROOT, "0x%X", address),
            ))
        }
        writeText(outDir, FILE_STRING_LITERAL, JsonWriter.dump(literals))

        val allStrings = meta.readAllStrings()
        writeText(
            outDir,
            FILE_STRINGS,
            if (allStrings.isEmpty()) "" else allStrings.joinToString("\n", postfix = "\n"),
        )
        return intArrayOf(
            (jsonOut["ScriptMethod"] as List<*>).size,
            (jsonOut["ScriptString"] as List<*>).size,
            (jsonOut["ScriptMetadata"] as List<*>).size,
            (jsonOut["ScriptMetadataMethod"] as List<*>).size,
            (jsonOut["Addresses"] as List<*>).size,
        )
    }

    private fun writeText(dir: File, name: String, content: String) {
        File(dir, name).writeBytes(content.toByteArray(Charsets.UTF_8))
    }
}
