#pragma once
#include <cstddef>
#include <cstdint>
#include <string>

namespace il2cpp {

// Decode a byte buffer to UTF-8 the same way Kotlin's `String(bytes, UTF_8)`
// does: valid sequences pass through byte-for-byte, malformed sequences are
// replaced with U+FFFD per Java's UTF_8 decoder rules. The output is the
// re-encoded UTF-8 string (identical to the input for well-formed input).
std::string utf8DecodeJava(const uint8_t* data, size_t len);

}  // namespace il2cpp
