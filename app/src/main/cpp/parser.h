#pragma once
#include <functional>
#include <string>

#include "context.h"
#include "elf.h"
#include "json.h"
#include "metadata.h"

namespace il2cpp {

// Port of Parser.kt: full parse pipeline that writes script.json,
// stringliteral.json, Strings.txt, dump.cs and DummyDll/*.cs into outDir.
struct ParseConfig {
    bool dumpCs = true;
    bool dummyDll = true;
    bool dumpAttributes = false;
    bool dumpEvents = false;
};

struct ParseResult {
    int methodCount = 0;
    int stringCount = 0;
    int metadataCount = 0;
    int metaMethodCount = 0;
    int addressCount = 0;
};

// Mirrors Parser.kt ParsePhase order.
enum ParsePhase : int {
    PHASE_METADATA = 0,
    PHASE_BINARY = 1,
    PHASE_REGISTRATIONS = 2,
    PHASE_CONTEXT = 3,
    PHASE_SCRIPT = 4,
    PHASE_DUMP_CS = 5,
    PHASE_DUMMY_DLL = 6,
};

using ParseProgressFn = std::function<void(int phase, float fraction)>;

ParseResult parse(const std::string& binaryPath, const std::string& metadataPath,
                  const std::string& outDir, const ParseConfig& config = ParseConfig(),
                  const ParseProgressFn& progress = ParseProgressFn());

// Runs the pipeline in memory and returns the script.json object (testing).
JsonObject buildFullScript(std::vector<uint8_t> libBytes, std::vector<uint8_t> metaBytes);

}  // namespace il2cpp
