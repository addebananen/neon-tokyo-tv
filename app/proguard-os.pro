# Neon Tokyo OS only (added by app/build.gradle.kts when -PntEdition=os).
# Keep every class and method name, so stacks from the box's health journal, Android's ANR traces
# and the CI's StrictMode reports read without a mapping file. Shrinking and optimisation still run.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# The app's own code: every class and method kept by name (nothing the box, a test or a stack
# names goes missing), but R8 may optimise it: inline small methods and lambdas, devirtualise,
# drop dead branches. Before, `-keep class com.lumera.app.** { *; }` held it exactly as written.
-keep,allowoptimization class com.lumera.app.** { <methods>; }
# Fields stay exactly as they are: Gson (Retrofit's converter, the app's own JSON) and Room write
# them by reflection, which R8 can't see, so it must never treat one as constant or unused
-keepclassmembers class com.lumera.app.** { <fields>; }
# Entry points run by name from the shell (the Siri Remote bridge under app_process)
-keepclasseswithmembers class com.lumera.app.** { public static void main(java.lang.String[]); }
# Constructors as written (Gson and Room build objects through them)
-keepclassmembers class com.lumera.app.** { <init>(...); }

# The assistant: ONNX Runtime's Java side is called from its native library by name
-keep class ai.onnxruntime.** { *; }
