#include "parser.h"

#include <dirent.h>
#include <sys/stat.h>
#include <unistd.h>

#include <array>
#include <cstdio>
#include <fstream>
#include <stdexcept>

#include "buildscript.h"
#include "dumpcs.h"
#include "sectionhelper.h"

namespace il2cpp {

namespace {

std::vector<uint8_t> readFileBytes(const std::string& path) {
    std::ifstream in(path, std::ios::binary);
    if (!in) throw std::runtime_error("cannot read " + path);
    return std::vector<uint8_t>((std::istreambuf_iterator<char>(in)),
                                std::istreambuf_iterator<char>());
}

void writeText(const std::string& path, const std::string& content) {
    std::ofstream out(path, std::ios::binary);
    out.write(content.data(), (std::streamsize)content.size());
}

void makeDirs(const std::string& path) {
    if (path.empty()) return;
    std::string cur;
    for (size_t i = 0; i <= path.size(); i++) {
        if (i == path.size() || path[i] == '/') {
            if (!cur.empty() && cur != ".") {
                mkdir(cur.c_str(), 0755);
            }
            if (i < path.size()) cur += path[i];
        } else {
            cur += path[i];
        }
    }
}

void deleteRecursive(const std::string& path) {
    DIR* d = opendir(path.c_str());
    if (!d) return;
    struct dirent* ent;
    while ((ent = readdir(d)) != nullptr) {
        std::string name = ent->d_name;
        if (name == "." || name == "..") continue;
        std::string child = path + "/" + name;
        if (ent->d_type == DT_DIR) {
            deleteRecursive(child);
            rmdir(child.c_str());
        } else {
            unlink(child.c_str());
        }
    }
    closedir(d);
    rmdir(path.c_str());
}

// writeScriptOutputs: script.json + stringliteral.json + Strings.txt
std::array<int, 5> writeScriptOutputs(Il2CppContext& ctx, Elf64Binary& bin, Metadata& meta,
                                      double version, const std::string& outDir) {
    JsonObject jsonOut = buildScript(ctx, bin, meta, version);
    writeText(outDir + "/script.json", jsonDump(jsonOut));

    JsonArray literals;
    if (const JsonValue* ss = jsonOut.get("ScriptString")) {
        if (const auto* arr = std::get_if<JsonArray>(&ss->v)) {
            for (const auto& e : *arr) {
                const auto* obj = std::get_if<JsonObject>(&e.v);
                std::string value;
                uint64_t address = 0;
                if (obj) {
                    if (const auto* pv = obj->get("Value")) {
                        if (const auto* s = std::get_if<std::string>(&pv->v)) value = *s;
                    }
                    if (const auto* pa = obj->get("Address")) {
                        if (const auto* i = std::get_if<int64_t>(&pa->v)) address = (uint64_t)*i;
                    }
                }
                JsonObject en;
                en.set("value", value);
                char buf[32];
                snprintf(buf, sizeof(buf), "0x%llX", (unsigned long long)address);
                en.set("address", buf);
                literals.push_back(std::move(en));
            }
        }
    }
    writeText(outDir + "/stringliteral.json", jsonDump(JsonValue(std::move(literals))));

    auto allStrings = meta.readAllStrings();
    std::string stringsOut;
    if (!allStrings.empty()) {
        for (size_t i = 0; i < allStrings.size(); i++) {
            if (i) stringsOut += '\n';
            stringsOut += allStrings[i];
        }
        stringsOut += '\n';
    }
    writeText(outDir + "/Strings.txt", stringsOut);

    auto countOf = [&](const char* key) -> int {
        const JsonValue* v = jsonOut.get(key);
        if (!v) return 0;
        if (const auto* arr = std::get_if<JsonArray>(&v->v)) return (int)arr->size();
        return 0;
    };
    return std::array<int, 5>{
        countOf("ScriptMethod"),
        countOf("ScriptString"),
        countOf("ScriptMetadata"),
        countOf("ScriptMetadataMethod"),
        countOf("Addresses"),
    };
}

}  // namespace

JsonObject buildFullScript(std::vector<uint8_t> libBytes, std::vector<uint8_t> metaBytes) {
    Metadata meta(metaBytes);
    double version = meta.refinedVersion;
    Elf64Binary bin(libBytes);
    bin.applyRelocations();

    uint64_t codeReg = 0, metaReg = 0;
    auto [cs, ms] = bin.symbolSearch();
    codeReg = cs;
    metaReg = ms;
    bool foundByScan = false;
    if (!(codeReg != 0 && metaReg != 0)) {
        int muCount = 0;
        if (!meta.usagePairs.empty()) {
            long long maxDst = -1;
            for (const auto& p : meta.usagePairs) {
                if ((long long)p[0] > maxDst) maxDst = (long long)p[0];
            }
            muCount = (int)maxDst + 1;
        }
        SectionHelper sh(bin, version, (int)meta.methods.size(), (int)meta.typeDefs.size(),
                         (int)meta.images.size(), muCount);
        codeReg = sh.findCodeRegistration();
        metaReg = sh.findMetadataRegistration();
        if (codeReg == 0 || metaReg == 0) {
            throw std::runtime_error("could not locate registrations in binary");
        }
        foundByScan = true;
    }
    if (foundByScan) {
        auto t = autoPlusInit(bin, meta, version, codeReg, metaReg);
        version = std::get<0>(t);
        codeReg = std::get<1>(t);
        metaReg = std::get<2>(t);
    }
    bin.version = version;
    Il2CppContext ctx(bin, meta, version);
    if (!init(ctx, bin, version, codeReg, metaReg)) {
        throw std::runtime_error("failed to decode registrations");
    }
    return buildScript(ctx, bin, meta, version);
}

ParseResult parse(const std::string& binaryPath, const std::string& metadataPath,
                  const std::string& outDir, const ParseConfig& config,
                  const ParseProgressFn& progress) {
    auto report = [&](int phase, float fraction) {
        if (progress) progress(phase, fraction);
    };

    report(PHASE_METADATA, 0.02f);
    std::vector<uint8_t> metaBytes = readFileBytes(metadataPath);
    Metadata meta(metaBytes);

    report(PHASE_BINARY, 0.08f);
    std::vector<uint8_t> libBytes = readFileBytes(binaryPath);
    double version = meta.refinedVersion;
    Elf64Binary bin(libBytes);
    bin.applyRelocations();
    report(PHASE_BINARY, 0.16f);

    report(PHASE_REGISTRATIONS, 0.20f);
    uint64_t codeReg = 0, metaReg = 0;
    auto [cs, ms] = bin.symbolSearch();
    codeReg = cs;
    metaReg = ms;
    bool foundByScan = false;
    if (!(codeReg != 0 && metaReg != 0)) {
        int muCount = 0;
        if (!meta.usagePairs.empty()) {
            long long maxDst = -1;
            for (const auto& p : meta.usagePairs) {
                if ((long long)p[0] > maxDst) maxDst = (long long)p[0];
            }
            muCount = (int)maxDst + 1;
        }
        SectionHelper sh(bin, version, (int)meta.methods.size(), (int)meta.typeDefs.size(),
                         (int)meta.images.size(), muCount);
        codeReg = sh.findCodeRegistration();
        metaReg = sh.findMetadataRegistration();
        if (codeReg == 0 || metaReg == 0) {
            throw std::runtime_error("could not locate registrations in binary");
        }
        foundByScan = true;
    }
    if (foundByScan) {
        auto t = autoPlusInit(bin, meta, version, codeReg, metaReg);
        version = std::get<0>(t);
        codeReg = std::get<1>(t);
        metaReg = std::get<2>(t);
    }
    bin.version = version;
    report(PHASE_REGISTRATIONS, 0.45f);

    report(PHASE_CONTEXT, 0.50f);
    Il2CppContext ctx(bin, meta, version);
    if (!init(ctx, bin, version, codeReg, metaReg)) {
        throw std::runtime_error("failed to decode registrations");
    }
    report(PHASE_CONTEXT, 0.55f);

    report(PHASE_SCRIPT, 0.58f);
    deleteRecursive(outDir);
    makeDirs(outDir);

    auto counts = writeScriptOutputs(ctx, bin, meta, version, outDir);
    report(PHASE_SCRIPT, 0.80f);

    if (config.dumpCs) {
        report(PHASE_DUMP_CS, 0.84f);
        DumpCsGenerator gen(ctx, bin, meta, version);
        std::map<std::string, bool> c = {
            {"DumpAttribute", config.dumpAttributes},
            {"DumpEvent", config.dumpEvents},
        };
        writeText(outDir + "/dump.cs", gen.generate(&c));
        report(PHASE_DUMP_CS, 0.92f);
    }

    if (config.dummyDll) {
        report(PHASE_DUMMY_DLL, 0.94f);
        auto files = generateDummyDll(ctx, bin, meta, version, config.dumpAttributes,
                                      config.dumpEvents);
        makeDirs(outDir + "/DummyDll");
        for (const auto& kv : files) {
            writeText(outDir + "/DummyDll/" + kv.first, kv.second);
        }
        report(PHASE_DUMMY_DLL, 1.0f);
    } else {
        report(PHASE_DUMP_CS, 1.0f);
    }

    return ParseResult{counts[0], counts[1], counts[2], counts[3], counts[4]};
}

}  // namespace il2cpp
