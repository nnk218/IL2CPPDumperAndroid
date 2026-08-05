package com.nnk218.il2cppdumper.parser

class ElfError(message: String) : Exception(message)

class Elf64Binary(val data: ByteArray) {

    var ptr: Int = 8
    var version: Double = 0.0

    class Phdr(
        val type: Long, val flags: Long, val offset: Long, val vaddr: Long,
        val paddr: Long, val filesz: Long, val memsz: Long, val align: Long,
    )

    class Shdr(
        val name: Long, val type: Long, val flags: Long, val addr: Long,
        val offset: Long, val size: Long, val link: Long, val info: Long,
        val addralign: Long, val entsize: Long,
    )

    class Sym(val name: String, val value: Long)

    val machine: Long
    val phdrs: List<Phdr>
    val shdrs: List<Shdr>
    val sectionNames: List<String>

    init {
        if (data.size < 64 || data[0] != 0x7F.toByte() || data[1] != 'E'.code.toByte() ||
            data[2] != 'L'.code.toByte() || data[3] != 'F'.code.toByte()) {
            throw ElfError("not an ELF file")
        }
        if (data[4] != 2.toByte()) throw ElfError("only 64-bit ELF supported")
        val ePhoff = u64(32)
        val eShoff = u64(40)
        machine = u16(18).toLong()
        val ePhentsize = u16(54)
        val ePhnum = u16(56)
        val eShentsize = u16(58)
        val eShnum = u16(60)
        val eShstrndx = u16(62)

        val ph = ArrayList<Phdr>()
        for (i in 0 until ePhnum) {
            val p = ePhoff + i * ePhentsize
            ph.add(
                Phdr(
                    u32(p), u32(p + 4), u64(p + 8), u64(p + 16),
                    u64(p + 24), u64(p + 32), u64(p + 40), u64(p + 48),
                )
            )
        }
        phdrs = ph

        val sh = ArrayList<Shdr>()
        if (eShoff != 0L && eShnum != 0) {
            for (i in 0 until eShnum) {
                if (eShoff + (i + 1) * eShentsize > data.size) break
                val s = eShoff + i * eShentsize
                sh.add(
                    Shdr(
                        u32(s), u32(s + 4), u64(s + 8), u64(s + 16),
                        u64(s + 24), u64(s + 32), u32(s + 40), u32(s + 44),
                        u64(s + 48), u64(s + 56),
                    )
                )
            }
        }
        shdrs = sh

        val names = ArrayList<String>()
        if (sh.isNotEmpty() && eShstrndx < sh.size && sh[eShstrndx].type != 0L) {
            val shstr = sh[eShstrndx]
            val off = shstr.offset
            val end = minOf(off + shstr.size, data.size.toLong())
            for (s in sh) {
                val start = s.name
                val idx = if (start >= end - off) -1 else indexOf0(off + start, end)
                names.add(if (idx >= 0) decode(off + start, idx) else "")
            }
        } else {
            for (i in sh.indices) names.add("")
        }
        sectionNames = names
    }

    private fun u16(off: Int): Int =
        (data[off].toInt() and 0xFF) or ((data[off + 1].toInt() and 0xFF) shl 8)

    private fun u32(off: Long): Long =
        ((data[off.toInt()].toInt() and 0xFF).toLong()
            or ((data[off.toInt() + 1].toInt() and 0xFF).toLong() shl 8)
            or ((data[off.toInt() + 2].toInt() and 0xFF).toLong() shl 16)
            or ((data[off.toInt() + 3].toInt() and 0xFF).toLong() shl 24)) and 0xFFFFFFFFL

    private fun u64(off: Long): Long =
        ((data[off.toInt()].toLong() and 0xFF)
            or ((data[off.toInt() + 1].toLong() and 0xFF) shl 8)
            or ((data[off.toInt() + 2].toLong() and 0xFF) shl 16)
            or ((data[off.toInt() + 3].toLong() and 0xFF) shl 24)
            or ((data[off.toInt() + 4].toLong() and 0xFF) shl 32)
            or ((data[off.toInt() + 5].toLong() and 0xFF) shl 40)
            or ((data[off.toInt() + 6].toLong() and 0xFF) shl 48)
            or ((data[off.toInt() + 7].toLong() and 0xFF) shl 56))

    private fun i64(off: Long): Long = u64(off)

    private fun writeU64(off: Long, value: Long) {
        val i = off.toInt()
        data[i] = value.toByte()
        data[i + 1] = (value ushr 8).toByte()
        data[i + 2] = (value ushr 16).toByte()
        data[i + 3] = (value ushr 24).toByte()
        data[i + 4] = (value ushr 32).toByte()
        data[i + 5] = (value ushr 40).toByte()
        data[i + 6] = (value ushr 48).toByte()
        data[i + 7] = (value ushr 56).toByte()
    }

    private fun indexOf0(start: Long, end: Long): Int {
        var i = start
        while (i < end) {
            if (data[i.toInt()] == 0.toByte()) return i.toInt()
            i++
        }
        return -1
    }

    private fun decode(start: Long, end: Int): String {
        val len = end - start.toInt()
        if (len <= 0) return ""
        return String(data, start.toInt(), len, Charsets.UTF_8)
    }

    // ------------------------------------------------------------------
    // Binary base: VA <-> file-offset mapping and reads
    // ------------------------------------------------------------------

    fun mapVaToOff(va: Long): Long? {
        for (p in phdrs) {
            if (p.type != 1L) continue
            if (p.vaddr <= va && va < p.vaddr + p.memsz) return va - p.vaddr + p.offset
        }
        return null
    }

    fun mapOffToVa(off: Long): Long {
        for (p in phdrs) {
            if (p.type == 1L && p.offset <= off && off < p.offset + p.filesz) {
                return off - p.offset + p.vaddr
            }
        }
        return 0L
    }

    fun getRva(va: Long): Long = va

    fun readFields(va: Long, spec: List<SpecField>): LinkedHashMap<String, Long>? =
        readStruct(data, mapVaToOff(va), spec, version, ptr)

    fun readU64(va: Long): Long? {
        val off = mapVaToOff(va) ?: return null
        if (off < 0 || off + 8 > data.size) return null
        return u64(off)
    }

    fun readI64(va: Long): Long? {
        val v = readU64(va) ?: return null
        return if (v >= 1L shl 63) null else v
    }

    fun readU64Array(va: Long, count: Int): List<Long> {
        if (count <= 0) return emptyList()
        val off = mapVaToOff(va) ?: return emptyList()
        if (off < 0 || off + 8 * count > data.size) return emptyList()
        val out = ArrayList<Long>(count)
        for (i in 0 until count) out.add(u64(off + 8 * i))
        return out
    }

    fun readPtr(va: Long): Long? {
        val off = mapVaToOff(va) ?: return null
        if (off < 0 || off + ptr > data.size) return null
        return if (ptr == 8) u64(off) else u32(off)
    }

    fun readPtrArray(va: Long, count: Int): List<Long> {
        if (count <= 0) return emptyList()
        val off = mapVaToOff(va) ?: return emptyList()
        if (off < 0 || off + ptr * count > data.size) return emptyList()
        val out = ArrayList<Long>(count)
        for (i in 0 until count) out.add(if (ptr == 8) u64(off + 8 * i) else u32(off + 4 * i))
        return out
    }

    fun readCstr(va: Long): String {
        val off = mapVaToOff(va) ?: return ""
        if (off < 0 || off >= data.size) return ""
        val end = indexOf0(off, data.size.toLong())
        return decode(off, if (end >= 0) end else data.size)
    }

    // ------------------------------------------------------------------
    // scan ranges (segment flags: 4=PF_R, 2=PF_W, 1=PF_X)
    // ------------------------------------------------------------------

    fun dataScanRanges(): List<LongArray> {
        val ranges = ArrayList<LongArray>()
        for (p in phdrs) {
            if (p.type != 1L || p.filesz == 0L) continue
            if (p.flags in listOf(2L, 4L, 6L)) ranges.add(longArrayOf(p.offset, p.offset + p.filesz))
        }
        return ranges
    }

    fun execScanRanges(): List<LongArray> {
        val ranges = ArrayList<LongArray>()
        for (p in phdrs) {
            if (p.type != 1L || p.filesz == 0L) continue
            if (p.flags in listOf(1L, 3L, 5L, 7L)) ranges.add(longArrayOf(p.offset, p.offset + p.filesz))
        }
        return ranges
    }

    fun vaDataRanges(): List<LongArray> {
        val ranges = ArrayList<LongArray>()
        for (p in phdrs) {
            if (p.type != 1L || p.memsz == 0L) continue
            if (p.flags in listOf(2L, 4L, 6L)) ranges.add(longArrayOf(p.vaddr, p.vaddr + p.memsz))
        }
        return ranges
    }

    fun vaExecRanges(): List<LongArray> {
        val ranges = ArrayList<LongArray>()
        for (p in phdrs) {
            if (p.type != 1L || p.memsz == 0L) continue
            if (p.flags in listOf(1L, 3L, 5L, 7L)) ranges.add(longArrayOf(p.vaddr, p.vaddr + p.memsz))
        }
        return ranges
    }

    // ------------------------------------------------------------------
    // symbol table + registration search
    // ------------------------------------------------------------------

    fun readSymtable(): List<Sym> {
        val syms = ArrayList<Sym>()
        val defEntsize = 24
        for (i in shdrs.indices) {
            val s = shdrs[i]
            if (s.type != 2L && s.type != 11L) continue // SHT_SYMTAB / SHT_DYNSYM
            val name = sectionNames[i]
            val strtab: ByteArray?
            if (s.link < shdrs.size) {
                val st = shdrs[s.link.toInt()]
                val off = st.offset
                val end = minOf(off + st.size, data.size.toLong())
                strtab = if (off < end) data.copyOfRange(off.toInt(), end.toInt()) else ByteArray(0)
            } else {
                strtab = null
            }
            if (strtab == null) continue
            val entsize = if (s.entsize != 0L) s.entsize.toInt() else defEntsize
            val count = s.size / entsize
            for (j in 0 until count) {
                val off = s.offset + j * entsize
                val stName = u32(off)
                val stShndx = u16(off.toInt() + 6).toLong()
                val stValue = u64(off + 8)
                if (stName >= strtab.size) continue
                var e = stName.toInt()
                while (e < strtab.size && strtab[e] != 0.toByte()) e++
                val nm = if (e < strtab.size && e > stName.toInt()) {
                    String(strtab, stName.toInt(), e - stName.toInt(), Charsets.UTF_8)
                } else {
                    ""
                }
                if (nm.isNotEmpty() && (name == ".dynsym" || stShndx != 0L)) {
                    syms.add(Sym(nm, stValue))
                }
            }
        }
        return syms
    }

    fun symbolSearch(): Pair<Long, Long> {
        var codeReg = 0L
        var metaReg = 0L
        for (sym in readSymtable()) {
            when (sym.name) {
                "g_CodeRegistration" -> codeReg = sym.value
                "g_MetadataRegistration" -> metaReg = sym.value
            }
        }
        return codeReg to metaReg
    }

    // ------------------------------------------------------------------
    // dynamic section + relocations (apply_relocations)
    // ------------------------------------------------------------------

    private fun dynVal(tag: Long): Long? {
        for (p in phdrs) {
            if (p.type != 2L) continue // PT_DYNAMIC
            val off = p.offset
            val end = off + p.filesz
            var pos = off
            while (pos <= end - 16) {
                val dTag = i64(pos)
                val dUn = i64(pos + 8)
                if (dTag == tag) return if (dUn >= 0) dUn else null
                if (dTag == 0L) break
                pos += 16
            }
        }
        return null
    }

    fun applyRelocations() {
        val dRela = dynVal(7) // DT_RELA
        val dRelasz = dynVal(8) // DT_RELASZ
        val dRel = dynVal(17) // DT_REL
        val dRelsz = dynVal(18) // DT_RELSZ
        val dJmprel = dynVal(23) // DT_JMPREL
        val dPltrelsz = dynVal(2) // DT_PLTRELSZ

        val symValues = ArrayList<Long>()
        val dSymtab = dynVal(6) // DT_SYMTAB
        val dSyment = dynVal(11) // DT_SYMENT
        if (dSymtab != null) {
            val off = mapVaToOff(dSymtab)
            if (off != null) {
                val ent = (dSyment ?: 24L).toInt()
                var pos = off
                while (pos <= data.size.toLong() - 24) {
                    symValues.add(u64(pos + 8))
                    pos += ent
                }
            }
        }

        fun reloc(addrVa: Long, sym: Long, addend: Long, relative: Boolean, symbolResolved: Boolean) {
            val poff = mapVaToOff(addrVa) ?: return
            if (poff < 0 || poff + 8 > data.size) return
            if (relative) {
                writeU64(poff, addend)
            } else if (symbolResolved && sym in 0 until symValues.size) {
                writeU64(poff, symValues[sym.toInt()] + addend)
            }
        }

        if (machine == 183L) { // AArch64
            if (dRela != null && dRelasz != null && dRelasz != 0L) {
                val roff = mapVaToOff(dRela)
                if (roff != null) {
                    var pos = roff
                    val stop = roff + dRelasz - 23
                    while (pos < stop) {
                        val rOffset = u64(pos)
                        val rInfo = u64(pos + 8)
                        val rAddend = i64(pos + 16)
                        val typ = rInfo and 0xFFFFFFFFL
                        val sym = rInfo ushr 32
                        when (typ) {
                            0x401L -> reloc(rOffset, sym, rAddend, false, true) // R_AARCH64_ABS64
                            0x403L -> reloc(rOffset, sym, rAddend, true, true) // R_AARCH64_RELATIVE
                        }
                        pos += 24
                    }
                }
            }
        } else if (machine == 62L) { // x86-64
            if (dRela != null && dRelasz != null && dRelasz != 0L) {
                val roff = mapVaToOff(dRela)
                if (roff != null) {
                    var pos = roff
                    val stop = roff + dRelasz - 23
                    while (pos < stop) {
                        val rOffset = u64(pos)
                        val rInfo = u64(pos + 8)
                        val rAddend = i64(pos + 16)
                        val typ = rInfo and 0xFFFFFFFFL
                        val sym = rInfo ushr 32
                        when (typ) {
                            1L -> reloc(rOffset, sym, rAddend, false, true) // R_X86_64_64
                            8L -> reloc(rOffset, sym, rAddend, true, true) // R_X86_64_RELATIVE
                        }
                        pos += 24
                    }
                }
            }
            if (dJmprel != null && dPltrelsz != null && dPltrelsz != 0L) {
                val roff = mapVaToOff(dJmprel)
                if (roff != null) {
                    var pos = roff
                    val stop = roff + dPltrelsz - 23
                    while (pos < stop) {
                        val rOffset = u64(pos)
                        val rInfo = u64(pos + 8)
                        val rAddend = i64(pos + 16)
                        val typ = rInfo and 0xFFFFFFFFL
                        val sym = rInfo ushr 32
                        if (typ == 1L || typ == 8L) reloc(rOffset, sym, rAddend, typ == 8L, true)
                        pos += 24
                    }
                }
            }
            if (dRel != null && dRelsz != null && dRelsz != 0L) {
                val roff = mapVaToOff(dRel)
                if (roff != null) {
                    var pos = roff
                    val stop = roff + dRelsz - 15
                    while (pos < stop) {
                        val rOffset = u64(pos)
                        val rInfo = u64(pos + 8)
                        val typ = rInfo and 0xFFFFFFFFL
                        val sym = rInfo ushr 32
                        when (typ) {
                            1L -> reloc(rOffset, sym, 0L, false, true)
                            8L -> reloc(rOffset, sym, 0L, true, true)
                        }
                        pos += 16
                    }
                }
            }
        }
    }

    fun sha256Of(data: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(data)
            .joinToString("") { "%02x".format(it) }
}
