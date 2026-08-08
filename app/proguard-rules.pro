# Release hardening: R8 shrink + obfuscate rules.
#
# CRITICAL: NativeParser is bound from C++ via static JNI (Java_com_nnk218_
# il2cppdumper_native_NativeParser_*). The class name and every native method
# name must survive R8 byte-for-byte, otherwise the native parse path breaks
# with UnsatisfiedLinkError. Do not narrow these keeps.
-keep class com.nnk218.il2cppdumper.native.NativeParser { *; }
-keep class com.nnk218.il2cppdumper.native.NativeParseProgress { *; }
-keepclasseswithmembers class com.nnk218.il2cppdumper.native.** {
    native <methods>;
}

# The parser port is the app's core contract (byte-identical to the PC oracle).
# It is fully reachable from MainActivity but kept verbatim to eliminate any
# chance of R8 altering parsing behavior.
-keep class com.nnk218.il2cppdumper.parser.** { *; }

# Manifest-referenced components are kept by AGP's default rules; these keeps
# are belt-and-suspenders for the service used by the floating window.
-keep class com.nnk218.il2cppdumper.bubble.BubbleService { *; }
-keep class com.nnk218.il2cppdumper.bubble.DumpSearch { *; }
