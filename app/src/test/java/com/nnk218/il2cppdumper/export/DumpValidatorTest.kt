package com.nnk218.il2cppdumper.export

import com.nnk218.il2cppdumper.parser.TestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class DumpValidatorTest {

    private fun pair(name: String): Pair<File, File> =
        File(TestHarness.pairDir(name), Exporter.EXPORT_METADATA) to
            File(TestHarness.pairDir(name), Exporter.EXPORT_BINARY)

    private fun temp(name: String): File =
        File(System.getProperty("java.io.tmpdir"), "val-$name-" + System.nanoTime())

    @Test
    fun validFixturePairPasses() {
        val (meta, bin) = pair("com.loadcomplete.minitales")
        assumeTrue(TestHarness.RESOURCE_HINT, meta.isFile && bin.isFile)
        assertEquals(emptyList<String>(), DumpValidator.validate(meta, bin))
    }

    @Test
    fun validFixtureAllGamesPass() {
        for (name in TestHarness.fixtures()) {
            val (meta, bin) = pair(name)
            assumeTrue(TestHarness.RESOURCE_HINT, meta.isFile && bin.isFile)
            assertEquals("$name should validate", emptyList<String>(), DumpValidator.validate(meta, bin))
        }
    }

    @Test
    fun missingPairReportsBoth() {
        val dir = temp("missing")
        dir.mkdirs()
        val errors = DumpValidator.validateDir(dir)
        assertTrue(errors.any { it.contains(Exporter.EXPORT_METADATA) })
        assertTrue(errors.any { it.contains(Exporter.EXPORT_BINARY) })
    }

    @Test
    fun badMetadataMagicFails() {
        val (meta, bin) = pair("com.loadcomplete.minitales")
        assumeTrue(TestHarness.RESOURCE_HINT, meta.isFile && bin.isFile)
        val bad = temp("magic")
        bad.writeBytes(ByteArray(64) { 0x41 })
        val errors = DumpValidator.validate(bad, bin)
        assertTrue("expected magic error, got $errors", errors.any { it.contains("magic") })
    }

    @Test
    fun truncatedMetadataFails() {
        val (meta, bin) = pair("com.loadcomplete.minitales")
        assumeTrue(TestHarness.RESOURCE_HINT, meta.isFile && bin.isFile)
        val truncated = temp("truncated-meta")
        meta.copyTo(truncated, overwrite = true)
        truncated.writeBytes(truncated.readBytes().copyOf(4))
        val errors = DumpValidator.validate(truncated, bin)
        assertTrue("expected too-small error, got $errors", errors.isNotEmpty())
    }

    @Test
    fun nonElfBinaryFails() {
        val (meta, bin) = pair("com.loadcomplete.minitales")
        assumeTrue(TestHarness.RESOURCE_HINT, meta.isFile && bin.isFile)
        val bad = temp("not-elf")
        bad.writeBytes(ByteArray(128) { 0x42 })
        val errors = DumpValidator.validate(meta, bad)
        assertTrue("expected ELF error, got $errors", errors.any { it.contains("ELF") })
    }

    @Test
    fun truncatedBinaryFails() {
        val (meta, bin) = pair("com.loadcomplete.minitales")
        assumeTrue(TestHarness.RESOURCE_HINT, meta.isFile && bin.isFile)
        val truncated = temp("truncated-bin")
        bin.copyTo(truncated, overwrite = true)
        truncated.writeBytes(truncated.readBytes().copyOf(32))
        val errors = DumpValidator.validate(meta, truncated)
        assertTrue("expected too-small error, got $errors", errors.any { it.contains("too small") })
    }
}
