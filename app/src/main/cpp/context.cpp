#include "context.h"

#include <algorithm>

#include "specs.h"

namespace il2cpp {

namespace {

const std::map<uint64_t, std::string>& typeNames() {
    static const std::map<uint64_t, std::string> m = {
        {0x01, "System.Void"}, {0x02, "System.Boolean"}, {0x03, "System.Char"},
        {0x04, "System.SByte"}, {0x05, "System.Byte"}, {0x06, "System.Int16"},
        {0x07, "System.UInt16"}, {0x08, "System.Int32"}, {0x09, "System.UInt32"},
        {0x0A, "System.Int64"}, {0x0B, "System.UInt64"}, {0x0C, "System.Single"},
        {0x0D, "System.Double"}, {0x0E, "System.String"}, {0x16, "System.TypedReference"},
        {0x18, "System.IntPtr"}, {0x19, "System.UIntPtr"}, {0x1C, "System.Object"},
    };
    return m;
}

const std::map<uint64_t, std::string>& typeShortNames() {
    static const std::map<uint64_t, std::string> m = {
        {0x01, "void"}, {0x02, "bool"}, {0x03, "char"},
        {0x04, "sbyte"}, {0x05, "byte"}, {0x06, "short"},
        {0x07, "ushort"}, {0x08, "int"}, {0x09, "uint"},
        {0x0A, "long"}, {0x0B, "ulong"}, {0x0C, "float"},
        {0x0D, "double"}, {0x0E, "string"}, {0x16, "TypedReference"},
        {0x18, "IntPtr"}, {0x19, "UIntPtr"}, {0x1C, "object"},
    };
    return m;
}

}  // namespace

Il2CppTypeInfo::Il2CppTypeInfo(uint64_t datapoint, uint64_t bits, double version) {
    attrs = bits & 0xFFFFull;
    code = (bits >> 16) & 0xFFull;
    if (version >= 27.2) {
        numMods = (bits >> 24) & 0x1Full;
        byref = (bits >> 29) & 1ull;
        pinned = (bits >> 30) & 1ull;
        valuetype = bits >> 31;
    } else {
        numMods = (bits >> 24) & 0x3Full;
        byref = (bits >> 30) & 1ull;
        pinned = bits >> 31;
        valuetype = 0;
    }
    data = datapoint;
}

Il2CppContext::Il2CppContext(Elf64Binary& bin, Metadata& meta, double version)
    : bin(bin), meta(meta), version(version) {}

std::optional<Il2CppTypeInfo> Il2CppContext::readType(uint64_t va) const {
    long long off = bin.mapVaToOff(va);
    if (off < 0 || off + bin.ptr + 4 > (long long)bin.data.size()) return std::nullopt;
    uint64_t dp = (bin.ptr == 8) ? leU64(bin.data, off) : leU32(bin.data, off);
    uint64_t bits = (bin.ptr == 8) ? leU32(bin.data, off + 8) : leU32(bin.data, off + 4);
    return Il2CppTypeInfo(dp, bits, version);
}

std::optional<GenericClass> Il2CppContext::readGenericClass(uint64_t va) const {
    long long off = bin.mapVaToOff(va);
    if (off < 0) return std::nullopt;
    int64_t size = 4LL * bin.ptr;
    if (off + size > (long long)bin.data.size()) return std::nullopt;
    uint64_t typ = (bin.ptr == 8) ? leU64(bin.data, off) : leU32(bin.data, off);
    uint64_t classInst = (bin.ptr == 8) ? leU64(bin.data, off + 8) : leU32(bin.data, off + 4);
    uint64_t methodInst = (bin.ptr == 8) ? leU64(bin.data, off + 16) : leU32(bin.data, off + 8);
    return GenericClass{typ, classInst, methodInst};
}

std::optional<GenericInst> Il2CppContext::readGenericInst(uint64_t va) const {
    long long off = bin.mapVaToOff(va);
    if (off < 0) return std::nullopt;
    int64_t size = 2LL * bin.ptr;
    if (off + size > (long long)bin.data.size()) return std::nullopt;
    uint64_t argc = (bin.ptr == 8) ? leU64(bin.data, off) : leU32(bin.data, off);
    uint64_t argv = (bin.ptr == 8) ? leU64(bin.data, off + 8) : leU32(bin.data, off + 4);
    return GenericInst{argc, argv};
}

std::optional<ArrayType> Il2CppContext::readArrayType(uint64_t va) const {
    long long off = bin.mapVaToOff(va);
    if (off < 0 || off + bin.ptr + 4 > (long long)bin.data.size()) return std::nullopt;
    uint64_t etype = (bin.ptr == 8) ? leU64(bin.data, off) : leU32(bin.data, off);
    uint64_t rank = (bin.ptr == 8) ? leU32(bin.data, off + 8) : leU32(bin.data, off + 4);
    return ArrayType{etype, rank};
}

std::vector<std::string> Il2CppContext::genericInstArgs(const std::optional<GenericInst>& inst,
                                                        bool shortNames,
                                                        bool addNamespace) const {
    std::vector<std::string> out;
    if (!inst) return out;
    if (inst->typeArgc <= 0 || inst->typeArgc > 64) return out;
    auto argv = bin.readPtrArray(inst->typeArgyv, (int)inst->typeArgc);
    for (uint64_t p : argv) {
        auto t = readType(p);
        out.push_back(t ? typeName(t, shortNames, addNamespace) : "<unknown>");
    }
    return out;
}

std::string Il2CppContext::getGenericInstParams(const std::optional<GenericInst>& inst) const {
    auto args = genericInstArgs(inst, true, false);
    std::string s = "<";
    for (size_t i = 0; i < args.size(); i++) {
        if (i) s += ", ";
        s += args[i];
    }
    return s + ">";
}

std::string Il2CppContext::typeDefName(long long idx, bool shortNames, bool addNamespace) const {
    const auto& tds = meta.typeDefs;
    if (idx < 0 || (uint64_t)idx >= tds.size()) return "<TypeDef:" + std::to_string(idx) + ">";
    const TypeDefRow& td = tds[(size_t)idx];
    std::string name = meta.readString(td.nameIndex);
    auto backtick = name.find('`');
    if (backtick != std::string::npos) name = name.substr(0, backtick);
    int declaring = td.declaringTypeIndex;
    if (declaring >= 0) {
        if (declaring < (int)types.size()) {
            const Il2CppTypeInfo& dt = types[(size_t)declaring];
            auto shortIt = typeShortNames().find(dt.code);
            if (shortIt != typeShortNames().end()) return shortIt->second + "." + name;
            long long parentTd = getTypeDef(dt);
            if (parentTd >= 0) {
                return typeDefName(parentTd, shortNames, addNamespace) + "." + name;
            }
        }
        return "<parent:" + std::to_string(declaring) + ">." + name;
    }
    const std::string& ns = meta.readString(td.namespaceIndex);
    if (addNamespace && !ns.empty()) return ns + "." + name;
    return name;
}

long long Il2CppContext::getTypeDef(const std::optional<Il2CppTypeInfo>& t) const {
    if (!t) return -1;
    if (t->code == 0x11 || t->code == 0x12 || t->code == 0x1C) {
        // Kotlin compares the signed Long; high-bit datapoints are rejected.
        return ((int64_t)t->data >= 0 && t->data < (1ull << 40)) ? (long long)t->data : -1;
    }
    if (t->code == 0x15) {
        auto gc = readGenericClass(t->data);
        if (gc) {
            auto base = readType(gc->type);
            return getTypeDef(base);
        }
    }
    return -1;
}

std::string Il2CppContext::typeName(const std::optional<Il2CppTypeInfo>& t,
                                    bool shortNames, bool addNamespace) const {
    if (!t) return "<unknown>";
    uint64_t code = t->code;
    const auto& table = shortNames ? typeShortNames() : typeNames();
    auto it = table.find(code);
    if (it != table.end()) return it->second;
    if (code == 0x11 || code == 0x12) {
        long long td = getTypeDef(t);
        if (td >= 0) return typeDefName(td, shortNames, addNamespace);
        return "<class:" + std::to_string((uint64_t)t->data) + ">";
    }
    if (code == 0x1C) {
        long long td = getTypeDef(t);
        if (td >= 0) return typeDefName(td, shortNames, addNamespace);
        return shortNames ? "object" : "System.Object";
    }
    if (code == 0x0F) {
        auto e = readType(t->data);
        return e ? typeName(e, shortNames, addNamespace) + "*" : "<ptr>";
    }
    if (code == 0x10) {
        auto e = readType(t->data);
        return e ? typeName(e, shortNames, addNamespace) + "&" : "<byref>";
    }
    if (code == 0x1D) {
        auto e = readType(t->data);
        return e ? typeName(e, shortNames, addNamespace) + "[]" : "<array>";
    }
    if (code == 0x14) {
        auto at = readArrayType(t->data);
        if (at) {
            auto e = readType(at->etype);
            int rank = (int)std::max(at->rank, (uint64_t)1) - 1;
            std::string commas(rank, ',');
            if (e) return typeName(e, shortNames, addNamespace) + "[" + commas + "]";
        }
        return "<array>";
    }
    if (code == 0x15) {
        auto gc = readGenericClass(t->data);
        if (!gc) return "<genericinst>";
        auto base = readType(gc->type);
        std::string baseName = base ? typeName(base, shortNames, addNamespace) : "<gen>";
        auto args = genericInstArgs(readGenericInst(gc->classInst), shortNames, addNamespace);
        std::string s = baseName + "<";
        for (size_t i = 0; i < args.size(); i++) {
            if (i) s += ", ";
            s += args[i];
        }
        return s + ">";
    }
    if (code == 0x13 || code == 0x1E) {
        const auto& gps = meta.genericParams;
        int idx = ((int64_t)t->data >= 0 && t->data < (uint64_t)gps.size()) ? (int)t->data : -1;
        if (idx >= 0) {
            std::string n = meta.readString(gps[(size_t)idx].nameIndex);
            return n.empty() ? "T" + std::to_string(gps[(size_t)idx].num) : n;
        }
        return "T?";
    }
    char buf[32];
    snprintf(buf, sizeof(buf), "<type:0x%02llX>", (unsigned long long)code);
    return buf;
}

uint64_t Il2CppContext::getMethodPointer(const std::string& imageName,
                                         const MethodDefRow& methodDef) const {
    if (version >= 24.2) {
        auto it = methodPointers.find(imageName);
        const std::vector<uint64_t>* ptrs = (it != methodPointers.end()) ? &it->second : nullptr;
        int idx = (int)((methodDef.token & 0x00FFFFFFull) - 1ull);
        if (ptrs && idx >= 0 && idx < (int)ptrs->size()) return (*ptrs)[(size_t)idx];
        return 0;
    } else {
        int mi = methodDef.methodIndex;
        if (mi >= 0 && mi < (int)genericMethodPointers.size()) return genericMethodPointers[(size_t)mi];
        return 0;
    }
}

std::string Il2CppContext::methodName(const MethodDefRow& methodDef) const {
    return meta.readString(methodDef.nameIndex);
}

long long Il2CppContext::fieldOffset(int typeIndex, int fieldIndexInType, int fieldIndex,
                                     bool isValueType, bool isStatic) const {
    long long offset = -1;
    if (fieldOffsetsArePointers) {
        uint64_t ptr = (typeIndex >= 0 && typeIndex < (int)fieldOffsetPtrs.size())
                           ? fieldOffsetPtrs[(size_t)typeIndex]
                           : 0;
        if (ptr > 0) {
            long long poff = bin.mapVaToOff(ptr);
            if (poff >= 0) {
                long long offPos = poff + 4LL * fieldIndexInType;
                if (offPos + 4 <= (long long)bin.data.size()) {
                    offset = leU32At(bin.data, (int)offPos);
                }
            }
        }
    } else {
        if (fieldIndex >= 0 && fieldIndex < (int)fieldOffsets.size()) {
            offset = (long long)fieldOffsets[(size_t)fieldIndex];
        }
    }
    if (offset > 0 && isValueType && !isStatic) {
        offset -= (bin.ptr == 8) ? 16 : 8;
    }
    return (offset != -1) ? offset : 0;
}

std::tuple<double, uint64_t, uint64_t> autoPlusInit(Elf64Binary& bin, Metadata& meta,
                                                    double versionIn, uint64_t codeRegIn,
                                                    uint64_t metaRegIn) {
    double version = versionIn;
    uint64_t codeReg = codeRegIn;
    uint64_t metaReg = metaRegIn;
    const uint64_t limit = 0x50000;
    int ptr = bin.ptr;
    (void)meta;
    if (codeReg != 0 && version >= 24.2) {
        auto code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr);
        if (code) {
            if (version == 31.0) {
                if ((code->count("genericMethodPointersCount") ? (*code)["genericMethodPointersCount"] : 0) > limit) {
                    codeReg -= (uint64_t)ptr * 2;
                } else {
                    version = 29.0;
                }
            }
            if (version == 29.0) {
                code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr);
                if (code && (code->count("genericMethodPointersCount") ? (*code)["genericMethodPointersCount"] : 0) > limit) {
                    version = 29.1;
                    codeReg -= (uint64_t)ptr * 2;
                }
            }
            if (version == 27.0) {
                code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr);
                if (code && (code->count("reversePInvokeWrapperCount") ? (*code)["reversePInvokeWrapperCount"] : 0) > limit) {
                    version = 27.1;
                    codeReg -= (uint64_t)ptr;
                }
            }
            if (version == 24.4) {
                codeReg -= (uint64_t)ptr * 2;
                code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr);
                if (code && (code->count("reversePInvokeWrapperCount") ? (*code)["reversePInvokeWrapperCount"] : 0) > limit) {
                    version = 24.5;
                    codeReg -= (uint64_t)ptr;
                }
            }
            if (version == 24.2) {
                code = readStruct(bin.data, bin.mapVaToOff(codeReg), CODE_REG_SPEC, version, ptr);
                if (code && (code->count("interopDataCount") ? (*code)["interopDataCount"] : 0) == 0) {
                    version = 24.3;
                    codeReg -= (uint64_t)ptr * 2;
                }
            }
        }
    }
    return std::make_tuple(version, codeReg, metaReg);
}

bool init(Il2CppContext& ctx, Elf64Binary& bin, double version,
          uint64_t codeReg, uint64_t metaReg) {
    auto code = bin.readFields(codeReg, CODE_REG_SPEC);
    auto metaRegFields = bin.readFields(metaReg, META_REG_SPEC);
    if (!code || !metaRegFields) return false;
    ctx.metaRegVa = metaReg;

    auto field = [&](const std::map<std::string, uint64_t>& m, const char* k) {
        auto it = m.find(k);
        return it != m.end() ? it->second : 0ull;
    };

    ctx.genericMethodPointers = bin.readPtrArray(field(*code, "genericMethodPointers"),
                                                 (int)field(*code, "genericMethodPointersCount"));
    ctx.invokerPointers = bin.readPtrArray(field(*code, "invokerPointers"),
                                           (int)field(*code, "invokerPointersCount"));
    if (field(*code, "reversePInvokeWrappers") != 0) {
        ctx.reversePinvokeWrappers = bin.readPtrArray(field(*code, "reversePInvokeWrappers"),
                                                      (int)field(*code, "reversePInvokeWrapperCount"));
    }
    if (field(*code, "unresolvedVirtualCallPointers") != 0) {
        ctx.unresolvedVirtualCallPointers = bin.readPtrArray(field(*code, "unresolvedVirtualCallPointers"),
                                                             (int)field(*code, "unresolvedVirtualCallCount"));
    }
    if (version < 27.0 && field(*code, "customAttributeGenerators") != 0) {
        ctx.customAttributeGenerators = bin.readPtrArray(field(*code, "customAttributeGenerators"),
                                                         (int)field(*code, "customAttributeCount"));
    }

    auto ptypes = bin.readPtrArray(field(*metaRegFields, "types"),
                                   (int)field(*metaRegFields, "typesCount"));
    for (uint64_t p : ptypes) {
        auto t = ctx.readType(p);
        if (t) ctx.types.push_back(*t);
    }

    int muCount = (int)field(*metaRegFields, "metadataUsagesCount");
    if (!ctx.meta.usagePairs.empty()) {
        long long maxDst = -1;
        for (const auto& pair : ctx.meta.usagePairs) {
            if ((long long)pair[0] > maxDst) maxDst = (long long)pair[0];
        }
        muCount = (int)maxDst + 1;
    }
    ctx.metadataUsages = bin.readPtrArray(field(*metaRegFields, "metadataUsages"), muCount);

    uint64_t foPtr = field(*metaRegFields, "fieldOffsets");
    int foCount = (int)field(*metaRegFields, "fieldOffsetsCount");
    if (version > 21.0 && foPtr != 0 && foCount > 0) {
        ctx.fieldOffsetPtrs = bin.readPtrArray(foPtr, foCount);
        ctx.fieldOffsetsArePointers = true;
    } else if (foPtr != 0 && foCount > 0) {
        ctx.fieldOffsets = bin.readPtrArray(foPtr, foCount);
    }

    if (version >= 24.2) {
        auto pmodules = bin.readPtrArray(field(*code, "codeGenModules"),
                                         (int)field(*code, "codeGenModulesCount"));
        std::map<std::string, std::map<std::string, uint64_t>> codegenByName;
        for (uint64_t pm : pmodules) {
            auto m = bin.readFields(pm, CODE_GEN_MODULE_SPEC);
            if (!m) continue;
            std::string name = bin.readCstr(field(*m, "moduleName"));
            int mpc = (int)field(*m, "methodPointerCount");
            auto ptrs = bin.readPtrArray(field(*m, "methodPointers"), mpc);
            if (!name.empty()) {
                ctx.methodPointers[name] = ptrs;
                codegenByName[name] = *m;
            }
        }
        if (version >= 27.0 && version < 29.0) {
            long long total = 0;
            for (const auto& img : ctx.meta.images) total += img.customAttributeCount;
            std::vector<uint64_t> gens((size_t)total, 0);
            for (const auto& img : ctx.meta.images) {
                std::string iname = ctx.meta.readString(img.nameIndex);
                auto it = codegenByName.find(iname);
                if (it == codegenByName.end()) continue;
                if (field(it->second, "customAttributeCacheGenerator") == 0) continue;
                int cnt = img.customAttributeCount;
                if (cnt <= 0) continue;
                auto ptrs = bin.readPtrArray(field(it->second, "customAttributeCacheGenerator"), cnt);
                int start = img.customAttributeStart;
                for (int k = 0; k < std::min(cnt, (int)gens.size() - start); k++) {
                    if (start + k >= 0) gens[(size_t)(start + k)] = ptrs[(size_t)k];
                }
            }
            ctx.customAttributeGenerators.clear();
            ctx.customAttributeGenerators.assign(gens.begin(), gens.end());
        }
    }

    auto pgis = bin.readPtrArray(field(*metaRegFields, "genericInsts"),
                                 (int)field(*metaRegFields, "genericInstsCount"));
    for (uint64_t p : pgis) {
        auto gi = ctx.readGenericInst(p);
        if (gi && gi->typeArgc > 0 && gi->typeArgc <= 64) ctx.genericInsts.push_back(*gi);
    }

    uint64_t specVa = field(*metaRegFields, "methodSpecs");
    int specCount = (int)field(*metaRegFields, "methodSpecsCount");
    for (int i = 0; i < specCount; i++) {
        long long off = bin.mapVaToOff(specVa + 12ull * (uint64_t)i);
        if (off < 0 || off + 12 > (long long)bin.data.size()) break;
        MethodSpec ms;
        ms.methodDefinitionIndex = leI32(bin.data, off);
        ms.classIndexIndex = leI32(bin.data, off + 4);
        ms.methodIndexIndex = leI32(bin.data, off + 8);
        ctx.methodSpecs.push_back(ms);
    }

    uint64_t gmt = field(*metaRegFields, "genericMethodTable");
    int gmtc = (int)field(*metaRegFields, "genericMethodTableCount");
    int ent = (version == 24.5 || version >= 27.1) ? 16 : 12;
    for (int i = 0; i < gmtc; i++) {
        long long off = bin.mapVaToOff(gmt + (uint64_t)ent * (uint64_t)i);
        if (off < 0 || off + ent > (long long)bin.data.size()) break;
        int gmi = leI32(bin.data, off);
        int methodIdx = leI32(bin.data, off + 4);
        if (gmi < 0 || gmi >= (int)ctx.methodSpecs.size()) continue;
        const MethodSpec& spec = ctx.methodSpecs[(size_t)gmi];
        int mdi = spec.methodDefinitionIndex;
        ctx.methodDefMethodSpecs[mdi].push_back(gmi);
        uint64_t mp = (methodIdx >= 0 && methodIdx < (int)ctx.genericMethodPointers.size())
                          ? ctx.genericMethodPointers[(size_t)methodIdx]
                          : 0;
        ctx.methodSpecGenericPointers[gmi] = mp;
    }
    return true;
}

}  // namespace il2cpp
