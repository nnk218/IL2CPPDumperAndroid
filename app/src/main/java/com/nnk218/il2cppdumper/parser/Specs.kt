package com.nnk218.il2cppdumper.parser

// Version-gated registration struct field specs, mirroring dump_game.py
// CODE_REG_SPEC / META_REG_SPEC / CODE_GEN_MODULE_SPEC and read_struct.

class VersionRange(val min: Double?, val max: Double?)

class SpecField(val name: String, val ranges: List<VersionRange>)

internal fun inVersionRange(version: Double, ranges: List<VersionRange>): Boolean =
    ranges.any { (it.min == null || version >= it.min) && (it.max == null || version <= it.max) }

fun readStruct(
    data: ByteArray,
    vaOff: Long?,
    spec: List<SpecField>,
    version: Double,
    ptr: Int = 8,
): LinkedHashMap<String, Long>? {
    if (vaOff == null || vaOff + ptr.toLong() * spec.size > data.size) return null
    val out = LinkedHashMap<String, Long>()
    var cur = vaOff
    for (f in spec) {
        if (!inVersionRange(version, f.ranges)) continue
        out[f.name] = if (ptr == 8) leU64(data, cur) else leU32(data, cur)
        cur += ptr
    }
    return out
}

fun structSize(version: Double, spec: List<SpecField>, ptr: Int = 8): Int =
    ptr * spec.count { inVersionRange(version, it.ranges) }

// ---------------------------------------------------------------------------
// little-endian readers over a raw byte buffer (Long offsets)
// ---------------------------------------------------------------------------

internal fun leU64(d: ByteArray, off: Long): Long {
    val p = off.toInt()
    return ((d[p].toLong() and 0xFF)
        or ((d[p + 1].toLong() and 0xFF) shl 8)
        or ((d[p + 2].toLong() and 0xFF) shl 16)
        or ((d[p + 3].toLong() and 0xFF) shl 24)
        or ((d[p + 4].toLong() and 0xFF) shl 32)
        or ((d[p + 5].toLong() and 0xFF) shl 40)
        or ((d[p + 6].toLong() and 0xFF) shl 48)
        or ((d[p + 7].toLong() and 0xFF) shl 56))
}

internal fun leU32(d: ByteArray, off: Long): Long {
    val p = off.toInt()
    return ((d[p].toLong() and 0xFF)
        or ((d[p + 1].toLong() and 0xFF) shl 8)
        or ((d[p + 2].toLong() and 0xFF) shl 16)
        or ((d[p + 3].toLong() and 0xFF) shl 24))
}

internal fun leU32At(d: ByteArray, off: Int): Long {
    return ((d[off].toLong() and 0xFF)
        or ((d[off + 1].toLong() and 0xFF) shl 8)
        or ((d[off + 2].toLong() and 0xFF) shl 16)
        or ((d[off + 3].toLong() and 0xFF) shl 24))
}

internal fun leI64(d: ByteArray, off: Long): Long = leU64(d, off)

internal fun leI32(d: ByteArray, off: Long): Int = leU32(d, off).toInt()

internal fun leI32At(d: ByteArray, off: Int): Int = leU32At(d, off).toInt()

internal fun leU16(d: ByteArray, off: Long): Long =
    ((d[off.toInt()].toLong() and 0xFF) or ((d[off.toInt() + 1].toLong() and 0xFF) shl 8))

internal fun leI16(d: ByteArray, off: Long): Int = leU16(d, off).toInt().toShort().toInt()

internal fun leU8(d: ByteArray, off: Long): Long = d[off.toInt()].toLong() and 0xFF

internal fun leF32(d: ByteArray, off: Long): Float = Float.fromBits(leU32(d, off).toInt())

internal fun leF64(d: ByteArray, off: Long): Double = Double.fromBits(leU64(d, off))

// ---------------------------------------------------------------------------
// specs (copy of dump_game.py constants)
// ---------------------------------------------------------------------------

val CODE_REG_SPEC = listOf(
    SpecField("methodPointersCount", listOf(VersionRange(null, 24.1))),
    SpecField("methodPointers", listOf(VersionRange(null, 24.1))),
    SpecField("delegateWrappersFromNativeToManagedCount", listOf(VersionRange(null, 21.0))),
    SpecField("delegateWrappersFromNativeToManaged", listOf(VersionRange(null, 21.0))),
    SpecField("reversePInvokeWrapperCount", listOf(VersionRange(22.0, null))),
    SpecField("reversePInvokeWrappers", listOf(VersionRange(22.0, null))),
    SpecField("delegateWrappersFromManagedToNativeCount", listOf(VersionRange(null, 22.0))),
    SpecField("delegateWrappersFromManagedToNative", listOf(VersionRange(null, 22.0))),
    SpecField("marshalingFunctionsCount", listOf(VersionRange(null, 22.0))),
    SpecField("marshalingFunctions", listOf(VersionRange(null, 22.0))),
    SpecField("ccwMarshalingFunctionsCount", listOf(VersionRange(21.0, 22.0))),
    SpecField("ccwMarshalingFunctions", listOf(VersionRange(21.0, 22.0))),
    SpecField("genericMethodPointersCount", listOf(VersionRange(null, null))),
    SpecField("genericMethodPointers", listOf(VersionRange(null, null))),
    SpecField("genericAdjustorThunks", listOf(VersionRange(24.5, 24.5), VersionRange(27.1, null))),
    SpecField("invokerPointersCount", listOf(VersionRange(null, null))),
    SpecField("invokerPointers", listOf(VersionRange(null, null))),
    SpecField("customAttributeCount", listOf(VersionRange(null, 24.5))),
    SpecField("customAttributeGenerators", listOf(VersionRange(null, 24.5))),
    SpecField("guidCount", listOf(VersionRange(21.0, 22.0))),
    SpecField("guids", listOf(VersionRange(21.0, 22.0))),
    SpecField("unresolvedVirtualCallCount", listOf(VersionRange(22.0, null))),
    SpecField("unresolvedVirtualCallPointers", listOf(VersionRange(22.0, null))),
    SpecField("unresolvedInstanceCallPointers", listOf(VersionRange(29.1, null))),
    SpecField("unresolvedStaticCallPointers", listOf(VersionRange(29.1, null))),
    SpecField("interopDataCount", listOf(VersionRange(23.0, null))),
    SpecField("interopData", listOf(VersionRange(23.0, null))),
    SpecField("windowsRuntimeFactoryCount", listOf(VersionRange(24.3, null))),
    SpecField("windowsRuntimeFactoryTable", listOf(VersionRange(24.3, null))),
    SpecField("codeGenModulesCount", listOf(VersionRange(24.2, null))),
    SpecField("codeGenModules", listOf(VersionRange(24.2, null))),
)

val META_REG_SPEC = listOf(
    SpecField("genericClassesCount", listOf(VersionRange(null, null))),
    SpecField("genericClasses", listOf(VersionRange(null, null))),
    SpecField("genericInstsCount", listOf(VersionRange(null, null))),
    SpecField("genericInsts", listOf(VersionRange(null, null))),
    SpecField("genericMethodTableCount", listOf(VersionRange(null, null))),
    SpecField("genericMethodTable", listOf(VersionRange(null, null))),
    SpecField("typesCount", listOf(VersionRange(null, null))),
    SpecField("types", listOf(VersionRange(null, null))),
    SpecField("methodSpecsCount", listOf(VersionRange(null, null))),
    SpecField("methodSpecs", listOf(VersionRange(null, null))),
    SpecField("methodReferencesCount", listOf(VersionRange(null, 16.0))),
    SpecField("methodReferences", listOf(VersionRange(null, 16.0))),
    SpecField("fieldOffsetsCount", listOf(VersionRange(null, null))),
    SpecField("fieldOffsets", listOf(VersionRange(null, null))),
    SpecField("typeDefinitionsSizesCount", listOf(VersionRange(null, null))),
    SpecField("typeDefinitionsSizes", listOf(VersionRange(null, null))),
    SpecField("metadataUsagesCount", listOf(VersionRange(19.0, null))),
    SpecField("metadataUsages", listOf(VersionRange(19.0, null))),
)

val CODE_GEN_MODULE_SPEC = listOf(
    SpecField("moduleName", listOf(VersionRange(null, null))),
    SpecField("methodPointerCount", listOf(VersionRange(null, null))),
    SpecField("methodPointers", listOf(VersionRange(null, null))),
    SpecField("adjustorThunkCount", listOf(VersionRange(24.5, 24.5), VersionRange(27.1, null))),
    SpecField("adjustorThunks", listOf(VersionRange(24.5, 24.5), VersionRange(27.1, null))),
    SpecField("invokerIndices", listOf(VersionRange(null, null))),
    SpecField("reversePInvokeWrapperCount", listOf(VersionRange(null, null))),
    SpecField("reversePInvokeWrapperIndices", listOf(VersionRange(null, null))),
    SpecField("rgctxRangesCount", listOf(VersionRange(null, null))),
    SpecField("rgctxRanges", listOf(VersionRange(null, null))),
    SpecField("rgctxsCount", listOf(VersionRange(null, null))),
    SpecField("rgctxs", listOf(VersionRange(null, null))),
    SpecField("debuggerMetadata", listOf(VersionRange(null, null))),
    SpecField("customAttributeCacheGenerator", listOf(VersionRange(27.0, 27.2))),
    SpecField("moduleInitializer", listOf(VersionRange(27.0, null))),
    SpecField("staticConstructorTypeIndices", listOf(VersionRange(27.0, null))),
    SpecField("metadataRegistration", listOf(VersionRange(27.0, null))),
    SpecField("codeRegistaration", listOf(VersionRange(27.0, null))),
)
