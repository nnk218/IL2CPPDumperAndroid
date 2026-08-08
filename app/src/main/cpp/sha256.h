#pragma once
#include <cstddef>
#include <cstdint>
#include <string>

namespace il2cpp {

// FIPS 180-4 SHA-256, returns the lowercase hex digest.
std::string sha256Hex(const uint8_t* data, size_t len);
std::string sha256Hex(const std::string& data);

}  // namespace il2cpp
