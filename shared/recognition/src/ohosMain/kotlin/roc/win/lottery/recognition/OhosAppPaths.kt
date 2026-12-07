package roc.win.lottery.recognition

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/**
 * 管理鸿蒙应用沙箱缓存目录中的票图副本。
 *
 * @param cacheDirectory ArkTS 宿主传入的应用缓存目录。
 */
class OhosAppPaths(
    cacheDirectory: String,
) : AppPaths {
    /** 缓存目录内专用于当前分析流程的私有子目录。 */
    private val directory: Path = cacheDirectory.toPath().normalized() / TEMPORARY_DIRECTORY_NAME

    override val temporaryImageDirectory: String = directory.toString()

    init {
        prepareDirectory()
    }

    /** 清理缓存目录中的全部票图副本。 */
    override fun clearTemporaryImages() {
        prepareDirectory()
    }

    /** 只删除本实现临时目录直属的文件，拒绝处理目录外路径。 */
    override suspend fun deleteTemporaryImage(imageRef: ImageRef): Boolean =
        withContext(Dispatchers.IO) {
            val target = imageRef.localPath.toPath().normalized()
            if (target.parent != directory) return@withContext false
            runCatching { FileSystem.SYSTEM.delete(target, mustExist = false) }.isSuccess
        }

    /** 创建临时目录，并清理由上次异常退出遗留的票图。 */
    private fun prepareDirectory() {
        runCatching {
            FileSystem.SYSTEM.createDirectories(directory)
            FileSystem.SYSTEM.list(directory).forEach { child -> FileSystem.SYSTEM.deleteRecursively(child) }
        }
    }

    /** 鸿蒙临时路径常量。 */
    private companion object {
        /** 临时票图目录名称。 */
        const val TEMPORARY_DIRECTORY_NAME = "WinLotteryTicketImages"
    }
}
