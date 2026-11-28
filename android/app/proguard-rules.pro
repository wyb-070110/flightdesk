# FlightDesk release 压缩规则

# kotlinx.serialization：保留生成的序列化器（库自带规则之外再保险一层）
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep,includedescriptorclasses class app.flightdesk.**$$serializer { *; }
-keepclassmembers class app.flightdesk.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class app.flightdesk.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# AndroidSVG 用反射解析 SVG 元素
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**

# osmdroid 地图
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**

# OkHttp 可选依赖
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
