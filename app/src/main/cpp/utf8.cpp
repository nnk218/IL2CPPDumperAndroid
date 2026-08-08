#include "utf8.h"

namespace il2cpp {

// Faithful port of Java's UTF_8 decoder (sun.nio.cs.UTF_8) observable
// behavior under the REPLACE (U+FFFD) coding error action. Empirically pinned
// against the JVM:
//   - an invalid lead / lone continuation consumes 1 byte -> 1 U+FFFD
//   - a lead followed by a non-continuation consumes just the lead -> 1 U+FFFD
//     (the offending byte is reprocessed)
//   - overlong 2/3/4-byte sequences consume only the lead byte; the remaining
//     continuation bytes are each reprocessed as malformed (N replacements)
//   - surrogate 3-byte sequences (ED A0-BF) consume all 3 bytes -> 1 U+FFFD
//   - a bad third/fourth continuation byte consumes the valid prefix (2/3)
//     and reprocesses the bad byte
std::string utf8DecodeJava(const uint8_t* s, size_t len) {
    std::string out;
    out.reserve(len);
    size_t sp = 0;
    const std::string REPL = "\xEF\xBF\xBD";  // U+FFFD

    while (sp < len) {
        uint8_t b1 = s[sp];
        if (b1 < 0x80) {
            out += (char)b1;
            sp++;
            continue;
        }
        if (b1 == 0xFE || b1 == 0xFF) {
            out += REPL;
            sp++;
            continue;
        }
        switch (b1 >> 4) {
        case 0x8: case 0x9: case 0xA: case 0xB:
            // 0x80-0xBF lone continuation byte
            out += REPL;
            sp++;
            break;
        case 0xC: case 0xD: {  // 2-byte lead 0xC0-0xDF
            if (sp + 1 >= len) {
                out += REPL;
                sp++;
                break;
            }
            uint8_t b2 = s[sp + 1];
            if ((b2 & 0xC0) != 0x80) {
                out += REPL;
                sp++;
                break;
            }
            if (b1 < 0xC2) {  // overlong C0/C1: lead alone is malformed
                out += REPL;
                sp++;
                break;
            }
            uint32_t uc = ((uint32_t)(b1 << 6) & 0x7C0) | (uint32_t)(b2 & 0x3F);
            out += (char)(0xC0 | (uc >> 6));
            out += (char)(0x80 | (uc & 0x3F));
            sp += 2;
            break;
        }
        case 0xE: {  // 3-byte lead 0xE0-0xEF
            if (sp + 1 >= len) {
                out += REPL;
                sp++;
                break;
            }
            uint8_t b2 = s[sp + 1];
            if ((b2 & 0xC0) != 0x80) {
                out += REPL;
                sp++;
                break;
            }
            if (b1 == 0xE0 && (b2 & 0xE0) == 0x80) {  // overlong prefix E0 80-BF
                out += REPL;
                sp++;
                break;
            }
            if (sp + 2 >= len) {
                out += REPL;
                sp += 2;
                break;
            }
            uint8_t b3 = s[sp + 2];
            if ((b3 & 0xC0) != 0x80) {
                out += REPL;
                sp += 2;
                break;
            }
            uint32_t uc = ((uint32_t)(b1 << 12) & 0xF000) |
                          ((uint32_t)(b2 << 6) & 0xFC0) | (uint32_t)(b3 & 0x3F);
            if (uc >= 0xD800 && uc < 0xE000) {  // surrogate ED A0-BF
                out += REPL;
                sp += 3;
                break;
            }
            out += (char)(0xE0 | (uc >> 12));
            out += (char)(0x80 | ((uc >> 6) & 0x3F));
            out += (char)(0x80 | (uc & 0x3F));
            sp += 3;
            break;
        }
        default: {  // 4-byte lead 0xF0-0xFF
            if (b1 > 0xF4) {  // invalid lead
                out += REPL;
                sp++;
                break;
            }
            if (sp + 1 >= len) {
                out += REPL;
                sp++;
                break;
            }
            uint8_t b2 = s[sp + 1];
            if ((b2 & 0xC0) != 0x80) {
                out += REPL;
                sp++;
                break;
            }
            // overlong F0 80-8F / out-of-range F4 90-BF prefix: lead alone is
            // malformed, remaining bytes are reprocessed (per-byte output)
            if ((b1 == 0xF0 && b2 <= 0x8F) || (b1 == 0xF4 && b2 >= 0x90)) {
                out += REPL;
                sp++;
                break;
            }
            if (sp + 2 >= len) {
                out += REPL;
                sp += 2;
                break;
            }
            uint8_t b3 = s[sp + 2];
            if ((b3 & 0xC0) != 0x80) {
                out += REPL;
                sp += 2;
                break;
            }
            if (sp + 3 >= len) {
                out += REPL;
                sp += 3;
                break;
            }
            uint8_t b4 = s[sp + 3];
            if ((b4 & 0xC0) != 0x80) {
                out += REPL;
                sp += 3;
                break;
            }
            uint32_t uc = ((uint32_t)(b1 << 18) & 0x1C0000) |
                          ((uint32_t)(b2 << 12) & 0x3F000) |
                          ((uint32_t)(b3 << 6) & 0xFC0) | (uint32_t)(b4 & 0x3F);
            if (uc < 0x10000 || uc > 0x10FFFF) {  // overlong / out of range
                out += REPL;
                sp++;
                break;
            }
            // Valid supplementary char: Java emits a surrogate pair; re-encoded
            // back to UTF-8 this is the same 4 bytes.
            out += (char)b1;
            out += (char)b2;
            out += (char)b3;
            out += (char)b4;
            sp += 4;
            break;
        }
        }
    }
    return out;
}

}  // namespace il2cpp
