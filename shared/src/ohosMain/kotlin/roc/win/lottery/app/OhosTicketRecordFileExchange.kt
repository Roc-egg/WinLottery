package roc.win.lottery.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import roc.win.lottery.persistence.MAX_TICKET_RECORD_IMPORT_BYTES
import roc.win.lottery.recognition.OhosPlatformActions
import roc.win.lottery.recognition.OhosPlatformRequester
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 用鸿蒙系统文件选择器（DocumentViewPicker）即时导入或导出逻辑票据包，不需要申请权限。
 *
 * 系统选择器返回的文档地址只能在 ArkTS 侧访问，所以内容经应用缓存目录中的临时文件中转，操作结束即删除：
 * 导入时 ArkTS 最多复制共享上限加一个探测字节，导出时 Kotlin 先写临时文件再由 ArkTS 写到所选位置。
 *
 * @property requester 调用 ArkTS 系统能力的通道。
 * @property transferDirectory 临时文件目录，位于应用缓存目录内。
 */
internal class OhosTicketRecordFileExchange(
    private val requester: OhosPlatformRequester,
    private val transferDirectory: Path,
) : TicketRecordFileExchange {
    /** 同一时间只允许一次导入或导出。 */
    private val inFlight = Mutex()

    override suspend fun readImportPackage(): TicketRecordFileReadResult {
        if (!inFlight.tryLock()) return TicketRecordFileReadResult.Failure("已有票据文件操作正在进行")
        val temporary = temporaryFile("import")
        try {
            // 中转目录在每次启动时清空，ArkTS 只创建文件不创建目录。
            withContext(Dispatchers.IO) { FileSystem.SYSTEM.createDirectories(transferDirectory) }
            val argument =
                buildJsonObject {
                    put("destination", temporary.toString())
                    put("maxBytes", MAX_TICKET_RECORD_IMPORT_BYTES + 1)
                }.toString()
            return when (val result = OhosPlatformResult.parse(requester.request(IMPORT, argument))) {
                OhosPlatformResult.Cancelled -> {
                    TicketRecordFileReadResult.Cancelled
                }

                is OhosPlatformResult.Failure -> {
                    TicketRecordFileReadResult.Failure(result.message ?: "无法读取所选逻辑票据包")
                }

                is OhosPlatformResult.Success -> {
                    readCopiedImport(fileName = result.payload, temporary = temporary)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return TicketRecordFileReadResult.Failure("读取逻辑票据包时发生错误")
        } finally {
            deleteQuietly(temporary)
            inFlight.unlock()
        }
    }

    override suspend fun writeExportPackage(
        suggestedFileName: String,
        content: ByteArray,
    ): TicketRecordFileWriteResult {
        if (!isTicketRecordPackageFileName(suggestedFileName)) {
            return TicketRecordFileWriteResult.Failure("导出文件名不符合逻辑票据包格式")
        }
        if (!inFlight.tryLock()) return TicketRecordFileWriteResult.Failure("已有票据文件操作正在进行")
        val temporary = temporaryFile("export")
        try {
            withContext(Dispatchers.IO) {
                FileSystem.SYSTEM.createDirectories(transferDirectory)
                FileSystem.SYSTEM.write(temporary) { write(content) }
            }
            val argument =
                buildJsonObject {
                    put("source", temporary.toString())
                    put("fileName", suggestedFileName)
                }.toString()
            return when (val result = OhosPlatformResult.parse(requester.request(EXPORT, argument))) {
                OhosPlatformResult.Cancelled -> TicketRecordFileWriteResult.Cancelled
                is OhosPlatformResult.Failure -> TicketRecordFileWriteResult.Failure(result.message ?: "无法写入所选位置")
                is OhosPlatformResult.Success -> TicketRecordFileWriteResult.Success
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return TicketRecordFileWriteResult.Failure("写入逻辑票据包时发生错误")
        } finally {
            deleteQuietly(temporary)
            inFlight.unlock()
        }
    }

    /** 按共享规则校验系统给出的文件名，再按共享上限读取 ArkTS 复制来的内容。 */
    private suspend fun readCopiedImport(
        fileName: String?,
        temporary: Path,
    ): TicketRecordFileReadResult {
        if (fileName == null || !isTicketRecordPackageFileName(fileName)) {
            return TicketRecordFileReadResult.Failure("请选择 .wltickets.json 逻辑票据包")
        }
        val content =
            withContext(Dispatchers.IO) {
                FileSystem.SYSTEM
                    .source(temporary)
                    .buffer()
                    .use { source -> source.readTicketRecordImportContent() }
            }
        return if (content == null) {
            TicketRecordFileReadResult.Failure("逻辑票据包超过 5 MiB 上限")
        } else {
            TicketRecordFileReadResult.Success(content)
        }
    }

    /** 生成一次操作专用的临时文件路径。 */
    @OptIn(ExperimentalUuidApi::class)
    private fun temporaryFile(prefix: String): Path = transferDirectory / "$prefix-${Uuid.random()}.json"

    /** 平台操作名。 */
    private companion object {
        /** 导入操作名。 */
        const val IMPORT = OhosPlatformActions.IMPORT_TICKET_RECORDS

        /** 导出操作名。 */
        const val EXPORT = OhosPlatformActions.EXPORT_TICKET_RECORDS
    }
}

/**
 * ArkTS 平台请求的结果。
 *
 * 文本格式为 `success`、`success:<内容>`、`cancelled` 或 `failure:<说明>`。
 */
internal sealed interface OhosPlatformResult {
    /**
     * 操作成功。
     *
     * @property payload 随结果带回的内容；没有时为 `null`。
     */
    data class Success(
        val payload: String?,
    ) : OhosPlatformResult

    /** 用户取消。 */
    data object Cancelled : OhosPlatformResult

    /**
     * 操作失败。
     *
     * @property message ArkTS 给出的不含隐私内容的说明；没有时为 `null`。
     */
    data class Failure(
        val message: String?,
    ) : OhosPlatformResult

    /** 结果文本解析。 */
    companion object {
        /** 把 ArkTS 回传的文本解析为结果；无法识别时视为失败。 */
        fun parse(text: String): OhosPlatformResult =
            when {
                text == SUCCESS -> Success(null)
                text.startsWith("$SUCCESS:") -> Success(text.substringAfter(':'))
                text == CANCELLED -> Cancelled
                text.startsWith("$FAILURE:") -> Failure(text.substringAfter(':').takeIf { it.isNotBlank() })
                else -> Failure(null)
            }

        /** 成功结果前缀。 */
        private const val SUCCESS = "success"

        /** 取消结果。 */
        private const val CANCELLED = "cancelled"

        /** 失败结果前缀。 */
        private const val FAILURE = "failure"
    }
}

/** 删除临时文件，失败时忽略。 */
internal fun deleteQuietly(path: Path) {
    runCatching { FileSystem.SYSTEM.delete(path, mustExist = false) }
}

/** 把应用缓存目录下的子目录转换为路径。 */
internal fun cacheSubdirectory(
    cacheDirectory: String,
    name: String,
): Path = cacheDirectory.toPath() / name
