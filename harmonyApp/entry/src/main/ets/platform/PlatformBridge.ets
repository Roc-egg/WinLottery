import { common, Want } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { camera, cameraPicker } from '@kit.CameraKit';
import { fileIo, fileUri } from '@kit.CoreFileKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import nativeApi from 'libentry.so';

const DOMAIN = 0x0000;
const TAG = 'WinLottery';

/** 与 Kotlin OhosPlatformActions 一致的操作名。 */
const PICK_IMAGE = 'pickImage';
const TAKE_PHOTO = 'takePhoto';
const OPEN_URL = 'openUrl';

const SUCCESS = 'success';
const CANCELLED = 'cancelled';
const FAILURE_PREFIX = 'failure:';

/**
 * 注册 Kotlin 请求系统能力的处理函数。
 *
 * 系统图片选择器与系统相机都不需要应用申请权限；结果文件写到 Kotlin 指定的沙箱路径，
 * 转正、缩放与重新编码由 Kotlin 完成。打开链接只交给系统默认浏览器。
 */
export function registerPlatformBridge(context: common.UIAbilityContext): void {
  nativeApi.registerPlatformBridge((requestId: number, action: string, argument: string) => {
    handleRequest(context, action, argument)
      .then((result: string) => nativeApi.completePlatformRequest(requestId, result))
      .catch((error: BusinessError) => {
        hilog.error(DOMAIN, TAG, 'Platform request %{public}s failed, code %{public}d', action, error?.code ?? -1);
        nativeApi.completePlatformRequest(requestId, FAILURE_PREFIX + failureMessage(action));
      });
  });
}

/** 按操作名分发请求；argument 为沙箱路径或网页地址。 */
async function handleRequest(context: common.UIAbilityContext, action: string, argument: string): Promise<string> {
  if (action === PICK_IMAGE) {
    return pickImage(argument);
  }
  if (action === TAKE_PHOTO) {
    return takePhoto(context, argument);
  }
  if (action === OPEN_URL) {
    return openUrl(context, argument);
  }
  return FAILURE_PREFIX + '不支持的系统操作';
}

/** 用系统图片选择器选一张图，原样复制到沙箱。 */
async function pickImage(destination: string): Promise<string> {
  const options = new photoAccessHelper.PhotoSelectOptions();
  options.MIMEType = photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE;
  options.maxSelectNumber = 1;
  const result = await new photoAccessHelper.PhotoViewPicker().select(options);
  if (result.photoUris.length === 0) {
    return CANCELLED;
  }
  const source = fileIo.openSync(result.photoUris[0], fileIo.OpenMode.READ_ONLY);
  try {
    fileIo.copyFileSync(source.fd, destination);
  } finally {
    fileIo.closeSync(source);
  }
  return SUCCESS;
}

/** 用系统相机拍一张照片，直接保存到沙箱，不写入图库。 */
async function takePhoto(context: common.UIAbilityContext, destination: string): Promise<string> {
  // 系统相机写入已存在的沙箱文件；取消时文件保持为空。
  fileIo.closeSync(fileIo.openSync(destination, fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC | fileIo.OpenMode.WRITE_ONLY));
  const profile: cameraPicker.PickerProfile = {
    cameraPosition: camera.CameraPosition.CAMERA_POSITION_BACK,
    saveUri: fileUri.getUriFromPath(destination)
  };
  const result = await cameraPicker.pick(context, [cameraPicker.PickerMediaType.PHOTO], profile);
  if (result.resultCode !== 0 || fileIo.statSync(destination).size === 0) {
    return CANCELLED;
  }
  return SUCCESS;
}

/** 用系统默认浏览器打开 https 地址；只匹配声明了浏览能力的应用，不弹出其他应用。 */
async function openUrl(context: common.UIAbilityContext, url: string): Promise<string> {
  if (!url.startsWith('https://')) {
    return FAILURE_PREFIX + '只能打开 https 地址';
  }
  const want: Want = {
    action: 'ohos.want.action.viewData',
    entities: ['entity.system.browsable'],
    uri: url
  };
  await context.startAbility(want);
  return SUCCESS;
}

function failureMessage(action: string): string {
  if (action === TAKE_PHOTO) {
    return '无法打开系统相机';
  }
  if (action === OPEN_URL) {
    return '无法打开浏览器';
  }
  return '无法读取所选图片';
}
