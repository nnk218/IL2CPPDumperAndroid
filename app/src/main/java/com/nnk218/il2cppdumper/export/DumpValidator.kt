package com.nnk218.il2cppdumper.export

import java.io.File
import java.io.RandomAccessFile

/**
 * Validation layer between acquisition and parsing. Checks global-metadata.dat
 * (magic/version/header size), libil2cpp.so (ELF magic/class/machine/header
 * tables) and the pair itself, mirroring the preconditions the parser already
 * enforces — but failing clearly *before* any parse work starts.
 *
 * The checks are deliberately permissive: every artifact the parser can handle
 * (all supported IL2CPP versions, AArch64/x86-64 ELF64) must pass.
 */
object DumpValidator {

    private const val METADATA_MAGIC = 0xFAB11BAFL
    private const val ELF_MAGIC = 0x464C457F // 0x7F 'E' 'L' 'F'
    private const val SUPPORTED_VERSION_MIN = 19
    private const val SUPPORTED_VERSION_MAX = 64
    private const val AARCH64 = 183
    private const val X86_64 = 62
    private const val V38_SECTION_ENTRIES = 31
    private const val V38_HEADER_BYTES = 8 + V38_SECTION_ENTRIES * 12

    /** Validate the dump pair; returns errors (empty list when valid). */
    fun validate(metadataFile: File, binaryFile: File): List<String> {
        val errors = ArrayList<String>()
        if (!metadataFile.isFile) errors.add("missing ${Exporter.EXPORT_METADATA} in dump dir")
        if (!binaryFile.isFile) errors.add("missing ${Exporter.EXPORT_BINARY} in dump dir")
        if (metadataFile.isFile) errors.addAll(validateMetadata(metadataFile))
        if (binaryFile.isFile) errors.addAll(validateBinary(binaryFile))
        return errors
    }

    fun validateDir(dumpDir: File): List<String> =
        validate(File(dumpDir, Exporter.EXPORT_METADATA), File(dumpDir, Exporter.EXPORT_BINARY))

    private fun validateMetadata(f: File): List<String> {
        val size = f.length()
        if (size < 8) return listOf("global-metadata.dat too small ($size bytes)")

        val headLen = minOf(size, 512L).toInt()
        val head = ByteArray(headLen)
        try {
            RandomAccessFile(f, "r").use { it.readFully(head) }
        } catch (e: Exception) {
            return listOf("cannot read global-metadata.dat: ${e.message ?: e.javaClass.simpleName}")
        }

        val magic = leU32(head, 0)
        if (magic != METADATA_MAGIC) {
            return listOf("bad metadata magic 0x%08X (file may be protected/encrypted)".format(magic))
        }
        val version = leU32(head, 4).toInt()
        val errors = ArrayList<String>()
        if (version < SUPPORTED_VERSION_MIN || version > SUPPORTED_VERSION_MAX) {
            errors.add("unsupported metadata version $version (supported $SUPPORTED_VERSION_MIN..$SUPPORTED_VERSION_MAX)")
        }
        // Mirror Metadata.parseHeader's "file too small" guard: v38+ uses the
        // fixed section table; older versions have a fixed-width field header
        // of at least 46 u32 fields (sanity, version, 20 table pairs, images,
        // assemblies).
        val minHeader = if (version >= 38) V38_HEADER_BYTES else 46 * 4
        if (size < minHeader) {
            errors.add("metadata header (v$version) exceeds file size ($size bytes)")
        }
        return errors
    }

    private fun validateBinary(f: File): List<String> {
        val size = f.length()
        if (size < 64) return listOf("libil2cpp.so too small ($size bytes)")

        val errors = ArrayList<String>()
        try {
            RandomAccessFile(f, "r").use { raf ->
                val ehdr = ByteArray(64)
                raf.readFully(ehdr)

                val magic = leU32(ehdr, 0)
                if (magic != ELF_MAGIC.toLong()) {
                    return listOf("libil2cpp.so is not an ELF file")
                }
                if (ehdr[4].toInt() != 2) errors.add("only 64-bit ELF supported")
                val machine = leU16(ehdr, 18)
                if (machine != AARCH64 && machine != X86_64) {
                    errors.add("unsupported ELF machine $machine (expected AArch64 or x86-64)")
                }
                val ePhentsize = leU16(ehdr, 54)
                val ePhnum = leU16(ehdr, 56)
                val eShentsize = leU16(ehdr, 58)
                val eShnum = leU16(ehdr, 60)

                // The parser reads fixed-size (56/64 byte) headers using the
                // declared entry size as the stride and breaks when an entry no
                // longer fits — so truncated tables are tolerated. Only reject
                // entry sizes that would make the fixed-size reads overlap.
                if (ePhnum != 0 && ePhentsize < 56) {
                    errors.add("program header entry size too small ($ePhentsize)")
                }
                if (eShnum != 0 && eShentsize < 64) {
                    errors.add("section header entry size too small ($eShentsize)")
                }
            }
        } catch (e: Exception) {
            return listOf("cannot read libil2cpp.so: ${e.message ?: e.javaClass.simpleName}")
        }
        return errors
    }

    private fun leU16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun leU32(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFF)
            or ((b[off + 1].toLong() and 0xFF) shl 8)
            or ((b[off + 2].toLong() and 0xFF) shl 16)
            or ((b[off + 3].toLong() and 0xFF) shl 24))

    private fun leU64(b: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (b[off + i].toLong() and 0xFF)
        return v
    }
}
