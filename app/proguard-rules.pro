# ProGuard / R8 rules for :app (Granit)

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ru.granit.diary.**$$serializer { *; }
-keepclassmembers class ru.granit.diary.** {
    *** Companion;
}
-keepclasseswithmembers class ru.granit.diary.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Navigation 3 @Serializable route keys
-keep @kotlinx.serialization.Serializable class ru.granit.diary.navigation.** { *; }

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Ktor / OkHttp / Coroutines
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Tink Crypto
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}

# Koin (использует прямые фабрики без рефлексии)
-dontwarn org.koin.**

# Glance / WorkManager / Receivers / TileService
-keep public class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver
-keep public class * extends androidx.work.CoroutineWorker
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.service.quicksettings.TileService

# Android 16+ reflective promoted notification call
-keepclassmembers class androidx.core.app.NotificationCompat$Builder {
    public *** setRequestPromotedOngoing(boolean);
}

# Keep stack traces readable
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
