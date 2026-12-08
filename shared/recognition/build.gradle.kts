import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

/** 是否构建鸿蒙产物，ohosArm64 目标由根构建脚本统一声明。 */
val ohosBuild = providers.gradleProperty("winLottery.ohos").orNull == "true"

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    android {
        namespace = "roc.win.lottery.recognition"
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
        withHostTest {}
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    jvm()
    iosArm64()
    iosSimulatorArm64()
    if (ohosBuild) {
        targets.named("ohosArm64", KotlinNativeTarget::class.java) {
            compilations.getByName("main").cinterops.create("onnxruntime") {
                // ONNX Runtime 1.23.2 C API；运行时库来自 harmonyApp 依赖的 OHPM 包 @ohos/onnxruntime。
                definitionFile.set(file("src/ohosMain/cinterop/onnxruntime.def"))
                includeDirs(file("src/ohosMain/cinterop/onnxruntime"))
            }
        }
    }

    sourceSets {
        androidMain {
            resources.srcDir("src/commonMain/resources")
            dependencies {
                implementation(libs.androidx.activity)
                implementation(libs.androidx.camera.camera2)
                implementation(libs.androidx.camera.core)
                implementation(libs.androidx.camera.lifecycle)
                implementation(libs.androidx.camera.view)
                implementation(libs.androidx.exifinterface)
                implementation(libs.onnxruntime.android)
            }
        }
        commonMain.dependencies {
            implementation(project(":shared:domain"))
            implementation(libs.kotlinx.coroutinesCore)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutinesTest)
        }
        named("androidDeviceTest") {
            dependencies {
                implementation(libs.androidx.testExt.junit)
                implementation(libs.androidx.test.runner)
            }
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.coroutinesSwing)
            implementation(libs.kotlinx.serializationJson)
            implementation(libs.onnxruntime)
        }
        jvmTest {
            resources.srcDir("src/commonMain/resources")
        }
        if (ohosBuild) {
            // 默认层级模板稍后才建立 ohosMain，这里按名称取用，与官方 iosMain 访问器的做法相同。
            maybeCreate("ohosMain").dependencies {
                implementation(libs.okio)
            }
        }
    }
}

// 官方 ONNX Runtime 二进制默认开启遥测，必须在原生库初始化前通过进程环境关闭。
tasks.withType<Test>().configureEach {
    environment("ORT_DISABLE_TELEMETRY", "1")
    // 真实子进程测试需要复用 Gradle 已解析的完整测试运行时，不把任何票图路径放进命令行。
    doFirst {
        systemProperty("winLottery.desktopOcrTestClasspath", classpath.asPath)
    }
}
