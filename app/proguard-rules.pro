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
# ML Kit registers its parts through Firebase's ComponentRegistrar, created
# reflectively. Under R8 full mode the no-arg constructor can be dropped and text
# recognition then fails with an NPE in release builds only (seen in the Scan
# app). gradle.properties already keeps AGP 8's constructor rule; this states the
# one ML Kit and Crashlytics depend on outright, so it survives that flag going.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
