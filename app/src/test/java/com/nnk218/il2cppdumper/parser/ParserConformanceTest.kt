package com.nnk218.il2cppdumper.parser

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ParserConformanceTest {

    private val OUTPUTS = listOf(Parser.FILE_SCRIPT, Parser.FILE_STRING_LITERAL, Parser.FILE_STRINGS, Parser.FILE_DUMP_CS)

    @Test
    fun parserOutputsMatchGoldByteForByte() {
        val tmp = File(System.getProperty("java.io.tmpdir"), "il2cpp-parser-test-" + System.nanoTime())
        try {
            for (name in TestHarness.fixtures()) {
                val lib = File(TestHarness.pairDir(name), "libil2cpp.so")
                val metaFile = File(TestHarness.pairDir(name), "global-metadata.dat")
                assumeTrue("${TestHarness.RESOURCE_HINT} (missing $name)", lib.isFile && metaFile.isFile)

                val outDir = File(tmp, name)
                val progress = mutableListOf<Pair<ParsePhase, Float>>()
                val result = Parser.parse(
                    binaryPath = lib.absolutePath,
                    metadataPath = metaFile.absolutePath,
                    outDir = outDir,
                    config = ParseConfig(),
                    progress = ParseProgress { phase, fraction -> progress.add(phase to fraction) },
                )

                for (out in OUTPUTS) {
                    val gold = File(TestHarness.goldDir(name), out)
                    assumeTrue("${TestHarness.RESOURCE_HINT} (missing $out for $name)", gold.isFile)
                    TestHarness.assertBytesEqual(name, out, gold.readBytes(), File(outDir, out).readBytes())
                }

                val goldDll = File(TestHarness.goldDir(name), "DummyDll")
                val kotlinDll = File(outDir, "DummyDll")
                assertTrue("$name: missing DummyDll dir", kotlinDll.isDirectory)
                val goldFiles = goldDll.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
                val kotlinFiles = kotlinDll.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
                assertTrue(
                    "$name: DummyDll file count ${kotlinFiles.size} != gold ${goldFiles.size}",
                    kotlinFiles.size == goldFiles.size,
                )
                for ((gf, kf) in goldFiles.zip(kotlinFiles)) {
                    TestHarness.assertBytesEqual(name, "DummyDll/${gf.name}", gf.readBytes(), kf.readBytes())
                }

                assertTrue("$name: progress not reported", progress.isNotEmpty())
                val lastFraction = progress.last().second
                assertTrue("$name: progress did not reach 1.0 (got $lastFraction)", lastFraction >= 1.0f)

                assertTrue("$name: method count mismatch", result.methodCount > 0)
            }
        } finally {
            tmp.deleteRecursively()
        }
    }
}
