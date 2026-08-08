package com.nnk218.il2cppdumper.parser

import com.nnk218.il2cppdumper.native.NativeParseProgress
import com.nnk218.il2cppdumper.native.NativeParser
import java.io.File

/**
 * Formal parser backends. Both consume the same validated inputs (metadata +
 * binary paths, config, progress) and must produce byte-for-byte identical
 * artifacts — the Kotlin conformance suite and `scripts/verify_native.sh`
 * jointly prevent drift between them.
 */
interface ParserBackend {
    val name: String

    fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig,
        progress: ParseProgress?,
    ): ParseResult
}

/** Reference/fallback backend: the pure Kotlin oracle port (useNative=false). */
object KotlinParserBackend : ParserBackend {
    override val name: String = "kotlin"

    override fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig,
        progress: ParseProgress?,
    ): ParseResult = Parser.parse(binaryPath, metadataPath, outDir, config.copy(useNative = false), progress)
}

/** Production backend: native C++ via JNI (skips the Kotlin orchestrator). */
object NativeParserBackend : ParserBackend {
    override val name: String = "native"

    override fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig,
        progress: ParseProgress?,
    ): ParseResult {
        val counts = NativeParser.parse(
            binaryPath, metadataPath, outDir.absolutePath,
            config.dumpCs, config.dummyDll, config.dumpAttributes, config.dumpEvents,
            progress?.let { p ->
                NativeParseProgress { phase, fraction -> p.onProgress(nativePhaseToParsePhase(phase), fraction) }
            },
        )
        return ParseResult(
            counts[0].toInt(), counts[1].toInt(), counts[2].toInt(),
            counts[3].toInt(), counts[4].toInt(),
        )
    }
}

/** Production-with-fallback: tries [primary], falls back to [fallback] on failure. */
class FallbackParserBackend(
    private val primary: ParserBackend = NativeParserBackend,
    private val fallback: ParserBackend = KotlinParserBackend,
) : ParserBackend {
    override val name: String = "${primary.name}+fallback:${fallback.name}"

    override fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig,
        progress: ParseProgress?,
    ): ParseResult = try {
        primary.parse(binaryPath, metadataPath, outDir, config, progress)
    } catch (t: Throwable) {
        fallback.parse(binaryPath, metadataPath, outDir, config, progress)
    }
}
