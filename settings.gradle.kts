import java.io.StringReader
import java.util.Properties

rootProject.name = "WinLottery"

pluginManagement {
    // 鸿蒙构建（-PwinLottery.ohos=true）改用 CPF-KMP-CMP 社区版 Kotlin 与 Compose 插件；默认构建不访问社区仓库。
    val ohosBuild = providers.gradleProperty("winLottery.ohos").orNull == "true"
    repositories {
        if (ohosBuild) {
            maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") {
                name = "CpfKmpCmp"
                // 社区仓库同时代理 Maven Central，只从这里取带社区后缀（如 -0.1.0、-0.1.0-03）的版本，其余仍走官方仓库。
                content { includeVersionByRegex(".*", ".*", ".+-\\d+\\.\\d+\\.\\d+(-\\d+)?") }
            }
        }
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

/** 是否构建鸿蒙产物；开启后版本目录换用社区版本，只包含共享模块。 */
val ohosBuild = providers.gradleProperty("winLottery.ohos").orNull == "true"

dependencyResolutionManagement {
    repositories {
        if (ohosBuild) {
            maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") {
                name = "CpfKmpCmp"
                content { includeVersionByRegex(".*", ".*", ".+-\\d+\\.\\d+\\.\\d+(-\\d+)?") }
            }
        }
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
    if (ohosBuild) {
        versionCatalogs {
            // 默认的 gradle/libs.versions.toml 仍会导入，这里只覆盖其中带鸿蒙构件的社区版本。
            create("libs") {
                val overrides =
                    Properties().apply {
                        val file = layout.rootDirectory.file("gradle/ohos-versions.properties")
                        load(StringReader(providers.fileContents(file).asText.get()))
                    }
                overrides.forEach { (alias, version) -> version(alias.toString(), version.toString()) }
            }
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

include(":shared")
include(":shared:data")
include(":shared:domain")
include(":shared:persistence")
include(":shared:recognition")
if (!ohosBuild) {
    // 鸿蒙宿主是 harmonyApp（DevEco 工程），不需要 Android 与桌面应用模块。
    include(":androidApp")
    include(":desktopApp")
}
