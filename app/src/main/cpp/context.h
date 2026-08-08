#pragma once
#include <cstdint>
#include <map>
#include <optional>
#include <string>
#include <tuple>
#include <vector>

#include "elf.h"
#include "metadata.h"

namespace il2cpp {

// Port of Context.kt: Il2CppTypeInfo + Il2CppContext + autoPlusInit + init
// (mirrors dump_game.py Il2CppTypeInfo / Il2CppContext / init / auto_plus_init).

struct Il2CppTypeInfo {
    uint64_t attrs = 0;
    uint64_t code = 0;
    uint64_t numMods = 0;
    uint64_t byref = 0;
    uint64_t pinned = 0;
    uint64_t valuetype = 0;
    uint64_t data = 0;

    Il2CppTypeInfo(uint64_t datapoint, uint64_t bits, double version);
};

struct GenericClass {
    uint64_t type, classInst, methodInst;
};

struct GenericInst {
    uint64_t typeArgc, typeArgyv;
};

struct ArrayType {
    uint64_t etype, rank;
};

struct MethodSpec {
    int methodDefinitionIndex = 0;
    int classIndexIndex = 0;
    int methodIndexIndex = 0;
};

class Il2CppContext {
public:
    Elf64Binary& bin;
    Metadata& meta;
    double version;

    std::map<std::string, std::vector<uint64_t>> methodPointers;
    std::vector<uint64_t> genericMethodPointers;
    std::vector<uint64_t> invokerPointers;
    std::vector<uint64_t> reversePinvokeWrappers;
    std::vector<uint64_t> unresolvedVirtualCallPointers;
    std::vector<Il2CppTypeInfo> types;
    std::vector<GenericInst> genericInsts;
    std::vector<MethodSpec> methodSpecs;
    std::map<int, std::vector<int>> methodDefMethodSpecs;
    std::map<int, uint64_t> methodSpecGenericPointers;
    std::vector<uint64_t> fieldOffsets;
    std::vector<uint64_t> fieldOffsetPtrs;
    bool fieldOffsetsArePointers = false;
    uint64_t metaRegVa = 0;
    std::vector<uint64_t> metadataUsages;
    std::vector<uint64_t> customAttributeGenerators;

    Il2CppContext(Elf64Binary& bin, Metadata& meta, double version);

    std::optional<Il2CppTypeInfo> readType(uint64_t va) const;
    std::optional<GenericClass> readGenericClass(uint64_t va) const;
    std::optional<GenericInst> readGenericInst(uint64_t va) const;
    std::optional<ArrayType> readArrayType(uint64_t va) const;

    std::vector<std::string> genericInstArgs(const std::optional<GenericInst>& inst,
                                             bool shortNames, bool addNamespace) const;
    std::string getGenericInstParams(const std::optional<GenericInst>& inst) const;
    std::string typeDefName(long long idx, bool shortNames, bool addNamespace) const;
    long long getTypeDef(const std::optional<Il2CppTypeInfo>& t) const;
    std::string typeName(const std::optional<Il2CppTypeInfo>& t,
                         bool shortNames, bool addNamespace) const;

    uint64_t getMethodPointer(const std::string& imageName, const MethodDefRow& methodDef) const;
    std::string methodName(const MethodDefRow& methodDef) const;
    long long fieldOffset(int typeIndex, int fieldIndexInType, int fieldIndex,
                          bool isValueType, bool isStatic) const;
};

std::tuple<double, uint64_t, uint64_t> autoPlusInit(Elf64Binary& bin, Metadata& meta,
                                                    double versionIn, uint64_t codeRegIn,
                                                    uint64_t metaRegIn);

bool init(Il2CppContext& ctx, Elf64Binary& bin, double version,
          uint64_t codeReg, uint64_t metaReg);

}  // namespace il2cpp
