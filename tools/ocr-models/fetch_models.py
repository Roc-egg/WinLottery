#!/usr/bin/env python3
"""下载或校验随应用分发的 OCR 模型与字典。

全部文件取自 PaddlePaddle 官方发布的固定修订：三个模型来自官方 Hugging Face 仓库的 `inference.onnx`，
字典来自 PaddleOCR 仓库，并与识别模型 `inference.yml` 内嵌的字符表逐项一致。
方向分类模型和字典按原样分发；检测与识别模型按 ADR-040 只做一项确定性转换：
元素数不少于 1024 的 float32 权重改存 float16，并在图的最前面插入 Cast 节点，
ONNX Runtime 加载时把它们常量折叠回 float32，推理计算与官方模型相同，文件约减半。
不做训练、量化计算、剪枝或字符表裁剪。下载时先核对官方文件，再转换并核对转换结果。
只使用 Python 标准库，可在 CI 中直接运行。

用法：
  python3 -I tools/ocr-models/fetch_models.py           # 下载官方文件、转换并校验，写入资源目录
  python3 -I tools/ocr-models/fetch_models.py --verify  # 只校验仓库中已提交的文件，不联网
"""

import argparse
import hashlib
import os
import pathlib
import struct
import sys
import tempfile
import urllib.request

PROJECT_ROOT = pathlib.Path(__file__).resolve().parents[2]

# 与 PpOcrResourceLocks.kt 中的资源锁保持一致。
RESOURCE_DIRECTORY = (
    PROJECT_ROOT / "shared/recognition/src/commonMain/resources/roc/win/lottery/recognition/models/ppocr"
)

# 资源文件名、官方来源、官方文件与分发文件的字节数和 SHA-256；许可证均为 Apache-2.0。
# 带 `upstream` 的资源会做 float16 权重转换，`byteCount`/`sha256` 锁定转换结果。
RESOURCES = [
    {
        "file": "detection.onnx",
        "component": "PP-OCRv6_small_det",
        "url": "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_det_onnx/resolve/"
        "28fe5895c24fd108c19eb3e8479f4ab385fbfc62/inference.onnx",
        "upstream": {
            "byteCount": 9_880_512,
            "sha256": "d73e0058b7a8086bbd57f3d10b8bcd4ff95363f67e06e2762b5e814fe9c9410e",
        },
        "byteCount": 5_015_840,
        "sha256": "8794ecdfce7c638b9f8a170a86671027d877fb38010c002c60083d5ef6e88a86",
    },
    {
        "file": "orientation.onnx",
        "component": "PP-LCNet_x0_25_textline_ori",
        "url": "https://huggingface.co/PaddlePaddle/PP-LCNet_x0_25_textline_ori_onnx/resolve/"
        "aea1f18d97338aaf84b463f90192f2820524a00a/inference.onnx",
        "byteCount": 1_019_454,
        "sha256": "94a6a0a0425f2b5f08b5df72086f2d72abe40f1d22f6d12d2cd83674f11f2ff3",
    },
    {
        "file": "recognition.onnx",
        "component": "PP-OCRv6_small_rec",
        "url": "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/"
        "b8f84f0b80c529de40b4fbb3544b84fa7233a513/inference.onnx",
        "upstream": {
            "byteCount": 21_159_378,
            "sha256": "5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634",
        },
        "byteCount": 10_670_158,
        "sha256": "ffc87dc8ef4aae849a275e44b6f411595faeaa84763f68e051c2f50faa07b9a2",
    },
    {
        "file": "characters.txt",
        "component": "ppocrv6_dict.txt",
        "url": "https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/"
        "b03f46425e8ff4442b268ce449e3eef758146cd4/ppocr/utils/dict/ppocrv6_dict.txt",
        "byteCount": 74_947,
        "sha256": "b5f2bfe2bdd9448429e3e82b51c789775d9b42f2403d082b00662eb77e401c5d",
    },
]

# ---------- float16 权重转换：直接读写 ONNX 的 protobuf 线格式 ----------

# 元素数不少于该值的 float32 权重才转换；偏置、归一化参数等小张量保持原样。
FP16_MIN_ELEMENTS = 1024
FP16_NAME_SUFFIX = "__fp16"
CAST_NAME_SUFFIX = "__cast"
ONNX_FLOAT, ONNX_FLOAT16 = 1, 10
ATTRIBUTE_TYPE_INT = 2
CHUNK_ELEMENTS = 1 << 16


def _read_varint(data, position):
    result = shift = 0
    while True:
        byte = data[position]
        position += 1
        result |= (byte & 0x7F) << shift
        if byte < 0x80:
            return result, position
        shift += 7


def _varint(value):
    out = bytearray()
    while True:
        byte, value = value & 0x7F, value >> 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def _fields(data):
    """逐个返回 (字段号, 线型, 值, 字段原始字节)；长度分隔字段的值是内容本身。"""
    position = 0
    while position < len(data):
        start = position
        key, position = _read_varint(data, position)
        number, wire = key >> 3, key & 7
        if wire == 0:
            value, position = _read_varint(data, position)
        elif wire == 1:
            value, position = data[position:position + 8], position + 8
        elif wire == 2:
            length, position = _read_varint(data, position)
            value, position = data[position:position + length], position + length
        elif wire == 5:
            value, position = data[position:position + 4], position + 4
        else:
            raise ValueError(f"不支持的 protobuf 线型 {wire}")
        yield number, wire, value, data[start:position]


def _bytes_field(number, payload):
    return _varint(number << 3 | 2) + _varint(len(payload)) + bytes(payload)


def _varint_field(number, value):
    return _varint(number << 3) + _varint(value)


def _to_half(float32_bytes):
    """小端 float32 序列按就近舍入转成 float16；超出 float16 范围时拒绝转换。"""
    count = len(float32_bytes) // 4
    out = bytearray()
    for offset in range(0, count, CHUNK_ELEMENTS):
        n = min(CHUNK_ELEMENTS, count - offset)
        values = struct.unpack_from(f"<{n}f", float32_bytes, offset * 4)
        try:
            out += struct.pack(f"<{n}e", *values)
        except OverflowError as error:
            raise ValueError("权重超出 float16 表示范围，不能转换") from error
    return bytes(out)


def _convert_tensor(tensor):
    """TensorProto 需要转换时返回 (新权重, Cast 节点, 原名)，否则返回 None。"""
    dims, data_type, name, raw, packed_floats, unsupported = [], None, None, None, None, []
    for number, wire, value, _ in _fields(tensor):
        if number == 1:
            if wire == 2:
                position = 0
                while position < len(value):
                    dim, position = _read_varint(value, position)
                    dims.append(dim)
            else:
                dims.append(value)
        elif number == 2:
            data_type = value
        elif number == 8:
            name = bytes(value).decode("utf-8")
        elif number == 9:
            raw = bytes(value)
        elif number == 4 and wire == 2:
            packed_floats = bytes(value)
        else:
            unsupported.append(number)
    if data_type != ONNX_FLOAT:
        return None
    count = 1
    for dim in dims:
        count *= dim
    if count < FP16_MIN_ELEMENTS:
        return None
    if unsupported or name is None:
        raise ValueError(f"权重 {name} 含有不支持的字段 {unsupported}")
    if name.endswith(FP16_NAME_SUFFIX):
        raise ValueError("模型已经转换过")
    data = raw if raw is not None else packed_floats
    if data is None or len(data) != count * 4:
        raise ValueError(f"权重 {name} 的数据长度与形状不符")
    half_name = (name + FP16_NAME_SUFFIX).encode("utf-8")
    tensor_bytes = (b"".join(_varint_field(1, dim) for dim in dims) + _varint_field(2, ONNX_FLOAT16)
                    + _bytes_field(8, half_name) + _bytes_field(9, _to_half(data)))
    attribute = _bytes_field(1, b"to") + _varint_field(3, ONNX_FLOAT) + _varint_field(20, ATTRIBUTE_TYPE_INT)
    cast = (_bytes_field(1, half_name) + _bytes_field(2, name.encode("utf-8"))
            + _bytes_field(3, (name + CAST_NAME_SUFFIX).encode("utf-8")) + _bytes_field(4, b"Cast")
            + _bytes_field(5, attribute))
    return tensor_bytes, cast, name


def _convert_graph(graph):
    inputs = set()
    for number, _, value, _ in _fields(graph):
        if number == 11:
            inputs.update(bytes(v).decode("utf-8") for n, _, v, _ in _fields(value) if n == 1)
    casts, body = [], []
    for number, _, value, field in _fields(graph):
        converted = _convert_tensor(value) if number == 5 else None
        if converted is None:
            body.append(bytes(field))
            continue
        tensor_bytes, cast, name = converted
        if name in inputs:
            raise ValueError(f"权重 {name} 同时是图输入，不能改名")
        body.append(_bytes_field(5, tensor_bytes))
        casts.append(_bytes_field(1, cast))
    if not casts:
        raise ValueError("模型中没有可转换的 float32 权重")
    # Cast 节点放在全部原有节点之前，保持节点的拓扑顺序
    return b"".join(casts + body)


def convert_fp16_weights(model):
    """输入官方 ONNX 模型字节，返回权重改存 float16 的模型字节；同一输入总得到同一输出。"""
    model = memoryview(model)
    return b"".join(_bytes_field(7, _convert_graph(value)) if number == 7 else bytes(field)
                    for number, _, value, field in _fields(model))


# ---------- 下载与校验 ----------

def sha256_file(path):
    """流式计算文件 SHA-256。"""
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def verify(path, lock, label):
    """核对字节数和 SHA-256，不一致时抛出异常。"""
    size = path.stat().st_size
    if size != lock["byteCount"]:
        raise ValueError(f"{label} 字节数不一致: expected={lock['byteCount']}, actual={size}")
    actual = sha256_file(path)
    if actual != lock["sha256"]:
        raise ValueError(f"{label} SHA-256 不一致: expected={lock['sha256']}, actual={actual}")


def download(resource, destination):
    """下载到同目录临时文件，核对官方文件、按需转换并核对分发文件后原子替换。"""
    destination.parent.mkdir(parents=True, exist_ok=True)
    descriptor, temporary_name = tempfile.mkstemp(prefix=f".{resource['file']}.", dir=destination.parent)
    temporary = pathlib.Path(temporary_name)
    try:
        with os.fdopen(descriptor, "wb") as output, urllib.request.urlopen(resource["url"], timeout=120) as response:
            for chunk in iter(lambda: response.read(1024 * 1024), b""):
                output.write(chunk)
        upstream = resource.get("upstream")
        if upstream:
            verify(temporary, upstream, f"{resource['file']}（官方文件）")
            temporary.write_bytes(convert_fp16_weights(temporary.read_bytes()))
        verify(temporary, resource, resource["file"])
        os.replace(temporary, destination)
    finally:
        temporary.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--verify", action="store_true", help="只校验仓库中已提交的文件，不联网")
    parser.add_argument("--output-dir", type=pathlib.Path, default=RESOURCE_DIRECTORY, help="资源目录")
    arguments = parser.parse_args()
    for resource in RESOURCES:
        destination = arguments.output_dir / resource["file"]
        if not arguments.verify:
            download(resource, destination)
        verify(destination, resource, resource["file"])
        print(f"{resource['file']} 校验通过: {resource['component']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
