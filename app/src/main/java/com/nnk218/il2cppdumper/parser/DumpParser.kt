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
 * The concrete implementation is a thin architectural layer over the oracle
 * port (`Parser`); it must stay byte-for-byte identical to it. Callers
 * (DumpRunner, tests) should depend on this interface, not on implementation
 * details such as ELF parsing, metadata parsing, registration discovery or
 * export generation.
 */
interface DumpParser {
    fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig = ParseConfig(),
        progress: ParseProgress? = null,
    ): ParseResult
}

/** Canonical implementation: delegates unchanged to the oracle port. */
object KotlinDumpParser : DumpParser {
    override fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: File,
        config: ParseConfig,
        progress: ParseProgress?,
    ): ParseResult = Parser.parse(binaryPath, metadataPath, outDir, config, progress)
}

object Parsers {
    /** The default parser used by the application pipeline. */
    fun provide(): DumpParser = KotlinDumpParser
}
