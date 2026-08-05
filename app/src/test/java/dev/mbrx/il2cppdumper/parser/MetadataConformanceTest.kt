package dev.mbrx.il2cppdumper.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class MetadataConformanceTest {

    private val FIXTURES = listOf("com.loadcomplete.minitales", "undyinghero")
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
        for (name in FIXTURES) {
            val metaFile = File(pairDir(name), "global-metadata.dat")
            val goldFile = File(goldDir(name), "fingerprint.txt")
            assumeTrue("$RESOURCE_HINT (missing $name)", metaFile.isFile && goldFile.isFile)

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
        for (name in FIXTURES) {
            val metaFile = File(pairDir(name), "global-metadata.dat")
            assumeTrue("$RESOURCE_HINT (missing $name)", metaFile.isFile)
            val meta = Metadata(metaFile.readBytes())
            assertTrue("$name: expected version >= 24, got ${meta.refinedVersion}",
                meta.refinedVersion >= 24.0)
        }
    }
}
