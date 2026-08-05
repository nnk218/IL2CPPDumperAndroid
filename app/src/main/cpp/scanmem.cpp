// scanmem.cpp - on-device il2cpp metadata scan helper (runs as root via su).
//
// Usage: scanmem <pid> <outdir> [--anon] [--bin] [--size 0x1000000]
//
// Writes go straight into <outdir> (created if missing) under canonical names:
//   metadata  -> <outdir>/global-metadata.dat
//   binary    -> <outdir>/libil2cpp.so
// so repeated scans always leave exactly one pair per outdir. <outdir> is
// typically the app's Documents/Il2CppDumps/<package>/ folder.
//
// Default: scan readable ranges for the decrypted il2cpp metadata header
// (magic 0xFAB11BAF, version u32@+4 in 1..99) and write global-metadata.dat
// for each hit.
//
// --bin: instead, reconstruct libil2cpp.so from its readable mappings into
//        <outdir>/libil2cpp.so.
//
// Default: all readable ranges. --anon restricts to anonymous (no pathname or
// [....]) ranges. Real games often keep the decrypted metadata in a file-backed
// mapping (e.g. mmap of the game's own Metadata/global-metadata.dat), so the
// broader default is required to actually find it.
//
// stdout protocol (machine-parsed by the app):
//   MAPS <total> <selected> <bytes>
//   PROGRESS <done> <total>
//   HIT 0x<va> <version> <path>
//   WROTE <file> <bytes> <version>
//   BIN <file> <bytes> <elf_ok_0_or_1>
//   DONE <count>
// stderr: ERR <msg>

#include <cerrno>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

static const unsigned char MAGIC[4] = {0xAF, 0x1B, 0xB1, 0xFA};
static const unsigned long long MAX_RANGE = 0x40000000ULL;  // skip ranges > 1 GiB
static const size_t CHUNK = 1u << 20;                        // 1 MiB read chunk

// mkdir -p equivalent for the output directory.
static void mkdirs(const char* path) {
    char tmp[1024];
    snprintf(tmp, sizeof(tmp), "%s", path);
    for (char* p = tmp + 1; *p; p++) {
        if (*p == '/') {
            *p = '\0';
            ::mkdir(tmp, 0755);
            *p = '/';
        }
    }
    ::mkdir(tmp, 0755);
}

struct Range {
    unsigned long long start, end;
    unsigned long long foff;  // file offset for file-backed mappings
    std::string path;
    bool readable = false;
};

struct Hit {
    unsigned long long va;
    unsigned int version;
    std::string path;
};

static std::vector<Range> parseMaps(int pid, std::string* err) {
    char path[64];
    snprintf(path, sizeof(path), "/proc/%d/maps", pid);
    FILE* f = fopen(path, "r");
    if (!f) {
        char buf[256];
        snprintf(buf, sizeof(buf), "cannot open %s: %s", path, strerror(errno));
        *err = buf;
        return {};
    }
    std::vector<Range> out;
    char line[1024];
    while (fgets(line, sizeof(line), f)) {
        Range r;
        char perms[8] = {0}, dev[16] = {0}, inode[24] = {0};
        char pathbuf[600] = {0};
        int n = sscanf(line, "%llx-%llx %7s %llx %15s %23s %599s",
                       &r.start, &r.end, perms, &r.foff, dev, inode, pathbuf);
        if (n < 3) continue;
        r.readable = strchr(perms, 'r') != nullptr;
        r.path = pathbuf;
        out.push_back(std::move(r));
    }
    fclose(f);
    return out;
}

static void scanRange(int memfd, unsigned long long start, unsigned long long end,
                      const std::string& path, std::vector<Hit>& hits) {
    const unsigned long long size = end - start;
    std::vector<unsigned char> buf(CHUNK + 4);
    unsigned long long pos = 0;
    size_t carried = 0;
    while (pos < size) {
        size_t want = (size_t)(size - pos);
        if (want > CHUNK) want = CHUNK;
        ssize_t got = pread(memfd, buf.data() + carried, want, (off_t)(start + pos));
        if (got <= 0) return;
        const size_t total = carried + (size_t)got;
        const unsigned char* b = buf.data();
        for (size_t i = 0; i + 4 <= total; i++) {
            if (b[i] == MAGIC[0] && b[i + 1] == MAGIC[1] &&
                b[i + 2] == MAGIC[2] && b[i + 3] == MAGIC[3]) {
                if (i + 8 <= total) {
                    uint32_t ver;
                    memcpy(&ver, b + i + 4, 4);
                    if (ver >= 1 && ver <= 99) {
                        // first `carried` bytes correspond to the previous
                        // chunk's tail, already at VA start+pos-carried
                        const unsigned long long va =
                            start + pos - (unsigned long long)carried + (unsigned long long)i;
                        hits.push_back(Hit{va, ver, path});
                    }
                }
            }
        }
        if (got < (ssize_t)want) break;
        pos += want;
        if (total >= 3) {
            memcpy(buf.data(), b + total - 3, 3);
            carried = 3;
        } else {
            carried = 0;
        }
    }
}

static void writeDump(int memfd, unsigned long long va, unsigned int ver,
                      unsigned long long size, const std::string& outdir) {
    const std::string fn = outdir + "/global-metadata.dat";
    int fd = open(fn.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) {
        fprintf(stderr, "ERR cannot create %s: %s\n", fn.c_str(), strerror(errno));
        return;
    }
    unsigned char buf[1u << 16];
    unsigned long long written = 0;
    while (written < size) {
        size_t want = (size_t)(size - written);
        if (want > sizeof(buf)) want = sizeof(buf);
        ssize_t got = pread(memfd, buf, want, (off_t)(va + written));
        if (got <= 0) break;
        ssize_t w = write(fd, buf, (size_t)got);
        if (w <= 0) break;
        written += (unsigned long long)w;
    }
    close(fd);
    printf("WROTE %s %llu %u\n", fn.c_str(), written, ver);
    fflush(stdout);
}

// Reconstruct libil2cpp.so from its readable mappings: each mapping tells us its
// VA range AND its file offset, so we read memory at the (readable) VA and place
// it at the correct file offset. Recovers relocation-applied data that
// reloc-stripped APK copies lack. Mirrors dump_memory.py's dump_binary().
static int dumpBinary(int memfd, const std::vector<Range>& ranges, const std::string& outdir) {
    struct Entry { unsigned long long start, end, foff; };
    std::vector<Entry> entries;
    for (const Range& r : ranges) {
        if (r.path.find("libil2cpp.so") == std::string::npos) continue;
        if (!r.readable) continue;
        entries.push_back({r.start, r.end, r.foff});
    }
    if (entries.empty()) {
        fprintf(stderr, "ERR libil2cpp.so not mapped\n");
        return 1;
    }
    unsigned long long total = 0;
    for (const Entry& e : entries) {
        const unsigned long long endOff = e.foff + (e.end - e.start);
        if (endOff > total) total = endOff;
    }
    if (total > 0x40000000ULL) {  // cap at 1 GiB
        fprintf(stderr, "ERR libil2cpp.so dump too large (0x%llx)\n", total);
        return 1;
    }
    std::vector<unsigned char> buf(total, 0);
    std::sort(entries.begin(), entries.end(),
              [](const Entry& a, const Entry& b) { return a.start < b.start; });
    for (const Entry& e : entries) {
        const unsigned long long size = e.end - e.start;
        unsigned long long off = 0;
        while (off < size) {
            size_t want = (size_t)(size - off);
            if (want > CHUNK) want = CHUNK;
            const ssize_t got = pread(memfd, buf.data() + e.foff + off, want,
                                      (off_t)(e.start + off));
            if (got <= 0) break;
            off += (unsigned long long)got;
        }
    }
    const bool elfOk = buf.size() >= 4 && buf[0] == 0x7f && buf[1] == 'E' &&
                       buf[2] == 'L' && buf[3] == 'F';
    const std::string fn = outdir + "/libil2cpp.so";
    int fd = open(fn.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) {
        fprintf(stderr, "ERR cannot create %s: %s\n", fn.c_str(), strerror(errno));
        return 1;
    }
    size_t written = 0;
    while (written < buf.size()) {
        const ssize_t w = write(fd, buf.data() + written, buf.size() - written);
        if (w <= 0) break;
        written += (size_t)w;
    }
    close(fd);
    printf("BIN %s %zu %d\n", fn.c_str(), buf.size(), elfOk ? 1 : 0);
    fflush(stdout);
    if (!elfOk) fprintf(stderr, "ERR dumped buffer is not a valid ELF\n");
    return elfOk ? 0 : 1;
}

int main(int argc, char** argv) {
    if (argc < 3) {
        fprintf(stderr, "usage: %s <pid> <outdir> [--anon] [--bin] [--size N]\n", argv[0]);
        return 2;
    }
    const int pid = atoi(argv[1]);
    const std::string outdir = argv[2];
    mkdirs(outdir.c_str());
    bool anonOnly = false;
    bool binMode = false;
    unsigned long long dumpSize = 0x1000000ULL;
    for (int i = 3; i < argc; i++) {
        if (strcmp(argv[i], "--anon") == 0) {
            anonOnly = true;
        } else if (strcmp(argv[i], "--bin") == 0) {
            binMode = true;
        } else if (strcmp(argv[i], "--size") == 0 && i + 1 < argc) {
            dumpSize = strtoull(argv[++i], nullptr, 0);
        }
    }

    std::string err;
    std::vector<Range> ranges = parseMaps(pid, &err);
    if (ranges.empty()) {
        fprintf(stderr, "ERR %s\n", err.c_str());
        return 1;
    }

    unsigned long long totalBytes = 0;
    std::vector<Range*> sel;
    for (Range& r : ranges) {
        if (!r.readable) continue;
        if (r.end - r.start > MAX_RANGE) continue;
        const bool anon = r.path.empty() || r.path[0] == '[';
        if (anonOnly && !anon) continue;
        sel.push_back(&r);
        totalBytes += r.end - r.start;
    }
    printf("MAPS %zu %zu %llu\n", ranges.size(), sel.size(), totalBytes);
    fflush(stdout);

    char path[64];
    snprintf(path, sizeof(path), "/proc/%d/mem", pid);
    int memfd = open(path, O_RDONLY);
    if (memfd < 0) {
        fprintf(stderr, "ERR cannot open %s: %s\n", path, strerror(errno));
        return 1;
    }

    if (binMode) {
        const int rc = dumpBinary(memfd, ranges, outdir);
        close(memfd);
        return rc;
    }

    std::vector<Hit> hits;
    size_t done = 0;
    for (Range* r : sel) {
        scanRange(memfd, r->start, r->end, r->path, hits);
        done++;
        if (done % 100 == 0 || done == sel.size()) {
            printf("PROGRESS %zu %zu\n", done, sel.size());
            fflush(stdout);
        }
    }
    for (Hit& h : hits) {
        printf("HIT 0x%llx %u %s\n", h.va, h.version, h.path.c_str());
        fflush(stdout);
        writeDump(memfd, h.va, h.version, dumpSize, outdir);
    }
    printf("DONE %zu\n", hits.size());
    fflush(stdout);
    close(memfd);
    return 0;
}
