package com.nnk218.il2cppdumper.parser

// Stripped-binary registration search, mirroring dump_game.py SectionHelper.

class SectionHelper(
    val bin: Elf64Binary,
    val version: Double,
    val methodCount: Int,
    val typeDefsCount: Int,
    val imageCount: Int,
    val metadataUsagesCount: Int = 0,
) {
    private var refValues: LongArray? = null
    private var refVaddr: LongArray? = null
    private var refOrder: IntArray? = null
    var progress: ((Float) -> Unit)? = null

    private fun buildRefIndex() {
        val ptr = bin.ptr
        var n = 0
        for (r in bin.dataScanRanges()) {
            val off = r[0]
            val end = r[1]
            var pos = off
            while (pos < maxOf(off, end - ptr)) {
                if (pos + ptr > end) break
                val v = if (ptr == 8) leU64(bin.data, pos) else leU32(bin.data, pos)
                if (bin.mapVaToOff(v) != null) n++
                pos += ptr
            }
        }
        val values = LongArray(n)
        val vaddr = LongArray(n)
        val order = IntArray(n)
        var k = 0
        var totalBytes = 0L
        for (r in bin.dataScanRanges()) totalBytes += r[1] - r[0]
        var done = 0L
        for (r in bin.dataScanRanges()) {
            val off = r[0]
            val end = r[1]
            var pos = off
            while (pos < maxOf(off, end - ptr)) {
                if (pos + ptr > end) break
                val v = if (ptr == 8) leU64(bin.data, pos) else leU32(bin.data, pos)
                if (bin.mapVaToOff(v) != null) {
                    values[k] = v
                    vaddr[k] = bin.mapOffToVa(pos)
                    order[k] = k
                    k++
                }
                pos += ptr
            }
            val prog = progress
            if (prog != null && totalBytes > 0) {
                done += end - off
                prog(done.toFloat() / totalBytes)
            }
        }
        sortByValue(order, values)
        refValues = values
        refVaddr = vaddr
        refOrder = order
    }

    // Sort `order` (indices into `values`) by (value, then original index) so
    // ties keep insertion order — the oracle iterates findReference() results in
    // scan order, which determines the first registration match found.
    private fun sortByValue(order: IntArray, values: LongArray) {
        val stack = IntArray(order.size * 2 + 2)
        var sp = 0
        stack[sp++] = 0
        stack[sp++] = order.size - 1
        while (sp > 0) {
            val hi = stack[--sp]
            val lo = stack[--sp]
            if (lo >= hi) continue
            val pivot = order[(lo + hi) ushr 1]
            var i = lo
            var j = hi
            while (i <= j) {
                while (less(order[i], pivot, values)) i++
                while (less(pivot, order[j], values)) j--
                if (i <= j) {
                    val t = order[i]; order[i] = order[j]; order[j] = t
                    i++
                    j--
                }
            }
            if (lo < j) {
                stack[sp++] = lo
                stack[sp++] = j
            }
            if (i < hi) {
                stack[sp++] = i
                stack[sp++] = hi
            }
        }
    }

    private fun less(a: Int, b: Int, values: LongArray): Boolean {
        val va = values[a]
        val vb = values[b]
        if (va != vb) return va < vb
        return a < b
    }

    fun findReference(addr: Long): List<Long> {
        if (refOrder == null) buildRefIndex()
        val values = refValues ?: return emptyList()
        val order = refOrder ?: return emptyList()
        val vaddr = refVaddr ?: return emptyList()
        var lo = 0
        var hi = order.size - 1
        var pos = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val mv = values[order[mid]]
            if (mv < addr) {
                lo = mid + 1
            } else if (mv > addr) {
                hi = mid - 1
            } else {
                pos = mid
                break
            }
        }
        if (pos == -1) return emptyList()
        var s = pos
        while (s > 0 && values[order[s - 1]] == addr) s--
        var e = pos
        while (e < order.size - 1 && values[order[e + 1]] == addr) e++
        val out = ArrayList<Long>(e - s + 1)
        for (i in s..e) out.add(vaddr[order[i]])
        return out
    }

    fun findCodeRegistration(): Long {
        if (version < 24.2) return findCodeRegistrationOld()
        for (ranges in listOf(bin.execScanRanges(), bin.dataScanRanges())) {
            val found = findCodeRegistrationIn(ranges)
            if (found != 0L) return found
        }
        return 0L
    }

    fun findCodeRegistrationOld(): Long {
        val ptr = bin.ptr
        val dataRanges = bin.dataScanRanges()
        val execRanges = bin.vaExecRanges().ifEmpty { dataRanges }
        for (r in dataRanges) {
            var pos = r[0]
            val last = minOf(r[1], bin.data.size.toLong()) - ptr
            while (pos < last) {
                val v = if (ptr == 8) leI64(bin.data, pos) else leI32(bin.data, pos)
                if (v == methodCount.toLong()) {
                    val pva = if (ptr == 8) leU64(bin.data, pos + ptr) else leU32(bin.data, pos + ptr)
                    val poff = bin.mapVaToOff(pva)
                    if (poff != null && dataRanges.any { it[0] <= poff && poff <= it[1] }) {
                        if (poff + ptr.toLong() * methodCount <= bin.data.size) {
                            val ptrs = if (ptr == 8) {
                                readArrayU64(bin.data, poff, methodCount)
                            } else {
                                readArrayU32(bin.data, poff, methodCount)
                            }
                            if (ptrs.all { x -> execRanges.any { it[0] <= x && x <= it[1] } }) {
                                return bin.mapOffToVa(pos)
                            }
                        }
                    }
                }
                pos += ptr
            }
        }
        return 0L
    }

    fun findCodeRegistrationIn(ranges: List<LongArray>): Long {
        val ptr = bin.ptr
        val feature = "mscorlib.dll\u0000".toByteArray(Charsets.US_ASCII)
        for (r in ranges) {
            val off = r[0]
            val end = r[1]
            if (off >= end) continue
            val buf = String(bin.data, off.toInt(), (end - off).toInt(), Charsets.ISO_8859_1)
            val needle = String(feature, Charsets.ISO_8859_1)
            var idx = buf.indexOf(needle)
            while (idx != -1) {
                val dllva = bin.mapOffToVa(off + idx)
                for (refva in findReference(dllva)) {
                    for (refva2 in findReference(refva)) {
                        if (version >= 27.0) {
                            for (i in imageCount - 1 downTo 0) {
                                for (refva3 in findReference(refva2 - i * ptr)) {
                                    val poff = bin.mapVaToOff(refva3 - ptr)
                                    if (poff != null && poff + ptr <= bin.data.size) {
                                        val v = if (ptr == 8) leI64(bin.data, poff) else leI32(bin.data, poff)
                                        if (v == imageCount.toLong()) {
                                            if (version >= 35.0) return refva3 - 16L * ptr
                                            val n = if (version >= 29.0) 14 else 13
                                            return refva3 - n.toLong() * ptr
                                        }
                                    }
                                }
                            }
                        } else {
                            for (i in 0 until imageCount) {
                                for (refva3 in findReference(refva2 - i * ptr)) {
                                    return refva3 - 13L * ptr
                                }
                            }
                        }
                    }
                }
                idx = buf.indexOf(needle, idx + feature.size)
            }
        }
        return 0L
    }

    fun findMetadataRegistration(): Long {
        if (version < 27.0) return findMetadataRegistrationOld()
        val ptr = bin.ptr
        for (r in bin.dataScanRanges()) {
            var pos = r[0]
            val last = minOf(r[1], bin.data.size.toLong()) - ptr
            while (pos < last) {
                val v = if (ptr == 8) leI64(bin.data, pos) else leI32(bin.data, pos)
                if (v == typeDefsCount.toLong()) {
                    val nxt = if (ptr == 8) leI64(bin.data, pos + 2 * ptr) else leI32(bin.data, pos + 2 * ptr)
                    if (nxt == typeDefsCount.toLong()) {
                        val pva = if (ptr == 8) leU64(bin.data, pos + 3 * ptr) else leU32(bin.data, pos + 3 * ptr)
                        val poff = bin.mapVaToOff(pva)
                        if (poff != null && poff + ptr.toLong() * typeDefsCount <= bin.data.size) {
                            return bin.mapOffToVa(pos - 10L * ptr)
                        }
                    }
                }
                pos += ptr
            }
        }
        return 0L
    }

    fun findMetadataRegistrationOld(): Long {
        val ptr = bin.ptr
        val dataRanges = bin.dataScanRanges()
        val bssRanges = bin.vaDataRanges()
        for (r in dataRanges) {
            var pos = r[0]
            val last = minOf(r[1], bin.data.size.toLong()) - ptr
            while (pos < last) {
                val v = if (ptr == 8) leI64(bin.data, pos) else leI32(bin.data, pos)
                if (v == typeDefsCount.toLong()) {
                    val pva = if (ptr == 8) leU64(bin.data, pos + 3 * ptr) else leU32(bin.data, pos + 3 * ptr)
                    val poff = bin.mapVaToOff(pva)
                    if (poff != null && dataRanges.any { it[0] <= poff && poff <= it[1] }) {
                        if (poff + ptr.toLong() * metadataUsagesCount <= bin.data.size) {
                            val ptrs = if (ptr == 8) {
                                readArrayU64(bin.data, poff, metadataUsagesCount)
                            } else {
                                readArrayU32(bin.data, poff, metadataUsagesCount)
                            }
                            if (ptrs.all { x -> bssRanges.any { it[0] <= x && x <= it[1] } }) {
                                return bin.mapOffToVa(pos - 12L * ptr)
                            }
                        }
                    }
                }
                pos += ptr
            }
        }
        return 0L
    }

    private fun readArrayU64(d: ByteArray, off: Long, count: Int): LongArray {
        val out = LongArray(count)
        var p = off
        for (i in 0 until count) {
            out[i] = leU64(d, p)
            p += 8
        }
        return out
    }

    private fun readArrayU32(d: ByteArray, off: Long, count: Int): LongArray {
        val out = LongArray(count)
        var p = off
        for (i in 0 until count) {
            out[i] = leU32(d, p)
            p += 4
        }
        return out
    }
}
