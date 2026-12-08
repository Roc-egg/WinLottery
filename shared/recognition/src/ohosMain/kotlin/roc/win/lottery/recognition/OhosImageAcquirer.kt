package roc.win.lottery.recognition

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 由 ArkTS 执行的系统操作。
 *
 * 请求在 ArkTS 主线程上调用系统能力，结果以简单文本回传：`success`（或带结果的 `success:<内容>`）、
 * `cancelled` 或 `failure:<说明>`。
 */
fun interface OhosPlatformRequester {
    /**
     * 发起一次系统操作并等待结果。
     *
     * @param action 操作名，见 [OhosPlatformActions]。
     * @param argument 操作参数，这里是 ArkTS 应写入的沙箱文件路径。
     * @return ArkTS 回传的结果文本。
     */
    suspend fun request(
        action: String,
        argument: String,
    ): String
}

/** ArkTS 侧已实现的系统操作名。 */
object OhosPlatformActions {
    /** 用系统图片选择器选一张图，复制到参数指定的文件。 */
    const val PICK_IMAGE = "pickImage"

    /** 用系统相机拍一张照片，保存到参数指定的文件。 */
    const val TAKE_PHOTO = "takePhoto"

    /** 用系统文件选择器选一个逻辑票据包，复制到参数 JSON 指定的文件，结果带回所选文件名。 */
    const val IMPORT_TICKET_RECORDS = "importTicketRecords"

    /** 用系统保存选择器选择位置，把参数 JSON 指定的文件写过去。 */
    const val EXPORT_TICKET_RECORDS = "exportTicketRecords"

    /** 用系统 PDF 能力读取参数指定文件的文本层和结构信息，结果为 JSON。 */
    const val EXTRACT_PDF_TEXT = "extractPdfText"

    /** 用系统默认浏览器打开参数指定的 https 地址。 */
    const val OPEN_URL = "openUrl"
}

/**
 * 通过系统图片选择器或系统相机取得票图，并生成去除元数据的私有 JPEG 副本。
 *
 * 系统选图器和相机都不需要应用申请权限；ArkTS 只负责把所选内容写入沙箱，
 * 转正、缩放与重新编码在 Kotlin 侧完成，规则与 Android 一致（最长边按 2 的幂缩到不超过 2048、JPEG 质量 95）。
 *
 * @property requester 调用 ArkTS 系统能力的通道。
 * @property appPaths 临时票图目录。
 * @property codec 票图解码与重新编码实现。
 */
class OhosImageAcquirer(
    private val requester: OhosPlatformRequester,
    private val appPaths: OhosAppPaths,
    private val codec: OhosTicketImageCodec,
) : ImageAcquirer {
    override val supportsCamera: Boolean = true

    /** 同一时间只允许一次系统选图或拍照。 */
    private val inFlight = Mutex()

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun acquire(source: ImageAcquisitionSource): ImageAcquisitionResult {
        if (!inFlight.tryLock()) return ImageAcquisitionResult.Failure("已有图片选择操作正在进行")
        val directory = appPaths.temporaryImageDirectory.toPath()
        val id = Uuid.random().toHexString()
        val incoming = directory / "$INCOMING_PREFIX$id"
        val output = directory / "$id$JPEG_EXTENSION"
        return try {
            withContext(Dispatchers.IO) { FileSystem.SYSTEM.createDirectories(directory) }
            val action =
                when (source) {
                    ImageAcquisitionSource.CAMERA -> OhosPlatformActions.TAKE_PHOTO
                    ImageAcquisitionSource.SYSTEM_PICKER -> OhosPlatformActions.PICK_IMAGE
                }
            val response = requester.request(action, incoming.toString())
            when {
                response == RESULT_CANCELLED -> {
                    ImageAcquisitionResult.Cancelled
                }

                response.startsWith(RESULT_FAILURE_PREFIX) -> {
                    ImageAcquisitionResult.Failure(
                        response.removePrefix(RESULT_FAILURE_PREFIX).ifBlank { DEFAULT_FAILURE_MESSAGE },
                    )
                }

                response != RESULT_SUCCESS -> {
                    ImageAcquisitionResult.Failure(DEFAULT_FAILURE_MESSAGE)
                }

                else -> {
                    withContext(Dispatchers.IO) { importPrivateCopy(incoming.toString(), output.toString(), id) }
                }
            }
        } finally {
            withContext(Dispatchers.IO) { runCatching { FileSystem.SYSTEM.delete(incoming, mustExist = false) } }
            inFlight.unlock()
        }
    }

    /** 转正、缩小并重新编码为私有 JPEG；系统写入的原始文件随后由调用方删除。 */
    private fun importPrivateCopy(
        incomingPath: String,
        outputPath: String,
        id: String,
    ): ImageAcquisitionResult {
        val size =
            codec.normalizeToJpeg(
                sourcePath = incomingPath,
                destinationPath = outputPath,
                maximumSampledEdgePixels = MAX_IMAGE_EDGE_PIXELS,
                quality = JPEG_QUALITY,
            ) ?: return ImageAcquisitionResult.Failure("无法解码所选图片")
        return ImageAcquisitionResult.Success(
            ImageRef(
                id = id,
                localPath = outputPath,
                mimeType = JPEG_MIME_TYPE,
                widthPixels = size.first,
                heightPixels = size.second,
            ),
        )
    }

    /** 采集与重新编码参数。 */
    private companion object {
        /** 2 的幂采样后允许的最长边，与 Android、iOS 相同。 */
        const val MAX_IMAGE_EDGE_PIXELS = 2048

        /** 私有副本 JPEG 质量，与 Android 相同。 */
        const val JPEG_QUALITY = 95

        /** 私有副本 MIME 类型。 */
        const val JPEG_MIME_TYPE = "image/jpeg"

        /** 私有副本扩展名。 */
        const val JPEG_EXTENSION = ".jpg"

        /** 系统写入、尚未归一化的原始文件名前缀。 */
        const val INCOMING_PREFIX = "incoming-"

        /** ArkTS 成功结果。 */
        const val RESULT_SUCCESS = "success"

        /** 用户取消。 */
        const val RESULT_CANCELLED = "cancelled"

        /** 失败结果前缀，后接面向用户的说明。 */
        const val RESULT_FAILURE_PREFIX = "failure:"

        /** ArkTS 未给出说明时的失败文字。 */
        const val DEFAULT_FAILURE_MESSAGE = "无法读取所选图片"
    }
}
