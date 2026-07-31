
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

# Keep AirPlay related classes
-keep class com.airplaymonitor.app.protocol.** { *; }
-keep class com.airplaymonitor.app.service.** { *; }
-keep class com.airplaymonitor.app.video.** { *; }
-keep class com.airplaymonitor.app.connection.** { *; }
-keep class com.airplaymonitor.app.performance.** { *; }

# Keep JmDNS classes
-keep class javax.jmdns.** { *; }
-keep class org.jmdns.** { *; }

# Keep SLF4J classes
-keep class org.slf4j.** { *; }

# Keep media3 classes
-keep class androidx.media3.** { *; }

# Keep network and reflection classes for OnePlus compatibility
-keep class java.net.** { *; }
-keep class android.net.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep service and broadcast receiver classes
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver

# Keep Kotlin metadata
-keep class kotlin.Metadata { *; }

# Keep coroutines
-keep class kotlinx.coroutines.** { *; }
