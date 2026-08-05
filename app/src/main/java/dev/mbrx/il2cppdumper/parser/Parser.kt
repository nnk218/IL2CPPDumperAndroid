package dev.mbrx.il2cppdumper.parser

import java.io.File

enum class ParsePhase {
    METADATA,
    BINARY,
    REGISTRATIONS,
    CONTEXT,
    SCRIPT,
    DUMP_CS,
    DUMMY_DLL,
}

fun interface ParseProgress {
    fun onProgress(phase: ParsePhase, fraction: Float)
}

data class ParseConfig(
    val dumpCs: Boolean = true,
    val dummyDll: Boolean = true,
    val dumpAttributes: Boolean = false,
    val dumpEvents: Boolean = false,
)

data class ParseResult(
    val methodCount: Int,
    val stringCount: Int,
    val metadataCount: Int,
    val metaMethodCount: Int,
    val addressCount: Int,
)

object Parser {

    fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig = ParseConfig(),
        progress: ParseProgress? = null,
    ): ParseResult {
        throw NotImplementedError(
            "M4b Phase 1 scaffold: parser logic lands in subsequent phases"
        )
    }
}
