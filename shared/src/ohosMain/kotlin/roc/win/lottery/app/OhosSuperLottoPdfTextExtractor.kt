package roc.win.lottery.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.FileSystem
import okio.Path
import roc.win.lottery.data.SuperLottoPdfDocument
import roc.win.lottery.data.SuperLottoPdfTextExtractionResult
import roc.win.lottery.data.SuperLottoPdfTextExtractor
import roc.win.lottery.recognition.OhosPlatformActions
import roc.win.lottery.recognition.OhosPlatformRequester
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 使用鸿蒙 PDF Kit 读取固定官方大乐透公告的文本层，供共享解析器与官网接口交叉核对。
 *
 * PDF Kit 只能从文件路径加载，公告字节写入应用缓存目录中的临时文件，提取后立即删除；文本只在本次调用中使用。
 * PDF Kit 没有表单接口，是否含交互表单按 PDF 1.4 文件中未压缩的文档目录是否出现 `/AcroForm` 判断，
 * 与 PDFBox 检查文档目录 AcroForm 的结论一致（共享解析器只接受 PDF 1.4 文件头）。
 *
 * @property requester 调用 ArkTS 系统能力的通道。
 * @property transferDirectory 临时文件目录，位于应用缓存目录内。
 */
internal class OhosSuperLottoPdfTextExtractor(
    private val requester: OhosPlatformRequester,
    private val transferDirectory: Path,
) : SuperLottoPdfTextExtractor {
    @OptIn(ExperimentalUuidApi::class)
    override suspend fun extract(pdfBytes: ByteArray): SuperLottoPdfTextExtractionResult {
        val temporary = transferDirectory / "announcement-${Uuid.random()}.pdf"
        return try {
            withContext(Dispatchers.IO) {
                FileSystem.SYSTEM.createDirectories(transferDirectory)
                FileSystem.SYSTEM.write(temporary) { write(pdfBytes) }
            }
            val result =
                OhosPlatformResult.parse(
                    requester.request(OhosPlatformActions.EXTRACT_PDF_TEXT, temporary.toString()),
                )
            val payload = (result as? OhosPlatformResult.Success)?.payload ?: return failure()
            val fields = Json.parseToJsonElement(payload).jsonObject
            SuperLottoPdfTextExtractionResult.Success(
                SuperLottoPdfDocument(
                    text = fields.getValue("text").jsonPrimitive.content,
                    pageCount = fields.getValue("pageCount").jsonPrimitive.int,
                    producer = fields["producer"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() },
                    pageRotationDegrees = fields.getValue("rotation").jsonPrimitive.int,
                    isEncrypted = fields.getValue("encrypted").jsonPrimitive.boolean,
                    hasInteractiveForm = pdfBytes.containsAscii(ACRO_FORM_KEY),
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure()
        } finally {
            // 删除单个小文件，取消时也要执行，不切换线程。
            deleteQuietly(temporary)
        }
    }

    /** 返回不包含 PDF 原文或平台异常细节的失败结果。 */
    private fun failure(): SuperLottoPdfTextExtractionResult.Failure =
        SuperLottoPdfTextExtractionResult.Failure("鸿蒙无法安全解析大乐透 PDF 公告")

    /** PDF 结构关键字。 */
    private companion object {
        /** 文档目录中的交互表单键。 */
        const val ACRO_FORM_KEY = "/AcroForm"
    }
}

/** 判断字节中是否出现指定 ASCII 序列。 */
internal fun ByteArray.containsAscii(text: String): Boolean {
    val pattern = text.encodeToByteArray()
    if (pattern.isEmpty() || pattern.size > size) return pattern.isEmpty()
    outer@ for (start in 0..size - pattern.size) {
        for (offset in pattern.indices) {
            if (this[start + offset] != pattern[offset]) continue@outer
        }
        return true
    }
    return false
}
