#pragma once
#include <cstdint>
#include <string>
#include <utility>
#include <variant>
#include <vector>

namespace il2cpp {

// Byte-compatible replica of Python's json.dump(obj, indent=1, ensure_ascii=False)
// as implemented by JsonWriter.kt. JsonObject preserves insertion order.

struct JsonValue;
using JsonArray = std::vector<JsonValue>;

struct JsonObject {
    std::vector<std::pair<std::string, JsonValue>> entries;

    void set(const std::string& key, JsonValue value);
    const JsonValue* get(const std::string& key) const;
};

struct JsonValue {
    std::variant<std::monostate, bool, int64_t, double, std::string, JsonArray, JsonObject> v;

    JsonValue() : v(std::monostate{}) {}
    JsonValue(bool b) : v(b) {}
    JsonValue(int64_t i) : v(i) {}
    JsonValue(uint64_t u) : v((int64_t)u) {}
    JsonValue(double d) : v(d) {}
    JsonValue(const char* s) : v(std::string(s)) {}
    JsonValue(std::string s) : v(std::move(s)) {}
    JsonValue(JsonArray a) : v(std::move(a)) {}
    JsonValue(JsonObject o) : v(std::move(o)) {}
};

std::string jsonDump(const JsonValue& obj);

}  // namespace il2cpp
