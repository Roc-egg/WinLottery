package roc.win.lottery.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 应用用到的 Lucide 图标，路径逐条取自 `com.composables:icons-lucide:1.1.0` 生成的 ImageVector。
 *
 * 该库没有鸿蒙构件，这里只保留用到的图标，五个平台共用同一份路径；绘制属性与原库一致。
 * 图标来自 Lucide（ISC），Compose 封装来自 composables（MIT），许可证见 `licenses/`。
 */
internal object LucideIcons {
    /** Lucide `arrow-left`。 */
    val ArrowLeft: ImageVector =
        lucideIcon(
            "arrow-left",
            "M12 19 l-7 -7 l7 -7",
            "M19 12 H5",
        )

    /** Lucide `brain-circuit`。 */
    val BrainCircuit: ImageVector =
        lucideIcon(
            "brain-circuit",
            "M12 5 a3 3 0 1 0 -5.997 0.125 a4 4 0 0 0 -2.526 5.77 a4 4 0 0 0 0.556 6.588 A4 4 0 1 0 12 18 Z",
            "M9 13 a4.5 4.5 0 0 0 3 -4",
            "M6.003 5.125 A3 3 0 0 0 6.401 6.5",
            "M3.477 10.896 a4 4 0 0 1 0.585 -0.396",
            "M6 18 a4 4 0 0 1 -1.967 -0.516",
            "M12 13 h4",
            "M12 18 h6 a2 2 0 0 1 2 2 v1",
            "M12 8 h8",
            "M16 8 V5 a2 2 0 0 1 2 -2",
            "M16.5 13 A0.5 0.5 0 0 1 16 13.5 A0.5 0.5 0 0 1 15.5 13 A0.5 0.5 0 0 1 16.5 13 Z",
            "M18.5 3 A0.5 0.5 0 0 1 18 3.5 A0.5 0.5 0 0 1 17.5 3 A0.5 0.5 0 0 1 18.5 3 Z",
            "M20.5 21 A0.5 0.5 0 0 1 20 21.5 A0.5 0.5 0 0 1 19.5 21 A0.5 0.5 0 0 1 20.5 21 Z",
            "M20.5 8 A0.5 0.5 0 0 1 20 8.5 A0.5 0.5 0 0 1 19.5 8 A0.5 0.5 0 0 1 20.5 8 Z",
        )

    /** Lucide `calendar`。 */
    val Calendar: ImageVector =
        lucideIcon(
            "calendar",
            "M8 2 v4",
            "M16 2 v4",
            "M5 4 H19 A2 2 0 0 1 21 6 V20 A2 2 0 0 1 19 22 H5 A2 2 0 0 1 3 20 V6 A2 2 0 0 1 5 4 Z",
            "M3 10 h18",
        )

    /** Lucide `camera`。 */
    val Camera: ImageVector =
        lucideIcon(
            "camera",
            "M14.5 4 h-5 L7 7 H4 a2 2 0 0 0 -2 2 v9 a2 2 0 0 0 2 2 h16 a2 2 0 0 0 2 -2 V9 a2 2 0 0 0 -2 -2 h-3 " +
                "l-2.5 -3 Z",
            "M15 13 A3 3 0 0 1 12 16 A3 3 0 0 1 9 13 A3 3 0 0 1 15 13 Z",
        )

    /** Lucide `chart-no-axes-combined`。 */
    val ChartNoAxesCombined: ImageVector =
        lucideIcon(
            "chart-no-axes-combined",
            "M12 16 v5",
            "M16 14 v7",
            "M20 10 v11",
            "M22 3 l-8.646 8.646 a0.5 0.5 0 0 1 -0.708 0 L9.354 8.354 a0.5 0.5 0 0 0 -0.707 0 L2 15",
            "M4 18 v3",
            "M8 14 v7",
        )

    /** Lucide `check`。 */
    val Check: ImageVector =
        lucideIcon(
            "check",
            "M20 6 L9 17 l-5 -5",
        )

    /** Lucide `chevron-down`。 */
    val ChevronDown: ImageVector =
        lucideIcon(
            "chevron-down",
            "M6 9 l6 6 l6 -6",
        )

    /** Lucide `chevron-right`。 */
    val ChevronRight: ImageVector =
        lucideIcon(
            "chevron-right",
            "M9 18 l6 -6 l-6 -6",
        )

    /** Lucide `chevron-up`。 */
    val ChevronUp: ImageVector =
        lucideIcon(
            "chevron-up",
            "M18 15 l-6 -6 l-6 6",
        )

    /** Lucide `circle-arrow-up`。 */
    val CircleArrowUp: ImageVector =
        lucideIcon(
            "circle-arrow-up",
            "M22 12 A10 10 0 0 1 12 22 A10 10 0 0 1 2 12 A10 10 0 0 1 22 12 Z",
            "M16 12 l-4 -4 l-4 4",
            "M12 16 V8",
        )

    /** Lucide `circle-check`。 */
    val CircleCheck: ImageVector =
        lucideIcon(
            "circle-check",
            "M22 12 A10 10 0 0 1 12 22 A10 10 0 0 1 2 12 A10 10 0 0 1 22 12 Z",
            "M9 12 l2 2 l4 -4",
        )

    /** Lucide `circle-stop`。 */
    val CircleStop: ImageVector =
        lucideIcon(
            "circle-stop",
            "M22 12 A10 10 0 0 1 12 22 A10 10 0 0 1 2 12 A10 10 0 0 1 22 12 Z",
            "M9 9 H15 V15 H9 V9 Z",
        )

    /** Lucide `clipboard-check`。 */
    val ClipboardCheck: ImageVector =
        lucideIcon(
            "clipboard-check",
            "M9 2 H15 A1 1 0 0 1 16 3 V5 A1 1 0 0 1 15 6 H9 A1 1 0 0 1 8 5 V3 A1 1 0 0 1 9 2 Z",
            "M16 4 h2 a2 2 0 0 1 2 2 v14 a2 2 0 0 1 -2 2 H6 a2 2 0 0 1 -2 -2 V6 a2 2 0 0 1 2 -2 h2",
            "M9 14 l2 2 l4 -4",
        )

    /** Lucide `database`。 */
    val Database: ImageVector =
        lucideIcon(
            "database",
            "M21 5 A9 3 0 0 1 12 8 A9 3 0 0 1 3 5 A9 3 0 0 1 21 5 Z",
            "M3 5 V19 A9 3 0 0 0 21 19 V5",
            "M3 12 A9 3 0 0 0 21 12",
        )

    /** Lucide `dices`。 */
    val Dices: ImageVector =
        lucideIcon(
            "dices",
            "M4 10 H12 A2 2 0 0 1 14 12 V20 A2 2 0 0 1 12 22 H4 A2 2 0 0 1 2 20 V12 A2 2 0 0 1 4 10 Z",
            "M17.92 14 l3.5 -3.5 a2.24 2.24 0 0 0 0 -3 l-5 -4.92 a2.24 2.24 0 0 0 -3 0 L10 6",
            "M6 18 h0.01",
            "M10 14 h0.01",
            "M15 6 h0.01",
            "M18 9 h0.01",
        )

    /** Lucide `download`。 */
    val Download: ImageVector =
        lucideIcon(
            "download",
            "M21 15 v4 a2 2 0 0 1 -2 2 H5 a2 2 0 0 1 -2 -2 v-4",
            "M7 10 L12 15 L17 10",
            "M12 15 L12 3",
        )

    /** Lucide `ellipsis-vertical`。 */
    val EllipsisVertical: ImageVector =
        lucideIcon(
            "ellipsis-vertical",
            "M13 12 A1 1 0 0 1 12 13 A1 1 0 0 1 11 12 A1 1 0 0 1 13 12 Z",
            "M13 5 A1 1 0 0 1 12 6 A1 1 0 0 1 11 5 A1 1 0 0 1 13 5 Z",
            "M13 19 A1 1 0 0 1 12 20 A1 1 0 0 1 11 19 A1 1 0 0 1 13 19 Z",
        )

    /** Lucide `eye`。 */
    val Eye: ImageVector =
        lucideIcon(
            "eye",
            "M2.062 12.348 a1 1 0 0 1 0 -0.696 a10.75 10.75 0 0 1 19.876 0 a1 1 0 0 1 0 0.696 " +
                "a10.75 10.75 0 0 1 -19.876 0",
            "M15 12 A3 3 0 0 1 12 15 A3 3 0 0 1 9 12 A3 3 0 0 1 15 12 Z",
        )

    /** Lucide `eye-off`。 */
    val EyeOff: ImageVector =
        lucideIcon(
            "eye-off",
            "M10.733 5.076 a10.744 10.744 0 0 1 11.205 6.575 a1 1 0 0 1 0 0.696 a10.747 10.747 0 0 1 -1.444 2.49",
            "M14.084 14.158 a3 3 0 0 1 -4.242 -4.242",
            "M17.479 17.499 a10.75 10.75 0 0 1 -15.417 -5.151 a1 1 0 0 1 0 -0.696 a10.75 10.75 0 0 1 4.446 -5.143",
            "M2 2 l20 20",
        )

    /** Lucide `file-down`。 */
    val FileDown: ImageVector =
        lucideIcon(
            "file-down",
            "M15 2 H6 a2 2 0 0 0 -2 2 v16 a2 2 0 0 0 2 2 h12 a2 2 0 0 0 2 -2 V7 Z",
            "M14 2 v4 a2 2 0 0 0 2 2 h4",
            "M12 18 v-6",
            "M9 15 l3 3 l3 -3",
        )

    /** Lucide `file-up`。 */
    val FileUp: ImageVector =
        lucideIcon(
            "file-up",
            "M15 2 H6 a2 2 0 0 0 -2 2 v16 a2 2 0 0 0 2 2 h12 a2 2 0 0 0 2 -2 V7 Z",
            "M14 2 v4 a2 2 0 0 0 2 2 h4",
            "M12 12 v6",
            "M15 15 l-3 -3 l-3 3",
        )

    /** Lucide `history`。 */
    val History: ImageVector =
        lucideIcon(
            "history",
            "M3 12 a9 9 0 1 0 9 -9 a9.75 9.75 0 0 0 -6.74 2.74 L3 8",
            "M3 3 v5 h5",
            "M12 7 v5 l4 2",
        )

    /** Lucide `image`。 */
    val Image: ImageVector =
        lucideIcon(
            "image",
            "M5 3 H19 A2 2 0 0 1 21 5 V19 A2 2 0 0 1 19 21 H5 A2 2 0 0 1 3 19 V5 A2 2 0 0 1 5 3 Z",
            "M11 9 A2 2 0 0 1 9 11 A2 2 0 0 1 7 9 A2 2 0 0 1 11 9 Z",
            "M21 15 l-3.086 -3.086 a2 2 0 0 0 -2.828 0 L6 21",
        )

    /** Lucide `info`。 */
    val Info: ImageVector =
        lucideIcon(
            "info",
            "M22 12 A10 10 0 0 1 12 22 A10 10 0 0 1 2 12 A10 10 0 0 1 22 12 Z",
            "M12 16 v-4",
            "M12 8 h0.01",
        )

    /** Lucide `key-round`。 */
    val KeyRound: ImageVector =
        lucideIcon(
            "key-round",
            "M2.586 17.414 A2 2 0 0 0 2 18.828 V21 a1 1 0 0 0 1 1 h3 a1 1 0 0 0 1 -1 v-1 a1 1 0 0 1 1 -1 h1 " +
                "a1 1 0 0 0 1 -1 v-1 a1 1 0 0 1 1 -1 h0.172 a2 2 0 0 0 1.414 -0.586 l0.814 -0.814 " +
                "a6.5 6.5 0 1 0 -4 -4 Z",
            filledPaths =
                listOf(
                    "M17 7.5 A0.5 0.5 0 0 1 16.5 8 A0.5 0.5 0 0 1 16 7.5 A0.5 0.5 0 0 1 17 7.5 Z",
                ),
        )

    /** Lucide `list-checks`。 */
    val ListChecks: ImageVector =
        lucideIcon(
            "list-checks",
            "M3 17 l2 2 l4 -4",
            "M3 7 l2 2 l4 -4",
            "M13 6 h8",
            "M13 12 h8",
            "M13 18 h8",
        )

    /** Lucide `lock`。 */
    val Lock: ImageVector =
        lucideIcon(
            "lock",
            "M5 11 H19 A2 2 0 0 1 21 13 V20 A2 2 0 0 1 19 22 H5 A2 2 0 0 1 3 20 V13 A2 2 0 0 1 5 11 Z",
            "M7 11 V7 a5 5 0 0 1 10 0 v4",
        )

    /** Lucide `maximize`。 */
    val Maximize: ImageVector =
        lucideIcon(
            "maximize",
            "M8 3 H5 a2 2 0 0 0 -2 2 v3",
            "M21 8 V5 a2 2 0 0 0 -2 -2 h-3",
            "M3 16 v3 a2 2 0 0 0 2 2 h3",
            "M16 21 h3 a2 2 0 0 0 2 -2 v-3",
        )

    /** Lucide `menu`。 */
    val Menu: ImageVector =
        lucideIcon(
            "menu",
            "M4 12 L20 12",
            "M4 6 L20 6",
            "M4 18 L20 18",
        )

    /** Lucide `minimize`。 */
    val Minimize: ImageVector =
        lucideIcon(
            "minimize",
            "M8 3 v3 a2 2 0 0 1 -2 2 H3",
            "M21 8 h-3 a2 2 0 0 1 -2 -2 V3",
            "M3 16 h3 a2 2 0 0 1 2 2 v3",
            "M16 21 v-3 a2 2 0 0 1 2 -2 h3",
        )

    /** Lucide `minus`。 */
    val Minus: ImageVector =
        lucideIcon(
            "minus",
            "M5 12 h14",
        )

    /** Lucide `move-down`。 */
    val MoveDown: ImageVector =
        lucideIcon(
            "move-down",
            "M8 18 L12 22 L16 18",
            "M12 2 V22",
        )

    /** Lucide `pencil`。 */
    val Pencil: ImageVector =
        lucideIcon(
            "pencil",
            "M21.174 6.812 a1 1 0 0 0 -3.986 -3.987 L3.842 16.174 a2 2 0 0 0 -0.5 0.83 l-1.321 4.352 " +
                "a0.5 0.5 0 0 0 0.623 0.622 l4.353 -1.32 a2 2 0 0 0 0.83 -0.497 Z",
            "M15 5 l4 4",
        )

    /** Lucide `plus`。 */
    val Plus: ImageVector =
        lucideIcon(
            "plus",
            "M5 12 h14",
            "M12 5 v14",
        )

    /** Lucide `receipt-text`。 */
    val ReceiptText: ImageVector =
        lucideIcon(
            "receipt-text",
            "M4 2 v20 l2 -1 l2 1 l2 -1 l2 1 l2 -1 l2 1 l2 -1 l2 1 V2 l-2 1 l-2 -1 l-2 1 l-2 -1 l-2 1 l-2 -1 l-2 1 Z",
            "M14 8 H8",
            "M16 12 H8",
            "M13 16 H8",
        )

    /** Lucide `refresh-cw`。 */
    val RefreshCw: ImageVector =
        lucideIcon(
            "refresh-cw",
            "M3 12 a9 9 0 0 1 9 -9 a9.75 9.75 0 0 1 6.74 2.74 L21 8",
            "M21 3 v5 h-5",
            "M21 12 a9 9 0 0 1 -9 9 a9.75 9.75 0 0 1 -6.74 -2.74 L3 16",
            "M8 16 H3 v5",
        )

    /** Lucide `scan-line`。 */
    val ScanLine: ImageVector =
        lucideIcon(
            "scan-line",
            "M3 7 V5 a2 2 0 0 1 2 -2 h2",
            "M17 3 h2 a2 2 0 0 1 2 2 v2",
            "M21 17 v2 a2 2 0 0 1 -2 2 h-2",
            "M7 21 H5 a2 2 0 0 1 -2 -2 v-2",
            "M7 12 h10",
        )

    /** Lucide `search`。 */
    val Search: ImageVector =
        lucideIcon(
            "search",
            "M19 11 A8 8 0 0 1 11 19 A8 8 0 0 1 3 11 A8 8 0 0 1 19 11 Z",
            "M21 21 l-4.3 -4.3",
        )

    /** Lucide `send`。 */
    val Send: ImageVector =
        lucideIcon(
            "send",
            "M22 2 l-7 20 l-4 -9 l-9 -4 Z",
            "M22 2 L11 13",
        )

    /** Lucide `shield-check`。 */
    val ShieldCheck: ImageVector =
        lucideIcon(
            "shield-check",
            "M20 13 c0 5 -3.5 7.5 -7.66 8.95 a1 1 0 0 1 -0.67 -0.01 C7.5 20.5 4 18 4 13 V6 a1 1 0 0 1 1 -1 " +
                "c2 0 4.5 -1.2 6.24 -2.72 a1.17 1.17 0 0 1 1.52 0 C14.51 3.81 17 5 19 5 a1 1 0 0 1 1 1 Z",
            "M9 12 l2 2 l4 -4",
        )

    /** Lucide `sliders-horizontal`。 */
    val SlidersHorizontal: ImageVector =
        lucideIcon(
            "sliders-horizontal",
            "M21 4 L14 4",
            "M10 4 L3 4",
            "M21 12 L12 12",
            "M8 12 L3 12",
            "M21 20 L16 20",
            "M12 20 L3 20",
            "M14 2 L14 6",
            "M8 10 L8 14",
            "M16 18 L16 22",
        )

    /** Lucide `sparkles`。 */
    val Sparkles: ImageVector =
        lucideIcon(
            "sparkles",
            "M9.937 15.5 A2 2 0 0 0 8.5 14.063 l-6.135 -1.582 a0.5 0.5 0 0 1 0 -0.962 L8.5 9.936 " +
                "A2 2 0 0 0 9.937 8.5 l1.582 -6.135 a0.5 0.5 0 0 1 0.963 0 L14.063 8.5 A2 2 0 0 0 15.5 9.937 " +
                "l6.135 1.581 a0.5 0.5 0 0 1 0 0.964 L15.5 14.063 a2 2 0 0 0 -1.437 1.437 l-1.582 6.135 " +
                "a0.5 0.5 0 0 1 -0.963 0 Z",
            "M20 3 v4",
            "M22 5 h-4",
            "M4 17 v2",
            "M5 18 H3",
        )

    /** Lucide `ticket-check`。 */
    val TicketCheck: ImageVector =
        lucideIcon(
            "ticket-check",
            "M2 9 a3 3 0 0 1 0 6 v2 a2 2 0 0 0 2 2 h16 a2 2 0 0 0 2 -2 v-2 a3 3 0 0 1 0 -6 V7 a2 2 0 0 0 -2 -2 H4 " +
                "a2 2 0 0 0 -2 2 Z",
            "M9 12 l2 2 l4 -4",
        )

    /** Lucide `trash-2`。 */
    val Trash2: ImageVector =
        lucideIcon(
            "trash-2",
            "M3 6 h18",
            "M19 6 v14 c0 1 -1 2 -2 2 H7 c-1 0 -2 -1 -2 -2 V6",
            "M8 6 V4 c0 -1 1 -2 2 -2 h4 c1 0 2 1 2 2 v2",
            "M10 11 L10 17",
            "M14 11 L14 17",
        )

    /** Lucide `triangle-alert`。 */
    val TriangleAlert: ImageVector =
        lucideIcon(
            "triangle-alert",
            "M21.73 18 l-8 -14 a2 2 0 0 0 -3.48 0 l-8 14 A2 2 0 0 0 4 21 h16 a2 2 0 0 0 1.73 -3",
            "M12 9 v4",
            "M12 17 h0.01",
        )

    /** Lucide `trophy`。 */
    val Trophy: ImageVector =
        lucideIcon(
            "trophy",
            "M6 9 H4.5 a2.5 2.5 0 0 1 0 -5 H6",
            "M18 9 h1.5 a2.5 2.5 0 0 0 0 -5 H18",
            "M4 22 h16",
            "M10 14.66 V17 c0 0.55 -0.47 0.98 -0.97 1.21 C7.85 18.75 7 20.24 7 22",
            "M14 14.66 V17 c0 0.55 0.47 0.98 0.97 1.21 C16.15 18.75 17 20.24 17 22",
            "M18 2 H6 v7 a6 6 0 0 0 12 0 V2 Z",
        )

    /** Lucide `x`。 */
    val X: ImageVector =
        lucideIcon(
            "x",
            "M18 6 L6 18",
            "M6 6 l12 12",
        )
}

/** Lucide 图标统一的描边颜色；使用处由 `Icon` 的 tint 重新着色。 */
private val LucideInk = SolidColor(Color.Black)

/**
 * 按 Lucide 的 24×24 视口与 2 像素圆头描边构建图标。
 *
 * @param name 图标在 Lucide 中的名称。
 * @param strokePaths 只描边的 SVG 路径。
 * @param filledPaths 描边并填充的 SVG 路径，绘制在描边路径之后。
 * @return 与原库绘制属性一致的矢量图标。
 */
private fun lucideIcon(
    name: String,
    vararg strokePaths: String,
    filledPaths: List<String> = emptyList(),
): ImageVector {
    val builder =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
    strokePaths.forEach { data -> builder.addLucidePath(data, filled = false) }
    filledPaths.forEach { data -> builder.addLucidePath(data, filled = true) }
    return builder.build()
}

/** 添加一条与原库属性相同的路径：黑色、2 像素、圆头圆角、斜接上限 1。 */
private fun ImageVector.Builder.addLucidePath(
    data: String,
    filled: Boolean,
) {
    addPath(
        pathData = PathParser().parsePathString(data).toNodes(),
        fill = if (filled) LucideInk else null,
        stroke = LucideInk,
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        strokeLineMiter = 1f,
    )
}
