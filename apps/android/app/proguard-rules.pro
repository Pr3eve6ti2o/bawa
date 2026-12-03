# WDK Starter ProGuard / R8 rules.
#
# Release is minified (F26): the defaults (proguard-android-optimize.txt)
# plus :core's consumer rules (JNI keeps for wallet.core.jni) apply to the
# release build.
#
# 1D-F15: kotlinx-serialization-json ships no META-INF/proguard consumer
# rules, so the @Serializable registry models (RegistryModels.kt) decoded
# by Json.decodeFromString<RegistryFile/TokensFile> in ChainRegistry and
# TokenRepository need explicit keeps. The models are normally kept by R8
# through the call graph, but a stripped serializer would crash registry
# load at startup in release only — and no release APK exists to prove
# the minified path — so these rules are the defence. Keep the model
# classes with all members, their generated serializers, and the
# Companion objects the serializer lookup goes through.
-keepattributes *Annotation*, InnerClasses
-keep class com.bawa.wallet.data.AddressFormat { *; }
-keep class com.bawa.wallet.data.PriceFallbackIds { *; }
-keep class com.bawa.wallet.data.ChainRecord { *; }
-keep class com.bawa.wallet.data.TestnetRecord { *; }
-keep class com.bawa.wallet.data.RegistryFile { *; }
-keep class com.bawa.wallet.data.TokenRecord { *; }
-keep class com.bawa.wallet.data.TokensFile { *; }
-keep class com.bawa.wallet.data.**$$serializer { *; }
-keepclassmembers class com.bawa.wallet.data.** {
    *** Companion;
}
