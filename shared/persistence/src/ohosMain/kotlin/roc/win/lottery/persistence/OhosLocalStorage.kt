package roc.win.lottery.persistence

import androidx.room3.Room
import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * 在鸿蒙应用沙箱中创建票据、官方历史开奖、已开奖查询结果和 AI 分析结果共用的本机存储。
 *
 * 鸿蒙宿主不声明备份扩展，数据库不进入系统备份，与 iOS 排除 iCloud 备份一致。
 *
 * @param databaseDirectory ArkTS 宿主传入的应用私有目录，不存在时创建。
 * @return 使用捆绑 SQLite 驱动和显式迁移的本机存储。
 */
fun createOhosLocalStorage(databaseDirectory: String): WinLotteryLocalStorage {
    require(databaseDirectory.isNotBlank()) { "鸿蒙数据库目录不能为空" }
    val directory = databaseDirectory.toPath()
    FileSystem.SYSTEM.createDirectories(directory)
    val builder =
        Room.databaseBuilder<WinLotteryDatabase>(
            name = (directory / WIN_LOTTERY_DATABASE_FILE_NAME).toString(),
            factory = WinLotteryDatabaseConstructor::initialize,
        )
    return WinLotteryLocalStorage(buildWinLotteryDatabase(builder))
}
