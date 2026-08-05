#!/usr/bin/env python3
"""Emit canonical ELF fingerprints from the oracle (dump_game.py Elf64Binary).

Each fingerprint is a set of key<TAB>value lines that the Kotlin Elf64Binary
must reproduce byte-for-byte. The strongest gate is reloc_sha256: the SHA-256
of the full binary after apply_relocations(), so any deviation in header parse,
VA map or relocation handling changes it.

Variants (one file each, <lib>.elf_fp):
  .full    - the file as-is
  .trunc   - truncated to the end of the last PT_LOAD (section-header table
             lives past the last segment, so memory dumps lack it entirely)
  .shdrmid - truncated into the middle of the section-header table (the
             shdr parse must break mid-way, not overrun)

Usage:
    python3 elf_fingerprint.py <libil2cpp.so> [output_dir]
"""

import hashlib
import os
import struct
import sys

_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))  # android/
_DUMPER_ROOT = os.path.dirname(_ROOT)  # repo root holding il2cpp_dumper/
if _DUMPER_ROOT not in sys.path:
    sys.path.insert(0, _DUMPER_ROOT)

from il2cpp_dumper.dumpers.dump_game import Elf64Binary  # noqa: E402


def max_pt_load_end(data: bytes) -> int:
    e_phoff = struct.unpack_from("<Q", data, 32)[0]
    e_phnum = struct.unpack_from("<H", data, 56)[0]
    e_phentsize = struct.unpack_from("<H", data, 54)[0]
    end = 0
    for i in range(e_phnum):
        p = struct.unpack_from("<IIQQQQQQ", data, e_phoff + i * e_phentsize)
        if p[0] == 1:  # PT_LOAD
            end = max(end, p[2] + p[5])  # offset + filesz
    return end


def shdr_mid(data: bytes) -> int:
    e_shoff = struct.unpack_from("<Q", data, 40)[0]
    e_shnum = struct.unpack_from("<H", data, 60)[0]
    e_shentsize = struct.unpack_from("<H", data, 58)[0]
    if not e_shoff or not e_shnum:
        return len(data)
    mid = e_shoff + (e_shnum // 2) * e_shentsize
    return min(mid, len(data))


def fingerprint(data: bytes) -> list:
    b = Elf64Binary(data)
    out = []
    out.append("len\t%d" % len(data))
    out.append("machine\t%d" % b.machine)
    out.append("ptr\t%d" % b.ptr)
    out.append("phdr_count\t%d" % len(b.phdrs))
    out.append("shdr_count\t%d" % len(b.shdrs))
    code_reg, meta_reg = b.symbol_search()
    out.append("symbol_search\t0x%x,0x%x" % (code_reg, meta_reg))

    def rng(key, ranges):
        out.append(key + "\t" + ";".join("%d:%d" % (a, e) for a, e in ranges))

    rng("data_ranges", b.data_scan_ranges())
    rng("exec_ranges", b.exec_scan_ranges())
    rng("va_data_ranges", b.va_data_ranges())
    rng("va_exec_ranges", b.va_exec_ranges())

    syms = b.read_symtable()
    out.append("sym_count\t%d" % len(syms))
    sym_digest = hashlib.sha256(
        ("\n".join("%s\t%d" % (n, v) for n, v in syms) + "\n").encode("utf-8")
    ).hexdigest()
    out.append("sym_digest\t" + sym_digest)

    b.apply_relocations()
    out.append("reloc_sha256\t" + hashlib.sha256(bytes(b.data)).hexdigest())
    return out


def main():
    if len(sys.argv) < 2:
        print(__doc__, file=sys.stderr)
        return 2
    lib = sys.argv[1]
    outdir = sys.argv[2] if len(sys.argv) > 2 else os.path.dirname(lib)
    with open(lib, "rb") as f:
        data = f.read()
    base = os.path.basename(os.path.dirname(lib))
    variants = {
        "full": data,
        "trunc": data[: max_pt_load_end(data)],
        "shdrmid": data[: shdr_mid(data)],
    }
    for suffix, blob in variants.items():
        with open(os.path.join(outdir, "%s.elf_fp.%s" % (base, suffix)), "w") as f:
            f.write("\n".join(fingerprint(blob)) + "\n")
        print("%-10s %d bytes" % (suffix, len(blob)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
