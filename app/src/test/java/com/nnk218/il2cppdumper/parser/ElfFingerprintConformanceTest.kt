package com.nnk218.il2cppdumper.parser

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ElfFingerprintConformanceTest {

    @Test
    fun fingerprintLinesMatchOracle() {
        for (name in TestHarness.fixtures()) {
            val libFile = File(TestHarness.pairDir(name), "libil2cpp.so")
            assumeTrue(TestHarness.RESOURCE_HINT, libFile.isFile)
            val full = libFile.readBytes()
            val variants = mapOf(
                "full" to full,
                "trunc" to full.copyOfRange(0, ElfFingerprint.maxPtLoadEnd(full)),
                "shdrmid" to full.copyOfRange(0, ElfFingerprint.shdrMid(full)),
            )
            for ((variant, data) in variants) {
                val gold = File(TestHarness.goldDir(name), "$name.elf_fp.$variant")
                assumeTrue(TestHarness.RESOURCE_HINT, gold.isFile)
                val goldLen = gold.readLines().first().substringAfter('\t').toInt()
                assertEquals("$name::$variant: truncation length differs", goldLen, data.size)
                val actual = ElfFingerprint.fingerprint(data).joinToString("\n") + "\n"
                assertEquals("$name::$variant", gold.readText(), actual)
            }
        }
    }
}
