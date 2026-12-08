#!/usr/bin/env bash
# 在本机从已推送到 origin/main 的提交构建未签名的鸿蒙 Release HAP，并生成 GitHub Release 附件（ADR-044）。
#
# 用法：tools/harmony/package-unsigned-hap.sh <发布标签> [提交，默认 HEAD]
#   例：tools/harmony/package-unsigned-hap.sh v1.3.13 v1.3.13
#
# 产物写到 build/harmony-release/<发布标签>/：
#   WinLottery-<标签>-harmonyos-arm64-unsigned.hap  未签名 HAP，使用者需用自己的华为账号签名后安装
#   WinLottery-<标签>-harmonyos-notices.zip         许可证与第三方声明
#   RELEASE-METADATA-harmonyos.txt                   构建来源与签名状态
#   SHA256SUMS-harmonyos.txt                         以上三个文件的 SHA-256
#
# GitHub 构建机没有鸿蒙 SDK（命令行工具需登录华为账号下载），所以鸿蒙包只能在本机构建后补传到对应 Release。
# 构建在临时 git 工作树中进行，本机 harmonyApp/build-profile.json5 里的签名配置不会进入产物。
# 环境变量 DEVECO_HOME 指向 DevEco Studio 的 Contents 目录，默认 /Applications/DevEco-Studio.app/Contents。
set -euo pipefail

if [[ $# -lt 1 || $# -gt 2 ]]; then
  echo "用法：$0 <发布标签> [提交]" >&2
  exit 2
fi
tag="$1"
ref="${2:-HEAD}"
if [[ ! "$tag" =~ ^v([0-9]+\.[0-9]+\.[0-9]+)$ ]]; then
  echo "发布标签必须是 vX.Y.Z 格式：$tag" >&2
  exit 2
fi
version="${BASH_REMATCH[1]}"

root="$(git rev-parse --show-toplevel)"
commit="$(git -C "$root" rev-parse --verify "${ref}^{commit}")"
# 正常发布从标签提交构建；补传早于鸿蒙接入的版本时允许不同，元数据同时记录两者。
tag_commit=""
if tag_commit="$(git -C "$root" rev-parse --verify --quiet "refs/tags/${tag}^{commit}")"; then
  [[ "$tag_commit" == "$commit" ]] || echo "注意：构建提交 ${commit} 不是标签 ${tag} 的提交 ${tag_commit}" >&2
fi
deveco="${DEVECO_HOME:-/Applications/DevEco-Studio.app/Contents}"
node_bin="$deveco/tools/node/bin"
ohpm="$deveco/tools/ohpm/bin/ohpm"
hvigor="$deveco/tools/hvigor/bin/hvigorw.js"
for tool in "$node_bin/node" "$ohpm" "$hvigor" "$deveco/sdk/default/sdk-pkg.json"; do
  [[ -e "$tool" ]] || { echo "找不到 DevEco Studio 组件：${tool}（可用 DEVECO_HOME 指定）" >&2; exit 1; }
done

# 发布的安装包必须能在 GitHub 上找到对应源码。
if ! git -C "$root" merge-base --is-ancestor "$commit" origin/main; then
  echo "提交 $commit 不在 origin/main 中，请先推送（或 git fetch 后重试）" >&2
  exit 1
fi

work="$(mktemp -d "${TMPDIR:-/tmp}/winlottery-hap.XXXXXX")"
cleanup() {
  git -C "$root" worktree remove --force "$work" >/dev/null 2>&1 || rm -rf "$work"
  git -C "$root" worktree prune
}
trap cleanup EXIT
git -C "$root" worktree add --detach "$work" "$commit" >/dev/null
[[ -f "$root/local.properties" ]] && cp "$root/local.properties" "$work/"

# 鸿蒙版本号必须与其他平台一致，构建号与 Android versionCode 一致。
android_version="$(sed -n 's/^[[:space:]]*versionName = "\([^"]*\)".*/\1/p' "$work/androidApp/build.gradle.kts")"
android_build="$(sed -n 's/^[[:space:]]*versionCode = \([0-9][0-9]*\).*/\1/p' "$work/androidApp/build.gradle.kts")"
harmony_version="$(sed -n 's/^[[:space:]]*"versionName": "\([^"]*\)".*/\1/p' "$work/harmonyApp/AppScope/app.json5")"
harmony_build="$(sed -n 's/^[[:space:]]*"versionCode": \([0-9][0-9]*\).*/\1/p' "$work/harmonyApp/AppScope/app.json5")"
if [[ "$android_version" != "$version" || "$harmony_version" != "$version" ]]; then
  echo "版本号不一致：标签 ${version}，Android ${android_version}，鸿蒙 $harmony_version" >&2
  exit 1
fi
if [[ -z "$android_build" || "$harmony_build" != "$android_build" ]]; then
  echo "构建号不一致：Android ${android_build}，鸿蒙 $harmony_build" >&2
  exit 1
fi

echo "==> 构建鸿蒙 Release 动态库（${commit}）"
(cd "$work" && ./gradlew -PwinLottery.ohos=true :shared:publishReleaseBinariesToHarmonyApp --console=plain -q)

echo "==> 安装 OHPM 依赖并打包 HAP"
export PATH="$node_bin:$PATH" DEVECO_SDK_HOME="$deveco/sdk"
(cd "$work/harmonyApp" && "$ohpm" install --all >/dev/null)
(cd "$work/harmonyApp" && node "$hvigor" --mode module -p module=entry@default -p product=default \
  -p buildMode=release assembleHap --no-daemon >/dev/null)
outputs="$work/harmonyApp/entry/build/default/outputs/default"
hap="$outputs/entry-default-unsigned.hap"
[[ -f "$hap" ]] || { echo "没有生成未签名 HAP" >&2; exit 1; }
[[ ! -e "$outputs/entry-default-signed.hap" ]] || { echo "构建意外生成了签名 HAP" >&2; exit 1; }

echo "==> 校验 HAP"
api_levels="$(python3 -I - "$hap" "$version" "$harmony_build" <<'PY'
import json, struct, sys, zipfile

path, version, build = sys.argv[1], sys.argv[2], int(sys.argv[3])
with zipfile.ZipFile(path) as hap:
    names = set(hap.namelist())
    summary = json.loads(hap.read("pack.info"))["summary"]
required = [
    "libs/arm64-v8a/libkn.so",
    "libs/arm64-v8a/liblibrary.so",
    "resources/rawfile/ppocr/detection.onnx",
    "resources/rawfile/ppocr/recognition.onnx",
    "resources/rawfile/ppocr/orientation.onnx",
    "resources/rawfile/ppocr/characters.txt",
]
missing = [name for name in required if name not in names]
if missing:
    sys.exit(f"HAP 缺少文件：{missing}")
app = summary["app"]
if app["bundleName"] != "roc.win.lottery" or app["version"]["name"] != version or app["version"]["code"] != build:
    sys.exit(f"HAP 包名或版本不符：{app}")
# 签名工具会在中央目录前插入以 <hap sign block> 结尾的签名块。
data = open(path, "rb").read()
end = data.rfind(b"PK\x05\x06")
directory_offset = struct.unpack("<I", data[end + 16:end + 20])[0]
if b"<hap sign block>" in data[max(0, directory_offset - 64):directory_offset]:
    sys.exit("HAP 带有签名块")
levels = summary["modules"][0]["apiVersion"]
print(f'{levels["compatible"]} {levels["target"]}')
PY
)"
read -r compatible_api target_api <<<"$api_levels"

release_dir="$root/build/harmony-release/$tag"
rm -rf "$release_dir"
mkdir -p "$release_dir"
hap_name="WinLottery-${tag}-harmonyos-arm64-unsigned.hap"
notices_name="WinLottery-${tag}-harmonyos-notices.zip"
cp "$hap" "$release_dir/$hap_name"
# 分发二进制时随附本项目许可证、第三方声明和各组件许可证正文。
(cd "$work" && zip -X -q -r "$release_dir/$notices_name" LICENSE NOTICE THIRD_PARTY_NOTICES.md licenses)

sdk_version="$(python3 -I -c 'import json, sys; print(json.load(open(sys.argv[1]))["data"]["version"])' \
  "$deveco/sdk/default/sdk-pkg.json")"
kotlin_version="$(sed -n 's/^kotlin=\(.*\)$/\1/p' "$work/gradle/ohos-versions.properties")"
compose_version="$(sed -n 's/^composeMultiplatform=\(.*\)$/\1/p' "$work/gradle/ohos-versions.properties")"
{
  echo "tag=$tag"
  echo "version=$version"
  echo "build_number=$harmony_build"
  echo "commit=$commit"
  echo "tag_commit=${tag_commit:-none}"
  echo "harmonyos_bundle_name=roc.win.lottery"
  echo "harmonyos_abi=arm64-v8a"
  echo "harmonyos_compatible_api=$compatible_api"
  echo "harmonyos_target_api=$target_api"
  echo "harmonyos_signing=unsigned"
  echo "harmonyos_installation=requires_user_signing"
  echo "harmonyos_build=local"
  echo "harmonyos_sdk=$sdk_version"
  echo "cpf_kmp_cmp_kotlin=$kotlin_version"
  echo "cpf_kmp_cmp_compose=$compose_version"
} >"$release_dir/RELEASE-METADATA-harmonyos.txt"
(
  cd "$release_dir"
  shasum -a 256 "$hap_name" "$notices_name" RELEASE-METADATA-harmonyos.txt >SHA256SUMS-harmonyos.txt
  shasum -a 256 -c SHA256SUMS-harmonyos.txt >/dev/null
)

echo "==> 完成：$release_dir"
ls -l "$release_dir"
echo "把以上四个文件上传到 GitHub Release ${tag}（不覆盖已有附件），并在发布说明中追加鸿蒙安装说明。"
