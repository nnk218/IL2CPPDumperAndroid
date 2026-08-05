package com.nnk218.il2cppdumper.parser

// Type-name rendering + registration decoding, mirroring dump_game.py
// Il2CppTypeInfo / Il2CppContext / init / auto_plus_init.

private val TYPE_NAMES = mapOf(
    0x01L to "System.Void", 0x02L to "System.Boolean", 0x03L to "System.Char",
    0x04L to "System.SByte", 0x05L to "System.Byte", 0x06L to "System.Int16",
    0x07L to "System.UInt16", 0x08L to "System.Int32", 0x09L to "System.UInt32",
    0x0AL to "System.Int64", 0x0BL to "System.UInt64", 0x0CL to "System.Single",
    0x0DL to "System.Double", 0x0EL to "System.String", 0x16L to "System.TypedReference",
    0x18L to "System.IntPtr", 0x19L to "System.UIntPtr", 0x1CL to "System.Object",
)

private val TYPE_SHORT_NAMES = mapOf(
    0x01L to "void", 0x02L to "bool", 0x03L to "char",
    0x04L to "sbyte", 0x05L to "byte", 0x06L to "short",
    0x07L to "ushort", 0x08L to "int", 0x09L to "uint",
    0x0AL to "long", 0x0BL to "ulong", 0x0CL to "float",
    0x0DL to "double", 0x0EL to "string", 0x16L to "TypedReference",
    0x18L to "IntPtr", 0x19L to "UIntPtr", 0x1CL to "object",
)

class Il2CppTypeInfo(val datapoint: Long, val bits: Long, version: Double) {
    val attrs: Long
    val code: Long
    val numMods: Long
    val byref: Long
    val pinned: Long
    val valuetype: Long
    val data: Long = datapoint

    init {
        attrs = bits and 0xFFFFL
        code = (bits ushr 16) and 0xFFL
        if (version >= 27.2) {
            numMods = (bits ushr 24) and 0x1FL
            byref = (bits ushr 29) and 1L
            pinned = (bits ushr 30) and 1L
            valuetype = bits ushr 31
        } else {
            numMods = (bits ushr 24) and 0x3FL
            byref = (bits ushr 30) and 1L
            pinned = bits ushr 31
            valuetype = 0L
        }
    }
}

data class GenericClass(val type: Long, val classInst: Long, val methodInst: Long)

data class GenericInst(val typeArgc: Long, val typeArgyv: Long)

data class ArrayType(val etype: Long, val rank: Long)

data class MethodSpec(
    val methodDefinitionIndex: Int,
    val classIndexIndex: Int,
    val methodIndexIndex: Int,
)

class Il2CppContext(val bin: Elf64Binary, val meta: Metadata, val version: Double) {
    val methodPointers = HashMap<String, List<Long>>()
    val genericMethodPointers = ArrayList<Long>()
    val invokerPointers = ArrayList<Long>()
    val reversePinvokeWrappers = ArrayList<Long>()
    val unresolvedVirtualCallPointers = ArrayList<Long>()
    val types = ArrayList<Il2CppTypeInfo>()
    val genericInsts = ArrayList<GenericInst>()
    val methodSpecs = ArrayList<MethodSpec>()
    val methodDefMethodSpecs = HashMap<Int, MutableList<Int>>()
    val methodSpecGenericPointers = HashMap<Int, Long>()
    val fieldOffsets = ArrayList<Long>()
    val fieldOffsetPtrs = ArrayList<Long>()
    var fieldOffsetsArePointers = false
    var metaRegVa: Long = 0
    val metadataUsages = ArrayList<Long>()
    val customAttributeGenerators = ArrayList<Long>()

    // -- low-level reads ---------------------------------------------------

    fun readType(va: Long): Il2CppTypeInfo? {
        val off = bin.mapVaToOff(va) ?: return null
        if (off < 0 || off + bin.ptr + 4 > bin.data.size) return null
        val dp = if (bin.ptr == 8) leU64(bin.data, off) else leU32(bin.data, off)
        val bits = if (bin.ptr == 8) leU32(bin.data, off + 8) else leU32(bin.data, off + 4)
        return Il2CppTypeInfo(dp, bits, version)
    }

    fun readGenericClass(va: Long): GenericClass? {
        val off = bin.mapVaToOff(va) ?: return null
        val size = 4L * bin.ptr
        if (off < 0 || off + size > bin.data.size) return null
        val typ = if (bin.ptr == 8) leU64(bin.data, off) else leU32(bin.data, off)
        val classInst = if (bin.ptr == 8) leU64(bin.data, off + 8) else leU32(bin.data, off + 4)
        val methodInst = if (bin.ptr == 8) leU64(bin.data, off + 16) else leU32(bin.data, off + 8)
        return GenericClass(typ, classInst, methodInst)
    }

    fun readGenericInst(va: Long): GenericInst? {
        val off = bin.mapVaToOff(va) ?: return null
        val size = 2L * bin.ptr
        if (off < 0 || off + size > bin.data.size) return null
        val argc = if (bin.ptr == 8) leU64(bin.data, off) else leU32(bin.data, off)
        val argv = if (bin.ptr == 8) leU64(bin.data, off + 8) else leU32(bin.data, off + 4)
        return GenericInst(argc, argv)
    }

    fun readArrayType(va: Long): ArrayType? {
        val off = bin.mapVaToOff(va) ?: return null
        if (off < 0 || off + bin.ptr + 4 > bin.data.size) return null
        val etype = if (bin.ptr == 8) leU64(bin.data, off) else leU32(bin.data, off)
        val rank = if (bin.ptr == 8) leU32(bin.data, off + 8) else leU32(bin.data, off + 4)
        return ArrayType(etype, rank)
    }

    fun genericInstArgs(inst: GenericInst?, shortNames: Boolean = false, addNamespace: Boolean = true): List<String> {
        if (inst == null) return emptyList()
        if (inst.typeArgc <= 0L || inst.typeArgc > 64L) return emptyList()
        val argv = bin.readPtrArray(inst.typeArgyv, inst.typeArgc.toInt())
        val out = ArrayList<String>()
        for (p in argv) {
            val t = readType(p)
            out.add(if (t != null) typeName(t, shortNames, addNamespace) else "<unknown>")
        }
        return out
    }

    fun getGenericInstParams(inst: GenericInst?): String {
        val args = genericInstArgs(inst, shortNames = true, addNamespace = false)
        return "<" + args.joinToString(", ") + ">"
    }

    fun typeDefName(idx: Long, shortNames: Boolean = false, addNamespace: Boolean = true): String {
        val tds = meta.typeDefs
        if (idx < 0L || idx >= tds.size.toLong()) return "<TypeDef:$idx>"
        val td = tds[idx.toInt()]
        var name = meta.readString(td.nameIndex)
        val backtick = name.indexOf('`')
        if (backtick != -1) name = name.substring(0, backtick)
        val declaring = td.declaringTypeIndex
        if (declaring >= 0) {
            if (declaring < types.size) {
                val dt = types[declaring]
                val short = TYPE_SHORT_NAMES[dt.code]
                if (short != null) return short + "." + name
                val parentTd = getTypeDef(dt)
                if (parentTd >= 0L) return typeDefName(parentTd, shortNames, addNamespace) + "." + name
            }
            return "<parent:$declaring>.$name"
        }
        val ns = meta.readString(td.namespaceIndex)
        if (addNamespace && ns.isNotEmpty()) return ns + "." + name
        return name
    }

    fun getTypeDef(t: Il2CppTypeInfo?): Long {
        if (t == null) return -1L
        if (t.code == 0x11L || t.code == 0x12L || t.code == 0x1CL) {
            // Python compares t.data (unsigned) against 1<<40
            return if (t.data >= 0L && t.data < (1L shl 40)) t.data else -1L
        }
        if (t.code == 0x15L) {
            val gc = readGenericClass(t.data)
            if (gc != null) {
                val base = readType(gc.type)
                return getTypeDef(base)
            }
        }
        return -1L
    }

    fun typeName(t: Il2CppTypeInfo?, shortNames: Boolean = false, addNamespace: Boolean = true): String {
        if (t == null) return "<unknown>"
        val code = t.code
        val table = if (shortNames) TYPE_SHORT_NAMES else TYPE_NAMES
        table[code]?.let { return it }
        if (code == 0x11L || code == 0x12L) {
            val td = getTypeDef(t)
            if (td >= 0) return typeDefName(td, shortNames = shortNames, addNamespace = addNamespace)
            return "<class:" + java.lang.Long.toUnsignedString(t.data) + ">"
        }
        if (code == 0x1CL) {
            val td = getTypeDef(t)
            if (td >= 0) return typeDefName(td, shortNames = shortNames, addNamespace = addNamespace)
            return if (shortNames) "object" else "System.Object"
        }
        if (code == 0x0FL) {
            val e = readType(t.data)
            return if (e != null) typeName(e, shortNames, addNamespace) + "*" else "<ptr>"
        }
        if (code == 0x10L) {
            val e = readType(t.data)
            return if (e != null) typeName(e, shortNames, addNamespace) + "&" else "<byref>"
        }
        if (code == 0x1DL) {
            val e = readType(t.data)
            return if (e != null) typeName(e, shortNames, addNamespace) + "[]" else "<array>"
        }
        if (code == 0x14L) {
            val at = readArrayType(t.data)
            if (at != null) {
                val e = readType(at.etype)
                val rank = maxOf(at.rank - 1, 0L).toInt()
                return if (e != null) typeName(e, shortNames, addNamespace) + "[" + ",".repeat(rank) + "]" else "<array>"
            }
            return "<array>"
        }
        if (code == 0x15L) {
            val gc = readGenericClass(t.data)
            if (gc == null) return "<genericinst>"
            val base = readType(gc.type)
            val baseName = if (base != null) typeName(base, shortNames, addNamespace) else "<gen>"
            val args = genericInstArgs(readGenericInst(gc.classInst), shortNames, addNamespace)
            return baseName + "<" + args.joinToString(", ") + ">"
        }
        if (code == 0x13L || code == 0x1EL) {
            val gps = meta.genericParams
            // Python indexes with the raw unsigned t.data
            val idx = if (t.data >= 0L && t.data < gps.size.toLong()) t.data.toInt() else -1
            if (idx >= 0) {
                return meta.readString(gps[idx].nameIndex).ifEmpty { "T${gps[idx].num}" }
            }
            return "T?"
        }
        return "<type:0x%02X>".format(code)
    }

    // -- method pointers ---------------------------------------------------

    fun getMethodPointer(imageName: String, methodDef: MethodDefRow): Long {
        if (version >= 24.2) {
            val ptrs = methodPointers[imageName] ?: emptyList()
            val idx = ((methodDef.token and 0x00FFFFFFL) - 1L).toInt()
            if (idx in ptrs.indices) return ptrs[idx]
            return 0L
        } else {
            val mi = methodDef.methodIndex
            if (mi in genericMethodPointers.indices) return genericMethodPointers[mi]
            return 0L
        }
    }

    fun methodName(methodDef: MethodDefRow): String = meta.readString(methodDef.nameIndex)

    fun fieldOffset(
        typeIndex: Int,
        fieldIndexInType: Int,
        fieldIndex: Int,
        isValueType: Boolean,
        isStatic: Boolean,
    ): Long {
        var offset = -1L
        if (fieldOffsetsArePointers) {
            val ptr = if (typeIndex in fieldOffsetPtrs.indices) fieldOffsetPtrs[typeIndex] else 0L
            if (ptr > 0) {
                val poff = bin.mapVaToOff(ptr)
                if (poff != null && poff >= 0) {
                    val offPos = poff + 4L * fieldIndexInType
                    if (offPos + 4 <= bin.data.size) {
                        offset = leU32At(bin.data, offPos.toInt())
                    }
                }
            }
        } else {
            if (fieldIndex in fieldOffsets.indices) {
                offset = fieldOffsets[fieldIndex]
            }
        }
        if (offset > 0 && isValueType && !isStatic) {
            offset -= if (bin.ptr == 8) 16L else 8L
        }
        return if (offset != -1L) offset else 0L
    }
}

// ---------------------------------------------------------------------------
// auto_plus_init + init (dump_game.py)
// ---------------------------------------------------------------------------

fun autoPlusInit(
    bin: Elf64Binary,
    meta: Metadata,
    versionIn: Double,
    codeRegIn: Long,
    metaRegIn: Long,
): Triple<Double, Long, Long> {
    var version = versionIn
    var codeReg = codeRegIn
    var metaReg = metaRegIn
    val limit = 0x50000L
    val ptr = bin.ptr
    if (codeReg != 0L && version >= 24.2) {
        var code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr)
        if (code != null) {
            if (version == 31.0) {
                if ((code["genericMethodPointersCount"] ?: 0L) > limit) {
                    codeReg -= ptr * 2L
                } else {
                    version = 29.0
                }
            }
            if (version == 29.0) {
                code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr)
                if ((code?.get("genericMethodPointersCount") ?: 0L) > limit) {
                    version = 29.1
                    codeReg -= ptr * 2L
                }
            }
            if (version == 27.0) {
                code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr)
                if ((code?.get("reversePInvokeWrapperCount") ?: 0L) > limit) {
                    version = 27.1
                    codeReg -= ptr.toLong()
                }
            }
            if (version == 24.4) {
                codeReg -= ptr * 2L
                code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr)
                if ((code?.get("reversePInvokeWrapperCount") ?: 0L) > limit) {
                    version = 24.5
                    codeReg -= ptr.toLong()
                }
            }
            if (version == 24.2) {
                code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr)
                if ((code?.get("interopDataCount") ?: 0L) == 0L) {
                    version = 24.3
                    codeReg -= ptr * 2L
                }
            }
        }
    }
    return Triple(version, codeReg, metaReg)
}

fun init(ctx: Il2CppContext, bin: Elf64Binary, version: Double, codeReg: Long, metaReg: Long): Boolean {
    val code = bin.readFields(codeReg, CODE_REG_SPEC)
    val metaRegFields = bin.readFields(metaReg, META_REG_SPEC)
    if (code == null || metaRegFields == null) return false
    ctx.metaRegVa = metaReg

    ctx.genericMethodPointers.addAll(bin.readPtrArray(code["genericMethodPointers"] ?: 0L, (code["genericMethodPointersCount"] ?: 0L).toInt()))
    ctx.invokerPointers.addAll(bin.readPtrArray(code["invokerPointers"] ?: 0L, (code["invokerPointersCount"] ?: 0L).toInt()))
    if ((code["reversePInvokeWrappers"] ?: 0L) != 0L) {
        ctx.reversePinvokeWrappers.addAll(bin.readPtrArray(code["reversePInvokeWrappers"] ?: 0L, (code["reversePInvokeWrapperCount"] ?: 0L).toInt()))
    }
    if ((code["unresolvedVirtualCallPointers"] ?: 0L) != 0L) {
        ctx.unresolvedVirtualCallPointers.addAll(bin.readPtrArray(code["unresolvedVirtualCallPointers"] ?: 0L, (code["unresolvedVirtualCallCount"] ?: 0L).toInt()))
    }
    if (version < 27.0 && (code["customAttributeGenerators"] ?: 0L) != 0L) {
        ctx.customAttributeGenerators.addAll(bin.readPtrArray(code["customAttributeGenerators"] ?: 0L, (code["customAttributeCount"] ?: 0L).toInt()))
    }

    // types: array of pointers to Il2CppType structs
    val ptypes = bin.readPtrArray(metaRegFields["types"] ?: 0L, (metaRegFields["typesCount"] ?: 0L).toInt())
    for (p in ptypes) ctx.readType(p)?.let { ctx.types.add(it) }

    // metadataUsages array (v19+)
    var muCount = (metaRegFields["metadataUsagesCount"] ?: 0L).toInt()
    if (ctx.meta.usagePairs.isNotEmpty()) {
        var maxDst = -1L
        for (pair in ctx.meta.usagePairs) if (pair[0] > maxDst) maxDst = pair[0]
        muCount = maxDst.toInt() + 1
    }
    ctx.metadataUsages.addAll(bin.readPtrArray(metaRegFields["metadataUsages"] ?: 0L, muCount))

    // field offsets (v>21: array of pointers to int32[] per typeDef)
    val foPtr = metaRegFields["fieldOffsets"] ?: 0L
    val foCount = (metaRegFields["fieldOffsetsCount"] ?: 0L).toInt()
    if (version > 21.0 && foPtr != 0L && foCount > 0) {
        ctx.fieldOffsetPtrs.addAll(bin.readPtrArray(foPtr, foCount))
        ctx.fieldOffsetsArePointers = true
    } else if (foPtr != 0L && foCount > 0) {
        ctx.fieldOffsets.addAll(bin.readPtrArray(foPtr, foCount))
    }

    // codeGenModules (v24.2+) -> per-image method pointers
    if (version >= 24.2) {
        val pmodules = bin.readPtrArray(code["codeGenModules"] ?: 0L, (code["codeGenModulesCount"] ?: 0L).toInt())
        val codegenByName = HashMap<String, LinkedHashMap<String, Long>>()
        for (pm in pmodules) {
            val m = bin.readFields(pm, CODE_GEN_MODULE_SPEC) ?: continue
            val name = bin.readCstr(m["moduleName"] ?: 0L)
            val mpc = (m["methodPointerCount"] ?: 0L).toInt()
            val ptrs = bin.readPtrArray(m["methodPointers"] ?: 0L, mpc)
            if (name.isNotEmpty()) {
                ctx.methodPointers[name] = ptrs
                codegenByName[name] = m
            }
        }
        // v27-27.2: custom attribute generators from each image's codeGenModule
        if (version >= 27.0 && version < 29.0) {
            var total = 0L
            for (img in ctx.meta.images) total += img.customAttributeCount
            val gens = LongArray(total.toInt())
            for (img in ctx.meta.images) {
                val iname = ctx.meta.readString(img.nameIndex)
                val m = codegenByName[iname]
                if (m == null || (m["customAttributeCacheGenerator"] ?: 0L) == 0L) continue
                val cnt = img.customAttributeCount
                if (cnt <= 0) continue
                val ptrs = bin.readPtrArray(m["customAttributeCacheGenerator"] ?: 0L, cnt)
                val start = img.customAttributeStart
                for (k in 0 until minOf(cnt, gens.size - start)) {
                    if (start + k >= 0) gens[start + k] = ptrs[k]
                }
            }
            ctx.customAttributeGenerators.clear()
            for (g in gens) ctx.customAttributeGenerators.add(g)
        }
    }

    // generic insts
    val pgis = bin.readPtrArray(metaRegFields["genericInsts"] ?: 0L, (metaRegFields["genericInstsCount"] ?: 0L).toInt())
    for (p in pgis) {
        val gi = ctx.readGenericInst(p)
        if (gi != null && gi.typeArgc > 0L && gi.typeArgc <= 64L) ctx.genericInsts.add(gi)
    }

    // method specs
    val specVa = metaRegFields["methodSpecs"] ?: 0L
    val specCount = (metaRegFields["methodSpecsCount"] ?: 0L).toInt()
    for (i in 0 until specCount) {
        val off = bin.mapVaToOff(specVa + 12L * i)
        if (off == null || off < 0 || off + 12 > bin.data.size) break
        val mdi = leI32(bin.data, off)
        val cii = leI32(bin.data, off + 4)
        val mii = leI32(bin.data, off + 8)
        ctx.methodSpecs.add(MethodSpec(mdi, cii, mii))
    }

    // generic method table -> methodSpec generic pointers
    val gmt = metaRegFields["genericMethodTable"] ?: 0L
    val gmtc = (metaRegFields["genericMethodTableCount"] ?: 0L).toInt()
    val ent = if (version == 24.5 || version >= 27.1) 16 else 12
    for (i in 0 until gmtc) {
        val off = bin.mapVaToOff(gmt + ent.toLong() * i)
        if (off == null || off < 0 || off + ent > bin.data.size) break
        val gmi = leI32(bin.data, off)
        val methodIdx = leI32(bin.data, off + 4)
        if (gmi !in ctx.methodSpecs.indices) continue
        val spec = ctx.methodSpecs[gmi]
        val mdi = spec.methodDefinitionIndex
        ctx.methodDefMethodSpecs.getOrPut(mdi) { ArrayList() }.add(gmi)
        val mp = if (methodIdx in ctx.genericMethodPointers.indices) ctx.genericMethodPointers[methodIdx] else 0L
        ctx.methodSpecGenericPointers[gmi] = mp
    }
    return true
}
