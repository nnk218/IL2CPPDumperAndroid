#include "json.h"

#include <cctype>
#include <cstdio>

namespace il2cpp {

void JsonObject::set(const std::string& key, JsonValue value) {
    for (auto& e : entries) {
        if (e.first == key) {
            e.second = std::move(value);
            return;
        }
    }
    entries.emplace_back(key, std::move(value));
}

const JsonValue* JsonObject::get(const std::string& key) const {
    for (const auto& e : entries) {
        if (e.first == key) return &e.second;
    }
    return nullptr;
}

namespace {

void indent(int d, std::string& sb) { sb.append((size_t)d, ' '); }

void writeEscaped(const std::string& s, std::string& sb) {
    for (unsigned char ch : s) {
        switch (ch) {
        case '"': sb += "\\\""; break;
        case '\\': sb += "\\\\"; break;
        case '\b': sb += "\\b"; break;
        case '\f': sb += "\\f"; break;
        case '\n': sb += "\\n"; break;
        case '\r': sb += "\\r"; break;
        case '\t': sb += "\\t"; break;
        default:
            if (ch < ' ') {
                char buf[8];
                snprintf(buf, sizeof(buf), "\\u%04x", ch);
                sb += buf;
            } else {
                sb += (char)ch;
            }
        }
    }
}

void writeValue(const JsonValue& v, int d, std::string& sb);

void writeDict(const JsonObject& m, int d, std::string& sb) {
    if (m.entries.empty()) {
        sb += "{}";
        return;
    }
    sb += "{\n";
    bool first = true;
    for (const auto& kv : m.entries) {
        if (!first) sb += ",\n";
        first = false;
        indent(d + 1, sb);
        sb += '"';
        writeEscaped(kv.first, sb);
        sb += "\": ";
        writeValue(kv.second, d + 1, sb);
    }
    sb += "\n";
    indent(d, sb);
    sb += "}";
}

void writeList(const JsonArray& l, int d, std::string& sb) {
    if (l.empty()) {
        sb += "[]";
        return;
    }
    sb += "[\n";
    bool first = true;
    for (const auto& item : l) {
        if (!first) sb += ",\n";
        first = false;
        indent(d + 1, sb);
        writeValue(item, d + 1, sb);
    }
    sb += "\n";
    indent(d, sb);
    sb += "]";
}

void writeValue(const JsonValue& v, int d, std::string& sb) {
    switch (v.v.index()) {
    case 0: sb += "null"; break;                       // monostate
    case 1: sb += std::get<bool>(v.v) ? "true" : "false"; break;
    case 2: sb += std::to_string(std::get<int64_t>(v.v)); break;
    case 3: {                                          // double
        double x = std::get<double>(v.v);
        if (x == (double)(long long)x) {
            sb += std::to_string((long long)x);
            sb += ".0";
        } else {
            char buf[64];
            snprintf(buf, sizeof(buf), "%.6f", x);
            sb += buf;
        }
        break;
    }
    case 4: {                                          // string
        sb += '"';
        writeEscaped(std::get<std::string>(v.v), sb);
        sb += '"';
        break;
    }
    case 5: writeList(std::get<JsonArray>(v.v), d, sb); break;
    case 6: writeDict(std::get<JsonObject>(v.v), d, sb); break;
    }
}

}  // namespace

std::string jsonDump(const JsonValue& obj) {
    std::string sb;
    writeValue(obj, 0, sb);
    return sb;
}

}  // namespace il2cpp
