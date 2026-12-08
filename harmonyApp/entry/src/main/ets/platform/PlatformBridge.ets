import { common, Want } from '@kit.AbilityKit';
import { BusinessError, deviceInfo } from '@kit.BasicServicesKit';
import { camera, cameraPicker } from '@kit.CameraKit';
import { fileIo, fileUri, picker } from '@kit.CoreFileKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { pdfService } from '@kit.PDFKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import nativeApi from 'libentry.so';

const DOMAIN = 0x0000;
const TAG = 'WinLottery';

/** 与 Kotlin OhosPlatformActions 一致的操作名。 */
const PICK_IMAGE = 'pickImage';
const TAKE_PHOTO = 'takePhoto';
const IMPORT_TICKET_RECORDS = 'importTicketRecords';
const EXPORT_TICKET_RECORDS = 'exportTicketRecords';
const EXTRACT_PDF_TEXT = 'extractPdfText';
const OPEN_URL = 'openUrl';

/** 与 Kotlin TICKET_RECORD_EXPORT_EXTENSION 一致的逻辑票据包扩展名。 */
const TICKET_RECORD_EXTENSION = '.wltickets.json';

/** PdfPage.getTextContent 自 API 23 起提供。 */
const PDF_TEXT_MIN_API = 23;

/** 分块复制文件时每次读取的字节数。 */
const COPY_CHUNK_BYTES = 64 * 1024;

const SUCCESS = 'success';
const CANCELLED = 'cancelled';
const FAILURE_PREFIX = 'failure:';

/** 导入逻辑票据包请求：所选文件复制到 destination，最多 maxBytes 字节。 */
interface ImportTicketRecordsRequest {
  destination: string;
  maxBytes: number;
}

/** 导出逻辑票据包请求：把 source 写到用户选择的位置，建议文件名为 fileName。 */
interface ExportTicketRecordsRequest {
  source: string;
  fileName: string;
}

/** 回传给 Kotlin 的 PDF 文本层与结构信息。 */
interface PdfTextResult {
  text: string;
  pageCount: number;
  producer: string;
  rotation: number;
  encrypted: boolean;
}

/**
 * 注册 Kotlin 请求系统能力的处理函数。
 *
 * 系统图片选择器、系统相机与系统文件选择器都不需要应用申请权限；结果文件写到 Kotlin 指定的沙箱路径，
 * 转正、缩放、重新编码与内容校验由 Kotlin 完成。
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

/** 按操作名分发请求；argument 为沙箱路径或 JSON 参数。 */
async function handleRequest(context: common.UIAbilityContext, action: string, argument: string): Promise<string> {
  if (action === PICK_IMAGE) {
    return pickImage(argument);
  }
  if (action === TAKE_PHOTO) {
    return takePhoto(context, argument);
  }
  if (action === IMPORT_TICKET_RECORDS) {
    return importTicketRecords(context, JSON.parse(argument) as ImportTicketRecordsRequest);
  }
  if (action === EXPORT_TICKET_RECORDS) {
    return exportTicketRecords(context, JSON.parse(argument) as ExportTicketRecordsRequest);
  }
  if (action === EXTRACT_PDF_TEXT) {
    return extractPdfText(argument);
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

/** 用系统文件选择器选一个逻辑票据包，最多复制 maxBytes 字节到沙箱，结果带回文件名供 Kotlin 校验。 */
async function importTicketRecords(context: common.UIAbilityContext, request: ImportTicketRecordsRequest): Promise<string> {
  const options = new picker.DocumentSelectOptions();
  options.maxSelectNumber = 1;
  options.fileSuffixFilters = ['.json'];
  const uris = await new picker.DocumentViewPicker(context).select(options);
  if (uris.length === 0) {
    return CANCELLED;
  }
  const fileName = new fileUri.FileUri(uris[0]).name;
  if (!fileName.endsWith(TICKET_RECORD_EXTENSION)) {
    return FAILURE_PREFIX + '请选择 .wltickets.json 逻辑票据包';
  }
  const source = fileIo.openSync(uris[0], fileIo.OpenMode.READ_ONLY);
  try {
    const target = fileIo.openSync(request.destination,
      fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC | fileIo.OpenMode.WRITE_ONLY);
    try {
      copyAtMost(source.fd, target.fd, request.maxBytes);
    } finally {
      fileIo.closeSync(target);
    }
  } finally {
    fileIo.closeSync(source);
  }
  return SUCCESS + ':' + fileName;
}

/** 用系统保存选择器选择位置，把沙箱中的逻辑票据包完整覆盖写入。 */
async function exportTicketRecords(context: common.UIAbilityContext, request: ExportTicketRecordsRequest): Promise<string> {
  const options = new picker.DocumentSaveOptions();
  options.newFileNames = [request.fileName];
  const uris = await new picker.DocumentViewPicker(context).save(options);
  if (uris.length === 0) {
    return CANCELLED;
  }
  const source = fileIo.openSync(request.source, fileIo.OpenMode.READ_ONLY);
  try {
    const target = fileIo.openSync(uris[0], fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
    try {
      copyAtMost(source.fd, target.fd, Number.MAX_SAFE_INTEGER);
    } finally {
      fileIo.closeSync(target);
    }
  } finally {
    fileIo.closeSync(source);
  }
  return SUCCESS;
}

/** 从 source 分块复制到 target，最多复制 maxBytes 字节。 */
function copyAtMost(source: number, target: number, maxBytes: number): void {
  const buffer = new ArrayBuffer(COPY_CHUNK_BYTES);
  let copied = 0;
  while (copied < maxBytes) {
    const length = Math.min(COPY_CHUNK_BYTES, maxBytes - copied);
    const read = fileIo.readSync(source, buffer, { length: length });
    if (read <= 0) {
      break;
    }
    fileIo.writeSync(target, buffer, { length: read });
    copied += read;
  }
}

/**
 * 用 PDF Kit 读取沙箱中 PDF 的文本层、页数、生成器、首页旋转角度与加密状态，结果为 JSON。
 *
 * 文本按页提取后以换行连接；系统低于 API 23 时没有按页取文本的接口，返回失败，Kotlin 只跳过公告交叉核对。
 */
function extractPdfText(path: string): string {
  if (deviceInfo.sdkApiVersion < PDF_TEXT_MIN_API) {
    return FAILURE_PREFIX + '系统版本不支持读取 PDF 文本';
  }
  const encrypted = new pdfService.PdfDocument().isEncrypted(path);
  const document = new pdfService.PdfDocument();
  if (document.loadDocument(path) !== pdfService.ParseResult.PARSE_SUCCESS) {
    return FAILURE_PREFIX + '无法打开 PDF';
  }
  try {
    const pageCount = document.getPageCount();
    const texts: string[] = [];
    let rotation = 0;
    for (let index = 0; index < pageCount; index++) {
      const page = document.getPage(index);
      try {
        if (index === 0) {
          rotation = page.getRotation();
        }
        texts.push(page.getTextContent());
      } finally {
        page.release();
      }
    }
    const result: PdfTextResult = {
      text: texts.join('\n'),
      pageCount: pageCount,
      producer: document.getMetadata().producer ?? '',
      rotation: rotation,
      encrypted: encrypted
    };
    return SUCCESS + ':' + JSON.stringify(result);
  } finally {
    document.releaseDocument();
  }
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
  if (action === IMPORT_TICKET_RECORDS) {
    return '无法读取所选逻辑票据包';
  }
  if (action === EXPORT_TICKET_RECORDS) {
    return '无法写入所选位置';
  }
  if (action === EXTRACT_PDF_TEXT) {
    return '无法解析 PDF';
  }
  if (action === OPEN_URL) {
    return '无法打开浏览器';
  }
  return '无法读取所选图片';
}
