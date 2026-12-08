package roc.win.lottery

import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import roc.win.lottery.app.AppBuildInfo
import roc.win.lottery.app.AppContainer
import roc.win.lottery.app.AppDistribution
import roc.win.lottery.app.OhosSuperLottoPdfTextExtractor
import roc.win.lottery.app.OhosTicketRecordFileExchange
import roc.win.lottery.app.SkiaTicketImageCodec
import roc.win.lottery.app.cacheSubdirectory
import roc.win.lottery.data.GitHubAppReleaseRepository
import roc.win.lottery.data.HttpAiAnalysisProvider
import roc.win.lottery.data.OfficialDrawRepository
import roc.win.lottery.domain.LotteryPrizeCalculator
import roc.win.lottery.domain.TicketValidator
import roc.win.lottery.persistence.createOhosAiConnectionStore
import roc.win.lottery.persistence.createOhosAppUpdateStore
import roc.win.lottery.persistence.createOhosAppearanceStore
import roc.win.lottery.persistence.createOhosLocalStorage
import roc.win.lottery.recognition.ConservativeTicketParser
import roc.win.lottery.recognition.ImageDimensionQualityAnalyzer
import roc.win.lottery.recognition.ImageQualityAnalyzerChain
import roc.win.lottery.recognition.OhosAppPaths
import roc.win.lottery.recognition.OhosImageAcquirer
import roc.win.lottery.recognition.OhosLuminanceImageDecoder
import roc.win.lottery.recognition.OhosNdkImageCodec
import roc.win.lottery.recognition.OhosPpOcrTicketRecognizer
import roc.win.lottery.recognition.OhosUnavailableImageAcquirer
import roc.win.lottery.recognition.OhosUnavailableTicketRecognizer
import roc.win.lottery.recognition.PixelImageQualityAnalyzer
import roc.win.lottery.recognition.launchOhosOcrAcceptanceIfRequested
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform as NativePlatform

/** 鸿蒙平台能力。 */
class OhosPlatform : Platform {
    override val name: String = "HarmonyOS"

    /** 通过系统相机拍照，不需要相机权限。 */
    override val supportsCamera: Boolean = true
}

/** 返回鸿蒙平台能力。 */
actual fun getPlatform(): Platform = OhosPlatform()

/**
 * 创建鸿蒙应用容器：系统相机拍照、系统选图、本地 PP-OCR、官网开奖查询与大乐透公告核对、本机数据库、
 * 票据导出导入、走势、AI 分析与更新检查。
 *
 * @param filesDirectory 应用私有文件目录，保存外观和 AI 连接配置。
 * @param cacheDirectory 应用缓存目录，保存流程中的临时票图。
 * @param databaseDirectory 应用数据库目录，保存票据和开奖缓存。
 * @param resourceManager ArkTS 资源管理器的原生句柄；为空时无法读取识别模型，拍照与识别保持不可用。
 * @param versionName 当前安装包的版本名；为空时不检查更新。
 * @return 鸿蒙版应用依赖容器。
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
fun createOhosAppContainer(
    filesDirectory: String,
    cacheDirectory: String,
    databaseDirectory: String,
    resourceManager: COpaquePointer?,
    versionName: String?,
): AppContainer {
    // 系统文件选择器与 PDF Kit 都经应用缓存目录中的临时文件中转，用完即删。
    val transferDirectory = cacheSubdirectory(cacheDirectory, TRANSFER_DIRECTORY_NAME)
    // 上次运行中途被杀时可能留下含票据内容的中转文件，启动时先清空。
    runCatching { FileSystem.SYSTEM.deleteRecursively(transferDirectory, mustExist = false) }
    val officialDrawRepository =
        OfficialDrawRepository(
            superLottoPdfTextExtractor = OhosSuperLottoPdfTextExtractor(OhosPlatformBridge, transferDirectory),
        )
    val buildInfo = versionName?.let { AppBuildInfo(version = it, distribution = AppDistribution.HARMONYOS) }
    val localStorage = createOhosLocalStorage(databaseDirectory)
    val appPaths = OhosAppPaths(cacheDirectory)
    val recognitionAvailable = resourceManager != null
    // 票图解码与重新编码优先走与 Android 相同的 Skia 实现，HEIF 等 Skia 不支持的格式退回系统 NDK。
    val imageCodec = SkiaTicketImageCodec(fallback = OhosNdkImageCodec)
    val container =
        AppContainer(
            platform = OhosPlatform(),
            imageAcquirer =
                if (recognitionAvailable) {
                    OhosImageAcquirer(OhosPlatformBridge, appPaths, imageCodec)
                } else {
                    OhosUnavailableImageAcquirer()
                },
            imageQualityAnalyzer =
                ImageQualityAnalyzerChain(
                    listOf(
                        ImageDimensionQualityAnalyzer(),
                        PixelImageQualityAnalyzer(OhosLuminanceImageDecoder(imageCodec)),
                    ),
                ),
            ticketRecognizer =
                resourceManager?.let { manager -> OhosPpOcrTicketRecognizer(manager, imageCodec) }
                    ?: OhosUnavailableTicketRecognizer(),
            ticketParser = ConservativeTicketParser(),
            drawRepository = officialDrawRepository,
            historicalDrawRepository = officialDrawRepository,
            aiAnalysisProvider = HttpAiAnalysisProvider(),
            aiConnectionStore = createOhosAiConnectionStore(filesDirectory),
            appearanceStore = createOhosAppearanceStore(filesDirectory),
            prizeCalculator = LotteryPrizeCalculator(),
            appPaths = appPaths,
            ticketValidator = TicketValidator(),
            isDemo = true,
            usesRealImageAcquisition = recognitionAvailable,
            usesRealRecognition = recognitionAvailable,
            usesRealDrawData = true,
            ticketRecordStore = localStorage.ticketRecordStore,
            historicalDrawStore = localStorage.historicalDrawStore,
            drawResultStore = localStorage.drawResultStore,
            aiAnalysisRecordStore = localStorage.aiAnalysisRecordStore,
            ticketRecordFileExchange = OhosTicketRecordFileExchange(OhosPlatformBridge, transferDirectory),
            appBuildInfo = buildInfo,
            appReleaseRepository = buildInfo?.let { GitHubAppReleaseRepository() },
            appUpdateStore = createOhosAppUpdateStore(filesDirectory),
        )
    // Debug 包在缓存目录里放有样本时，按生产流水线跑真实票图验收（见 OhosOcrAcceptance）。
    if (recognitionAvailable) {
        launchOhosOcrAcceptanceIfRequested(
            cacheDirectory = cacheDirectory,
            imageQualityAnalyzer = container.imageQualityAnalyzer,
            ticketRecognizer = container.ticketRecognizer,
            ticketParser = container.ticketParser,
            isDebugBinary = NativePlatform.isDebugBinary,
            codec = imageCodec,
        )
    }
    return container
}

/** 系统文件选择器与 PDF Kit 中转临时文件的缓存子目录。 */
private const val TRANSFER_DIRECTORY_NAME = "PlatformTransfer"
