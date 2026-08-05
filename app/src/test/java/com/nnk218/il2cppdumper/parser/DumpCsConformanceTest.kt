package com.nnk218.il2cppdumper.parser

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class DumpCsConformanceTest {

    @Test
    fun kotlinDumpCsMatchesOracleByteForByte() {
        for (name in TestHarness.fixtures()) {
            val gold = File(TestHarness.goldDir(name), "dump.cs")
            assumeTrue("${TestHarness.RESOURCE_HINT} (missing $name)", gold.isFile)

            val (ctx, bin, meta) = TestHarness.runPipeline(name)
            val text = generateDumpCs(ctx, bin, meta, ctx.version)

            TestHarness.assertBytesEqual(name, "dump.cs", gold.readBytes(), text.toByteArray(Charsets.UTF_8))
        }
    }
}
