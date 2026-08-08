#pragma once
#include <cstdint>
#include <functional>

#include "context.h"
#include "elf.h"
#include "json.h"
#include "metadata.h"

namespace il2cpp {

// Port of BuildScript.kt buildScript / scanMetadataUsage / scanUsageOld
// (mirrors dump_game.py build_script / scan_metadata_usage).
JsonObject buildScript(Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta, double version);

using UsageHandler = std::function<void(int, uint64_t)>;

void scanMetadataUsageImpl(Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta,
                           JsonObject& jsonOut, double version);

void scanUsageOldImpl(Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta,
                      const UsageHandler& addTypeInfo, const UsageHandler& addTypeVar,
                      const UsageHandler& addMethodDef, const UsageHandler& addFieldInfo,
                      const UsageHandler& addStringLiteral, const UsageHandler& addMethodRef);

}  // namespace il2cpp
