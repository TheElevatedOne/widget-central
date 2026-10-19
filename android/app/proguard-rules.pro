# WorkManager's Room database is created by reflection (WorkDatabase_Impl.<init>); R8's full mode in
# AGP 9 removes the constructor without this rule.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
