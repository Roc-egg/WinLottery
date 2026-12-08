package roc.win.lottery.app

import androidx.compose.ui.platform.UriHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import roc.win.lottery.recognition.OhosPlatformActions
import roc.win.lottery.recognition.OhosPlatformRequester

/**
 * 用系统默认浏览器打开链接，效果与 Android 一致。
 *
 * 社区 Compose 的默认实现发出不带浏览类别的隐式请求，系统会弹出包含音乐、办公等应用的“选择打开方式”；
 * 这里改由 ArkTS 以 `entity.system.browsable` 请求浏览器。只打开 https 地址。
 *
 * @property requester 调用 ArkTS 系统能力的通道。
 */
internal class OhosBrowserUriHandler(
    private val requester: OhosPlatformRequester,
) : UriHandler {
    /** 打开链接不阻塞界面，结果不需要回到界面。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun openUri(uri: String) {
        if (!uri.startsWith(HTTPS_PREFIX)) return
        scope.launch { runCatching { requester.request(OhosPlatformActions.OPEN_URL, uri) } }
    }

    /** 允许的地址前缀。 */
    private companion object {
        /** 只打开 https 地址。 */
        const val HTTPS_PREFIX = "https://"
    }
}
