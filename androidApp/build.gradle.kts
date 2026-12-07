import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    namespace = "roc.win.lottery"
    compileSdk =
        libs.versions.android.compileSdk
            .get()
            .toInt()

    defaultConfig {
        applicationId = "roc.win.lottery"
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.android.targetSdk
                .get()
                .toInt()
        versionCode = 16
        versionName = "1.3.11"
        // 默认仅打包 64 位 ARM 原生库，确保 APK 和 AAB 都不携带其他 ABI。
        ndk {
            abiFilters += "arm64-v8a"
        }
    }
    signingConfigs {
        // 调试版和发布版统一使用的仓库签名。
        create("gwz") {
            storeFile = rootProject.file("SignInfo/gwz.jks")
            storePassword = "gwz123456"
            keyAlias = "gwz-alias"
            keyPassword = "gwz123456"
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // 原生库在 APK 内压缩存放、安装时解压（ADR-040）：ONNX Runtime 约 30.6 MB 压缩后约 11.6 MB，
        // 安装包经 GitHub 下载，优先减小下载体积；代价是安装后多占一份解压出的原生库。
        jniLibs {
            useLegacyPackaging = true
        }
    }
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("gwz")
        }
        release {
            signingConfig = signingConfigs.getByName("gwz")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}
