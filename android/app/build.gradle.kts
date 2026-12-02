import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// FCM 推送：google-services.json 不进仓库（.gitignore），没有它时不应用插件，
// app 照常编译安装，PushSetup 运行时检测到 Firebase 未初始化会自动跳过，推送继续走 ntfy
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// 正式签名：密钥和密码不进仓库，放在本机 ~/Documents/FlightDesk 签名/keystore.properties
// （或用环境变量 FLIGHTDESK_SIGNING 指向别的位置）。找不到时 release 回退到调试签名，照样能编译。
val releaseSigning = Properties().apply {
    val f = file(System.getenv("FLIGHTDESK_SIGNING")
        ?: "${System.getProperty("user.home")}/Documents/FlightDesk 签名/keystore.properties")
    if (f.exists()) f.reader(Charsets.UTF_8).use { load(it) }   // 路径里有中文，按 UTF-8 读
}
if (releaseSigning.isEmpty) logger.warn("FlightDesk：没找到正式签名，release 用调试签名（这样打的包不能覆盖安装正式版）")

android {
    namespace = "app.flightdesk"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.flightdesk"
        minSdk = 29
        targetSdk = 35
        versionCode = 11
        versionName = "2.3.4"
    }

    signingConfigs {
        if (!releaseSigning.isEmpty) create("release") {
            storeFile = file(releaseSigning.getProperty("storeFile"))
            storePassword = releaseSigning.getProperty("storePassword")
            keyAlias = releaseSigning.getProperty("keyAlias")
            keyPassword = releaseSigning.getProperty("keyPassword")
            storeType = "pkcs12"
        }
    }

    buildTypes {
        release {
            // 开启 R8 压缩：没压缩时 49MB（主要是没用到的图标库），压缩后小得多、启动更快
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5") // Firebase 会带进旧版 Fragment，通知权限申请需要 ≥1.3
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.caverock:androidsvg-aar:1.4") // 航司 / 联盟标志（SVG）
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    // FCM 推送（push/ 目录）
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
