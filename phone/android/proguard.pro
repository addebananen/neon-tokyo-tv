# The page in the WebView calls these by name
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
-dontobfuscate
