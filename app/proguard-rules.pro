# SmartStore ProGuard / R8 rules (v9.6.0 — targeted keep rules, obfuscation enabled)
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# Room databases, DAOs, and entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class com.smartstore.app.** { *; }
-keep @androidx.room.Dao interface com.smartstore.app.** { *; }
-keep class com.smartstore.app.data.EntitiesKt { *; }
-keep class com.smartstore.app.data.UserRole { *; }
-keep class com.smartstore.app.data.Permission { *; }
-keep class com.smartstore.app.data.FinancialYearFile { *; }
-keep class com.smartstore.app.data.SplitMigrationState { *; }
-keep class com.smartstore.app.data.OperationJournal { *; }

# Keep @Keep annotated classes and members
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}

# Enum reflection support
-keepclassmembers enum com.smartstore.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# WorkManager workers invoked by reflection
-keep class com.smartstore.app.data.AutoBackupWorker { *; }
-keep class com.smartstore.app.data.DebtAlertWorker { *; }
-keep class com.smartstore.app.data.StockAlertWorker { *; }

# Test framework warnings
-dontwarn org.robolectric.**
