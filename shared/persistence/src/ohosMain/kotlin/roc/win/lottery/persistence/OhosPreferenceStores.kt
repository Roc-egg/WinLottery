package roc.win.lottery.persistence

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/** 在鸿蒙应用私有文件目录中创建外观偏好仓库。 */
fun createOhosAppearanceStore(filesDirectory: String): AppearanceStore =
    OhosAppearanceStore(filesDirectory.toPath() / APPEARANCE_FILE_NAME)

/** 在鸿蒙应用私有文件目录中创建 AI 连接配置仓库。 */
fun createOhosAiConnectionStore(filesDirectory: String): AiConnectionStore =
    OhosAiConnectionStore(filesDirectory.toPath() / AI_CONNECTION_FILE_NAME)

/**
 * 鸿蒙本机外观偏好仓库，文件只保存一个主题编码。
 *
 * @property file 偏好文件位置。
 */
internal class OhosAppearanceStore(
    private val file: Path,
) : AppearanceStore {
    override fun loadThemePreference(): ThemePreference =
        ThemePreference.fromStorageCode(runCatching { readTextOrNull(file)?.trim() }.getOrNull())

    override suspend fun saveThemePreference(preference: ThemePreference) {
        withContext(Dispatchers.IO) { writeTextAtomically(file, preference.storageCode) }
    }
}

/**
 * 鸿蒙本机 AI 连接配置仓库。
 *
 * 目前只保存服务商、接口格式、Base URL 和模型，密钥只在本次运行有效；接入鸿蒙关键资产存储前不落盘保存密钥。
 * 文件位于应用沙箱，其他应用无法读取。
 *
 * @property file 配置文件位置。
 */
internal class OhosAiConnectionStore(
    private val file: Path,
) : AiConnectionStore {
    override val savesApiKey: Boolean = false

    override suspend fun load(): SavedAiConnection? =
        withContext(Dispatchers.IO) {
            val text = runCatching { readTextOrNull(file) }.getOrNull() ?: return@withContext null
            val connection = runCatching { decodeSavedAiConnection(text) }.getOrNull()
            if (connection == null) runCatching { FileSystem.SYSTEM.delete(file) }
            connection?.copy(apiKey = "")
        }

    override suspend fun save(connection: SavedAiConnection) {
        val withoutKey = connection.copy(apiKey = "")
        if (withoutKey.isEmpty) {
            clear()
            return
        }
        withContext(Dispatchers.IO) { writeTextAtomically(file, withoutKey.encode()) }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) { FileSystem.SYSTEM.delete(file) }
    }
}

/** 读取 UTF-8 文本；文件不存在时返回 `null`。 */
private fun readTextOrNull(file: Path): String? =
    if (FileSystem.SYSTEM.exists(file)) FileSystem.SYSTEM.read(file) { readUtf8() } else null

/** 先写临时文件再原子替换，避免写入中断留下半截内容。 */
private fun writeTextAtomically(
    file: Path,
    text: String,
) {
    val directory = checkNotNull(file.parent) { "偏好文件缺少目录" }
    FileSystem.SYSTEM.createDirectories(directory)
    val temporary = directory / "${file.name}.tmp"
    FileSystem.SYSTEM.write(temporary) { writeUtf8(text) }
    FileSystem.SYSTEM.atomicMove(temporary, file)
}

/** 外观偏好文件名。 */
private const val APPEARANCE_FILE_NAME = "appearance.txt"

/** AI 连接配置文件名。 */
private const val AI_CONNECTION_FILE_NAME = "ai-connection.json"
