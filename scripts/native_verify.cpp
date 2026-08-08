// Anti-drift checker for the native C++ parser.
//
// Runs the full pipeline (il2cpp::parse) over one fixture pair and compares
// every parser output (script.json, stringliteral.json, Strings.txt, dump.cs,
// DummyDll/*) byte-for-byte against the oracle golds. The Kotlin parser's side
// of the drift check is `./gradlew test` (ParserConformanceTest etc.).
//
// Usage: native_verify <pairDir> <goldDir> <name>
#include <algorithm>
#include <cstdio>
#include <dirent.h>
#include <fstream>
#include <iostream>
#include <map>
#include <string>
#include <vector>

#include "parser.h"

static std::string readText(const std::string& p) {
    std::ifstream in(p);
    return std::string((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
}

static void listFiles(const std::string& dir, std::vector<std::string>& out) {
    DIR* d = opendir(dir.c_str());
    if (!d) return;
    struct dirent* ent;
    while ((ent = readdir(d))) {
        std::string n = ent->d_name;
        if (n == "." || n == "..") continue;
        std::string child = dir + "/" + n;
        if (ent->d_type == DT_DIR) listFiles(child, out);
        else out.push_back(child);
    }
    closedir(d);
}

int main(int argc, char** argv) {
    if (argc < 4) {
        std::cerr << "usage: native_verify <pairDir> <goldDir> <name>\n";
        return 2;
    }
    std::string pair = argv[1], gold = argv[2], name = argv[3];
    std::string outDir = "/tmp/il2cpp_native_verify_out/" + name;

    il2cpp::ParseConfig cfg;
    il2cpp::ParseResult r =
        il2cpp::parse(pair + "/libil2cpp.so", pair + "/global-metadata.dat", outDir, cfg);

    std::vector<std::string> goldFiles, outFiles;
    listFiles(gold, goldFiles);
    listFiles(outDir, outFiles);

    std::map<std::string, std::string> goldMap, outMap;
    auto rel = [&](const std::string& base, const std::string& f) {
        return f.substr(base.size() + 1);
    };
    for (const auto& f : goldFiles) goldMap[rel(gold, f)] = readText(f);
    for (const auto& f : outFiles) outMap[rel(outDir, f)] = readText(f);

    int fails = 0;
    for (const auto& kv : goldMap) {
        // skip conformance-support artifacts the parser does not produce
        if (kv.first.find("elf_fp.") != std::string::npos ||
            kv.first == "fingerprint.txt" || kv.first == "manifest.json") {
            continue;
        }
        auto it = outMap.find(kv.first);
        if (it == outMap.end()) {
            std::cout << "  MISSING: " << kv.first << "\n";
            fails++;
            continue;
        }
        if (it->second != kv.second) {
            std::cout << "  DIFF: " << kv.first << " (gold " << kv.second.size()
                      << " vs out " << it->second.size() << ")\n";
            fails++;
        }
    }
    for (const auto& kv : outMap) {
        if (!goldMap.count(kv.first)) {
            std::cout << "  EXTRA: " << kv.first << "\n";
            fails++;
        }
    }
    std::cout << "  counts: m=" << r.methodCount << " s=" << r.stringCount
              << " md=" << r.metadataCount << " mm=" << r.metaMethodCount
              << " a=" << r.addressCount << "\n";
    if (fails == 0) {
        std::cout << "  OK " << name << " (" << goldMap.size() << " files match)\n";
    } else {
        std::cout << "  FAIL " << name << " (" << fails << " problems)\n";
    }
    return fails == 0 ? 0 : 1;
}
