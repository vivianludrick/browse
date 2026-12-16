# App-specific R8 rules. Library rules (Compose, kotlinx.serialization, Coil, androidx.webkit)
# ship as consumer rules, so this stays empty unless something breaks in the minified build.
#
# If you add @JavascriptInterface methods to a WebView engine, keep them, e.g.:
# -keepclassmembers class com.vivianludrick.browse.** { @android.webkit.JavascriptInterface <methods>; }
