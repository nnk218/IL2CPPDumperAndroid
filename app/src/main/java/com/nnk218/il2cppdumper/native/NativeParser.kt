package com.nnk218.il2cppdumper.native

/**
 * Callback receiving parse progress. `phase` mirrors [ParsePhase] order:
 * 0=Metadata, 1=Binary, 2=Registrations, 3=Context, 4=Script, 5=DumpCs,
 * 6=DummyDll. Invoked on the calling thread.
 */
fun interface NativeParseProgress {
    fun onProgress(phase: Int, fraction: Float)
}

/**
 * JNI facade over the C++ port of Metadata.kt / Elf.kt (app/src/main/cpp).
 *
 * Each call copies the input ByteArray into native memory, parses it, and
 * returns the result — no state is kept across calls, so these are safe to
 * call from any thread.
 */
object NativeParser {

    init {
        System.loadLibrary("il2cppnative")
    }

    /** g_CodeRegistration / g_MetadataRegistration addresses, 0 when absent. */
    external fun symbolSearch(elfBytes: ByteArray): LongArray

    /** Applies dynamic relocations and returns the patched copy of the ELF. */
    external fun applyRelocations(elfBytes: ByteArray): ByteArray

    /** key<TAB>value lines matching elf_fingerprint.py output. */
    external fun elfFingerprint(elfBytes: ByteArray): Array<String>

    /** key<TAB>value lines matching Metadata.kt fingerprint(). */
    external fun metadataFingerprint(metadataBytes: ByteArray): Array<String>

    /** Quick sanity counts (version, typeDefs, methods, ...) from the header. */
    external fun metadataSummary(metadataBytes: ByteArray): Array<String>

    /**
     * Full native parse pipeline (port of Parser.kt): reads the pair, writes
     * script.json / stringliteral.json / Strings.txt / dump.cs / DummyDll into
     * [outDir], returns {methods, strings, metadata, metaMethods, addresses}.
     * Throws RuntimeException on parse failure.
     */
    external fun parse(
        binaryPath: String,
        metadataPath: String,
        outDir: String,
        dumpCs: Boolean,
        dummyDll: Boolean,
        dumpAttributes: Boolean,
        dumpEvents: Boolean,
        progress: NativeParseProgress?,
    ): LongArray
}
