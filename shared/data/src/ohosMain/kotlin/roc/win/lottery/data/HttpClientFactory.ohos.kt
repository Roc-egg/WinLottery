package roc.win.lottery.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl

/** 使用社区版 Curl 引擎（内置 libcurl 与 OpenSSL）创建统一配置的客户端。 */
actual fun createPlatformHttpClient(): HttpClient =
    HttpClient(Curl) {
        configureLotteryHttpClient()
        engine { caPath = OHOS_SYSTEM_CA_DIRECTORY }
    }

/** 使用社区版 Curl 引擎创建禁止重定向和重试的 AI 客户端。 */
internal actual fun createPlatformAiHttpClient(): HttpClient =
    HttpClient(Curl) {
        configureAiHttpClient()
        engine { caPath = OHOS_SYSTEM_CA_DIRECTORY }
    }

/**
 * 鸿蒙系统预置 CA 证书目录。
 *
 * 引擎内置的 OpenSSL 默认证书路径在鸿蒙上不存在，不指定时所有 HTTPS 请求都会因无法验证证书而失败；
 * 证书校验始终开启。
 */
private const val OHOS_SYSTEM_CA_DIRECTORY = "/etc/security/certificates"
