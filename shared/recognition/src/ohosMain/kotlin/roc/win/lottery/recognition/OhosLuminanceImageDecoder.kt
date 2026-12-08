package roc.win.lottery.recognition

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 生成受尺寸限制的本地亮度样本，采样、缩放与亮度权重同 Android。
 *
 * Android 先按 2 的幂采样到不超过两倍上限，再用双线性精确缩小；鸿蒙 `OH_PixelmapNative_Scale` 不做平滑，
 * 带抗锯齿的接口要到 API 26，因此缩小改用共享的双线性实现，避免锯齿改变清晰度与边缘指标。
 *
 * @property codec 票图解码实现。
 */
class OhosLuminanceImageDecoder(
    private val codec: OhosTicketImageCodec,
) : LuminanceImageDecoder {
    /** 在后台线程解码私有图片，不阻塞界面线程。 */
    override suspend fun decode(
        imageRef: ImageRef,
        maximumLongEdgePixels: Int,
    ): LuminanceImageSample? =
        withContext(Dispatchers.IO) {
            if (maximumLongEdgePixels <= 0) return@withContext null
            val decoded =
                runCatching { codec.decodeOriented(imageRef.localPath, maximumLongEdgePixels * 2) }
                    .getOrNull() ?: return@withContext null
            val scale = minOf(1f, maximumLongEdgePixels.toFloat() / maxOf(decoded.width, decoded.height))
            val targetWidth = (decoded.width * scale).roundToInt().coerceAtLeast(1)
            val targetHeight = (decoded.height * scale).roundToInt().coerceAtLeast(1)
            val image = decoded.toRgbImage().resized(targetWidth, targetHeight)
            val rgb = image.pixels
            val luminance =
                ByteArray(image.width * image.height) { index ->
                    val offset = index * RGB_CHANNEL_COUNT
                    val red = rgb[offset].toInt() and COLOR_CHANNEL_MASK
                    val green = rgb[offset + 1].toInt() and COLOR_CHANNEL_MASK
                    val blue = rgb[offset + 2].toInt() and COLOR_CHANNEL_MASK
                    (
                        (
                            red * RED_LUMINANCE_WEIGHT +
                                green * GREEN_LUMINANCE_WEIGHT +
                                blue * BLUE_LUMINANCE_WEIGHT +
                                LUMINANCE_ROUNDING_OFFSET
                        ) shr LUMINANCE_WEIGHT_SHIFT_BITS
                    ).toByte()
                }
            LuminanceImageSample(image.width, image.height, luminance)
        }

    /** RGBA 转换为整数亮度的固定参数，与 Android 相同。 */
    private companion object {
        /** RGB 每像素字节数。 */
        const val RGB_CHANNEL_COUNT = 3

        /** 单个颜色通道掩码。 */
        const val COLOR_CHANNEL_MASK = 0xFF

        /** 红色亮度整数权重。 */
        const val RED_LUMINANCE_WEIGHT = 77

        /** 绿色亮度整数权重。 */
        const val GREEN_LUMINANCE_WEIGHT = 150

        /** 蓝色亮度整数权重。 */
        const val BLUE_LUMINANCE_WEIGHT = 29

        /** 整数除法前的四舍五入偏移。 */
        const val LUMINANCE_ROUNDING_OFFSET = 128

        /** 三个亮度权重总和为 256，对应右移位数。 */
        const val LUMINANCE_WEIGHT_SHIFT_BITS = 8
    }
}
