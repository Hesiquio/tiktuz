# Keep Media3 and OkHttp classes intact
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class androidx.media3.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>(...);
}
