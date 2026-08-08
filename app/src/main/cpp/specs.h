#pragma once
#include <cstdint>
#include <map>
#include <optional>
#include <vector>

#include "elf.h"

namespace il2cpp {

// Port of Specs.kt readStruct / structSize / CODE_REG_SPEC / META_REG_SPEC /
// CODE_GEN_MODULE_SPEC (mirrors dump_game.py read_struct + the *_SPEC lists).
std::optional<std::map<std::string, uint64_t>> readStruct(
    const std::vector<uint8_t>& data, long long vaOff,
    const std::vector<SpecField>& spec, double version, int ptr);

int structSize(double version, const std::vector<SpecField>& spec, int ptr);

extern const std::vector<SpecField> CODE_REG_SPEC;
extern const std::vector<SpecField> META_REG_SPEC;
extern const std::vector<SpecField> CODE_GEN_MODULE_SPEC;

}  // namespace il2cpp
