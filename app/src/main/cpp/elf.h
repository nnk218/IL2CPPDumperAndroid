#pragma once
#include <cstdint>
#include <map>
#include <optional>
#include <stdexcept>
#include <string>
#include <vector>

namespace il2cpp {

class ElfError : public std::runtime_error {
public:
    explicit ElfError(const std::string& m) : std::runtime_error(m) {}
};

// Version-gated registration struct field (mirrors Specs.kt SpecField).
struct VersionRange {
    // NaN (std::numeric_limits<double>::quiet_NaN()) means unbounded.
    double min;
    double max;
};
struct SpecField {
    std::string name;
    std::vector<VersionRange> ranges;
};

bool inVersionRange(double version, const std::vector<VersionRange>& ranges);

// little-endian readers over a raw byte buffer (Long offsets)
uint64_t leU64(const std::vector<uint8_t>& d, long off);
uint32_t leU32(const std::vector<uint8_t>& d, long off);
uint16_t leU16(const std::vector<uint8_t>& d, long off);
int64_t leI64(const std::vector<uint8_t>& d, long off);
int32_t leI32(const std::vector<uint8_t>& d, long off);
int16_t leI16(const std::vector<uint8_t>& d, long off);
uint32_t leU32At(const std::vector<uint8_t>& d, long off);
float leF32(const std::vector<uint8_t>& d, long off);
double leF64(const std::vector<uint8_t>& d, long off);

struct Phdr {
    uint64_t type, flags, offset, vaddr, paddr, filesz, memsz, align;
};

struct Shdr {
    uint64_t name, type, flags, addr, offset, size, link, info, addralign, entsize;
};

struct Sym {
    std::string name;
    uint64_t value;
};

class Elf64Binary {
public:
    // Mutable: applyRelocations() rewrites entries in place, like the Kotlin port.
    std::vector<uint8_t>& data;
    int ptr = 8;
    double version = 0.0;

    uint64_t machine = 0;
    std::vector<Phdr> phdrs;
    std::vector<Shdr> shdrs;
    std::vector<std::string> sectionNames;

    explicit Elf64Binary(std::vector<uint8_t>& data);

    // readers
    uint16_t u16(long off) const;
    uint32_t u32(long off) const;
    uint64_t u64(long off) const;
    int64_t i64(long off) const;
    void writeU64(long off, uint64_t value) const;

    // VA <-> file-offset mapping
    long long mapVaToOff(uint64_t va) const;  // -1 when unmapped
    uint64_t mapOffToVa(uint64_t off) const;
    uint64_t getRva(uint64_t va) const { return va; }

    // reads
    std::optional<std::map<std::string, uint64_t>> readFields(
        uint64_t va, const std::vector<SpecField>& spec) const;
    std::optional<uint64_t> readU64(uint64_t va) const;
    std::optional<uint64_t> readI64(uint64_t va) const;
    std::vector<uint64_t> readU64Array(uint64_t va, int count) const;
    std::optional<uint64_t> readPtr(uint64_t va) const;
    std::vector<uint64_t> readPtrArray(uint64_t va, int count) const;
    std::string readCstr(uint64_t va) const;

    // scan ranges (segment flags: 4=PF_R, 2=PF_W, 1=PF_X) as (start, end)
    std::vector<std::pair<uint64_t, uint64_t>> dataScanRanges() const;
    std::vector<std::pair<uint64_t, uint64_t>> execScanRanges() const;
    std::vector<std::pair<uint64_t, uint64_t>> vaDataRanges() const;
    std::vector<std::pair<uint64_t, uint64_t>> vaExecRanges() const;

    // symbol table + registration search
    std::vector<Sym> readSymtable() const;
    std::pair<uint64_t, uint64_t> symbolSearch() const;

    // dynamic section + relocations (apply_relocations)
    void applyRelocations();

private:
    int indexOf0(long start, long end) const;
    std::string decode(long start, int end) const;
    std::optional<uint64_t> dynVal(int64_t tag) const;
};

// Mirrors Elf.kt sha256Of: lowercase hex digest of the buffer.
std::string sha256Of(const std::vector<uint8_t>& d);

}  // namespace il2cpp
