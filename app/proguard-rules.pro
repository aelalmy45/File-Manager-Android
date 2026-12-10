-dontnote android.net.http.*
-dontnote org.apache.http.**
-keep class org.fossify.** { *; }
-dontwarn org.fossify.**

# zip4j (used by the archive readers) logs through slf4j, whose binder is optional here.
-dontwarn org.slf4j.**
-dontwarn org.apache.log4j.**

# Keep class names so a crash report from a user names real classes.
-keepnames class **
