# OneCraft ProGuard / R8 Keep Rules

# Keep native JNI entry points across all bundled engines & Rust Core Bridge
-keep class com.tanmaydatta.onecraft.nativecore.OneCraftCoreBridge { *; }
-keepclassmembers class * {
    native <methods>;
}

# NewPipeExtractor & Mozilla Rhino JavaScript Engine
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-keep class org.schabi.newpipe.** { *; }
-dontwarn org.schabi.newpipe.**

# yt-dlp-android / youtubedl-android & bundled FFmpeg native bindings
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**

# PDFBox-Android (scoped rules — allow R8 to shrink unused PDFBox/FontBox classes in release builds)
-keep class com.tom_roush.pdfbox.android.PDFBoxResourceLoader { *; }
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-keep class com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.** { *; }
-keep class com.tom_roush.fontbox.ttf.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**

# Unbundled Play Services ML Kit Text Recognition & Document Scanner (AARs supply consumer rules)
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.mlkit.**

# AndroidX Media3 & NextLib FFmpeg renderers (Media3 ships consumer ProGuard rules)
-dontwarn androidx.media3.decoder.**
-keep class io.github.anilbeesetti.nextlib.** { *; }
-dontwarn io.github.anilbeesetti.nextlib.**

# Room Database, DAOs & Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.tanmaydatta.onecraft.data.local.** { *; }

# Kotlin Serialization (if transitively present)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# WorkManager workers
-keep class com.tanmaydatta.onecraft.downloader.MediaDownloadWorker { *; }
-keep class com.tanmaydatta.onecraft.downloader.YtDlpAutoUpdateWorker { *; }
-keep class com.tanmaydatta.onecraft.updater.AutoComponentUpdaterWorker { *; }
-keep class com.tanmaydatta.onecraft.updater.SilentAppUpdateWorker { *; }

# Coil / OkHttp / Okio / BouncyCastle optional runtime warnings
-dontwarn coil.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# PdfCraft / UniFFI Rust bridge & BouncyCastle CMS/X.509 Signature Engine (scoped to required classes)
-keep class uniffi.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
-keep class com.tanmaydatta.onecraft.docs.PdfSignatureEngine { *; }
-keep class com.tanmaydatta.onecraft.docs.ReadAloudService { *; }
-keep class com.tanmaydatta.onecraft.pdfcraft.core.** { *; }
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-keep class org.bouncycastle.cms.CMSSignedData { *; }
-keep class org.bouncycastle.cms.SignerInformation { *; }
-keep class org.bouncycastle.cms.jcajce.** { *; }
-keep class org.bouncycastle.cert.X509CertificateHolder { *; }
-keep class org.bouncycastle.operator.jcajce.** { *; }
