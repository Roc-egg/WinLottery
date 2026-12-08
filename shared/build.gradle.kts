import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

/** 是否构建鸿蒙产物，ohosArm64 目标由根构建脚本统一声明。 */
val ohosBuild = providers.gradleProperty("winLottery.ohos").orNull == "true"

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
            binaryOption("bundleId", "roc.win.lottery.shared")
        }
    }

    if (ohosBuild) {
        // 社区版 components-resources 没有 JVM 构件，鸿蒙构建不声明桌面目标；桌面产物只由默认构建生成。
        targets.named("ohosArm64", KotlinNativeTarget::class.java) {
            binaries.sharedLib {
                // harmonyApp 的 CMake 与 NAPI 胶水按 libkn.so 和 libkn_api.h 链接。
                baseName = "kn"
                // 导出 Compose 的 ArkUI 桥接符号，供 NAPI 胶水注册 androidx_compose_ui_arkui_init。
                export(libs.compose.export)
            }
        }
    } else {
        jvm()
    }

    android {
        namespace = "roc.win.lottery.shared"
        compileSdk =
            libs.versions.android.compileSdk
                .get()
                .toInt()
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.activity)
            implementation(libs.compose.uiToolingPreview)
        }
        commonMain.dependencies {
            implementation(project(":shared:data"))
            implementation(project(":shared:domain"))
            implementation(project(":shared:persistence"))
            implementation(project(":shared:recognition"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.uiBackhandler)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.kotlinx.coroutinesCore)
            implementation(libs.kotlinx.datetime)
            implementation(libs.okio)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutinesTest)
        }
        if (!ohosBuild) {
            jvmTest.dependencies {
                // 离屏界面回归需要宿主平台的 Skia 运行库，不进入移动端产物。
                implementation(compose.desktop.currentOs)
            }
        } else {
            // 默认层级模板稍后才建立 ohosMain，这里按名称取用，与官方 iosMain 访问器的做法相同。
            maybeCreate("ohosMain").dependencies {
                api(libs.compose.export)
                // 与 ArkTS 平台桥交换的参数和结果用 JSON 编码。
                implementation(libs.kotlinx.serializationJson)
            }
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}

if (ohosBuild) {
    // 把鸿蒙动态库、导出头文件、Compose 资源和识别模型复制到 DevEco 工程 harmonyApp，之后由 hvigor 打包 HAP。
    // 识别模型与字典目录与 PpOcrCore.kt 的 PP_OCR_RESOURCE_ROOT 一致。
    val ppOcrResources =
        rootProject.layout.projectDirectory
            .dir("shared/recognition/src/commonMain/resources")
            .dir("roc/win/lottery/recognition/models/ppocr")
    listOf("Debug", "Release").forEach { buildType ->
        tasks.register<Copy>("publish${buildType}BinariesToHarmonyApp") {
            group = "harmony"
            description = "把 ${buildType.lowercase()} 版 libkn.so、libkn_api.h、Compose 资源和识别模型复制到 harmonyApp。"
            dependsOn("link${buildType}SharedOhosArm64")
            val binaryDirectory = layout.buildDirectory.dir("bin/ohosArm64/${buildType.lowercase()}Shared")
            into(rootProject.layout.projectDirectory.dir("harmonyApp/entry"))
            from(binaryDirectory) {
                include("libkn.so")
                into("libs/arm64-v8a")
            }
            from(binaryDirectory) {
                include("libkn_api.h")
                into("src/main/cpp/include/arm64-v8a")
            }
            // 鸿蒙上 Compose 资源从 rawfile/composeResources/<资源包名> 读取，包名与生成的 Res 类一致。
            from("src/commonMain/composeResources") {
                into("src/main/resources/rawfile/composeResources/winlottery.shared.generated.resources")
            }
            // 识别模型与字典随 HAP 打包，运行时先核对与其他平台相同的资源锁再使用。
            from(ppOcrResources) {
                into("src/main/resources/rawfile/ppocr")
            }
        }
    }
}
