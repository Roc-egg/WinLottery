@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package roc.win.lottery

import androidx.compose.ui.window.ComposeArkUIViewController
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.initMainHandler
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_env
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_value
import kotlin.experimental.ExperimentalNativeApi

/**
 * 供 harmonyApp 的 NAPI 胶水调用、创建承载共享 Compose 界面的 ArkUI 控制器。
 *
 * 目录都由 ArkTS 从应用上下文读取后传入，不在 Kotlin 中写死沙箱路径。
 *
 * @param env 当前 ArkTS 线程的 NAPI 环境。
 * @param filesDirectory 应用私有文件目录。
 * @param cacheDirectory 应用缓存目录。
 * @param databaseDirectory 应用数据库目录。
 * @param resourceManager ArkTS 资源管理器的原生句柄，用于读取随包的识别模型；为空时不启用本地识别。
 * @return 交给 `@cpf-kmp-cmp/compose` 的 `Compose` 组件渲染的控制器。
 */
@CName("MainArkUIViewController")
@Suppress("FunctionName")
fun MainArkUIViewController(
    env: napi_env,
    filesDirectory: String,
    cacheDirectory: String,
    databaseDirectory: String,
    resourceManager: COpaquePointer?,
): napi_value {
    initMainHandler(env)
    val container = createOhosAppContainer(filesDirectory, cacheDirectory, databaseDirectory, resourceManager)
    return ComposeArkUIViewController(env) { App(container) }
}
