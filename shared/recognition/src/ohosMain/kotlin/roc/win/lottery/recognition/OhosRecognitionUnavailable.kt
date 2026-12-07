package roc.win.lottery.recognition

/** 鸿蒙版尚未接入图片识别时对用户的统一说明。 */
private const val OHOS_RECOGNITION_UNAVAILABLE_MESSAGE =
    "鸿蒙版暂未接入拍照、导入图片和本地识别，请在首页使用“手动录入”。"

/** 鸿蒙版尚未接入系统图片选择器与相机，任何采集请求都明确返回能力不可用。 */
class OhosUnavailableImageAcquirer : ImageAcquirer {
    override val supportsCamera: Boolean = false

    override suspend fun acquire(source: ImageAcquisitionSource): ImageAcquisitionResult =
        ImageAcquisitionResult.Unavailable(OHOS_RECOGNITION_UNAVAILABLE_MESSAGE)
}

/** 鸿蒙版尚无 ONNX Runtime，本地识别只能转为手动录入，不返回任何演示数据。 */
class OhosUnavailableTicketRecognizer : TicketRecognizer {
    override suspend fun recognize(imageRef: ImageRef): RecognitionResult =
        RecognitionResult.ManualEntryRequired(OHOS_RECOGNITION_UNAVAILABLE_MESSAGE)
}
