@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package roc.win.lottery

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cstr
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.CompletableDeferred
import roc.win.lottery.recognition.OhosPlatformRequester
import kotlin.concurrent.AtomicLong
import kotlin.concurrent.AtomicReference
import kotlin.experimental.ExperimentalNativeApi

/** NAPI 胶水提供的投递函数：把请求编号、操作名和参数交给 ArkTS 主线程。 */
private typealias ArkTSRequestPoster = CPointer<CFunction<(Long, CPointer<ByteVar>?, CPointer<ByteVar>?) -> Unit>>

/**
 * Kotlin 请求 ArkTS 执行系统操作的通道。
 *
 * NAPI 胶水在 ArkTS 注册处理函数后调用 [WinLotteryInstallPlatformBridge] 交来投递函数；
 * ArkTS 完成后经胶水调用 [WinLotteryCompletePlatformRequest] 回传结果，唤醒对应的等待者。
 */
internal object OhosPlatformBridge : OhosPlatformRequester {
    /** 当前可用的投递函数；ArkTS 尚未注册时为空。 */
    private val poster = AtomicReference<ArkTSRequestPoster?>(null)

    /** 递增的请求编号。 */
    private val nextRequestId = AtomicLong(0)

    /** 等待回传的请求；整体替换以免并发修改。 */
    private val pending = AtomicReference<Map<Long, CompletableDeferred<String>>>(emptyMap())

    override suspend fun request(
        action: String,
        argument: String,
    ): String {
        val post = poster.value ?: return BRIDGE_UNAVAILABLE
        val requestId = nextRequestId.incrementAndGet()
        val result = CompletableDeferred<String>()
        update { requests -> requests + (requestId to result) }
        try {
            memScoped { post(requestId, action.cstr.getPointer(this), argument.cstr.getPointer(this)) }
            return result.await()
        } finally {
            update { requests -> requests - requestId }
        }
    }

    /** 安装或撤销投递函数。 */
    fun install(post: ArkTSRequestPoster?) {
        poster.value = post
    }

    /** 完成一次请求；请求已被取消时忽略。 */
    fun complete(
        requestId: Long,
        result: String,
    ) {
        pending.value[requestId]?.complete(result)
    }

    /** 以比较并交换方式更新等待表。 */
    private inline fun update(
        transform: (Map<Long, CompletableDeferred<String>>) -> Map<Long, CompletableDeferred<String>>,
    ) {
        while (true) {
            val current = pending.value
            if (pending.compareAndSet(current, transform(current))) return
        }
    }

    /** ArkTS 尚未注册处理函数时的结果。 */
    private const val BRIDGE_UNAVAILABLE = "failure:鸿蒙系统能力尚未就绪，请稍后重试"
}

/**
 * 由 NAPI 胶水在 ArkTS 注册处理函数后调用，交来投递请求的 C 函数。
 *
 * @param post `void (*)(int64_t requestId, const char* action, const char* argument)`，可在任意线程调用。
 */
@CName("WinLotteryInstallPlatformBridge")
@Suppress("FunctionName")
fun WinLotteryInstallPlatformBridge(post: COpaquePointer?) {
    OhosPlatformBridge.install(post?.reinterpret())
}

/**
 * 由 NAPI 胶水在 ArkTS 完成系统操作后调用。
 *
 * @param requestId 请求编号。
 * @param result `success`、`cancelled` 或 `failure:<说明>`。
 */
@CName("WinLotteryCompletePlatformRequest")
@Suppress("FunctionName")
fun WinLotteryCompletePlatformRequest(
    requestId: Long,
    result: String,
) {
    OhosPlatformBridge.complete(requestId, result)
}
