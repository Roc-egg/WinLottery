import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    // 避免各子项目在独立类加载器中重复加载插件。
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room3) apply false
    alias(libs.plugins.spotless)
}

/** 是否构建鸿蒙产物；开关与社区版本见 settings.gradle.kts 和 gradle/ohos-versions.properties。 */
val ohosBuild = providers.gradleProperty("winLottery.ohos").orNull == "true"

if (ohosBuild) {
    subprojects {
        plugins.withId("org.jetbrains.kotlin.multiplatform") {
            // 官方 Kotlin 插件没有 ohosArm64()，构建脚本要在两种插件下都能编译，所以反射调用社区插件的目标声明。
            val kotlin = extensions.getByType(KotlinMultiplatformExtension::class.java)
            kotlin.javaClass.getMethod("ohosArm64").invoke(kotlin)
        }
    }
}

spotless {
    kotlin {
        target(
            "androidApp/src/**/*.kt",
            "desktopApp/src/**/*.kt",
            "shared/src/**/*.kt",
            "shared/*/src/**/*.kt",
        )
        ktlint(libs.versions.ktlint.get())
    }
    kotlinGradle {
        target(
            "*.gradle.kts",
            "androidApp/*.gradle.kts",
            "desktopApp/*.gradle.kts",
            "shared/*.gradle.kts",
            "shared/*/*.gradle.kts",
        )
        ktlint(libs.versions.ktlint.get())
    }
}
