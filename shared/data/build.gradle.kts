import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/** 是否构建鸿蒙产物，ohosArm64 目标由根构建脚本统一声明。 */
val ohosBuild = providers.gradleProperty("winLottery.ohos").orNull == "true"

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    android {
        namespace = "roc.win.lottery.data"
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

    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared:domain"))
            implementation(libs.kotlinx.coroutinesCore)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serializationJson)
            implementation(libs.ktor.clientCore)
            implementation(libs.ktor.clientContentNegotiation)
            implementation(libs.ktor.serializationJson)
            implementation(libs.okio)
        }
        androidMain.dependencies {
            implementation(libs.ktor.clientOkhttp)
            implementation("com.tom-roush:pdfbox-android:${libs.versions.tom.roush.pdfbox.get()}") {
                exclude(group = "org.bouncycastle")
            }
        }
        named("androidDeviceTest") {
            dependencies {
                implementation(libs.androidx.testExt.junit)
                implementation(libs.androidx.test.runner)
                implementation(libs.kotlinx.coroutinesCore)
            }
        }
        iosMain.dependencies {
            implementation(libs.ktor.clientDarwin)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.clientOkhttp)
            implementation(libs.pdfbox)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutinesTest)
            implementation(libs.ktor.clientMock)
        }
        if (ohosBuild) {
            // 默认层级模板稍后才建立 ohosMain，这里按名称取用，与官方 iosMain 访问器的做法相同。
            maybeCreate("ohosMain").dependencies {
                // 社区版 Curl 引擎静态链接 libcurl 与 OpenSSL；CIO 在 Kotlin/Native 上不支持 TLS。
                implementation(libs.ktor.clientCurl)
            }
        }
    }
}
