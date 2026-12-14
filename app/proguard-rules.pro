# App code is small and uses org.json (no reflection); keep it whole for safety.
-keep class com.codexironman.aiplus.** { *; }

# OkHttp optional platform deps
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn okhttp3.internal.platform.**
