package roc.win.lottery.app

import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.EncodedOrigin
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use
import roc.win.lottery.recognition.OhosRgbaImage
import roc.win.lottery.recognition.OhosTicketImageCodec

/**
 * 用 Skia 解码、转正和编码票图，与 Android 的 `BitmapFactory`、`Bitmap.compress` 同为 Skia 与 libjpeg-turbo。
 *
 * - JPEG 按 2 的幂缩小时直接在 DCT 域解码（同 Android 的 inSampleSize）；
 * - 不做色彩空间转换（同 Android 未指定目标色彩空间时）；
 * - 重新编码使用 libjpeg 标准量化表与 4:2:0 采样（同 `Bitmap.compress`）。
 *
 * 鸿蒙系统 JPEG 编码器的量化表与 libjpeg 不同，真实票样中临界票面会因此少识别一注，所以解码优先使用本实现，
 * 编码总是使用本实现；Skia 不能解码的格式（如 HEIF）或不能按比例缩小解码的大图由 [fallback] 解码。
 *
 * @property fallback 鸿蒙图片 NDK 实现。
 */
internal class SkiaTicketImageCodec(
    private val fallback: OhosTicketImageCodec,
) : OhosTicketImageCodec {
    override fun decodeOriented(
        path: String,
        maximumSampledEdgePixels: Int,
    ): OhosRgbaImage? =
        decodeWithSkia(path, maximumSampledEdgePixels) ?: fallback.decodeOriented(path, maximumSampledEdgePixels)

    override fun normalizeToJpeg(
        sourcePath: String,
        destinationPath: String,
        maximumSampledEdgePixels: Int,
        quality: Int,
    ): Pair<Int, Int>? {
        val image = decodeOriented(sourcePath, maximumSampledEdgePixels) ?: return null
        val encoded = encodeJpeg(image, quality) ?: return null
        return runCatching {
            FileSystem.SYSTEM.write(destinationPath.toPath()) { write(encoded) }
            image.width to image.height
        }.getOrElse {
            FileSystem.SYSTEM.delete(destinationPath.toPath(), mustExist = false)
            null
        }
    }

    /** Skia 解码、2 的幂缩小与 EXIF 转正；格式不支持或无法按比例解码时返回空。 */
    private fun decodeWithSkia(
        path: String,
        maximumSampledEdgePixels: Int,
    ): OhosRgbaImage? {
        if (maximumSampledEdgePixels <= 0) return null
        val bytes = runCatching { FileSystem.SYSTEM.read(path.toPath()) { readByteArray() } }.getOrNull() ?: return null
        return runCatching {
            Data.makeFromBytes(bytes).use { data ->
                Codec.makeFromData(data).use { codec ->
                    val source = codec.imageInfo
                    if (source.width <= 0 || source.height <= 0) return@runCatching null
                    var sampleSize = 1
                    while (maxOf(source.width, source.height) / sampleSize > maximumSampledEdgePixels) {
                        sampleSize *= 2
                    }
                    val width = (source.width + sampleSize - 1) / sampleSize
                    val height = (source.height + sampleSize - 1) / sampleSize
                    val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
                    Bitmap().use { bitmap ->
                        if (!bitmap.allocPixels(info)) return@runCatching null
                        codec.readPixels(bitmap)
                        val rgba =
                            bitmap.readPixels(info, width * RGBA_CHANNEL_COUNT, 0, 0) ?: return@runCatching null
                        orient(OhosRgbaImage(width, height, rgba), codec.encodedOrigin)
                    }
                }
            }
        }.getOrNull()
    }

    /** 按 EXIF 方向做逐像素的精确旋转或镜像，不插值。 */
    private fun orient(
        image: OhosRgbaImage,
        origin: EncodedOrigin,
    ): OhosRgbaImage {
        if (origin == EncodedOrigin.TOP_LEFT || origin == EncodedOrigin.UNUSED) return image
        val width = image.width
        val height = image.height
        val swapsAxes = origin.swapsWidthHeight()
        val outputWidth = if (swapsAxes) height else width
        val outputHeight = if (swapsAxes) width else height
        val source = image.rgba
        val output = ByteArray(source.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val targetX: Int
                val targetY: Int
                when (origin) {
                    EncodedOrigin.TOP_RIGHT -> {
                        targetX = width - 1 - x
                        targetY = y
                    }

                    EncodedOrigin.BOTTOM_RIGHT -> {
                        targetX = width - 1 - x
                        targetY = height - 1 - y
                    }

                    EncodedOrigin.BOTTOM_LEFT -> {
                        targetX = x
                        targetY = height - 1 - y
                    }

                    EncodedOrigin.LEFT_TOP -> {
                        targetX = y
                        targetY = x
                    }

                    EncodedOrigin.RIGHT_TOP -> {
                        targetX = height - 1 - y
                        targetY = x
                    }

                    EncodedOrigin.RIGHT_BOTTOM -> {
                        targetX = height - 1 - y
                        targetY = width - 1 - x
                    }

                    else -> {
                        targetX = y
                        targetY = width - 1 - x
                    }
                }
                source.copyInto(
                    output,
                    (targetY * outputWidth + targetX) * RGBA_CHANNEL_COUNT,
                    (y * width + x) * RGBA_CHANNEL_COUNT,
                    (y * width + x + 1) * RGBA_CHANNEL_COUNT,
                )
            }
        }
        return OhosRgbaImage(outputWidth, outputHeight, output)
    }

    /** 以 libjpeg 标准量化表编码为不含元数据的 JPEG。 */
    private fun encodeJpeg(
        image: OhosRgbaImage,
        quality: Int,
    ): ByteArray? =
        runCatching {
            val info = ImageInfo(image.width, image.height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
            Image.makeRaster(info, image.rgba, image.width * RGBA_CHANNEL_COUNT).use { raster ->
                raster.encodeToData(EncodedImageFormat.JPEG, quality)?.use { data -> data.bytes }
            }
        }.getOrNull()

    /** 像素格式常量。 */
    private companion object {
        /** RGBA_8888 每像素字节数。 */
        const val RGBA_CHANNEL_COUNT = 4
    }
}
