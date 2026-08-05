package com.nnk218.il2cppdumper.parser

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ScriptJsonConformanceTest {

    private fun manifest(name: String): Map<String, Int> {
        val f = File(TestHarness.goldDir(name), "manifest.json")
        assumeTrue("${TestHarness.RESOURCE_HINT} (missing manifest $name)", f.isFile)
        val text = f.readText()
        val out = HashMap<String, Int>()
        val re = Regex("\"([a-zA-Z]+)\":\\s*(\\d+)")
        for (m in re.findAll(text)) out[m.groupValues[1]] = m.groupValues[2].toInt()
        return out
    }

    private fun runPipeline(name: String): LinkedHashMap<String, Any> {
        val (ctx, bin, meta) = TestHarness.runPipeline(name)
        return buildScript(ctx, bin, meta, ctx.version)
    }

    @Test
    fun kotlinScriptJsonMatchesOracleByteForByte() {
        for (name in TestHarness.fixtures()) {
            val gold = File(TestHarness.goldDir(name), "script.json")
            assumeTrue("${TestHarness.RESOURCE_HINT} (missing $name)", gold.isFile)

            val jsonOut = runPipeline(name)
            val text = JsonWriter.dump(jsonOut)

            TestHarness.assertBytesEqual(name, "script.json", gold.readBytes(), text.toByteArray(Charsets.UTF_8))
        }
    }

    @Test
    fun kotlinScriptJsonMatchesManifestCounts() {
        for (name in TestHarness.fixtures()) {
            val jsonOut = runPipeline(name)
            val expected = manifest(name)

            val methods = (jsonOut["ScriptMethod"] as List<*>).size
            val strings = (jsonOut["ScriptString"] as List<*>).size
            val metadata = (jsonOut["ScriptMetadata"] as List<*>).size
            val metaMethods = (jsonOut["ScriptMetadataMethod"] as List<*>).size
            val addresses = (jsonOut["Addresses"] as List<*>).size

            assertEquals("$name: ScriptMethod count", expected["methods"], methods)
            assertEquals("$name: ScriptString count", expected["strings"], strings)
            assertEquals("$name: ScriptMetadata count", expected["metadata"], metadata)
            assertEquals("$name: ScriptMetadataMethod count", expected["metaMethods"], metaMethods)
            assertEquals("$name: Addresses count", expected["addresses"], addresses)
        }
    }
}
