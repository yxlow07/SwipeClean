# MediaPipe calls into Java from native code and uses protobuf reflection.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**

# MediaPipe logs through Flogger, which finds its caller by class name at run time.
-keep class com.google.common.flogger.** { *; }
