package com.nnk218.il2cppdumper.parser

import java.io.File

/**
 * Stable API for the IL2CPP dump parser.
 *
 * Accepts validated artifacts (`global-metadata.dat` + `libil2cpp.so` paths),
 * a [ParseConfig] and optional progress, and produces the existing
 * [ParseResult] plus the dump artifacts (script.json, stringliteral.json,
 * Strings.txt, dump.cs, DummyDll) into `outDir`.
 *
 * The concrete implementations are thin architectural layers over the parser
 * backends ([ParserBackend]); callers should depend on this interface, not on
 * implementation details such as ELF parsing, metadata parsing, registration
 * discovery or export generation.
 */
interface DumpParser {
    /** The backend producing the output (kotlin / native / fallback). */
    val backend: ParserBackend

    fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig = ParseConfig(),
        progress: ParseProgress? = null,
    ): ParseResult
}

/** A [DumpParser] bound to a specific [ParserBackend]. */
class BackendDumpParser(override val backend: ParserBackend) : DumpParser {
    override fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig,
        progress: ParseProgress?,
    ): ParseResult = backend.parse(binaryPath, metadataPath, outDir, config, progress)
}

object Parsers {
    /** Production parser: native C++ with automatic Kotlin fallback. */
    fun provide(): DumpParser = BackendDumpParser(FallbackParserBackend())

    /** Reference parser: the pure Kotlin oracle port (JVM-safe). */
    fun reference(): DumpParser = BackendDumpParser(KotlinParserBackend)
}
