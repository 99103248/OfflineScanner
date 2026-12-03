# ============================================================
#  代码混淆与 R8 裁剪规则
# ============================================================

# 保留基础调试行号与泛型签名，便于崩溃栈排查
-keepattributes *Annotation*,InnerClasses,Signature,Exceptions,SourceFile,LineNumberTable,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,RuntimeVisibleTypeAnnotations

# ------------------------------------------------------------
# 应用自身代码：仅保留确实需要反射/序列化的模型，其余交给 R8 充分裁剪与混淆
# ------------------------------------------------------------
-keep class com.scanner.offline.domain.model.** { *; }

# Hilt 注入的 ViewModel 允许混淆与压缩未用方法，仅保留构造入口
-keep,allowobfuscation,allowshrinking @dagger.hilt.android.lifecycle.HiltViewModel class * {
    @javax.inject.Inject <init>(...);
}

# ------------------------------------------------------------
# Room（AAR 已附带 consumer rules，保留最小兜底）
# ------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**

# ------------------------------------------------------------
# MLKit & Play Services
# 官方 AAR 已自带精准的 consumer proguard rules（含 JNI 与 ComponentRegistrar），
# 不再写全局 -keep，允许 R8 裁剪未用到的 Play Services / 传递依赖类。
# ------------------------------------------------------------
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# ------------------------------------------------------------
# OpenCV：仅保留实际使用到的 core / imgproc / Utils / Loader 与 native 方法，
# 允许 R8 裁掉未使用的 dnn / calib3d / video / stitching / objdetect 等 Java 包装类。
# ------------------------------------------------------------
-keep class org.opencv.android.OpenCVLoader { *; }
-keep class org.opencv.android.Utils { *; }
-keep class org.opencv.core.** { *; }
-keep class org.opencv.imgproc.Imgproc { *; }
-keepclasseswithmembernames,includedescriptorclasses class org.opencv.** {
    native <methods>;
}
-dontwarn org.opencv.**

# ------------------------------------------------------------
# RapidOCR + ONNX Runtime（含 JNI 回调与反射配置，完整保留）
# ------------------------------------------------------------
-keep class io.github.hzkitty.** { *; }
-keep class ai.onnxruntime.** { *; }
-keepclassmembers class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# ------------------------------------------------------------
# Coil / Kotlin Coroutines
# ------------------------------------------------------------
-dontwarn coil.**
-dontwarn kotlinx.coroutines.**
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-keepclassmembernames class kotlinx.coroutines.** { volatile <fields>; }

# ------------------------------------------------------------
# Java desugar 残留
# ------------------------------------------------------------
-dontwarn java.awt.**
-dontwarn javax.xml.**
-dontwarn java.beans.**
