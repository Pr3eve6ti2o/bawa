# Bawa wallet release rules (B12).
# R8 full-mode with minify + resource shrinking is enabled for release.

# Trust Wallet Core: the whole API surface is JNI — native methods are
# looked up by class/method name from libTrustWalletCore.so, so nothing
# in the binding may be renamed or stripped.
-keep class wallet.core.jni.** { *; }
-keep class wallet.core.jni.proto.** { *; }
-keep class com.google.protobuf.** { *; }

# Bouncy Castle: registered with the JCA by class name and used for
# Keccak (ENS namehash). Keep the provider and crypto classes.
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# Room: generated database/DAO implementations are instantiated by name.
-keep class com.bawa.wallet.data.** { *; }

# kotlinx.serialization: generated serializers are referenced from
# companion objects by name.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep class **$$serializer { *; }
-keep class com.bawa.wallet.**$$serializer { *; }

# OkHttp / Okio ship their own consumer rules; silence platform notes.
-dontwarn okhttp3.**
-dontwarn okio.**

# ML Kit and CameraX ship consumer rules in their AARs.
