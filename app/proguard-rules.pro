-dontobfuscate
-keep class uk.jj.oneemulator.emu.Native { *; }
# Called from the native side, which the shrinker can't see.
-keep class uk.jj.oneemulator.emu.Vfs { *; }
-keep class uk.jj.oneemulator.library.Chd { *; }
-keep interface uk.jj.oneemulator.library.Bytes { *; }
-keepclassmembers class * implements uk.jj.oneemulator.library.Bytes { byte[] read(long, int); }
-keepclassmembers class * { @kotlinx.serialization.Serializable *; }
-dontwarn org.slf4j.**
# SMB network folders: the library looks up some classes by name and has optional extras.
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keep class org.bouncycastle.crypto.** { *; }
-dontwarn com.hierynomus.**
-dontwarn net.engio.mbassy.**
-dontwarn org.bouncycastle.**
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
-dontwarn javax.security.auth.**

# .7z archives
-keep class org.apache.commons.compress.archivers.sevenz.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
