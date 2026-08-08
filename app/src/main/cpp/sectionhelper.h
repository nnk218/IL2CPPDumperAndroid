#pragma once
#include <cstdint>
#include <functional>
#include <optional>
#include <vector>

#include "elf.h"
#include "metadata.h"

namespace il2cpp {

// Port of SectionHelper.kt (mirrors dump_game.py SectionHelper): finds the
// code/metadata registration structs in stripped binaries.
class SectionHelper {
public:
    Elf64Binary& bin;
    double version;
    int methodCount;
    int typeDefsCount;
    int imageCount;
    int metadataUsagesCount;

    std::function<void(float)> progress;

    SectionHelper(Elf64Binary& bin, double version, int methodCount, int typeDefsCount,
                  int imageCount, int metadataUsagesCount = 0);

    uint64_t findCodeRegistration();
    uint64_t findMetadataRegistration();

private:
    std::vector<uint64_t> refValues;
    std::vector<uint64_t> refVaddr;
    std::vector<int> refOrder;
    bool refBuilt = false;

    void buildRefIndex();
    static void sortByValue(std::vector<int>& order, const std::vector<uint64_t>& values);
    static bool less(int a, int b, const std::vector<uint64_t>& values);
    std::vector<uint64_t> findReference(uint64_t addr);
    uint64_t findCodeRegistrationOld();
    uint64_t findCodeRegistrationIn(const std::vector<std::pair<uint64_t, uint64_t>>& ranges);
    uint64_t findMetadataRegistrationOld();
    static std::vector<uint64_t> readArrayU64(const std::vector<uint8_t>& d, uint64_t off, int count);
    static std::vector<uint64_t> readArrayU32(const std::vector<uint8_t>& d, uint64_t off, int count);
};

}  // namespace il2cpp
