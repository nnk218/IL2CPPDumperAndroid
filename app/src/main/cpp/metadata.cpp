#include "metadata.h"

#include <algorithm>
#include <cstdio>
#include <cstring>

#include "sha256.h"
#include "utf8.h"

namespace il2cpp {

const std::vector<std::string> Metadata::V38_SECTIONS = {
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
};

const std::vector<std::string> Metadata::ALL_TABLES = {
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
};

namespace {

// Kotlin Double.toString() for version numbers (e.g. 24.1 -> "24.1", 27.0 -> "27.0").
std::string fmtDouble(double v) {
    std::string s = std::to_string(v);
    while (s.size() > 1 && s.back() == '0') s.pop_back();
    if (!s.empty() && s.back() == '.') s.pop_back();
    return s;
}

void setTypeDefField(TypeDefRow& r, const std::string& name, uint64_t v) {
    int iv = (int)(int64_t)v;  // Kotlin Long.toInt() truncates to low 32 bits
    if (name == "nameIndex") r.nameIndex = iv;
    else if (name == "namespaceIndex") r.namespaceIndex = iv;
    else if (name == "customAttributeIndex") r.customAttributeIndex = iv;
    else if (name == "byvalTypeIndex") r.byvalTypeIndex = iv;
    else if (name == "byrefTypeIndex") r.byrefTypeIndex = iv;
    else if (name == "declaringTypeIndex") r.declaringTypeIndex = iv;
    else if (name == "parentIndex") r.parentIndex = iv;
    else if (name == "elementTypeIndex") r.elementTypeIndex = iv;
    else if (name == "rgctxStartIndex") r.rgctxStartIndex = iv;
    else if (name == "rgctxCount") r.rgctxCount = iv;
    else if (name == "genericContainerIndex") r.genericContainerIndex = iv;
    else if (name == "delegateWrapperFromManagedToNativeIndex") r.delegateWrapperFromManagedToNativeIndex = iv;
    else if (name == "marshalingFunctionsIndex") r.marshalingFunctionsIndex = iv;
    else if (name == "ccwFunctionIndex") r.ccwFunctionIndex = iv;
    else if (name == "guidIndex") r.guidIndex = iv;
    else if (name == "flags") r.flags = iv;
    else if (name == "fieldStart") r.fieldStart = iv;
    else if (name == "methodStart") r.methodStart = iv;
    else if (name == "eventStart") r.eventStart = iv;
    else if (name == "propertyStart") r.propertyStart = iv;
    else if (name == "nestedTypesStart") r.nestedTypesStart = iv;
    else if (name == "interfacesStart") r.interfacesStart = iv;
    else if (name == "vtableStart") r.vtableStart = iv;
    else if (name == "interfaceOffsetsStart") r.interfaceOffsetsStart = iv;
    else if (name == "method_count") r.methodCount = iv;
    else if (name == "property_count") r.propertyCount = iv;
    else if (name == "field_count") r.fieldCount = iv;
    else if (name == "event_count") r.eventCount = iv;
    else if (name == "nested_type_count") r.nestedTypeCount = iv;
    else if (name == "vtable_count") r.vtableCount = iv;
    else if (name == "interfaces_count") r.interfacesCount = iv;
    else if (name == "interface_offsets_count") r.interfaceOffsetsCount = iv;
    else if (name == "bitfield") r.bitfield = v;
    else if (name == "token") r.token = v;
}

void setMethodDefField(MethodDefRow& r, const std::string& name, uint64_t v) {
    int iv = (int)(int64_t)v;
    if (name == "nameIndex") r.nameIndex = iv;
    else if (name == "declaringType") r.declaringType = iv;
    else if (name == "returnType") r.returnType = iv;
    else if (name == "returnParameterToken") r.returnParameterToken = iv;
    else if (name == "parameterStart") r.parameterStart = iv;
    else if (name == "customAttributeIndex") r.customAttributeIndex = iv;
    else if (name == "genericContainerIndex") r.genericContainerIndex = iv;
    else if (name == "methodIndex") r.methodIndex = iv;
    else if (name == "invokerIndex") r.invokerIndex = iv;
    else if (name == "delegateWrapperIndex") r.delegateWrapperIndex = iv;
    else if (name == "rgctxStartIndex") r.rgctxStartIndex = iv;
    else if (name == "rgctxCount") r.rgctxCount = iv;
    else if (name == "token") r.token = v;
    else if (name == "flags") r.flags = iv;
    else if (name == "iflags") r.iflags = iv;
    else if (name == "slot") r.slot = iv;
    else if (name == "parameterCount") r.parameterCount = iv;
}

}  // namespace

Metadata::Metadata(const std::vector<uint8_t>& d, double version) : data(d) {
    if (data.size() < 8) throw MetaError("file too small to be global-metadata.dat");
    uint32_t sanity = u32(0);
    if (sanity != MAGIC) {
        char buf[64];
        snprintf(buf, sizeof(buf), "bad magic 0x%08X - file may be protected/encrypted", sanity);
        throw MetaError(buf);
    }
    long long ver = (version != -1.0) ? (long long)version : (long long)(double)u32(4);
    if (ver >= 38) {
        if (data.size() < 8 + V38_SECTIONS.size() * 12) {
            throw MetaError("file too small for v" + std::to_string(ver) + " header (" +
                            std::to_string(data.size()) + " bytes)");
        }
        header["sanity"] = sanity;
        header["version"] = (uint64_t)ver;
        for (size_t i = 0; i < V38_SECTIONS.size(); i++) {
            int b = 8 + (int)i * 12;
            sections[V38_SECTIONS[i]] = {u32(b), u32(b + 4), u32(b + 8)};
        }
        refinedVersion = (double)ver;
    } else {
        double rv = refineVersion((int)ver);
        auto fields = headerFields(rv);
        if (data.size() < fields.size() * 4) {
            throw MetaError("file too small for v" + fmtDouble(rv) + " header (" +
                            std::to_string(data.size()) + " bytes)");
        }
        for (size_t i = 0; i < fields.size(); i++) header[fields[i]] = u32((int)(i * 4));
        refinedVersion = rv;
    }

    double v = refinedVersion;
    il2cppTypeSize = (v >= 31.0) ? 16 : 12;
    _tdSize = typeDefSize(v);
    _imSize = imageSize(v);
    idxSizes['T'] = 4;
    idxSizes['D'] = 4;
    idxSizes['G'] = 4;
    idxSizes['P'] = 4;
    if (v >= 38.0) {
        auto pit = sections.find("parameters");
        if (pit != sections.end() && pit->second[2] > 0) {
            int typeIndexSize = (int)(pit->second[1] / pit->second[2]) - 8;
            if (typeIndexSize >= 1 && typeIndexSize <= 4) idxSizes['T'] = typeIndexSize;
        }
        auto dit = sections.find("typeDefinitions");
        if (dit != sections.end()) idxSizes['D'] = getIndexSize((int)dit->second[2]);
        auto git = sections.find("genericContainers");
        if (git != sections.end()) idxSizes['G'] = getIndexSize((int)git->second[2]);
        idxSizes['P'] = getIndexSize((int)pit->second[2]);
    }

    parse();
    locateTypeRegion();
}

uint32_t Metadata::u32(int off) const {
    return (uint32_t)data[off] |
           (uint32_t)data[off + 1] << 8 |
           (uint32_t)data[off + 2] << 16 |
           (uint32_t)data[off + 3] << 24;
}

int32_t Metadata::i32(int off) const { return (int32_t)u32(off); }

uint16_t Metadata::u16(int off) const {
    return (uint16_t)((uint16_t)data[off] | (uint16_t)data[off + 1] << 8);
}

int16_t Metadata::i16(int off) const { return (int16_t)u16(off); }

int Metadata::getIndexSize(int count) const {
    return count <= 0xFF ? 1 : (count <= 0xFFFF ? 2 : 4);
}

int Metadata::fmtSize(char fmt) const {
    auto it = idxSizes.find(fmt);
    if (it != idxSizes.end()) return it->second;
    switch (fmt) {
        case 'I': case 'i': return 4;
        case 'H': case 'h': return 2;
        case 'B': return 1;
        default: throw std::invalid_argument(std::string("bad fmt ") + fmt);
    }
}

long long Metadata::fmtRead(char fmt, int off) const {
    auto it = idxSizes.find(fmt);
    if (it != idxSizes.end()) {
        int size = it->second;
        if (size == 1) {
            uint8_t v = data[off];
            return v == 0xFF ? -1 : (long long)v;
        }
        if (size == 2) {
            uint16_t v = u16(off);
            return v == 0xFFFF ? -1 : (long long)v;
        }
        uint32_t v = u32(off);
        return v == 0xFFFFFFFF ? -1 : (long long)v;
    }
    switch (fmt) {
        case 'I': return (long long)u32(off);
        case 'i': return (long long)i32(off);
        case 'H': return (long long)u16(off);
        case 'h': return (long long)i16(off);
        case 'B': return (long long)(data[off] & 0xFF);
        default: throw std::invalid_argument(std::string("bad fmt ") + fmt);
    }
}

std::optional<std::vector<uint64_t>> Metadata::readFields(
    int off, const std::vector<std::pair<std::string, char>>& spec) const {
    int size = 0;
    for (const auto& p : spec) size += fmtSize(p.second);
    if (off < 0 || (long long)off + size > (long long)data.size()) return std::nullopt;
    std::vector<uint64_t> out;
    out.reserve(spec.size());
    int cur = off;
    for (const auto& p : spec) {
        out.push_back((uint64_t)fmtRead(p.second, cur));
        cur += fmtSize(p.second);
    }
    return out;
}

std::string Metadata::secName(const std::string& table) const {
    if (refinedVersion >= 38.0) {
        if (table == "stringLiteral") return "stringLiterals";
        if (table == "string") return "strings";
        if (table == "attributeDataRange") return "attributeDataRanges";
    }
    return table;
}

long long Metadata::secOff(const std::string& table) const {
    if (refinedVersion >= 38.0) {
        auto it = sections.find(secName(table));
        return it != sections.end() ? (long long)it->second[0] : 0;
    }
    auto it = header.find(table + "Offset");
    return it != header.end() ? (long long)it->second : 0;
}

long long Metadata::secSize(const std::string& table) const {
    if (refinedVersion >= 38.0) {
        auto it = sections.find(secName(table));
        return it != sections.end() ? (long long)it->second[1] : 0;
    }
    auto it1 = header.find(table + "Size");
    if (it1 != header.end()) return (long long)it1->second;
    auto it2 = header.find(table + "Count");
    return it2 != header.end() ? (long long)it2->second : 0;
}

long long Metadata::secCount(const std::string& table) const {
    if (refinedVersion >= 38.0) {
        auto it = sections.find(secName(table));
        return it != sections.end() ? (long long)it->second[2] : 0;
    }
    return 0;
}

int Metadata::tabOff(const std::string& table) const { return (int)secOff(table); }

int Metadata::elemSize(const std::string& table) const {
    double v = refinedVersion;
    if (table == "stringLiteral") return (v >= 35.0) ? 4 : 8;
    if (table == "stringLiteralData") return 1;
    if (table == "string") return 4;
    if (table == "parameterDefaultValues") return 12;
    if (table == "fieldDefaultValues") return 12;
    if (table == "fieldAndParameterDefaultValueData") return 1;
    if (table == "fieldMarshaledSizes") return 8;
    if (table == "parameters") return 12;
    if (table == "fields") return 12;
    if (table == "genericParameters") return 16;
    if (table == "genericParameterConstraints") return 4;
    if (table == "genericContainers") return 16;
    if (table == "nestedTypes") return 4;
    if (table == "interfaces") return 4;
    if (table == "vtableMethods") return 4;
    if (table == "interfaceOffsets") return 8;
    if (table == "rgctxEntries") return 8;
    if (table == "metadataUsageLists") return 8;
    if (table == "metadataUsagePairs") return 8;
    if (table == "fieldRefs") return 8;
    if (table == "referencedAssemblies") return 4;
    if (table == "attributeTypes") return 4;
    if (table == "attributeData") return 1;
    if (table == "attributeDataRange") return 8;
    if (table == "unresolvedVirtualCallParameterTypes") return 4;
    if (table == "unresolvedVirtualCallParameterRanges") return 8;
    if (table == "windowsRuntimeTypeNames") return 8;
    if (table == "windowsRuntimeStrings") return 4;
    if (table == "exportedTypeDefinitions") return 4;
    if (table == "events") return (v >= 24.1) ? 24 : 28;
    if (table == "properties") return (v >= 24.1) ? 20 : 24;
    if (table == "methods") return methodDefSize(v);
    if (table == "typeDefinitions") return typeDefSize(v);
    if (table == "images") return imageSize(v);
    if (table == "assemblies") return (v >= 24.1) ? 16 : 12;
    if (table == "attributesInfo") return (v >= 24.1) ? 12 : 8;
    return 0;
}

int Metadata::count(const std::string& table) const {
    if (refinedVersion >= 38.0) return (int)secCount(table);
    long long off = secOff(table);
    long long size = secSize(table);
    if (off <= 0 || size <= 0) return 0;
    int elem = elemSize(table);
    return elem != 0 ? (int)(size / elem) : 0;
}

std::vector<std::string> Metadata::headerFields(double v) const {
    long long vv = (long long)v;
    std::vector<std::string> fields = {"sanity", "version"};
    const char* base[] = {
        "stringLiteral", "stringLiteralData", "string", "events", "properties",
        "methods", "parameterDefaultValues", "fieldDefaultValues",
        "fieldAndParameterDefaultValueData", "fieldMarshaledSizes",
        "parameters", "fields", "genericParameters", "genericParameterConstraints",
        "genericContainers", "nestedTypes", "interfaces", "vtableMethods",
        "interfaceOffsets", "typeDefinitions"};
    for (const char* t : base) {
        fields.push_back(std::string(t) + "Offset");
        fields.push_back(std::string(t) + "Size");
    }
    if (v <= 24.1) {
        fields.push_back("rgctxEntriesOffset");
        fields.push_back("rgctxEntriesCount");
    }
    fields.push_back("imagesOffset");
    fields.push_back("imagesSize");
    fields.push_back("assembliesOffset");
    fields.push_back("assembliesSize");
    if (vv >= 19 && vv <= 24) {
        fields.push_back("metadataUsageListsOffset");
        fields.push_back("metadataUsageListsCount");
        fields.push_back("metadataUsagePairsOffset");
        fields.push_back("metadataUsagePairsCount");
    }
    if (vv >= 19) {
        fields.push_back("fieldRefsOffset");
        fields.push_back("fieldRefsSize");
    }
    if (vv >= 20) {
        fields.push_back("referencedAssembliesOffset");
        fields.push_back("referencedAssembliesSize");
    }
    if (vv >= 21 && vv <= 27) {
        fields.push_back("attributesInfoOffset");
        fields.push_back("attributesInfoCount");
        fields.push_back("attributeTypesOffset");
        fields.push_back("attributeTypesCount");
    }
    if (vv >= 29) {
        fields.push_back("attributeDataOffset");
        fields.push_back("attributeDataSize");
        fields.push_back("attributeDataRangeOffset");
        fields.push_back("attributeDataRangeSize");
    }
    if (vv >= 22) {
        fields.push_back("unresolvedVirtualCallParameterTypesOffset");
        fields.push_back("unresolvedVirtualCallParameterTypesSize");
        fields.push_back("unresolvedVirtualCallParameterRangesOffset");
        fields.push_back("unresolvedVirtualCallParameterRangesSize");
    }
    if (vv >= 23) {
        fields.push_back("windowsRuntimeTypeNamesOffset");
        fields.push_back("windowsRuntimeTypeNamesSize");
    }
    if (vv >= 27) {
        fields.push_back("windowsRuntimeStringsOffset");
        fields.push_back("windowsRuntimeStringsSize");
    }
    if (vv >= 24) {
        fields.push_back("exportedTypeDefinitionsOffset");
        fields.push_back("exportedTypeDefinitionsSize");
    }
    return fields;
}

std::vector<std::string> Metadata::typeDefLayoutNames(double v) const {
    std::vector<std::string> names = {"nameIndex", "namespaceIndex"};
    if (v <= 24.0) names.push_back("customAttributeIndex");
    names.push_back("byvalTypeIndex");
    if (v <= 24.5) names.push_back("byrefTypeIndex");
    names.insert(names.end(),
                 {"declaringTypeIndex", "parentIndex", "elementTypeIndex"});
    if (v <= 24.1) {
        names.push_back("rgctxStartIndex");
        names.push_back("rgctxCount");
    }
    names.push_back("genericContainerIndex");
    if (v <= 22.0) {
        names.push_back("delegateWrapperFromManagedToNativeIndex");
        names.push_back("marshalingFunctionsIndex");
    }
    if (v >= 21.0 && v <= 22.0) {
        names.push_back("ccwFunctionIndex");
        names.push_back("guidIndex");
    }
    names.push_back("flags");
    names.insert(names.end(),
                 {"fieldStart", "methodStart", "eventStart", "propertyStart",
                  "nestedTypesStart", "interfacesStart", "vtableStart",
                  "interfaceOffsetsStart"});
    names.insert(names.end(),
                 {"method_count", "property_count", "field_count", "event_count",
                  "nested_type_count", "vtable_count", "interfaces_count",
                  "interface_offsets_count"});
    names.push_back("bitfield");
    names.push_back("token");
    return names;
}

std::vector<std::string> Metadata::methodDefLayoutNames(double v) const {
    std::vector<std::string> names = {"nameIndex", "declaringType", "returnType"};
    if (v >= 31.0) names.push_back("returnParameterToken");
    names.push_back("parameterStart");
    if (v <= 24.0) names.push_back("customAttributeIndex");
    names.push_back("genericContainerIndex");
    if (v <= 24.1) {
        names.push_back("methodIndex");
        names.push_back("invokerIndex");
        names.push_back("delegateWrapperIndex");
        names.push_back("rgctxStartIndex");
        names.push_back("rgctxCount");
    }
    names.insert(names.end(), {"token", "flags", "iflags", "slot", "parameterCount"});
    return names;
}

std::vector<std::string> Metadata::imageLayoutNames(double v) const {
    std::vector<std::string> names = {"nameIndex", "assemblyIndex", "typeStart", "typeCount"};
    if (v >= 24.0) {
        names.push_back("exportedTypeStart");
        names.push_back("exportedTypeCount");
    }
    names.push_back("entryPointIndex");
    if (v >= 19.0) names.push_back("token");
    if (v >= 24.1) {
        names.push_back("customAttributeStart");
        names.push_back("customAttributeCount");
    }
    return names;
}

int Metadata::typeDefSize(double v) const {
    return (int)((typeDefLayoutNames(v).size() - 10) * 4 + 8 * 2 + 8);
}

int Metadata::methodDefSize(double v) const {
    return (int)((methodDefLayoutNames(v).size() - 5) * 4 + 4 + 4 * 2);
}

int Metadata::imageSize(double v) const {
    return (int)(imageLayoutNames(v).size() * 4);
}

double Metadata::refineVersion(int ver) const {
    if (ver == 24) {
        uint64_t stringLitOff = u32(8);
        if (stringLitOff == 264) return 24.2;
        auto fields = headerFields(24.0);
        std::map<std::string, uint64_t> out;
        for (size_t i = 0; i < fields.size(); i++) {
            if (i * 4 + 4 <= data.size()) out[fields[i]] = u32((int)(i * 4));
        }
        uint64_t imgCount = (out.count("imagesSize") ? out["imagesSize"] : 0) / imageSize(24.0);
        auto toks = imageTokens((int)(out.count("imagesOffset") ? out["imagesOffset"] : 0),
                                (int)imgCount);
        for (uint64_t t : toks) {
            if (t != 1) return 24.1;
        }
    }
    double rv = ver;
    if (rv == 24.2) {
        auto fields = headerFields(24.2);
        std::map<std::string, uint64_t> out;
        for (size_t i = 0; i < fields.size(); i++) {
            if (i * 4 + 4 <= data.size()) out[fields[i]] = u32((int)(i * 4));
        }
        uint64_t imgCount = (out.count("imagesSize") ? out["imagesSize"] : 0) / imageSize(24.2);
        if ((out.count("assembliesSize") ? out["assembliesSize"] : 0) / 68 < imgCount) {
            rv = 24.4;
        }
    } else if (rv == 24.1) {
        auto fields = headerFields(24.1);
        std::map<std::string, uint64_t> out;
        for (size_t i = 0; i < fields.size(); i++) {
            if (i * 4 + 4 <= data.size()) out[fields[i]] = u32((int)(i * 4));
        }
        uint64_t imgCount = (out.count("imagesSize") ? out["imagesSize"] : 0) / imageSize(24.1);
        if ((out.count("assembliesSize") ? out["assembliesSize"] : 0) / 64 == imgCount) {
            rv = 24.4;
        }
    }
    return rv;
}

std::vector<uint64_t> Metadata::imageTokens(int offset, int count) const {
    auto layout = imageLayoutNames(24.0);
    long tokenIdx = -1;
    for (size_t i = 0; i < layout.size(); i++) {
        if (layout[i] == "token") {
            tokenIdx = (long)i;
            break;
        }
    }
    std::vector<uint64_t> toks;
    if (tokenIdx < 0) return toks;
    int tokOff = (int)(tokenIdx * 4);
    int n = std::min(count, 8);
    for (int i = 0; i < n; i++) {
        int base = offset + i * imageSize(24.0);
        if ((long long)base + tokOff + 4 <= (long long)data.size()) {
            toks.push_back(u32(base + tokOff));
        }
    }
    return toks;
}

std::vector<std::pair<std::string, char>> Metadata::typeDefSpec(double v) const {
    auto names = typeDefLayoutNames(v);
    std::vector<std::pair<std::string, char>> spec;
    spec.reserve(names.size());
    for (size_t i = 0; i < names.size(); i++) {
        char kind;
        if (i < names.size() - 10) kind = 'i';
        else if (i < names.size() - 2) kind = 'H';
        else kind = 'I';
        spec.emplace_back(names[i], kind);
    }
    return spec;
}

std::vector<std::pair<std::string, char>> Metadata::methodDefSpec(double v) const {
    auto names = methodDefLayoutNames(v);
    std::vector<std::pair<std::string, char>> spec;
    spec.reserve(names.size());
    for (size_t i = 0; i < names.size(); i++) {
        char kind;
        if (i < names.size() - 5) kind = 'i';
        else if (i == names.size() - 5) kind = 'I';
        else kind = 'H';
        spec.emplace_back(names[i], kind);
    }
    return spec;
}

std::string Metadata::readString(int index) const {
    if (index < 0) return "";
    auto cached = stringCache.find(index);
    if (cached != stringCache.end()) return cached->second;
    long long base = secOff("string");
    long long size = secSize("string");
    if (base <= 0 || size <= 0 || index >= size) return "<str:" + std::to_string(index) + ">";
    long long pos = base + index;
    if (pos < 0 || pos >= (long long)data.size()) return "<str:" + std::to_string(index) + ">";
    long long end = -1;
    long long limit = std::min(pos + 512, base + size);
    for (long long i = pos; i < limit; i++) {
        if (data[i] == 0) {
            end = i;
            break;
        }
    }
    if (end == -1) end = limit;
    std::string v = utf8DecodeJava(data.data() + pos, (size_t)(end - pos));
    stringCache[index] = v;
    return v;
}

std::vector<std::string> Metadata::readAllStrings() const {
    std::vector<std::string> out;
    long long base = secOff("string");
    long long size = secSize("string");
    if (base <= 0 || size <= 0) return out;
    long long endBlob = std::min(base + size, (long long)data.size());
    long long start = base;
    while (start < endBlob) {
        long long end = -1;
        for (long long i = start; i < endBlob; i++) {
            if (data[i] == 0) {
                end = i;
                break;
            }
        }
        if (end == -1) {
            out.push_back(utf8DecodeJava(data.data() + start, (size_t)(endBlob - start)));
            break;
        }
        if (end > start) out.push_back(utf8DecodeJava(data.data() + start, (size_t)(end - start)));
        start = end + 1;
    }
    return out;
}

void Metadata::parse() {
    double v = refinedVersion;

    // strings
    if (v >= 38.0) {
        long long base = secOff("string");
        long long size = secSize("string");
        if (base > 0 && size > 0) {
            long long endBlob = std::min(base + size, (long long)data.size());
            long long start = base;
            while (start <= endBlob) {
                long long end = start;
                while (end < endBlob && data[end] != 0) end++;
                if (end < endBlob) {
                    strings.push_back(utf8DecodeJava(data.data() + start, (size_t)(end - start)));
                    start = end + 1;
                } else {
                    strings.push_back(utf8DecodeJava(data.data() + start, (size_t)(end - start)));
                    break;
                }
            }
        }
    } else {
        int sc = count("string");
        strings.reserve(sc);
        for (int i = 0; i < sc; i++) strings.push_back(readString(i));
    }

    // string literals
    long long slo = secOff("stringLiteral");
    int slc = count("stringLiteral");
    long long slbase = secOff("stringLiteralData");
    long long slsize = secSize("stringLiteralData");
    stringLiterals.reserve(slc);
    if (v >= 35.0) {
        for (int i = 0; i < slc; i++) {
            if (slo > 0 && slo + i * 4 + 4 > (long long)data.size()) break;
            long long di = (slo > 0) ? fmtRead('i', (int)(slo + i * 4)) : -1;
            if (di < 0) break;
            long long nxt = slsize;
            if (i + 1 < slc) {
                if (slo + (i + 1) * 4 + 4 > (long long)data.size()) break;
                nxt = fmtRead('i', (int)(slo + (i + 1) * 4));
            }
            if (nxt < di || slbase + nxt > (long long)data.size()) nxt = slsize;
            if (slbase + di < 0 || slbase + di > (long long)data.size() ||
                slbase + nxt > (long long)data.size()) continue;
            stringLiterals.push_back(utf8DecodeJava(data.data() + slbase + di, (size_t)(nxt - di)));
        }
    } else {
        for (int i = 0; i < slc; i++) {
            long long off = slo + i * 8;
            if (off < 0 || off + 8 > (long long)data.size()) break;
            int length = i32((int)off);
            int dataIndex = i32((int)off + 4);
            if (slbase + dataIndex < 0 || slbase + dataIndex + length > (long long)data.size()) continue;
            stringLiterals.push_back(utf8DecodeJava(data.data() + slbase + dataIndex, (size_t)length));
        }
    }

    // type definitions
    long long tdo = secOff("typeDefinitions");
    int tdc = count("typeDefinitions");
    typeDefs.reserve(tdc);
    if (v >= 38.0) {
        std::vector<std::pair<std::string, char>> spec = {
            {"nameIndex", 'i'}, {"namespaceIndex", 'i'}, {"byvalTypeIndex", 'T'},
            {"declaringTypeIndex", 'T'}, {"parentIndex", 'T'}, {"genericContainerIndex", 'G'},
            {"flags", 'i'}, {"fieldStart", 'i'}, {"methodStart", 'i'}, {"eventStart", 'i'},
            {"propertyStart", 'i'}, {"nestedTypesStart", 'i'}, {"interfacesStart", 'i'},
            {"vtableStart", 'i'}, {"interfaceOffsetsStart", 'i'},
            {"method_count", 'H'}, {"property_count", 'H'}, {"field_count", 'H'},
            {"event_count", 'H'}, {"nested_type_count", 'H'}, {"vtable_count", 'H'},
            {"interfaces_count", 'H'}, {"interface_offsets_count", 'H'},
            {"bitfield", 'i'}, {"token", 'i'}};
        int stride = 0;
        for (const auto& p : spec) stride += fmtSize(p.second);
        for (int i = 0; i < tdc; i++) {
            auto raw = readFields((int)(tdo + i * stride), spec);
            if (!raw) break;
            TypeDefRow r;
            r.raw = *raw;
            for (size_t j = 0; j < spec.size(); j++) setTypeDefField(r, spec[j].first, (*raw)[j]);
            r.index = i;
            typeDefs.push_back(std::move(r));
        }
    } else {
        auto spec = typeDefSpec(v);
        for (int i = 0; i < tdc; i++) {
            auto raw = readFields((int)(tdo + i * _tdSize), spec);
            if (!raw) break;
            TypeDefRow r;
            r.raw = *raw;
            for (size_t j = 0; j < spec.size(); j++) setTypeDefField(r, spec[j].first, (*raw)[j]);
            r.index = i;
            typeDefs.push_back(std::move(r));
        }
    }

    // methods
    long long mo = secOff("methods");
    int mc = count("methods");
    methods.reserve(mc);
    if (v >= 38.0) {
        std::vector<std::pair<std::string, char>> spec = {
            {"nameIndex", 'i'}, {"declaringType", 'D'}, {"returnType", 'T'},
            {"returnParameterToken", 'i'}, {"parameterStart", 'P'},
            {"genericContainerIndex", 'G'}, {"token", 'i'},
            {"flags", 'H'}, {"iflags", 'H'}, {"slot", 'H'}, {"parameterCount", 'H'}};
        int stride = 0;
        for (const auto& p : spec) stride += fmtSize(p.second);
        for (int i = 0; i < mc; i++) {
            auto raw = readFields((int)(mo + i * stride), spec);
            if (!raw) break;
            MethodDefRow r;
            r.raw = *raw;
            for (size_t j = 0; j < spec.size(); j++) setMethodDefField(r, spec[j].first, (*raw)[j]);
            r.index = i;
            methods.push_back(std::move(r));
        }
    } else {
        auto spec = methodDefSpec(v);
        int mSize = methodDefSize(v);
        for (int i = 0; i < mc; i++) {
            auto raw = readFields((int)(mo + i * mSize), spec);
            if (!raw) break;
            MethodDefRow r;
            r.raw = *raw;
            for (size_t j = 0; j < spec.size(); j++) setMethodDefField(r, spec[j].first, (*raw)[j]);
            r.index = i;
            methods.push_back(std::move(r));
        }
    }

    // fields
    long long fo = secOff("fields");
    int fc = count("fields");
    fields.reserve(fc);
    if (v >= 38.0) {
        std::vector<std::pair<std::string, char>> spec = {
            {"nameIndex", 'i'}, {"typeIndex", 'T'}, {"token", 'i'}};
        int stride = 0;
        for (const auto& p : spec) stride += fmtSize(p.second);
        for (int i = 0; i < fc; i++) {
            auto raw = readFields((int)(fo + i * stride), spec);
            if (!raw) break;
            FieldRow r;
            r.nameIndex = (int)(int64_t)(*raw)[0];
            r.typeIndex = (int)(int64_t)(*raw)[1];
            r.token = (*raw)[2];
            fields.push_back(r);
        }
    } else {
        for (int i = 0; i < fc; i++) {
            long long off = fo + i * 12;
            if (off < 0 || off + 12 > (long long)data.size()) break;
            FieldRow r;
            r.nameIndex = i32((int)off);
            r.typeIndex = i32((int)off + 4);
            r.token = u32((int)off + 8);
            fields.push_back(r);
        }
    }

    // parameters
    long long po = secOff("parameters");
    int pc = count("parameters");
    params.reserve(pc);
    if (v >= 38.0) {
        std::vector<std::pair<std::string, char>> spec = {
            {"nameIndex", 'i'}, {"token", 'i'}, {"typeIndex", 'T'}};
        int stride = 0;
        for (const auto& p : spec) stride += fmtSize(p.second);
        for (int i = 0; i < pc; i++) {
            auto raw = readFields((int)(po + i * stride), spec);
            if (!raw) break;
            ParamRow r;
            r.nameIndex = (int)(int64_t)(*raw)[0];
            r.token = (*raw)[1];
            r.typeIndex = (int)(int64_t)(*raw)[2];
            params.push_back(r);
        }
    } else {
        for (int i = 0; i < pc; i++) {
            long long off = po + i * 12;
            if (off < 0 || off + 12 > (long long)data.size()) break;
            ParamRow r;
            r.nameIndex = i32((int)off);
            r.token = u32((int)off + 4);
            r.typeIndex = i32((int)off + 8);
            params.push_back(r);
        }
    }

    // properties
    long long pro = secOff("properties");
    int prc = count("properties");
    properties.reserve(prc);
    std::vector<char> pFmt;
    int pSize;
    if (v >= 24.1) {
        pFmt = {'i', 'i', 'i', 'I', 'I'};
        pSize = 20;
    } else {
        pFmt = {'i', 'i', 'i', 'I', 'i', 'I'};
        pSize = 24;
    }
    for (int i = 0; i < prc; i++) {
        std::vector<std::pair<std::string, char>> spec;
        for (size_t j = 0; j < pFmt.size(); j++) spec.emplace_back("f" + std::to_string(j), pFmt[j]);
        auto raw = readFields((int)(pro + i * pSize), spec);
        if (!raw) break;
        PropertyRow r;
        r.nameIndex = (int)(int64_t)(*raw)[0];
        r.get = (int)(int64_t)(*raw)[1];
        r.set = (int)(int64_t)(*raw)[2];
        r.attrs = (*raw)[3];
        if (v >= 24.1) {
            r.token = (*raw)[4];
        } else {
            r.customAttributeIndex = (int)(int64_t)(*raw)[4];
            r.token = (*raw)[5];
        }
        properties.push_back(r);
    }

    // events
    long long eo = secOff("events");
    int ec = count("events");
    events.reserve(ec);
    int eSize = (v >= 24.1) ? 24 : 28;
    for (int i = 0; i < ec; i++) {
        long long off = eo + i * eSize;
        if (off < 0 || off + eSize > (long long)data.size()) break;
        EventRow r;
        r.nameIndex = i32((int)off);
        r.typeIndex = i32((int)off + 4);
        r.add = i32((int)off + 8);
        r.remove = i32((int)off + 12);
        r.raise = i32((int)off + 16);
        if (v >= 24.1) {
            r.token = u32((int)off + 20);
        } else {
            r.customAttributeIndex = i32((int)off + 20);
            r.token = u32((int)off + 24);
        }
        events.push_back(r);
    }

    // custom attributes
    long long adro = secOff("attributeDataRange");
    int adrc = count("attributeDataRange");
    if (adro > 0 && adrc > 0) {
        for (int i = 0; i < adrc; i++) {
            long long off = adro + i * 8;
            if (off < 0 || off + 8 > (long long)data.size()) break;
            AttributeDataRangeRow r;
            r.token = i32((int)off);
            r.startOffset = u32((int)off + 4);
            attributeDataRanges.push_back(r);
        }
    } else {
        long long atro = secOff("attributesInfo");
        int atrc = count("attributesInfo");
        if (atro > 0 && atrc > 0) {
            std::vector<char> aFmt;
            int aSize;
            if (v >= 24.1) {
                aFmt = {'i', 'I', 'I'};
                aSize = 12;
            } else {
                aFmt = {'i', 'I'};
                aSize = 8;
            }
            for (int i = 0; i < atrc; i++) {
                std::vector<std::pair<std::string, char>> spec;
                for (size_t j = 0; j < aFmt.size(); j++) spec.emplace_back("f" + std::to_string(j), aFmt[j]);
                auto raw = readFields((int)(atro + i * aSize), spec);
                if (!raw) break;
                AttributeTypeRangeRow r;
                r.token = (int)(int64_t)(*raw)[0];
                r.start = (*raw)[1];
                if (v >= 24.1) r.count = (*raw)[2];
                attributeTypeRanges.push_back(r);
            }
            long long ato = secOff("attributeTypes");
            int atc = count("attributeTypes");
            for (int i = 0; i < atc; i++) {
                if (ato + i * 4 + 4 > (long long)data.size() || ato + i * 4 < 0) break;
                attributeTypes.push_back(i32((int)(ato + i * 4)));
            }
        }
    }

    // generic parameters
    long long gpo = secOff("genericParameters");
    int gpc = count("genericParameters");
    genericParams.reserve(gpc);
    if (v >= 38.0) {
        std::vector<std::pair<std::string, char>> spec = {
            {"ownerIndex", 'G'}, {"nameIndex", 'i'}, {"constraintsStart", 'h'},
            {"constraintsCount", 'h'}, {"num", 'H'}, {"flags", 'H'}};
        int stride = 0;
        for (const auto& p : spec) stride += fmtSize(p.second);
        for (int i = 0; i < gpc; i++) {
            auto raw = readFields((int)(gpo + i * stride), spec);
            if (!raw) break;
            GenericParamRow r;
            r.ownerIndex = (int)(int64_t)(*raw)[0];
            r.nameIndex = (int)(int64_t)(*raw)[1];
            r.constraintsStart = (int)(int64_t)(*raw)[2];
            r.constraintsCount = (int)(int64_t)(*raw)[3];
            r.num = (int)(int64_t)(*raw)[4];
            r.flags = (int)(int64_t)(*raw)[5];
            genericParams.push_back(r);
        }
    } else {
        for (int i = 0; i < gpc; i++) {
            long long off = gpo + i * 16;
            if (off < 0 || off + 16 > (long long)data.size()) break;
            GenericParamRow r;
            r.ownerIndex = i32((int)off);
            r.nameIndex = i32((int)off + 4);
            r.constraintsStart = i16((int)off + 8);
            r.constraintsCount = i16((int)off + 10);
            r.num = u16((int)off + 12);
            r.flags = u16((int)off + 14);
            genericParams.push_back(r);
        }
    }

    // generic containers
    long long gco = secOff("genericContainers");
    int gcc = count("genericContainers");
    genericContainers.reserve(gcc);
    for (int i = 0; i < gcc; i++) {
        long long off = gco + i * 16;
        if (off < 0 || off + 16 > (long long)data.size()) break;
        GenericContainerRow r;
        r.ownerIndex = i32((int)off);
        r.typeArgc = i32((int)off + 4);
        r.isMethod = i32((int)off + 8);
        r.genericParameterStart = i32((int)off + 12);
        genericContainers.push_back(r);
    }

    // nested types
    long long nto = secOff("nestedTypes");
    int ntc = count("nestedTypes");
    if (nto > 0 && ntc > 0) {
        for (int i = 0; i < ntc; i++) {
            if (nto + i * 4 + 4 > (long long)data.size()) break;
            nestedTypes.push_back(i32((int)(nto + i * 4)));
        }
    }

    // interfaces (v38+ only)
    if (v >= 38.0) {
        long long ito = secOff("interfaces");
        int itc = count("interfaces");
        int ts = idxSizes['T'];
        for (int i = 0; i < itc; i++) {
            long long off = ito + i * ts;
            if (off + ts > (long long)data.size() || off < 0) break;
            interfaces.push_back((int)fmtRead('T', (int)off));
        }
    }

    // interface offsets
    long long ioo = secOff("interfaceOffsets");
    int ioc = count("interfaceOffsets");
    if (v >= 38.0) {
        std::vector<std::pair<std::string, char>> spec = {
            {"interfaceTypeIndex", 'T'}, {"offset", 'i'}};
        int stride = 0;
        for (const auto& p : spec) stride += fmtSize(p.second);
        for (int i = 0; i < ioc; i++) {
            auto raw = readFields((int)(ioo + i * stride), spec);
            if (!raw) break;
            InterfaceOffsetRow r;
            r.interfaceTypeIndex = (int)(int64_t)(*raw)[0];
            r.offset = (int)(int64_t)(*raw)[1];
            interfaceOffsets.push_back(r);
        }
    } else {
        for (int i = 0; i < ioc; i++) {
            long long off = ioo + i * 8;
            if (off < 0 || off + 8 > (long long)data.size()) break;
            InterfaceOffsetRow r;
            r.interfaceTypeIndex = i32((int)off);
            r.offset = i32((int)off + 4);
            interfaceOffsets.push_back(r);
        }
    }

    // images
    long long imo = secOff("images");
    int imc = count("images");
    images.reserve(imc);
    if (v >= 38.0) {
        std::vector<std::pair<std::string, char>> spec = {
            {"nameIndex", 'i'}, {"assemblyIndex", 'i'}, {"typeStart", 'D'},
            {"typeCount", 'i'}, {"exportedTypeStart", 'D'}, {"exportedTypeCount", 'i'},
            {"entryPointIndex", 'i'}, {"token", 'i'}, {"customAttributeStart", 'i'},
            {"customAttributeCount", 'i'}};
        int stride = 0;
        for (const auto& p : spec) stride += fmtSize(p.second);
        for (int i = 0; i < imc; i++) {
            auto raw = readFields((int)(imo + i * stride), spec);
            if (!raw) break;
            ImageRow r;
            r.raw = *raw;
            r.nameIndex = (int)(int64_t)(*raw)[0];
            r.assemblyIndex = (int)(int64_t)(*raw)[1];
            r.typeStart = (int)(int64_t)(*raw)[2];
            r.typeCount = (int)(int64_t)(*raw)[3];
            r.exportedTypeStart = (int)(int64_t)(*raw)[4];
            r.exportedTypeCount = (int)(int64_t)(*raw)[5];
            r.entryPointIndex = (int)(int64_t)(*raw)[6];
            r.token = (int)(int64_t)(*raw)[7];
            r.customAttributeStart = (int)(int64_t)(*raw)[8];
            r.customAttributeCount = (int)(int64_t)(*raw)[9];
            images.push_back(r);
        }
    } else {
        auto names = imageLayoutNames(v);
        std::vector<std::pair<std::string, char>> spec;
        for (const auto& n : names) spec.emplace_back(n, 'i');
        for (int i = 0; i < imc; i++) {
            auto raw = readFields((int)(imo + i * _imSize), spec);
            if (!raw) break;
            ImageRow r;
            r.raw = *raw;
            r.nameIndex = (int)(int64_t)(*raw)[0];
            r.assemblyIndex = (int)(int64_t)(*raw)[1];
            r.typeStart = (int)(int64_t)(*raw)[2];
            r.typeCount = (int)(int64_t)(*raw)[3];
            size_t idx = 4;
            if (v >= 24.0) {
                r.exportedTypeStart = (int)(int64_t)(*raw)[idx];
                r.exportedTypeCount = (int)(int64_t)(*raw)[idx + 1];
                idx += 2;
            }
            r.entryPointIndex = (int)(int64_t)(*raw)[idx];
            idx += 1;
            if (v >= 19.0) {
                r.token = (int)(int64_t)(*raw)[idx];
                idx += 1;
            }
            if (v >= 24.1) {
                r.customAttributeStart = (int)(int64_t)(*raw)[idx];
                r.customAttributeCount = (int)(int64_t)(*raw)[idx + 1];
            }
            images.push_back(r);
        }
    }

    // Kotlin builds an (unused) token->attribute-index map for v > 24 here; it
    // has no observable effect, so it is omitted from the port.

    // assemblies
    long long ao = secOff("assemblies");
    int ac = count("assemblies");
    assemblies.reserve(ac);
    if (v >= 38.0) {
        for (int i = 0; i < ac; i++) {
            long long off = ao + i * 68;
            if (off + 68 > (long long)data.size()) break;
            AssemblyRow r;
            r.imageIndex = i32((int)off);
            r.token = u32((int)off + 4);
            r.referencedAssemblyStart = u32((int)off + 12);
            r.referencedAssemblyCount = i32((int)off + 16);
            assemblies.push_back(r);
        }
    } else if (v >= 24.1) {
        for (int i = 0; i < ac; i++) {
            long long off = ao + i * 16;
            if (off + 16 > (long long)data.size()) break;
            AssemblyRow r;
            r.imageIndex = i32((int)off);
            r.token = u32((int)off + 4);
            r.referencedAssemblyStart = (uint64_t)i32((int)off + 8);
            r.referencedAssemblyCount = i32((int)off + 12);
            assemblies.push_back(r);
        }
    } else {
        for (int i = 0; i < ac; i++) {
            long long off = ao + i * 12;
            if (off + 12 > (long long)data.size()) break;
            AssemblyRow r;
            r.imageIndex = i32((int)off);
            r.referencedAssemblyStart = (uint64_t)i32((int)off + 4);
            r.referencedAssemblyCount = i32((int)off + 8);
            assemblies.push_back(r);
        }
    }

    // field refs
    long long fro = secOff("fieldRefs");
    int frc = count("fieldRefs");
    if (fro > 0 && frc > 0) {
        if (v >= 38.0) {
            std::vector<std::pair<std::string, char>> spec = {
                {"typeIndex", 'T'}, {"fieldIndex", 'i'}};
            int stride = 0;
            for (const auto& p : spec) stride += fmtSize(p.second);
            for (int i = 0; i < frc; i++) {
                auto raw = readFields((int)(fro + i * stride), spec);
                if (!raw) break;
                FieldRefRow r;
                r.typeIndex = (int)(int64_t)(*raw)[0];
                r.fieldIndex = (int)(int64_t)(*raw)[1];
                fieldsRefs.push_back(r);
            }
        } else {
            for (int i = 0; i < frc; i++) {
                long long off = fro + i * 8;
                if (off + 8 > (long long)data.size()) break;
                FieldRefRow r;
                r.typeIndex = i32((int)off);
                r.fieldIndex = i32((int)off + 4);
                fieldsRefs.push_back(r);
            }
        }
    }

    // field default values
    long long fdo = secOff("fieldDefaultValues");
    int fdc = count("fieldDefaultValues");
    if (fdo > 0 && fdc > 0) {
        if (v >= 38.0) {
            std::vector<std::pair<std::string, char>> spec = {
                {"fieldIndex", 'i'}, {"typeIndex", 'T'}, {"dataIndex", 'i'}};
            int stride = 0;
            for (const auto& p : spec) stride += fmtSize(p.second);
            for (int i = 0; i < fdc; i++) {
                auto raw = readFields((int)(fdo + i * stride), spec);
                if (!raw) break;
                FieldDefaultRow r;
                r.fieldIndex = (int)(int64_t)(*raw)[0];
                r.typeIndex = (int)(int64_t)(*raw)[1];
                r.dataIndex = (int)(int64_t)(*raw)[2];
                fieldDefaults.push_back(r);
            }
        } else {
            for (int i = 0; i < fdc; i++) {
                long long off = fdo + i * 12;
                if (off + 12 > (long long)data.size()) break;
                FieldDefaultRow r;
                r.fieldIndex = i32((int)off);
                r.typeIndex = i32((int)off + 4);
                r.dataIndex = i32((int)off + 8);
                fieldDefaults.push_back(r);
            }
        }
    }

    // parameter default values
    long long pdo = secOff("parameterDefaultValues");
    int pdc = count("parameterDefaultValues");
    if (pdo > 0 && pdc > 0) {
        if (v >= 38.0) {
            std::vector<std::pair<std::string, char>> spec = {
                {"parameterIndex", 'P'}, {"typeIndex", 'T'}, {"dataIndex", 'i'}};
            int stride = 0;
            for (const auto& p : spec) stride += fmtSize(p.second);
            for (int i = 0; i < pdc; i++) {
                auto raw = readFields((int)(pdo + i * stride), spec);
                if (!raw) break;
                ParamDefaultRow r;
                r.parameterIndex = (int)(int64_t)(*raw)[0];
                r.typeIndex = (int)(int64_t)(*raw)[1];
                r.dataIndex = (int)(int64_t)(*raw)[2];
                paramDefaults.push_back(r);
            }
        } else {
            for (int i = 0; i < pdc; i++) {
                long long off = pdo + i * 12;
                if (off + 12 > (long long)data.size()) break;
                ParamDefaultRow r;
                r.parameterIndex = i32((int)off);
                r.typeIndex = i32((int)off + 4);
                r.dataIndex = i32((int)off + 8);
                paramDefaults.push_back(r);
            }
        }
    }

    // metadata usage lists / pairs (v19-24.5 only)
    long long mlo = secOff("metadataUsageLists");
    int mlc = count("metadataUsageLists");
    long long mpo = secOff("metadataUsagePairs");
    if (mlo != 0 && mlc != 0 && mpo != 0) {
        for (int i = 0; i < mlc; i++) {
            long long off = mlo + i * 8;
            if (off + 8 > (long long)data.size()) break;
            usageLists.push_back({u32((int)off), u32((int)off + 4)});
        }
    }
    int mpc = count("metadataUsagePairs");
    for (int i = 0; i < mpc; i++) {
        long long off = mpo + i * 8;
        if (off + 8 > (long long)data.size()) break;
        usagePairs.push_back({u32((int)off), u32((int)off + 4)});
    }

    // type-index -> name maps
    for (const auto& td : typeDefs) {
        const std::string& ns = readString(td.namespaceIndex);
        const std::string& name = readString(td.nameIndex);
        std::string full = ns.empty() ? name : ns + "." + name;
        byvalToName[(uint64_t)(int64_t)td.byvalTypeIndex] = full;
        if (td.byrefTypeIndex >= 0) byrefToName[(uint64_t)(int64_t)td.byrefTypeIndex] = full;
    }

    // index methods by declaring type definition
    for (size_t i = 0; i < methods.size(); i++) {
        methodsByTd[methods[i].declaringType].push_back((int)i);
    }
}

void Metadata::locateTypeRegion() {
    uint64_t maxEnd = 0;
    for (const auto& table : ALL_TABLES) {
        long long off = secOff(table);
        long long size = secSize(table);
        if (off > 0 && size > 0) maxEnd = std::max(maxEnd, (uint64_t)(off + size));
    }
    if (maxEnd > 0 && maxEnd < data.size()) typeRegionOffset = (int)maxEnd;
}

std::optional<std::array<uint64_t, 6>> Metadata::readTypeSlot(int index) const {
    if (typeRegionOffset < 0 || index < 0) return std::nullopt;
    long long off = typeRegionOffset + (long long)index * il2cppTypeSize;
    if (off + il2cppTypeSize > (long long)data.size()) return std::nullopt;
    std::array<uint64_t, 6> t{};
    if (refinedVersion >= 31.0) {
        t[0] = u32((int)off);
        t[1] = u32((int)off + 4);
        t[2] = u32((int)off + 8);
        t[3] = data[off + 12] & 0xFF;
        t[4] = data[off + 13] & 0xFF;
        t[5] = data[off + 14] & 0xFF;
    } else {
        t[0] = 0xFFFFFFFF;
        t[1] = u32((int)off);
        t[2] = u32((int)off + 4);
        t[3] = data[off + 8] & 0xFF;
        t[4] = data[off + 9] & 0xFF;
        t[5] = data[off + 10] & 0xFF;
    }
    return t;
}

std::optional<uint64_t> Metadata::elemIndex(const std::array<uint64_t, 6>& t) const {
    uint64_t ti = t[0];
    if (ti != 0xFFFFFFFF) return ti;
    uint64_t kind = t[1] & 3;
    return kind == 0 ? std::optional<uint64_t>(t[1] >> 2) : std::nullopt;
}

std::optional<uint64_t> Metadata::klassIndex(const std::array<uint64_t, 6>& t) const {
    double v = refinedVersion;
    if (v >= 31.0 || v <= 27.0) return t[1];
    uint64_t kind = t[1] & 3;
    return kind == 1 ? std::optional<uint64_t>(t[1] >> 2) : std::nullopt;
}

std::string Metadata::decodeTypeIndex(long long idx, int depth) const {
    if (idx == -1 || idx == 0xFFFFFFFF || idx == 0x80000000) return "void";
    if (depth > 8) return "<...>";
    auto bv = byvalToName.find((uint64_t)idx);
    if (bv != byvalToName.end()) return bv->second;
    auto br = byrefToName.find((uint64_t)idx);
    if (br != byrefToName.end()) return br->second + "&";
    auto t = readTypeSlot((int)idx);
    if (!t) return "<TypeIndex:" + std::to_string(idx) + ">";
    uint64_t code = (*t)[3];

    static const std::map<uint64_t, std::string> prims = {
        {0x01, "void"}, {0x02, "bool"}, {0x03, "char"}, {0x04, "sbyte"},
        {0x05, "byte"}, {0x06, "short"}, {0x07, "ushort"}, {0x08, "int"},
        {0x09, "uint"}, {0x0A, "long"}, {0x0B, "ulong"}, {0x0C, "float"},
        {0x0D, "double"}, {0x0E, "string"}, {0x16, "System.TypedReference"},
        {0x17, "IntPtr"}, {0x18, "UIntPtr"}, {0x1A, "object"}};
    auto pm = prims.find(code);
    if (pm != prims.end()) return pm->second;

    if (code == 0x11 || code == 0x12) {
        auto k = klassIndex(*t);
        if (k && (int64_t)*k >= 0 && *k < (uint64_t)typeDefs.size()) return typeDefName((long long)*k);
        return "<class:" + (k ? std::to_string((long long)*k) : "?") + ">";
    }
    if (code == 0x0F) {
        auto e = elemIndex(*t);
        return e ? decodeTypeIndex((long long)*e, depth + 1) + "*" : "void*";
    }
    if (code == 0x10) {
        auto e = elemIndex(*t);
        return e ? decodeTypeIndex((long long)*e, depth + 1) + "&" : "void&";
    }
    if (code == 0x1D) {
        auto e = elemIndex(*t);
        return e ? decodeTypeIndex((long long)*e, depth + 1) + "[]" : "[]";
    }
    if (code == 0x14) {
        auto e = elemIndex(*t);
        return e ? decodeTypeIndex((long long)*e, depth + 1) + "[...]" : "[...]";
    }
    if (code == 0x15) {
        auto e = elemIndex(*t);
        std::string base = e ? decodeTypeIndex((long long)*e, depth + 1) : "<gen>";
        return base + "<...>";
    }
    if (code == 0x13 || code == 0x1C) return "T" + std::to_string((*t)[1] >> 2);
    if (code == 0x19) return "delegate*<>";
    char buf[32];
    snprintf(buf, sizeof(buf), "<type:0x%02llx>", (unsigned long long)code);
    return buf;
}

std::string Metadata::typeIndexToName(long long idx) const { return decodeTypeIndex(idx); }

std::string Metadata::typeDefName(long long idx) const {
    if (idx >= 0 && (uint64_t)idx < typeDefs.size()) {
        const auto& td = typeDefs[(size_t)idx];
        const std::string& ns = readString(td.namespaceIndex);
        const std::string& name = readString(td.nameIndex);
        return ns.empty() ? name : ns + "." + name;
    }
    return "<TypeDef:" + std::to_string(idx) + ">";
}

std::vector<int> Metadata::methodsFor(const TypeDefRow& td) const {
    auto it = methodsByTd.find(td.index);
    return it != methodsByTd.end() ? it->second : std::vector<int>();
}

long long Metadata::sectionOffset(const std::string& table) const { return secOff(table); }
long long Metadata::sectionSize(const std::string& table) const { return secSize(table); }
int Metadata::typeIndexSize() const { return idxSizes.count('T') ? idxSizes.at('T') : 4; }

std::vector<int64_t> Metadata::typeDefValues(const TypeDefRow& r) const {
    auto names = typeDefLayoutNames(refinedVersion);
    std::vector<int64_t> out;
    out.reserve(names.size());
    for (const auto& name : names) {
        if (name == "nameIndex") out.push_back(r.nameIndex);
        else if (name == "namespaceIndex") out.push_back(r.namespaceIndex);
        else if (name == "customAttributeIndex") out.push_back(r.customAttributeIndex);
        else if (name == "byvalTypeIndex") out.push_back(r.byvalTypeIndex);
        else if (name == "byrefTypeIndex") out.push_back(r.byrefTypeIndex);
        else if (name == "declaringTypeIndex") out.push_back(r.declaringTypeIndex);
        else if (name == "parentIndex") out.push_back(r.parentIndex);
        else if (name == "elementTypeIndex") out.push_back(r.elementTypeIndex);
        else if (name == "rgctxStartIndex") out.push_back(r.rgctxStartIndex);
        else if (name == "rgctxCount") out.push_back(r.rgctxCount);
        else if (name == "genericContainerIndex") out.push_back(r.genericContainerIndex);
        else if (name == "delegateWrapperFromManagedToNativeIndex") out.push_back(r.delegateWrapperFromManagedToNativeIndex);
        else if (name == "marshalingFunctionsIndex") out.push_back(r.marshalingFunctionsIndex);
        else if (name == "ccwFunctionIndex") out.push_back(r.ccwFunctionIndex);
        else if (name == "guidIndex") out.push_back(r.guidIndex);
        else if (name == "flags") out.push_back(r.flags);
        else if (name == "fieldStart") out.push_back(r.fieldStart);
        else if (name == "methodStart") out.push_back(r.methodStart);
        else if (name == "eventStart") out.push_back(r.eventStart);
        else if (name == "propertyStart") out.push_back(r.propertyStart);
        else if (name == "nestedTypesStart") out.push_back(r.nestedTypesStart);
        else if (name == "interfacesStart") out.push_back(r.interfacesStart);
        else if (name == "vtableStart") out.push_back(r.vtableStart);
        else if (name == "interfaceOffsetsStart") out.push_back(r.interfaceOffsetsStart);
        else if (name == "method_count") out.push_back(r.methodCount);
        else if (name == "property_count") out.push_back(r.propertyCount);
        else if (name == "field_count") out.push_back(r.fieldCount);
        else if (name == "event_count") out.push_back(r.eventCount);
        else if (name == "nested_type_count") out.push_back(r.nestedTypeCount);
        else if (name == "vtable_count") out.push_back(r.vtableCount);
        else if (name == "interfaces_count") out.push_back(r.interfacesCount);
        else if (name == "interface_offsets_count") out.push_back(r.interfaceOffsetsCount);
        else if (name == "bitfield") out.push_back((int64_t)r.bitfield);
        else if (name == "token") out.push_back((int64_t)r.token);
        else out.push_back(0);
    }
    return out;
}

namespace {

// join elements with the given separator (empty list -> empty string)
template <typename ElemFn>
std::string join(size_t n, char sep, ElemFn&& at) {
    std::string out;
    for (size_t i = 0; i < n; i++) {
        if (i) out += sep;
        out += at(i);
    }
    return out;
}

}  // namespace

std::vector<std::pair<std::string, std::string>> Metadata::fingerprint() const {
    double v = refinedVersion;
    std::vector<std::pair<std::string, std::string>> out;
    auto add = [&](const std::string& k, const std::string& val) { out.emplace_back(k, val); };

    add("version", std::to_string((int)v));
    for (const auto& name : headerFields(v)) {
        auto it = header.find(name);
        add("header." + name, std::to_string((long long)(it != header.end() ? it->second : 0)));
    }
    for (const auto& t : ALL_TABLES) add("count." + t, std::to_string(count(t)));

    auto strDigest = [&](const std::vector<std::string>& list) {
        return sha256Hex(join(list.size(), '\0', [&](size_t i) { return list[i]; }));
    };
    auto rowsDigest = [&](const std::vector<std::vector<int64_t>>& rows) {
        std::string body;
        for (size_t i = 0; i < rows.size(); i++) {
            if (i) body += '\n';
            body += join(rows[i].size(), ',',
                         [&](size_t j) { return std::to_string(rows[i][j]); });
        }
        return sha256Hex(body);
    };

    add("digest.strings", strDigest(strings));
    add("digest.stringLiterals", strDigest(stringLiterals));

    std::vector<std::vector<int64_t>> tdRows;
    tdRows.reserve(typeDefs.size());
    for (const auto& td : typeDefs) tdRows.push_back(typeDefValues(td));
    add("digest.typeDefs", rowsDigest(tdRows));

    std::vector<std::vector<int64_t>> mRows;
    mRows.reserve(methods.size());
    for (const auto& m : methods) {
        std::vector<int64_t> row;
        row.reserve(m.raw.size());
        for (uint64_t x : m.raw) row.push_back((int64_t)x);
        mRows.push_back(std::move(row));
    }
    add("digest.methods", rowsDigest(mRows));

    std::vector<std::vector<int64_t>> fRows;
    fRows.reserve(fields.size());
    for (const auto& f : fields) fRows.push_back({f.nameIndex, f.typeIndex, (int64_t)f.token});
    add("digest.fields", rowsDigest(fRows));

    std::vector<std::vector<int64_t>> pRows;
    pRows.reserve(params.size());
    for (const auto& p : params) pRows.push_back({p.nameIndex, (int64_t)p.token, p.typeIndex});
    add("digest.params", rowsDigest(pRows));

    std::vector<std::vector<int64_t>> propRows;
    propRows.reserve(properties.size());
    for (const auto& r : properties) {
        if (v >= 24.1) propRows.push_back({r.nameIndex, r.get, r.set, (int64_t)r.attrs, (int64_t)r.token});
        else propRows.push_back({r.nameIndex, r.get, r.set, (int64_t)r.attrs, r.customAttributeIndex, (int64_t)r.token});
    }
    add("digest.properties", rowsDigest(propRows));

    std::vector<std::vector<int64_t>> eRows;
    eRows.reserve(events.size());
    for (const auto& r : events) {
        if (v >= 24.1) eRows.push_back({r.nameIndex, r.typeIndex, r.add, r.remove, r.raise, (int64_t)r.token});
        else eRows.push_back({r.nameIndex, r.typeIndex, r.add, r.remove, r.raise, r.customAttributeIndex, (int64_t)r.token});
    }
    add("digest.events", rowsDigest(eRows));

    std::vector<std::vector<int64_t>> gpRows;
    gpRows.reserve(genericParams.size());
    for (const auto& r : genericParams) {
        gpRows.push_back({r.ownerIndex, r.nameIndex, r.constraintsStart, r.constraintsCount, r.num, r.flags});
    }
    add("digest.genericParams", rowsDigest(gpRows));

    std::vector<std::vector<int64_t>> gcRows;
    gcRows.reserve(genericContainers.size());
    for (const auto& r : genericContainers) {
        gcRows.push_back({r.ownerIndex, r.typeArgc, r.isMethod, r.genericParameterStart});
    }
    add("digest.genericContainers", rowsDigest(gcRows));

    std::vector<std::vector<int64_t>> ioRows;
    ioRows.reserve(interfaceOffsets.size());
    for (const auto& r : interfaceOffsets) ioRows.push_back({r.interfaceTypeIndex, r.offset});
    add("digest.interfaceOffsets", rowsDigest(ioRows));

    std::vector<std::vector<int64_t>> imgRows;
    imgRows.reserve(images.size());
    for (const auto& im : images) {
        std::vector<int64_t> row;
        row.reserve(im.raw.size());
        for (uint64_t x : im.raw) row.push_back((int64_t)x);
        imgRows.push_back(std::move(row));
    }
    add("digest.images", rowsDigest(imgRows));

    std::vector<std::vector<int64_t>> asmRows;
    asmRows.reserve(assemblies.size());
    for (const auto& r : assemblies) {
        if (v >= 24.1) {
            asmRows.push_back({r.imageIndex, (int64_t)r.token, (int64_t)r.referencedAssemblyStart, r.referencedAssemblyCount});
        } else {
            asmRows.push_back({r.imageIndex, (int64_t)r.referencedAssemblyStart, r.referencedAssemblyCount});
        }
    }
    add("digest.assemblies", rowsDigest(asmRows));

    std::vector<int64_t> nt;
    nt.reserve(nestedTypes.size());
    for (int x : nestedTypes) nt.push_back(x);
    add("digest.nestedTypes",
        sha256Hex(join(nt.size(), '\n', [&](size_t i) { return std::to_string(nt[i]); })));

    return out;
}

}  // namespace il2cpp
