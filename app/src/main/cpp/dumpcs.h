#pragma once
#include <cstdint>
#include <map>
#include <optional>
#include <string>
#include <variant>
#include <vector>

#include "context.h"
#include "elf.h"
#include "metadata.h"

namespace il2cpp {

// Port of DumpCs.kt: DumpCsGenerator (dump.cs) + generateDummyDll.
// Includes read_compressed_uint/int, decodeConstant, render value, modifiers,
// and the CustomAttribute blob parser.

struct BlobValue {
    int code = 0;
    std::variant<std::monostate, bool, int64_t, float, double, std::string,
                 std::vector<uint8_t>> v;
};

// readCompressedUint / readCompressedInt (returns value + new pos)
std::pair<long long, int> readCompressedUint(const std::vector<uint8_t>& data, int pos);
std::pair<long long, int> readCompressedInt(const std::vector<uint8_t>& data, int pos);

// decodeConstant -> (BlobValue or null, new pos)
std::pair<std::optional<BlobValue>, int> decodeConstant(const std::vector<uint8_t>& data,
                                                        int pos, long long code, double version);

// Python float formatting helpers (exposed for testing)
std::string pyRepr(double v);
std::string pyGFormat(int prec, double value);
std::string escapeString(const std::string& s);

class DumpCsGenerator {
public:
    Il2CppContext& ctx;
    Elf64Binary& bin;
    Metadata& meta;
    double version;

    DumpCsGenerator(Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta, double version);

    std::string generate(const std::map<std::string, bool>* config = nullptr);
    void generateTo(std::string& out, const std::map<std::string, bool>* config = nullptr);

    // Returns null when the type is skipped; otherwise ns -> lines.
    std::optional<std::map<std::string, std::vector<std::string>>> dummyDllType(
        int tdIdx, const std::string& imageName, const std::map<std::string, bool>& cfg);

private:
    std::map<int, FieldDefaultRow> fieldDefaultsByIndex;
    std::map<int, ParamDefaultRow> paramDefaultsByIndex;
    std::vector<int> typeToImage;
    std::map<std::string, int> imageTokenByName;

    std::vector<uint8_t> blob;
    int bpos = 0;

    std::vector<std::string> dumpType(int tdIdx, const std::string& imageName,
                                      const std::map<std::string, bool>& cfg);
    std::string methodSpecName(const MethodSpec& spec) const;
    std::string genericContainerParams(int gci) const;
    std::vector<std::string> methodParams(const MethodDefRow& md) const;
    std::pair<std::optional<BlobValue>, std::optional<long long>> fieldDefaultValue(int fieldIndex);
    std::pair<std::optional<BlobValue>, std::optional<long long>> paramDefaultValue(int paramIndex);

    int imageCustomAttributeIndex(const std::string& imageName, int customAttributeIndex,
                                  long long token) const;
    std::vector<std::string> customAttributes(const std::string& imageName, int customAttributeIndex,
                                              long long token);
    std::vector<std::string> typeAttributes(int tdIdx);
    std::string typeImageName(int tdIdx) const;
    std::vector<std::string> attributesVlt29(const std::string& imageName, int ai);
    std::vector<std::string> attributesV29(int ai);
    std::vector<std::string> parseAttributeBlob(const std::vector<uint8_t>& data);
    std::string attrMemberName(int tdIdx, int memberIndex, const std::string& kind) const;

    long long bru();
    long long bri();
    std::string attributeBlobValue();
    void skipAttrValue();

    bool cfg(const std::map<std::string, bool>& c, const char* key) const;
};

std::string safeFilename(const std::string& name);

// Returns filename -> content (byte-identical to generateDummyDll).
std::map<std::string, std::string> generateDummyDll(Il2CppContext& ctx, Elf64Binary& bin,
                                                    Metadata& meta, double version,
                                                    bool dumpAttributes = false,
                                                    bool dumpEvents = false);

}  // namespace il2cpp
