@file:OptIn(ExperimentalForeignApi::class)

package roc.win.lottery.recognition

import cnames.structs.NativeResourceManager
import cnames.structs.OrtEnv
import cnames.structs.OrtMemoryInfo
import cnames.structs.OrtSession
import cnames.structs.OrtSessionOptions
import cnames.structs.OrtStatus
import cnames.structs.OrtTensorTypeAndShapeInfo
import cnames.structs.OrtValue
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.COpaquePointerVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.MemScope
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.cstr
import kotlinx.cinterop.get
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString
import platform.LocalizationKit.RawFile.OH_ResourceManager_CloseRawFile
import platform.LocalizationKit.RawFile.OH_ResourceManager_GetRawFileSize
import platform.LocalizationKit.RawFile.OH_ResourceManager_OpenRawFile
import platform.LocalizationKit.RawFile.OH_ResourceManager_ReadRawFile
import platform.posix.RTLD_NOW
import platform.posix.dlerror
import platform.posix.dlopen
import platform.posix.dlsym
import platform.posix.memcpy
import platform.posix.pthread_mutex_init
import platform.posix.pthread_mutex_lock
import platform.posix.pthread_mutex_t
import platform.posix.pthread_mutex_unlock
import roc.win.lottery.recognition.onnxruntime.ONNXTensorElementDataType
import roc.win.lottery.recognition.onnxruntime.ORT_API_VERSION
import roc.win.lottery.recognition.onnxruntime.OrtApi
import roc.win.lottery.recognition.onnxruntime.OrtApiBase
import roc.win.lottery.recognition.onnxruntime.OrtArenaAllocator
import roc.win.lottery.recognition.onnxruntime.OrtLoggingLevel
import roc.win.lottery.recognition.onnxruntime.OrtMemTypeDefault
import roc.win.lottery.recognition.onnxruntime.winlottery_argmax_rows

/**
 * 使用 PP-OCR 与 OHPM 包 @ohos/onnxruntime 提供的 ONNX Runtime 1.23.2 执行鸿蒙本地票面识别。
 *
 * 模型与字典随 HAP 打包在 rawfile/ppocr，读取后核对与其他平台相同的字节数和 SHA-256；
 * 会话参数与 Android 一致（算子内 4 线程、关闭内存模式缓存、启用 CPU arena）。
 *
 * @param resourceManager ArkTS 资源管理器对应的原生句柄，应用存续期间有效。
 * @param codec 票图解码实现。
 */
class OhosPpOcrTicketRecognizer(
    resourceManager: COpaquePointer,
    private val codec: OhosTicketImageCodec,
) : ProgressiveTicketRecognizer,
    AutoCloseable {
    /** HAP 内的模型与字典。 */
    private val resources = OhosPpOcrResources(resourceManager.reinterpret<NativeResourceManager>())

    /** 首次识别时创建的 ONNX Session 持有者。 */
    private val runtime: Lazy<OhosPpOcrOnnxRuntime> =
        lazy(LazyThreadSafetyMode.SYNCHRONIZED) { OhosPpOcrOnnxRuntime(resources) }

    /** 延迟创建并在应用会话内复用的共享识别实现。 */
    private val delegate: PpOcrTicketRecognizer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        PpOcrTicketRecognizer(
            imageDecoder = OhosPpOcrRgbImageDecoder(codec),
            runtime = runtime.value,
            characters = parsePpOcrCharacters(resources.readVerifiedDictionary().decodeToString()),
        )
    }

    /** 在后台执行检测、方向分类与识别推理，并转发内部阶段进度。 */
    override suspend fun recognize(
        imageRef: ImageRef,
        onProgress: (RecognitionProgress) -> Unit,
    ): RecognitionResult {
        onProgress(RecognitionProgress(0f, "正在加载本地识别模型"))
        return delegate.recognize(imageRef, onProgress)
    }

    /** 释放已经创建的 ONNX Session；仍在执行的推理结束后才真正关闭。 */
    override fun close() {
        if (runtime.isInitialized()) runtime.value.close()
    }
}

/** 解码私有 JPEG 为共享 RGB 图片，采样规则同 Android。 */
private class OhosPpOcrRgbImageDecoder(
    /** 票图解码实现。 */
    private val codec: OhosTicketImageCodec,
) : PpOcrRgbImageDecoder {
    override suspend fun decode(
        imageRef: ImageRef,
        maximumLongEdgePixels: Int,
    ): RgbImage? =
        withContext(Dispatchers.IO) {
            val image =
                runCatching { codec.decodeOriented(imageRef.localPath, maximumLongEdgePixels) }
                    .getOrNull() ?: return@withContext null
            image.toRgbImage()
        }
}

/** 从 HAP 的 rawfile/ppocr 读取模型与字典，并核对资源锁。 */
private class OhosPpOcrResources(
    /** 应用资源管理器原生句柄。 */
    private val manager: CPointer<NativeResourceManager>,
) {
    /** 读取并核对一个模型。 */
    fun readVerifiedModel(model: PpOcrModel): ByteArray =
        readVerified(model.fileName, requireNotNull(PP_OCR_MODEL_RESOURCE_LOCKS[model]) { "缺少模型文件锁" })

    /** 读取并核对字符字典。 */
    fun readVerifiedDictionary(): ByteArray =
        readVerified(
            PP_OCR_DICTIONARY_FILE_NAME,
            requireNotNull(PP_OCR_DICTIONARY_RESOURCE_LOCKS[PP_OCR_DICTIONARY_FILE_NAME]) { "缺少字典文件锁" },
        )

    /** 读取 rawfile 全部字节，长度或 SHA-256 不符时拒绝使用。 */
    private fun readVerified(
        fileName: String,
        lock: PpOcrResourceLock,
    ): ByteArray {
        val raw = OH_ResourceManager_OpenRawFile(manager, "$RAWFILE_DIRECTORY/$fileName") ?: error("OCR 模型资源缺失")
        val bytes =
            try {
                val size = OH_ResourceManager_GetRawFileSize(raw)
                check(size == lock.byteCount) { "OCR 模型资源校验失败" }
                val buffer = ByteArray(size.toInt())
                val read =
                    buffer.usePinned { pinned ->
                        OH_ResourceManager_ReadRawFile(raw, pinned.addressOf(0), size.toULong())
                    }
                check(read.toLong() == size) { "OCR 模型资源读取不完整" }
                buffer
            } finally {
                OH_ResourceManager_CloseRawFile(raw)
            }
        check(bytes.toByteString().sha256().hex() == lock.sha256) { "OCR 模型资源校验失败" }
        return bytes
    }

    /** rawfile 目录常量。 */
    private companion object {
        /** HAP 内模型与字典所在的 rawfile 子目录。 */
        const val RAWFILE_DIRECTORY = "ppocr"
    }
}

/** ONNX Runtime C API 函数表；动态库按需加载一次。 */
private object OhosOnnxRuntimeLibrary {
    /** 已取得的函数表；加载失败时每次调用都重新抛出同一原因。 */
    val api: CPointer<OrtApi> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val handle = dlopen(LIBRARY_NAME, RTLD_NOW) ?: error("无法加载 ONNX Runtime：${dlerror()?.toKString()}")
        val symbol = dlsym(handle, GET_API_BASE_SYMBOL) ?: error("ONNX Runtime 缺少 C API 入口")
        val getApiBase = symbol.reinterpret<CFunction<() -> CPointer<OrtApiBase>?>>()
        val base = getApiBase() ?: error("ONNX Runtime 未返回 C API")
        val getApi = requireNotNull(base.pointed.GetApi) { "ONNX Runtime 未提供 GetApi" }
        getApi(ORT_API_VERSION.toUInt()) ?: error("ONNX Runtime 不支持 C API $ORT_API_VERSION")
    }

    /** OHPM 包 @ohos/onnxruntime 中静态包含 ONNX Runtime 并导出 C API 的动态库。 */
    private const val LIBRARY_NAME = "liblibrary.so"

    /** C API 入口符号。 */
    private const val GET_API_BASE_SYMBOL = "OrtGetApiBase"
}

/** 把 ONNX Runtime 返回的状态转为异常，状态对象随即释放。 */
private fun CPointer<OrtApi>.check(status: CPointer<OrtStatus>?) {
    if (status == null) return
    val api = pointed
    val message =
        api.GetErrorMessage
            ?.invoke(status)
            ?.toKString()
            .orEmpty()
    api.ReleaseStatus?.invoke(status)
    error("ONNX Runtime 调用失败：$message")
}

/** 使用 ONNX Runtime C API 执行并复用 PP-OCR Session，并发与关闭语义同 Android。 */
private class OhosPpOcrOnnxRuntime(
    /** 经过哈希校验的模型资源。 */
    private val resources: OhosPpOcrResources,
) : PpOcrOnnxRuntime,
    AutoCloseable {
    /** C API 函数表。 */
    private val api: CPointer<OrtApi> = OhosOnnxRuntimeLibrary.api

    /** 进程级 ONNX Runtime 环境。 */
    private val environment: CPointer<OrtEnv> =
        memScoped {
            val envVar = alloc<CPointerVar<OrtEnv>>()
            api.check(
                api.pointed.CreateEnv!!(
                    OrtLoggingLevel.ORT_LOGGING_LEVEL_WARNING,
                    ENVIRONMENT_NAME.cstr.getPointer(this),
                    envVar.ptr,
                ),
            )
            requireNotNull(envVar.value) { "ONNX Runtime 环境创建失败" }
        }

    /** CPU 张量内存描述，所有推理共用。 */
    private val memoryInfo: CPointer<OrtMemoryInfo> =
        memScoped {
            val infoVar = alloc<CPointerVar<OrtMemoryInfo>>()
            api.check(api.pointed.CreateCpuMemoryInfo!!(OrtArenaAllocator, OrtMemTypeDefault, infoVar.ptr))
            requireNotNull(infoVar.value) { "ONNX Runtime 内存描述创建失败" }
        }

    /** 每段模型只创建一个线程安全 Session，由 [lock] 保护。 */
    private val sessions = mutableMapOf<PpOcrModel, CPointer<OrtSession>>()

    /** 保护 Session 表、借出计数与关闭状态；随进程存续，不释放。 */
    private val mutex =
        nativeHeap.alloc<pthread_mutex_t>().also { created -> pthread_mutex_init(created.ptr, null) }

    /** 正在使用 Session 的推理数量。 */
    private var activeRunCount = 0

    /** 是否已请求关闭。 */
    private var isClosed = false

    override fun close() {
        synchronized {
            isClosed = true
            if (activeRunCount == 0) releaseAll()
        }
    }

    override fun run(
        model: PpOcrModel,
        input: FloatArray,
        inputShape: IntArray,
    ): OnnxTensorData =
        runOutput(model, input, inputShape) { data, shape, elementCount ->
            val values = FloatArray(elementCount)
            if (elementCount > 0) {
                values.usePinned { pinned ->
                    memcpy(pinned.addressOf(0), data, (elementCount * FLOAT_BYTE_COUNT).toULong())
                }
            }
            OnnxTensorData(values, shape)
        }

    /** 在输出缓冲区内逐时间步取最大类别（由 cinterop 中按 -O2 编译的 C 函数完成），避免复制完整文字概率张量。 */
    override fun runCtc(
        model: PpOcrModel,
        input: FloatArray,
        inputShape: IntArray,
    ): PpOcrCtcOutput =
        runOutput(model, input, inputShape) { data, shape, elementCount ->
            require(shape.size == CTC_OUTPUT_RANK && shape.first() == CTC_BATCH_SIZE) {
                "鸿蒙识别输出必须是单批次三维张量"
            }
            val classCount = shape.last()
            require(classCount > 0 && elementCount % classCount == 0) { "鸿蒙识别输出元素数量无效" }
            val timeSteps = elementCount / classCount
            val classIndices = IntArray(timeSteps)
            val scores = FloatArray(timeSteps)
            if (timeSteps > 0) {
                classIndices.usePinned { indices ->
                    scores.usePinned { best ->
                        winlottery_argmax_rows(data, timeSteps, classCount, indices.addressOf(0), best.addressOf(0))
                    }
                }
            }
            PpOcrCtcOutput(classIndices, scores, classCount)
        }

    /** 执行单输入、单输出 Float 模型，在输出张量释放前完成转换。 */
    private fun <T> runOutput(
        model: PpOcrModel,
        input: FloatArray,
        inputShape: IntArray,
        transform: (data: CPointer<FloatVar>, shape: IntArray, elementCount: Int) -> T,
    ): T {
        val session = acquireSession(model)
        try {
            return memScoped {
                input.usePinned { pinned ->
                    val shape = allocArray<LongVar>(inputShape.size) { index -> value = inputShape[index].toLong() }
                    val inputValue = alloc<CPointerVar<OrtValue>>()
                    api.check(
                        api.pointed.CreateTensorWithDataAsOrtValue!!(
                            memoryInfo,
                            pinned.addressOf(0),
                            (input.size * FLOAT_BYTE_COUNT).toULong(),
                            shape,
                            inputShape.size.toULong(),
                            ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT,
                            inputValue.ptr,
                        ),
                    )
                    try {
                        val output = runSession(session, model, inputValue.value)
                        try {
                            readOutput(output, transform)
                        } finally {
                            api.pointed.ReleaseValue!!(output)
                        }
                    } finally {
                        api.pointed.ReleaseValue!!(inputValue.value)
                    }
                }
            }
        } finally {
            releaseSession()
        }
    }

    /** 调用 Session 并返回唯一输出。 */
    private fun MemScope.runSession(
        session: CPointer<OrtSession>,
        model: PpOcrModel,
        input: CPointer<OrtValue>?,
    ): CPointer<OrtValue> {
        val inputNames = allocArrayOf(model.inputName.cstr.getPointer(this))
        val outputNames = allocArrayOf(model.outputName.cstr.getPointer(this))
        val inputs = allocArrayOf(input)
        val outputs = allocArray<CPointerVar<OrtValue>>(1)
        api.check(api.pointed.Run!!(session, null, inputNames, inputs, 1u, outputNames, 1u, outputs))
        return requireNotNull(outputs[0]) { "ONNX 输出缺失" }
    }

    /** 读取输出张量的形状与 Float 数据。 */
    private fun <T> MemScope.readOutput(
        output: CPointer<OrtValue>,
        transform: (data: CPointer<FloatVar>, shape: IntArray, elementCount: Int) -> T,
    ): T {
        val infoVar = alloc<CPointerVar<OrtTensorTypeAndShapeInfo>>()
        api.check(api.pointed.GetTensorTypeAndShape!!(output, infoVar.ptr))
        val info = requireNotNull(infoVar.value) { "ONNX 输出类型错误" }
        val shape: IntArray
        val elementCount: Int
        try {
            val rank = alloc<platform.posix.size_tVar>()
            api.check(api.pointed.GetDimensionsCount!!(info, rank.ptr))
            val dimensions = allocArray<LongVar>(rank.value.toInt())
            api.check(api.pointed.GetDimensions!!(info, dimensions, rank.value))
            shape = IntArray(rank.value.toInt()) { index -> dimensions[index].toInt() }
            val count = alloc<platform.posix.size_tVar>()
            api.check(api.pointed.GetTensorShapeElementCount!!(info, count.ptr))
            elementCount = count.value.toInt()
        } finally {
            api.pointed.ReleaseTensorTypeAndShapeInfo!!(info)
        }
        val dataVar = alloc<COpaquePointerVar>()
        api.check(api.pointed.GetTensorMutableData!!(output, dataVar.ptr))
        val data = requireNotNull(dataVar.value) { "ONNX 输出数据缺失" }.reinterpret<FloatVar>()
        return transform(data, shape, elementCount)
    }

    /** 登记一次推理并返回对应 Session；已关闭时失败，由共享识别流程转换为识别失败。 */
    private fun acquireSession(model: PpOcrModel): CPointer<OrtSession> =
        synchronized {
            check(!isClosed) { "本地识别会话已关闭" }
            val session = sessions.getOrPut(model) { createSession(model) }
            activeRunCount += 1
            session
        }

    /** 结束一次推理；关闭请求在等待时由最后一次推理释放资源。 */
    private fun releaseSession() {
        synchronized {
            activeRunCount -= 1
            if (isClosed && activeRunCount == 0) releaseAll()
        }
    }

    /** 从已核对的模型字节创建 Session。 */
    private fun createSession(model: PpOcrModel): CPointer<OrtSession> {
        val bytes = resources.readVerifiedModel(model)
        return memScoped {
            val optionsVar = alloc<CPointerVar<OrtSessionOptions>>()
            api.check(api.pointed.CreateSessionOptions!!(optionsVar.ptr))
            val options = requireNotNull(optionsVar.value) { "ONNX Session 参数创建失败" }
            try {
                api.check(api.pointed.SetIntraOpNumThreads!!(options, INTRA_OP_THREAD_COUNT))
                // 识别宽度持续变化，关闭形状相关的内存模式缓存，避免持有无收益的计划。
                api.check(api.pointed.DisableMemPattern!!(options))
                // 复用百余次推理的本地分配，减少频繁申请与释放张量内存的耗时。
                api.check(api.pointed.EnableCpuMemArena!!(options))
                val sessionVar = alloc<CPointerVar<OrtSession>>()
                bytes.usePinned { pinned ->
                    api.check(
                        api.pointed.CreateSessionFromArray!!(
                            environment,
                            pinned.addressOf(0),
                            bytes.size.toULong(),
                            options,
                            sessionVar.ptr,
                        ),
                    )
                }
                requireNotNull(sessionVar.value) { "ONNX Session 创建失败" }
            } finally {
                api.pointed.ReleaseSessionOptions!!(options)
            }
        }
    }

    /** 释放全部 Session；环境与内存描述随进程存续。 */
    private fun releaseAll() {
        sessions.values.forEach { session -> api.pointed.ReleaseSession!!(session) }
        sessions.clear()
    }

    /** 在互斥锁内执行；首次创建 Session 需要读取并核对模型，可能持续数秒。 */
    private inline fun <T> synchronized(block: () -> T): T {
        pthread_mutex_lock(mutex.ptr)
        try {
            return block()
        } finally {
            pthread_mutex_unlock(mutex.ptr)
        }
    }

    /** 移动端 CPU Session 固定参数。 */
    private companion object {
        /** 与 Android 相同的算子内线程数。 */
        const val INTRA_OP_THREAD_COUNT = 4

        /** ONNX Runtime 日志标识。 */
        const val ENVIRONMENT_NAME = "WinLottery"

        /** Float32 字节数。 */
        const val FLOAT_BYTE_COUNT = 4

        /** 文字识别模型输出固定为三维张量。 */
        const val CTC_OUTPUT_RANK = 3

        /** 当前识别调用固定只传入一张裁图。 */
        const val CTC_BATCH_SIZE = 1
    }
}
