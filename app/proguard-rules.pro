# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile
# Lucent v0.202 release rules. Media3/Compose/AdMob/Billing ship consumer
# rules; keep Lucent entry points and reflection-adjacent surfaces.
-keep class com.brouken.player.** { *; }
-keep class com.brouken.player.core.** { *; }
-keep class com.brouken.player.feature.** { *; }
-dontwarn androidx.media3.**
-dontwarn com.google.android.gms.**
-dontwarn com.android.billingclient.**
-keepattributes Signature, InnerClasses, EnclosingMethod
