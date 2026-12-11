# Android stores this component name with the user's notification access grant.
-keep class com.notiradar.app.service.RadarNotificationListenerService {
    public <init>();
}

# WorkManager stores class names in its database and invokes these constructors reflectively.
-keep class com.notiradar.app.service.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Room resolves RadarDatabase_Impl using the database class name at runtime.
# Generated DAO, Entity and migration code is reached directly and can be optimized.
-keepnames class com.notiradar.app.data.RadarDatabase
-keep class com.notiradar.app.data.RadarDatabase_Impl {
    public <init>();
}

# The Kotlinx Serialization dependency supplies conditional keeps for @Serializable
# companions and generated serializers. Preserve the enclosing and annotation metadata.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,InnerClasses,EnclosingMethod

# OkHttp's bundled okhttp3.pro keeps its public-suffix resource lookup and suppresses
# warnings for optional TLS providers.
