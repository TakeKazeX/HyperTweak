# Framework entry, JNI exports and persisted hook identities.
-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
-keep class com.takekazex.hypertweak.hook.NativeRules { native <methods>; }
-keepnames class * extends com.takekazex.hypertweak.hook.base.BaseHooker
-keepclassmembers,allowoptimization class com.takekazex.hypertweak.MainActivity {
    public boolean isModuleActive();
}

# Production app_process entry; invoked after the existing user confirmations.
-keep,allowoptimization class com.takekazex.hypertweak.root.NotificationBannerBatch {
    public static void main(java.lang.String[]);
}

# Host class-name boundary (see HostClass): never inline it, or a literal meets the reflection call
# and R8 rewrites it to the module's renamed copy of kotlin/kotlinx/androidx.
-keep,allowobfuscation class com.takekazex.hypertweak.hook.base.HostClass {
    public static <methods>;
}
