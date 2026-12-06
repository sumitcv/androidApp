# Gson models (only needed if you enable minification)
-keep class com.paperaqi.Data.** { *; }
-keep class com.paperaqi.Domain.** { *; }
-keepattributes Signature, *Annotation*
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
