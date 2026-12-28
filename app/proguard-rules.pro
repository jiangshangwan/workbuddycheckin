# ===== 深度混淆（R8 full mode）=====
# 合并进单一短包名，压缩 dex 体积、抹掉原始包结构
-repackageclasses 'o'
# 允许放宽访问限定，混淆更彻底（不继承、不反射内部类的场景安全）
-allowaccessmodification
# 源文件名不保留原始名
-renamesourcefileattribute SourceFile

# ===== 保留项（只留运行时必须要的）=====
# 注解/泛型签名/内部类信息：Compose、Miuix、协程都要用
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# WorkManager 通过反射按类名实例化 Worker，必须保留
-keep class com.wbcheckin.app.work.** { *; }

# Room 生成实现类由 WorkManager 反射按 canonicalName 加载，保留包名与类名
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.impl.WorkDatabase { *; }
-keep class androidx.work.impl.WorkDatabasePathHelper { *; }
-keepnames class androidx.work.impl.WorkDatabase_Impl

# 安全存储走 Tink（反射 + 动态代理），保留其实现
-keep class com.google.crypto.tink.** { *; }
-keep class androidx.security.crypto.** { *; }
-dontwarn com.google.crypto.tink.**

# 清单里声明过的组件由 AGP 自动 keep，这里不再重复

# ===== 第三方告警抑制（不 keep，只消警）=====
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ===== 日志清理：正式包把 Log.d/v/i 连实参整段删掉 =====
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
