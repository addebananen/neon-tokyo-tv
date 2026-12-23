# The Google TV app (every edition but -PntEdition=os; added by app/build.gradle.kts).
# Keep all app classes to prevent R8 class merging/obfuscation issues
# with Room, Gson, and Hilt. R8 still shrinks unused code and
# obfuscates third-party libraries.
-keep class com.lumera.app.** { *; }
