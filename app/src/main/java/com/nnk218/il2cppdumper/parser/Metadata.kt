package com.nnk218.il2cppdumper.parser

import java.security.MessageDigest

class MetaError(message: String) : Exception(message)

class TypeDefRow(val raw: LongArray) {
    var nameIndex: Int = 0
    var namespaceIndex: Int = 0
    var byvalTypeIndex: Int = 0
    var byrefTypeIndex: Int = -1
    var declaringTypeIndex: Int = 0
    var parentIndex: Int = 0
    var elementTypeIndex: Int = 0
    var genericContainerIndex: Int = 0
    var customAttributeIndex: Int = 0
    var rgctxStartIndex: Int = 0
    var rgctxCount: Int = 0
    var delegateWrapperFromManagedToNativeIndex: Int = 0
    var marshalingFunctionsIndex: Int = 0
    var ccwFunctionIndex: Int = 0
    var guidIndex: Int = 0
    var flags: Int = 0
    var fieldStart: Int = 0
    var methodStart: Int = 0
    var eventStart: Int = 0
    var propertyStart: Int = 0
    var nestedTypesStart: Int = 0
    var interfacesStart: Int = 0
    var vtableStart: Int = 0
    var interfaceOffsetsStart: Int = 0
    var methodCount: Int = 0
    var propertyCount: Int = 0
    var fieldCount: Int = 0
    var eventCount: Int = 0
    var nestedTypeCount: Int = 0
    var vtableCount: Int = 0
    var interfacesCount: Int = 0
    var interfaceOffsetsCount: Int = 0
    var bitfield: Long = 0
    var token: Long = 0
    var index: Int = 0
}

class MethodDefRow(val raw: LongArray) {
    var nameIndex: Int = 0
    var declaringType: Int = 0
    var returnType: Int = 0
    var returnParameterToken: Int = 0
    var parameterStart: Int = 0
    var customAttributeIndex: Int = 0
    var genericContainerIndex: Int = 0
    var methodIndex: Int = 0
    var invokerIndex: Int = 0
    var delegateWrapperIndex: Int = 0
    var rgctxStartIndex: Int = 0
    var rgctxCount: Int = 0
    var token: Long = 0
    var flags: Int = 0
    var iflags: Int = 0
    var slot: Int = 0
    var parameterCount: Int = 0
    var index: Int = 0
}

class FieldRow {
    var nameIndex: Int = 0
    var typeIndex: Int = 0
    var token: Long = 0
}

class ParamRow {
    var nameIndex: Int = 0
    var token: Long = 0
    var typeIndex: Int = 0
}

class PropertyRow {
    var nameIndex: Int = 0
    var get: Int = 0
    var set: Int = 0
    var attrs: Long = 0
    var token: Long = 0
    var customAttributeIndex: Int = 0
}

class EventRow {
    var nameIndex: Int = 0
    var typeIndex: Int = 0
    var add: Int = 0
    var remove: Int = 0
    var raise: Int = 0
    var token: Long = 0
    var customAttributeIndex: Int = 0
}

class GenericParamRow {
    var ownerIndex: Int = 0
    var nameIndex: Int = 0
    var constraintsStart: Int = 0
    var constraintsCount: Int = 0
    var num: Int = 0
    var flags: Int = 0
}

class GenericContainerRow {
    var ownerIndex: Int = 0
    var typeArgc: Int = 0
    var isMethod: Int = 0
    var genericParameterStart: Int = 0
}

class InterfaceOffsetRow {
    var interfaceTypeIndex: Int = 0
    var offset: Int = 0
}

class ImageRow(val raw: LongArray) {
    var nameIndex: Int = 0
    var assemblyIndex: Int = 0
    var typeStart: Int = 0
    var typeCount: Int = 0
    var exportedTypeStart: Int = 0
    var exportedTypeCount: Int = 0
    var entryPointIndex: Int = 0
    var token: Int = 0
    var customAttributeStart: Int = 0
    var customAttributeCount: Int = 0
}

class AssemblyRow {
    var imageIndex: Int = 0
    var token: Long = 0
    var referencedAssemblyStart: Long = 0
    var referencedAssemblyCount: Int = 0
}

class FieldRefRow {
    var typeIndex: Int = 0
    var fieldIndex: Int = 0
}

class FieldDefaultRow {
    var fieldIndex: Int = 0
    var typeIndex: Int = 0
    var dataIndex: Int = 0
}

class ParamDefaultRow {
    var parameterIndex: Int = 0
    var typeIndex: Int = 0
    var dataIndex: Int = 0
}

class AttributeDataRangeRow {
    var token: Int = 0
    var startOffset: Long = 0
}

class AttributeTypeRangeRow {
    var token: Int = 0
    var start: Long = 0
    var count: Long = 0
}

class Metadata(val data: ByteArray, version: Double? = null) {

    companion object {
        const val MAGIC = 0xFAB11BAFL

        val V38_SECTIONS = listOf(
            "stringLiterals", "stringLiteralData", "strings", "events", "properties",
            "methods", "parameterDefaultValues", "fieldDefaultValues",
            "fieldAndParameterDefaultValueData", "fieldMarshaledSizes",
            "parameters", "fields", "genericParameters", "genericParameterConstraints",
            "genericContainers", "nestedTypes", "interfaces", "vtableMethods",
            "interfaceOffsets", "typeDefinitions", "images", "assemblies", "fieldRefs",
            "referencedAssemblies", "attributeData", "attributeDataRanges",
            "unresolvedIndirectCallParameterTypes",
            "unresolvedIndirectCallParameterRanges",
            "windowsRuntimeTypeNames", "windowsRuntimeStrings",
            "exportedTypeDefinitions",
        )

        val ALL_TABLES = listOf(
            "stringLiteral", "stringLiteralData", "string", "events", "properties",
            "methods", "parameterDefaultValues", "fieldDefaultValues",
            "fieldAndParameterDefaultValueData", "fieldMarshaledSizes",
            "parameters", "fields", "genericParameters", "genericParameterConstraints",
            "genericContainers", "nestedTypes", "interfaces", "vtableMethods",
            "interfaceOffsets", "typeDefinitions", "rgctxEntries", "images",
            "assemblies", "metadataUsageLists", "metadataUsagePairs", "fieldRefs",
            "referencedAssemblies", "attributesInfo", "attributeTypes",
            "attributeData", "attributeDataRange",
            "unresolvedVirtualCallParameterTypes", "unresolvedVirtualCallParameterRanges",
            "windowsRuntimeTypeNames", "windowsRuntimeStrings",
            "exportedTypeDefinitions",
        )
    }

    val header: LinkedHashMap<String, Long>
    val refinedVersion: Double
    val sections: Map<String, Triple<Long, Long, Long>>?

    val strings = ArrayList<String>()
    val stringLiterals = ArrayList<String>()
    val typeDefs = ArrayList<TypeDefRow>()
    val methods = ArrayList<MethodDefRow>()
    val fields = ArrayList<FieldRow>()
    val params = ArrayList<ParamRow>()
    val properties = ArrayList<PropertyRow>()
    val events = ArrayList<EventRow>()
    val genericParams = ArrayList<GenericParamRow>()
    val genericContainers = ArrayList<GenericContainerRow>()
    val nestedTypes = ArrayList<Int>()
    val interfaces = ArrayList<Int>()
    val interfaceOffsets = ArrayList<InterfaceOffsetRow>()
    val images = ArrayList<ImageRow>()
    val assemblies = ArrayList<AssemblyRow>()
    val fieldsRefs = ArrayList<FieldRefRow>()
    val fieldDefaults = ArrayList<FieldDefaultRow>()
    val paramDefaults = ArrayList<ParamDefaultRow>()
    val usageLists = ArrayList<LongArray>()
    val usagePairs = ArrayList<LongArray>()
    val attributeDataRanges = ArrayList<AttributeDataRangeRow>()
    val attributeTypeRanges = ArrayList<AttributeTypeRangeRow>()
    val attributeTypes = ArrayList<Int>()
    val attrTokenToIndex: HashMap<Pair<Int, Int>, Int>? = null

    val byvalToName = HashMap<Long, String>()
    val byrefToName = HashMap<Long, String>()
    private val methodsByTd = HashMap<Int, MutableList<MethodDefRow>>()

    var typeRegionOffset: Int? = null
    var il2cppTypeSize: Int = 0
    private var _tdSize: Int = 0
    private var _imSize: Int = 0
    private val idxSizes = HashMap<Char, Int>().apply {
        put('T', 4); put('D', 4); put('G', 4); put('P', 4)
    }
    private val stringCache = HashMap<Int, String>()

    init {
        val h = parseHeader(data, version)
        header = h.header
        refinedVersion = h.refinedVersion
        sections = h.sections
        val v = refinedVersion
        il2cppTypeSize = if (v >= 31.0) 16 else 12
        _tdSize = typeDefSize(v)
        _imSize = imageSize(v)
        if (v >= 38.0 && h.sections != null) {
            val pcount = h.sections["parameters"]?.third ?: 0
            if (pcount > 0) {
                val typeIndexSize = ((h.sections["parameters"]?.second ?: 0) / pcount) - 8
                if (typeIndexSize in 1..4) idxSizes['T'] = typeIndexSize.toInt()
            }
            idxSizes['D'] = getIndexSize((h.sections["typeDefinitions"]?.third ?: 0).toInt())
            idxSizes['G'] = getIndexSize((h.sections["genericContainers"]?.third ?: 0).toInt())
            idxSizes['P'] = getIndexSize((h.sections["parameters"]?.third ?: 0).toInt())
        }
        parse()
        locateTypeRegion()
    }

    // ------------------------------------------------------------------
    // low-level helpers
    // ------------------------------------------------------------------

    private class HeaderResult(
        val header: LinkedHashMap<String, Long>,
        val refinedVersion: Double,
        val sections: Map<String, Triple<Long, Long, Long>>?,
    )

    private fun parseHeader(data: ByteArray, version: Double?): HeaderResult {
        if (data.size < 8) throw MetaError("file too small to be global-metadata.dat")
        var sanity = u32(data, 0)
        if (sanity != MAGIC) throw MetaError("bad magic 0x%08X - file may be protected/encrypted" .format(sanity))
        var ver = (if (version != null) version else u32(data, 4).toDouble()).toLong()
        if (ver >= 38) {
            if (data.size < 8 + V38_SECTIONS.size * 12) {
                throw MetaError("file too small for v$ver header (${data.size} bytes)")
            }
            val out = LinkedHashMap<String, Long>()
            out["sanity"] = sanity
            out["version"] = ver
            val secs = LinkedHashMap<String, Triple<Long, Long, Long>>()
            for (i in V38_SECTIONS.indices) {
                secs[V38_SECTIONS[i]] = Triple(u32(data, 8 + i * 12), u32(data, 8 + i * 12 + 4), u32(data, 8 + i * 12 + 8))
            }
            return HeaderResult(out, ver.toDouble(), secs)
        }
        val rv = refineVersion(data, ver.toInt())
        val fields = headerFields(rv)
        if (data.size < fields.size * 4) {
            throw MetaError("file too small for v$rv header (${data.size} bytes)")
        }
        val out = LinkedHashMap<String, Long>()
        for (i in fields.indices) out[fields[i]] = u32(data, i * 4)
        return HeaderResult(out, rv, null)
    }

    private fun u32(d: ByteArray, off: Int): Long =
        ((d[off].toInt() and 0xFF).toLong()
            or ((d[off + 1].toInt() and 0xFF).toLong() shl 8)
            or ((d[off + 2].toInt() and 0xFF).toLong() shl 16)
            or ((d[off + 3].toInt() and 0xFF).toLong() shl 24)) and 0xFFFFFFFFL

    private fun i32(d: ByteArray, off: Int): Int =
        (d[off].toInt() and 0xFF) or ((d[off + 1].toInt() and 0xFF) shl 8) or
            ((d[off + 2].toInt() and 0xFF) shl 16) or (d[off + 3].toInt() shl 24)

    private fun u16(d: ByteArray, off: Int): Int =
        (d[off].toInt() and 0xFF) or ((d[off + 1].toInt() and 0xFF) shl 8)

    private fun i16(d: ByteArray, off: Int): Int {
        val u = u16(d, off)
        return if (u >= 0x8000) u - 0x10000 else u
    }

    private fun getIndexSize(count: Int): Int =
        if (count <= 0xFF) 1 else if (count <= 0xFFFF) 2 else 4

    // ------------------------------------------------------------------
    // layouts (mirror dump_metadata.py header_fields / *_layout)
    // ------------------------------------------------------------------

    private fun headerFields(version: Double): List<String> {
        val v = version.toLong()
        val fields = mutableListOf("sanity", "version")
        for (t in listOf(
            "stringLiteral", "stringLiteralData", "string", "events", "properties",
            "methods", "parameterDefaultValues", "fieldDefaultValues",
            "fieldAndParameterDefaultValueData", "fieldMarshaledSizes",
            "parameters", "fields", "genericParameters", "genericParameterConstraints",
            "genericContainers", "nestedTypes", "interfaces", "vtableMethods",
            "interfaceOffsets", "typeDefinitions",
        )) {
            fields += listOf(t + "Offset", t + "Size")
        }
        if (version <= 24.1) fields += listOf("rgctxEntriesOffset", "rgctxEntriesCount")
        fields += listOf("imagesOffset", "imagesSize", "assembliesOffset", "assembliesSize")
        if (v in 19..24) fields += listOf(
            "metadataUsageListsOffset", "metadataUsageListsCount",
            "metadataUsagePairsOffset", "metadataUsagePairsCount",
        )
        if (v >= 19) fields += listOf("fieldRefsOffset", "fieldRefsSize")
        if (v >= 20) fields += listOf("referencedAssembliesOffset", "referencedAssembliesSize")
        if (v in 21..27) fields += listOf(
            "attributesInfoOffset", "attributesInfoCount",
            "attributeTypesOffset", "attributeTypesCount",
        )
        if (v >= 29) fields += listOf(
            "attributeDataOffset", "attributeDataSize",
            "attributeDataRangeOffset", "attributeDataRangeSize",
        )
        if (v >= 22) fields += listOf(
            "unresolvedVirtualCallParameterTypesOffset", "unresolvedVirtualCallParameterTypesSize",
            "unresolvedVirtualCallParameterRangesOffset", "unresolvedVirtualCallParameterRangesSize",
        )
        if (v >= 23) fields += listOf("windowsRuntimeTypeNamesOffset", "windowsRuntimeTypeNamesSize")
        if (v >= 27) fields += listOf("windowsRuntimeStringsOffset", "windowsRuntimeStringsSize")
        if (v >= 24) fields += listOf("exportedTypeDefinitionsOffset", "exportedTypeDefinitionsSize")
        return fields
    }

    private fun typeDefLayoutNames(v: Double): List<String> {
        val names = mutableListOf("nameIndex", "namespaceIndex")
        if (v <= 24.0) names.add("customAttributeIndex")
        names.add("byvalTypeIndex")
        if (v <= 24.5) names.add("byrefTypeIndex")
        names.addAll(listOf("declaringTypeIndex", "parentIndex", "elementTypeIndex"))
        if (v <= 24.1) names.addAll(listOf("rgctxStartIndex", "rgctxCount"))
        names.add("genericContainerIndex")
        if (v <= 22.0) names.addAll(listOf("delegateWrapperFromManagedToNativeIndex", "marshalingFunctionsIndex"))
        if (v in 21.0..22.0) names.addAll(listOf("ccwFunctionIndex", "guidIndex"))
        names.add("flags")
        names.addAll(listOf(
            "fieldStart", "methodStart", "eventStart", "propertyStart",
            "nestedTypesStart", "interfacesStart", "vtableStart", "interfaceOffsetsStart",
        ))
        names.addAll(listOf(
            "method_count", "property_count", "field_count", "event_count",
            "nested_type_count", "vtable_count", "interfaces_count", "interface_offsets_count",
        ))
        names.addAll(listOf("bitfield", "token"))
        return names
    }

    private fun methodDefLayoutNames(v: Double): List<String> {
        val names = mutableListOf("nameIndex", "declaringType", "returnType")
        if (v >= 31.0) names.add("returnParameterToken")
        names.add("parameterStart")
        if (v <= 24.0) names.add("customAttributeIndex")
        names.add("genericContainerIndex")
        if (v <= 24.1) names.addAll(listOf(
            "methodIndex", "invokerIndex", "delegateWrapperIndex", "rgctxStartIndex", "rgctxCount",
        ))
        names.addAll(listOf("token", "flags", "iflags", "slot", "parameterCount"))
        return names
    }

    private fun imageLayoutNames(v: Double): List<String> {
        val names = mutableListOf("nameIndex", "assemblyIndex", "typeStart", "typeCount")
        if (v >= 24.0) names.addAll(listOf("exportedTypeStart", "exportedTypeCount"))
        names.add("entryPointIndex")
        if (v >= 19.0) names.add("token")
        if (v >= 24.1) names.addAll(listOf("customAttributeStart", "customAttributeCount"))
        return names
    }

    private fun typeDefSize(v: Double): Int {
        val names = typeDefLayoutNames(v)
        return (names.size - 10) * 4 + 8 * 2 + 8
    }

    private fun methodDefSize(v: Double): Int {
        val names = methodDefLayoutNames(v)
        return (names.size - 5) * 4 + 4 + 4 * 2
    }

    private fun imageSize(v: Double): Int = imageLayoutNames(v).size * 4

    private fun refineVersion(data: ByteArray, ver: Int): Double {
        if (ver == 24) {
            val stringLitOff = u32(data, 8)
            if (stringLitOff == 264L) {
                return 24.2
            }
            val fields = headerFields(24.0)
            val out = HashMap<String, Long>()
            for (i in fields.indices) {
                if (i * 4 + 4 <= data.size) out[fields[i]] = u32(data, i * 4)
            }
            val imgCount = ((out["imagesSize"] ?: 0) / imageSize(24.0)).toInt()
            if (imageTokens(data, (out["imagesOffset"] ?: 0).toInt(), imgCount).any { it != 1L }) {
                return 24.1
            }
        }
        if (ver == 24) {
            // fall through handled below by 24.2 branch? no: mirror Python exactly
        }
        var rv = ver.toDouble()
        if (rv == 24.2) {
            val fields = headerFields(24.2)
            val out = HashMap<String, Long>()
            for (i in fields.indices) {
                if (i * 4 + 4 <= data.size) out[fields[i]] = u32(data, i * 4)
            }
            val imgCount = ((out["imagesSize"] ?: 0) / imageSize(24.2)).toInt()
            if ((out["assembliesSize"] ?: 0) / 68 < imgCount) {
                rv = 24.4
            }
        } else if (rv == 24.1) {
            val fields = headerFields(24.1)
            val out = HashMap<String, Long>()
            for (i in fields.indices) {
                if (i * 4 + 4 <= data.size) out[fields[i]] = u32(data, i * 4)
            }
            val imgCount = ((out["imagesSize"] ?: 0) / imageSize(24.1)).toInt()
            if ((out["assembliesSize"] ?: 0) / 64 == imgCount.toLong()) {
                rv = 24.4
            }
        }
        return rv
    }

    private fun imageTokens(data: ByteArray, offset: Int, count: Int): List<Long> {
        val layout = imageLayoutNames(24.0)
        val tokenIdx = layout.indexOf("token")
        if (tokenIdx < 0) return emptyList()
        val tokOff = tokenIdx * 4
        val toks = ArrayList<Long>()
        for (i in 0 until minOf(count, 8)) {
            val base = offset + i * imageSize(24.0)
            if (base + tokOff + 4 <= data.size) toks.add(u32(data, base + tokOff))
        }
        return toks
    }

    // ------------------------------------------------------------------
    // version-aware table helpers
    // ------------------------------------------------------------------

    private fun secName(table: String): String {
        if (refinedVersion >= 38.0) {
            return when (table) {
                "stringLiteral" -> "stringLiterals"
                "string" -> "strings"
                "attributeDataRange" -> "attributeDataRanges"
                else -> table
            }
        }
        return table
    }

    fun sectionOffset(table: String): Long = secOff(table)

    private fun secOff(table: String): Long {
        val v = refinedVersion
        return if (v >= 38.0) sections?.get(secName(table))?.first ?: 0L
        else header.getOrDefault(table + "Offset", 0L)
    }

    fun sectionSize(table: String): Long = secSize(table)

    private fun secSize(table: String): Long {
        val v = refinedVersion
        return if (v >= 38.0) sections?.get(secName(table))?.second ?: 0L
        else header.getOrDefault(table + "Size", header.getOrDefault(table + "Count", 0L))
    }

    private fun secCount(table: String): Long {
        val v = refinedVersion
        return if (v >= 38.0) sections?.get(secName(table))?.third ?: 0L else 0L
    }

    private fun fmtSize(fmt: Char): Int {
        idxSizes[fmt]?.let { return it }
        return when (fmt) {
            'I', 'i' -> 4
            'H', 'h' -> 2
            'B' -> 1
            else -> throw IllegalArgumentException("bad fmt $fmt")
        }
    }

    private fun fmtRead(fmt: Char, off: Int): Long {
        if (idxSizes.containsKey(fmt)) {
            val size = idxSizes.getValue(fmt)
            return when (size) {
                1 -> {
                    val v = data[off].toInt() and 0xFF
                    if (v == 0xFF) -1L else v.toLong()
                }
                2 -> {
                    val v = u16(data, off)
                    if (v == 0xFFFF) -1L else v.toLong()
                }
                else -> {
                    val v = u32(data, off)
                    if (v == 0xFFFFFFFFL) -1L else v
                }
            }
        }
        return when (fmt) {
            'I' -> u32(data, off)
            'i' -> i32(data, off).toLong()
            'H' -> u16(data, off).toLong()
            'h' -> i16(data, off).toLong()
            'B' -> (data[off].toInt() and 0xFF).toLong()
            else -> throw IllegalArgumentException("bad fmt $fmt")
        }
    }

    private fun readFields(off: Int, spec: List<Pair<String, Char>>): LongArray? {
        var size = 0
        for ((_, f) in spec) size += fmtSize(f)
        if (off < 0 || off + size > data.size) return null
        val out = LongArray(spec.size)
        var cur = off
        for (i in spec.indices) {
            out[i] = fmtRead(spec[i].second, cur)
            cur += fmtSize(spec[i].second)
        }
        return out
    }

    private fun tabOff(table: String): Int = secOff(table).toInt()

    private fun elemSize(table: String): Int {
        val v = refinedVersion
        val fixed = mapOf(
            "stringLiteral" to (if (v >= 35.0) 4 else 8),
            "stringLiteralData" to 1,
            "string" to 4,
            "parameterDefaultValues" to 12,
            "fieldDefaultValues" to 12,
            "fieldAndParameterDefaultValueData" to 1,
            "fieldMarshaledSizes" to 8,
            "parameters" to 12,
            "fields" to 12,
            "genericParameters" to 16,
            "genericParameterConstraints" to 4,
            "genericContainers" to 16,
            "nestedTypes" to 4,
            "interfaces" to 4,
            "vtableMethods" to 4,
            "interfaceOffsets" to 8,
            "rgctxEntries" to 8,
            "metadataUsageLists" to 8,
            "metadataUsagePairs" to 8,
            "fieldRefs" to 8,
            "referencedAssemblies" to 4,
            "attributeTypes" to 4,
            "attributeData" to 1,
            "attributeDataRange" to 8,
            "unresolvedVirtualCallParameterTypes" to 4,
            "unresolvedVirtualCallParameterRanges" to 8,
            "windowsRuntimeTypeNames" to 8,
            "windowsRuntimeStrings" to 4,
            "exportedTypeDefinitions" to 4,
        )
        fixed[table]?.let { return it }
        return when (table) {
            "events" -> if (v >= 24.1) 24 else 28
            "properties" -> if (v >= 24.1) 20 else 24
            "methods" -> methodDefSize(v)
            "typeDefinitions" -> typeDefSize(v)
            "images" -> imageSize(v)
            "assemblies" -> if (v >= 24.1) 16 else 12
            "attributesInfo" -> if (v >= 24.1) 12 else 8
            else -> 0
        }
    }

    private fun count(table: String): Int {
        if (refinedVersion >= 38.0) return secCount(table).toInt()
        val off = tabOff(table)
        val size = secSize(table)
        if (off <= 0 || size <= 0) return 0
        val elem = elemSize(table)
        return if (elem != 0) (size / elem).toInt() else 0
    }

    fun typeIndexSize(): Int = idxSizes['T'] ?: 4

    fun readString(index: Int): String {
        if (index < 0) return ""
        stringCache[index]?.let { return it }
        val base = secOff("string").toInt()
        val size = secSize("string").toInt()
        if (base <= 0 || size <= 0 || index >= size) return "<str:$index>"
        val pos = base + index
        var end = -1
        val limit = minOf(pos + 512, base + size)
        for (i in pos until limit) {
            if (data[i] == 0.toByte()) { end = i; break }
        }
        if (end == -1) end = limit
        val v = String(data, pos, end - pos, Charsets.UTF_8)
        stringCache[index] = v
        return v
    }

    fun readAllStrings(): List<String> {
        val out = ArrayList<String>()
        val base = secOff("string").toInt()
        val size = secSize("string").toInt()
        if (base <= 0 || size <= 0) return out
        var start = base
        val endBlob = base + size
        while (start < endBlob) {
            var end = -1
            for (i in start until endBlob) {
                if (data[i] == 0.toByte()) { end = i; break }
            }
            if (end == -1) {
                out.add(String(data, start, endBlob - start, Charsets.UTF_8))
                break
            }
            if (end > start) out.add(String(data, start, end - start, Charsets.UTF_8))
            start = end + 1
        }
        return out
    }

    // ------------------------------------------------------------------
    // table parsers
    // ------------------------------------------------------------------

    private fun typeDefSpec(v: Double): List<Pair<String, Char>> {
        val names = typeDefLayoutNames(v)
        val spec = ArrayList<Pair<String, Char>>(names.size)
        for (i in names.indices) {
            val kind = when {
                i < names.size - 10 -> 'i'
                i < names.size - 2 -> 'H'
                else -> 'I'
            }
            spec.add(names[i] to kind)
        }
        return spec
    }

    private fun methodDefSpec(v: Double): List<Pair<String, Char>> {
        val names = methodDefLayoutNames(v)
        val spec = ArrayList<Pair<String, Char>>(names.size)
        for (i in names.indices) {
            val kind = when {
                i < names.size - 5 -> 'i'
                i == names.size - 5 -> 'I'
                else -> 'H'
            }
            spec.add(names[i] to kind)
        }
        return spec
    }

    private fun setTypeDefField(r: TypeDefRow, name: String, v: Long) {
        when (name) {
            "nameIndex" -> r.nameIndex = v.toInt()
            "namespaceIndex" -> r.namespaceIndex = v.toInt()
            "customAttributeIndex" -> r.customAttributeIndex = v.toInt()
            "byvalTypeIndex" -> r.byvalTypeIndex = v.toInt()
            "byrefTypeIndex" -> r.byrefTypeIndex = v.toInt()
            "declaringTypeIndex" -> r.declaringTypeIndex = v.toInt()
            "parentIndex" -> r.parentIndex = v.toInt()
            "elementTypeIndex" -> r.elementTypeIndex = v.toInt()
            "rgctxStartIndex" -> r.rgctxStartIndex = v.toInt()
            "rgctxCount" -> r.rgctxCount = v.toInt()
            "genericContainerIndex" -> r.genericContainerIndex = v.toInt()
            "delegateWrapperFromManagedToNativeIndex" -> r.delegateWrapperFromManagedToNativeIndex = v.toInt()
            "marshalingFunctionsIndex" -> r.marshalingFunctionsIndex = v.toInt()
            "ccwFunctionIndex" -> r.ccwFunctionIndex = v.toInt()
            "guidIndex" -> r.guidIndex = v.toInt()
            "flags" -> r.flags = v.toInt()
            "fieldStart" -> r.fieldStart = v.toInt()
            "methodStart" -> r.methodStart = v.toInt()
            "eventStart" -> r.eventStart = v.toInt()
            "propertyStart" -> r.propertyStart = v.toInt()
            "nestedTypesStart" -> r.nestedTypesStart = v.toInt()
            "interfacesStart" -> r.interfacesStart = v.toInt()
            "vtableStart" -> r.vtableStart = v.toInt()
            "interfaceOffsetsStart" -> r.interfaceOffsetsStart = v.toInt()
            "method_count" -> r.methodCount = v.toInt()
            "property_count" -> r.propertyCount = v.toInt()
            "field_count" -> r.fieldCount = v.toInt()
            "event_count" -> r.eventCount = v.toInt()
            "nested_type_count" -> r.nestedTypeCount = v.toInt()
            "vtable_count" -> r.vtableCount = v.toInt()
            "interfaces_count" -> r.interfacesCount = v.toInt()
            "interface_offsets_count" -> r.interfaceOffsetsCount = v.toInt()
            "bitfield" -> r.bitfield = v
            "token" -> r.token = v
        }
    }

    private fun setMethodDefField(r: MethodDefRow, name: String, v: Long) {
        when (name) {
            "nameIndex" -> r.nameIndex = v.toInt()
            "declaringType" -> r.declaringType = v.toInt()
            "returnType" -> r.returnType = v.toInt()
            "returnParameterToken" -> r.returnParameterToken = v.toInt()
            "parameterStart" -> r.parameterStart = v.toInt()
            "customAttributeIndex" -> r.customAttributeIndex = v.toInt()
            "genericContainerIndex" -> r.genericContainerIndex = v.toInt()
            "methodIndex" -> r.methodIndex = v.toInt()
            "invokerIndex" -> r.invokerIndex = v.toInt()
            "delegateWrapperIndex" -> r.delegateWrapperIndex = v.toInt()
            "rgctxStartIndex" -> r.rgctxStartIndex = v.toInt()
            "rgctxCount" -> r.rgctxCount = v.toInt()
            "token" -> r.token = v
            "flags" -> r.flags = v.toInt()
            "iflags" -> r.iflags = v.toInt()
            "slot" -> r.slot = v.toInt()
            "parameterCount" -> r.parameterCount = v.toInt()
        }
    }

    private fun parse() {
        val v = refinedVersion

        // strings
        if (v >= 38.0) {
            val base = secOff("string").toInt()
            val size = secSize("string").toInt()
            if (base > 0 && size > 0) {
                val slice = data.copyOfRange(base, base + size)
                var start = 0
                while (start <= slice.size) {
                    var end = start
                    while (end < slice.size && slice[end] != 0.toByte()) end++
                    if (end < slice.size) {
                        strings.add(String(slice, start, end - start, Charsets.UTF_8))
                        start = end + 1
                    } else {
                        strings.add(String(slice, start, end - start, Charsets.UTF_8))
                        break
                    }
                }
            }
        } else {
            val sc = count("string")
            for (i in 0 until sc) strings.add(readString(i))
        }

        // string literals
        val slo = tabOff("stringLiteral")
        val slc = count("stringLiteral")
        val slbase = secOff("stringLiteralData").toInt()
        val slsize = secSize("stringLiteralData").toInt()
        if (v >= 35.0) {
            for (i in 0 until slc) {
                val di = if (slo > 0) fmtRead('i', slo + i * 4).toInt() else -1
                if (di < 0) break
                var nxt = slsize
                if (i + 1 < slc) nxt = fmtRead('i', slo + (i + 1) * 4).toInt()
                if (nxt < di || slbase + nxt > data.size) nxt = slsize
                if (slbase + di < 0 || slbase + di > data.size || slbase + nxt > data.size) continue
                stringLiterals.add(String(data, slbase + di, (slbase + nxt) - (slbase + di), Charsets.UTF_8))
            }
        } else {
            for (i in 0 until slc) {
                val off = slo + i * 8
                if (off < 0 || off + 8 > data.size) break
                val length = i32(data, off)
                val dataIndex = i32(data, off + 4)
                if (slbase + dataIndex < 0 || slbase + dataIndex + length > data.size) continue
                stringLiterals.add(String(data, slbase + dataIndex, length, Charsets.UTF_8))
            }
        }

        // type definitions
        val tdo = tabOff("typeDefinitions")
        val tdc = count("typeDefinitions")
        if (v >= 38.0) {
            val spec = listOf(
                "nameIndex" to 'i', "namespaceIndex" to 'i',
                "byvalTypeIndex" to 'T', "declaringTypeIndex" to 'T',
                "parentIndex" to 'T', "genericContainerIndex" to 'G',
                "flags" to 'i',
                "fieldStart" to 'i', "methodStart" to 'i', "eventStart" to 'i',
                "propertyStart" to 'i', "nestedTypesStart" to 'i',
                "interfacesStart" to 'i', "vtableStart" to 'i',
                "interfaceOffsetsStart" to 'i',
                "method_count" to 'H', "property_count" to 'H',
                "field_count" to 'H', "event_count" to 'H',
                "nested_type_count" to 'H', "vtable_count" to 'H',
                "interfaces_count" to 'H', "interface_offsets_count" to 'H',
                "bitfield" to 'i', "token" to 'i',
            )
            var stride = 0
            for ((_, f) in spec) stride += fmtSize(f)
            for (i in 0 until tdc) {
                val raw = readFields(tdo + i * stride, spec) ?: break
                val r = TypeDefRow(raw)
                for (j in spec.indices) setTypeDefField(r, spec[j].first, raw[j])
                r.index = i
                typeDefs.add(r)
            }
        } else {
            val spec = typeDefSpec(v)
            for (i in 0 until tdc) {
                val raw = readFields(tdo + i * _tdSize, spec) ?: break
                val r = TypeDefRow(raw)
                for (j in spec.indices) setTypeDefField(r, spec[j].first, raw[j])
                r.index = i
                typeDefs.add(r)
            }
        }

        // methods
        val mo = tabOff("methods")
        val mc = count("methods")
        if (v >= 38.0) {
            val spec = listOf(
                "nameIndex" to 'i', "declaringType" to 'D', "returnType" to 'T',
                "returnParameterToken" to 'i', "parameterStart" to 'P',
                "genericContainerIndex" to 'G', "token" to 'i',
                "flags" to 'H', "iflags" to 'H', "slot" to 'H',
                "parameterCount" to 'H',
            )
            var stride = 0
            for ((_, f) in spec) stride += fmtSize(f)
            for (i in 0 until mc) {
                val raw = readFields(mo + i * stride, spec) ?: break
                val r = MethodDefRow(raw)
                for (j in spec.indices) setMethodDefField(r, spec[j].first, raw[j])
                r.index = i
                methods.add(r)
            }
        } else {
            val spec = methodDefSpec(v)
            val mSize = methodDefSize(v)
            for (i in 0 until mc) {
                val raw = readFields(mo + i * mSize, spec) ?: break
                val r = MethodDefRow(raw)
                for (j in spec.indices) setMethodDefField(r, spec[j].first, raw[j])
                r.index = i
                methods.add(r)
            }
        }

        // fields
        val fo = tabOff("fields")
        val fc = count("fields")
        if (v >= 38.0) {
            val spec = listOf("nameIndex" to 'i', "typeIndex" to 'T', "token" to 'i')
            var stride = 0
            for ((_, f) in spec) stride += fmtSize(f)
            for (i in 0 until fc) {
                val raw = readFields(fo + i * stride, spec) ?: break
                val r = FieldRow()
                r.nameIndex = raw[0].toInt(); r.typeIndex = raw[1].toInt(); r.token = raw[2]
                fields.add(r)
            }
        } else {
            for (i in 0 until fc) {
                val off = fo + i * 12
                if (off < 0 || off + 12 > data.size) break
                val r = FieldRow()
                r.nameIndex = i32(data, off)
                r.typeIndex = i32(data, off + 4)
                r.token = u32(data, off + 8)
                fields.add(r)
            }
        }

        // parameters
        val po = tabOff("parameters")
        val pc = count("parameters")
        if (v >= 38.0) {
            val spec = listOf("nameIndex" to 'i', "token" to 'i', "typeIndex" to 'T')
            var stride = 0
            for ((_, f) in spec) stride += fmtSize(f)
            for (i in 0 until pc) {
                val raw = readFields(po + i * stride, spec) ?: break
                val r = ParamRow()
                r.nameIndex = raw[0].toInt(); r.token = raw[1]; r.typeIndex = raw[2].toInt()
                params.add(r)
            }
        } else {
            for (i in 0 until pc) {
                val off = po + i * 12
                if (off < 0 || off + 12 > data.size) break
                val r = ParamRow()
                r.nameIndex = i32(data, off)
                r.token = u32(data, off + 4)
                r.typeIndex = i32(data, off + 8)
                params.add(r)
            }
        }

        // properties
        val pro = tabOff("properties")
        val prc = count("properties")
        val pFmt: List<Char>
        var pSize: Int
        if (v >= 24.1) {
            pFmt = listOf('i', 'i', 'i', 'I', 'I'); pSize = 20
        } else {
            pFmt = listOf('i', 'i', 'i', 'I', 'i', 'I'); pSize = 24
        }
        for (i in 0 until prc) {
            val raw = readFields(pro + i * pSize, pFmt.mapIndexed { j, f -> "f$j" to f }) ?: break
            val r = PropertyRow()
            r.nameIndex = raw[0].toInt(); r.get = raw[1].toInt(); r.set = raw[2].toInt()
            r.attrs = raw[3]
            if (v >= 24.1) {
                r.token = raw[4]
            } else {
                r.customAttributeIndex = raw[4].toInt(); r.token = raw[5]
            }
            properties.add(r)
        }

        // events
        val eo = tabOff("events")
        val ec = count("events")
        var eSize: Int
        if (v >= 24.1) { eSize = 24 } else { eSize = 28 }
        for (i in 0 until ec) {
            if (eo + i * eSize < 0 || eo + i * eSize + eSize > data.size) break
            val off = eo + i * eSize
            val r = EventRow()
            r.nameIndex = i32(data, off)
            r.typeIndex = i32(data, off + 4)
            r.add = i32(data, off + 8)
            r.remove = i32(data, off + 12)
            r.raise = i32(data, off + 16)
            if (v >= 24.1) {
                r.token = u32(data, off + 20)
            } else {
                r.customAttributeIndex = i32(data, off + 20)
                r.token = u32(data, off + 24)
            }
            events.add(r)
        }

        // custom attributes
        val adro = tabOff("attributeDataRange")
        val adrc = count("attributeDataRange")
        if (adro > 0 && adrc > 0) {
            for (i in 0 until adrc) {
                if (adro + i * 8 < 0 || adro + i * 8 + 8 > data.size) break
                val r = AttributeDataRangeRow()
                r.token = i32(data, adro + i * 8)
                r.startOffset = u32(data, adro + i * 8 + 4)
                attributeDataRanges.add(r)
            }
        } else {
            val atro = tabOff("attributesInfo")
            val atrc = count("attributesInfo")
            if (atro > 0 && atrc > 0) {
                val aFmt: List<Char>
                var aSize: Int
                if (v >= 24.1) { aFmt = listOf('i', 'I', 'I'); aSize = 12 } else { aFmt = listOf('i', 'I'); aSize = 8 }
                for (i in 0 until atrc) {
                    val raw = readFields(atro + i * aSize, aFmt.mapIndexed { j, f -> "f$j" to f }) ?: break
                    val r = AttributeTypeRangeRow()
                    r.token = raw[0].toInt()
                    r.start = raw[1]
                    if (v >= 24.1) r.count = raw[2]
                    attributeTypeRanges.add(r)
                }
                val ato = tabOff("attributeTypes")
                val atc = count("attributeTypes")
                for (i in 0 until atc) {
                    if (ato + i * 4 + 4 > data.size || ato + i * 4 < 0) break
                    attributeTypes.add(i32(data, ato + i * 4))
                }
            }
        }

        // generic parameters
        val gpo = tabOff("genericParameters")
        val gpc = count("genericParameters")
        if (v >= 38.0) {
            val spec = listOf(
                "ownerIndex" to 'G', "nameIndex" to 'i',
                "constraintsStart" to 'h', "constraintsCount" to 'h',
                "num" to 'H', "flags" to 'H',
            )
            var stride = 0
            for ((_, f) in spec) stride += fmtSize(f)
            for (i in 0 until gpc) {
                val raw = readFields(gpo + i * stride, spec) ?: break
                val r = GenericParamRow()
                r.ownerIndex = raw[0].toInt(); r.nameIndex = raw[1].toInt()
                r.constraintsStart = raw[2].toInt(); r.constraintsCount = raw[3].toInt()
                r.num = raw[4].toInt(); r.flags = raw[5].toInt()
                genericParams.add(r)
            }
        } else {
            for (i in 0 until gpc) {
                if (gpo + i * 16 + 16 > data.size || gpo + i * 16 < 0) break
                val off = gpo + i * 16
                val r = GenericParamRow()
                r.ownerIndex = i32(data, off)
                r.nameIndex = i32(data, off + 4)
                r.constraintsStart = i16(data, off + 8)
                r.constraintsCount = i16(data, off + 10)
                r.num = u16(data, off + 12)
                r.flags = u16(data, off + 14)
                genericParams.add(r)
            }
        }

        // generic containers
        val gco = tabOff("genericContainers")
        val gcc = count("genericContainers")
        for (i in 0 until gcc) {
            if (gco + i * 16 + 16 > data.size || gco + i * 16 < 0) break
            val off = gco + i * 16
            val r = GenericContainerRow()
            r.ownerIndex = i32(data, off)
            r.typeArgc = i32(data, off + 4)
            r.isMethod = i32(data, off + 8)
            r.genericParameterStart = i32(data, off + 12)
            genericContainers.add(r)
        }

        // nested types
        val ntc = count("nestedTypes")
        val nto = tabOff("nestedTypes")
        if (nto > 0 && ntc > 0) {
            for (i in 0 until ntc) {
                if (nto + i * 4 + 4 > data.size) break
                nestedTypes.add(i32(data, nto + i * 4))
            }
        }

        // interfaces (v38+ only)
        if (v >= 38.0) {
            val ito = tabOff("interfaces")
            val itc = count("interfaces")
            val ts = idxSizes.getValue('T')
            for (i in 0 until itc) {
                interfaces.add(fmtRead('T', ito + i * ts).toInt())
            }
        }

        // interface offsets
        val ioo = tabOff("interfaceOffsets")
        val ioc = count("interfaceOffsets")
        if (v >= 38.0) {
            val spec = listOf("interfaceTypeIndex" to 'T', "offset" to 'i')
            var stride = 0
            for ((_, f) in spec) stride += fmtSize(f)
            for (i in 0 until ioc) {
                val raw = readFields(ioo + i * stride, spec) ?: break
                val r = InterfaceOffsetRow()
                r.interfaceTypeIndex = raw[0].toInt(); r.offset = raw[1].toInt()
                interfaceOffsets.add(r)
            }
        } else {
            for (i in 0 until ioc) {
                if (ioo + i * 8 + 8 > data.size || ioo + i * 8 < 0) break
                val r = InterfaceOffsetRow()
                r.interfaceTypeIndex = i32(data, ioo + i * 8)
                r.offset = i32(data, ioo + i * 8 + 4)
                interfaceOffsets.add(r)
            }
        }

        // images
        val imo = tabOff("images")
        val imc = count("images")
        if (v >= 38.0) {
            val spec = listOf(
                "nameIndex" to 'i', "assemblyIndex" to 'i', "typeStart" to 'D',
                "typeCount" to 'i', "exportedTypeStart" to 'D',
                "exportedTypeCount" to 'i', "entryPointIndex" to 'i',
                "token" to 'i', "customAttributeStart" to 'i',
                "customAttributeCount" to 'i',
            )
            var stride = 0
            for ((_, f) in spec) stride += fmtSize(f)
            for (i in 0 until imc) {
                val raw = readFields(imo + i * stride, spec) ?: break
                val r = ImageRow(raw)
                r.nameIndex = raw[0].toInt(); r.assemblyIndex = raw[1].toInt()
                r.typeStart = raw[2].toInt(); r.typeCount = raw[3].toInt()
                r.exportedTypeStart = raw[4].toInt(); r.exportedTypeCount = raw[5].toInt()
                r.entryPointIndex = raw[6].toInt(); r.token = raw[7].toInt()
                r.customAttributeStart = raw[8].toInt(); r.customAttributeCount = raw[9].toInt()
                images.add(r)
            }
        } else {
            val names = imageLayoutNames(v)
            for (i in 0 until imc) {
                val raw = readFields(imo + i * _imSize, names.map { it to 'i' }) ?: break
                val r = ImageRow(raw)
                r.nameIndex = raw[0].toInt(); r.assemblyIndex = raw[1].toInt()
                r.typeStart = raw[2].toInt(); r.typeCount = raw[3].toInt()
                var idx = 4
                if (v >= 24.0) { r.exportedTypeStart = raw[idx].toInt(); r.exportedTypeCount = raw[idx + 1].toInt(); idx += 2 }
                r.entryPointIndex = raw[idx].toInt(); idx += 1
                if (v >= 19.0) { r.token = raw[idx].toInt(); idx += 1 }
                if (v >= 24.1) { r.customAttributeStart = raw[idx].toInt(); r.customAttributeCount = raw[idx + 1].toInt() }
                images.add(r)
            }
        }

        // token -> attribute index per image (v>24)
        if (v > 24.0) {
            val map = HashMap<Pair<Int, Int>, Int>()
            for (img in images) {
                val start = img.customAttributeStart
                val cnt = img.customAttributeCount
                for (i in start until start + cnt) {
                    val tok = when {
                        i < attributeDataRanges.size -> attributeDataRanges[i].token
                        i < attributeTypeRanges.size -> attributeTypeRanges[i].token
                        else -> continue
                    }
                    map[img.token to tok] = i
                }
            }
            @Suppress("UNUSED_VARIABLE")
            val unused = map
        }

        // assemblies
        val ao = tabOff("assemblies")
        val ac = count("assemblies")
        if (v >= 38.0) {
            for (i in 0 until ac) {
                if (ao + i * 68 + 68 > data.size) break
                val off = ao + i * 68
                val r = AssemblyRow()
                r.imageIndex = i32(data, off)
                r.token = u32(data, off + 4)
                r.referencedAssemblyStart = u32(data, off + 12)
                r.referencedAssemblyCount = i32(data, off + 16)
                assemblies.add(r)
            }
        } else if (v >= 24.1) {
            for (i in 0 until ac) {
                if (ao + i * 16 + 16 > data.size) break
                val off = ao + i * 16
                val r = AssemblyRow()
                r.imageIndex = i32(data, off)
                r.token = u32(data, off + 4)
                r.referencedAssemblyStart = i32(data, off + 8).toLong()
                r.referencedAssemblyCount = i32(data, off + 12)
                assemblies.add(r)
            }
        } else {
            for (i in 0 until ac) {
                if (ao + i * 12 + 12 > data.size) break
                val off = ao + i * 12
                val r = AssemblyRow()
                r.imageIndex = i32(data, off)
                r.referencedAssemblyStart = i32(data, off + 4).toLong()
                r.referencedAssemblyCount = i32(data, off + 8)
                assemblies.add(r)
            }
        }

        // field refs
        val fro = tabOff("fieldRefs")
        val frc = count("fieldRefs")
        if (fro > 0 && frc > 0) {
            if (v >= 38.0) {
                val spec = listOf("typeIndex" to 'T', "fieldIndex" to 'i')
                var stride = 0
                for ((_, f) in spec) stride += fmtSize(f)
                for (i in 0 until frc) {
                    val raw = readFields(fro + i * stride, spec) ?: break
                    val r = FieldRefRow()
                    r.typeIndex = raw[0].toInt(); r.fieldIndex = raw[1].toInt()
                    fieldsRefs.add(r)
                }
            } else {
                for (i in 0 until frc) {
                    if (fro + i * 8 + 8 > data.size) break
                    val r = FieldRefRow()
                    r.typeIndex = i32(data, fro + i * 8)
                    r.fieldIndex = i32(data, fro + i * 8 + 4)
                    fieldsRefs.add(r)
                }
            }
        }

        // field default values
        val fdo = tabOff("fieldDefaultValues")
        val fdc = count("fieldDefaultValues")
        if (fdo > 0 && fdc > 0) {
            if (v >= 38.0) {
                val spec = listOf("fieldIndex" to 'i', "typeIndex" to 'T', "dataIndex" to 'i')
                var stride = 0
                for ((_, f) in spec) stride += fmtSize(f)
                for (i in 0 until fdc) {
                    val raw = readFields(fdo + i * stride, spec) ?: break
                    val r = FieldDefaultRow()
                    r.fieldIndex = raw[0].toInt(); r.typeIndex = raw[1].toInt(); r.dataIndex = raw[2].toInt()
                    fieldDefaults.add(r)
                }
            } else {
                for (i in 0 until fdc) {
                    if (fdo + i * 12 + 12 > data.size) break
                    val r = FieldDefaultRow()
                    r.fieldIndex = i32(data, fdo + i * 12)
                    r.typeIndex = i32(data, fdo + i * 12 + 4)
                    r.dataIndex = i32(data, fdo + i * 12 + 8)
                    fieldDefaults.add(r)
                }
            }
        }

        // parameter default values
        val pdo = tabOff("parameterDefaultValues")
        val pdc = count("parameterDefaultValues")
        if (pdo > 0 && pdc > 0) {
            if (v >= 38.0) {
                val spec = listOf("parameterIndex" to 'P', "typeIndex" to 'T', "dataIndex" to 'i')
                var stride = 0
                for ((_, f) in spec) stride += fmtSize(f)
                for (i in 0 until pdc) {
                    val raw = readFields(pdo + i * stride, spec) ?: break
                    val r = ParamDefaultRow()
                    r.parameterIndex = raw[0].toInt(); r.typeIndex = raw[1].toInt(); r.dataIndex = raw[2].toInt()
                    paramDefaults.add(r)
                }
            } else {
                for (i in 0 until pdc) {
                    if (pdo + i * 12 + 12 > data.size) break
                    val r = ParamDefaultRow()
                    r.parameterIndex = i32(data, pdo + i * 12)
                    r.typeIndex = i32(data, pdo + i * 12 + 4)
                    r.dataIndex = i32(data, pdo + i * 12 + 8)
                    paramDefaults.add(r)
                }
            }
        }

        // metadata usage lists / pairs (v19-24.5 only)
        val mlo = tabOff("metadataUsageLists")
        val mlc = count("metadataUsageLists")
        val mpo = tabOff("metadataUsagePairs")
        if (mlo != 0 && mlc != 0 && mpo != 0) {
            for (i in 0 until mlc) {
                if (mlo + i * 8 + 8 > data.size) break
                val start = u32(data, mlo + i * 8)
                val cnt = u32(data, mlo + i * 8 + 4)
                usageLists.add(longArrayOf(start, cnt))
            }
        }
        val mpc = count("metadataUsagePairs")
        for (i in 0 until mpc) {
            if (mpo + i * 8 + 8 > data.size) break
            usagePairs.add(longArrayOf(u32(data, mpo + i * 8), u32(data, mpo + i * 8 + 4)))
        }

        // type-index -> name maps
        for (td in typeDefs) {
            val ns = readString(td.namespaceIndex)
            val name = readString(td.nameIndex)
            val full = if (ns.isNotEmpty()) "$ns.$name" else name
            byvalToName[td.byvalTypeIndex.toLong()] = full
            if (td.byrefTypeIndex >= 0) byrefToName[td.byrefTypeIndex.toLong()] = full
        }

        // index methods by declaring type definition
        for (m in methods) {
            methodsByTd.getOrPut(m.declaringType) { ArrayList() }.add(m)
        }
    }

    // ------------------------------------------------------------------
    // type region + index decoding (v38+ style; used for name rendering)
    // ------------------------------------------------------------------

    private fun locateTypeRegion() {
        var maxEnd = 0L
        for (table in ALL_TABLES) {
            val off = secOff(table)
            val size = secSize(table)
            if (off > 0 && size > 0) maxEnd = maxOf(maxEnd, off + size)
        }
        if (maxEnd > 0 && maxEnd < data.size) typeRegionOffset = maxEnd.toInt()
    }

    private fun readTypeSlot(index: Int): Array<Long>? {
        val region = typeRegionOffset ?: return null
        if (index < 0) return null
        val off = region + index * il2cppTypeSize
        if (off + il2cppTypeSize > data.size) return null
        return if (refinedVersion >= 31.0) {
            arrayOf(
                u32(data, off), u32(data, off + 4), u32(data, off + 8),
                (data[off + 12].toInt() and 0xFF).toLong(),
                (data[off + 13].toInt() and 0xFF).toLong(),
                (data[off + 14].toInt() and 0xFF).toLong(),
            )
        } else {
            arrayOf(
                0xFFFFFFFFL, u32(data, off), u32(data, off + 4),
                (data[off + 8].toInt() and 0xFF).toLong(),
                (data[off + 9].toInt() and 0xFF).toLong(),
                (data[off + 10].toInt() and 0xFF).toLong(),
            )
        }
    }

    private fun elemIndex(t: Array<Long>): Long? {
        val ti = t[0]
        if (ti != 0xFFFFFFFFL) return ti
        val kind = t[1] and 3
        return if (kind == 0L) t[1] shr 2 else null
    }

    private fun klassIndex(t: Array<Long>): Long? {
        val v = refinedVersion
        if (v >= 31.0 || v <= 27.0) return t[1]
        val kind = t[1] and 3
        return if (kind == 1L) t[1] shr 2 else null
    }

    private val primitives = mapOf(
        0x01L to "void", 0x02L to "bool", 0x03L to "char", 0x04L to "sbyte",
        0x05L to "byte", 0x06L to "short", 0x07L to "ushort", 0x08L to "int",
        0x09L to "uint", 0x0AL to "long", 0x0BL to "ulong", 0x0CL to "float",
        0x0DL to "double", 0x0EL to "string", 0x16L to "System.TypedReference",
        0x17L to "IntPtr", 0x18L to "UIntPtr", 0x1AL to "object",
    )

    fun decodeTypeIndex(idx: Long, depth: Int = 0): String {
        if (idx == -1L || idx == 0xFFFFFFFFL || idx == 0x80000000L) return "void"
        if (depth > 8) return "<...>"
        byvalToName[idx]?.let { return it }
        byrefToName[idx]?.let { return it + "&" }
        val t = readTypeSlot(idx.toInt()) ?: return "<TypeIndex:$idx>"
        val code = t[3]
        primitives[code]?.let { return it }
        if (code == 0x11L || code == 0x12L) {
            val klass = klassIndex(t)
            if (klass != null && klass >= 0L && klass < typeDefs.size.toLong()) return typeDefName(klass)
            return "<class:${klass ?: "?"}>"
        }
        if (code == 0x0FL) {
            val e = elemIndex(t)
            return if (e != null) decodeTypeIndex(e, depth + 1) + "*" else "void*"
        }
        if (code == 0x10L) {
            val e = elemIndex(t)
            return if (e != null) decodeTypeIndex(e, depth + 1) + "&" else "void&"
        }
        if (code == 0x1DL) {
            val e = elemIndex(t)
            return if (e != null) decodeTypeIndex(e, depth + 1) + "[]" else "[]"
        }
        if (code == 0x14L) {
            val e = elemIndex(t)
            return if (e != null) decodeTypeIndex(e, depth + 1) + "[...]" else "[...]"
        }
        if (code == 0x15L) {
            val e = elemIndex(t)
            val base = if (e != null) decodeTypeIndex(e, depth + 1) else "<gen>"
            return base + "<...>"
        }
        if (code == 0x13L || code == 0x1CL) return "T${t[1] shr 2}"
        if (code == 0x19L) return "delegate*<>"
        return "<type:0x${code.toString(16).padStart(2, '0')}>"
    }

    fun typeIndexToName(idx: Long): String = decodeTypeIndex(idx)

    fun typeDefName(idx: Long): String {
        if (idx >= 0L && idx < typeDefs.size.toLong()) {
            val td = typeDefs[idx.toInt()]
            val ns = readString(td.namespaceIndex)
            val name = readString(td.nameIndex)
            return if (ns.isNotEmpty()) "$ns.$name" else name
        }
        return "<TypeDef:$idx>"
    }

    fun methodsFor(td: TypeDefRow): List<MethodDefRow> =
        methodsByTd[td.index] ?: emptyList()

    fun sha256Of(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    // Project a TypeDefRow onto the version's layout names in order, defaulting
    // missing keys to 0 — mirrors the oracle's canon(type_defs, layout) which
    // uses r.get(k, 0). v38+ rows omit elementTypeIndex, so it reads as 0 here.
    private fun typeDefValues(r: TypeDefRow): List<Long> =
        typeDefLayoutNames(refinedVersion).map { name ->
            when (name) {
                "nameIndex" -> r.nameIndex.toLong()
                "namespaceIndex" -> r.namespaceIndex.toLong()
                "customAttributeIndex" -> r.customAttributeIndex.toLong()
                "byvalTypeIndex" -> r.byvalTypeIndex.toLong()
                "byrefTypeIndex" -> r.byrefTypeIndex.toLong()
                "declaringTypeIndex" -> r.declaringTypeIndex.toLong()
                "parentIndex" -> r.parentIndex.toLong()
                "elementTypeIndex" -> r.elementTypeIndex.toLong()
                "rgctxStartIndex" -> r.rgctxStartIndex.toLong()
                "rgctxCount" -> r.rgctxCount.toLong()
                "genericContainerIndex" -> r.genericContainerIndex.toLong()
                "delegateWrapperFromManagedToNativeIndex" -> r.delegateWrapperFromManagedToNativeIndex.toLong()
                "marshalingFunctionsIndex" -> r.marshalingFunctionsIndex.toLong()
                "ccwFunctionIndex" -> r.ccwFunctionIndex.toLong()
                "guidIndex" -> r.guidIndex.toLong()
                "flags" -> r.flags.toLong()
                "fieldStart" -> r.fieldStart.toLong()
                "methodStart" -> r.methodStart.toLong()
                "eventStart" -> r.eventStart.toLong()
                "propertyStart" -> r.propertyStart.toLong()
                "nestedTypesStart" -> r.nestedTypesStart.toLong()
                "interfacesStart" -> r.interfacesStart.toLong()
                "vtableStart" -> r.vtableStart.toLong()
                "interfaceOffsetsStart" -> r.interfaceOffsetsStart.toLong()
                "method_count" -> r.methodCount.toLong()
                "property_count" -> r.propertyCount.toLong()
                "field_count" -> r.fieldCount.toLong()
                "event_count" -> r.eventCount.toLong()
                "nested_type_count" -> r.nestedTypeCount.toLong()
                "vtable_count" -> r.vtableCount.toLong()
                "interfaces_count" -> r.interfacesCount.toLong()
                "interface_offsets_count" -> r.interfaceOffsetsCount.toLong()
                "bitfield" -> r.bitfield
                "token" -> r.token
                else -> 0L
            }
        }

    // ------------------------------------------------------------------
    // conformance fingerprint (mirror dump_metadata.py Metadata::fingerprint)
    // ------------------------------------------------------------------

    fun fingerprint(): List<Pair<String, String>> {
        val v = refinedVersion
        val out = ArrayList<Pair<String, String>>()
        fun add(k: String, value: Any) {
            out.add(k to value.toString())
        }
        add("version", v.toInt())
        for (name in headerFields(v)) add("header.$name", header.getOrDefault(name, 0L))
        for (t in ALL_TABLES) add("count.$t", count(t))
        add("digest.strings",
            sha256Of(strings.joinToString("\u0000").toByteArray(Charsets.UTF_8)))
        add("digest.stringLiterals",
            sha256Of(stringLiterals.joinToString("\u0000").toByteArray(Charsets.UTF_8)))
        add("digest.typeDefs",
            sha256Of(typeDefs.joinToString("\n") { typeDefValues(it).joinToString(",") }.toByteArray(Charsets.UTF_8)))
        add("digest.methods",
            sha256Of(methods.joinToString("\n") { it.raw.joinToString(",") }.toByteArray(Charsets.UTF_8)))
        add("digest.fields",
            sha256Of(fields.joinToString("\n") { listOf(it.nameIndex, it.typeIndex, it.token).joinToString(",") }.toByteArray(Charsets.UTF_8)))
        add("digest.params",
            sha256Of(params.joinToString("\n") { listOf(it.nameIndex, it.token, it.typeIndex).joinToString(",") }.toByteArray(Charsets.UTF_8)))
        add("digest.properties",
            sha256Of(properties.joinToString("\n") {
                (if (v >= 24.1) listOf(it.nameIndex, it.get, it.set, it.attrs, it.token)
                else listOf(it.nameIndex, it.get, it.set, it.attrs, it.customAttributeIndex, it.token))
                    .joinToString(",")
            }.toByteArray(Charsets.UTF_8)))
        add("digest.events",
            sha256Of(events.joinToString("\n") {
                (if (v >= 24.1) listOf(it.nameIndex, it.typeIndex, it.add, it.remove, it.raise, it.token)
                else listOf(it.nameIndex, it.typeIndex, it.add, it.remove, it.raise, it.customAttributeIndex, it.token))
                    .joinToString(",")
            }.toByteArray(Charsets.UTF_8)))
        add("digest.genericParams",
            sha256Of(genericParams.joinToString("\n") {
                listOf(it.ownerIndex, it.nameIndex, it.constraintsStart, it.constraintsCount, it.num, it.flags)
                    .joinToString(",")
            }.toByteArray(Charsets.UTF_8)))
        add("digest.genericContainers",
            sha256Of(genericContainers.joinToString("\n") {
                listOf(it.ownerIndex, it.typeArgc, it.isMethod, it.genericParameterStart).joinToString(",")
            }.toByteArray(Charsets.UTF_8)))
        add("digest.interfaceOffsets",
            sha256Of(interfaceOffsets.joinToString("\n") {
                listOf(it.interfaceTypeIndex, it.offset).joinToString(",")
            }.toByteArray(Charsets.UTF_8)))
        add("digest.images",
            sha256Of(images.joinToString("\n") { it.raw.joinToString(",") }.toByteArray(Charsets.UTF_8)))
        add("digest.assemblies",
            sha256Of(assemblies.joinToString("\n") {
                if (v >= 24.1) listOf(it.imageIndex, it.token, it.referencedAssemblyStart, it.referencedAssemblyCount).joinToString(",")
                else listOf(it.imageIndex, it.referencedAssemblyStart, it.referencedAssemblyCount).joinToString(",")
            }.toByteArray(Charsets.UTF_8)))
        add("digest.nestedTypes",
            sha256Of(nestedTypes.joinToString("\n").toByteArray(Charsets.UTF_8)))
        return out
    }
}
