#include "elf.h"

#include <algorithm>
#include <cmath>
#include <cstring>

#include "sha256.h"

namespace il2cpp {

bool inVersionRange(double version, const std::vector<VersionRange>& ranges) {
    for (const auto& r : ranges) {
        bool lo = (r.min != r.min) ? true : version >= r.min;  // NaN => unbounded
        bool hi = (r.max != r.max) ? true : version <= r.max;
        if (lo && hi) return true;
    }
    return false;
}

uint64_t leU64(const std::vector<uint8_t>& d, long off) {
    const auto p = (size_t)off;
    return ((uint64_t)d[p] & 0xFF) |
           ((uint64_t)d[p + 1] & 0xFF) << 8 |
           ((uint64_t)d[p + 2] & 0xFF) << 16 |
           ((uint64_t)d[p + 3] & 0xFF) << 24 |
           ((uint64_t)d[p + 4] & 0xFF) << 32 |
           ((uint64_t)d[p + 5] & 0xFF) << 40 |
           ((uint64_t)d[p + 6] & 0xFF) << 48 |
           ((uint64_t)d[p + 7] & 0xFF) << 56;
}

uint32_t leU32(const std::vector<uint8_t>& d, long off) {
    const auto p = (size_t)off;
    return ((uint32_t)d[p] & 0xFF) |
           ((uint32_t)d[p + 1] & 0xFF) << 8 |
           ((uint32_t)d[p + 2] & 0xFF) << 16 |
           ((uint32_t)d[p + 3] & 0xFF) << 24;
}

uint16_t leU16(const std::vector<uint8_t>& d, long off) {
    const auto p = (size_t)off;
    return (uint16_t)(((uint16_t)d[p] & 0xFF) | ((uint16_t)d[p + 1] & 0xFF) << 8);
}

int64_t leI64(const std::vector<uint8_t>& d, long off) { return (int64_t)leU64(d, off); }

int32_t leI32(const std::vector<uint8_t>& d, long off) { return (int32_t)leU32(d, off); }

int16_t leI16(const std::vector<uint8_t>& d, long off) { return (int16_t)leU16(d, off); }

uint32_t leU32At(const std::vector<uint8_t>& d, long off) { return leU32(d, off); }

float leF32(const std::vector<uint8_t>& d, long off) {
    uint32_t bits = leU32(d, off);
    float f;
    memcpy(&f, &bits, 4);
    return f;
}

double leF64(const std::vector<uint8_t>& d, long off) {
    uint64_t bits = leU64(d, off);
    double x;
    memcpy(&x, &bits, 8);
    return x;
}

Elf64Binary::Elf64Binary(std::vector<uint8_t>& data) : data(data) {
    if (data.size() < 64 || data[0] != 0x7F || data[1] != 'E' || data[2] != 'L' ||
        data[3] != 'F') {
        throw ElfError("not an ELF file");
    }
    if (data[4] != 2) throw ElfError("only 64-bit ELF supported");
    uint64_t ePhoff = u64(32);
    uint64_t eShoff = u64(40);
    machine = u16(18);
    uint64_t ePhentsize = u16(54);
    uint64_t ePhnum = u16(56);
    uint64_t eShentsize = u16(58);
    uint64_t eShnum = u16(60);
    uint64_t eShstrndx = u16(62);

    for (uint64_t i = 0; i < ePhnum; i++) {
        uint64_t p = ePhoff + i * ePhentsize;
        if (p + 56 > data.size()) break;
        phdrs.push_back(Phdr{
            u32(p), u32(p + 4), u64(p + 8), u64(p + 16),
            u64(p + 24), u64(p + 32), u64(p + 40), u64(p + 48),
        });
    }

    if (eShoff != 0 && eShnum != 0) {
        for (uint64_t i = 0; i < eShnum; i++) {
            if (eShoff + (i + 1) * eShentsize > data.size()) break;
            uint64_t s = eShoff + i * eShentsize;
            shdrs.push_back(Shdr{
                u32(s), u32(s + 4), u64(s + 8), u64(s + 16),
                u64(s + 24), u64(s + 32), u32(s + 40), u32(s + 44),
                u64(s + 48), u64(s + 56),
            });
        }
    }

    if (!shdrs.empty() && eShstrndx < shdrs.size() && shdrs[eShstrndx].type != 0) {
        const Shdr& shstr = shdrs[eShstrndx];
        uint64_t off = shstr.offset;
        uint64_t end = std::min(off + shstr.size, (uint64_t)data.size());
        for (const auto& s : shdrs) {
            uint64_t start = s.name;
            int idx = (start >= end - off) ? -1 : indexOf0((long)(off + start), (long)end);
            sectionNames.push_back(idx >= 0 ? decode((long)(off + start), idx) : "");
        }
    } else {
        sectionNames.assign(shdrs.size(), "");
    }
}

uint16_t Elf64Binary::u16(long off) const {
    return (uint16_t)(((uint16_t)data[off] & 0xFF) | ((uint16_t)data[off + 1] & 0xFF) << 8);
}

uint32_t Elf64Binary::u32(long off) const { return leU32(data, off); }

uint64_t Elf64Binary::u64(long off) const { return leU64(data, off); }

int64_t Elf64Binary::i64(long off) const { return (int64_t)u64(off); }

void Elf64Binary::writeU64(long off, uint64_t value) const {
    data[off] = (uint8_t)value;
    data[off + 1] = (uint8_t)(value >> 8);
    data[off + 2] = (uint8_t)(value >> 16);
    data[off + 3] = (uint8_t)(value >> 24);
    data[off + 4] = (uint8_t)(value >> 32);
    data[off + 5] = (uint8_t)(value >> 40);
    data[off + 6] = (uint8_t)(value >> 48);
    data[off + 7] = (uint8_t)(value >> 56);
}

int Elf64Binary::indexOf0(long start, long end) const {
    for (long i = start; i < end; i++) {
        if (data[i] == 0) return (int)i;
    }
    return -1;
}

std::string Elf64Binary::decode(long start, int end) const {
    int len = end - (int)start;
    if (len <= 0) return "";
    return std::string((const char*)data.data() + start, (size_t)len);
}

long long Elf64Binary::mapVaToOff(uint64_t va) const {
    for (const auto& p : phdrs) {
        if (p.type != 1) continue;
        if (p.vaddr <= va && va < p.vaddr + p.memsz) return (long long)(va - p.vaddr + p.offset);
    }
    return -1;
}

uint64_t Elf64Binary::mapOffToVa(uint64_t off) const {
    for (const auto& p : phdrs) {
        if (p.type == 1 && p.offset <= off && off < p.offset + p.filesz) {
            return off - p.offset + p.vaddr;
        }
    }
    return 0;
}

std::optional<std::map<std::string, uint64_t>> Elf64Binary::readFields(
    uint64_t va, const std::vector<SpecField>& spec) const {
    long long vaOff = mapVaToOff(va);
    if (vaOff < 0 ||
        (uint64_t)vaOff + (uint64_t)ptr * spec.size() > data.size()) {
        return std::nullopt;
    }
    std::map<std::string, uint64_t> out;
    uint64_t cur = (uint64_t)vaOff;
    for (const auto& f : spec) {
        if (!inVersionRange(version, f.ranges)) continue;
        out[f.name] = (ptr == 8) ? u64((long)cur) : u32((long)cur);
        cur += (uint64_t)ptr;
    }
    return out;
}

std::optional<uint64_t> Elf64Binary::readU64(uint64_t va) const {
    long long off = mapVaToOff(va);
    if (off < 0 || off + 8 > (long long)data.size()) return std::nullopt;
    return u64(off);
}

std::optional<uint64_t> Elf64Binary::readI64(uint64_t va) const {
    auto v = readU64(va);
    if (!v) return std::nullopt;
    // Kotlin: `if (v >= 1L shl 63) null else v`; 1L shl 63 == INT64_MIN so the
    // condition is always true in Kotlin. Keep the same semantics.
    int64_t sv = (int64_t)*v;
    return sv >= INT64_MIN ? std::nullopt : std::optional<uint64_t>((uint64_t)sv);
}

std::vector<uint64_t> Elf64Binary::readU64Array(uint64_t va, int count) const {
    std::vector<uint64_t> out;
    if (count <= 0) return out;
    long long off = mapVaToOff(va);
    if (off < 0 || off + 8 * count > (long long)data.size()) return out;
    for (int i = 0; i < count; i++) out.push_back(u64(off + 8 * i));
    return out;
}

std::optional<uint64_t> Elf64Binary::readPtr(uint64_t va) const {
    long long off = mapVaToOff(va);
    if (off < 0 || off + ptr > (long long)data.size()) return std::nullopt;
    return ptr == 8 ? std::optional<uint64_t>(u64(off))
                    : std::optional<uint64_t>(u32(off));
}

std::vector<uint64_t> Elf64Binary::readPtrArray(uint64_t va, int count) const {
    std::vector<uint64_t> out;
    if (count <= 0) return out;
    long long off = mapVaToOff(va);
    if (off < 0 || off + ptr * (long long)count > (long long)data.size()) return out;
    for (int i = 0; i < count; i++) {
        out.push_back(ptr == 8 ? u64(off + 8 * i) : u32(off + 4 * i));
    }
    return out;
}

std::string Elf64Binary::readCstr(uint64_t va) const {
    long long off = mapVaToOff(va);
    if (off < 0 || off >= (long long)data.size()) return "";
    int end = indexOf0(off, (long)data.size());
    return decode(off, end >= 0 ? end : (int)data.size());
}

std::vector<std::pair<uint64_t, uint64_t>> Elf64Binary::dataScanRanges() const {
    std::vector<std::pair<uint64_t, uint64_t>> ranges;
    for (const auto& p : phdrs) {
        if (p.type != 1 || p.filesz == 0) continue;
        if (p.flags == 2 || p.flags == 4 || p.flags == 6) {
            ranges.emplace_back(p.offset, p.offset + p.filesz);
        }
    }
    return ranges;
}

std::vector<std::pair<uint64_t, uint64_t>> Elf64Binary::execScanRanges() const {
    std::vector<std::pair<uint64_t, uint64_t>> ranges;
    for (const auto& p : phdrs) {
        if (p.type != 1 || p.filesz == 0) continue;
        if (p.flags == 1 || p.flags == 3 || p.flags == 5 || p.flags == 7) {
            ranges.emplace_back(p.offset, p.offset + p.filesz);
        }
    }
    return ranges;
}

std::vector<std::pair<uint64_t, uint64_t>> Elf64Binary::vaDataRanges() const {
    std::vector<std::pair<uint64_t, uint64_t>> ranges;
    for (const auto& p : phdrs) {
        if (p.type != 1 || p.memsz == 0) continue;
        if (p.flags == 2 || p.flags == 4 || p.flags == 6) {
            ranges.emplace_back(p.vaddr, p.vaddr + p.memsz);
        }
    }
    return ranges;
}

std::vector<std::pair<uint64_t, uint64_t>> Elf64Binary::vaExecRanges() const {
    std::vector<std::pair<uint64_t, uint64_t>> ranges;
    for (const auto& p : phdrs) {
        if (p.type != 1 || p.memsz == 0) continue;
        if (p.flags == 1 || p.flags == 3 || p.flags == 5 || p.flags == 7) {
            ranges.emplace_back(p.vaddr, p.vaddr + p.memsz);
        }
    }
    return ranges;
}

std::vector<Sym> Elf64Binary::readSymtable() const {
    std::vector<Sym> syms;
    const uint64_t defEntsize = 24;
    for (size_t i = 0; i < shdrs.size(); i++) {
        const Shdr& s = shdrs[i];
        if (s.type != 2 && s.type != 11) continue;  // SHT_SYMTAB / SHT_DYNSYM
        const std::string& secName = sectionNames[i];
        std::vector<uint8_t> strtab;
        if (s.link < shdrs.size()) {
            const Shdr& st = shdrs[s.link];
            uint64_t off = st.offset;
            uint64_t end = std::min(off + st.size, (uint64_t)data.size());
            if (off < end) {
                strtab.assign(data.begin() + off, data.begin() + end);
            }
        }
        if (strtab.empty()) continue;
        uint64_t entsize = s.entsize != 0 ? s.entsize : defEntsize;
        uint64_t count = entsize ? s.size / entsize : 0;
        for (uint64_t j = 0; j < count; j++) {
            long off = (long)(s.offset + j * entsize);
            if (off + 24 > (long)data.size()) continue;
            uint32_t stName = u32(off);
            uint64_t stShndx = u16(off + 6);
            uint64_t stValue = u64(off + 8);
            if (stName >= strtab.size()) continue;
            size_t e = stName;
            while (e < strtab.size() && strtab[e] != 0) e++;
            std::string nm;
            if (e < strtab.size() && e > stName) {
                nm.assign((const char*)strtab.data() + stName, e - stName);
            }
            if (!nm.empty() && (secName == ".dynsym" || stShndx != 0)) {
                syms.push_back(Sym{nm, stValue});
            }
        }
    }
    return syms;
}

std::pair<uint64_t, uint64_t> Elf64Binary::symbolSearch() const {
    uint64_t codeReg = 0, metaReg = 0;
    for (const auto& sym : readSymtable()) {
        if (sym.name == "g_CodeRegistration") codeReg = sym.value;
        else if (sym.name == "g_MetadataRegistration") metaReg = sym.value;
    }
    return {codeReg, metaReg};
}

std::optional<uint64_t> Elf64Binary::dynVal(int64_t tag) const {
    for (const auto& p : phdrs) {
        if (p.type != 2) continue;  // PT_DYNAMIC
        uint64_t off = p.offset;
        uint64_t end = off + p.filesz;
        uint64_t pos = off;
        while (pos + 16 <= end) {
            int64_t dTag = (int64_t)u64((long)pos);
            int64_t dUn = (int64_t)u64((long)pos + 8);
            if (dTag == tag) return dUn >= 0 ? std::optional<uint64_t>((uint64_t)dUn) : std::nullopt;
            if (dTag == 0) break;
            pos += 16;
        }
    }
    return std::nullopt;
}

void Elf64Binary::applyRelocations() {
    auto dRela = dynVal(7);       // DT_RELA
    auto dRelasz = dynVal(8);     // DT_RELASZ
    auto dRel = dynVal(17);       // DT_REL
    auto dRelsz = dynVal(18);     // DT_RELSZ
    auto dJmprel = dynVal(23);    // DT_JMPREL
    auto dPltrelsz = dynVal(2);   // DT_PLTRELSZ

    std::vector<uint64_t> symValues;
    auto dSymtab = dynVal(6);     // DT_SYMTAB
    auto dSyment = dynVal(11);    // DT_SYMENT
    if (dSymtab) {
        long long off = mapVaToOff(*dSymtab);
        if (off >= 0) {
            uint64_t ent = dSyment.value_or(24);
            uint64_t pos = (uint64_t)off;
            while (pos + 24 <= data.size()) {
                symValues.push_back(u64((long)pos + 8));
                pos += ent;
            }
        }
    }

    auto reloc = [&](uint64_t addrVa, uint64_t sym, uint64_t addend, bool relative,
                     bool symbolResolved) {
        long long poff = mapVaToOff(addrVa);
        if (poff < 0 || poff + 8 > (long long)data.size()) return;
        if (relative) {
            writeU64(poff, addend);
        } else if (symbolResolved && sym < symValues.size()) {
            writeU64(poff, symValues[sym] + addend);
        }
    };

    if (machine == 183) {  // AArch64
        if (dRela && dRelasz && *dRelasz != 0) {
            long long roff = mapVaToOff(*dRela);
            if (roff >= 0) {
                uint64_t pos = (uint64_t)roff;
                uint64_t stop = (uint64_t)roff + *dRelasz - 23;
                while (pos < stop) {
                    uint64_t rOffset = u64((long)pos);
                    uint64_t rInfo = u64((long)pos + 8);
                    uint64_t rAddend = (uint64_t)i64((long)pos + 16);
                    uint64_t typ = rInfo & 0xFFFFFFFFull;
                    uint64_t sym = rInfo >> 32;
                    if (typ == 0x401) reloc(rOffset, sym, rAddend, false, true);   // R_AARCH64_ABS64
                    else if (typ == 0x403) reloc(rOffset, sym, rAddend, true, true); // R_AARCH64_RELATIVE
                    pos += 24;
                }
            }
        }
    } else if (machine == 62) {  // x86-64
        if (dRela && dRelasz && *dRelasz != 0) {
            long long roff = mapVaToOff(*dRela);
            if (roff >= 0) {
                uint64_t pos = (uint64_t)roff;
                uint64_t stop = (uint64_t)roff + *dRelasz - 23;
                while (pos < stop) {
                    uint64_t rOffset = u64((long)pos);
                    uint64_t rInfo = u64((long)pos + 8);
                    uint64_t rAddend = (uint64_t)i64((long)pos + 16);
                    uint64_t typ = rInfo & 0xFFFFFFFFull;
                    uint64_t sym = rInfo >> 32;
                    if (typ == 1) reloc(rOffset, sym, rAddend, false, true);   // R_X86_64_64
                    else if (typ == 8) reloc(rOffset, sym, rAddend, true, true); // R_X86_64_RELATIVE
                    pos += 24;
                }
            }
        }
        if (dJmprel && dPltrelsz && *dPltrelsz != 0) {
            long long roff = mapVaToOff(*dJmprel);
            if (roff >= 0) {
                uint64_t pos = (uint64_t)roff;
                uint64_t stop = (uint64_t)roff + *dPltrelsz - 23;
                while (pos < stop) {
                    uint64_t rOffset = u64((long)pos);
                    uint64_t rInfo = u64((long)pos + 8);
                    uint64_t rAddend = (uint64_t)i64((long)pos + 16);
                    uint64_t typ = rInfo & 0xFFFFFFFFull;
                    uint64_t sym = rInfo >> 32;
                    if (typ == 1 || typ == 8) reloc(rOffset, sym, rAddend, typ == 8, true);
                    pos += 24;
                }
            }
        }
        if (dRel && dRelsz && *dRelsz != 0) {
            long long roff = mapVaToOff(*dRel);
            if (roff >= 0) {
                uint64_t pos = (uint64_t)roff;
                uint64_t stop = (uint64_t)roff + *dRelsz - 15;
                while (pos < stop) {
                    uint64_t rOffset = u64((long)pos);
                    uint64_t rInfo = u64((long)pos + 8);
                    uint64_t typ = rInfo & 0xFFFFFFFFull;
                    uint64_t sym = rInfo >> 32;
                    if (typ == 1) reloc(rOffset, sym, 0, false, true);
                    else if (typ == 8) reloc(rOffset, sym, 0, true, true);
                    pos += 16;
                }
            }
        }
    }
}

std::string sha256Of(const std::vector<uint8_t>& d) {
    return sha256Hex(d.data(), d.size());
}

}  // namespace il2cpp
