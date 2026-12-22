# Neon Tokyo OS only (added by app/build.gradle.kts when -PntEdition=os).
# Keep every class and method name, so stacks from the box's health journal, Android's ANR traces
# and the CI's StrictMode reports read without a mapping file. Shrinking and optimisation still run.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
