package dev.mbrx.il2cppdumper.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class HarnessTest {

    private data class Manifest(
        val methods: Int,
        val strings: Int,
        val metadata: Int,
        val metaMethods: Int,
        val addresses: Int,
        val dummyDllFiles: Int,
    )

    private val EXPECTED = mapOf(
        "com.loadcomplete.minitales" to Manifest(214588, 12337, 8174, 25201, 235580, 99),
        "undyinghero" to Manifest(184660, 18268, 12783, 26535, 205771, 105),
    )

    private val RESOURCE_HINT = "fixtures/goldens missing: run scripts/sync_fixtures.sh and scripts/make_golden.sh"

    private fun resourcesDir(): File {
        System.getProperty("parser.resources")?.let { return File(it) }
        val cwd = File("").absoluteFile
        for (rel in listOf("src/test/resources", "app/src/test/resources")) {
            val f = File(cwd, rel)
            if (f.isDirectory) return f
        }
        return File(cwd, "src/test/resources")
    }

    private fun pairDir(name: String): File = File(File(resourcesDir(), "pairs"), name)

    private fun goldDir(name: String): File = File(File(resourcesDir(), "gold"), name)

    private fun assertWellFormedPair(name: String, metadataSize: Int) {
        val dir = pairDir(name)
        val meta = File(dir, "global-metadata.dat")
        val bin = File(dir, "libil2cpp.so")
        assumeTrue("$RESOURCE_HINT (missing pair '$name')", meta.isFile && bin.isFile)

        val m = meta.readBytes()
        assertEquals(metadataSize, m.size)
        assertEquals(0xAF.toByte(), m[0])
        assertEquals(0x1B.toByte(), m[1])
        assertEquals(0xB1.toByte(), m[2])
        assertEquals(0xFA.toByte(), m[3])

        val b = bin.readBytes()
        assertEquals(0x7F.toByte(), b[0])
        assertEquals('E'.code.toByte(), b[1])
        assertEquals('L'.code.toByte(), b[2])
        assertEquals('F'.code.toByte(), b[3])
        assertEquals(2, b[4].toInt()) // ELF64
    }

    @Test
    fun minitalesPairIsWellFormed() = assertWellFormedPair("com.loadcomplete.minitales", 16 * 1024 * 1024)

    @Test
    fun undyingHeroPairIsWellFormed() = assertWellFormedPair("undyinghero", 13247540)

    private fun manifestValue(name: String, key: String): Int {
        val text = File(goldDir(name), "manifest.json").readText()
        val m = Regex("\"$key\"\\s*:\\s*(\\d+)").find(text)
            ?: error("key '$key' missing from $name/manifest.json")
        return m.groupValues[1].toInt()
    }

    @Test
    fun oracleGoldensMatchKnownCounts() {
        for ((name, expected) in EXPECTED) {
            val manifestFile = File(goldDir(name), "manifest.json")
            assumeTrue("$RESOURCE_HINT (missing gold '$name')", manifestFile.isFile)

            val actual = Manifest(
                manifestValue(name, "methods"),
                manifestValue(name, "strings"),
                manifestValue(name, "metadata"),
                manifestValue(name, "metaMethods"),
                manifestValue(name, "addresses"),
                manifestValue(name, "dummyDllFiles"),
            )
            assertEquals("oracle manifest counts for $name", expected, actual)
        }
    }

    @Test
    fun oracleGoldensHaveExpectedArtifacts() {
        for (name in EXPECTED.keys) {
            val gold = goldDir(name)
            assumeTrue("$RESOURCE_HINT (missing gold '$name')", gold.isDirectory)
            for (artifact in listOf("script.json", "stringliteral.json", "Strings.txt", "dump.cs")) {
                val f = File(gold, artifact)
                assertTrue("$name/$artifact missing", f.isFile)
                assertTrue("$name/$artifact empty", f.length() > 100)
            }
            val dummyDll = File(gold, "DummyDll")
            assertTrue("$name/DummyDll missing", dummyDll.isDirectory)
            val files = dummyDll.listFiles() ?: emptyArray()
            assertEquals("$name/DummyDll file count", EXPECTED[name]!!.dummyDllFiles, files.size)
        }
    }
}
