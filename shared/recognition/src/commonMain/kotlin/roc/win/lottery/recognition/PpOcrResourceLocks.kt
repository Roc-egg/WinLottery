package roc.win.lottery.recognition

/**
 * 一份随应用分发的 OCR 模型或字典资源锁。
 *
 * @property byteCount 资源的固定字节数。
 * @property sha256 资源的小写十六进制 SHA-256。
 */
internal data class PpOcrResourceLock(
    val byteCount: Long,
    val sha256: String,
)

/**
 * Android、iOS 和 Desktop 共用的 ONNX 模型资源锁。
 *
 * 三个模型都取自 PaddlePaddle 官方 Hugging Face 仓库固定修订下的 `inference.onnx`。方向分类模型按原样分发；
 * 检测与识别模型按 ADR-040 把较大的 float32 权重改存 float16，加载时由 Cast 还原，这里锁定的是转换后的文件。
 * 来源地址、官方文件哈希与确定性转换由 `tools/ocr-models/fetch_models.py` 记录，并可重新下载、转换和校验。
 */
internal val PP_OCR_MODEL_RESOURCE_LOCKS: Map<PpOcrModel, PpOcrResourceLock> =
    mapOf(
        PpOcrModel.DETECTION to
            PpOcrResourceLock(
                byteCount = 5_015_840,
                sha256 = "8794ecdfce7c638b9f8a170a86671027d877fb38010c002c60083d5ef6e88a86",
            ),
        PpOcrModel.ORIENTATION to
            PpOcrResourceLock(
                byteCount = 1_019_454,
                sha256 = "94a6a0a0425f2b5f08b5df72086f2d72abe40f1d22f6d12d2cd83674f11f2ff3",
            ),
        PpOcrModel.RECOGNITION to
            PpOcrResourceLock(
                byteCount = 10_670_158,
                sha256 = "ffc87dc8ef4aae849a275e44b6f411595faeaa84763f68e051c2f50faa07b9a2",
            ),
    )

/** Android、iOS 和 Desktop 共用的字符字典资源锁；内容与识别模型内嵌字符表逐项一致。 */
internal val PP_OCR_DICTIONARY_RESOURCE_LOCKS: Map<String, PpOcrResourceLock> =
    mapOf(
        PP_OCR_DICTIONARY_FILE_NAME to
            PpOcrResourceLock(
                byteCount = 74_947,
                sha256 = "b5f2bfe2bdd9448429e3e82b51c789775d9b42f2403d082b00662eb77e401c5d",
            ),
    )

/** 与文字识别模型配套的字符字典文件名。 */
internal const val PP_OCR_DICTIONARY_FILE_NAME = "characters.txt"
