#include <jni.h>

#include <cstdint>
#include <string>
#include <vector>

#include "elf.h"
#include "metadata.h"
#include "parser.h"
#include "sha256.h"

namespace {

std::vector<uint8_t> toBytes(JNIEnv* env, jbyteArray arr) {
    jsize len = env->GetArrayLength(arr);
    std::vector<uint8_t> out((size_t)len);
    if (len > 0) env->GetByteArrayRegion(arr, 0, len, reinterpret_cast<jbyte*>(out.data()));
    return out;
}

jbyteArray toJByteArray(JNIEnv* env, const std::vector<uint8_t>& v) {
    jbyteArray arr = env->NewByteArray((jsize)v.size());
    if (arr && !v.empty()) {
        env->SetByteArrayRegion(arr, 0, (jsize)v.size(),
                                reinterpret_cast<const jbyte*>(v.data()));
    }
    return arr;
}

jobjectArray toStringArray(JNIEnv* env, const std::vector<std::string>& lines) {
    jclass strClass = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray((jsize)lines.size(), strClass, nullptr);
    for (size_t i = 0; i < lines.size(); i++) {
        jstring s = env->NewStringUTF(lines[i].c_str());
        env->SetObjectArrayElement(arr, (jsize)i, s);
        env->DeleteLocalRef(s);
    }
    env->DeleteLocalRef(strClass);
    return arr;
}

void throwRuntime(JNIEnv* env, const std::string& msg) {
    jclass ex = env->FindClass("java/lang/RuntimeException");
    env->ThrowNew(ex, msg.c_str());
    env->DeleteLocalRef(ex);
}

std::string fmtDouble(double v) {
    std::string s = std::to_string(v);
    while (s.size() > 1 && s.back() == '0') s.pop_back();
    if (!s.empty() && s.back() == '.') s.pop_back();
    return s;
}

}  // namespace

extern "C" {

// long[] symbolSearch(byte[] elfBytes) -> {codeReg, metaReg}
JNIEXPORT jlongArray JNICALL
Java_com_nnk218_il2cppdumper_native_NativeParser_symbolSearch(JNIEnv* env, jclass,
                                                              jbyteArray bytes) {
    try {
        std::vector<uint8_t> data = toBytes(env, bytes);
        il2cpp::Elf64Binary bin(data);
        auto [codeReg, metaReg] = bin.symbolSearch();
        jlongArray out = env->NewLongArray(2);
        jlong vals[2] = {(jlong)codeReg, (jlong)metaReg};
        env->SetLongArrayRegion(out, 0, 2, vals);
        return out;
    } catch (const std::exception& e) {
        throwRuntime(env, e.what());
        return nullptr;
    }
}

// byte[] applyRelocations(byte[] elfBytes) -> patched copy of the binary
JNIEXPORT jbyteArray JNICALL
Java_com_nnk218_il2cppdumper_native_NativeParser_applyRelocations(JNIEnv* env, jclass,
                                                                  jbyteArray bytes) {
    try {
        std::vector<uint8_t> data = toBytes(env, bytes);
        il2cpp::Elf64Binary bin(data);
        bin.applyRelocations();
        return toJByteArray(env, data);
    } catch (const std::exception& e) {
        throwRuntime(env, e.what());
        return nullptr;
    }
}

// String[] elfFingerprint(byte[] elfBytes) -> key<TAB>value lines, the same
// fingerprint elf_fingerprint.py emits from the PC oracle Elf64Binary.
JNIEXPORT jobjectArray JNICALL
Java_com_nnk218_il2cppdumper_native_NativeParser_elfFingerprint(JNIEnv* env, jclass,
                                                                jbyteArray bytes) {
    try {
        std::vector<uint8_t> data = toBytes(env, bytes);
        il2cpp::Elf64Binary bin(data);
        std::vector<std::string> lines;
        lines.push_back("len\t" + std::to_string(data.size()));
        lines.push_back("machine\t" + std::to_string(bin.machine));
        lines.push_back("ptr\t" + std::to_string(bin.ptr));
        lines.push_back("phdr_count\t" + std::to_string(bin.phdrs.size()));
        lines.push_back("shdr_count\t" + std::to_string(bin.shdrs.size()));
        auto [codeReg, metaReg] = bin.symbolSearch();
        char buf[96];
        snprintf(buf, sizeof(buf), "symbol_search\t0x%llx,0x%llx",
                 (unsigned long long)codeReg, (unsigned long long)metaReg);
        lines.push_back(buf);
        auto rng = [&](const std::string& key,
                       const std::vector<std::pair<uint64_t, uint64_t>>& ranges) {
            std::string s = key + "\t";
            for (size_t i = 0; i < ranges.size(); i++) {
                if (i) s += ";";
                s += std::to_string(ranges[i].first) + ":" + std::to_string(ranges[i].second);
            }
            lines.push_back(s);
        };
        rng("data_ranges", bin.dataScanRanges());
        rng("exec_ranges", bin.execScanRanges());
        rng("va_data_ranges", bin.vaDataRanges());
        rng("va_exec_ranges", bin.vaExecRanges());
        auto syms = bin.readSymtable();
        lines.push_back("sym_count\t" + std::to_string(syms.size()));
        std::string symBody;
        for (size_t i = 0; i < syms.size(); i++) {
            if (i) symBody += '\n';
            symBody += syms[i].name + "\t" + std::to_string((long long)syms[i].value);
        }
        symBody += '\n';
        lines.push_back("sym_digest\t" + il2cpp::sha256Hex(symBody));
        bin.applyRelocations();
        lines.push_back("reloc_sha256\t" + il2cpp::sha256Of(data));
        return toStringArray(env, lines);
    } catch (const std::exception& e) {
        throwRuntime(env, e.what());
        return nullptr;
    }
}

// String[] metadataFingerprint(byte[] metadataBytes) -> Metadata.kt fingerprint()
JNIEXPORT jobjectArray JNICALL
Java_com_nnk218_il2cppdumper_native_NativeParser_metadataFingerprint(JNIEnv* env, jclass,
                                                                     jbyteArray bytes) {
    try {
        std::vector<uint8_t> data = toBytes(env, bytes);
        il2cpp::Metadata meta(data);
        auto fp = meta.fingerprint();
        std::vector<std::string> lines;
        lines.reserve(fp.size());
        for (const auto& kv : fp) lines.push_back(kv.first + "\t" + kv.second);
        return toStringArray(env, lines);
    } catch (const std::exception& e) {
        throwRuntime(env, e.what());
        return nullptr;
    }
}

// String[] metadataSummary(byte[] metadataBytes) -> quick parse sanity counts
JNIEXPORT jobjectArray JNICALL
Java_com_nnk218_il2cppdumper_native_NativeParser_metadataSummary(JNIEnv* env, jclass,
                                                                 jbyteArray bytes) {
    try {
        std::vector<uint8_t> data = toBytes(env, bytes);
        il2cpp::Metadata meta(data);
        std::vector<std::string> lines = {
            "version\t" + fmtDouble(meta.refinedVersion),
            "strings\t" + std::to_string(meta.strings.size()),
            "stringLiterals\t" + std::to_string(meta.stringLiterals.size()),
            "typeDefs\t" + std::to_string(meta.typeDefs.size()),
            "methods\t" + std::to_string(meta.methods.size()),
            "fields\t" + std::to_string(meta.fields.size()),
            "params\t" + std::to_string(meta.params.size()),
            "properties\t" + std::to_string(meta.properties.size()),
            "events\t" + std::to_string(meta.events.size()),
            "images\t" + std::to_string(meta.images.size()),
            "assemblies\t" + std::to_string(meta.assemblies.size()),
        };
        return toStringArray(env, lines);
    } catch (const std::exception& e) {
        throwRuntime(env, e.what());
        return nullptr;
    }
}

// long[] parse(String binaryPath, String metadataPath, String outDir,
//              boolean dumpCs, boolean dummyDll, boolean dumpAttributes,
//              boolean dumpEvents, NativeParseProgress progress)
JNIEXPORT jlongArray JNICALL
Java_com_nnk218_il2cppdumper_native_NativeParser_parse(JNIEnv* env, jclass,
                                                       jstring binaryPath, jstring metadataPath,
                                                       jstring outDir, jboolean dumpCs,
                                                       jboolean dummyDll, jboolean dumpAttributes,
                                                       jboolean dumpEvents, jobject progress) {
    try {
        const char* b = env->GetStringUTFChars(binaryPath, nullptr);
        const char* m = env->GetStringUTFChars(metadataPath, nullptr);
        const char* o = env->GetStringUTFChars(outDir, nullptr);
        std::string bp = b ? b : "";
        std::string mp = m ? m : "";
        std::string od = o ? o : "";
        if (b) env->ReleaseStringUTFChars(binaryPath, b);
        if (m) env->ReleaseStringUTFChars(metadataPath, m);
        if (o) env->ReleaseStringUTFChars(outDir, o);

        il2cpp::ParseConfig cfg;
        cfg.dumpCs = dumpCs == JNI_TRUE;
        cfg.dummyDll = dummyDll == JNI_TRUE;
        cfg.dumpAttributes = dumpAttributes == JNI_TRUE;
        cfg.dumpEvents = dumpEvents == JNI_TRUE;

        il2cpp::ParseProgressFn cb;
        if (progress != nullptr) {
            // parse() is synchronous on this thread, so local refs stay valid.
            jclass progClass = env->GetObjectClass(progress);
            jmethodID onProgress = env->GetMethodID(progClass, "onProgress", "(IF)V");
            if (progClass) env->DeleteLocalRef(progClass);
            if (onProgress != nullptr) {
                cb = [env, progress, onProgress](int phase, float fraction) {
                    env->CallVoidMethod(progress, onProgress, (jint)phase, (jfloat)fraction);
                };
            }
        }

        il2cpp::ParseResult r = il2cpp::parse(bp, mp, od, cfg, cb);
        jlongArray out = env->NewLongArray(5);
        jlong vals[5] = {r.methodCount, r.stringCount, r.metadataCount,
                         r.metaMethodCount, r.addressCount};
        env->SetLongArrayRegion(out, 0, 5, vals);
        return out;
    } catch (const std::exception& e) {
        throwRuntime(env, e.what());
        return nullptr;
    }
}

}  // extern "C"
