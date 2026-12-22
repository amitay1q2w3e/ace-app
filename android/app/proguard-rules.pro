# youtubedl-android maps yt-dlp's JSON with Jackson reflection.
-keep class com.yausername.** { *; }
-keepclassmembers class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.compress.**
-dontwarn java.beans.**
-dontwarn org.w3c.dom.bootstrap.**

# Our persisted models.
-keep class dev.prism.android.data.** { *; }

# The torrent engine is found by its class and method names.
-keep class dev.prism.android.torrent.TorrentNative { *; }
