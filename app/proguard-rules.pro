# ONNX Runtime uses JNI and native bindings. Keep the Java API names and members
# stable so JNI lookups are not broken by R8 obfuscation/removal.
-keep class ai.onnxruntime.** { *; }

# WorkManager creates Workers reflectively from the class name persisted in WorkSpec.
# Keep only the concrete Workers and their required (Context, WorkerParameters) constructors.
-keep class com.neurofotorf.image.PhotoEnhancementWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.neurofotorf.model.ModelDownloadWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# No Gson or kotlinx.serialization dependency is declared in app/build.gradle.kts.
# Add serializer-specific rules only if one of those libraries is introduced and used.
