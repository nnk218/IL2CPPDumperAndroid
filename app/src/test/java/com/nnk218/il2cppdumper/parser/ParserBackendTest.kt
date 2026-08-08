package com.nnk218.il2cppdumper.parser

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Formal backends: Kotlin is the reference (JVM-safe), native C++ is the
 * production backend with automatic Kotlin fallback. Drift between the two is
 * additionally guarded by scripts/verify_native.sh (C++ vs oracle golds).
 */
class ParserBackendTest {

    @Test
    fun referenceBackendIsKotlin() {
        assertEquals("kotlin", Parsers.reference().backend.name)
    }

    @Test
    fun productionBackendFallsBackToKotlin() {
        // A failing primary must transparently fall back to the Kotlin backend.
        val failing = object : ParserBackend {
            override val name: String = "failing"
            override fun parse(
                binaryPath: String,
                metadataPath: String,
                outDir: File,
                config: ParseConfig,
                progress: ParseProgress?,
            ): ParseResult = throw RuntimeException("boom")
        }
        val backend = FallbackParserBackend(failing, KotlinParserBackend)

        val lib = File(TestHarness.pairDir("com.loadcomplete.minitales"), "libil2cpp.so")
        val metaFile = File(TestHarness.pairDir("com.loadcomplete.minitales"), "global-metadata.dat")
        assumeTrue(TestHarness.RESOURCE_HINT, lib.isFile && metaFile.isFile)
        val outDir = File(System.getProperty("java.io.tmpdir"), "backend-fallback-" + System.nanoTime())
        try {
            val result = backend.parse(
                binaryPath = lib.absolutePath,
                metadataPath = metaFile.absolutePath,
                outDir = outDir,
                config = ParseConfig(),
                progress = null,
            )
            assertEquals(214588, result.methodCount)
        } finally {
            outDir.deleteRecursively()
        }
    }
}
