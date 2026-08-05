package com.nnk218.il2cppdumper.parser

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class ElfConformanceTest {

    private fun sha256(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    private fun rangesToStr(ranges: List<LongArray>): String =
        ranges.joinToString(";") { "${it[0]}:${it[1]}" }

    private fun fingerprint(bin: Elf64Binary): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        fun add(k: String, v: String) {
            out[k] = v
        }
        add("len", bin.data.size.toString())
        add("machine", bin.machine.toString())
        add("ptr", bin.ptr.toString())
        add("phdr_count", bin.phdrs.size.toString())
        add("shdr_count", bin.shdrs.size.toString())
        val (code, meta) = bin.symbolSearch()
        add("symbol_search", "0x%x,0x%x".format(code, meta))
        add("data_ranges", rangesToStr(bin.dataScanRanges()))
        add("exec_ranges", rangesToStr(bin.execScanRanges()))
        add("va_data_ranges", rangesToStr(bin.vaDataRanges()))
        add("va_exec_ranges", rangesToStr(bin.vaExecRanges()))
        val syms = bin.readSymtable()
        add("sym_count", syms.size.toString())
        val symDigest = sha256(
            syms.joinToString("\n") { "${it.name}\t${it.value}" }.plus("\n").toByteArray(Charsets.UTF_8)
        )
        add("sym_digest", symDigest)
        bin.applyRelocations()
        add("reloc_sha256", sha256(bin.data))
        return out
    }

    private fun goldMap(name: String, variant: String): Map<String, String> {
        val file = File(TestHarness.goldDir(name), "$name.elf_fp.$variant")
        val out = LinkedHashMap<String, String>()
        for (line in file.readLines()) {
            val i = line.indexOf('\t')
            check(i > 0) { "malformed fingerprint line in ${file.path}: $line" }
            out[line.substring(0, i)] = line.substring(i + 1)
        }
        return out
    }

    @Test
    fun kotlinElfMatchesOracleFull() = assertMatches("full")

    @Test
    fun kotlinElfMatchesOracleMemoryDumpShape() = assertMatches("trunc")

    @Test
    fun kotlinElfMatchesOraclePartialShdr() = assertMatches("shdrmid")

    private fun assertMatches(variant: String) {
        for (name in TestHarness.fixtures()) {
            val lib = File(TestHarness.pairDir(name), "libil2cpp.so")
            val gold = File(TestHarness.goldDir(name), "$name.elf_fp.$variant")
            assumeTrue("${TestHarness.RESOURCE_HINT} (missing $name)", lib.isFile && gold.isFile)

            val data = lib.readBytes()
            val expected = goldMap(name, variant)

            val len = expected["len"]?.toInt() ?: data.size
            val bin = Elf64Binary(data.copyOfRange(0, minOf(len, data.size)))
            val actual = fingerprint(bin)

            assertEquals("$name::$variant: fingerprint key sets differ", expected.keys, actual.keys)
            for (k in expected.keys) {
                assertEquals("$name::$variant::$k", expected[k], actual[k])
            }
        }
    }
}
