# Release build: R8 shrinks and optimizes the code; names stay readable for crash logs.
-dontobfuscate

# The video engine calls its Java side from native code by name: kept whole.
-keep class org.videolan.** { *; }
-dontwarn org.videolan.**

# The core library is plain Kotlin (parsing, timing, sessions): kept, only optimized.
-keep,allowoptimization class app.lainwords.core.** { *; }
# Settings are stored as JSON through generated serializers.
-keep,allowoptimization class app.lainwords.data.** { *; }
