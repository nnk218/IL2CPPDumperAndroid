package com.nnk218.il2cppdumper.parser

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import java.io.File

object TestHarness {

    const val RESOURCE_HINT = "fixtures/goldens missing: run scripts/sync_fixtures.sh and scripts/make_golden.sh"

    fun resourcesDir(): File {
        System.getProperty("parser.resources")?.let { return File(it) }
        val cwd = File("").absoluteFile
        for (rel in listOf("src/test/resources", "app/src/test/resources")) {
            val f = File(cwd, rel)
            if (f.isDirectory) return f
        }
        return File(cwd, "src/test/resources")
    }

    fun pairDir(name: String): File = File(File(resourcesDir(), "pairs"), name)

    fun goldDir(name: String): File = File(File(resourcesDir(), "gold"), name)

    /** Discover fixtures from the pairs/ dir: any subdir holding the dump pair. */
    fun fixtures(): List<String> {
        val pairs = File(resourcesDir(), "pairs")
        if (!pairs.isDirectory) return emptyList()
        return pairs.listFiles()
            ?.filter {
                it.isDirectory &&
                    File(it, "global-metadata.dat").isFile &&
                    File(it, "libil2cpp.so").isFile
            }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
    }

    fun runPipeline(name: String): Triple<Il2CppContext, Elf64Binary, Metadata> {
        val lib = File(pairDir(name), "libil2cpp.so")
        val metaFile = File(pairDir(name), "global-metadata.dat")
        assumeTrue("$RESOURCE_HINT (missing $name)", lib.isFile && metaFile.isFile)

        val meta = Metadata(metaFile.readBytes())
        var version = meta.refinedVersion
        val bin = Elf64Binary(lib.readBytes())
        bin.applyRelocations()

        var codeReg = 0L
        var metaReg = 0L
        val (cs, ms) = bin.symbolSearch()
        codeReg = cs
        metaReg = ms
        var foundByScan = false
        if (!(codeReg != 0L && metaReg != 0L)) {
            var muCount = 0
            if (meta.usagePairs.isNotEmpty()) {
                var maxDst = -1L
                for (pair in meta.usagePairs) if (pair[0] > maxDst) maxDst = pair[0]
                muCount = maxDst.toInt() + 1
            }
            val sh = SectionHelper(bin, version, meta.methods.size, meta.typeDefs.size, meta.images.size, muCount)
            codeReg = sh.findCodeRegistration()
            metaReg = sh.findMetadataRegistration()
            assertTrue("$name: section scan failed to locate registrations", codeReg != 0L && metaReg != 0L)
            foundByScan = true
        }
        if (foundByScan) {
            val t = autoPlusInit(bin, meta, version, codeReg, metaReg)
            version = t.first
            codeReg = t.second
            metaReg = t.third
        }
        bin.version = version

        val ctx = Il2CppContext(bin, meta, version)
        assertTrue("$name: failed to decode registrations", init(ctx, bin, version, codeReg, metaReg))

        return Triple(ctx, bin, meta)
    }

    fun assertBytesEqual(name: String, label: String, expected: ByteArray, actual: ByteArray) {
        if (!expected.contentEquals(actual)) {
            val minLen = minOf(expected.size, actual.size)
            var i = 0
            while (i < minLen && expected[i] == actual[i]) i++
            val preview = buildString {
                val start = maxOf(i - 60, 0)
                for (j in start until minOf(start + 120, expected.size)) {
                    val c = expected[j].toInt().toChar()
                    append(if (c.isISOControl()) '?' else c)
                }
            }
            val actualPreview = buildString {
                val start = maxOf(i - 60, 0)
                for (j in start until minOf(start + 120, actual.size)) {
                    val c = actual[j].toInt().toChar()
                    append(if (c.isISOControl()) '?' else c)
                }
            }
            org.junit.Assert.fail(
                "$name: $label differs at byte $i (len ${expected.size} vs ${actual.size})\n" +
                    "gold:   $preview\n" +
                    "kotlin: $actualPreview",
            )
        }
    }
}
