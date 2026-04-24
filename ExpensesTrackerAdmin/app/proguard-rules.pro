# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in the SDK's proguard-android-optimize.txt file.

# Keep Room entities
-keep class com.expensetracker.admin.data.local.entity.** { *; }

# Keep Supabase models
-keep class io.supabase.** { *; }

# Keep Gson serialized classes
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }
