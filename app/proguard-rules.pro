# R8 / ProGuard rules for RJ Super Launcher
# Activity, Service, and BroadcastReceiver classes referenced in AndroidManifest.xml
# are kept automatically by AAPT2.

# Keep BuildConfig metadata constants used by /version and Settings overlay
-keep class app.mibox.launcher.BuildConfig { *; }

# Keep org.json classes cleanly without warnings
-dontwarn org.json.**

# Strip verbose/debug Android Log calls in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
