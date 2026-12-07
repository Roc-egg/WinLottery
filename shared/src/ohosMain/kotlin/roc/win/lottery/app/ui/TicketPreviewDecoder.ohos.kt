package roc.win.lottery.app.ui

import androidx.compose.ui.graphics.ImageBitmap
import roc.win.lottery.recognition.ImageRef

/** 鸿蒙版尚未接入图片采集，不会产生票图，预览始终为空。 */
internal actual suspend fun decodeTicketPreview(
    imageRef: ImageRef,
    maxEdgePixels: Int,
): ImageBitmap? = null
