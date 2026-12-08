package roc.win.lottery.recognition

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import kotlin.concurrent.AtomicInt

/** 鸿蒙 Debug 真实票图验收使用的后台作用域。 */
private val ohosOcrAcceptanceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** 防止同一进程重复启动验收。 */
private val ohosOcrAcceptanceStarted = AtomicInt(0)

/**
 * 只在鸿蒙 Debug 应用的缓存目录里放有样本时，按生产流水线逐张验收并写出匿名报告。
 *
 * 样本由开发者用 `hdc file send -b <包名>` 推送到 `cache/WinLotteryOcrAcceptance/`；
 * 每张图先按生产导图参数转正、缩放并重新编码，再经质量检查、PP-OCR 与保守解析。
 * 报告逐行写入 `cache/WinLotteryOcrAcceptance-report.txt`，只含结构计数与耗时，不含票面内容；
 * 跑完后删除样本目录。Release 二进制不启用。
 *
 * @param cacheDirectory 应用缓存目录。
 * @param imageQualityAnalyzer 应用生产装配的质量检查链。
 * @param ticketRecognizer 应用生产装配的识别器。
 * @param ticketParser 应用生产装配的保守解析器。
 * @param isDebugBinary 当前 Kotlin/Native 二进制是否为 Debug 构建。
 * @param codec 与生产导图相同的票图编解码实现。
 */
fun launchOhosOcrAcceptanceIfRequested(
    cacheDirectory: String,
    imageQualityAnalyzer: ImageQualityAnalyzer,
    ticketRecognizer: TicketRecognizer,
    ticketParser: TicketParser,
    isDebugBinary: Boolean,
    codec: OhosTicketImageCodec,
) {
    if (!isDebugBinary) return
    val cache = cacheDirectory.toPath()
    val sampleDirectory = cache / SAMPLE_DIRECTORY_NAME
    if (!FileSystem.SYSTEM.exists(sampleDirectory)) return
    if (!ohosOcrAcceptanceStarted.compareAndSet(0, 1)) return
    val reportFile = cache / REPORT_FILE_NAME
    ohosOcrAcceptanceScope.launch {
        FileSystem.SYSTEM.delete(reportFile, mustExist = false)
        appendLine(reportFile, OCR_ACCEPTANCE_START_MARKER)
        try {
            val sampleNames = supportedSampleNames(sampleDirectory)
            val reports =
                sampleNames.mapIndexed { index, name ->
                    val sampleNumber = index + 1
                    val normalized = cache / "$NORMALIZED_PREFIX$sampleNumber$JPEG_EXTENSION"
                    try {
                        val size =
                            checkNotNull(
                                codec.normalizeToJpeg(
                                    sourcePath = (sampleDirectory / name).toString(),
                                    destinationPath = normalized.toString(),
                                    maximumSampledEdgePixels = MAXIMUM_IMAGE_EDGE_PIXELS,
                                    quality = JPEG_QUALITY,
                                ),
                            ) { "鸿蒙第 $sampleNumber 张验收图无法解码" }
                        val imageRef =
                            ImageRef(
                                id = "$ANONYMOUS_IMAGE_ID_PREFIX$sampleNumber",
                                localPath = normalized.toString(),
                                mimeType = JPEG_MIME_TYPE,
                                widthPixels = size.first,
                                heightPixels = size.second,
                            )
                        analyzeOcrAcceptanceSample(
                            imageRef = imageRef,
                            imageQualityAnalyzer = imageQualityAnalyzer,
                            ticketRecognizer = ticketRecognizer,
                            ticketParser = ticketParser,
                        ).also { report ->
                            appendLine(reportFile, report.toAnonymousLine(OHOS_PLATFORM_NAME, sampleNumber))
                        }
                    } finally {
                        FileSystem.SYSTEM.delete(normalized, mustExist = false)
                    }
                }
            appendLine(reportFile, OcrAcceptanceSummary(reports).toAnonymousLine(OHOS_PLATFORM_NAME))
        } catch (throwable: Throwable) {
            appendLine(
                reportFile,
                "$OCR_ACCEPTANCE_FAILURE_MARKER type=${throwable::class.simpleName ?: UNKNOWN_FAILURE_TYPE}",
            )
        } finally {
            FileSystem.SYSTEM.deleteRecursively(sampleDirectory, mustExist = false)
        }
    }
}

/** 返回按文件名排序的直属受支持图片。 */
private fun supportedSampleNames(directory: Path): List<String> =
    FileSystem.SYSTEM
        .list(directory)
        .map { path -> path.name }
        .filter { name -> name.substringAfterLast(EXTENSION_SEPARATOR, "").lowercase() in SUPPORTED_EXTENSIONS }
        .sorted()

/** 追加一行报告并立即落盘，进程中途退出也能保留已完成的部分。 */
private fun appendLine(
    file: Path,
    line: String,
) {
    FileSystem.SYSTEM
        .appendingSink(file)
        .buffer()
        .use { sink -> sink.writeUtf8(line).writeUtf8("\n") }
}

/** 缓存目录中的样本子目录。 */
private const val SAMPLE_DIRECTORY_NAME = "WinLotteryOcrAcceptance"

/** 缓存目录中的报告文件。 */
private const val REPORT_FILE_NAME = "WinLotteryOcrAcceptance-report.txt"

/** 归一化后临时副本的文件名前缀。 */
private const val NORMALIZED_PREFIX = "WinLotteryOcrAcceptance-normalized-"

/** 与生产导图相同的 2 的幂采样上限。 */
private const val MAXIMUM_IMAGE_EDGE_PIXELS = 2048

/** 与生产导图相同的 JPEG 质量。 */
private const val JPEG_QUALITY = 95

/** 匿名图片标识前缀。 */
private const val ANONYMOUS_IMAGE_ID_PREFIX = "ohos-ocr-acceptance-"

/** JPEG 文件扩展名。 */
private const val JPEG_EXTENSION = ".jpg"

/** JPEG MIME 类型。 */
private const val JPEG_MIME_TYPE = "image/jpeg"

/** 文件扩展名分隔符。 */
private const val EXTENSION_SEPARATOR = '.'

/** 鸿蒙平台匿名名称。 */
private const val OHOS_PLATFORM_NAME = "ohos-device-app"

/** 验收开始固定标记。 */
private const val OCR_ACCEPTANCE_START_MARKER = "WINLOTTERY_OCR_ACCEPTANCE_STARTED"

/** 验收失败固定标记。 */
private const val OCR_ACCEPTANCE_FAILURE_MARKER = "WINLOTTERY_OCR_ACCEPTANCE_FAILURE"

/** 无法取得异常类型时使用的分类。 */
private const val UNKNOWN_FAILURE_TYPE = "unknown"

/** 当前入口接受的本地图片扩展名。 */
private val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "heic", "heif")
