@file:OptIn(ExperimentalForeignApi::class)

package roc.win.lottery.persistence

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.MemScope
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.set
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_DeleteKeyItem
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_FinishSession
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_GenerateKeyItem
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_InitSession
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_IsKeyItemExist
import platform.UniversalKeystoreKit.HuksParamSetApi.OH_Huks_AddParams
import platform.UniversalKeystoreKit.HuksParamSetApi.OH_Huks_BuildParamSet
import platform.UniversalKeystoreKit.HuksParamSetApi.OH_Huks_FreeParamSet
import platform.UniversalKeystoreKit.HuksParamSetApi.OH_Huks_InitParamSet
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_AES_KEY_SIZE_256
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_ALG_AES
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_ERR_CODE_ITEM_NOT_EXIST
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_KEY_PURPOSE_DECRYPT
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_KEY_PURPOSE_ENCRYPT
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_MODE_GCM
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_PADDING_NONE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_SUCCESS
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_AE_TAG
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_ALGORITHM
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_ASSOCIATED_DATA
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_BLOCK_MODE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_KEY_SIZE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_NONCE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_PADDING
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_PURPOSE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_Blob
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_Param
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_ParamSet
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_Result

/**
 * 用鸿蒙通用密钥库（HUKS）中不可导出的 AES-256-GCM 密钥加解密小段数据，作用与 Android Keystore 相同。
 *
 * 密钥随应用卸载删除；密文格式为 12 字节随机 nonce、密文与 16 字节认证标签依次拼接，
 * 附加认证数据固定为 [associatedData]，换用途的密文无法互相解密。
 *
 * @property keyAlias 密钥库中的密钥别名。
 * @property associatedData 绑定用途的附加认证数据。
 */
internal class OhosHuksCipher(
    private val keyAlias: String,
    private val associatedData: ByteArray,
) {
    /** 加密明文，必要时先生成密钥；失败时抛出异常。 */
    fun encrypt(plain: ByteArray): ByteArray {
        ensureKey()
        val nonce = secureRandomBytes(NONCE_BYTES)
        val output = ByteArray(plain.size + TAG_BYTES)
        val written =
            memScoped {
                val parameters = cipherParameters(OH_HUKS_KEY_PURPOSE_ENCRYPT, nonce, tag = null)
                runSession(parameters, plain, output)
            }
        check(written == output.size) { "加密输出长度异常" }
        return nonce + output
    }

    /** 解密 [encrypt] 生成的数据；密钥不存在、数据损坏或被篡改时抛出异常。 */
    fun decrypt(sealed: ByteArray): ByteArray {
        require(sealed.size >= NONCE_BYTES + TAG_BYTES) { "密文长度不足" }
        val nonce = sealed.copyOfRange(0, NONCE_BYTES)
        val cipher = sealed.copyOfRange(NONCE_BYTES, sealed.size - TAG_BYTES)
        val tag = sealed.copyOfRange(sealed.size - TAG_BYTES, sealed.size)
        val output = ByteArray(cipher.size)
        val written =
            memScoped {
                val parameters = cipherParameters(OH_HUKS_KEY_PURPOSE_DECRYPT, nonce, tag)
                runSession(parameters, cipher, output)
            }
        check(written == output.size) { "解密输出长度异常" }
        return output
    }

    /** 删除密钥；密钥不存在时视为成功。 */
    fun deleteKey() {
        memScoped {
            OH_Huks_DeleteKeyItem(aliasBlob(), null)
        }
    }

    /** 密钥不存在时生成不可导出的 AES-256-GCM 密钥。 */
    private fun ensureKey() {
        memScoped {
            val alias = aliasBlob()
            val exists = OH_Huks_IsKeyItemExist(alias, null).errorCode()
            if (exists == OH_HUKS_SUCCESS.toInt()) return
            check(exists == OH_HUKS_ERR_CODE_ITEM_NOT_EXIST.toInt()) { "无法查询密钥" }
            val parameters =
                buildParameterSet(
                    listOf(
                        UIntParameter(OH_HUKS_TAG_ALGORITHM, OH_HUKS_ALG_AES),
                        UIntParameter(OH_HUKS_TAG_PURPOSE, OH_HUKS_KEY_PURPOSE_ENCRYPT or OH_HUKS_KEY_PURPOSE_DECRYPT),
                        UIntParameter(OH_HUKS_TAG_KEY_SIZE, OH_HUKS_AES_KEY_SIZE_256),
                        UIntParameter(OH_HUKS_TAG_PADDING, OH_HUKS_PADDING_NONE),
                        UIntParameter(OH_HUKS_TAG_BLOCK_MODE, OH_HUKS_MODE_GCM),
                    ),
                )
            try {
                check(OH_Huks_GenerateKeyItem(alias, parameters.value, null).errorCode() == OH_HUKS_SUCCESS.toInt()) {
                    "无法生成密钥"
                }
            } finally {
                OH_Huks_FreeParamSet(parameters.ptr)
            }
        }
    }

    /** 构造一次 GCM 加密或解密所需的参数集。 */
    private fun MemScope.cipherParameters(
        purpose: UInt,
        nonce: ByteArray,
        tag: ByteArray?,
    ): CPointerVar<OH_Huks_ParamSet> =
        buildParameterSet(
            buildList {
                add(UIntParameter(OH_HUKS_TAG_ALGORITHM, OH_HUKS_ALG_AES))
                add(UIntParameter(OH_HUKS_TAG_PURPOSE, purpose))
                add(UIntParameter(OH_HUKS_TAG_KEY_SIZE, OH_HUKS_AES_KEY_SIZE_256))
                add(UIntParameter(OH_HUKS_TAG_PADDING, OH_HUKS_PADDING_NONE))
                add(UIntParameter(OH_HUKS_TAG_BLOCK_MODE, OH_HUKS_MODE_GCM))
                add(BlobParameter(OH_HUKS_TAG_ASSOCIATED_DATA, associatedData))
                add(BlobParameter(OH_HUKS_TAG_NONCE, nonce))
                tag?.let { add(BlobParameter(OH_HUKS_TAG_AE_TAG, it)) }
            },
        )

    /** 以单次会话处理全部输入，返回写入 [output] 的字节数；参数集在结束后释放。 */
    private fun MemScope.runSession(
        parameters: CPointerVar<OH_Huks_ParamSet>,
        input: ByteArray,
        output: ByteArray,
    ): Int {
        try {
            val handle = blob(ByteArray(Long.SIZE_BYTES))
            check(
                OH_Huks_InitSession(aliasBlob(), parameters.value, handle, null).errorCode() == OH_HUKS_SUCCESS.toInt(),
            ) {
                "无法开始密钥会话"
            }
            val inData = blob(input)
            val outBuffer = allocArray<UByteVar>(output.size.coerceAtLeast(1))
            val outData = alloc<OH_Huks_Blob>()
            outData.size = output.size.toUInt()
            outData.data = outBuffer
            check(
                OH_Huks_FinishSession(handle, parameters.value, inData, outData.ptr).errorCode() ==
                    OH_HUKS_SUCCESS.toInt(),
            ) { "密钥会话处理失败" }
            val written = outData.size.toInt()
            check(written <= output.size) { "密钥会话输出越界" }
            outBuffer.readBytes(written).copyInto(output)
            return written
        } finally {
            OH_Huks_FreeParamSet(parameters.ptr)
        }
    }

    /** 把参数逐个写入原生数组并构造参数集；调用方负责释放。 */
    private fun MemScope.buildParameterSet(parameters: List<HuksParameter>): CPointerVar<OH_Huks_ParamSet> {
        val nativeParameters = allocArray<OH_Huks_Param>(parameters.size)
        parameters.forEachIndexed { index, parameter ->
            val target = nativeParameters[index]
            target.tag = parameter.tag
            when (parameter) {
                is UIntParameter -> {
                    target.uint32Param = parameter.value
                }

                is BlobParameter -> {
                    target.blob.size = parameter.value.size.toUInt()
                    target.blob.data = nativeBytes(parameter.value)
                }
            }
        }
        val parameterSet = alloc<CPointerVar<OH_Huks_ParamSet>>()
        check(OH_Huks_InitParamSet(parameterSet.ptr).errorCode() == OH_HUKS_SUCCESS.toInt()) { "无法创建参数集" }
        val added = OH_Huks_AddParams(parameterSet.value, nativeParameters, parameters.size.toUInt()).errorCode()
        val built = if (added == OH_HUKS_SUCCESS.toInt()) OH_Huks_BuildParamSet(parameterSet.ptr).errorCode() else added
        if (built != OH_HUKS_SUCCESS.toInt()) {
            OH_Huks_FreeParamSet(parameterSet.ptr)
            error("无法构造参数集")
        }
        return parameterSet
    }

    /** 密钥别名对应的二进制块。 */
    private fun MemScope.aliasBlob(): CPointer<OH_Huks_Blob> = blob(keyAlias.encodeToByteArray())

    /** 把字节复制到本作用域内的原生内存，并包装为 HUKS 二进制块。 */
    private fun MemScope.blob(bytes: ByteArray): CPointer<OH_Huks_Blob> {
        val result = alloc<OH_Huks_Blob>()
        result.size = bytes.size.toUInt()
        result.data = nativeBytes(bytes)
        return result.ptr
    }

    /** 把字节复制到本作用域内的原生内存。 */
    private fun MemScope.nativeBytes(bytes: ByteArray): CPointer<UByteVar> {
        val buffer = allocArray<UByteVar>(bytes.size.coerceAtLeast(1))
        bytes.forEachIndexed { index, byte -> buffer[index] = byte.toUByte() }
        return buffer
    }

    /** 一个 HUKS 参数。 */
    private sealed interface HuksParameter {
        /** 参数标签。 */
        val tag: UInt
    }

    /** 无符号整数参数。 */
    private data class UIntParameter(
        override val tag: UInt,
        val value: UInt,
    ) : HuksParameter

    /** 二进制块参数。 */
    private class BlobParameter(
        override val tag: UInt,
        val value: ByteArray,
    ) : HuksParameter

    /** GCM 参数长度。 */
    private companion object {
        /** GCM 推荐的 12 字节 nonce。 */
        const val NONCE_BYTES = 12

        /** GCM 认证标签长度。 */
        const val TAG_BYTES = 16
    }
}

/** 取出 HUKS 调用结果中的错误码。 */
private fun CValue<OH_Huks_Result>.errorCode(): Int = useContents { errorCode }

/** 从系统随机源读取指定字节数。 */
private fun secureRandomBytes(count: Int): ByteArray {
    val bytes = FileSystem.SYSTEM.read("/dev/urandom".toPath()) { readByteArray(count.toLong()) }
    check(bytes.size == count) { "随机数长度不足" }
    return bytes
}
