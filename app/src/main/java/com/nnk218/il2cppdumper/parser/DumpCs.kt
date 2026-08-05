package com.nnk218.il2cppdumper.parser

// dump.cs generator, mirroring dump_game.py DumpCsGenerator (lines 1273-2330):
// read_compressed_uint/int, BlobValue, decode_constant, _render_value,
// type/method/field/param modifiers, and the CustomAttribute blob parser.

import java.util.Locale

private const val TA_VISIBILITY_MASK = 0x07
private const val TA_NOT_PUBLIC = 0x0
private const val TA_PUBLIC = 0x1
private const val TA_NESTED_PUBLIC = 0x2
private const val TA_NESTED_PRIVATE = 0x3
private const val TA_NESTED_FAMILY = 0x4
private const val TA_NESTED_ASSEMBLY = 0x5
private const val TA_NESTED_FAM_AND_ASSEM = 0x6
private const val TA_NESTED_FAM_OR_ASSEM = 0x7
private const val TA_INTERFACE = 0x20
private const val TA_ABSTRACT = 0x80
private const val TA_SEALED = 0x100

private const val FA_ACCESS_MASK = 0x0007L
private const val FA_PRIVATE = 0x0001L
private const val FA_FAM_AND_ASSEM = 0x0002L
private const val FA_ASSEMBLY = 0x0003L
private const val FA_FAMILY = 0x0004L
private const val FA_FAM_OR_ASSEM = 0x0005L
private const val FA_PUBLIC = 0x0006L
private const val FA_STATIC = 0x0010L
private const val FA_INIT_ONLY = 0x0020L
private const val FA_LITERAL = 0x0040L

private const val MA_ACCESS_MASK = 0x0007
private const val MA_PRIVATE = 0x0001
private const val MA_FAM_AND_ASSEM = 0x0002
private const val MA_ASSEM = 0x0003
private const val MA_FAMILY = 0x0004
private const val MA_FAM_OR_ASSEM = 0x0005
private const val MA_PUBLIC = 0x0006
private const val MA_STATIC = 0x0010
private const val MA_FINAL = 0x0020
private const val MA_VIRTUAL = 0x0040
private const val MA_VTABLE_LAYOUT_MASK = 0x0100
private const val MA_REUSE_SLOT = 0x0000
private const val MA_NEW_SLOT = 0x0100
private const val MA_ABSTRACT = 0x0400
private const val MA_PINVOKE_IMPL = 0x2000

private const val PA_IN = 0x0001L
private const val PA_OUT = 0x0002L

// ---------------------------------------------------------------------------
// compressed integers + constant blob decoding
// ---------------------------------------------------------------------------

internal fun readCompressedUint(data: ByteArray, pos: Int): Pair<Long, Int> {
    val b0 = data[pos].toInt() and 0xFF
    val p = pos + 1
    if ((b0 and 0x80) == 0) return b0.toLong() to p
    if ((b0 and 0xC0) == 0x80) {
        val v = ((b0 and 0x7F).toLong() shl 8) or (data[p].toLong() and 0xFF)
        return v to p + 1
    }
    if ((b0 and 0xE0) == 0xC0) {
        val v = ((b0 and 0x3F).toLong() shl 24) or
            ((data[p].toLong() and 0xFF) shl 16) or
            ((data[p + 1].toLong() and 0xFF) shl 8) or
            (data[p + 2].toLong() and 0xFF)
        return v to p + 3
    }
    if (b0 == 0xF0) return leU32(data, p.toLong()) to p + 4
    if (b0 == 0xFE) return 0xFFFFFFFEL to p
    if (b0 == 0xFF) return 0xFFFFFFFFL to p
    throw IllegalArgumentException("invalid compressed integer format")
}

internal fun readCompressedInt(data: ByteArray, pos: Int): Pair<Long, Int> {
    val (encoded, p) = readCompressedUint(data, pos)
    if (encoded == 0xFFFFFFFFL) return -(1L shl 31) to p
    val neg = (encoded and 1L) != 0L
    val half = encoded ushr 1
    return (if (neg) -(half + 1L) else half) to p
}

class BlobValue(val value: Any?, val code: Int = 0)

internal fun decodeConstant(data: ByteArray, pos: Int, code: Long, version: Double): Pair<BlobValue?, Int> {
    when (code) {
        0x02L -> return BlobValue(data[pos] != 0.toByte()) to pos + 1
        0x05L -> return BlobValue(leU8(data, pos.toLong())) to pos + 1
        0x04L -> return BlobValue(data[pos].toLong()) to pos + 1
        0x03L -> return BlobValue(leU16(data, pos.toLong()), 0x03) to pos + 2
        0x07L -> return BlobValue(leU16(data, pos.toLong())) to pos + 2
        0x06L -> return BlobValue(leI16(data, pos.toLong()).toLong()) to pos + 2
        0x09L -> {
            return if (version >= 29.0) {
                val (v, p) = readCompressedUint(data, pos)
                BlobValue(v) to p
            } else {
                BlobValue(leU32(data, pos.toLong())) to pos + 4
            }
        }
        0x08L -> {
            return if (version >= 29.0) {
                val (v, p) = readCompressedInt(data, pos)
                BlobValue(v) to p
            } else {
                BlobValue(leI32(data, pos.toLong()).toLong()) to pos + 4
            }
        }
        0x0BL -> return BlobValue(leU64(data, pos.toLong()), 0x0B) to pos + 8
        0x0AL -> return BlobValue(leI64(data, pos.toLong())) to pos + 8
        0x0CL -> return BlobValue(leF32(data, pos.toLong())) to pos + 4
        0x0DL -> return BlobValue(leF64(data, pos.toLong())) to pos + 8
        0x0EL -> {
            if (version >= 29.0) {
                val (length, npos) = readCompressedInt(data, pos)
                if (length == -1L) return BlobValue(null) to npos
                val s = String(data, npos, length.toInt(), Charsets.UTF_8)
                return BlobValue(s) to npos + length.toInt()
            } else {
                val length = leI32(data, pos.toLong()).toLong()
                if (length < 0) return BlobValue(null) to pos + 4
                val s = String(data, pos + 4, length.toInt(), Charsets.UTF_8)
                return BlobValue(s) to pos + 4 + length.toInt()
            }
        }
    }
    return null to pos
}

// ---------------------------------------------------------------------------
// value rendering (matches Python repr / "%.*g" / "%d")
// ---------------------------------------------------------------------------

private class Shortest(val neg: Boolean, val digits: String, val decpt: Int)

private fun shortestDigits(d: Double): Shortest {
    if (d == 0.0) {
        val neg = d.toRawBits() ushr 63 != 0L
        return Shortest(neg, "0", 1)
    }
    val exact = java.math.BigDecimal(d)
    for (p in 1..17) {
        val rounded = exact.round(java.math.MathContext(p, java.math.RoundingMode.HALF_EVEN))
        val r = rounded.stripTrailingZeros()
        val neg = r.signum() < 0
        var digits = r.abs().unscaledValue().toString()
        val decpt = digits.length - r.scale()
        val testStr = if (digits.length == 1) digits + "E" + (decpt - 1)
        else digits[0] + "." + digits.substring(1) + "E" + (decpt - 1)
        if (testStr.toDouble() == d) {
            return Shortest(neg, digits, decpt)
        }
    }
    val s = d.toString()
    return parseShortest(s)
}

private fun parseShortest(s: String): Shortest {
    var i = 0
    var neg = false
    if (i < s.length && s[i] == '-') {
        neg = true
        i++
    }
    val mant = StringBuilder()
    var point = -1
    while (i < s.length && (s[i] in '0'..'9' || s[i] == '.')) {
        if (s[i] == '.') point = mant.length else mant.append(s[i])
        i++
    }
    var exp = 0
    if (i < s.length && (s[i] == 'E' || s[i] == 'e')) {
        i++
        var sign = 1
        if (i < s.length && s[i] == '-') {
            sign = -1
            i++
        } else if (i < s.length && s[i] == '+') {
            i++
        }
        var e = 0
        while (i < s.length && s[i] in '0'..'9') {
            e = e * 10 + (s[i] - '0')
            i++
        }
        exp = sign * e
    }
    var start = 0
    while (start < mant.length - 1 && mant[start] == '0') start++
    var digits = mant.substring(start)
    var end = digits.length
    while (end > 1 && digits[end - 1] == '0') end--
    digits = digits.substring(0, end)
    val decpt = point - start + exp
    return Shortest(neg, digits, decpt)
}

private fun roundDigits(digits: String, prec: Int): Pair<String, Int> {
    if (digits.length <= prec) return digits to 0
    val discarded = digits.substring(prec)
    var roundUp = false
    val first = discarded[0]
    if (first > '5') roundUp = true
    else if (first == '5') {
        roundUp = discarded.substring(1).any { it != '0' }
        if (!roundUp) {
            val lastKept = digits[prec - 1]
            roundUp = (lastKept - '0') % 2 != 0
        }
    }
    val base = StringBuilder(digits.substring(0, prec))
    if (roundUp) {
        var k = base.length - 1
        while (k >= 0) {
            if (base[k] == '9') {
                base[k] = '0'
                k--
            } else {
                base[k] = (base[k] + 1).toChar()
                break
            }
        }
        if (k < 0) {
            base.insert(0, '1')
            return base.toString() to 1
        }
    }
    return base.toString() to 0
}

private fun trimG(s: String): String {
    val dot = s.indexOf('.')
    if (dot < 0) return s
    var end = s.length
    while (end > dot + 1 && s[end - 1] == '0') end--
    var t = s.substring(0, end)
    if (t.endsWith(".")) t = t.dropLast(1)
    return t
}

private fun gFixed(digits: String, decpt: Int): String = when {
    decpt <= 0 -> "0." + "0".repeat(-decpt) + digits
    decpt >= digits.length -> digits + "0".repeat(decpt - digits.length)
    else -> digits.substring(0, decpt) + "." + digits.substring(decpt)
}

private fun expStr(exp: Int): String =
    (if (exp < 0) "-" else "+") + Math.abs(exp).toString().padStart(2, '0')

private fun pyGFormat(prec: Int, value: Double): String {
    val sh = shortestDigits(value)
    val (digits, delta) = roundDigits(sh.digits, prec)
    val decpt = sh.decpt + delta
    val sign = if (sh.neg) "-" else ""
    return if (decpt <= -4 || decpt > prec) {
        var m = digits
        var end = m.length
        while (end > 1 && m[end - 1] == '0') end--
        m = m.substring(0, end)
        val mant = if (m.length == 1) m else m[0] + "." + m.substring(1)
        sign + mant + "e" + expStr(decpt - 1)
    } else {
        sign + trimG(gFixed(digits, decpt))
    }
}

private fun pyRepr(v: Double): String {
    val sh = shortestDigits(v)
    val sign = if (sh.neg) "-" else ""
    return if (sh.decpt <= -4 || sh.decpt > 16) {
        var m = sh.digits
        var end = m.length
        while (end > 1 && m[end - 1] == '0') end--
        m = m.substring(0, end)
        val mant = if (m.length == 1) m else m[0] + "." + m.substring(1)
        sign + mant + "e" + expStr(sh.decpt - 1)
    } else {
        when {
            sh.decpt <= 0 -> sign + "0." + "0".repeat(-sh.decpt) + sh.digits
            sh.decpt >= sh.digits.length -> sign + sh.digits + "0".repeat(sh.decpt - sh.digits.length) + ".0"
            else -> sign + sh.digits.substring(0, sh.decpt) + "." + sh.digits.substring(sh.decpt)
        }
    }
}

private fun escapeString(s: String): String {
    val table = mapOf(
        "'" to "\\'", "\"" to "\\\"", "\\" to "\\\\", "\u0000" to "\\0", "\u0007" to "\\a",
        "\b" to "\\b", "\u000C" to "\\f", "\n" to "\\n", "\r" to "\\r", "\t" to "\\t",
        "\u000B" to "\\v", "\u0085" to "\\u0085", "\u2028" to "\\u2028", "\u2029" to "\\u2029",
    )
    val sb = StringBuilder()
    for (c in s) sb.append(table[c.toString()] ?: c.toString())
    return sb.toString()
}

private fun renderValue(bv: BlobValue?): String {
    if (bv == null) return "null"
    val v = bv.value
    return when (v) {
        is String -> "\"" + escapeString(v) + "\""
        is Boolean -> if (v) "True" else "False"
        is Float -> renderFloat(bv, v.toDouble())
        is Double -> renderDouble(bv, v)
        is Long -> {
            if (bv.code == 0x03) String.format(Locale.ROOT, "'\\x%x'", v)
            else if (bv.code == 0x0B) java.lang.Long.toUnsignedString(v)
            else v.toString()
        }
        is Int -> v.toString()
        is ByteArray -> "\"\\x" + v.joinToString("") { java.lang.Long.toHexString(it.toLong() and 0xFF) } + "\""
        else -> v.toString()
    }
}

private fun renderFloat(bv: BlobValue, v: Double): String {
    if (v.isNaN()) return "NaN"
    if (v.isInfinite()) return if (v > 0) "∞" else "-∞"
    val f32 = v.toFloat()
    var best: String? = null
    for (prec in 1..9) {
        val s = pyGFormat(prec, f32.toDouble())
        if (f32.toDouble() == s.toFloat().toDouble()) {
            best = s
            break
        }
    }
    val s: String = if (f32 % 1f == 0f && Math.abs(f32) <= 1e8) {
        f32.toInt().toString()
    } else {
        best ?: f32.toString()
    }
    return s.replace('e', 'E')
}

private fun renderDouble(bv: BlobValue, v: Double): String {
    if (v.isNaN()) return "NaN"
    if (v.isInfinite()) return if (v > 0) "∞" else "-∞"
    var s = pyRepr(v)
    if (s.endsWith(".0")) s = s.dropLast(2)
    return s.replace('e', 'E')
}

// ---------------------------------------------------------------------------
// visibility / modifier helpers
// ---------------------------------------------------------------------------

private fun typeVisibility(flags: Int): String {
    return when (flags and TA_VISIBILITY_MASK) {
        TA_PUBLIC, TA_NESTED_PUBLIC -> "public "
        TA_NOT_PUBLIC, TA_NESTED_FAM_AND_ASSEM, TA_NESTED_ASSEMBLY -> "internal "
        TA_NESTED_PRIVATE -> "private "
        TA_NESTED_FAMILY -> "protected "
        TA_NESTED_FAM_OR_ASSEM -> "protected internal "
        else -> ""
    }
}

private fun methodAccess(flags: Int): String {
    return when (flags and MA_ACCESS_MASK) {
        MA_PRIVATE -> "private "
        MA_PUBLIC -> "public "
        MA_FAMILY -> "protected "
        MA_ASSEM, MA_FAM_AND_ASSEM -> "internal "
        MA_FAM_OR_ASSEM -> "protected internal "
        else -> ""
    }
}

private fun methodModifiers(flags: Int): String {
    var s = methodAccess(flags)
    if ((flags and MA_STATIC) != 0) s += "static "
    if ((flags and MA_ABSTRACT) != 0) {
        s += "abstract "
        if ((flags and MA_VTABLE_LAYOUT_MASK) == MA_REUSE_SLOT) s += "override "
    } else if ((flags and MA_FINAL) != 0) {
        if ((flags and MA_VTABLE_LAYOUT_MASK) == MA_REUSE_SLOT) s += "sealed override "
    } else if ((flags and MA_VIRTUAL) != 0) {
        if ((flags and MA_VTABLE_LAYOUT_MASK) == MA_NEW_SLOT) s += "virtual "
        else s += "override "
    }
    if ((flags and MA_PINVOKE_IMPL) != 0) s += "extern "
    return s
}

private fun fieldModifiers(attrs: Long): String {
    var s = when (attrs and FA_ACCESS_MASK) {
        FA_PRIVATE -> "private "
        FA_PUBLIC -> "public "
        FA_FAMILY -> "protected "
        FA_ASSEMBLY, FA_FAM_AND_ASSEM -> "internal "
        FA_FAM_OR_ASSEM -> "protected internal "
        else -> ""
    }
    if ((attrs and FA_LITERAL) != 0L) return s + "const "
    if ((attrs and FA_STATIC) != 0L) s += "static "
    if ((attrs and FA_INIT_ONLY) != 0L) s += "readonly "
    return s
}

// ---------------------------------------------------------------------------
// DumpCsGenerator
// ---------------------------------------------------------------------------

class DumpCsGenerator(
    val ctx: Il2CppContext,
    val bin: Elf64Binary,
    val meta: Metadata,
    val version: Double,
) {
    private val fieldDefaultsByIndex = HashMap<Int, FieldDefaultRow>()
    private val paramDefaultsByIndex = HashMap<Int, ParamDefaultRow>()
    private val typeToImage = ArrayList<Int>()
    private val imageTokenByName = HashMap<String, Int>()

    private var blob: ByteArray? = null
    private var bpos = 0

    init {
        for (fd in meta.fieldDefaults) fieldDefaultsByIndex[fd.fieldIndex] = fd
        for (pd in meta.paramDefaults) paramDefaultsByIndex[pd.parameterIndex] = pd
        for (img in meta.images) {
            val tc = img.typeCount
            for (i in 0 until tc) typeToImage.add(img.token)
        }
        for (img in meta.images) imageTokenByName[meta.readString(img.nameIndex)] = img.token
    }

    fun generate(config: Map<String, Boolean>? = null): String {
        val sw = java.io.StringWriter()
        generateTo(sw, config)
        return sw.toString()
    }

    fun generateTo(out: java.io.Writer, config: Map<String, Boolean>? = null) {
        val cfg = HashMap<String, Boolean>()
        cfg["DumpMethod"] = true
        cfg["DumpField"] = true
        cfg["DumpProperty"] = true
        cfg["DumpAttribute"] = false
        cfg["DumpFieldOffset"] = true
        cfg["DumpMethodOffset"] = true
        cfg["DumpTypeDefIndex"] = true
        cfg["DumpEvent"] = false
        if (config != null) cfg.putAll(config)

        for ((imageIndex, img) in meta.images.withIndex()) {
            val iname = meta.readString(img.nameIndex)
            out.write(String.format(Locale.ROOT, "// Image %d: %s - %d", imageIndex, iname, img.typeStart))
            out.write("\n")
        }
        for (img in meta.images) {
            val imageName = meta.readString(img.nameIndex)
            val typeStart = img.typeStart
            val typeCount = img.typeCount
            for (tdIdx in typeStart until minOf(typeStart + typeCount, meta.typeDefs.size)) {
                try {
                    for (line in dumpType(tdIdx, imageName, cfg)) {
                        out.write(line)
                        out.write("\n")
                    }
                } catch (e: Exception) {
                    out.write("}")
                    out.write("\n")
                }
            }
        }
    }

    private fun dumpType(tdIdx: Int, imageName: String, cfg: HashMap<String, Boolean>): List<String> {
        val td = meta.typeDefs[tdIdx]
        val flags = td.flags
        val isValueType = (td.bitfield and 0x1L) == 1L
        val isEnum = ((td.bitfield ushr 1) and 0x1L) == 1L
        val ns = meta.readString(td.namespaceIndex)

        val L = ArrayList<String>()
        L.add("")
        L.add("// Namespace: $ns")

        val extends = ArrayList<String>()
        val parent = td.parentIndex
        if (parent >= 0 && parent in ctx.types.indices) {
            val parentName = ctx.typeName(ctx.types[parent], shortNames = true, addNamespace = false)
            if (!isValueType && !isEnum && parentName != "object") extends.add(parentName)
        }
        if (td.interfacesCount > 0) {
            val tSize = meta.typeIndexSize()
            val pairStride = (tSize + 4) / tSize
            for (i in 0 until td.interfacesCount) {
                val fi = pairStride * i
                if (fi in meta.interfaces.indices) {
                    val ti = meta.interfaces[fi]
                    if (ti in ctx.types.indices) {
                        val iname = ctx.typeName(ctx.types[ti], shortNames = true, addNamespace = false)
                        if (iname != "object") extends.add(iname)
                    }
                }
            }
        }

        val visibility = typeVisibility(flags)
        val kindMod = when {
            (flags and TA_ABSTRACT) != 0 && (flags and TA_SEALED) != 0 -> "static "
            (flags and TA_INTERFACE) == 0 && (flags and TA_ABSTRACT) != 0 -> "abstract "
            !isValueType && !isEnum && (flags and TA_SEALED) != 0 -> "sealed "
            else -> ""
        }
        val kind = when {
            (flags and TA_INTERFACE) != 0 -> "interface"
            isEnum -> "enum"
            isValueType -> "struct"
            else -> "class"
        }

        var typeName = ctx.typeDefName(tdIdx.toLong(), shortNames = true, addNamespace = false)
        if (td.genericContainerIndex >= 0) typeName += genericContainerParams(td.genericContainerIndex)
        var header = visibility + kindMod + kind + " " + typeName
        if (extends.isNotEmpty()) header += " : " + extends.joinToString(", ")
        if (cfg.getValue("DumpTypeDefIndex")) header += " // TypeDefIndex: $tdIdx"
        val attrLines = if (cfg.getValue("DumpAttribute")) typeAttributes(tdIdx) else emptyList()
        val hasContent = (cfg.getValue("DumpField") && td.fieldCount > 0) ||
            (cfg.getValue("DumpProperty") && td.propertyCount > 0) ||
            (cfg.getValue("DumpMethod") && td.methodCount > 0) ||
            (cfg.getValue("DumpEvent") && td.eventCount > 0) ||
            attrLines.isNotEmpty()
        for (a in attrLines) L.add(a)
        if (!hasContent) {
            L.add(header)
            L.add("{}")
            return L
        }
        header += "\n{"
        L.add(header)

        val fstart = td.fieldStart
        val fcount = td.fieldCount
        if (cfg.getValue("DumpField") && fcount > 0) {
            L.add("\t// Fields")
            for (fi in fstart until minOf(fstart + fcount, meta.fields.size)) {
                val fd = meta.fields[fi]
                val ft = if (fd.typeIndex in ctx.types.indices) ctx.types[fd.typeIndex] else null
                val ftypeName = if (ft != null) ctx.typeName(ft, shortNames = true, addNamespace = false) else "<unknown>"
                val fname = meta.readString(fd.nameIndex)
                val attrs = ft?.attrs ?: 0L
                val isConst = (attrs and FA_LITERAL) != 0L
                val isStatic = (attrs and FA_STATIC) != 0L
                if (cfg.getValue("DumpAttribute")) {
                    for (a in customAttributes(imageName, -1, fd.token)) {
                        if (a.isNotEmpty()) L.add("\t" + a)
                    }
                }
                var line = "\t" + fieldModifiers(attrs) + ftypeName + " " + fname
                val dv = fieldDefaultValue(fi)
                if (dv != null && dv.first == null && dv.second != null) {
                    line += String.format(Locale.ROOT, " /*Metadata offset 0x%X*/", dv.second)
                } else if (dv != null && dv.first != null) {
                    line += " = " + renderValue(dv.first)
                }
                if (cfg.getValue("DumpFieldOffset") && !isConst) {
                    val off = ctx.fieldOffset(tdIdx, fi - fstart, fi, isValueType, isStatic)
                    line += String.format(Locale.ROOT, "; // 0x%X", off)
                } else {
                    line += ";"
                }
                L.add(line)
            }
        }

        val pstart = td.propertyStart
        val pcount = td.propertyCount
        if (cfg.getValue("DumpProperty") && pcount > 0) {
            L.add("\t// Properties")
            for (pi in pstart until minOf(pstart + pcount, meta.properties.size)) {
                val pd = meta.properties[pi]
                if (cfg.getValue("DumpAttribute")) {
                    for (a in customAttributes(imageName, pd.customAttributeIndex, pd.token)) {
                        if (a.isNotEmpty()) L.add("\t" + a)
                    }
                }
                var line = "\t"
                if (pd.get >= 0) {
                    val mIdx = td.methodStart + pd.get
                    if (mIdx in meta.methods.indices) {
                        val md = meta.methods[mIdx]
                        line += methodModifiers(md.flags)
                        val rt = if (md.returnType in ctx.types.indices) ctx.types[md.returnType] else null
                        line += if (rt != null) ctx.typeName(rt, shortNames = true, addNamespace = false) else "<unknown>"
                        line += " " + meta.readString(pd.nameIndex) + " { "
                    }
                } else if (pd.set >= 0) {
                    val mIdx = td.methodStart + pd.set
                    if (mIdx in meta.methods.indices) {
                        val md = meta.methods[mIdx]
                        line += methodModifiers(md.flags)
                        val ps2 = md.parameterStart
                        if (ps2 < meta.params.size) {
                            val pt = if (meta.params[ps2].typeIndex in ctx.types.indices) ctx.types[meta.params[ps2].typeIndex] else null
                            line += if (pt != null) ctx.typeName(pt, shortNames = true, addNamespace = false) else "<unknown>"
                            line += " " + meta.readString(pd.nameIndex) + " { "
                        }
                    }
                }
                if (pd.get >= 0) line += "get; "
                if (pd.set >= 0) line += "set; "
                line += "}"
                L.add(line)
            }
        }

        val estart = td.eventStart
        val ecount = td.eventCount
        if (cfg.getValue("DumpEvent") && ecount > 0) {
            L.add("\t// Events")
            for (ei in estart until minOf(estart + ecount, meta.events.size)) {
                val ed = meta.events[ei]
                val et = if (ed.typeIndex in ctx.types.indices) ctx.types[ed.typeIndex] else null
                val etName = if (et != null) ctx.typeName(et, shortNames = true, addNamespace = false) else "<unknown>"
                val ename = meta.readString(ed.nameIndex)
                var evtAttr = ""
                if (cfg.getValue("DumpAttribute")) {
                    evtAttr = customAttributes(imageName, ed.customAttributeIndex, ed.token).joinToString("")
                }
                for (a in evtAttr.split("\n")) {
                    if (a.isNotEmpty()) L.add("\t" + a)
                }
                L.add("\tevent $etName $ename;")
            }
        }

        val mstart = td.methodStart
        val mcount = td.methodCount
        if (cfg.getValue("DumpMethod") && mcount > 0) {
            L.add("\t// Methods")
            for (mi in mstart until minOf(mstart + mcount, meta.methods.size)) {
                val md = meta.methods[mi]
                val isAbstract = (md.flags and MA_ABSTRACT) != 0
                L.add("")
                if (cfg.getValue("DumpAttribute")) {
                    for (a in customAttributes(imageName, md.customAttributeIndex, md.token)) {
                        if (a.isNotEmpty()) L.add("\t" + a)
                    }
                }
                if (cfg.getValue("DumpMethodOffset")) {
                    val mp = ctx.getMethodPointer(imageName, md)
                    if (!isAbstract && mp > 0) {
                        val rva = bin.getRva(mp)
                        val off = bin.mapVaToOff(mp) ?: 0L
                        var line = String.format(Locale.ROOT, "\t// RVA: 0x%X Offset: 0x%X VA: 0x%X", rva, off, mp)
                        val slot = md.slot
                        if (slot != 0xFFFF) line += " Slot: $slot"
                        L.add(line)
                    } else {
                        L.add("\t// RVA: -1 Offset: -1")
                    }
                }
                val mods = methodModifiers(md.flags)
                var mname = meta.readString(md.nameIndex)
                val gci = md.genericContainerIndex
                if (gci >= 0) mname += genericContainerParams(gci)
                val rt = if (md.returnType in ctx.types.indices) ctx.types[md.returnType] else null
                var retName = if (rt != null) ctx.typeName(rt, shortNames = true, addNamespace = false) else "<unknown>"
                if (rt != null && rt.byref == 1L) retName = "ref " + retName
                val params = methodParams(md)
                L.add("\t$mods$retName $mname(${params.joinToString(", ")})${if (isAbstract) "; " else " { }"}")
                val methodSpecs = ctx.methodDefMethodSpecs[mi]
                if (methodSpecs != null && methodSpecs.isNotEmpty()) {
                    L.add("\t/* GenericInstMethod :")
                    val groups = LinkedHashMap<Long, MutableList<Int>>()
                    for (gmi in methodSpecs) {
                        val gmp = ctx.methodSpecGenericPointers[gmi] ?: 0L
                        groups.getOrPut(gmp) { ArrayList() }.add(gmi)
                    }
                    for ((gmp, gmSpecs) in groups) {
                        L.add("\t|")
                        if (gmp > 0) {
                            val grva = bin.getRva(gmp)
                            val goff = bin.mapVaToOff(gmp) ?: 0L
                            L.add(String.format(Locale.ROOT, "\t|-RVA: 0x%X Offset: 0x%X VA: 0x%X", grva, goff, gmp))
                        } else {
                            L.add("\t|-RVA: -1 Offset: -1")
                        }
                        for (gmi in gmSpecs) {
                            val spec = ctx.methodSpecs[gmi]
                            L.add("\t|-" + methodSpecName(spec))
                        }
                    }
                    L.add("\t*/")
                }
            }
        }
        L.add("}")
        return L
    }

    fun dummyDllType(tdIdx: Int, imageName: String, cfg: HashMap<String, Boolean>): HashMap<String, MutableList<String>>? {
        val td = meta.typeDefs[tdIdx]
        val flags = td.flags
        val isValueType = (td.bitfield and 0x1L) == 1L
        val isEnum = ((td.bitfield ushr 1) and 0x1L) == 1L
        if (!isEnum && (flags and TA_INTERFACE) == 0 &&
            (flags and TA_VISIBILITY_MASK) in intArrayOf(TA_NESTED_PRIVATE, TA_NESTED_ASSEMBLY, TA_NESTED_FAMILY, TA_NESTED_FAM_AND_ASSEM)
        ) {
            return null
        }

        var ns = meta.readString(td.namespaceIndex)
        if (ns.isEmpty()) ns = "_"

        val L = ArrayList<String>()
        if (cfg.getValue("DumpAttribute")) {
            for (a in typeAttributes(tdIdx)) L.add("\t" + a + "\n")
        }

        val extends = ArrayList<String>()
        val parent = td.parentIndex
        if (parent >= 0 && parent in ctx.types.indices) {
            val parentName = ctx.typeName(ctx.types[parent], shortNames = true, addNamespace = false)
            if (!isValueType && !isEnum && parentName != "object") extends.add(parentName)
        }
        if (td.interfacesCount > 0) {
            val tSize = meta.typeIndexSize()
            val pairStride = (tSize + 4) / tSize
            for (i in 0 until td.interfacesCount) {
                val fi = pairStride * i
                if (fi in meta.interfaces.indices) {
                    val ti = meta.interfaces[fi]
                    if (ti in ctx.types.indices) {
                        val iname = ctx.typeName(ctx.types[ti], shortNames = true, addNamespace = false)
                        if (iname != "object") extends.add(iname)
                    }
                }
            }
        }

        val visibility = typeVisibility(flags)
        val kind = when {
            (flags and TA_INTERFACE) != 0 -> "interface"
            isEnum -> "enum"
            isValueType -> "struct"
            else -> "class"
        }
        var typeName = ctx.typeDefName(tdIdx.toLong(), shortNames = true, addNamespace = false)
        if (td.genericContainerIndex >= 0) typeName += genericContainerParams(td.genericContainerIndex)
        var header = "\t$visibility$kind $typeName"
        if (extends.isNotEmpty()) header += " : " + extends.joinToString(", ")
        header += "\n"
        L.add(header)
        L.add("\t{\n")

        val fstart = td.fieldStart
        val fcount = td.fieldCount
        if (isEnum) {
            for (fi in fstart until minOf(fstart + fcount, meta.fields.size)) {
                val fn = meta.readString(meta.fields[fi].nameIndex)
                if (fn == "value__") continue
                val dv = fieldDefaultValue(fi)
                var valStr = ""
                if (dv != null && dv.first != null) valStr = " = " + renderValue(dv.first)
                L.add("\t\t$fn$valStr,\n")
            }
        } else {
            for (fi in fstart until minOf(fstart + fcount, meta.fields.size)) {
                val fd = meta.fields[fi]
                val ft = if (fd.typeIndex in ctx.types.indices) ctx.types[fd.typeIndex] else null
                val ftn = if (ft != null) ctx.typeName(ft, shortNames = true, addNamespace = false) else "?"
                val fn = meta.readString(fd.nameIndex)
                val attrs = ft?.attrs ?: 0L
                val mods = fieldModifiers(attrs)
                val isConst = (attrs and FA_LITERAL) != 0L
                if (cfg.getValue("DumpAttribute")) {
                    for (a in customAttributes(imageName, -1, fd.token)) {
                        if (a.isNotEmpty()) L.add("\t\t" + a + "\n")
                    }
                }
                if (isConst) {
                    val dv = fieldDefaultValue(fi)
                    if (dv != null && dv.first != null) {
                        throw IllegalStateException("oracle const default format bug")
                    }
                }
                L.add("\t\t$mods$ftn $fn;\n")
            }
        }

        if (!isEnum && (flags and TA_INTERFACE) == 0) {
            val pstart = td.propertyStart
            val pcount = td.propertyCount
            for (pi in pstart until minOf(pstart + pcount, meta.properties.size)) {
                val pd = meta.properties[pi]
                var mods = ""
                var ptype = "void"
                if (pd.get >= 0) {
                    val mi = td.methodStart + pd.get
                    if (mi in meta.methods.indices) {
                        val md = meta.methods[mi]
                        mods = methodModifiers(md.flags)
                        val rt = if (md.returnType in ctx.types.indices) ctx.types[md.returnType] else null
                        ptype = if (rt != null) ctx.typeName(rt, shortNames = true, addNamespace = false) else "void"
                    }
                } else if (pd.set >= 0) {
                    val mi = td.methodStart + pd.set
                    if (mi in meta.methods.indices) {
                        val md = meta.methods[mi]
                        mods = methodModifiers(md.flags)
                        val ps = md.parameterStart
                        if (ps < meta.params.size) {
                            val pt = if (meta.params[ps].typeIndex in ctx.types.indices) ctx.types[meta.params[ps].typeIndex] else null
                            ptype = if (pt != null) ctx.typeName(pt, shortNames = true, addNamespace = false) else "void"
                        }
                    }
                }
                val pn = meta.readString(pd.nameIndex)
                if (cfg.getValue("DumpAttribute")) {
                    for (a in customAttributes(imageName, pd.customAttributeIndex, pd.token)) {
                        if (a.isNotEmpty()) L.add("\t\t" + a + "\n")
                    }
                }
                L.add("\t\t$mods$ptype $pn { ")
                if (pd.get >= 0) L.add("get { throw null; } ")
                if (pd.set >= 0) L.add("set { throw null; } ")
                L.add("}\n")
            }
        }

        if (!isEnum && (flags and TA_INTERFACE) == 0 && cfg.getValue("DumpEvent")) {
            val estart = td.eventStart
            val ecount = td.eventCount
            for (ei in estart until minOf(estart + ecount, meta.events.size)) {
                val ed = meta.events[ei]
                val et = if (ed.typeIndex in ctx.types.indices) ctx.types[ed.typeIndex] else null
                val etn = if (et != null) ctx.typeName(et, shortNames = true, addNamespace = false) else "Action"
                val en = meta.readString(ed.nameIndex)
                for (a in customAttributes(imageName, ed.customAttributeIndex, ed.token)) {
                    if (a.isNotEmpty()) L.add("\t\t" + a + "\n")
                }
                L.add("\t\tevent $etn $en;\n")
            }
        }

        if (!isEnum) {
            val mstart = td.methodStart
            val mcount = td.methodCount
            for (mi in mstart until minOf(mstart + mcount, meta.methods.size)) {
                val md = meta.methods[mi]
                val mods = methodModifiers(md.flags)
                var mn = meta.readString(md.nameIndex)
                if (mn.isEmpty() || mn.startsWith(".cctor")) continue
                val gci = md.genericContainerIndex
                if (gci >= 0) mn += genericContainerParams(gci)
                val rt = if (md.returnType in ctx.types.indices) ctx.types[md.returnType] else null
                val rn = if (rt != null) ctx.typeName(rt, shortNames = true, addNamespace = false) else "void"
                val params = methodParams(md)
                val isAbstract = (md.flags and MA_ABSTRACT) != 0 || (flags and TA_INTERFACE) != 0
                if (cfg.getValue("DumpAttribute")) {
                    for (a in customAttributes(imageName, md.customAttributeIndex, md.token)) {
                        if (a.isNotEmpty()) L.add("\t\t" + a + "\n")
                    }
                }
                if (isAbstract) {
                    L.add("\t\t$mods$rn $mn(${params.joinToString(", ")});\n")
                } else {
                    L.add("\t\t$mods$rn $mn(${params.joinToString(", ")}) { throw null; }\n")
                }
            }
        }

        L.add("\t}\n")
        return hashMapOf(ns to L)
    }

    private fun methodSpecName(spec: MethodSpec): String {
        val mdi = spec.methodDefinitionIndex
        val md = if (mdi in meta.methods.indices) meta.methods[mdi] else null
        if (md == null) return "?"
        val tdIdx = md.declaringType
        val td = if (tdIdx in meta.typeDefs.indices) meta.typeDefs[tdIdx] else null
        var typeName = if (td != null) ctx.typeDefName(tdIdx.toLong(), shortNames = true, addNamespace = false) else "?"
        if (spec.classIndexIndex >= 0) {
            val cii = spec.classIndexIndex
            if (cii in ctx.genericInsts.indices) typeName += ctx.getGenericInstParams(ctx.genericInsts[cii])
        }
        var methodName = meta.readString(md.nameIndex)
        if (spec.methodIndexIndex >= 0) {
            val mii = spec.methodIndexIndex
            if (mii in ctx.genericInsts.indices) methodName += ctx.getGenericInstParams(ctx.genericInsts[mii])
        }
        return typeName + "." + methodName
    }

    private fun genericContainerParams(gci: Int): String {
        val out = ArrayList<String>()
        for (gp in meta.genericParams) {
            if (gp.ownerIndex == gci) out.add(meta.readString(gp.nameIndex))
        }
        return "<" + out.joinToString(", ") + ">"
    }

    private fun methodParams(md: MethodDefRow): List<String> {
        val pstart = md.parameterStart
        val pcount = md.parameterCount
        val out = ArrayList<String>()
        for (j in 0 until pcount) {
            val idx = pstart + j
            if (idx !in meta.params.indices) {
                out.add("? ?")
                continue
            }
            val pd = meta.params[idx]
            val pname = meta.readString(pd.nameIndex)
            val pt = if (pd.typeIndex in ctx.types.indices) ctx.types[pd.typeIndex] else null
            val ptypeName = if (pt != null) ctx.typeName(pt, shortNames = true, addNamespace = false) else "<unknown>"
            var prefix = ""
            if (pt != null && pt.byref == 1L) {
                prefix = when {
                    (pt.attrs and PA_OUT) != 0L && (pt.attrs and PA_IN) == 0L -> "out "
                    (pt.attrs and PA_OUT) == 0L && (pt.attrs and PA_IN) != 0L -> "in "
                    else -> "ref "
                }
            } else {
                if (pt != null && (pt.attrs and PA_IN) != 0L) prefix = "[In] "
                if (pt != null && (pt.attrs and PA_OUT) != 0L) prefix += "[Out] "
            }
            out.add(prefix + ptypeName + " " + pname)
        }
        return out
    }

    private fun fieldDefaultValue(fieldIndex: Int): Pair<BlobValue?, Long?> {
        val fd = fieldDefaultsByIndex[fieldIndex] ?: return null to null
        val dataIndex = fd.dataIndex
        if (dataIndex < 0) return null to null
        val base = meta.sectionOffset("fieldAndParameterDefaultValueData")
        val size = meta.sectionSize("fieldAndParameterDefaultValueData")
        if (base <= 0 || dataIndex.toLong() >= size) return null to null
        val ti = fd.typeIndex
        var code = -1L
        if (ti in ctx.types.indices) code = ctx.types[ti].code
        if (code in setOf(0x1DL, 0x14L, 0x15L, 0x11L, 0x12L, 0x1CL, -1L)) {
            return null to base + dataIndex
        }
        val (val_, _) = decodeConstant(meta.data, (base + dataIndex).toInt(), code, version)
        return val_ to null
    }

    private fun paramDefaultValue(paramIndex: Int): Pair<BlobValue?, Long?> {
        val pd = paramDefaultsByIndex[paramIndex] ?: return null to null
        val dataIndex = pd.dataIndex
        if (dataIndex < 0) return null to null
        val base = meta.sectionOffset("fieldAndParameterDefaultValueData")
        val size = meta.sectionSize("fieldAndParameterDefaultValueData")
        if (base <= 0 || dataIndex.toLong() >= size) return null to null
        val ti = pd.typeIndex
        var code = -1L
        if (ti in ctx.types.indices) code = ctx.types[ti].code
        if (code in setOf(0x1DL, 0x14L, 0x15L, -1L)) return null to dataIndex.toLong()
        val (val_, _) = decodeConstant(meta.data, (base + dataIndex).toInt(), code, version)
        return val_ to null
    }

    // ------------------------------------------------------------------
    // custom attributes (v<29 generator RVAs, v29+ CustomAttributeData blob)
    // ------------------------------------------------------------------

    private fun imageCustomAttributeIndex(imageName: String, customAttributeIndex: Int, token: Long): Int {
        val m = meta.attrTokenToIndex
        if (m == null) return customAttributeIndex
        val imgToken = imageTokenByName[imageName] ?: return -1
        return m[imgToken to token.toInt()] ?: -1
    }

    private fun customAttributes(imageName: String, customAttributeIndex: Int, token: Long): List<String> {
        if (version < 21.0) return emptyList()
        val ai = imageCustomAttributeIndex(imageName, customAttributeIndex, token)
        if (ai < 0) return emptyList()
        return if (version < 29.0) attributesVlt29(imageName, ai) else attributesV29(ai)
    }

    private fun typeAttributes(tdIdx: Int): List<String> {
        val td = if (tdIdx in meta.typeDefs.indices) meta.typeDefs[tdIdx] else null
        if (td == null) return emptyList()
        val imageName = typeImageName(tdIdx)
        return customAttributes(imageName, td.customAttributeIndex, td.token)
    }

    private fun typeImageName(tdIdx: Int): String {
        if (tdIdx in typeToImage.indices) {
            val tok = typeToImage[tdIdx]
            for (img in meta.images) {
                if (img.token == tok) return meta.readString(img.nameIndex)
            }
        }
        return ""
    }

    private fun attributesVlt29(imageName: String, ai: Int): List<String> {
        if (ai < 0 || ai >= meta.attributeTypeRanges.size) return emptyList()
        val rng = meta.attributeTypeRanges[ai]
        val start = rng.start.toInt()
        val count = rng.count.toInt()
        val out = ArrayList<String>()
        val gen = if (ai in ctx.customAttributeGenerators.indices) ctx.customAttributeGenerators[ai] else 0L
        for (i in start until minOf(start + count, meta.attributeTypes.size)) {
            val ti = meta.attributeTypes[i]
            if (ti in ctx.types.indices) {
                val tname = ctx.typeName(ctx.types[ti], shortNames = true, addNamespace = false)
                if (gen != 0L) {
                    val rva = bin.getRva(gen)
                    val off = bin.mapVaToOff(gen) ?: 0L
                    out.add(String.format(Locale.ROOT, "[%s] // RVA: 0x%X Offset: 0x%X VA: 0x%X", tname, rva, off, gen))
                } else {
                    out.add("[" + tname + "]")
                }
            }
        }
        return out
    }

    private fun attributesV29(ai: Int): List<String> {
        val ranges = meta.attributeDataRanges
        if (ai < 0 || ai + 1 >= ranges.size) return emptyList()
        val startRange = ranges[ai]
        val endRange = ranges[ai + 1]
        val base = meta.sectionOffset("attributeData")
        val s0 = startRange.startOffset
        val s1 = endRange.startOffset
        if (base <= 0 || s1 < s0 || base + s1 > meta.data.size) return emptyList()
        val blobData = meta.data.copyOfRange((base + s0).toInt(), (base + s1).toInt())
        return parseAttributeBlob(blobData)
    }

    private fun parseAttributeBlob(data: ByteArray): List<String> {
        blob = data
        bpos = 0
        return try {
            val count = bru().toInt()
            val ctorIdx = ArrayList<Int>()
            for (i in 0 until count) {
                if (bpos + 4 > data.size) return emptyList()
                ctorIdx.add(leI32At(data, bpos))
                bpos += 4
            }
            val args = ArrayList<String>()
            for (ci in ctorIdx) {
                if (ci !in meta.methods.indices) continue
                val md = meta.methods[ci]
                val tdIdx = md.declaringType
                val td = if (tdIdx in meta.typeDefs.indices) meta.typeDefs[tdIdx] else null
                if (td == null) continue
                var typeName = meta.readString(td.nameIndex)
                if (typeName.endsWith("Attribute")) typeName = typeName.dropLast("Attribute".length)
                val argCount = bru()
                val fieldCount = bru()
                val propCount = bru()
                val argList = ArrayList<String>()
                for (i in 0 until argCount) argList.add(attributeBlobValue())
                for (i in 0 until fieldCount) {
                    val value = attributeBlobValue()
                    val memberIndex = bri().toInt()
                    val fname = attrMemberName(tdIdx, memberIndex, "field")
                    argList.add("$fname = $value")
                }
                for (i in 0 until propCount) {
                    val value = attributeBlobValue()
                    val memberIndex = bri().toInt()
                    val pname = attrMemberName(tdIdx, memberIndex, "property")
                    argList.add("$pname = $value")
                }
                if (argList.isNotEmpty()) args.add("[${typeName}(${argList.joinToString(", ")})]")
                else args.add("[$typeName]")
            }
            args
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun attrMemberName(tdIdx: Int, memberIndex: Int, kind: String): String {
        if (memberIndex >= 0 && tdIdx in meta.typeDefs.indices) {
            val td = meta.typeDefs[tdIdx]
            if (kind == "field") {
                val start = td.fieldStart
                val cnt = td.fieldCount
                if (start + memberIndex >= start && start + memberIndex < start + cnt && start + memberIndex < meta.fields.size) {
                    return meta.readString(meta.fields[start + memberIndex].nameIndex)
                }
            } else {
                val start = td.propertyStart
                val cnt = td.propertyCount
                if (start + memberIndex >= start && start + memberIndex < start + cnt && start + memberIndex < meta.properties.size) {
                    return meta.readString(meta.properties[start + memberIndex].nameIndex)
                }
            }
        }
        return "?"
    }

    private fun bru(): Long {
        val (v, p) = readCompressedUint(blob!!, bpos)
        bpos = p
        return v
    }

    private fun bri(): Long {
        val (v, p) = readCompressedInt(blob!!, bpos)
        bpos = p
        return v
    }

    private fun attributeBlobValue(): String {
        val data = blob!!
        var pos = bpos
        if (pos >= data.size) {
            bpos = pos
            return "null"
        }
        var code = data[pos].toInt() and 0xFF
        pos += 1
        var enumName: String? = null
        if (code == 0x55) {
            val (ei, p) = readCompressedInt(data, pos)
            pos = p
            if (ei in meta.typeDefs.indices) enumName = meta.readString(meta.typeDefs[ei.toInt()].nameIndex)
            if (pos >= data.size) {
                bpos = pos
                return "null"
            }
            code = data[pos].toInt() and 0xFF
            pos += 1
        }
        bpos = pos
        return when (code) {
            0x02 -> {
                val v = data[pos].toInt() and 0xFF
                bpos = pos + 1
                if (v != 0) "True" else "False"
            }
            0x05 -> {
                val v = leU8(data, pos.toLong())
                bpos = pos + 1
                v.toString()
            }
            0x04 -> {
                val v = data[pos].toLong()
                bpos = pos + 1
                v.toString()
            }
            0x03 -> {
                val v = leU16(data, pos.toLong())
                bpos = pos + 2
                String.format(Locale.ROOT, "'\\x%x'", v)
            }
            0x07 -> {
                val v = leU16(data, pos.toLong())
                bpos = pos + 2
                v.toString()
            }
            0x06 -> {
                val v = leI16(data, pos.toLong())
                bpos = pos + 2
                v.toString()
            }
            0x09 -> {
                val (v, p) = readCompressedUint(data, pos)
                bpos = p
                v.toString()
            }
            0x08 -> {
                val (v, p) = readCompressedInt(data, pos)
                bpos = p
                v.toString()
            }
            0x0B -> {
                val v = leU64(data, pos.toLong())
                bpos = pos + 8
                java.lang.Long.toUnsignedString(v)
            }
            0x0A -> {
                val v = leI64(data, pos.toLong())
                bpos = pos + 8
                v.toString()
            }
            0x0C -> {
                val v = leF32(data, pos.toLong())
                bpos = pos + 4
                pyRepr(v.toDouble()).replace('e', 'E')
            }
            0x0D -> {
                val v = leF64(data, pos.toLong())
                bpos = pos + 8
                pyRepr(v).replace('e', 'E')
            }
            0x0E -> {
                val (length, npos) = readCompressedInt(data, pos)
                bpos = npos
                if (length == -1L) return "null"
                val s = String(data, npos, length.toInt(), Charsets.UTF_8)
                bpos = npos + length.toInt()
                "\"" + escapeString(s) + "\""
            }
            0x1D -> {
                pos += 1
                val (arrLen, p) = readCompressedUint(data, pos)
                bpos = p
                for (i in 0 until minOf(arrLen, 256L)) {
                    bpos += 1
                    skipAttrValue()
                }
                "new[] { ... }"
            }
            0x1C -> {
                val (ti, p) = readCompressedInt(data, pos)
                bpos = p
                if (ti == -1L) return "null"
                if (ti in ctx.types.indices) {
                    return "typeof(" + ctx.typeName(ctx.types[ti.toInt()], shortNames = true, addNamespace = false) + ")"
                }
                "typeof(?)"
            }
            else -> {
                if (enumName != null) return enumName
                bpos = pos
                "null"
            }
        }
    }

    private fun skipAttrValue() {
        val data = blob!!
        var pos = bpos
        if (pos >= data.size) return
        var code = data[pos].toInt() and 0xFF
        pos += 1
        if (code == 0x55) {
            val (_, p) = readCompressedInt(data, pos)
            pos = p
            if (pos >= data.size) {
                bpos = pos
                return
            }
            code = data[pos].toInt() and 0xFF
            pos += 1
        }
        when (code) {
            0x02, 0x04, 0x05 -> bpos = pos + 1
            0x03, 0x06, 0x07 -> bpos = pos + 2
            0x08, 0x09 -> {
                val (_, p) = readCompressedUint(data, pos)
                bpos = p
            }
            0x0A, 0x0B -> bpos = pos + 8
            0x0C -> bpos = pos + 4
            0x0D -> bpos = pos + 8
            0x0E -> {
                val (length, npos) = readCompressedInt(data, pos)
                bpos = npos + (if (length >= 0) length.toInt() else 0)
            }
            0x1C -> {
                val (_, p) = readCompressedInt(data, pos)
                bpos = p
            }
            0x1D -> {
                pos += 1
                val (arrLen, p) = readCompressedUint(data, pos)
                bpos = p
                for (i in 0 until minOf(arrLen, 256L)) {
                    bpos += 1
                    skipAttrValue()
                }
            }
            else -> bpos = pos
        }
    }
}

fun generateDumpCs(
    ctx: Il2CppContext,
    bin: Elf64Binary,
    meta: Metadata,
    version: Double,
    config: Map<String, Boolean>? = null,
): String {
    val gen = DumpCsGenerator(ctx, bin, meta, version)
    return gen.generate(config)
}

fun safeFilename(name: String): String {
    val sb = StringBuilder()
    for (c in name) {
        sb.append(if (c.isLetterOrDigit() || c == '.' || c == '_' || c == '-') c else '_')
    }
    return sb.toString()
}

private fun needsUsing(gen: DumpCsGenerator, tdIdx: Int): Boolean = false

fun generateDummyDll(
    ctx: Il2CppContext,
    bin: Elf64Binary,
    meta: Metadata,
    version: Double,
    dumpAttributes: Boolean = false,
    dumpEvents: Boolean = false,
): LinkedHashMap<String, String> {
    val cfg = HashMap<String, Boolean>()
    cfg["DumpAttribute"] = dumpAttributes
    cfg["DumpEvent"] = dumpEvents
    val gen = DumpCsGenerator(ctx, bin, meta, version)

    val files = LinkedHashMap<String, String>()
    for (img in meta.images) {
        val iname = meta.readString(img.nameIndex)
        val typeStart = img.typeStart
        val typeCount = img.typeCount
        if (typeCount <= 0) continue

        val typeWriters = LinkedHashMap<String, MutableList<String>>()
        val uses = sortedSetOf<String>()
        for (tdIdx in typeStart until minOf(typeStart + typeCount, meta.typeDefs.size)) {
            try {
                val src = gen.dummyDllType(tdIdx, iname, cfg) ?: continue
                for ((ns, lines) in src) {
                    typeWriters.getOrPut(ns) { ArrayList() }.addAll(lines)
                }
                val ns = meta.readString(meta.typeDefs[tdIdx].namespaceIndex)
                if (ns.isNotEmpty() && needsUsing(gen, tdIdx)) uses.add(ns)
            } catch (e: Exception) {
                continue
            }
        }
        if (typeWriters.isEmpty()) continue

        val fname = safeFilename(iname.replace(".dll", "")) + ".cs"
        val content = StringBuilder()
        content.append("// Assembly: ").append(iname).append("\n")
        for (u in uses) content.append("using ").append(u).append("\n")
        if (uses.isNotEmpty()) content.append("\n")
        for ((ns, lines) in typeWriters.toSortedMap()) {
            content.append("namespace ").append(ns).append("\n{\n")
            for (line in lines) content.append(line)
            content.append("}\n")
        }
        files[fname] = content.toString()
    }
    return files
}
