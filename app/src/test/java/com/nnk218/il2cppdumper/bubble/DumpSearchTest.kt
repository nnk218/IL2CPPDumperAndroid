package com.nnk218.il2cppdumper.bubble

import com.nnk218.il2cppdumper.parser.TestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class DumpSearchTest {

    private fun goldScriptJson(name: String): File =
        File(TestHarness.goldDir(name), "script.json")

    @Test
    fun parseScriptJsonBuildsExpectedIndex() {
        val f = goldScriptJson("com.loadcomplete.minitales")
        assumeTrue(TestHarness.RESOURCE_HINT, f.isFile)

        val entries = DumpSearch.parseScriptJson(f.readText())
        // ScriptMethod + ScriptString + ScriptMetadata + ScriptMetadataMethod
        assertEquals(214588 + 12337 + 8174 + 25201, entries.size)
        assertTrue(entries.all { it.name.isNotEmpty() })
    }

    @Test
    fun filterMatchesCaseInsensitiveSubstring() {
        val f = goldScriptJson("com.loadcomplete.minitales")
        assumeTrue(TestHarness.RESOURCE_HINT, f.isFile)
        val entries = DumpSearch.parseScriptJson(f.readText())

        val hits = DumpSearch.filter(entries, "getcomponent")
        assertTrue("expected GetComponent hits, got ${hits.size}", hits.isNotEmpty())
        assertTrue(hits.all { it.name.contains("GetComponent", ignoreCase = true) })
        assertTrue(hits.size <= DumpSearch.MAX_RESULTS)
    }

    @Test
    fun filterEmptyQueryReturnsEmpty() {
        val entries = listOf(DumpEntry("Foo.Bar", 0x1234L))
        assertEquals(emptyList<DumpEntry>(), DumpSearch.filter(entries, "  "))
        assertEquals(emptyList<DumpEntry>(), DumpSearch.filter(entries, ""))
    }

    @Test
    fun filterKeepsRva() {
        val f = goldScriptJson("com.loadcomplete.minitales")
        assumeTrue(TestHarness.RESOURCE_HINT, f.isFile)
        val entries = DumpSearch.parseScriptJson(f.readText())

        val hits = DumpSearch.filter(entries, "Update")
        assertTrue(hits.isNotEmpty())
        assertTrue(hits.any { it.rva != 0L })
    }

    @Test
    fun filterCapsAtMaxResults() {
        val entries = (0 until 1000).map { DumpEntry("Common.Prefix$it", it.toLong()) }
        val hits = DumpSearch.filter(entries, "prefix")
        assertEquals(DumpSearch.MAX_RESULTS, hits.size)
    }
}
