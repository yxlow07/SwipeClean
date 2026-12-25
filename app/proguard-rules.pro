# MediaPipe calls into Java from native code and uses protobuf reflection.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**

# MediaPipe logs through Flogger, which finds its caller by class name at run time.
-keep class com.google.common.flogger.** { *; }

# OpenCV is called from native code by these names.
-keep class org.opencv.** { *; }

# ONNX Runtime and ML Kit are reached from native code.
-keep class ai.onnxruntime.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_common.** { *; }
