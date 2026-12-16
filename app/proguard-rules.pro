# NOVA release rules.
# Library consumer rules (Hilt, Room, OkHttp, Media3, Compose) ship with the
# artifacts; these rules only protect reflection-heavy app-owned types.

-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Room entities are reflected by generated adapters.
-keep class com.nova.downloader.core.database.DownloadEntity { *; }

# Keep Hilt-generated components and entry points.
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }

# Media3 PlayerView is instantiated from XML/Compose interop.
-keep class androidx.media3.ui.PlayerView { *; }

# Warnings from OkHttp's optional platform APIs are expected.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**

# NewPipeExtractor deps (engine upgrade §3.4): Rhino (JS engine used to
# de-obfuscate YouTube player signatures) is loaded reflectively by the
# library; the conservative keep is deliberate and cheap relative to a broken
# YouTube path. jsoup only needs its warnings silenced.
-dontwarn org.mozilla.javascript.**
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.jsoup.**

# Maintained FFmpegKit (LGPL-3.0) JNI callbacks and exception helpers.
-keep class com.arthenica.ffmpegkit.** { *; }
-keep class com.arthenica.smartexception.** { *; }
-dontwarn com.arthenica.ffmpegkit.**
-dontwarn com.arthenica.smartexception.**

# Sideload `full` flavor only: youtubedl-android + Jackson VideoInfo reflection mappers.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.yausername.**
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.**
