package com.nnk218.il2cppdumper.parser

import java.io.File
import java.security.MessageDigest

/**
 * Kotlin port of `scripts/elf_fingerprint.py`: emits canonical ELF fingerprints
 * from the oracle `Elf64Binary`. Used for conformance (byte-for-byte against the
 * PC oracle) and as a native-in-app version-check helper.
 *
 * Fingerprint lines are key<TAB>value; `reloc_sha256` is the SHA-256 of the
 * full binary after `applyRelocations()`, so any deviation in header parse, VA
 * mapping or relocation handling changes it.
 */
object ElfFingerprint {

    private fun sha256(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    private fun rangesToStr(ranges: List<LongArray>): String =
        ranges.joinToString(";") { "${it[0]}:${it[1]}" }

    /** fingerprint() from elf_fingerprint.py — key<TAB>value lines. */
    fun fingerprint(data: ByteArray): List<String> {
        val bin = Elf64Binary(data)
        val out = ArrayList<String>()
        fun add(k: String, v: Any) {
            out.add("$k\t$v")
        }
        add("len", data.size)
        add("machine", bin.machine)
        add("ptr", bin.ptr)
        add("phdr_count", bin.phdrs.size)
        add("shdr_count", bin.shdrs.size)
        val (codeReg, metaReg) = bin.symbolSearch()
        add("symbol_search", "0x%x,0x%x".format(codeReg, metaReg))
        add("data_ranges", rangesToStr(bin.dataScanRanges()))
        add("exec_ranges", rangesToStr(bin.execScanRanges()))
        add("va_data_ranges", rangesToStr(bin.vaDataRanges()))
        add("va_exec_ranges", rangesToStr(bin.vaExecRanges()))
        val syms = bin.readSymtable()
        add("sym_count", syms.size)
        add("sym_digest", sha256(
            syms.joinToString("\n") { "${it.name}\t${it.value}" }.plus("\n").toByteArray(Charsets.UTF_8)
        ))
        bin.applyRelocations()
        add("reloc_sha256", sha256(bin.data))
        return out
    }

    /** End of the last PT_LOAD (offset + filesz); section-header table lives past it. */
    fun maxPtLoadEnd(data: ByteArray): Int {
        val ePhoff = leU64(data, 32)
        val ePhnum = leU16(data, 56)
        val ePhentsize = leU16(data, 54)
        var end = 0L
        for (i in 0 until ePhnum) {
            val p = ePhoff + i * ePhentsize
            if (p + 56 > data.size) break
            if (leU32(data, p) == 1L) { // PT_LOAD
                end = maxOf(end, leU64(data, p + 8) + leU64(data, p + 32))
            }
        }
        return minOf(end, data.size.toLong()).toInt()
    }

    /** Truncation point into the middle of the section-header table. */
    fun shdrMid(data: ByteArray): Int {
        val eShoff = leU64(data, 40)
        val eShnum = leU16(data, 60)
        val eShentsize = leU16(data, 58)
        if (eShoff == 0L || eShnum == 0) return data.size
        val mid = eShoff + (eShnum / 2) * eShentsize
        return minOf(mid, data.size.toLong()).toInt()
    }

    /** Write `<base>.elf_fp.{full,trunc,shdrmid}` variants; returns size per variant. */
    fun writeVariants(libFile: File, outDir: File): Map<String, Int> {
        val data = libFile.readBytes()
        val base = libFile.parentFile.name
        val variants = linkedMapOf(
            "full" to data,
            "trunc" to data.copyOfRange(0, maxPtLoadEnd(data)),
            "shdrmid" to data.copyOfRange(0, shdrMid(data)),
        )
        val sizes = LinkedHashMap<String, Int>()
        for ((suffix, blob) in variants) {
            val out = File(outDir, "$base.elf_fp.$suffix")
            out.writeText(fingerprint(blob).joinToString("\n") + "\n")
            sizes[suffix] = blob.size
        }
        return sizes
    }

    private fun leU32(d: ByteArray, off: Long): Long =
        ((d[off.toInt()].toLong() and 0xFF)
            or ((d[off.toInt() + 1].toLong() and 0xFF) shl 8)
            or ((d[off.toInt() + 2].toLong() and 0xFF) shl 16)
            or ((d[off.toInt() + 3].toLong() and 0xFF) shl 24))

    private fun leU16(d: ByteArray, off: Long): Int =
        (d[off.toInt()].toInt() and 0xFF) or ((d[off.toInt() + 1].toInt() and 0xFF) shl 8)

    private fun leU64(d: ByteArray, off: Long): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (d[off.toInt() + i].toLong() and 0xFF)
        return v
    }
}
