#include "sectionhelper.h"

#include <algorithm>
#include <cstring>

namespace il2cpp {

SectionHelper::SectionHelper(Elf64Binary& bin, double version, int methodCount,
                             int typeDefsCount, int imageCount, int metadataUsagesCount)
    : bin(bin), version(version), methodCount(methodCount), typeDefsCount(typeDefsCount),
      imageCount(imageCount), metadataUsagesCount(metadataUsagesCount) {}

void SectionHelper::buildRefIndex() {
    int ptr = bin.ptr;
    uint64_t n = 0;
    auto ranges = bin.dataScanRanges();
    for (const auto& r : ranges) {
        uint64_t off = r.first;
        uint64_t end = r.second;
        uint64_t pos = off;
        while (pos < std::max(off, end - (uint64_t)ptr)) {
            if (pos + (uint64_t)ptr > end) break;
            uint64_t v = (ptr == 8) ? leU64(bin.data, (long)pos) : leU32(bin.data, (long)pos);
            if (bin.mapVaToOff(v) >= 0) n++;
            pos += (uint64_t)ptr;
        }
    }
    std::vector<uint64_t> values(n);
    std::vector<uint64_t> vaddr(n);
    std::vector<int> order(n);
    uint64_t k = 0;
    uint64_t totalBytes = 0;
    for (const auto& r : ranges) totalBytes += r.second - r.first;
    uint64_t done = 0;
    for (const auto& r : ranges) {
        uint64_t off = r.first;
        uint64_t end = r.second;
        uint64_t pos = off;
        while (pos < std::max(off, end - (uint64_t)ptr)) {
            if (pos + (uint64_t)ptr > end) break;
            uint64_t v = (ptr == 8) ? leU64(bin.data, (long)pos) : leU32(bin.data, (long)pos);
            if (bin.mapVaToOff(v) >= 0) {
                values[k] = v;
                vaddr[k] = bin.mapOffToVa(pos);
                order[k] = (int)k;
                k++;
            }
            pos += (uint64_t)ptr;
        }
        if (progress && totalBytes > 0) {
            done += end - off;
            progress((float)done / (float)totalBytes);
        }
    }
    sortByValue(order, values);
    refValues = std::move(values);
    refVaddr = std::move(vaddr);
    refOrder = std::move(order);
    refBuilt = true;
}

bool SectionHelper::less(int a, int b, const std::vector<uint64_t>& values) {
    uint64_t va = values[(size_t)a];
    uint64_t vb = values[(size_t)b];
    if (va != vb) return va < vb;
    return a < b;
}

void SectionHelper::sortByValue(std::vector<int>& order, const std::vector<uint64_t>& values) {
    std::vector<int> stack(order.size() * 2 + 2);
    size_t sp = 0;
    stack[sp++] = 0;
    stack[sp++] = (int)order.size() - 1;
    while (sp > 0) {
        int hi = stack[--sp];
        int lo = stack[--sp];
        if (lo >= hi) continue;
        int pivot = order[(size_t)((lo + hi) >> 1)];
        int i = lo;
        int j = hi;
        while (i <= j) {
            while (less(order[(size_t)i], pivot, values)) i++;
            while (less(pivot, order[(size_t)j], values)) j--;
            if (i <= j) {
                int t = order[(size_t)i];
                order[(size_t)i] = order[(size_t)j];
                order[(size_t)j] = t;
                i++;
                j--;
            }
        }
        if (lo < j) {
            stack[sp++] = lo;
            stack[sp++] = j;
        }
        if (i < hi) {
            stack[sp++] = i;
            stack[sp++] = hi;
        }
    }
}

std::vector<uint64_t> SectionHelper::findReference(uint64_t addr) {
    if (!refBuilt) buildRefIndex();
    const auto& values = refValues;
    const auto& order = refOrder;
    const auto& vaddr = refVaddr;
    if (order.empty()) return {};
    int lo = 0;
    int hi = (int)order.size() - 1;
    int pos = -1;
    while (lo <= hi) {
        int mid = (lo + hi) >> 1;
        uint64_t mv = values[(size_t)order[(size_t)mid]];
        if (mv < addr) {
            lo = mid + 1;
        } else if (mv > addr) {
            hi = mid - 1;
        } else {
            pos = mid;
            break;
        }
    }
    if (pos == -1) return {};
    int s = pos;
    while (s > 0 && values[(size_t)order[(size_t)(s - 1)]] == addr) s--;
    int e = pos;
    while (e < (int)order.size() - 1 && values[(size_t)order[(size_t)(e + 1)]] == addr) e++;
    std::vector<uint64_t> out;
    out.reserve((size_t)(e - s + 1));
    for (int i = s; i <= e; i++) out.push_back(vaddr[(size_t)order[(size_t)i]]);
    return out;
}

std::vector<uint64_t> SectionHelper::readArrayU64(const std::vector<uint8_t>& d, uint64_t off,
                                                  int count) {
    std::vector<uint64_t> out((size_t)count);
    uint64_t p = off;
    for (int i = 0; i < count; i++) {
        out[(size_t)i] = leU64(d, (long)p);
        p += 8;
    }
    return out;
}

std::vector<uint64_t> SectionHelper::readArrayU32(const std::vector<uint8_t>& d, uint64_t off,
                                                  int count) {
    std::vector<uint64_t> out((size_t)count);
    uint64_t p = off;
    for (int i = 0; i < count; i++) {
        out[(size_t)i] = leU32(d, (long)p);
        p += 4;
    }
    return out;
}

uint64_t SectionHelper::findCodeRegistrationOld() {
    int ptr = bin.ptr;
    auto dataRanges = bin.dataScanRanges();
    auto execRanges = bin.vaExecRanges();
    if (execRanges.empty()) execRanges = dataRanges;
    for (const auto& r : dataRanges) {
        uint64_t pos = r.first;
        uint64_t last = std::min(r.second, (uint64_t)bin.data.size()) - (uint64_t)ptr;
        while (pos < last) {
            int64_t v = (ptr == 8) ? leI64(bin.data, (long)pos) : leI32(bin.data, (long)pos);
            if (v == methodCount) {
                uint64_t pva = (ptr == 8) ? leU64(bin.data, (long)(pos + (uint64_t)ptr))
                                          : leU32(bin.data, (long)(pos + (uint64_t)ptr));
                long long poff = bin.mapVaToOff(pva);
                if (poff >= 0) {
                    bool inData = false;
                    for (const auto& dr : dataRanges) {
                        if (dr.first <= (uint64_t)poff && (uint64_t)poff <= dr.second) { inData = true; break; }
                    }
                    if (inData && poff + (uint64_t)ptr * (uint64_t)methodCount <= (long long)bin.data.size()) {
                        std::vector<uint64_t> ptrs = (ptr == 8)
                            ? readArrayU64(bin.data, (uint64_t)poff, methodCount)
                            : readArrayU32(bin.data, (uint64_t)poff, methodCount);
                        bool allExec = true;
                        for (uint64_t x : ptrs) {
                            bool inExec = false;
                            for (const auto& er : execRanges) {
                                if (er.first <= x && x <= er.second) { inExec = true; break; }
                            }
                            if (!inExec) { allExec = false; break; }
                        }
                        if (allExec) return bin.mapOffToVa(pos);
                    }
                }
            }
            pos += (uint64_t)ptr;
        }
    }
    return 0;
}

uint64_t SectionHelper::findCodeRegistrationIn(
    const std::vector<std::pair<uint64_t, uint64_t>>& ranges) {
    int ptr = bin.ptr;
    static const char* kFeature = "mscorlib.dll\0";
    size_t featureLen = 13;  // strlen("mscorlib.dll") + 1
    for (const auto& r : ranges) {
        uint64_t off = r.first;
        uint64_t end = r.second;
        if (off >= end) continue;
        const char* base = (const char*)bin.data.data() + off;
        size_t len = (size_t)(end - off);
        size_t idx = 0;
        while (true) {
            size_t found = std::string::npos;
            if (idx + featureLen <= len) {
                const char* p = (const char*)memmem(base + idx, len - idx, kFeature, featureLen);
                if (p) found = (size_t)(p - base);
            }
            if (found == std::string::npos) break;
            size_t relIdx = found;
            uint64_t dllva = bin.mapOffToVa(off + (uint64_t)relIdx);
            for (uint64_t refva : findReference(dllva)) {
                for (uint64_t refva2 : findReference(refva)) {
                    if (version >= 27.0) {
                        for (int i = imageCount - 1; i >= 0; i--) {
                            for (uint64_t refva3 : findReference(refva2 - (uint64_t)i * (uint64_t)ptr)) {
                                long long poff = bin.mapVaToOff(refva3 - (uint64_t)ptr);
                                if (poff >= 0 && poff + ptr <= (long long)bin.data.size()) {
                                    int64_t v = (ptr == 8) ? leI64(bin.data, poff) : leI32(bin.data, poff);
                                    if (v == imageCount) {
                                        if (version >= 35.0) return refva3 - 16ull * (uint64_t)ptr;
                                        int n = (version >= 29.0) ? 14 : 13;
                                        return refva3 - (uint64_t)n * (uint64_t)ptr;
                                    }
                                }
                            }
                        }
                    } else {
                        for (int i = 0; i < imageCount; i++) {
                            for (uint64_t refva3 : findReference(refva2 - (uint64_t)i * (uint64_t)ptr)) {
                                return refva3 - 13ull * (uint64_t)ptr;
                            }
                        }
                    }
                }
            }
            idx = relIdx + featureLen;
        }
    }
    return 0;
}

uint64_t SectionHelper::findCodeRegistration() {
    if (version < 24.2) return findCodeRegistrationOld();
    auto execRanges = bin.execScanRanges();
    auto dataRanges = bin.dataScanRanges();
    uint64_t found = findCodeRegistrationIn(execRanges);
    if (found != 0) return found;
    return findCodeRegistrationIn(dataRanges);
}

uint64_t SectionHelper::findMetadataRegistrationOld() {
    int ptr = bin.ptr;
    auto dataRanges = bin.dataScanRanges();
    auto bssRanges = bin.vaDataRanges();
    for (const auto& r : dataRanges) {
        uint64_t pos = r.first;
        uint64_t last = std::min(r.second, (uint64_t)bin.data.size()) - (uint64_t)ptr;
        while (pos < last) {
            int64_t v = (ptr == 8) ? leI64(bin.data, (long)pos) : leI32(bin.data, (long)pos);
            if (v == typeDefsCount) {
                uint64_t pva = (ptr == 8) ? leU64(bin.data, (long)(pos + 3ull * (uint64_t)ptr))
                                          : leU32(bin.data, (long)(pos + 3ull * (uint64_t)ptr));
                long long poff = bin.mapVaToOff(pva);
                if (poff >= 0) {
                    bool inData = false;
                    for (const auto& dr : dataRanges) {
                        if (dr.first <= (uint64_t)poff && (uint64_t)poff <= dr.second) { inData = true; break; }
                    }
                    if (inData && poff + (uint64_t)ptr * (uint64_t)metadataUsagesCount <= (long long)bin.data.size()) {
                        std::vector<uint64_t> ptrs = (ptr == 8)
                            ? readArrayU64(bin.data, (uint64_t)poff, metadataUsagesCount)
                            : readArrayU32(bin.data, (uint64_t)poff, metadataUsagesCount);
                        bool allBss = true;
                        for (uint64_t x : ptrs) {
                            bool inBss = false;
                            for (const auto& br : bssRanges) {
                                if (br.first <= x && x <= br.second) { inBss = true; break; }
                            }
                            if (!inBss) { allBss = false; break; }
                        }
                        if (allBss) return bin.mapOffToVa(pos - 12ull * (uint64_t)ptr);
                    }
                }
            }
            pos += (uint64_t)ptr;
        }
    }
    return 0;
}

uint64_t SectionHelper::findMetadataRegistration() {
    if (version < 27.0) return findMetadataRegistrationOld();
    int ptr = bin.ptr;
    for (const auto& r : bin.dataScanRanges()) {
        uint64_t pos = r.first;
        uint64_t last = std::min(r.second, (uint64_t)bin.data.size()) - (uint64_t)ptr;
        while (pos < last) {
            int64_t v = (ptr == 8) ? leI64(bin.data, (long)pos) : leI32(bin.data, (long)pos);
            if (v == typeDefsCount) {
                int64_t nxt = (ptr == 8) ? leI64(bin.data, (long)(pos + 2ull * (uint64_t)ptr))
                                         : leI32(bin.data, (long)(pos + 2ull * (uint64_t)ptr));
                if (nxt == typeDefsCount) {
                    uint64_t pva = (ptr == 8) ? leU64(bin.data, (long)(pos + 3ull * (uint64_t)ptr))
                                              : leU32(bin.data, (long)(pos + 3ull * (uint64_t)ptr));
                    long long poff = bin.mapVaToOff(pva);
                    if (poff >= 0 && poff + (uint64_t)ptr * (uint64_t)typeDefsCount <= (long long)bin.data.size()) {
                        return bin.mapOffToVa(pos - 10ull * (uint64_t)ptr);
                    }
                }
            }
            pos += (uint64_t)ptr;
        }
    }
    return 0;
}

}  // namespace il2cpp
