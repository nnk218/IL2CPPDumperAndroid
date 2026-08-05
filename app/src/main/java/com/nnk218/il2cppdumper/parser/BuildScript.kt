package com.nnk218.il2cppdumper.parser

// script.json builder, mirroring dump_game.py build_script / scan_metadata_usage.

fun buildScript(
    ctx: Il2CppContext,
    bin: Elf64Binary,
    meta: Metadata,
    version: Double,
): LinkedHashMap<String, Any> {
    val jsonOut = LinkedHashMap<String, Any>()
    jsonOut["ScriptMethod"] = ArrayList<LinkedHashMap<String, Any>>()
    jsonOut["ScriptString"] = ArrayList<LinkedHashMap<String, Any>>()
    jsonOut["ScriptMetadata"] = ArrayList<LinkedHashMap<String, Any>>()
    jsonOut["ScriptMetadataMethod"] = ArrayList<LinkedHashMap<String, Any>>()
    jsonOut["Addresses"] = ArrayList<Long>()

    // image name per type def
    val imageNames = HashMap<Int, String>()
    for (img in meta.images) {
        val iname = meta.readString(img.nameIndex)
        val ts = img.typeStart
        val tc = img.typeCount
        for (t in ts until minOf(ts + tc, meta.typeDefs.size)) {
            imageNames[t] = iname
        }
    }

    // methods
    val scriptMethod = jsonOut["ScriptMethod"] as ArrayList<LinkedHashMap<String, Any>>
    val seenPointers = HashSet<Long>()
    for (tIdx in meta.typeDefs.indices) {
        val td = meta.typeDefs[tIdx]
        val iname = imageNames[tIdx] ?: ""
        val typeName = ctx.typeDefName(tIdx.toLong())
        val mstart = td.methodStart
        val mcount = td.methodCount
        for (i in mstart until minOf(mstart + mcount, meta.methods.size)) {
            val md = meta.methods[i]
            val mp = if (iname.isNotEmpty()) ctx.getMethodPointer(iname, md) else 0L
            if (mp > 0) {
                seenPointers.add(mp)
                val mname = ctx.methodName(md)
                scriptMethod.add(linkedMapOf(
                    "Address" to bin.getRva(mp),
                    "Name" to typeName + "\$\$" + mname,
                    "Signature" to "",
                    "TypeSignature" to "",
                ))
            }
            for (gmi in ctx.methodDefMethodSpecs[i] ?: emptyList<Int>()) {
                val gmp = ctx.methodSpecGenericPointers[gmi] ?: 0L
                if (gmp > 0) {
                    seenPointers.add(gmp)
                    scriptMethod.add(linkedMapOf(
                        "Address" to bin.getRva(gmp),
                        "Name" to typeName + "\$\$" + ctx.methodName(md) + "<...>",
                        "Signature" to "",
                        "TypeSignature" to "",
                    ))
                }
            }
        }
    }

    // Addresses
    val ordered = ArrayList<Long>()
    for (ptrs in ctx.methodPointers.values) ordered.addAll(ptrs)
    ordered.addAll(ctx.genericMethodPointers)
    ordered.addAll(ctx.invokerPointers)
    ordered.addAll(ctx.reversePinvokeWrappers)
    ordered.addAll(ctx.unresolvedVirtualCallPointers)
    if (version < 29.0) ordered.addAll(ctx.customAttributeGenerators)
    val sorted = ordered.toSortedSet().filter { it != 0L }
    jsonOut["Addresses"] = sorted.map { bin.getRva(it) }

    // metadata usage scan
    scanMetadataUsage(ctx, bin, meta, jsonOut, version)

    return jsonOut
}

private typealias UsageHandler = (Int, Long) -> Unit

fun scanMetadataUsage(
    ctx: Il2CppContext,
    bin: Elf64Binary,
    meta: Metadata,
    jsonOut: LinkedHashMap<String, Any>,
    version: Double,
) {
    val scriptMetadata = jsonOut["ScriptMetadata"] as ArrayList<LinkedHashMap<String, Any>>
    val scriptString = jsonOut["ScriptString"] as ArrayList<LinkedHashMap<String, Any>>
    val scriptMetaMethod = jsonOut["ScriptMetadataMethod"] as ArrayList<LinkedHashMap<String, Any>>

    fun addTypeInfo(idx: Int, slotRva: Long) {
        if (idx in ctx.types.indices) {
            val t = ctx.types[idx]
            scriptMetadata.add(linkedMapOf(
                "Address" to slotRva,
                "Name" to ctx.typeName(t) + "_TypeInfo",
                "Signature" to "",
            ))
        }
    }

    fun addTypeVar(idx: Int, slotRva: Long) {
        if (idx in ctx.types.indices) {
            val t = ctx.types[idx]
            scriptMetadata.add(linkedMapOf(
                "Address" to slotRva,
                "Name" to ctx.typeName(t) + "_var",
                "Signature" to "",
            ))
        }
    }

    fun addMethodDef(idx: Int, slotRva: Long) {
        if (idx !in meta.methods.indices) return
        val md = meta.methods[idx]
        val td = md.declaringType
        val typeName = if (td in meta.typeDefs.indices) ctx.typeDefName(td.toLong()) else "?"
        var iname = ""
        for (img in meta.images) {
            val ts = img.typeStart
            val tc = img.typeCount
            if (td >= ts && td < ts + tc) {
                iname = meta.readString(img.nameIndex)
                break
            }
        }
        val mptr = if (iname.isNotEmpty()) ctx.getMethodPointer(iname, md) else 0L
        val entry = LinkedHashMap<String, Any>()
        entry["Address"] = slotRva
        entry["Name"] = "Method\$" + typeName + "." + ctx.methodName(md) + "()"
        if (mptr > 0) entry["MethodAddress"] = bin.getRva(mptr)
        scriptMetaMethod.add(entry)
    }

    fun addFieldInfo(idx: Int, slotRva: Long) {
        if (idx !in meta.fieldsRefs.indices) return
        val fr = meta.fieldsRefs[idx]
        if (fr.typeIndex in ctx.types.indices) {
            val t = ctx.types[fr.typeIndex]
            val tdIdx = ctx.getTypeDef(t)
            if (tdIdx >= 0L && tdIdx < meta.typeDefs.size.toLong()) {
                val td = meta.typeDefs[tdIdx.toInt()]
                val fi = td.fieldStart + fr.fieldIndex
                if (fi in meta.fields.indices) {
                    val fname = meta.readString(meta.fields[fi].nameIndex)
                    scriptMetadata.add(linkedMapOf(
                        "Address" to slotRva,
                        "Name" to "Field\$" + ctx.typeName(t) + "." + fname,
                        "Signature" to "",
                    ))
                }
            }
        }
    }

    fun addStringLiteral(idx: Int, slotRva: Long) {
        if (idx in meta.stringLiterals.indices) {
            scriptString.add(linkedMapOf(
                "Address" to slotRva,
                "Value" to meta.stringLiterals[idx],
            ))
        }
    }

    fun addMethodRef(idx: Int, slotRva: Long) {
        if (idx !in ctx.methodSpecs.indices) return
        val gmp = ctx.methodSpecGenericPointers[idx] ?: 0L
        val entry = LinkedHashMap<String, Any>()
        entry["Address"] = slotRva
        entry["Name"] = "Method\$<spec>.<...>()"
        if (gmp > 0) entry["MethodAddress"] = bin.getRva(gmp)
        scriptMetaMethod.add(entry)
    }

    val handlers = mapOf<Int, UsageHandler>(
        1 to ::addTypeInfo,
        2 to ::addTypeVar,
        3 to ::addMethodDef,
        4 to ::addFieldInfo,
        5 to ::addStringLiteral,
        6 to ::addMethodRef,
    )

    if (version < 27.0) {
        scanUsageOld(ctx, bin, meta, jsonOut, handlers)
        return
    }

    for (r in bin.dataScanRanges()) {
        var pos = r[0]
        val last = minOf(r[1], bin.data.size.toLong()) - bin.ptr
        while (pos <= last) {
            val v = if (bin.ptr == 8) leU64(bin.data, pos) else leU32(bin.data, pos)
            if (v < 0xFFFFFFFFL && (v and 1L) == 1L) {
                val usage = (v ushr 29) and 0x7L
                val decoded = (v and 0x1FFFFFFEL) ushr 1
                if (usage in 1..6 && v == ((usage shl 29) or (decoded shl 1)) + 1L) {
                    val va = bin.mapOffToVa(pos)
                    val slotRva = bin.getRva(va)
                    if (slotRva > 0) {
                        handlers.getValue(usage.toInt())(decoded.toInt(), slotRva)
                    }
                }
            }
            pos += bin.ptr
        }
    }
}

fun scanUsageOld(
    ctx: Il2CppContext,
    bin: Elf64Binary,
    meta: Metadata,
    jsonOut: LinkedHashMap<String, Any>,
    handlers: Map<Int, UsageHandler>,
) {
    val usageDic = HashMap<Int, LinkedHashMap<Int, Int>>()
    for (ul in meta.usageLists) {
        val start = ul[0].toInt()
        val count = ul[1].toInt()
        for (i in 0 until count) {
            val off = start + i
            if (off in meta.usagePairs.indices) {
                val pair = meta.usagePairs[off]
                val usage = ((pair[1] and 0xE0000000L) ushr 29).toInt()
                val decoded = ((pair[1] and 0x1FFFFFFEL) ushr 1).toInt()
                if (usage in 1..6) {
                    usageDic.getOrPut(usage) { LinkedHashMap() }[pair[0].toInt()] = decoded
                }
            }
        }
    }
    for ((usage, entries) in usageDic) {
        val fn = handlers[usage] ?: continue
        for ((dst, decoded) in entries) {
            if (dst in ctx.metadataUsages.indices) {
                val slotVa = ctx.metadataUsages[dst]
                if (slotVa > 0) fn(decoded, bin.getRva(slotVa))
            }
        }
    }
}
