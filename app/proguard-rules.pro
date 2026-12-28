# Shrink and optimise, but keep real names: saved preferences, Samsung's SDK and crash reports rely on them.
-dontobfuscate
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Samsung Health's SDK reads its own models through Gson and binder stubs.
-keep class com.samsung.android.sdk.health.data.** { *; }
-dontwarn com.samsung.android.**

# Gson needs the generic type of anonymous TypeTokens.
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Room, WorkManager, Glance and Compose ship their own rules.
