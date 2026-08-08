#include "specs.h"

#include <cmath>
#include <limits>

namespace il2cpp {

namespace {
VersionRange vr(double min, double max) {
    double n = std::numeric_limits<double>::quiet_NaN();
    return VersionRange{(min != min) ? n : min, (max != max) ? n : max};
}
VersionRange lo(double min) { return vr(min, std::numeric_limits<double>::quiet_NaN()); }
VersionRange hi(double max) { return vr(std::numeric_limits<double>::quiet_NaN(), max); }
VersionRange all() { return vr(std::numeric_limits<double>::quiet_NaN(), std::numeric_limits<double>::quiet_NaN()); }
}  // namespace

std::optional<std::map<std::string, uint64_t>> readStruct(
    const std::vector<uint8_t>& data, long long vaOff,
    const std::vector<SpecField>& spec, double version, int ptr) {
    if (vaOff < 0 || (uint64_t)vaOff + (uint64_t)ptr * spec.size() > data.size()) {
        return std::nullopt;
    }
    std::map<std::string, uint64_t> out;
    uint64_t cur = (uint64_t)vaOff;
    for (const auto& f : spec) {
        if (!inVersionRange(version, f.ranges)) continue;
        out[f.name] = (ptr == 8) ? leU64(data, (long)cur) : leU32(data, (long)cur);
        cur += (uint64_t)ptr;
    }
    return out;
}

int structSize(double version, const std::vector<SpecField>& spec, int ptr) {
    int n = 0;
    for (const auto& f : spec) {
        if (inVersionRange(version, f.ranges)) n++;
    }
    return ptr * n;
}

const std::vector<SpecField> CODE_REG_SPEC = {
    {"methodPointersCount", {hi(24.1)}},
    {"methodPointers", {hi(24.1)}},
    {"delegateWrappersFromNativeToManagedCount", {hi(21.0)}},
    {"delegateWrappersFromNativeToManaged", {hi(21.0)}},
    {"reversePInvokeWrapperCount", {lo(22.0)}},
    {"reversePInvokeWrappers", {lo(22.0)}},
    {"delegateWrappersFromManagedToNativeCount", {hi(22.0)}},
    {"delegateWrappersFromManagedToNative", {hi(22.0)}},
    {"marshalingFunctionsCount", {hi(22.0)}},
    {"marshalingFunctions", {hi(22.0)}},
    {"ccwMarshalingFunctionsCount", {vr(21.0, 22.0)}},
    {"ccwMarshalingFunctions", {vr(21.0, 22.0)}},
    {"genericMethodPointersCount", {all()}},
    {"genericMethodPointers", {all()}},
    {"genericAdjustorThunks", {vr(24.5, 24.5), lo(27.1)}},
    {"invokerPointersCount", {all()}},
    {"invokerPointers", {all()}},
    {"customAttributeCount", {hi(24.5)}},
    {"customAttributeGenerators", {hi(24.5)}},
    {"guidCount", {vr(21.0, 22.0)}},
    {"guids", {vr(21.0, 22.0)}},
    {"unresolvedVirtualCallCount", {lo(22.0)}},
    {"unresolvedVirtualCallPointers", {lo(22.0)}},
    {"unresolvedInstanceCallPointers", {lo(29.1)}},
    {"unresolvedStaticCallPointers", {lo(29.1)}},
    {"interopDataCount", {lo(23.0)}},
    {"interopData", {lo(23.0)}},
    {"windowsRuntimeFactoryCount", {lo(24.3)}},
    {"windowsRuntimeFactoryTable", {lo(24.3)}},
    {"codeGenModulesCount", {lo(24.2)}},
    {"codeGenModules", {lo(24.2)}},
};

const std::vector<SpecField> META_REG_SPEC = {
    {"genericClassesCount", {all()}},
    {"genericClasses", {all()}},
    {"genericInstsCount", {all()}},
    {"genericInsts", {all()}},
    {"genericMethodTableCount", {all()}},
    {"genericMethodTable", {all()}},
    {"typesCount", {all()}},
    {"types", {all()}},
    {"methodSpecsCount", {all()}},
    {"methodSpecs", {all()}},
    {"methodReferencesCount", {hi(16.0)}},
    {"methodReferences", {hi(16.0)}},
    {"fieldOffsetsCount", {all()}},
    {"fieldOffsets", {all()}},
    {"typeDefinitionsSizesCount", {all()}},
    {"typeDefinitionsSizes", {all()}},
    {"metadataUsagesCount", {lo(19.0)}},
    {"metadataUsages", {lo(19.0)}},
};

const std::vector<SpecField> CODE_GEN_MODULE_SPEC = {
    {"moduleName", {all()}},
    {"methodPointerCount", {all()}},
    {"methodPointers", {all()}},
    {"adjustorThunkCount", {vr(24.5, 24.5), lo(27.1)}},
    {"adjustorThunks", {vr(24.5, 24.5), lo(27.1)}},
    {"invokerIndices", {all()}},
    {"reversePInvokeWrapperCount", {all()}},
    {"reversePInvokeWrapperIndices", {all()}},
    {"rgctxRangesCount", {all()}},
    {"rgctxRanges", {all()}},
    {"rgctxsCount", {all()}},
    {"rgctxs", {all()}},
    {"debuggerMetadata", {all()}},
    {"customAttributeCacheGenerator", {vr(27.0, 27.2)}},
    {"moduleInitializer", {lo(27.0)}},
    {"staticConstructorTypeIndices", {lo(27.0)}},
    {"metadataRegistration", {lo(27.0)}},
    {"codeRegistaration", {lo(27.0)}},
};

}  // namespace il2cpp
