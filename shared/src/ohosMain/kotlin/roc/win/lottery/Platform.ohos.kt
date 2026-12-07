package roc.win.lottery

import roc.win.lottery.app.AppContainer
import roc.win.lottery.data.HttpAiAnalysisProvider
import roc.win.lottery.data.OfficialDrawRepository
import roc.win.lottery.domain.LotteryPrizeCalculator
import roc.win.lottery.domain.TicketValidator
import roc.win.lottery.persistence.createOhosAiConnectionStore
import roc.win.lottery.persistence.createOhosAppearanceStore
import roc.win.lottery.persistence.createOhosLocalStorage
import roc.win.lottery.recognition.ConservativeTicketParser
import roc.win.lottery.recognition.ImageDimensionQualityAnalyzer
import roc.win.lottery.recognition.OhosAppPaths
import roc.win.lottery.recognition.OhosUnavailableImageAcquirer
import roc.win.lottery.recognition.OhosUnavailableTicketRecognizer

/** 鸿蒙平台能力。 */
class OhosPlatform : Platform {
    override val name: String = "HarmonyOS"

    /** 尚未接入相机。 */
    override val supportsCamera: Boolean = false
}

/** 返回鸿蒙平台能力。 */
actual fun getPlatform(): Platform = OhosPlatform()

/**
 * 创建鸿蒙应用容器：官网开奖查询、本机数据库、手动录入、走势与 AI 分析可用，拍照、导入图片和本地识别尚未接入。
 *
 * 安装包不经 GitHub 发布，不检查更新；票据导出导入尚未接入系统文件选择器。
 *
 * @param filesDirectory 应用私有文件目录，保存外观和 AI 连接配置。
 * @param cacheDirectory 应用缓存目录，保存流程中的临时票图。
 * @param databaseDirectory 应用数据库目录，保存票据和开奖缓存。
 * @return 鸿蒙版应用依赖容器。
 */
fun createOhosAppContainer(
    filesDirectory: String,
    cacheDirectory: String,
    databaseDirectory: String,
): AppContainer {
    val officialDrawRepository = OfficialDrawRepository()
    val localStorage = createOhosLocalStorage(databaseDirectory)
    return AppContainer(
        platform = OhosPlatform(),
        imageAcquirer = OhosUnavailableImageAcquirer(),
        imageQualityAnalyzer = ImageDimensionQualityAnalyzer(),
        ticketRecognizer = OhosUnavailableTicketRecognizer(),
        ticketParser = ConservativeTicketParser(),
        drawRepository = officialDrawRepository,
        historicalDrawRepository = officialDrawRepository,
        aiAnalysisProvider = HttpAiAnalysisProvider(),
        aiConnectionStore = createOhosAiConnectionStore(filesDirectory),
        appearanceStore = createOhosAppearanceStore(filesDirectory),
        prizeCalculator = LotteryPrizeCalculator(),
        appPaths = OhosAppPaths(cacheDirectory),
        ticketValidator = TicketValidator(),
        isDemo = false,
        usesRealImageAcquisition = false,
        usesRealRecognition = false,
        usesRealDrawData = true,
        ticketRecordStore = localStorage.ticketRecordStore,
        historicalDrawStore = localStorage.historicalDrawStore,
        drawResultStore = localStorage.drawResultStore,
        aiAnalysisRecordStore = localStorage.aiAnalysisRecordStore,
    )
}
