# Room and AndroidX ship their own consumer rules; nothing extra is needed.
# Strip debug logging from release builds.
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
}
