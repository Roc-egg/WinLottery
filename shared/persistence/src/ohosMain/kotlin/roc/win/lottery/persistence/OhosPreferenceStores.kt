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

/** 在鸿蒙应用私有文件目录中创建用通用密钥库加密的 AI 连接配置仓库。 */
fun createOhosAiConnectionStore(filesDirectory: String): AiConnectionStore =
    OhosAiConnectionStore(
        file = filesDirectory.toPath() / AI_CONNECTION_FILE_NAME,
        legacyFile = filesDirectory.toPath() / LEGACY_AI_CONNECTION_FILE_NAME,
        cipher = OhosHuksCipher(AI_CONNECTION_KEY_ALIAS, AI_CONNECTION_ASSOCIATED_DATA.encodeToByteArray()),
    )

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
 * 整份配置（含密钥）用通用密钥库中不可导出的 AES-256-GCM 密钥加密后写入应用沙箱，与 Android Keystore 的做法一致；
 * 应用不声明备份扩展，卸载时密钥随之删除，换机或清除数据后无法解密。
 * 早期版本只把不含密钥的配置明文写入 [legacyFile]，读取时沿用，下次保存时改写为密文并删除旧文件。
 *
 * @property file 密文配置文件位置。
 * @property legacyFile 早期版本的明文配置文件位置。
 * @property cipher 加解密实现。
 */
internal class OhosAiConnectionStore(
    private val file: Path,
    private val legacyFile: Path,
    private val cipher: OhosHuksCipher,
) : AiConnectionStore {
    override val savesApiKey: Boolean = true

    override suspend fun load(): SavedAiConnection? =
        withContext(Dispatchers.IO) {
            if (FileSystem.SYSTEM.exists(file)) {
                val connection =
                    runCatching {
                        val sealed = FileSystem.SYSTEM.read(file) { readByteArray() }
                        decodeSavedAiConnection(cipher.decrypt(sealed).decodeToString())
                    }.getOrNull()
                // 密钥被系统重置或数据损坏时无法解密，丢弃旧内容，让用户重新填写。
                if (connection == null) clearBlocking()
                return@withContext connection
            }
            val legacy = runCatching { readTextOrNull(legacyFile) }.getOrNull() ?: return@withContext null
            val connection = runCatching { decodeSavedAiConnection(legacy) }.getOrNull()
            if (connection == null) runCatching { FileSystem.SYSTEM.delete(legacyFile) }
            connection?.copy(apiKey = "")
        }

    override suspend fun save(connection: SavedAiConnection) {
        if (connection.isEmpty) {
            clear()
            return
        }
        withContext(Dispatchers.IO) {
            val sealed = cipher.encrypt(connection.encode().encodeToByteArray())
            writeBytesAtomically(file, sealed)
            FileSystem.SYSTEM.delete(legacyFile)
        }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) { clearBlocking() }
    }

    /** 删除密文、旧明文文件和对应密钥。 */
    private fun clearBlocking() {
        runCatching { FileSystem.SYSTEM.delete(file) }
        runCatching { FileSystem.SYSTEM.delete(legacyFile) }
        runCatching { cipher.deleteKey() }
    }
}

/** 在鸿蒙应用私有文件目录中创建版本更新偏好仓库。 */
fun createOhosAppUpdateStore(filesDirectory: String): AppUpdateStore =
    OhosAppUpdateStore(filesDirectory.toPath() / APP_UPDATE_FILE_NAME)

/**
 * 鸿蒙本机版本更新偏好仓库，使用 `键=值` 文本文件并以原子替换写入；应用不声明备份扩展。
 *
 * @property file 偏好文件位置。
 */
internal class OhosAppUpdateStore(
    private val file: Path,
) : AppUpdateStore {
    override fun load(): AppUpdatePreferences {
        val values =
            runCatching { readTextOrNull(file) }
                .getOrNull()
                ?.lineSequence()
                ?.mapNotNull { line ->
                    val separator = line.indexOf('=')
                    if (separator <= 0) null else line.substring(0, separator) to line.substring(separator + 1)
                }?.toMap()
                ?: return AppUpdatePreferences()
        return AppUpdatePreferences(
            autoCheckEnabled = values[AUTO_CHECK_KEY] != false.toString(),
            lastCheckedAtEpochMillis = values[LAST_CHECKED_KEY]?.toLongOrNull(),
            skippedVersion = values[SKIPPED_VERSION_KEY]?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun save(preferences: AppUpdatePreferences) {
        val lines =
            buildList {
                add("$AUTO_CHECK_KEY=${preferences.autoCheckEnabled}")
                preferences.lastCheckedAtEpochMillis?.let { add("$LAST_CHECKED_KEY=$it") }
                // 版本号来自 GitHub 发布标签，去掉换行以免破坏键值格式。
                preferences.skippedVersion?.let { add("$SKIPPED_VERSION_KEY=${it.filterNot(Char::isISOControl)}") }
            }
        withContext(Dispatchers.IO) { writeTextAtomically(file, lines.joinToString("\n")) }
    }
}

/** 读取 UTF-8 文本；文件不存在时返回 `null`。 */
private fun readTextOrNull(file: Path): String? =
    if (FileSystem.SYSTEM.exists(file)) FileSystem.SYSTEM.read(file) { readUtf8() } else null

/** 先写临时文件再原子替换，避免写入中断留下半截内容。 */
private fun writeTextAtomically(
    file: Path,
    text: String,
) = writeBytesAtomically(file, text.encodeToByteArray())

/** 先写临时文件再原子替换，避免写入中断留下半截内容。 */
private fun writeBytesAtomically(
    file: Path,
    bytes: ByteArray,
) {
    val directory = checkNotNull(file.parent) { "偏好文件缺少目录" }
    FileSystem.SYSTEM.createDirectories(directory)
    val temporary = directory / "${file.name}.tmp"
    FileSystem.SYSTEM.write(temporary) { write(bytes) }
    FileSystem.SYSTEM.atomicMove(temporary, file)
}

/** 外观偏好文件名。 */
private const val APPEARANCE_FILE_NAME = "appearance.txt"

/** 加密后的 AI 连接配置文件名。 */
private const val AI_CONNECTION_FILE_NAME = "ai-connection.sealed"

/** 早期版本不含密钥的明文 AI 连接配置文件名。 */
private const val LEGACY_AI_CONNECTION_FILE_NAME = "ai-connection.json"

/** 加密 AI 连接配置的通用密钥库密钥别名。 */
private const val AI_CONNECTION_KEY_ALIAS = "roc.win.lottery.ai-connection.v1"

/** 加密 AI 连接配置时绑定用途的附加认证数据。 */
private const val AI_CONNECTION_ASSOCIATED_DATA = "WinLottery AI connection v1"

/** 版本更新偏好文件名。 */
private const val APP_UPDATE_FILE_NAME = "app-update.properties"

/** 自动检查开关键名。 */
private const val AUTO_CHECK_KEY = "autoCheck"

/** 最近成功检查时间键名。 */
private const val LAST_CHECKED_KEY = "lastCheckedAt"

/** 跳过的版本号键名。 */
private const val SKIPPED_VERSION_KEY = "skippedVersion"
