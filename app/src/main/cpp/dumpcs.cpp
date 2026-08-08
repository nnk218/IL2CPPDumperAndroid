#include "dumpcs.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <limits>

#include "utf8.h"

namespace il2cpp {

// ---------------------------------------------------------------------------
// compressed integers + constant blob decoding
// ---------------------------------------------------------------------------

std::pair<long long, int> readCompressedUint(const std::vector<uint8_t>& data, int pos) {
    uint8_t b0 = data[(size_t)pos];
    int p = pos + 1;
    if ((b0 & 0x80) == 0) return {(long long)b0, p};
    if ((b0 & 0xC0) == 0x80) {
        long long v = ((long long)(b0 & 0x7F) << 8) | (data[(size_t)p] & 0xFF);
        return {v, p + 1};
    }
    if ((b0 & 0xE0) == 0xC0) {
        long long v = ((long long)(b0 & 0x3F) << 24) |
                      ((long long)(data[(size_t)p] & 0xFF) << 16) |
                      ((long long)(data[(size_t)p + 1] & 0xFF) << 8) |
                      (data[(size_t)p + 2] & 0xFF);
        return {v, p + 3};
    }
    if (b0 == 0xF0) return {(long long)leU32(data, (long)p), p + 4};
    if (b0 == 0xFE) return {0xFFFFFFFELL, p};
    if (b0 == 0xFF) return {0xFFFFFFFFLL, p};
    throw std::invalid_argument("invalid compressed integer format");
}

std::pair<long long, int> readCompressedInt(const std::vector<uint8_t>& data, int pos) {
    auto [encoded, p] = readCompressedUint(data, pos);
    if (encoded == 0xFFFFFFFFLL) return {-(1LL << 31), p};
    bool neg = (encoded & 1LL) != 0;
    long long half = encoded >> 1;
    return {neg ? -(half + 1) : half, p};
}

std::pair<std::optional<BlobValue>, int> decodeConstant(const std::vector<uint8_t>& data,
                                                        int pos, long long code, double version) {
    switch (code) {
    case 0x02: {
        BlobValue b; b.v = data[(size_t)pos] != 0; return {b, pos + 1};
    }
    case 0x05: {
        BlobValue b; b.v = (int64_t)(data[(size_t)pos] & 0xFF); return {b, pos + 1};
    }
    case 0x04: {
        BlobValue b; b.v = (int64_t)(int8_t)data[(size_t)pos]; return {b, pos + 1};
    }
    case 0x03: {
        BlobValue b; b.code = 0x03; b.v = (int64_t)leU16(data, (long)pos); return {b, pos + 2};
    }
    case 0x07: {
        BlobValue b; b.v = (int64_t)leU16(data, (long)pos); return {b, pos + 2};
    }
    case 0x06: {
        BlobValue b; b.v = (int64_t)leI16(data, (long)pos); return {b, pos + 2};
    }
    case 0x09: {
        if (version >= 29.0) {
            auto [v, p] = readCompressedUint(data, pos);
            BlobValue b; b.v = v; return {b, p};
        } else {
            BlobValue b; b.v = (int64_t)leU32(data, (long)pos); return {b, pos + 4};
        }
    }
    case 0x08: {
        if (version >= 29.0) {
            auto [v, p] = readCompressedInt(data, pos);
            BlobValue b; b.v = v; return {b, p};
        } else {
            BlobValue b; b.v = (int64_t)leI32(data, (long)pos); return {b, pos + 4};
        }
    }
    case 0x0B: {
        BlobValue b; b.code = 0x0B; b.v = (int64_t)leU64(data, (long)pos); return {b, pos + 8};
    }
    case 0x0A: {
        BlobValue b; b.v = (int64_t)leU64(data, (long)pos); return {b, pos + 8};
    }
    case 0x0C: {
        BlobValue b; b.v = (float)((double)leF32(data, (long)pos)); return {b, pos + 4};
    }
    case 0x0D: {
        BlobValue b; b.v = leF64(data, (long)pos); return {b, pos + 8};
    }
    case 0x0E: {
        if (version >= 29.0) {
            auto [length, npos] = readCompressedInt(data, pos);
            if (length == -1) {
                BlobValue b; return {b, npos};
            }
            BlobValue b;
            b.v = utf8DecodeJava(data.data() + npos, (size_t)length);
            return {b, npos + (int)length};
        } else {
            long long length = leI32(data, (long)pos);
            if (length < 0) {
                BlobValue b; return {b, pos + 4};
            }
            BlobValue b;
            b.v = utf8DecodeJava(data.data() + pos + 4, (size_t)length);
            return {b, pos + 4 + (int)length};
        }
    }
    }
    return {std::nullopt, pos};
}

// ---------------------------------------------------------------------------
// Python float formatting (shortest-digits round-trip)
// ---------------------------------------------------------------------------

namespace {

struct Shortest {
    bool neg;
    std::string digits;
    int decpt;
};

// decimal string of mantissa * 2^mult2 * 5^mult5 (exact big-int)
std::string decimalOfPowers(uint64_t m, int mult2, int mult5) {
    std::vector<uint32_t> limbs;
    limbs.push_back((uint32_t)(m % 1000000000ull));
    if (m >= 1000000000ull) limbs.push_back((uint32_t)(m / 1000000000ull));
    auto mul = [&](uint32_t f) {
        uint64_t carry = 0;
        for (auto& l : limbs) {
            uint64_t prod = (uint64_t)l * f + carry;
            l = (uint32_t)(prod % 1000000000ull);
            carry = prod / 1000000000ull;
        }
        while (carry) {
            limbs.push_back((uint32_t)(carry % 1000000000ull));
            carry /= 1000000000ull;
        }
    };
    for (int i = 0; i < mult2; i++) mul(2);
    for (int i = 0; i < mult5; i++) mul(5);
    std::string s = std::to_string(limbs.back());
    for (int i = (int)limbs.size() - 2; i >= 0; i--) {
        char buf[16];
        snprintf(buf, sizeof(buf), "%09u", limbs[(size_t)i]);
        s += buf;
    }
    return s;
}

std::pair<std::string, int> roundDigits(const std::string& digits, int prec) {
    if ((int)digits.size() <= prec) return {digits, 0};
    std::string discarded = digits.substr((size_t)prec);
    bool roundUp = false;
    char first = discarded[0];
    if (first > '5') roundUp = true;
    else if (first == '5') {
        roundUp = discarded.substr(1).find_first_not_of('0') != std::string::npos;
        if (!roundUp) {
            char lastKept = digits[(size_t)prec - 1];
            roundUp = ((lastKept - '0') % 2) != 0;
        }
    }
    std::string base = digits.substr(0, (size_t)prec);
    if (roundUp) {
        int k = (int)base.size() - 1;
        while (k >= 0) {
            if (base[(size_t)k] == '9') {
                base[(size_t)k] = '0';
                k--;
            } else {
                base[(size_t)k] = (char)(base[(size_t)k] + 1);
                break;
            }
        }
        if (k < 0) {
            base.insert(base.begin(), '1');
            return {base, 1};
        }
    }
    return {base, 0};
}

std::string trimTrailingZeros(std::string m) {
    while (m.size() > 1 && m.back() == '0') m.pop_back();
    return m;
}

std::string expStr(int exp) {
    std::string sign = exp < 0 ? "-" : "+";
    int a = std::abs(exp);
    if (a < 100) {
        char buf[8];
        snprintf(buf, sizeof(buf), "%02d", a);
        return sign + buf;
    }
    return sign + std::to_string(a);
}

std::string gFixed(const std::string& digits, int decpt) {
    if (decpt <= 0) return "0." + std::string((size_t)(-decpt), '0') + digits;
    if (decpt >= (int)digits.size()) return digits + std::string((size_t)(decpt - (int)digits.size()), '0');
    return digits.substr(0, (size_t)decpt) + "." + digits.substr((size_t)decpt);
}

std::string trimG(std::string s) {
    size_t dot = s.find('.');
    if (dot == std::string::npos) return s;
    size_t end = s.size();
    while (end > dot + 1 && s[end - 1] == '0') end--;
    std::string t = s.substr(0, end);
    if (!t.empty() && t.back() == '.') t.pop_back();
    return t;
}

Shortest parseShortest(const std::string& s) {
    size_t i = 0;
    bool neg = false;
    if (i < s.size() && s[i] == '-') {
        neg = true;
        i++;
    }
    std::string mant;
    int point = -1;
    while (i < s.size() && ((s[i] >= '0' && s[i] <= '9') || s[i] == '.')) {
        if (s[i] == '.') point = (int)mant.size();
        else mant += s[i];
        i++;
    }
    int exp = 0;
    if (i < s.size() && (s[i] == 'E' || s[i] == 'e')) {
        i++;
        int sign = 1;
        if (i < s.size() && s[i] == '-') { sign = -1; i++; }
        else if (i < s.size() && s[i] == '+') { i++; }
        int e = 0;
        while (i < s.size() && s[i] >= '0' && s[i] <= '9') {
            e = e * 10 + (s[i] - '0');
            i++;
        }
        exp = sign * e;
    }
    size_t start = 0;
    while (start < mant.size() - 1 && mant[start] == '0') start++;
    std::string digits = mant.substr(start);
    size_t end = digits.size();
    while (end > 1 && digits[end - 1] == '0') end--;
    digits = digits.substr(0, end);
    int decpt = point - (int)start + exp;
    return Shortest{neg, digits, decpt};
}

Shortest shortestDigits(double d) {
    // Kotlin's round-trip loop builds a sign-less test string, so it never
    // matches negative values and falls back to parseShortest(d.toString()).
    // Working on the absolute value produces identical digits/decpt for both
    // signs (Java's Double.toString of a negative is "-" + positive), so we
    // compute over |d| and only carry the sign bit.
    uint64_t bits;
    memcpy(&bits, &d, 8);
    bool neg = (bits >> 63) != 0;
    double a = std::fabs(d);
    memcpy(&bits, &a, 8);
    if (a == 0.0) {
        return Shortest{neg, "0", 1};
    }
    int expField = (int)((bits >> 52) & 0x7FF);
    uint64_t mant = bits & 0xFFFFFFFFFFFFFull;
    int e;
    if (expField == 0) {
        e = -1074;  // subnormal
    } else {
        mant |= (1ull << 52);
        e = expField - 1075;
    }
    std::string digits;
    int decpt;
    if (e >= 0) {
        digits = decimalOfPowers(mant, e, 0);
        decpt = (int)digits.size();
    } else {
        int k = -e;
        digits = decimalOfPowers(mant, 0, k);
        decpt = (int)digits.size() - k;
    }
    for (int p = 1; p <= 17; p++) {
        auto [rDigits, delta] = roundDigits(digits, p);
        int d2 = decpt + delta;
        std::string testStr;
        if (rDigits.size() == 1) testStr = rDigits + "E" + std::to_string(d2 - 1);
        else testStr = rDigits.substr(0, 1) + "." + rDigits.substr(1) + "E" + std::to_string(d2 - 1);
        double parsed = strtod(testStr.c_str(), nullptr);
        if (parsed == a) return Shortest{neg, rDigits, d2};
    }
    char buf[64];
    snprintf(buf, sizeof(buf), "%.17g", a);
    return parseShortest(buf);
}

}  // namespace

std::string pyRepr(double v) {
    Shortest sh = shortestDigits(v);
    std::string sign = sh.neg ? "-" : "";
    if (sh.decpt <= -4 || sh.decpt > 16) {
        std::string m = trimTrailingZeros(sh.digits);
        std::string mant = (m.size() == 1) ? m : m.substr(0, 1) + "." + m.substr(1);
        return sign + mant + "e" + expStr(sh.decpt - 1);
    }
    if (sh.decpt <= 0) return sign + "0." + std::string((size_t)(-sh.decpt), '0') + sh.digits;
    if (sh.decpt >= (int)sh.digits.size()) {
        return sign + sh.digits + std::string((size_t)(sh.decpt - (int)sh.digits.size()), '0') + ".0";
    }
    return sign + sh.digits.substr(0, (size_t)sh.decpt) + "." + sh.digits.substr((size_t)sh.decpt);
}

std::string pyGFormat(int prec, double value) {
    Shortest sh = shortestDigits(value);
    auto [digits, delta] = roundDigits(sh.digits, prec);
    int decpt = sh.decpt + delta;
    std::string sign = sh.neg ? "-" : "";
    if (decpt <= -4 || decpt > prec) {
        std::string m = trimTrailingZeros(digits);
        std::string mant = (m.size() == 1) ? m : m.substr(0, 1) + "." + m.substr(1);
        return sign + mant + "e" + expStr(decpt - 1);
    }
    return sign + trimG(gFixed(digits, decpt));
}

// Kotlin iterates UTF-16 code units, so the escape table applies to code
// points, not raw bytes: U+0085 is the 2-byte sequence C2 85, U+2028/U+2029
// are E2 80 A8/A9. Continuation bytes of other multi-byte chars pass through.
std::string escapeString(const std::string& s) {
    std::string out;
    size_t i = 0;
    while (i < s.size()) {
        unsigned char c = (unsigned char)s[i];
        if (c == 0xC2 && i + 1 < s.size() && (unsigned char)s[i + 1] == 0x85) {
            out += "\\u0085";
            i += 2;
            continue;
        }
        if (c == 0xE2 && i + 2 < s.size() && (unsigned char)s[i + 1] == 0x80 &&
            ((unsigned char)s[i + 2] == 0xA8 || (unsigned char)s[i + 2] == 0xA9)) {
            out += ((unsigned char)s[i + 2] == 0xA8) ? "\\u2028" : "\\u2029";
            i += 3;
            continue;
        }
        switch (c) {
        case '\'': out += "\\'"; break;
        case '"': out += "\\\""; break;
        case '\\': out += "\\\\"; break;
        case 0x00: out += "\\0"; break;
        case 0x07: out += "\\a"; break;
        case '\b': out += "\\b"; break;
        case 0x0C: out += "\\f"; break;
        case '\n': out += "\\n"; break;
        case '\r': out += "\\r"; break;
        case '\t': out += "\\t"; break;
        case 0x0B: out += "\\v"; break;
        default: out += (char)c; break;
        }
        i++;
    }
    return out;
}

namespace {

std::string renderFloat(const BlobValue& bv, double v);
std::string renderDouble(const BlobValue& bv, double v);

std::string renderValue(const std::optional<BlobValue>& bv) {
    if (!bv) return "null";
    switch (bv->v.index()) {
    case 1:  // bool
        return std::get<bool>(bv->v) ? "True" : "False";
    case 2: {  // int64
        long long v = std::get<int64_t>(bv->v);
        if (bv->code == 0x03) {
            char buf[32];
            snprintf(buf, sizeof(buf), "'\\x%llx'", (unsigned long long)v);
            return buf;
        }
        if (bv->code == 0x0B) return std::to_string((uint64_t)v);
        return std::to_string(v);
    }
    case 3:  // float
        return renderFloat(*bv, (double)std::get<float>(bv->v));
    case 4:  // double
        return renderDouble(*bv, std::get<double>(bv->v));
    case 5:  // string
        return "\"" + escapeString(std::get<std::string>(bv->v)) + "\"";
    case 6: {  // bytes
        std::string out = "\"\\x";
        for (unsigned char b : std::get<std::vector<uint8_t>>(bv->v)) {
            char buf[8];
            snprintf(buf, sizeof(buf), "%llx", (unsigned long long)b);
            out += buf;
        }
        return out + "\"";
    }
    }
    return "null";
}

std::string renderFloat(const BlobValue& bv, double v) {
    (void)bv;
    if (std::isnan(v)) return "NaN";
    if (std::isinf(v)) return v > 0 ? "\xE2\x88\x9E" : "-\xE2\x88\x9E";
    float f32 = (float)v;
    std::string best;
    for (int prec = 1; prec <= 9; prec++) {
        std::string s = pyGFormat(prec, (double)f32);
        if ((double)f32 == (double)strtof(s.c_str(), nullptr)) {
            best = s;
            break;
        }
    }
    std::string s;
    if (fmodf(f32, 1.0f) == 0.0f && std::abs((double)f32) <= 1e8) {
        s = std::to_string((long long)(int)f32);
    } else {
        if (!best.empty()) {
            s = best;
        } else {
            // Java Float.toString (shortest)
            char buf[64];
            snprintf(buf, sizeof(buf), "%.9g", (double)f32);
            s = buf;
        }
    }
    std::replace(s.begin(), s.end(), 'e', 'E');
    return s;
}

std::string renderDouble(const BlobValue& bv, double v) {
    (void)bv;
    if (std::isnan(v)) return "NaN";
    if (std::isinf(v)) return v > 0 ? "\xE2\x88\x9E" : "-\xE2\x88\x9E";
    std::string s = pyRepr(v);
    if (s.size() >= 2 && s.substr(s.size() - 2) == ".0") s = s.substr(0, s.size() - 2);
    std::replace(s.begin(), s.end(), 'e', 'E');
    return s;
}

// modifiers
std::string typeVisibility(int flags) {
    switch (flags & 0x07) {
    case 0x1: case 0x2: return "public ";
    case 0x0: case 0x6: case 0x5: return "internal ";
    case 0x3: return "private ";
    case 0x4: return "protected ";
    case 0x7: return "protected internal ";
    default: return "";
    }
}

std::string methodAccess(int flags) {
    switch (flags & 0x0007) {
    case 0x0001: return "private ";
    case 0x0006: return "public ";
    case 0x0004: return "protected ";
    case 0x0003: case 0x0002: return "internal ";
    case 0x0005: return "protected internal ";
    default: return "";
    }
}

std::string methodModifiers(int flags) {
    std::string s = methodAccess(flags);
    if ((flags & 0x0010) != 0) s += "static ";
    if ((flags & 0x0400) != 0) {
        s += "abstract ";
        if ((flags & 0x0100) == 0x0000) s += "override ";
    } else if ((flags & 0x0020) != 0) {
        if ((flags & 0x0100) == 0x0000) s += "sealed override ";
    } else if ((flags & 0x0040) != 0) {
        if ((flags & 0x0100) == 0x0100) s += "virtual ";
        else s += "override ";
    }
    if ((flags & 0x2000) != 0) s += "extern ";
    return s;
}

std::string fieldModifiers(long long attrs) {
    std::string s;
    switch (attrs & 0x0007LL) {
    case 0x0001LL: s = "private "; break;
    case 0x0006LL: s = "public "; break;
    case 0x0004LL: s = "protected "; break;
    case 0x0003LL: case 0x0002LL: s = "internal "; break;
    case 0x0005LL: s = "protected internal "; break;
    default: s = ""; break;
    }
    if ((attrs & 0x0040LL) != 0) return s + "const ";
    if ((attrs & 0x0010LL) != 0) s += "static ";
    if ((attrs & 0x0020LL) != 0) s += "readonly ";
    return s;
}

std::string fmtHex(long long v) {
    char buf[32];
    snprintf(buf, sizeof(buf), "0x%llX", (unsigned long long)v);
    return buf;
}

}  // namespace

// ---------------------------------------------------------------------------
// DumpCsGenerator
// ---------------------------------------------------------------------------

DumpCsGenerator::DumpCsGenerator(Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta,
                                 double version)
    : ctx(ctx), bin(bin), meta(meta), version(version) {
    for (const auto& fd : meta.fieldDefaults) fieldDefaultsByIndex[fd.fieldIndex] = fd;
    for (const auto& pd : meta.paramDefaults) paramDefaultsByIndex[pd.parameterIndex] = pd;
    for (const auto& img : meta.images) {
        int tc = img.typeCount;
        for (int i = 0; i < tc; i++) typeToImage.push_back(img.token);
    }
    for (const auto& img : meta.images) {
        imageTokenByName[meta.readString(img.nameIndex)] = img.token;
    }
}

bool DumpCsGenerator::cfg(const std::map<std::string, bool>& c, const char* key) const {
    auto it = c.find(key);
    return it != c.end() && it->second;
}

std::string DumpCsGenerator::generate(const std::map<std::string, bool>* config) {
    std::string out;
    generateTo(out, config);
    return out;
}

void DumpCsGenerator::generateTo(std::string& out, const std::map<std::string, bool>* config) {
    std::map<std::string, bool> c = {
        {"DumpMethod", true}, {"DumpField", true}, {"DumpProperty", true},
        {"DumpAttribute", false}, {"DumpFieldOffset", true}, {"DumpMethodOffset", true},
        {"DumpTypeDefIndex", true}, {"DumpEvent", false},
    };
    if (config) {
        for (const auto& kv : *config) c[kv.first] = kv.second;
    }

    int imageIndex = 0;
    for (const auto& img : meta.images) {
        std::string iname = meta.readString(img.nameIndex);
        char buf[128];
        snprintf(buf, sizeof(buf), "// Image %d: %s - %d", imageIndex, iname.c_str(), img.typeStart);
        out += buf;
        out += '\n';
        imageIndex++;
    }
    for (const auto& img : meta.images) {
        std::string imageName = meta.readString(img.nameIndex);
        int typeStart = img.typeStart;
        int typeCount = img.typeCount;
        int end = std::min(typeStart + typeCount, (int)meta.typeDefs.size());
        for (int tdIdx = typeStart; tdIdx < end; tdIdx++) {
            try {
                for (const auto& line : dumpType(tdIdx, imageName, c)) {
                    out += line;
                    out += '\n';
                }
            } catch (...) {
                out += "}";
                out += '\n';
            }
        }
    }
}

std::vector<std::string> DumpCsGenerator::dumpType(int tdIdx, const std::string& imageName,
                                                   const std::map<std::string, bool>& c) {
    const TypeDefRow& td = meta.typeDefs[(size_t)tdIdx];
    int flags = td.flags;
    bool isValueType = (td.bitfield & 0x1LL) == 1LL;
    bool isEnum = ((td.bitfield >> 1) & 0x1LL) == 1LL;
    std::string ns = meta.readString(td.namespaceIndex);

    std::vector<std::string> L;
    L.push_back("");
    L.push_back("// Namespace: " + ns);

    std::vector<std::string> extends;
    int parent = td.parentIndex;
    if (parent >= 0 && parent < (int)ctx.types.size()) {
        std::string parentName = ctx.typeName(ctx.types[(size_t)parent], true, false);
        if (!isValueType && !isEnum && parentName != "object") extends.push_back(parentName);
    }
    if (td.interfacesCount > 0) {
        int tSize = meta.typeIndexSize();
        int pairStride = (tSize + 4) / tSize;
        for (int i = 0; i < td.interfacesCount; i++) {
            int fi = pairStride * i;
            if (fi >= 0 && fi < (int)meta.interfaces.size()) {
                int ti = meta.interfaces[(size_t)fi];
                if (ti >= 0 && ti < (int)ctx.types.size()) {
                    std::string iname = ctx.typeName(ctx.types[(size_t)ti], true, false);
                    if (iname != "object") extends.push_back(iname);
                }
            }
        }
    }

    std::string visibility = typeVisibility(flags);
    std::string kindMod;
    if ((flags & 0x80) != 0 && (flags & 0x100) != 0) kindMod = "static ";
    else if ((flags & 0x20) == 0 && (flags & 0x80) != 0) kindMod = "abstract ";
    else if (!isValueType && !isEnum && (flags & 0x100) != 0) kindMod = "sealed ";
    std::string kind;
    if ((flags & 0x20) != 0) kind = "interface";
    else if (isEnum) kind = "enum";
    else if (isValueType) kind = "struct";
    else kind = "class";

    std::string typeName = ctx.typeDefName(tdIdx, true, false);
    if (td.genericContainerIndex >= 0) typeName += genericContainerParams(td.genericContainerIndex);
    std::string header = visibility + kindMod + kind + " " + typeName;
    if (!extends.empty()) {
        header += " : ";
        for (size_t i = 0; i < extends.size(); i++) {
            if (i) header += ", ";
            header += extends[i];
        }
    }
    if (cfg(c, "DumpTypeDefIndex")) {
        char buf[64];
        snprintf(buf, sizeof(buf), " // TypeDefIndex: %d", tdIdx);
        header += buf;
    }
    std::vector<std::string> attrLines;
    if (cfg(c, "DumpAttribute")) attrLines = typeAttributes(tdIdx);
    bool hasContent = (cfg(c, "DumpField") && td.fieldCount > 0) ||
                      (cfg(c, "DumpProperty") && td.propertyCount > 0) ||
                      (cfg(c, "DumpMethod") && td.methodCount > 0) ||
                      (cfg(c, "DumpEvent") && td.eventCount > 0) ||
                      !attrLines.empty();
    for (const auto& a : attrLines) L.push_back(a);
    if (!hasContent) {
        L.push_back(header);
        L.push_back("{}");
        return L;
    }
    header += "\n{";
    L.push_back(header);

    int fstart = td.fieldStart;
    int fcount = td.fieldCount;
    if (cfg(c, "DumpField") && fcount > 0) {
        L.push_back("\t// Fields");
        int fend = std::min(fstart + fcount, (int)meta.fields.size());
        for (int fi = fstart; fi < fend; fi++) {
            const FieldRow& fd = meta.fields[(size_t)fi];
            const Il2CppTypeInfo* ft = (fd.typeIndex >= 0 && fd.typeIndex < (int)ctx.types.size())
                                           ? &ctx.types[(size_t)fd.typeIndex] : nullptr;
            std::string ftypeName = ft ? ctx.typeName(*ft, true, false) : "<unknown>";
            std::string fname = meta.readString(fd.nameIndex);
            long long attrs = ft ? (long long)ft->attrs : 0;
            bool isConst = (attrs & 0x0040LL) != 0;
            bool isStatic = (attrs & 0x0010LL) != 0;
            if (cfg(c, "DumpAttribute")) {
                for (const auto& a : customAttributes(imageName, -1, (long long)fd.token)) {
                    if (!a.empty()) L.push_back("\t" + a);
                }
            }
            std::string line = "\t" + fieldModifiers(attrs) + ftypeName + " " + fname;
            auto dv = fieldDefaultValue(fi);
            if (dv.first || dv.second) {
                if (!dv.first && dv.second) {
                    char buf[64];
                    snprintf(buf, sizeof(buf), " /*Metadata offset 0x%llX*/", (unsigned long long)*dv.second);
                    line += buf;
                } else if (dv.first) {
                    line += " = " + renderValue(dv.first);
                }
            }
            if (cfg(c, "DumpFieldOffset") && !isConst) {
                long long off = ctx.fieldOffset(tdIdx, fi - fstart, fi, isValueType, isStatic);
                line += "; // " + fmtHex(off);
            } else {
                line += ";";
            }
            L.push_back(line);
        }
    }

    int pstart = td.propertyStart;
    int pcount = td.propertyCount;
    if (cfg(c, "DumpProperty") && pcount > 0) {
        L.push_back("\t// Properties");
        int pend = std::min(pstart + pcount, (int)meta.properties.size());
        for (int pi = pstart; pi < pend; pi++) {
            const PropertyRow& pd = meta.properties[(size_t)pi];
            if (cfg(c, "DumpAttribute")) {
                for (const auto& a : customAttributes(imageName, pd.customAttributeIndex, (long long)pd.token)) {
                    if (!a.empty()) L.push_back("\t" + a);
                }
            }
            std::string line = "\t";
            if (pd.get >= 0) {
                int mIdx = td.methodStart + pd.get;
                if (mIdx >= 0 && mIdx < (int)meta.methods.size()) {
                    const MethodDefRow& md = meta.methods[(size_t)mIdx];
                    line += methodModifiers(md.flags);
                    const Il2CppTypeInfo* rt = (md.returnType >= 0 && md.returnType < (int)ctx.types.size())
                                                   ? &ctx.types[(size_t)md.returnType] : nullptr;
                    line += rt ? ctx.typeName(*rt, true, false) : "<unknown>";
                    line += " " + meta.readString(pd.nameIndex) + " { ";
                }
            } else if (pd.set >= 0) {
                int mIdx = td.methodStart + pd.set;
                if (mIdx >= 0 && mIdx < (int)meta.methods.size()) {
                    const MethodDefRow& md = meta.methods[(size_t)mIdx];
                    line += methodModifiers(md.flags);
                    int ps2 = md.parameterStart;
                    if (ps2 < (int)meta.params.size()) {
                        const ParamRow& pr = meta.params[(size_t)ps2];
                        const Il2CppTypeInfo* pt = (pr.typeIndex >= 0 && pr.typeIndex < (int)ctx.types.size())
                                                       ? &ctx.types[(size_t)pr.typeIndex] : nullptr;
                        line += pt ? ctx.typeName(*pt, true, false) : "<unknown>";
                        line += " " + meta.readString(pd.nameIndex) + " { ";
                    }
                }
            }
            if (pd.get >= 0) line += "get; ";
            if (pd.set >= 0) line += "set; ";
            line += "}";
            L.push_back(line);
        }
    }

    int estart = td.eventStart;
    int ecount = td.eventCount;
    if (cfg(c, "DumpEvent") && ecount > 0) {
        L.push_back("\t// Events");
        int eend = std::min(estart + ecount, (int)meta.events.size());
        for (int ei = estart; ei < eend; ei++) {
            const EventRow& ed = meta.events[(size_t)ei];
            const Il2CppTypeInfo* et = (ed.typeIndex >= 0 && ed.typeIndex < (int)ctx.types.size())
                                           ? &ctx.types[(size_t)ed.typeIndex] : nullptr;
            std::string etName = et ? ctx.typeName(*et, true, false) : "<unknown>";
            std::string ename = meta.readString(ed.nameIndex);
            std::string evtAttr;
            if (cfg(c, "DumpAttribute")) {
                auto attrs = customAttributes(imageName, ed.customAttributeIndex, (long long)ed.token);
                for (const auto& a : attrs) evtAttr += a;
            }
            // split evtAttr on '\n'
            std::string cur;
            for (char ch : evtAttr) {
                if (ch == '\n') {
                    if (!cur.empty()) L.push_back("\t" + cur);
                    cur.clear();
                } else {
                    cur += ch;
                }
            }
            if (!cur.empty()) L.push_back("\t" + cur);
            L.push_back("\tevent " + etName + " " + ename + ";");
        }
    }

    int mstart = td.methodStart;
    int mcount = td.methodCount;
    if (cfg(c, "DumpMethod") && mcount > 0) {
        L.push_back("\t// Methods");
        int mend = std::min(mstart + mcount, (int)meta.methods.size());
        for (int mi = mstart; mi < mend; mi++) {
            const MethodDefRow& md = meta.methods[(size_t)mi];
            bool isAbstract = (md.flags & 0x0400) != 0;
            L.push_back("");
            if (cfg(c, "DumpAttribute")) {
                for (const auto& a : customAttributes(imageName, md.customAttributeIndex, (long long)md.token)) {
                    if (!a.empty()) L.push_back("\t" + a);
                }
            }
            if (cfg(c, "DumpMethodOffset")) {
                uint64_t mp = ctx.getMethodPointer(imageName, md);
                if (!isAbstract && mp > 0) {
                    uint64_t rva = bin.getRva(mp);
                    long long off = bin.mapVaToOff(mp);
                    if (off < 0) off = 0;
                    char buf[128];
                    snprintf(buf, sizeof(buf), "\t// RVA: 0x%llX Offset: 0x%llX VA: 0x%llX",
                             (unsigned long long)rva, (unsigned long long)off, (unsigned long long)mp);
                    std::string line = buf;
                    int slot = md.slot;
                    if (slot != 0xFFFF) line += " Slot: " + std::to_string(slot);
                    L.push_back(line);
                } else {
                    L.push_back("\t// RVA: -1 Offset: -1");
                }
            }
            std::string mods = methodModifiers(md.flags);
            std::string mname = meta.readString(md.nameIndex);
            int gci = md.genericContainerIndex;
            if (gci >= 0) mname += genericContainerParams(gci);
            const Il2CppTypeInfo* rt = (md.returnType >= 0 && md.returnType < (int)ctx.types.size())
                                           ? &ctx.types[(size_t)md.returnType] : nullptr;
            std::string retName = rt ? ctx.typeName(*rt, true, false) : "<unknown>";
            if (rt && rt->byref == 1) retName = "ref " + retName;
            auto params = methodParams(md);
            std::string paramsStr;
            for (size_t i = 0; i < params.size(); i++) {
                if (i) paramsStr += ", ";
                paramsStr += params[i];
            }
            L.push_back("\t" + mods + retName + " " + mname + "(" + paramsStr + ")" +
                        (isAbstract ? "; " : " { }"));
            auto methodSpecsIt = ctx.methodDefMethodSpecs.find(mi);
            if (methodSpecsIt != ctx.methodDefMethodSpecs.end() && !methodSpecsIt->second.empty()) {
                L.push_back("\t/* GenericInstMethod :");
                // group by gmp preserving first-seen order
                std::vector<std::pair<uint64_t, std::vector<int>>> groups;
                for (int gmi : methodSpecsIt->second) {
                    auto gmpIt = ctx.methodSpecGenericPointers.find(gmi);
                    uint64_t gmp = (gmpIt != ctx.methodSpecGenericPointers.end()) ? gmpIt->second : 0;
                    bool found = false;
                    for (auto& g : groups) {
                        if (g.first == gmp) {
                            g.second.push_back(gmi);
                            found = true;
                            break;
                        }
                    }
                    if (!found) groups.emplace_back(gmp, std::vector<int>{gmi});
                }
                for (const auto& g : groups) {
                    L.push_back("\t|");
                    if (g.first > 0) {
                        uint64_t grva = bin.getRva(g.first);
                        long long goff = bin.mapVaToOff(g.first);
                        if (goff < 0) goff = 0;
                        char buf[128];
                        snprintf(buf, sizeof(buf), "\t|-RVA: 0x%llX Offset: 0x%llX VA: 0x%llX",
                                 (unsigned long long)grva, (unsigned long long)goff, (unsigned long long)g.first);
                        L.push_back(buf);
                    } else {
                        L.push_back("\t|-RVA: -1 Offset: -1");
                    }
                    for (int gmi : g.second) {
                        const MethodSpec& spec = ctx.methodSpecs[(size_t)gmi];
                        L.push_back("\t|-" + methodSpecName(spec));
                    }
                }
                L.push_back("\t*/");
            }
        }
    }
    L.push_back("}");
    return L;
}

std::optional<std::map<std::string, std::vector<std::string>>> DumpCsGenerator::dummyDllType(
    int tdIdx, const std::string& imageName, const std::map<std::string, bool>& c) {
    const TypeDefRow& td = meta.typeDefs[(size_t)tdIdx];
    int flags = td.flags;
    bool isValueType = (td.bitfield & 0x1LL) == 1LL;
    bool isEnum = ((td.bitfield >> 1) & 0x1LL) == 1LL;
    int vis = flags & 0x07;
    if (!isEnum && (flags & 0x20) == 0 &&
        (vis == 0x3 || vis == 0x5 || vis == 0x4 || vis == 0x6)) {
        return std::nullopt;
    }

    std::string ns = meta.readString(td.namespaceIndex);
    if (ns.empty()) ns = "_";

    std::vector<std::string> L;
    if (cfg(c, "DumpAttribute")) {
        for (const auto& a : typeAttributes(tdIdx)) L.push_back("\t" + a + "\n");
    }

    std::vector<std::string> extends;
    int parent = td.parentIndex;
    if (parent >= 0 && parent < (int)ctx.types.size()) {
        std::string parentName = ctx.typeName(ctx.types[(size_t)parent], true, false);
        if (!isValueType && !isEnum && parentName != "object") extends.push_back(parentName);
    }
    if (td.interfacesCount > 0) {
        int tSize = meta.typeIndexSize();
        int pairStride = (tSize + 4) / tSize;
        for (int i = 0; i < td.interfacesCount; i++) {
            int fi = pairStride * i;
            if (fi >= 0 && fi < (int)meta.interfaces.size()) {
                int ti = meta.interfaces[(size_t)fi];
                if (ti >= 0 && ti < (int)ctx.types.size()) {
                    std::string iname = ctx.typeName(ctx.types[(size_t)ti], true, false);
                    if (iname != "object") extends.push_back(iname);
                }
            }
        }
    }

    std::string visibility = typeVisibility(flags);
    std::string kind;
    if ((flags & 0x20) != 0) kind = "interface";
    else if (isEnum) kind = "enum";
    else if (isValueType) kind = "struct";
    else kind = "class";
    std::string typeName = ctx.typeDefName(tdIdx, true, false);
    if (td.genericContainerIndex >= 0) typeName += genericContainerParams(td.genericContainerIndex);
    std::string header = "\t" + visibility + kind + " " + typeName;
    if (!extends.empty()) {
        header += " : ";
        for (size_t i = 0; i < extends.size(); i++) {
            if (i) header += ", ";
            header += extends[i];
        }
    }
    header += "\n";
    L.push_back(header);
    L.push_back("\t{\n");

    int fstart = td.fieldStart;
    int fcount = td.fieldCount;
    if (isEnum) {
        int fend = std::min(fstart + fcount, (int)meta.fields.size());
        for (int fi = fstart; fi < fend; fi++) {
            std::string fn = meta.readString(meta.fields[(size_t)fi].nameIndex);
            if (fn == "value__") continue;
            auto dv = fieldDefaultValue(fi);
            std::string valStr;
            if (dv.first) valStr = " = " + renderValue(dv.first);
            L.push_back("\t\t" + fn + valStr + ",\n");
        }
    } else {
        int fend = std::min(fstart + fcount, (int)meta.fields.size());
        for (int fi = fstart; fi < fend; fi++) {
            const FieldRow& fd = meta.fields[(size_t)fi];
            const Il2CppTypeInfo* ft = (fd.typeIndex >= 0 && fd.typeIndex < (int)ctx.types.size())
                                           ? &ctx.types[(size_t)fd.typeIndex] : nullptr;
            std::string ftn = ft ? ctx.typeName(*ft, true, false) : "?";
            std::string fn = meta.readString(fd.nameIndex);
            long long attrs = ft ? (long long)ft->attrs : 0;
            std::string mods = fieldModifiers(attrs);
            bool isConst = (attrs & 0x0040LL) != 0;
            if (cfg(c, "DumpAttribute")) {
                for (const auto& a : customAttributes(imageName, -1, (long long)fd.token)) {
                    if (!a.empty()) L.push_back("\t\t" + a + "\n");
                }
            }
            if (isConst) {
                auto dv = fieldDefaultValue(fi);
                if (dv.first) {
                    throw std::runtime_error("oracle const default format bug");
                }
            }
            L.push_back("\t\t" + mods + ftn + " " + fn + ";\n");
        }
    }

    if (!isEnum && (flags & 0x20) == 0) {
        int pstart = td.propertyStart;
        int pcount = td.propertyCount;
        int pend = std::min(pstart + pcount, (int)meta.properties.size());
        for (int pi = pstart; pi < pend; pi++) {
            const PropertyRow& pd = meta.properties[(size_t)pi];
            std::string mods;
            std::string ptype = "void";
            if (pd.get >= 0) {
                int mi = td.methodStart + pd.get;
                if (mi >= 0 && mi < (int)meta.methods.size()) {
                    const MethodDefRow& md = meta.methods[(size_t)mi];
                    mods = methodModifiers(md.flags);
                    const Il2CppTypeInfo* rt = (md.returnType >= 0 && md.returnType < (int)ctx.types.size())
                                                   ? &ctx.types[(size_t)md.returnType] : nullptr;
                    ptype = rt ? ctx.typeName(*rt, true, false) : "void";
                }
            } else if (pd.set >= 0) {
                int mi = td.methodStart + pd.set;
                if (mi >= 0 && mi < (int)meta.methods.size()) {
                    const MethodDefRow& md = meta.methods[(size_t)mi];
                    mods = methodModifiers(md.flags);
                    int ps = md.parameterStart;
                    if (ps < (int)meta.params.size()) {
                        const ParamRow& pr = meta.params[(size_t)ps];
                        const Il2CppTypeInfo* pt = (pr.typeIndex >= 0 && pr.typeIndex < (int)ctx.types.size())
                                                       ? &ctx.types[(size_t)pr.typeIndex] : nullptr;
                        ptype = pt ? ctx.typeName(*pt, true, false) : "void";
                    }
                }
            }
            std::string pn = meta.readString(pd.nameIndex);
            if (cfg(c, "DumpAttribute")) {
                for (const auto& a : customAttributes(imageName, pd.customAttributeIndex, (long long)pd.token)) {
                    if (!a.empty()) L.push_back("\t\t" + a + "\n");
                }
            }
            L.push_back("\t\t" + mods + ptype + " " + pn + " { ");
            if (pd.get >= 0) L.push_back("get { throw null; } ");
            if (pd.set >= 0) L.push_back("set { throw null; } ");
            L.push_back("}\n");
        }
    }

    if (!isEnum && (flags & 0x20) == 0 && cfg(c, "DumpEvent")) {
        int estart = td.eventStart;
        int ecount = td.eventCount;
        int eend = std::min(estart + ecount, (int)meta.events.size());
        for (int ei = estart; ei < eend; ei++) {
            const EventRow& ed = meta.events[(size_t)ei];
            const Il2CppTypeInfo* et = (ed.typeIndex >= 0 && ed.typeIndex < (int)ctx.types.size())
                                           ? &ctx.types[(size_t)ed.typeIndex] : nullptr;
            std::string etn = et ? ctx.typeName(*et, true, false) : "Action";
            std::string en = meta.readString(ed.nameIndex);
            for (const auto& a : customAttributes(imageName, ed.customAttributeIndex, (long long)ed.token)) {
                if (!a.empty()) L.push_back("\t\t" + a + "\n");
            }
            L.push_back("\t\tevent " + etn + " " + en + ";\n");
        }
    }

    if (!isEnum) {
        int mstart = td.methodStart;
        int mcount = td.methodCount;
        int mend = std::min(mstart + mcount, (int)meta.methods.size());
        for (int mi = mstart; mi < mend; mi++) {
            const MethodDefRow& md = meta.methods[(size_t)mi];
            std::string mods = methodModifiers(md.flags);
            std::string mn = meta.readString(md.nameIndex);
            if (mn.empty() || mn.rfind(".cctor", 0) == 0) continue;
            int gci = md.genericContainerIndex;
            if (gci >= 0) mn += genericContainerParams(gci);
            const Il2CppTypeInfo* rt = (md.returnType >= 0 && md.returnType < (int)ctx.types.size())
                                           ? &ctx.types[(size_t)md.returnType] : nullptr;
            std::string rn = rt ? ctx.typeName(*rt, true, false) : "void";
            auto params = methodParams(md);
            std::string paramsStr;
            for (size_t i = 0; i < params.size(); i++) {
                if (i) paramsStr += ", ";
                paramsStr += params[i];
            }
            bool isAbstract = (md.flags & 0x0400) != 0 || (flags & 0x20) != 0;
            if (cfg(c, "DumpAttribute")) {
                for (const auto& a : customAttributes(imageName, md.customAttributeIndex, (long long)md.token)) {
                    if (!a.empty()) L.push_back("\t\t" + a + "\n");
                }
            }
            if (isAbstract) {
                L.push_back("\t\t" + mods + rn + " " + mn + "(" + paramsStr + ");\n");
            } else {
                L.push_back("\t\t" + mods + rn + " " + mn + "(" + paramsStr + ") { throw null; }\n");
            }
        }
    }

    L.push_back("\t}\n");
    std::map<std::string, std::vector<std::string>> m;
    m[ns] = std::move(L);
    return m;
}

std::string DumpCsGenerator::methodSpecName(const MethodSpec& spec) const {
    int mdi = spec.methodDefinitionIndex;
    const MethodDefRow* md = (mdi >= 0 && mdi < (int)meta.methods.size()) ? &meta.methods[(size_t)mdi] : nullptr;
    if (!md) return "?";
    int tdIdx = md->declaringType;
    const TypeDefRow* td = (tdIdx >= 0 && tdIdx < (int)meta.typeDefs.size()) ? &meta.typeDefs[(size_t)tdIdx] : nullptr;
    std::string typeName = td ? ctx.typeDefName(tdIdx, true, false) : "?";
    if (spec.classIndexIndex >= 0) {
        int cii = spec.classIndexIndex;
        if (cii >= 0 && cii < (int)ctx.genericInsts.size()) {
            typeName += ctx.getGenericInstParams(ctx.genericInsts[(size_t)cii]);
        }
    }
    std::string methodName = meta.readString(md->nameIndex);
    if (spec.methodIndexIndex >= 0) {
        int mii = spec.methodIndexIndex;
        if (mii >= 0 && mii < (int)ctx.genericInsts.size()) {
            methodName += ctx.getGenericInstParams(ctx.genericInsts[(size_t)mii]);
        }
    }
    return typeName + "." + methodName;
}

std::string DumpCsGenerator::genericContainerParams(int gci) const {
    std::vector<std::string> out;
    for (const auto& gp : meta.genericParams) {
        if (gp.ownerIndex == gci) out.push_back(meta.readString(gp.nameIndex));
    }
    std::string s = "<";
    for (size_t i = 0; i < out.size(); i++) {
        if (i) s += ", ";
        s += out[i];
    }
    return s + ">";
}

std::vector<std::string> DumpCsGenerator::methodParams(const MethodDefRow& md) const {
    int pstart = md.parameterStart;
    int pcount = md.parameterCount;
    std::vector<std::string> out;
    for (int j = 0; j < pcount; j++) {
        int idx = pstart + j;
        if (idx < 0 || idx >= (int)meta.params.size()) {
            out.push_back("? ?");
            continue;
        }
        const ParamRow& pd = meta.params[(size_t)idx];
        std::string pname = meta.readString(pd.nameIndex);
        const Il2CppTypeInfo* pt = (pd.typeIndex >= 0 && pd.typeIndex < (int)ctx.types.size())
                                       ? &ctx.types[(size_t)pd.typeIndex] : nullptr;
        std::string ptypeName = pt ? ctx.typeName(*pt, true, false) : "<unknown>";
        std::string prefix;
        if (pt && pt->byref == 1) {
            if ((pt->attrs & 0x0002LL) != 0 && (pt->attrs & 0x0001LL) == 0) prefix = "out ";
            else if ((pt->attrs & 0x0002LL) == 0 && (pt->attrs & 0x0001LL) != 0) prefix = "in ";
            else prefix = "ref ";
        } else {
            if (pt && (pt->attrs & 0x0001LL) != 0) prefix = "[In] ";
            if (pt && (pt->attrs & 0x0002LL) != 0) prefix += "[Out] ";
        }
        out.push_back(prefix + ptypeName + " " + pname);
    }
    return out;
}

std::pair<std::optional<BlobValue>, std::optional<long long>> DumpCsGenerator::fieldDefaultValue(
    int fieldIndex) {
    auto it = fieldDefaultsByIndex.find(fieldIndex);
    if (it == fieldDefaultsByIndex.end()) return {std::nullopt, std::nullopt};
    const FieldDefaultRow& fd = it->second;
    int dataIndex = fd.dataIndex;
    if (dataIndex < 0) return {std::nullopt, std::nullopt};
    long long base = meta.sectionOffset("fieldAndParameterDefaultValueData");
    long long size = meta.sectionSize("fieldAndParameterDefaultValueData");
    if (base <= 0 || dataIndex >= size) return {std::nullopt, std::nullopt};
    int ti = fd.typeIndex;
    long long code = -1;
    if (ti >= 0 && ti < (int)ctx.types.size()) code = (long long)ctx.types[(size_t)ti].code;
    if (code == 0x1D || code == 0x14 || code == 0x15 || code == 0x11 || code == 0x12 ||
        code == 0x1C || code == -1) {
        return {std::nullopt, std::optional<long long>(base + dataIndex)};
    }
    auto [val, p] = decodeConstant(meta.data, (int)(base + dataIndex), code, version);
    (void)p;
    return {val, std::nullopt};
}

std::pair<std::optional<BlobValue>, std::optional<long long>> DumpCsGenerator::paramDefaultValue(
    int paramIndex) {
    auto it = paramDefaultsByIndex.find(paramIndex);
    if (it == paramDefaultsByIndex.end()) return {std::nullopt, std::nullopt};
    const ParamDefaultRow& pd = it->second;
    int dataIndex = pd.dataIndex;
    if (dataIndex < 0) return {std::nullopt, std::nullopt};
    long long base = meta.sectionOffset("fieldAndParameterDefaultValueData");
    long long size = meta.sectionSize("fieldAndParameterDefaultValueData");
    if (base <= 0 || dataIndex >= size) return {std::nullopt, std::nullopt};
    int ti = pd.typeIndex;
    long long code = -1;
    if (ti >= 0 && ti < (int)ctx.types.size()) code = (long long)ctx.types[(size_t)ti].code;
    if (code == 0x1D || code == 0x14 || code == 0x15 || code == -1) {
        return {std::nullopt, std::optional<long long>(dataIndex)};
    }
    auto [val, p] = decodeConstant(meta.data, (int)(base + dataIndex), code, version);
    (void)p;
    return {val, std::nullopt};
}

// ---------------------------------------------------------------------------
// custom attributes
// ---------------------------------------------------------------------------

int DumpCsGenerator::imageCustomAttributeIndex(const std::string& imageName, int customAttributeIndex,
                                               long long token) const {
    (void)imageName; (void)token;
    // Kotlin's meta.attrTokenToIndex is always null, so this passes through.
    return customAttributeIndex;
}

std::vector<std::string> DumpCsGenerator::customAttributes(const std::string& imageName,
                                                           int customAttributeIndex, long long token) {
    if (version < 21.0) return {};
    int ai = imageCustomAttributeIndex(imageName, customAttributeIndex, token);
    if (ai < 0) return {};
    return (version < 29.0) ? attributesVlt29(imageName, ai) : attributesV29(ai);
}

std::vector<std::string> DumpCsGenerator::typeAttributes(int tdIdx) {
    const TypeDefRow* td = (tdIdx >= 0 && tdIdx < (int)meta.typeDefs.size())
                               ? &meta.typeDefs[(size_t)tdIdx] : nullptr;
    if (!td) return {};
    std::string imageName = typeImageName(tdIdx);
    return customAttributes(imageName, td->customAttributeIndex, (long long)td->token);
}

std::string DumpCsGenerator::typeImageName(int tdIdx) const {
    if (tdIdx >= 0 && tdIdx < (int)typeToImage.size()) {
        int tok = typeToImage[(size_t)tdIdx];
        for (const auto& img : meta.images) {
            if (img.token == tok) return meta.readString(img.nameIndex);
        }
    }
    return "";
}

std::vector<std::string> DumpCsGenerator::attributesVlt29(const std::string& imageName, int ai) {
    (void)imageName;
    if (ai < 0 || ai >= (int)meta.attributeTypeRanges.size()) return {};
    const AttributeTypeRangeRow& rng = meta.attributeTypeRanges[(size_t)ai];
    int start = (int)rng.start;
    int count = (int)rng.count;
    std::vector<std::string> out;
    uint64_t gen = (ai >= 0 && ai < (int)ctx.customAttributeGenerators.size())
                       ? ctx.customAttributeGenerators[(size_t)ai] : 0;
    int end = std::min(start + count, (int)meta.attributeTypes.size());
    for (int i = start; i < end; i++) {
        int ti = meta.attributeTypes[(size_t)i];
        if (ti >= 0 && ti < (int)ctx.types.size()) {
            std::string tname = ctx.typeName(ctx.types[(size_t)ti], true, false);
            if (gen != 0) {
                uint64_t rva = bin.getRva(gen);
                long long off = bin.mapVaToOff(gen);
                if (off < 0) off = 0;
                char buf[160];
                snprintf(buf, sizeof(buf), "[%s] // RVA: 0x%llX Offset: 0x%llX VA: 0x%llX",
                         tname.c_str(), (unsigned long long)rva, (unsigned long long)off,
                         (unsigned long long)gen);
                out.push_back(buf);
            } else {
                out.push_back("[" + tname + "]");
            }
        }
    }
    return out;
}

std::vector<std::string> DumpCsGenerator::attributesV29(int ai) {
    const auto& ranges = meta.attributeDataRanges;
    if (ai < 0 || ai + 1 >= (int)ranges.size()) return {};
    const AttributeDataRangeRow& startRange = ranges[(size_t)ai];
    const AttributeDataRangeRow& endRange = ranges[(size_t)(ai + 1)];
    long long base = meta.sectionOffset("attributeData");
    long long s0 = (long long)startRange.startOffset;
    long long s1 = (long long)endRange.startOffset;
    if (base <= 0 || s1 < s0 || base + s1 > (long long)meta.data.size()) return {};
    std::vector<uint8_t> blobData(meta.data.begin() + (int)(base + s0),
                                  meta.data.begin() + (int)(base + s1));
    return parseAttributeBlob(blobData);
}

std::vector<std::string> DumpCsGenerator::parseAttributeBlob(const std::vector<uint8_t>& data) {
    blob = data;
    bpos = 0;
    try {
        long long count = bru();
        std::vector<int> ctorIdx;
        for (long long i = 0; i < count; i++) {
            if (bpos + 4 > (int)data.size()) return {};
            ctorIdx.push_back(leI32(data, (long)bpos));
            bpos += 4;
        }
        std::vector<std::string> args;
        for (int ci : ctorIdx) {
            if (ci < 0 || ci >= (int)meta.methods.size()) continue;
            const MethodDefRow& md = meta.methods[(size_t)ci];
            int tdIdx = md.declaringType;
            const TypeDefRow* td = (tdIdx >= 0 && tdIdx < (int)meta.typeDefs.size())
                                       ? &meta.typeDefs[(size_t)tdIdx] : nullptr;
            if (!td) continue;
            std::string typeName = meta.readString(td->nameIndex);
            const std::string kAttr = "Attribute";
            if (typeName.size() >= kAttr.size() &&
                typeName.compare(typeName.size() - kAttr.size(), kAttr.size(), kAttr) == 0) {
                typeName = typeName.substr(0, typeName.size() - kAttr.size());
            }
            long long argCount = bru();
            long long fieldCount = bru();
            long long propCount = bru();
            std::vector<std::string> argList;
            for (long long i = 0; i < argCount; i++) argList.push_back(attributeBlobValue());
            for (long long i = 0; i < fieldCount; i++) {
                std::string value = attributeBlobValue();
                int memberIndex = (int)bri();
                std::string fname = attrMemberName(tdIdx, memberIndex, "field");
                argList.push_back(fname + " = " + value);
            }
            for (long long i = 0; i < propCount; i++) {
                std::string value = attributeBlobValue();
                int memberIndex = (int)bri();
                std::string pname = attrMemberName(tdIdx, memberIndex, "property");
                argList.push_back(pname + " = " + value);
            }
            if (!argList.empty()) {
                std::string s = "[" + typeName + "(";
                for (size_t i = 0; i < argList.size(); i++) {
                    if (i) s += ", ";
                    s += argList[i];
                }
                s += ")]";
                args.push_back(s);
            } else {
                args.push_back("[" + typeName + "]");
            }
        }
        return args;
    } catch (...) {
        return {};
    }
}

std::string DumpCsGenerator::attrMemberName(int tdIdx, int memberIndex, const std::string& kind) const {
    if (memberIndex >= 0 && tdIdx >= 0 && tdIdx < (int)meta.typeDefs.size()) {
        const TypeDefRow& td = meta.typeDefs[(size_t)tdIdx];
        if (kind == "field") {
            int start = td.fieldStart;
            int cnt = td.fieldCount;
            if (start + memberIndex >= start && start + memberIndex < start + cnt &&
                start + memberIndex < (int)meta.fields.size()) {
                return meta.readString(meta.fields[(size_t)(start + memberIndex)].nameIndex);
            }
        } else {
            int start = td.propertyStart;
            int cnt = td.propertyCount;
            if (start + memberIndex >= start && start + memberIndex < start + cnt &&
                start + memberIndex < (int)meta.properties.size()) {
                return meta.readString(meta.properties[(size_t)(start + memberIndex)].nameIndex);
            }
        }
    }
    return "?";
}

long long DumpCsGenerator::bru() {
    auto [v, p] = readCompressedUint(blob, bpos);
    bpos = p;
    return v;
}

long long DumpCsGenerator::bri() {
    auto [v, p] = readCompressedInt(blob, bpos);
    bpos = p;
    return v;
}

std::string DumpCsGenerator::attributeBlobValue() {
    const std::vector<uint8_t>& data = blob;
    int pos = bpos;
    if (pos >= (int)data.size()) {
        bpos = pos;
        return "null";
    }
    int code = data[(size_t)pos] & 0xFF;
    pos += 1;
    std::string enumName;
    bool hasEnum = false;
    if (code == 0x55) {
        auto [ei, p] = readCompressedInt(data, pos);
        pos = p;
        if (ei >= 0 && ei < (int)meta.typeDefs.size()) {
            enumName = meta.readString(meta.typeDefs[(size_t)ei].nameIndex);
            hasEnum = true;
        }
        if (pos >= (int)data.size()) {
            bpos = pos;
            return "null";
        }
        code = data[(size_t)pos] & 0xFF;
        pos += 1;
    }
    bpos = pos;
    switch (code) {
    case 0x02: {
        int v = data[(size_t)pos] & 0xFF;
        bpos = pos + 1;
        return v != 0 ? "True" : "False";
    }
    case 0x05: {
        long long v = (long long)(data[(size_t)pos] & 0xFF);
        bpos = pos + 1;
        return std::to_string(v);
    }
    case 0x04: {
        long long v = (long long)(int8_t)data[(size_t)pos];
        bpos = pos + 1;
        return std::to_string(v);
    }
    case 0x03: {
        long long v = leU16(data, (long)pos);
        bpos = pos + 2;
        char buf[32];
        snprintf(buf, sizeof(buf), "'\\x%llx'", (unsigned long long)v);
        return buf;
    }
    case 0x07: {
        long long v = leU16(data, (long)pos);
        bpos = pos + 2;
        return std::to_string(v);
    }
    case 0x06: {
        long long v = leI16(data, (long)pos);
        bpos = pos + 2;
        return std::to_string(v);
    }
    case 0x09: {
        auto [v, p] = readCompressedUint(data, pos);
        bpos = p;
        return std::to_string(v);
    }
    case 0x08: {
        auto [v, p] = readCompressedInt(data, pos);
        bpos = p;
        return std::to_string(v);
    }
    case 0x0B: {
        long long v = (long long)leU64(data, (long)pos);
        bpos = pos + 8;
        return std::to_string((uint64_t)v);
    }
    case 0x0A: {
        long long v = (long long)leU64(data, (long)pos);
        bpos = pos + 8;
        return std::to_string(v);
    }
    case 0x0C: {
        float v = leF32(data, (long)pos);
        bpos = pos + 4;
        std::string s = pyRepr((double)v);
        std::replace(s.begin(), s.end(), 'e', 'E');
        return s;
    }
    case 0x0D: {
        double v = leF64(data, (long)pos);
        bpos = pos + 8;
        std::string s = pyRepr(v);
        std::replace(s.begin(), s.end(), 'e', 'E');
        return s;
    }
    case 0x0E: {
        auto [length, npos] = readCompressedInt(data, pos);
        bpos = npos;
        if (length == -1) return "null";
        std::string s = utf8DecodeJava(data.data() + npos, (size_t)length);
        bpos = npos + (int)length;
        return "\"" + escapeString(s) + "\"";
    }
    case 0x1D: {
        pos += 1;
        auto [arrLen, p] = readCompressedUint(data, pos);
        bpos = p;
        for (long long i = 0; i < std::min(arrLen, 256LL); i++) {
            bpos += 1;
            skipAttrValue();
        }
        return "new[] { ... }";
    }
    case 0x1C: {
        auto [ti, p] = readCompressedInt(data, pos);
        bpos = p;
        if (ti == -1) return "null";
        if (ti >= 0 && ti < (int)ctx.types.size()) {
            return "typeof(" + ctx.typeName(ctx.types[(size_t)ti], true, false) + ")";
        }
        return "typeof(?)";
    }
    default:
        if (hasEnum) return enumName;
        bpos = pos;
        return "null";
    }
}

void DumpCsGenerator::skipAttrValue() {
    const std::vector<uint8_t>& data = blob;
    int pos = bpos;
    if (pos >= (int)data.size()) return;
    int code = data[(size_t)pos] & 0xFF;
    pos += 1;
    if (code == 0x55) {
        auto [_, p] = readCompressedInt(data, pos);
        pos = p;
        if (pos >= (int)data.size()) {
            bpos = pos;
            return;
        }
        code = data[(size_t)pos] & 0xFF;
        pos += 1;
    }
    switch (code) {
    case 0x02: case 0x04: case 0x05: bpos = pos + 1; break;
    case 0x03: case 0x06: case 0x07: bpos = pos + 2; break;
    case 0x08: case 0x09: {
        auto [_, p] = readCompressedUint(data, pos);
        bpos = p;
        break;
    }
    case 0x0A: case 0x0B: bpos = pos + 8; break;
    case 0x0C: bpos = pos + 4; break;
    case 0x0D: bpos = pos + 8; break;
    case 0x0E: {
        auto [length, npos] = readCompressedInt(data, pos);
        bpos = npos + (length >= 0 ? (int)length : 0);
        break;
    }
    case 0x1C: {
        auto [_, p] = readCompressedInt(data, pos);
        bpos = p;
        break;
    }
    case 0x1D: {
        pos += 1;
        auto [arrLen, p] = readCompressedUint(data, pos);
        bpos = p;
        for (long long i = 0; i < std::min(arrLen, 256LL); i++) {
            bpos += 1;
            skipAttrValue();
        }
        break;
    }
    default: bpos = pos; break;
    }
}

std::string safeFilename(const std::string& name) {
    std::string out;
    for (char c : name) {
        bool ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') ||
                  c == '.' || c == '_' || c == '-';
        out += ok ? c : '_';
    }
    return out;
}

std::map<std::string, std::string> generateDummyDll(Il2CppContext& ctx, Elf64Binary& bin,
                                                    Metadata& meta, double version,
                                                    bool dumpAttributes, bool dumpEvents) {
    std::map<std::string, bool> c = {
        {"DumpAttribute", dumpAttributes},
        {"DumpEvent", dumpEvents},
    };
    DumpCsGenerator gen(ctx, bin, meta, version);

    std::map<std::string, std::string> files;
    for (const auto& img : meta.images) {
        std::string iname = meta.readString(img.nameIndex);
        int typeStart = img.typeStart;
        int typeCount = img.typeCount;
        if (typeCount <= 0) continue;

        std::map<std::string, std::vector<std::string>> typeWriters;
        for (int tdIdx = typeStart; tdIdx < std::min(typeStart + typeCount, (int)meta.typeDefs.size()); tdIdx++) {
            try {
                auto src = gen.dummyDllType(tdIdx, iname, c);
                if (!src) continue;
                for (auto& kv : *src) {
                    auto& v = typeWriters[kv.first];
                    v.insert(v.end(), kv.second.begin(), kv.second.end());
                }
            } catch (...) {
                continue;
            }
        }
        if (typeWriters.empty()) continue;

        std::string fname = safeFilename(iname) + ".cs";
        // strip .dll like Kotlin: safeFilename(iname.replace(".dll","")) — iname ends with .dll
        {
            std::string base = iname;
            if (base.size() >= 4 && base.compare(base.size() - 4, 4, ".dll") == 0) {
                base = base.substr(0, base.size() - 4);
            }
            fname = safeFilename(base) + ".cs";
        }
        std::string content = "// Assembly: " + iname + "\n";
        // `uses` is always empty (needsUsing returns false)
        for (const auto& kv : typeWriters) {
            content += "namespace " + kv.first + "\n{\n";
            for (const auto& line : kv.second) content += line;
            content += "}\n";
        }
        files[fname] = content;
    }
    return files;
}

}  // namespace il2cpp
