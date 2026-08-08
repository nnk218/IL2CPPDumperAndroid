#include "buildscript.h"

#include <algorithm>
#include <functional>
#include <map>
#include <set>

namespace il2cpp {

namespace {

// Ordered map with Java LinkedHashMap semantics: setting an existing key
// replaces the value but keeps its insertion position.
struct OrderedIntMap {
    std::vector<std::pair<int, int>> entries;
    void set(int key, int value) {
        for (auto& p : entries) {
            if (p.first == key) {
                p.second = value;
                return;
            }
        }
        entries.emplace_back(key, value);
    }
};

}  // namespace

JsonObject buildScript(Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta, double version) {
    JsonObject jsonOut;
    jsonOut.set("ScriptMethod", JsonArray());
    jsonOut.set("ScriptString", JsonArray());
    jsonOut.set("ScriptMetadata", JsonArray());
    jsonOut.set("ScriptMetadataMethod", JsonArray());
    jsonOut.set("Addresses", JsonArray());

    // image name per type def
    std::map<int, std::string> imageNames;
    for (const auto& img : meta.images) {
        std::string iname = meta.readString(img.nameIndex);
        int ts = img.typeStart;
        int tc = img.typeCount;
        int end = std::min(ts + tc, (int)meta.typeDefs.size());
        for (int t = ts; t < end; t++) imageNames[t] = iname;
    }

    JsonArray scriptMethod;
    scriptMethod.reserve(meta.methods.size());  // upper bound: avoid reallocations
    for (size_t tIdx = 0; tIdx < meta.typeDefs.size(); tIdx++) {
        const TypeDefRow& td = meta.typeDefs[tIdx];
        auto inameIt = imageNames.find((int)tIdx);
        const std::string& iname = (inameIt != imageNames.end()) ? inameIt->second : "";
        std::string typeName = ctx.typeDefName((long long)tIdx, false, true);
        int mstart = td.methodStart;
        int mcount = td.methodCount;
        int mend = std::min(mstart + mcount, (int)meta.methods.size());
        for (int i = mstart; i < mend; i++) {
            const MethodDefRow& md = meta.methods[(size_t)i];
            uint64_t mp = iname.empty() ? 0 : ctx.getMethodPointer(iname, md);
            if (mp > 0) {
                std::string mname = ctx.methodName(md);
                JsonObject e;
                e.set("Address", (int64_t)bin.getRva(mp));
                e.set("Name", typeName + "$$" + mname);
                e.set("Signature", "");
                e.set("TypeSignature", "");
                scriptMethod.push_back(std::move(e));
            }
            auto gmiIt = ctx.methodDefMethodSpecs.find(i);
            if (gmiIt != ctx.methodDefMethodSpecs.end()) {
                for (int gmi : gmiIt->second) {
                    auto gmpIt = ctx.methodSpecGenericPointers.find(gmi);
                    uint64_t gmp = (gmpIt != ctx.methodSpecGenericPointers.end()) ? gmpIt->second : 0;
                    if (gmp > 0) {
                        JsonObject e;
                        e.set("Address", (int64_t)bin.getRva(gmp));
                        e.set("Name", typeName + "$$" + ctx.methodName(md) + "<...>");
                        e.set("Signature", "");
                        e.set("TypeSignature", "");
                        scriptMethod.push_back(std::move(e));
                    }
                }
            }
        }
    }

    // Addresses
    std::vector<uint64_t> ordered;
    for (const auto& kv : ctx.methodPointers) ordered.insert(ordered.end(), kv.second.begin(), kv.second.end());
    ordered.insert(ordered.end(), ctx.genericMethodPointers.begin(), ctx.genericMethodPointers.end());
    ordered.insert(ordered.end(), ctx.invokerPointers.begin(), ctx.invokerPointers.end());
    ordered.insert(ordered.end(), ctx.reversePinvokeWrappers.begin(), ctx.reversePinvokeWrappers.end());
    ordered.insert(ordered.end(), ctx.unresolvedVirtualCallPointers.begin(), ctx.unresolvedVirtualCallPointers.end());
    if (version < 29.0) {
        ordered.insert(ordered.end(), ctx.customAttributeGenerators.begin(), ctx.customAttributeGenerators.end());
    }
    std::set<int64_t> sorted;
    for (uint64_t x : ordered) {
        if (x != 0) sorted.insert((int64_t)x);
    }
    JsonArray addresses;
    for (int64_t x : sorted) addresses.push_back(JsonValue((int64_t)bin.getRva((uint64_t)x)));

    jsonOut.set("ScriptMethod", std::move(scriptMethod));
    jsonOut.set("Addresses", std::move(addresses));

    scanMetadataUsageImpl(ctx, bin, meta, jsonOut, version);
    return jsonOut;
}

// --- scan_metadata_usage ---------------------------------------------------

void scanMetadataUsageImpl(Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta,
                           JsonObject& jsonOut, double version) {
    JsonArray scriptMetadata;
    JsonArray scriptString;
    JsonArray scriptMetaMethod;

    auto addTypeInfo = [&](int idx, uint64_t slotRva) {
        if (idx >= 0 && idx < (int)ctx.types.size()) {
            JsonObject e;
            e.set("Address", (int64_t)slotRva);
            e.set("Name", ctx.typeName(ctx.types[(size_t)idx], false, true) + "_TypeInfo");
            e.set("Signature", "");
            scriptMetadata.push_back(std::move(e));
        }
    };
    auto addTypeVar = [&](int idx, uint64_t slotRva) {
        if (idx >= 0 && idx < (int)ctx.types.size()) {
            JsonObject e;
            e.set("Address", (int64_t)slotRva);
            e.set("Name", ctx.typeName(ctx.types[(size_t)idx], false, true) + "_var");
            e.set("Signature", "");
            scriptMetadata.push_back(std::move(e));
        }
    };
    auto addMethodDef = [&](int idx, uint64_t slotRva) {
        if (idx < 0 || idx >= (int)meta.methods.size()) return;
        const MethodDefRow& md = meta.methods[(size_t)idx];
        int td = md.declaringType;
        std::string typeName = (td >= 0 && td < (int)meta.typeDefs.size())
                                   ? ctx.typeDefName(td, false, true)
                                   : "?";
        std::string iname = "";
        for (const auto& img : meta.images) {
            int ts = img.typeStart;
            int tc = img.typeCount;
            if (td >= ts && td < ts + tc) {
                iname = meta.readString(img.nameIndex);
                break;
            }
        }
        uint64_t mptr = iname.empty() ? 0 : ctx.getMethodPointer(iname, md);
        JsonObject e;
        e.set("Address", (int64_t)slotRva);
        e.set("Name", "Method$" + typeName + "." + ctx.methodName(md) + "()");
        if (mptr > 0) e.set("MethodAddress", (int64_t)bin.getRva(mptr));
        scriptMetaMethod.push_back(std::move(e));
    };
    auto addFieldInfo = [&](int idx, uint64_t slotRva) {
        if (idx < 0 || idx >= (int)meta.fieldsRefs.size()) return;
        const FieldRefRow& fr = meta.fieldsRefs[(size_t)idx];
        if (fr.typeIndex >= 0 && fr.typeIndex < (int)ctx.types.size()) {
            const Il2CppTypeInfo& t = ctx.types[(size_t)fr.typeIndex];
            long long tdIdx = ctx.getTypeDef(t);
            if (tdIdx >= 0 && tdIdx < (long long)meta.typeDefs.size()) {
                const TypeDefRow& td = meta.typeDefs[(size_t)tdIdx];
                int fi = td.fieldStart + fr.fieldIndex;
                if (fi >= 0 && fi < (int)meta.fields.size()) {
                    std::string fname = meta.readString(meta.fields[(size_t)fi].nameIndex);
                    JsonObject e;
                    e.set("Address", (int64_t)slotRva);
                    e.set("Name", "Field$" + ctx.typeName(t, false, true) + "." + fname);
                    e.set("Signature", "");
                    scriptMetadata.push_back(std::move(e));
                }
            }
        }
    };
    auto addStringLiteral = [&](int idx, uint64_t slotRva) {
        if (idx >= 0 && idx < (int)meta.stringLiterals.size()) {
            JsonObject e;
            e.set("Address", (int64_t)slotRva);
            e.set("Value", meta.stringLiterals[(size_t)idx]);
            scriptString.push_back(std::move(e));
        }
    };
    auto addMethodRef = [&](int idx, uint64_t slotRva) {
        if (idx < 0 || idx >= (int)ctx.methodSpecs.size()) return;
        auto gmpIt = ctx.methodSpecGenericPointers.find(idx);
        uint64_t gmp = (gmpIt != ctx.methodSpecGenericPointers.end()) ? gmpIt->second : 0;
        JsonObject e;
        e.set("Address", (int64_t)slotRva);
        e.set("Name", "Method$<spec>.<...>()");
        if (gmp > 0) e.set("MethodAddress", (int64_t)bin.getRva(gmp));
        scriptMetaMethod.push_back(std::move(e));
    };

    UsageHandler hTypeInfo = addTypeInfo;
    UsageHandler hTypeVar = addTypeVar;
    UsageHandler hMethodDef = addMethodDef;
    UsageHandler hFieldInfo = addFieldInfo;
    UsageHandler hStringLiteral = addStringLiteral;
    UsageHandler hMethodRef = addMethodRef;

    if (version < 27.0) {
        scanUsageOldImpl(ctx, bin, meta, hTypeInfo, hTypeVar, hMethodDef, hFieldInfo,
                         hStringLiteral, hMethodRef);
    } else {
        for (const auto& r : bin.dataScanRanges()) {
            uint64_t pos = r.first;
            uint64_t last = std::min(r.second, (uint64_t)bin.data.size()) - (uint64_t)bin.ptr;
            while (pos <= last) {
                uint64_t v = (bin.ptr == 8) ? leU64(bin.data, (long)pos) : leU32(bin.data, (long)pos);
                if (v < 0xFFFFFFFFull && (v & 1ull) == 1ull) {
                    uint64_t usage = (v >> 29) & 0x7ull;
                    uint64_t decoded = (v & 0x1FFFFFFEll) >> 1;
                    if (usage >= 1 && usage <= 6 && v == ((usage << 29) | (decoded << 1)) + 1ull) {
                        uint64_t va = bin.mapOffToVa(pos);
                        uint64_t slotRva = bin.getRva(va);
                        if (slotRva > 0) {
                            switch (usage) {
                            case 1: addTypeInfo((int)decoded, slotRva); break;
                            case 2: addTypeVar((int)decoded, slotRva); break;
                            case 3: addMethodDef((int)decoded, slotRva); break;
                            case 4: addFieldInfo((int)decoded, slotRva); break;
                            case 5: addStringLiteral((int)decoded, slotRva); break;
                            case 6: addMethodRef((int)decoded, slotRva); break;
                            }
                        }
                    }
                }
                pos += (uint64_t)bin.ptr;
            }
        }
    }

    jsonOut.set("ScriptMetadata", std::move(scriptMetadata));
    jsonOut.set("ScriptString", std::move(scriptString));
    jsonOut.set("ScriptMetadataMethod", std::move(scriptMetaMethod));
}

void scanUsageOldImpl(
    Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta,
    const std::function<void(int, uint64_t)>& addTypeInfo,
    const std::function<void(int, uint64_t)>& addTypeVar,
    const std::function<void(int, uint64_t)>& addMethodDef,
    const std::function<void(int, uint64_t)>& addFieldInfo,
    const std::function<void(int, uint64_t)>& addStringLiteral,
    const std::function<void(int, uint64_t)>& addMethodRef) {
    std::map<int, OrderedIntMap> usageDic;
    for (const auto& ul : meta.usageLists) {
        int start = (int)ul[0];
        int count = (int)ul[1];
        for (int i = 0; i < count; i++) {
            int off = start + i;
            if (off >= 0 && off < (int)meta.usagePairs.size()) {
                const auto& pair = meta.usagePairs[(size_t)off];
                int usage = (int)((pair[1] & 0xE0000000ull) >> 29);
                int decoded = (int)((pair[1] & 0x1FFFFFFEll) >> 1);
                if (usage >= 1 && usage <= 6) {
                    usageDic[usage].set((int)pair[0], decoded);
                }
            }
        }
    }
    for (const auto& kv : usageDic) {
        int usage = kv.first;
        for (const auto& e : kv.second.entries) {
            int dst = e.first;
            int decoded = e.second;
            if (dst >= 0 && dst < (int)ctx.metadataUsages.size()) {
                uint64_t slotVa = ctx.metadataUsages[(size_t)dst];
                if (slotVa > 0) {
                    uint64_t slotRva = bin.getRva(slotVa);
                    switch (usage) {
                    case 1: addTypeInfo(decoded, slotRva); break;
                    case 2: addTypeVar(decoded, slotRva); break;
                    case 3: addMethodDef(decoded, slotRva); break;
                    case 4: addFieldInfo(decoded, slotRva); break;
                    case 5: addStringLiteral(decoded, slotRva); break;
                    case 6: addMethodRef(decoded, slotRva); break;
                    }
                }
            }
        }
    }
}

}  // namespace il2cpp
