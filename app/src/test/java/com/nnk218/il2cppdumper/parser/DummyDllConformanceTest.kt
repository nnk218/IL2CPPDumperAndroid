package com.nnk218.il2cppdumper.parser

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class DummyDllConformanceTest {

    @Test
    fun kotlinDummyDllMatchesOracleByteForByte() {
        for (name in TestHarness.fixtures()) {
            val goldDir = File(TestHarness.goldDir(name), "DummyDll")
            assumeTrue("${TestHarness.RESOURCE_HINT} (missing $name)", goldDir.isDirectory)

            val (ctx, bin, meta) = TestHarness.runPipeline(name)
            val files = generateDummyDll(ctx, bin, meta, ctx.version)

            val goldFiles = goldDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
            val goldNames = goldFiles.map { it.name }.toSet()
            val kotlinNames = files.keys.toSet()
            assertTrue(
                "$name: DummyDll file set mismatch (gold ${goldNames.size} vs kotlin ${kotlinNames.size})\n" +
                    "missing: ${goldNames - kotlinNames}\nextra: ${kotlinNames - goldNames}",
                goldNames == kotlinNames,
            )

            for (gf in goldFiles) {
                TestHarness.assertBytesEqual(name, "DummyDll/${gf.name}", gf.readBytes(), files[gf.name]?.toByteArray(Charsets.UTF_8) ?: ByteArray(0))
            }
        }
    }
}
