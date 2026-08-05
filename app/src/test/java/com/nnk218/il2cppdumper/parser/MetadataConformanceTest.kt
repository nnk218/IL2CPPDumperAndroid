package com.nnk218.il2cppdumper.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class MetadataConformanceTest {

    private fun fingerprintMap(file: File): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        for (line in file.readLines()) {
            val i = line.indexOf('\t')
            assertTrue("malformed fingerprint line in ${file.path}: $line", i > 0)
            map[line.substring(0, i)] = line.substring(i + 1)
        }
        return map
    }

    @Test
    fun kotlinMetadataMatchesOracleFingerprint() {
        for (name in TestHarness.fixtures()) {
            val metaFile = File(TestHarness.pairDir(name), "global-metadata.dat")
            val goldFile = File(TestHarness.goldDir(name), "fingerprint.txt")
            assumeTrue("${TestHarness.RESOURCE_HINT} (missing $name)", metaFile.isFile && goldFile.isFile)

            val meta = Metadata(metaFile.readBytes())
            val expected = fingerprintMap(goldFile)
            val actual = meta.fingerprint().toMap()

            assertEquals("$name: fingerprint key sets differ", expected.keys, actual.keys)
            for (k in expected.keys) {
                assertEquals("$name::$k", expected[k], actual[k])
            }
        }
    }

    @Test
    fun kotlinMetadataVersionIsRefined() {
        for (name in TestHarness.fixtures()) {
            val metaFile = File(TestHarness.pairDir(name), "global-metadata.dat")
            assumeTrue("${TestHarness.RESOURCE_HINT} (missing $name)", metaFile.isFile)
            val meta = Metadata(metaFile.readBytes())
            assertTrue("$name: expected version >= 24, got ${meta.refinedVersion}",
                meta.refinedVersion >= 24.0)
        }
    }
}
