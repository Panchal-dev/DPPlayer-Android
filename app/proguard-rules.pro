# Keep DP Player models, DI, and serialization classes
-keep class org.dpplayer.android.** { *; }
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**

# NewPipeExtractor & Rhino JS engine (YouTube support)
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn javax.lang.model.**
-dontwarn org.jspecify.annotations.**
-dontwarn jdk.dynalink.**

# SMBJ & BouncyCastle / Commons-Net (LAN Network Shares)
-keep class com.hierynomus.** { *; }
-keep class org.apache.commons.net.** { *; }
-dontwarn com.hierynomus.**
-dontwarn org.bouncycastle.**
-dontwarn org.ietf.jgss.**
-dontwarn javax.security.auth.**
-dontwarn org.slf4j.**

# Media3 & nextlib FFmpeg
-keep class io.github.anilbeesetti.nextlib.** { *; }
-keep class androidx.media3.** { *; }
# MBassador (transitive dependency of SMBJ) optional Java EE EL classes + reflection handlers
-keep class net.engio.mbassy.** { *; }
-dontwarn javax.el.**
-dontwarn net.engio.mbassy.dispatch.el.**
