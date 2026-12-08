@file:OptIn(ExperimentalForeignApi::class)

package roc.win.lottery.recognition

import cnames.structs.OH_PixelmapNative
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.ImageKit.Image_NativeModule.IMAGE_SUCCESS
import platform.ImageKit.Image_NativeModule.Image_Size
import platform.ImageKit.Image_NativeModule.Image_String
import platform.ImageKit.Image_NativeModule.OH_DecodingOptions_Create
import platform.ImageKit.Image_NativeModule.OH_DecodingOptions_Release
import platform.ImageKit.Image_NativeModule.OH_DecodingOptions_SetDesiredSize
import platform.ImageKit.Image_NativeModule.OH_DecodingOptions_SetPixelFormat
import platform.ImageKit.Image_NativeModule.OH_ImagePackerNative_Create
import platform.ImageKit.Image_NativeModule.OH_ImagePackerNative_PackToFileFromPixelmap
import platform.ImageKit.Image_NativeModule.OH_ImagePackerNative_Release
import platform.ImageKit.Image_NativeModule.OH_ImageSourceInfo_Create
import platform.ImageKit.Image_NativeModule.OH_ImageSourceInfo_GetHeight
import platform.ImageKit.Image_NativeModule.OH_ImageSourceInfo_GetWidth
import platform.ImageKit.Image_NativeModule.OH_ImageSourceInfo_Release
import platform.ImageKit.Image_NativeModule.OH_ImageSourceNative_CreateFromFd
import platform.ImageKit.Image_NativeModule.OH_ImageSourceNative_CreatePixelmap
import platform.ImageKit.Image_NativeModule.OH_ImageSourceNative_GetImageInfo
import platform.ImageKit.Image_NativeModule.OH_ImageSourceNative_GetImageProperty
import platform.ImageKit.Image_NativeModule.OH_ImageSourceNative_Release
import platform.ImageKit.Image_NativeModule.OH_PackingOptions_Create
import platform.ImageKit.Image_NativeModule.OH_PackingOptions_Release
import platform.ImageKit.Image_NativeModule.OH_PackingOptions_SetMimeType
import platform.ImageKit.Image_NativeModule.OH_PackingOptions_SetNeedsPackProperties
import platform.ImageKit.Image_NativeModule.OH_PackingOptions_SetQuality
import platform.ImageKit.Image_NativeModule.OH_PixelmapImageInfo_Create
import platform.ImageKit.Image_NativeModule.OH_PixelmapImageInfo_GetHeight
import platform.ImageKit.Image_NativeModule.OH_PixelmapImageInfo_GetRowStride
import platform.ImageKit.Image_NativeModule.OH_PixelmapImageInfo_GetWidth
import platform.ImageKit.Image_NativeModule.OH_PixelmapImageInfo_Release
import platform.ImageKit.Image_NativeModule.OH_PixelmapNative_Flip
import platform.ImageKit.Image_NativeModule.OH_PixelmapNative_GetImageInfo
import platform.ImageKit.Image_NativeModule.OH_PixelmapNative_ReadPixels
import platform.ImageKit.Image_NativeModule.OH_PixelmapNative_Release
import platform.ImageKit.Image_NativeModule.OH_PixelmapNative_Rotate
import platform.ImageKit.Image_NativeModule.PIXEL_FORMAT_RGBA_8888
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.free
import platform.posix.open

/**
 * 已解码并转正的 RGBA_8888 像素，每行紧凑排列。
 *
 * @property width 宽度像素数。
 * @property height 高度像素数。
 * @property rgba 每像素依次为红、绿、蓝、透明度四个字节。
 */
class OhosRgbaImage(
    val width: Int,
    val height: Int,
    val rgba: ByteArray,
) {
    /** 丢弃透明度，转为共享 RGB 图片。 */
    internal fun toRgbImage(): RgbImage {
        val pixelCount = width * height
        val rgb = ByteArray(pixelCount * RGB_CHANNEL_COUNT)
        for (index in 0 until pixelCount) {
            val source = index * RGBA_CHANNEL_COUNT
            val target = index * RGB_CHANNEL_COUNT
            rgb[target] = rgba[source]
            rgb[target + 1] = rgba[source + 1]
            rgb[target + 2] = rgba[source + 2]
        }
        return RgbImage(width, height, rgb)
    }

    /** 像素通道数。 */
    private companion object {
        /** 输出 RGB 通道数。 */
        const val RGB_CHANNEL_COUNT = 3

        /** RGBA_8888 通道数。 */
        const val RGBA_CHANNEL_COUNT = 4
    }
}

/**
 * 票图解码、转正与重新编码。
 *
 * 规则与 Android 一致：先按 2 的幂整数倍采样，使最长边不超过上限，再按 EXIF 方向旋转或镜像；
 * 识别对缩放与编码都很敏感，不改用精确缩放。
 */
interface OhosTicketImageCodec {
    /**
     * 解码图片为已转正的 RGBA 像素。
     *
     * @param path 应用沙箱内的图片文件。
     * @param maximumSampledEdgePixels 2 的幂采样后允许的最长边。
     * @return 解码结果；文件缺失、格式不支持或解码失败时为空。
     */
    fun decodeOriented(
        path: String,
        maximumSampledEdgePixels: Int,
    ): OhosRgbaImage?

    /**
     * 把图片转正、限制最长边并重新编码为不含任何元数据的 JPEG。
     *
     * @param sourcePath 系统选图或相机写入沙箱的原始文件。
     * @param destinationPath 输出的私有 JPEG。
     * @param maximumSampledEdgePixels 2 的幂采样后允许的最长边。
     * @param quality JPEG 质量，范围 `0..100`。
     * @return 输出图片的宽和高；失败时为空，并删除不完整的输出。
     */
    fun normalizeToJpeg(
        sourcePath: String,
        destinationPath: String,
        maximumSampledEdgePixels: Int,
        quality: Int,
    ): Pair<Int, Int>?
}

/**
 * 用鸿蒙图片 NDK 解码、转正和编码票图，能解码 HEIF 等系统支持的全部格式。
 *
 * 系统 JPEG 编码器的量化表与 libjpeg 不同（质量 95 时部分系数粗一倍），临界票面会因此少识别一注，
 * 所以应用优先使用与 Android 相同的 Skia 实现，只在 Skia 无法解码时退回这里。
 */
object OhosNdkImageCodec : OhosTicketImageCodec {
    override fun decodeOriented(
        path: String,
        maximumSampledEdgePixels: Int,
    ): OhosRgbaImage? = withOrientedPixelmap(path, maximumSampledEdgePixels) { pixelmap -> readRgba(pixelmap) }

    override fun normalizeToJpeg(
        sourcePath: String,
        destinationPath: String,
        maximumSampledEdgePixels: Int,
        quality: Int,
    ): Pair<Int, Int>? =
        withOrientedPixelmap(sourcePath, maximumSampledEdgePixels) { pixelmap ->
            val size = pixelmapSize(pixelmap) ?: return@withOrientedPixelmap null
            if (!packJpeg(pixelmap, destinationPath, quality)) {
                platform.posix.remove(destinationPath)
                return@withOrientedPixelmap null
            }
            size
        }

    /** 解码并转正图片，在回调期间持有像素图，结束后释放全部原生对象。 */
    private fun <T> withOrientedPixelmap(
        path: String,
        maximumSampledEdgePixels: Int,
        block: (CPointer<OH_PixelmapNative>) -> T?,
    ): T? {
        if (maximumSampledEdgePixels <= 0) return null
        val fd = open(path, O_RDONLY)
        if (fd < 0) return null
        return try {
            memScoped {
                val sourceVar = alloc<CPointerVar<cnames.structs.OH_ImageSourceNative>>()
                if (OH_ImageSourceNative_CreateFromFd(fd, sourceVar.ptr) != IMAGE_SUCCESS) return@memScoped null
                val source = sourceVar.value ?: return@memScoped null
                try {
                    val (width, height) = sourceSize(source) ?: return@memScoped null
                    val orientation = exifOrientation(source)
                    var sampleSize = 1
                    while (maxOf(width, height) / sampleSize > maximumSampledEdgePixels) {
                        sampleSize *= 2
                    }
                    val optionsVar = alloc<CPointerVar<cnames.structs.OH_DecodingOptions>>()
                    if (OH_DecodingOptions_Create(optionsVar.ptr) != IMAGE_SUCCESS) return@memScoped null
                    val options = optionsVar.value ?: return@memScoped null
                    val pixelmapVar = alloc<CPointerVar<OH_PixelmapNative>>()
                    try {
                        OH_DecodingOptions_SetPixelFormat(options, PIXEL_FORMAT_RGBA_8888.toInt())
                        if (sampleSize > 1) {
                            val desired = alloc<Image_Size>()
                            desired.width = ((width + sampleSize - 1) / sampleSize).toUInt()
                            desired.height = ((height + sampleSize - 1) / sampleSize).toUInt()
                            OH_DecodingOptions_SetDesiredSize(options, desired.ptr)
                        }
                        if (OH_ImageSourceNative_CreatePixelmap(source, options, pixelmapVar.ptr) != IMAGE_SUCCESS) {
                            return@memScoped null
                        }
                    } finally {
                        OH_DecodingOptions_Release(options)
                    }
                    val pixelmap = pixelmapVar.value ?: return@memScoped null
                    try {
                        if (!applyExifOrientation(pixelmap, orientation)) return@memScoped null
                        block(pixelmap)
                    } finally {
                        OH_PixelmapNative_Release(pixelmap)
                    }
                } finally {
                    OH_ImageSourceNative_Release(source)
                }
            }
        } finally {
            close(fd)
        }
    }

    /** 读取图片源的原始宽高。 */
    private fun sourceSize(source: CPointer<cnames.structs.OH_ImageSourceNative>): Pair<Int, Int>? =
        memScoped {
            val infoVar = alloc<CPointerVar<cnames.structs.OH_ImageSource_Info>>()
            if (OH_ImageSourceInfo_Create(infoVar.ptr) != IMAGE_SUCCESS) return@memScoped null
            val info = infoVar.value ?: return@memScoped null
            try {
                if (OH_ImageSourceNative_GetImageInfo(source, 0, info) != IMAGE_SUCCESS) return@memScoped null
                val width = alloc<UIntVar>()
                val height = alloc<UIntVar>()
                OH_ImageSourceInfo_GetWidth(info, width.ptr)
                OH_ImageSourceInfo_GetHeight(info, height.ptr)
                val w = width.value.toInt()
                val h = height.value.toInt()
                if (w <= 0 || h <= 0) null else w to h
            } finally {
                OH_ImageSourceInfo_Release(info)
            }
        }

    /** 读取 EXIF 方向（1..8）；没有该属性或无法识别时视为 1。 */
    private fun exifOrientation(source: CPointer<cnames.structs.OH_ImageSourceNative>): Int =
        memScoped {
            val keyBytes = EXIF_ORIENTATION_KEY.cstr.getPointer(this)
            val key = alloc<Image_String>()
            key.data = keyBytes
            key.size = EXIF_ORIENTATION_KEY.length.toULong()
            val value = alloc<Image_String>()
            value.data = null
            value.size = 0u
            if (OH_ImageSourceNative_GetImageProperty(source, key.ptr, value.ptr) != IMAGE_SUCCESS) {
                return@memScoped EXIF_NORMAL
            }
            val data = value.data ?: return@memScoped EXIF_NORMAL
            try {
                parseExifOrientation(data.readBytes(value.size.toInt()).decodeToString())
            } finally {
                free(data)
            }
        }

    /** 按 EXIF 方向旋转或镜像像素图；顺时针角度与 Android 的矩阵变换一致。 */
    private fun applyExifOrientation(
        pixelmap: CPointer<OH_PixelmapNative>,
        orientation: Int,
    ): Boolean {
        fun rotate(degrees: Float) = OH_PixelmapNative_Rotate(pixelmap, degrees) == IMAGE_SUCCESS

        fun flipHorizontal() = OH_PixelmapNative_Flip(pixelmap, true, false) == IMAGE_SUCCESS
        return when (orientation) {
            EXIF_FLIP_HORIZONTAL -> flipHorizontal()
            EXIF_ROTATE_180 -> rotate(HALF_TURN_DEGREES)
            EXIF_FLIP_VERTICAL -> rotate(HALF_TURN_DEGREES) && flipHorizontal()
            EXIF_TRANSPOSE -> rotate(QUARTER_TURN_DEGREES) && flipHorizontal()
            EXIF_ROTATE_90 -> rotate(QUARTER_TURN_DEGREES)
            EXIF_TRANSVERSE -> rotate(THREE_QUARTER_TURN_DEGREES) && flipHorizontal()
            EXIF_ROTATE_270 -> rotate(THREE_QUARTER_TURN_DEGREES)
            else -> true
        }
    }

    /** 读取像素图当前宽高。 */
    private fun pixelmapSize(pixelmap: CPointer<OH_PixelmapNative>): Pair<Int, Int>? =
        memScoped {
            val infoVar = alloc<CPointerVar<cnames.structs.OH_Pixelmap_ImageInfo>>()
            if (OH_PixelmapImageInfo_Create(infoVar.ptr) != IMAGE_SUCCESS) return@memScoped null
            val info = infoVar.value ?: return@memScoped null
            try {
                if (OH_PixelmapNative_GetImageInfo(pixelmap, info) != IMAGE_SUCCESS) return@memScoped null
                val width = alloc<UIntVar>()
                val height = alloc<UIntVar>()
                OH_PixelmapImageInfo_GetWidth(info, width.ptr)
                OH_PixelmapImageInfo_GetHeight(info, height.ptr)
                width.value.toInt() to height.value.toInt()
            } finally {
                OH_PixelmapImageInfo_Release(info)
            }
        }

    /** 把 RGBA_8888 像素读为紧凑字节数组，去掉行尾填充。 */
    private fun readRgba(pixelmap: CPointer<OH_PixelmapNative>): OhosRgbaImage? =
        memScoped {
            val infoVar = alloc<CPointerVar<cnames.structs.OH_Pixelmap_ImageInfo>>()
            if (OH_PixelmapImageInfo_Create(infoVar.ptr) != IMAGE_SUCCESS) return@memScoped null
            val info = infoVar.value ?: return@memScoped null
            val width: Int
            val height: Int
            val rowStride: Int
            try {
                if (OH_PixelmapNative_GetImageInfo(pixelmap, info) != IMAGE_SUCCESS) return@memScoped null
                val w = alloc<UIntVar>()
                val h = alloc<UIntVar>()
                val stride = alloc<UIntVar>()
                OH_PixelmapImageInfo_GetWidth(info, w.ptr)
                OH_PixelmapImageInfo_GetHeight(info, h.ptr)
                OH_PixelmapImageInfo_GetRowStride(info, stride.ptr)
                width = w.value.toInt()
                height = h.value.toInt()
                rowStride = stride.value.toInt()
            } finally {
                OH_PixelmapImageInfo_Release(info)
            }
            if (width <= 0 || height <= 0 || rowStride < width * RGBA_CHANNEL_COUNT) return@memScoped null
            val buffer = ByteArray(rowStride * height)
            val length = alloc<ULongVar>()
            length.value = buffer.size.toULong()
            val status =
                buffer.usePinned { pinned ->
                    OH_PixelmapNative_ReadPixels(pixelmap, pinned.addressOf(0).reinterpret(), length.ptr)
                }
            if (status != IMAGE_SUCCESS) return@memScoped null
            val rowBytes = width * RGBA_CHANNEL_COUNT
            val rgba =
                if (rowStride == rowBytes) {
                    buffer
                } else {
                    ByteArray(rowBytes * height).also { packed ->
                        for (row in 0 until height) {
                            buffer.copyInto(packed, row * rowBytes, row * rowStride, row * rowStride + rowBytes)
                        }
                    }
                }
            OhosRgbaImage(width, height, rgba)
        }

    /** 把像素图编码为 JPEG 文件，不写入原图属性。 */
    private fun packJpeg(
        pixelmap: CPointer<OH_PixelmapNative>,
        destinationPath: String,
        quality: Int,
    ): Boolean {
        val fd = open(destinationPath, O_WRONLY or O_CREAT or O_TRUNC, PRIVATE_FILE_MODE)
        if (fd < 0) return false
        return try {
            memScoped {
                val packerVar = alloc<CPointerVar<cnames.structs.OH_ImagePackerNative>>()
                if (OH_ImagePackerNative_Create(packerVar.ptr) != IMAGE_SUCCESS) return@memScoped false
                val packer = packerVar.value ?: return@memScoped false
                val optionsVar = alloc<CPointerVar<cnames.structs.OH_PackingOptions>>()
                try {
                    if (OH_PackingOptions_Create(optionsVar.ptr) != IMAGE_SUCCESS) return@memScoped false
                    val options = optionsVar.value ?: return@memScoped false
                    try {
                        val mime = alloc<Image_String>()
                        mime.data = JPEG_MIME_TYPE.cstr.getPointer(this)
                        mime.size = JPEG_MIME_TYPE.length.toULong()
                        OH_PackingOptions_SetMimeType(options, mime.ptr)
                        OH_PackingOptions_SetQuality(options, quality.toUInt())
                        OH_PackingOptions_SetNeedsPackProperties(options, false)
                        OH_ImagePackerNative_PackToFileFromPixelmap(packer, options, pixelmap, fd) == IMAGE_SUCCESS
                    } finally {
                        OH_PackingOptions_Release(options)
                    }
                } finally {
                    OH_ImagePackerNative_Release(packer)
                }
            }
        } finally {
            close(fd)
        }
    }

    /** EXIF 方向属性名。 */
    private const val EXIF_ORIENTATION_KEY = "Orientation"

    /** JPEG 编码 MIME 类型。 */
    private const val JPEG_MIME_TYPE = "image/jpeg"

    /** RGBA_8888 每像素字节数。 */
    private const val RGBA_CHANNEL_COUNT = 4

    /** 私有输出文件只允许应用自身读写（八进制 0600）。 */
    private const val PRIVATE_FILE_MODE = 0x180

    /** 顺时针 90 度。 */
    private const val QUARTER_TURN_DEGREES = 90f

    /** 180 度。 */
    private const val HALF_TURN_DEGREES = 180f

    /** 顺时针 270 度。 */
    private const val THREE_QUARTER_TURN_DEGREES = 270f
}

/**
 * 解析鸿蒙返回的 EXIF 方向值，兼容数字（`6`）和 libexif 文字（`Right-top`）两种形式。
 *
 * @param raw 属性值原文。
 * @return EXIF 方向 1..8，无法识别时为 1。
 */
internal fun parseExifOrientation(raw: String?): Int {
    val text =
        raw
            ?.trim()
            ?.trimEnd('\u0000')
            ?.trim()
            .orEmpty()
    text.toIntOrNull()?.let { number -> return number.takeIf { it in EXIF_NORMAL..EXIF_ROTATE_270 } ?: EXIF_NORMAL }
    return when (text.lowercase()) {
        "top-left" -> EXIF_NORMAL
        "top-right" -> EXIF_FLIP_HORIZONTAL
        "bottom-right" -> EXIF_ROTATE_180
        "bottom-left" -> EXIF_FLIP_VERTICAL
        "left-top" -> EXIF_TRANSPOSE
        "right-top" -> EXIF_ROTATE_90
        "right-bottom" -> EXIF_TRANSVERSE
        "left-bottom" -> EXIF_ROTATE_270
        else -> EXIF_NORMAL
    }
}

/** EXIF 正常方向。 */
private const val EXIF_NORMAL = 1

/** EXIF 水平镜像。 */
private const val EXIF_FLIP_HORIZONTAL = 2

/** EXIF 旋转 180 度。 */
private const val EXIF_ROTATE_180 = 3

/** EXIF 垂直镜像。 */
private const val EXIF_FLIP_VERTICAL = 4

/** EXIF 转置。 */
private const val EXIF_TRANSPOSE = 5

/** EXIF 顺时针旋转 90 度。 */
private const val EXIF_ROTATE_90 = 6

/** EXIF 反转置。 */
private const val EXIF_TRANSVERSE = 7

/** EXIF 顺时针旋转 270 度。 */
private const val EXIF_ROTATE_270 = 8
