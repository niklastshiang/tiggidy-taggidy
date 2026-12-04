# What R8 must leave alone in the release build (ADR 0009).

# JNA finds its own classes, their fields and methods from native code and by reflection. The AAR
# carries no rules of its own (jna-5.19.1.aar, read on 2026-12-04); these are the ones of JNA's
# FAQ, "JNA on Android", widened from `*` to `**` so that com.sun.jna.ptr and .internal are in.
-dontwarn java.awt.**
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }

# The bindings uniffi-bindgen generates: JNA binds their `external fun`s to the Rust core by name
# (Native.register), reads the structures' fields by name (@Structure.FieldOrder) and calls the
# callback interfaces from Rust.
-keep class ng.tshia.tiggidytaggidy.core.** { *; }

# Names stay as written: the code is public, and a stack trace from a phone reads without a
# mapping file.
-dontobfuscate
