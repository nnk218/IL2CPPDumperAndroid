#pragma once
#include <array>
#include <cstdint>
#include <map>
#include <optional>
#include <stdexcept>
#include <string>
#include <unordered_map>
#include <vector>

namespace il2cpp {

class MetaError : public std::runtime_error {
public:
    explicit MetaError(const std::string& m) : std::runtime_error(m) {}
};

// Row structs mirror Metadata.kt classes. Integer fields are `int` when the
// Kotlin side stores Int, uint64_t for the Long fields (bit patterns kept so
// the conformance digests can reproduce Kotlin's signed decimal formatting).

struct TypeDefRow {
    std::vector<uint64_t> raw;
    int nameIndex = 0, namespaceIndex = 0, byvalTypeIndex = 0, byrefTypeIndex = -1;
    int declaringTypeIndex = 0, parentIndex = 0, elementTypeIndex = 0;
    int genericContainerIndex = 0, customAttributeIndex = 0;
    int rgctxStartIndex = 0, rgctxCount = 0;
    int delegateWrapperFromManagedToNativeIndex = 0, marshalingFunctionsIndex = 0;
    int ccwFunctionIndex = 0, guidIndex = 0, flags = 0;
    int fieldStart = 0, methodStart = 0, eventStart = 0, propertyStart = 0;
    int nestedTypesStart = 0, interfacesStart = 0, vtableStart = 0, interfaceOffsetsStart = 0;
    int methodCount = 0, propertyCount = 0, fieldCount = 0, eventCount = 0;
    int nestedTypeCount = 0, vtableCount = 0, interfacesCount = 0, interfaceOffsetsCount = 0;
    int index = 0;
    uint64_t bitfield = 0, token = 0;
};

struct MethodDefRow {
    std::vector<uint64_t> raw;
    int nameIndex = 0, declaringType = 0, returnType = 0, returnParameterToken = 0;
    int parameterStart = 0, customAttributeIndex = 0, genericContainerIndex = 0;
    int methodIndex = 0, invokerIndex = 0, delegateWrapperIndex = 0;
    int rgctxStartIndex = 0, rgctxCount = 0;
    int flags = 0, iflags = 0, slot = 0, parameterCount = 0, index = 0;
    uint64_t token = 0;
};

struct FieldRow {
    int nameIndex = 0, typeIndex = 0;
    uint64_t token = 0;
};

struct ParamRow {
    int nameIndex = 0, typeIndex = 0;
    uint64_t token = 0;
};

struct PropertyRow {
    int nameIndex = 0, get = 0, set = 0;
    uint64_t attrs = 0, token = 0;
    int customAttributeIndex = 0;
};

struct EventRow {
    int nameIndex = 0, typeIndex = 0, add = 0, remove = 0, raise = 0;
    uint64_t token = 0;
    int customAttributeIndex = 0;
};

struct GenericParamRow {
    int ownerIndex = 0, nameIndex = 0, constraintsStart = 0, constraintsCount = 0;
    int num = 0, flags = 0;
};

struct GenericContainerRow {
    int ownerIndex = 0, typeArgc = 0, isMethod = 0, genericParameterStart = 0;
};

struct InterfaceOffsetRow {
    int interfaceTypeIndex = 0, offset = 0;
};

struct ImageRow {
    std::vector<uint64_t> raw;
    int nameIndex = 0, assemblyIndex = 0, typeStart = 0, typeCount = 0;
    int exportedTypeStart = 0, exportedTypeCount = 0, entryPointIndex = 0;
    int customAttributeStart = 0, customAttributeCount = 0;
    int token = 0;
};

struct AssemblyRow {
    int imageIndex = 0;
    uint64_t token = 0, referencedAssemblyStart = 0;
    int referencedAssemblyCount = 0;
};

struct FieldRefRow {
    int typeIndex = 0, fieldIndex = 0;
};

struct FieldDefaultRow {
    int fieldIndex = 0, typeIndex = 0, dataIndex = 0;
};

struct ParamDefaultRow {
    int parameterIndex = 0, typeIndex = 0, dataIndex = 0;
};

struct AttributeDataRangeRow {
    int token = 0;
    uint64_t startOffset = 0;
};

struct AttributeTypeRangeRow {
    int token = 0;
    uint64_t start = 0, count = 0;
};

class Metadata {
public:
    static constexpr uint32_t MAGIC = 0xFAB11BAF;
    static const std::vector<std::string> V38_SECTIONS;
    static const std::vector<std::string> ALL_TABLES;

    const std::vector<uint8_t>& data;

    std::map<std::string, uint64_t> header;
    double refinedVersion = 0.0;
    // v38+ section table: name -> {offset, size, count}
    std::map<std::string, std::array<uint64_t, 3>> sections;

    std::vector<std::string> strings;
    std::vector<std::string> stringLiterals;
    std::vector<TypeDefRow> typeDefs;
    std::vector<MethodDefRow> methods;
    std::vector<FieldRow> fields;
    std::vector<ParamRow> params;
    std::vector<PropertyRow> properties;
    std::vector<EventRow> events;
    std::vector<GenericParamRow> genericParams;
    std::vector<GenericContainerRow> genericContainers;
    std::vector<int> nestedTypes;
    std::vector<int> interfaces;
    std::vector<InterfaceOffsetRow> interfaceOffsets;
    std::vector<ImageRow> images;
    std::vector<AssemblyRow> assemblies;
    std::vector<FieldRefRow> fieldsRefs;
    std::vector<FieldDefaultRow> fieldDefaults;
    std::vector<ParamDefaultRow> paramDefaults;
    std::vector<std::array<uint64_t, 2>> usageLists;
    std::vector<std::array<uint64_t, 2>> usagePairs;
    std::vector<AttributeDataRangeRow> attributeDataRanges;
    std::vector<AttributeTypeRangeRow> attributeTypeRanges;
    std::vector<int> attributeTypes;

    std::map<uint64_t, std::string> byvalToName;
    std::map<uint64_t, std::string> byrefToName;
    // declaring type index -> list of method indices (Kotlin methodsByTd)
    std::map<int, std::vector<int>> methodsByTd;

    int typeRegionOffset = -1;
    int il2cppTypeSize = 0;
    std::map<char, int> idxSizes;  // 'T','D','G','P'
    mutable std::unordered_map<int, std::string> stringCache;

    explicit Metadata(const std::vector<uint8_t>& data, double version = -1.0);

    long long sectionOffset(const std::string& table) const;
    long long sectionSize(const std::string& table) const;
    int typeIndexSize() const;
    std::string readString(int index) const;
    std::vector<std::string> readAllStrings() const;
    std::string typeIndexToName(long long idx) const;
    std::string typeDefName(long long idx) const;
    std::vector<int> methodsFor(const TypeDefRow& td) const;
    // conformance fingerprint: key/value pairs (mirrors Metadata.kt fingerprint)
    std::vector<std::pair<std::string, std::string>> fingerprint() const;

private:
    int _tdSize = 0;
    int _imSize = 0;

    // little-endian readers over data
    uint32_t u32(int off) const;
    int32_t i32(int off) const;
    uint16_t u16(int off) const;
    int16_t i16(int off) const;
    int getIndexSize(int count) const;

    int fmtSize(char fmt) const;
    long long fmtRead(char fmt, int off) const;
    std::optional<std::vector<uint64_t>> readFields(
        int off, const std::vector<std::pair<std::string, char>>& spec) const;

    std::string secName(const std::string& table) const;
    long long secOff(const std::string& table) const;
    long long secSize(const std::string& table) const;
    long long secCount(const std::string& table) const;
    int tabOff(const std::string& table) const;
    int elemSize(const std::string& table) const;
    int count(const std::string& table) const;

    std::vector<std::string> headerFields(double v) const;
    std::vector<std::string> typeDefLayoutNames(double v) const;
    std::vector<std::string> methodDefLayoutNames(double v) const;
    std::vector<std::string> imageLayoutNames(double v) const;
    std::vector<std::pair<std::string, char>> typeDefSpec(double v) const;
    std::vector<std::pair<std::string, char>> methodDefSpec(double v) const;
    int typeDefSize(double v) const;
    int methodDefSize(double v) const;
    int imageSize(double v) const;
    double refineVersion(int ver) const;
    std::vector<uint64_t> imageTokens(int offset, int count) const;

    void parse();
    void locateTypeRegion();
    std::optional<std::array<uint64_t, 6>> readTypeSlot(int index) const;
    std::optional<uint64_t> elemIndex(const std::array<uint64_t, 6>& t) const;
    std::optional<uint64_t> klassIndex(const std::array<uint64_t, 6>& t) const;
    std::string decodeTypeIndex(long long idx, int depth = 0) const;
    std::vector<int64_t> typeDefValues(const TypeDefRow& r) const;
};

}  // namespace il2cpp
