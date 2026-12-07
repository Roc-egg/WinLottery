#!/usr/bin/env python3
"""给我中「锦鲤戏珠」品牌图标：生成 SVG 母版并导出四个平台的图标资源。

一尾红白锦鲤绕着金色彩球游成一个圆环，鱼头与尾尖之间留一道缺口，池水是从青到紫的极光渐变。
鱼身沿一条按弧长积分曲率得到的脊线生成：头部几乎是直的，身体逐渐弯过去，
尾鳍沿脊线的延长段继续甩动，因此整条鱼的剪影是一个环抱彩球的圆。
立体感来自三处：鱼身按圆柱体表面法线计算暗部与高光，彩球按球体着色，投影分远近两层。

依赖：Python 3 + Pillow、Google Chrome（无头模式渲染 SVG）、macOS 的 iconutil（生成 .icns）。
用法：在仓库根目录执行 `python3 design/branding/generate_icons.py`；
加 `--harmony-only` 只导出鸿蒙图标，不改动其他平台已提交的位图。
可用环境变量 CHROME 指定 Chrome 可执行文件路径。
"""
from __future__ import annotations

import math
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile

from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parents[2]
BRANDING = ROOT / "design" / "branding"
ANDROID_RES = ROOT / "androidApp" / "src" / "main" / "res"
IOS_ICON = ROOT / "iosApp" / "iosApp" / "Assets.xcassets" / "AppIcon.appiconset" / "app-icon-1024.png"
DESKTOP_PACKAGING = ROOT / "desktopApp" / "src" / "main" / "packaging"
HARMONY_APP_MEDIA = ROOT / "harmonyApp" / "AppScope" / "resources" / "base" / "media"
HARMONY_ENTRY_MEDIA = ROOT / "harmonyApp" / "entry" / "src" / "main" / "resources" / "base" / "media"
CHROME = os.environ.get("CHROME", "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome")

# 极光池水：左上青、中间蓝、右下紫的线性渐变，叠一层中心提亮、水面焦散光纹和左上天光。
# 全部使用 1024 画布的用户坐标，Android 背景向外扩展到 108dp 图层时渐变会自然延续。
AURORA_STOPS = [(0.0, "#14CFE8"), (0.5, "#2F6BF0"), (1.0, "#6A2BDB")]
LIFT_CENTER, LIFT_RADIUS, LIFT_COLOR = (543, 512), 768, "#9AF6FF"
SHADOW_INK = "#170B45"  # 投影与鱼身暗部偏紫，和池水同一色系

# 光源在左上方并略朝向观者；高光方向取光线与视线的半角向量
_light = (-0.45, -0.55, 0.70)
LIGHT = tuple(c / math.sqrt(sum(v * v for v in _light)) for c in _light)
_half = (LIGHT[0], LIGHT[1], LIGHT[2] + 1)
HALF = tuple(c / math.sqrt(sum(v * v for v in _half)) for c in _half)

# 主体在 1024 画布中的缩放与竖直中心；Android 前景按 108dp 图层与 72dp 可见区换算
FULL_SCALE, FULL_CENTER_Y = 1.12, 500.0
ANDROID_FG_SCALE = FULL_SCALE * 72 / 108
ANDROID_FG_CENTER_Y = 512 - (512 - FULL_CENTER_Y) * 72 / 108
# Android 背景图层：108dp 对应 1024 画布的 1536 个单位，中间可见的 72dp 正好是整张图标的底色
ANDROID_BG_VIEW = (-256, -256, 1536, 1536)
FULL_VIEW = (0, 0, 1024, 1024)


# ---------- 锦鲤几何 ----------

class CurvatureSpine:
    """按弧长积分曲率得到的脊线；t = s / 鱼身长度，t > 1 的部分用于尾鳍。"""

    def __init__(self, start, heading_deg, length, kappa, t_max=1.6, steps=1600):
        self.length, self.steps, self.t_max = length, steps, t_max
        x, y = start
        phi = math.radians(heading_deg)
        ds = length * t_max / steps
        self.points, self.headings = [(x, y)], [phi]
        for i in range(steps):
            phi += kappa(i * ds / length) * ds
            x += math.cos(phi) * ds
            y += math.sin(phi) * ds
            self.points.append((x, y))
            self.headings.append(phi)

    def _index(self, t):
        return max(0.0, min(self.steps, t / self.t_max * self.steps))

    def point(self, t):
        f = self._index(t)
        i = int(f)
        j = min(i + 1, self.steps)
        u = f - i
        a, b = self.points[i], self.points[j]
        return (a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u)

    def frame(self, t):
        phi = self.headings[int(min(self._index(t), self.steps - 1))]
        tangent = (math.cos(phi), math.sin(phi))
        normal = (-tangent[1], tangent[0])
        return self.point(t), tangent, normal

    def translate(self, dx, dy):
        self.points = [(x + dx, y + dy) for x, y in self.points]


def half_width(t, w_max, head=0.24, peduncle=0.2):
    """鱼身半宽：椭圆形圆钝的头部，最宽处在头后，向尾柄逐渐收窄。"""
    if t < head:
        return w_max * math.sqrt(max(0.0, 1 - ((head - t) / head) ** 2))
    u = (t - head) / (1 - head)
    return w_max * (1 - (1 - peduncle) * u ** 1.3)


def cubic(p0, p1, p2, p3, k=36):
    return [((1 - u) ** 3 * p0[0] + 3 * (1 - u) ** 2 * u * p1[0] + 3 * (1 - u) * u * u * p2[0] + u ** 3 * p3[0],
             (1 - u) ** 3 * p0[1] + 3 * (1 - u) ** 2 * u * p1[1] + 3 * (1 - u) * u * u * p2[1] + u ** 3 * p3[1])
            for u in (i / k for i in range(1, k + 1))]


def closed_path(points):
    return "M" + " L".join(f"{x:.1f} {y:.1f}" for x, y in points) + "Z"


def open_path(points):
    return "M" + " L".join(f"{x:.1f} {y:.1f}" for x, y in points)


def fit_circle_center(points):
    """代数最小二乘拟合圆心，用来把彩球放在鱼身弧线的圆心上。"""
    n = len(points)
    mx = sum(p[0] for p in points) / n
    my = sum(p[1] for p in points) / n
    u = [p[0] - mx for p in points]
    v = [p[1] - my for p in points]
    suu = sum(a * a for a in u)
    svv = sum(b * b for b in v)
    suv = sum(a * b for a, b in zip(u, v))
    rhs_u = (sum(a ** 3 for a in u) + sum(a * b * b for a, b in zip(u, v))) / 2
    rhs_v = (sum(b ** 3 for b in v) + sum(b * a * a for a, b in zip(u, v))) / 2
    det = suu * svv - suv * suv
    return (mx + (rhs_u * svv - rhs_v * suv) / det, my + (suu * rhs_v - suv * rhs_u) / det)


class Koi:
    """红白锦鲤（俯视）及其环抱的金色彩球。"""

    def __init__(self):
        self.length = 880.0
        self.w_max = self.length * 0.084

        def kappa(t):
            if t < 0.16:
                k = 0.0008
            elif t < 0.42:
                k = 0.0008 + (0.0050 - 0.0008) * (t - 0.16) / 0.26
            elif t < 1.0:
                k = 0.0050
            else:
                k = 0.0062
            return -k  # 屏幕坐标下逆时针弯

        self.spine = CurvatureSpine((0.0, 0.0), 180, self.length, kappa)
        center = fit_circle_center([self.spine.point(0.35 + 0.6 * i / 60) for i in range(61)])
        self.pearl = (548.0, 528.0)
        self.spine.translate(self.pearl[0] - center[0], self.pearl[1] - center[1])
        self.tail_edges: dict[tuple[int, bool], list] = {}

    def w(self, t):
        return half_width(t, self.w_max)

    def local(self, t, side):
        p, tan, nor = self.spine.frame(t)
        return lambda a, b: (p[0] + tan[0] * a + nor[0] * b * side, p[1] + tan[1] * a + nor[1] * b * side)

    def local_curve(self, t, side, start, segments):
        f = self.local(t, side)
        points, cursor = [f(*start)], start
        for c1, c2, end in segments:
            points += cubic(f(*cursor), f(*c1), f(*c2), f(*end))
            cursor = end
        return points

    def body(self, n=300):
        left, right = [], []
        for i in range(n + 1):
            t = i / n
            p, _, nor = self.spine.frame(t)
            w = self.w(t)
            left.append((p[0] + nor[0] * w, p[1] + nor[1] * w))
            right.append((p[0] - nor[0] * w, p[1] - nor[1] * w))
        return left + right[::-1]

    def pectoral_fin(self, side):
        w = self.w(0.2)
        return self.local_curve(0.2, side, (0, w * 0.72), [
            ((4, w + 26), (40, w + 64), (92, w + 64)),
            ((124, w + 62), (118, w + 26), (72, w * 0.6)),
        ])

    def pelvic_fin(self, side):
        w = self.w(0.55)
        return self.local_curve(0.55, side, (0, w * 0.65), [
            ((0, w + 18), (16, w + 40), (40, w + 40)),
            ((56, w + 40), (50, w + 14), (28, w * 0.6)),
        ])

    def tail_lobe(self, side, long):
        """尾鳍一瓣：沿延长的脊线展开到瓣尖，再弯回中线凹口。外侧那瓣更长更宽。"""
        wt = self.w(1)
        span = 0.40 if long else 0.24
        reach = self.w_max * (1.75 if long else 0.95)
        notch, n = 0.40, 60
        outer = []
        for i in range(n + 1):
            u = i / n
            p, _, nor = self.spine.frame(1 + u * span)
            fw = wt + (reach - wt) * math.sin(min(1, u / 0.9) * math.pi / 2) ** 1.6
            outer.append((p[0] + nor[0] * fw * side, p[1] + nor[1] * fw * side))
        inner = []
        for i in range(1, n + 1):
            v = i / n
            p, _, nor = self.spine.frame(1 + span * (1 - v * (1 - notch)))
            g = reach * (1 - v) ** 1.15 * 0.9
            inner.append((p[0] + nor[0] * g * side, p[1] + nor[1] * g * side))
        back = []
        for i in range(1, 21):
            p, _, nor = self.spine.frame(1 + notch * span * (1 - i / 20))
            back.append((p[0] - nor[0] * wt * 0.05 * side, p[1] - nor[1] * wt * 0.05 * side))
        self.tail_edges[(side, long)] = outer
        return outer + inner + back

    def tail_rays(self, side, long, n=9):
        self.tail_lobe(side, long)
        edge = self.tail_edges[(side, long)]
        p0, _, n0 = self.spine.frame(1.0)
        wt = self.w(1)
        base = (p0[0] + n0[0] * wt * 0.2 * side, p0[1] + n0[1] * wt * 0.2 * side)
        rays = []
        for i in range(n):
            e = edge[int((0.25 + 0.75 * (i + 0.5) / n) * (len(edge) - 1))]
            rays.append((base, (base[0] + (e[0] - base[0]) * 0.96, base[1] + (e[1] - base[1]) * 0.96)))
        return rays

    def pectoral_rays(self, side, n=4):
        w = self.w(0.2)
        f = self.local(0.2, side)
        return [(f(4, w * 0.75), f(20 + 62 * k, w + 70 - 34 * k)) for k in ((i + 0.6) / n for i in range(n))]

    def red_patch(self, t0, t1, offset, scale):
        """红白锦鲤的红斑：沿脊线的叶形色块，之后裁进鱼身。"""
        a, b = [], []
        for i in range(41):
            t = t0 + (t1 - t0) * i / 40
            p, _, nor = self.spine.frame(t)
            w = self.w(t) * scale * math.sin(math.pi * i / 40) ** 0.55
            o = offset * self.w(t)
            a.append((p[0] + nor[0] * (o + w * 1.5), p[1] + nor[1] * (o + w * 1.5)))
            b.append((p[0] + nor[0] * (o - w * 1.5), p[1] + nor[1] * (o - w * 1.5)))
        return closed_path(a + b[::-1])

    def eyes(self):
        p, _, nor = self.spine.frame(0.075)
        w = self.w(0.075)
        return [(p[0] + nor[0] * w * 0.8 * s, p[1] + nor[1] * w * 0.8 * s) for s in (1, -1)]

    def back_highlight(self):
        points = []
        for i in range(41):
            t = 0.12 + 0.5 * i / 40
            p, _, nor = self.spine.frame(t)
            w = self.w(t)
            points.append((p[0] + nor[0] * w * 0.35, p[1] + nor[1] * w * 0.35))
        return points


# 主体在生成坐标系中的包围盒中心，用于居中缩放
EMBLEM_CENTER = (541.0, 468.0)



# ---------- 池水与光影 ----------

def water_svg(view):
    """极光池水的 defs 与图层，铺满给定视口（Android 背景会超出 1024 画布）。"""
    x, y, w, h = view
    stops = "".join(f'<stop offset="{o}" stop-color="{c}"/>' for o, c in AURORA_STOPS)
    ridge = " ".join(["0"] * 9 + [".08", "1", ".08"] + ["0"] * 9)  # 噪声取中值附近的细线，形成焦散网纹
    region = f'filterUnits="userSpaceOnUse" x="{x}" y="{y}" width="{w}" height="{h}"'
    defs = f'''
 <linearGradient id="aurora" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="1024" y2="1024">{stops}</linearGradient>
 <radialGradient id="lift" gradientUnits="userSpaceOnUse" cx="{LIFT_CENTER[0]}" cy="{LIFT_CENTER[1]}" r="{LIFT_RADIUS}"><stop offset="0" stop-color="{LIFT_COLOR}" stop-opacity=".45"/><stop offset=".55" stop-color="{LIFT_COLOR}" stop-opacity="0"/></radialGradient>
 <filter id="caustic" {region}><feTurbulence type="fractalNoise" baseFrequency=".0078" numOctaves="2" seed="7"/><feComponentTransfer><feFuncR type="table" tableValues="{ridge}"/></feComponentTransfer><feColorMatrix values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  1 0 0 0 0"/><feGaussianBlur stdDeviation="1.2"/></filter>
 <radialGradient id="causticFade" gradientUnits="userSpaceOnUse" cx="512" cy="461" r="717"><stop offset="0" stop-color="#fff"/><stop offset=".7" stop-color="#fff" stop-opacity=".7"/><stop offset="1" stop-color="#fff" stop-opacity=".15"/></radialGradient>
 <mask id="causticMask" maskUnits="userSpaceOnUse" x="{x}" y="{y}" width="{w}" height="{h}"><rect x="{x}" y="{y}" width="{w}" height="{h}" fill="url(#causticFade)"/></mask>
 <linearGradient id="sheen" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="768" y2="768"><stop offset="0" stop-color="#fff" stop-opacity=".2"/><stop offset=".55" stop-color="#fff" stop-opacity="0"/></linearGradient>
 <filter id="grain" {region}><feTurbulence type="fractalNoise" baseFrequency=".85" numOctaves="2" seed="5"/><feColorMatrix values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  0 0 0 .04 0"/></filter>'''
    rect = f'<rect x="{x}" y="{y}" width="{w}" height="{h}"'
    layers = (f'{rect} fill="url(#aurora)"/>{rect} fill="url(#lift)"/>'
              f'<g mask="url(#causticMask)" opacity=".2">{rect} filter="url(#caustic)"/></g>'
              f'{rect} fill="url(#sheen)"/>')
    grain = f'{rect} filter="url(#grain)"/>'
    return defs, layers, grain


def body_shading(koi, bands=28, steps=120, dark_strength=0.42, spec_strength=0.8, spec_power=22):
    """鱼身看作沿脊线的圆柱体：按表面法线算漫反射暗部和高光，同一条带里透明度相同的相邻小段合并成一块。"""
    def at(t, s):
        p, _, nor = koi.spine.frame(t)
        w = koi.w(t)
        return p[0] + nor[0] * w * s, p[1] + nor[1] * w * s

    def strip(i0, i1, s0, s1):
        ts = [i / steps for i in range(i0, i1 + 1)]
        pts = [at(t, s0) for t in ts] + [at(t, s1) for t in reversed(ts)]
        return "M" + "L".join(f"{x:.1f} {y:.1f}" for x, y in pts) + "Z"

    eps = 1e-3
    dark, light = {}, {}
    for j in range(bands):
        s0, s1 = -1 + 2 * j / bands, -1 + 2 * (j + 1) / bands
        sm = (s0 + s1) / 2
        dark_alphas, light_alphas = [], []
        for i in range(steps):
            t = (i + 0.5) / steps
            _, tan, nor = koi.spine.frame(t)
            # 头部和尾柄的粗细变化让表面沿身体方向倾斜
            tilt = math.atan((koi.w(min(1, t + eps)) - koi.w(max(0, t - eps))) / (2 * eps * koi.length))
            nz = math.sqrt(max(0.0, 1 - sm * sm))
            nx = math.cos(tilt) * nor[0] * sm - math.sin(tilt) * tan[0]
            ny = math.cos(tilt) * nor[1] * sm - math.sin(tilt) * tan[1]
            nz *= math.cos(tilt)
            diffuse = max(0.0, nx * LIGHT[0] + ny * LIGHT[1] + nz * LIGHT[2])
            spec = max(0.0, nx * HALF[0] + ny * HALF[1] + nz * HALF[2]) ** spec_power
            dark_alphas.append(round(dark_strength * (1 - diffuse) ** 2, 2))
            light_alphas.append(round(spec_strength * spec, 2))
        for alphas, bucket in ((dark_alphas, dark), (light_alphas, light)):
            start = 0
            for i in range(1, steps + 1):
                if i == steps or alphas[i] != alphas[start]:
                    if alphas[start] >= 0.01:
                        bucket.setdefault(alphas[start], []).append(strip(start, i, s0, s1))
                    start = i

    def paths(bucket, color):
        # crispEdges 避免相邻小块的抗锯齿接缝，之后整体模糊抹平分段
        return "".join(f'<path fill="{color}" fill-opacity="{a}" shape-rendering="crispEdges" d="{"".join(ds)}"/>'
                       for a, ds in sorted(bucket.items()))

    return paths(dark, "#3A2A7A"), paths(light, "#FFFFFF")


def icon_svg(scale=FULL_SCALE, center_y=FULL_CENTER_Y, background=True, foreground=True, view=FULL_VIEW):
    koi = Koi()
    head, tail_base = koi.spine.point(0), koi.spine.point(1)
    px, py = koi.pearl
    body = closed_path(koi.body())
    lobes = [closed_path(koi.tail_lobe(1, True)), closed_path(koi.tail_lobe(-1, False))]
    pectorals = [closed_path(koi.pectoral_fin(s)) for s in (1, -1)]
    pelvics = [closed_path(koi.pelvic_fin(s)) for s in (1, -1)]
    line = lambda a, b: f'<path d="M{a[0]:.1f} {a[1]:.1f}L{b[0]:.1f} {b[1]:.1f}"/>'
    tail_rays = "".join(line(a, b) for a, b in koi.tail_rays(1, True) + koi.tail_rays(-1, False))
    fin_rays = "".join(line(a, b) for a, b in koi.pectoral_rays(1) + koi.pectoral_rays(-1))
    patches = "".join(f'<path d="{koi.red_patch(*a)}"/>' for a in
                      [(0.03, 0.21, 0.05, 0.8), (0.31, 0.53, 0.12, 0.88), (0.61, 0.81, -0.18, 0.72)])
    shade_dark, shade_light = body_shading(koi)
    eyes = "".join(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="8" fill="#1E0B12"/>'
                   f'<circle cx="{x - 2.6:.1f}" cy="{y - 2.8:.1f}" r="2.6" fill="#fff" opacity=".9"/>' for x, y in koi.eyes())
    water_defs, water, grain = water_svg(view) if background else ("", "", "")
    ex, ey = EMBLEM_CENTER
    ink = SHADOW_INK
    emblem = f'''<g transform="translate(512 {center_y:.1f}) scale({scale:.4f}) translate({-ex} {-ey})">
<circle cx="{px}" cy="{py}" r="270" fill="url(#glow)"/>
<g fill="none" stroke="#F0FBFF" stroke-width="2.5"><circle cx="{px}" cy="{py}" r="114" stroke-opacity=".16"/><circle cx="{px}" cy="{py}" r="152" stroke-opacity=".08"/></g>
<use href="#silhouette" transform="translate(46 66)" fill="{ink}" opacity=".38" filter="url(#shadowFar)"/>
<use href="#silhouette" transform="translate(14 20)" fill="{ink}" opacity=".32" filter="url(#shadowNear)"/>
<ellipse cx="{px + 26}" cy="{py + 34}" rx="78" ry="70" fill="{ink}" opacity=".42" filter="url(#shadowNear)"/>
<path d="{lobes[0]}" fill="url(#tailFin)"/><path d="{lobes[1]}" fill="url(#tailFin)"/>
<g clip-path="url(#tailClip)" stroke="#E9A08A" stroke-opacity=".7" stroke-width="2.2" stroke-linecap="round">{tail_rays}</g>
<g clip-path="url(#tailClip)"><path d="{body}" transform="translate(12 18)" fill="{ink}" opacity=".35" filter="url(#shadowNear)"/></g>
<path d="{pectorals[0]}" fill="url(#sideFin)"/><path d="{pectorals[1]}" fill="url(#sideFin)"/>
<path d="{pelvics[0]}" fill="url(#sideFin)"/><path d="{pelvics[1]}" fill="url(#sideFin)"/>
<g clip-path="url(#pecClip)" stroke="#E9A08A" stroke-opacity=".55" stroke-width="1.8" stroke-linecap="round">{fin_rays}</g>
<g clip-path="url(#finClip)"><path d="{body}" transform="translate(10 15)" fill="{ink}" opacity=".4" filter="url(#shadowNear)"/></g>
<path d="{body}" fill="url(#cream)"/>
<g clip-path="url(#bodyClip)" fill="url(#red)">{patches}</g>
<g clip-path="url(#bodyClip)"><g filter="url(#shade)">{shade_dark}{shade_light}</g></g>
<g clip-path="url(#bodyClip)"><path d="{open_path(koi.back_highlight())}" fill="none" stroke="#fff" stroke-opacity=".3" stroke-width="12" stroke-linecap="round" filter="url(#soft)"/></g>
{eyes}
<circle cx="{px}" cy="{py}" r="80" fill="url(#pearl)"/>
<circle cx="{px}" cy="{py}" r="80" fill="url(#pearlRim)" opacity=".9"/>
<ellipse cx="{px - 27}" cy="{py - 31}" rx="30" ry="17" fill="url(#pearlSpec)" transform="rotate(-35 {px - 27} {py - 31})"/>
<circle cx="{px - 30}" cy="{py - 33}" r="6" fill="#fff"/>
</g>''' if foreground else ""
    koi_defs = f''' <linearGradient id="cream" gradientUnits="userSpaceOnUse" x1="{head[0]:.0f}" y1="{head[1]:.0f}" x2="{tail_base[0]:.0f}" y2="{tail_base[1]:.0f}"><stop offset="0" stop-color="#FFFFFF"/><stop offset="1" stop-color="#F6EEE6"/></linearGradient>
 <linearGradient id="red" gradientUnits="userSpaceOnUse" x1="{head[0]:.0f}" y1="{head[1]:.0f}" x2="{tail_base[0]:.0f}" y2="{tail_base[1]:.0f}"><stop offset="0" stop-color="#FF5B3A"/><stop offset=".6" stop-color="#F02A3A"/><stop offset="1" stop-color="#D0122F"/></linearGradient>
 <radialGradient id="tailFin" gradientUnits="userSpaceOnUse" cx="{tail_base[0]:.0f}" cy="{tail_base[1]:.0f}" r="340"><stop offset="0" stop-color="#FFFFFF"/><stop offset=".4" stop-color="#FFF0EA"/><stop offset=".8" stop-color="#FFC8B6" stop-opacity=".92"/><stop offset="1" stop-color="#FFAE98" stop-opacity=".85"/></radialGradient>
 <radialGradient id="sideFin" cx=".1" cy=".3" r="1.1"><stop offset="0" stop-color="#FFFFFF"/><stop offset=".6" stop-color="#FFEDE6"/><stop offset="1" stop-color="#FFC2AE" stop-opacity=".9"/></radialGradient>
 <radialGradient id="pearl" cx=".36" cy=".3" r=".78"><stop offset="0" stop-color="#FFF8DA"/><stop offset=".22" stop-color="#FFDF6E"/><stop offset=".6" stop-color="#F0A514"/><stop offset=".84" stop-color="#B06200"/><stop offset="1" stop-color="#7E4300"/></radialGradient>
 <radialGradient id="pearlRim" cx=".3" cy=".26" r=".92"><stop offset=".78" stop-color="#FFE9A8" stop-opacity="0"/><stop offset=".95" stop-color="#FFF1C4" stop-opacity=".7"/><stop offset="1" stop-color="#FFF1C4" stop-opacity="0"/></radialGradient>
 <radialGradient id="pearlSpec" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#fff" stop-opacity=".95"/><stop offset=".6" stop-color="#fff" stop-opacity=".5"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient>
 <radialGradient id="glow"><stop offset="0" stop-color="#FFD866" stop-opacity=".6"/><stop offset=".45" stop-color="#FFC24A" stop-opacity=".18"/><stop offset="1" stop-color="#FFC24A" stop-opacity="0"/></radialGradient>
 <filter id="shadowFar" x="-.3" y="-.3" width="1.6" height="1.6"><feGaussianBlur stdDeviation="26"/></filter>
 <filter id="shadowNear" x="-.2" y="-.2" width="1.4" height="1.4"><feGaussianBlur stdDeviation="9"/></filter>
 <filter id="shade" x="-.05" y="-.05" width="1.1" height="1.1"><feGaussianBlur stdDeviation="3.2"/></filter>
 <filter id="soft"><feGaussianBlur stdDeviation="6"/></filter>
 <clipPath id="tailClip"><path d="{lobes[0]}"/><path d="{lobes[1]}"/></clipPath>
 <clipPath id="finClip"><path d="{pectorals[0]}"/><path d="{pectorals[1]}"/><path d="{pelvics[0]}"/><path d="{pelvics[1]}"/></clipPath>
 <clipPath id="pecClip"><path d="{pectorals[0]}"/><path d="{pectorals[1]}"/></clipPath>
 <clipPath id="bodyClip"><path d="{body}"/></clipPath>
 <g id="silhouette"><path d="{lobes[0]}"/><path d="{lobes[1]}"/><path d="{pectorals[0]}"/><path d="{pectorals[1]}"/><path d="{pelvics[0]}"/><path d="{pelvics[1]}"/><path d="{body}"/></g>
''' if foreground else ""
    vx, vy, vw, vh = view
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vx} {vy} {vw} {vh}">
<defs>{water_defs}
{koi_defs}</defs>
{water}
{emblem}
{grain}
</svg>
'''


# ---------- 渲染与导出 ----------

def render(svg_path: pathlib.Path, size: int, work: pathlib.Path) -> Image.Image:
    """用 Chrome 无头模式把 SVG 渲染成透明背景的 RGBA 位图。"""
    html = work / f"render-{svg_path.stem}-{size}.html"
    png = work / f"render-{svg_path.stem}-{size}.png"
    html.write_text(
        f'<html><body style="margin:0;background:transparent">'
        f'<img src="{svg_path.as_uri()}" style="display:block;width:{size}px;height:{size}px"></body></html>',
        encoding="utf-8")
    subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars",
                    "--default-background-color=00000000", "--allow-file-access-from-files",
                    f"--window-size={size},{size}", f"--screenshot={png}", html.as_uri()],
                   check=True, capture_output=True)
    image = Image.open(png).convert("RGBA")
    if image.size != (size, size):
        raise RuntimeError(f"Chrome 渲染尺寸不符：{image.size} != {size}")
    return image


def superellipse_mask(size: int, body: float, exponent: float = 5.0, supersample: int = 4) -> Image.Image:
    """圆角方形遮罩（超椭圆，接近 Apple 的连续圆角），body 为主体占画布的比例。"""
    big = size * supersample
    mask = Image.new("L", (big, big), 0)
    half = big * body / 2
    c = big / 2
    points = []
    for i in range(720):
        a = 2 * math.pi * i / 720
        ca, sa = math.cos(a), math.sin(a)
        points.append((c + half * math.copysign(abs(ca) ** (2 / exponent), ca),
                       c + half * math.copysign(abs(sa) ** (2 / exponent), sa)))
    ImageDraw.Draw(mask).polygon(points, fill=255)
    return mask.resize((size, size), Image.LANCZOS)


def circle_mask(size: int, body: float = 1.0, supersample: int = 4) -> Image.Image:
    big = size * supersample
    mask = Image.new("L", (big, big), 0)
    inset = big * (1 - body) / 2
    ImageDraw.Draw(mask).ellipse((inset, inset, big - inset, big - inset), fill=255)
    return mask.resize((size, size), Image.LANCZOS)


def masked(image: Image.Image, mask: Image.Image) -> Image.Image:
    out = image.copy()
    out.putalpha(ImageChops.multiply(image.getchannel("A"), mask))
    return out


def save_png(image: Image.Image, path: pathlib.Path):
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)


def mac_icon(full: Image.Image, size: int) -> Image.Image:
    """macOS 图标模板：824/1024 的圆角方形主体，四周留白并带柔和投影。"""
    body = 824 / 1024
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    inner = int(round(size * body))
    art = masked(full.resize((inner, inner), Image.LANCZOS), superellipse_mask(inner, 1.0))
    offset = (size - inner) // 2
    shadow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    shadow_alpha = Image.new("L", (size, size), 0)
    shadow_alpha.paste(art.getchannel("A"), (offset, offset + max(1, round(size * 10 / 1024))))
    shadow.putalpha(shadow_alpha.point(lambda a: int(a * 0.32)).filter(
        ImageFilter.GaussianBlur(max(0.5, size * 10 / 1024))))
    canvas.alpha_composite(shadow)
    canvas.alpha_composite(art, (offset, offset))
    return canvas


def export_harmony():
    """鸿蒙分层图标：前景与背景都是 1024 满铺方图、不留内边距，叠加后与 iOS 整图相同，由系统按场景裁切。

    启动窗口图标用整图裁成圆角方形。前景与背景只作为临时 SVG 渲染，不另存母版。
    """
    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        fg_svg = work / "harmony-foreground.svg"
        bg_svg = work / "harmony-background.svg"
        full_svg = work / "harmony-full.svg"
        fg_svg.write_text(icon_svg(background=False), encoding="utf-8")
        bg_svg.write_text(icon_svg(foreground=False), encoding="utf-8")
        full_svg.write_text(icon_svg(), encoding="utf-8")
        foreground = render(fg_svg, 2048, work).resize((1024, 1024), Image.LANCZOS)
        background = render(bg_svg, 2048, work).resize((1024, 1024), Image.LANCZOS).convert("RGB")
        full = render(full_svg, 2048, work)
    for folder in (HARMONY_APP_MEDIA, HARMONY_ENTRY_MEDIA):
        save_png(foreground, folder / "foreground.png")
        save_png(background, folder / "background.png")
    start = 288
    save_png(masked(full.resize((start, start), Image.LANCZOS), superellipse_mask(start, 1.0)),
             HARMONY_ENTRY_MEDIA / "startIcon.png")


def main():
    if not pathlib.Path(CHROME).exists():
        raise SystemExit(f"找不到 Chrome：{CHROME}，可用环境变量 CHROME 指定")
    if "--harmony-only" in sys.argv[1:]:
        export_harmony()
        print("鸿蒙图标已更新")
        return
    full_svg = BRANDING / "gei-wo-zhong-icon.svg"
    fg_svg = BRANDING / "gei-wo-zhong-icon-foreground.svg"
    bg_svg = BRANDING / "gei-wo-zhong-icon-background.svg"
    full_svg.write_text(icon_svg(), encoding="utf-8")
    fg_svg.write_text(icon_svg(ANDROID_FG_SCALE, ANDROID_FG_CENTER_Y, background=False), encoding="utf-8")
    bg_svg.write_text(icon_svg(foreground=False, view=ANDROID_BG_VIEW), encoding="utf-8")

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        full = render(full_svg, 2048, work)
        foreground = render(fg_svg, 1728, work)
        background = render(bg_svg, 1728, work)

    def full_at(size):
        return full.resize((size, size), Image.LANCZOS)

    # 母版与 iOS：不透明的满铺方图，系统自行裁圆角
    save_png(full_at(1024).convert("RGB"), BRANDING / "gei-wo-zhong-logo-master.png")
    save_png(full_at(1024).convert("RGB"), IOS_ICON)

    # Android：自适应图标的前景、背景（均为 108dp 图层）与旧版启动器图标（48dp）
    for density, factor in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
        folder = ANDROID_RES / f"mipmap-{density}"
        layer = (round(108 * factor),) * 2
        save_png(foreground.resize(layer, Image.LANCZOS), folder / "ic_launcher_foreground.png")
        save_png(background.resize(layer, Image.LANCZOS).convert("RGB"), folder / "ic_launcher_background.png")
        legacy = round(48 * factor)
        save_png(masked(full_at(legacy), superellipse_mask(legacy, 0.92)), folder / "ic_launcher.png")
        save_png(masked(full_at(legacy), circle_mask(legacy, 0.92)), folder / "ic_launcher_round.png")

    # Windows：圆角方形，多尺寸 ICO
    ico_sizes = [16, 24, 32, 48, 64, 128, 256]
    ico_images = [masked(full_at(s), superellipse_mask(s, 1.0)) for s in ico_sizes]
    ico_images[-1].save(DESKTOP_PACKAGING / "WinLottery.ico", format="ICO",
                        sizes=[(s, s) for s in ico_sizes], append_images=ico_images[:-1])

    # macOS：按系统图标模板生成 iconset，再用 iconutil 打包
    if shutil.which("iconutil"):
        with tempfile.TemporaryDirectory() as tmp:
            iconset = pathlib.Path(tmp) / "WinLottery.iconset"
            iconset.mkdir()
            for base in (16, 32, 128, 256, 512):
                mac_icon(full, base).save(iconset / f"icon_{base}x{base}.png")
                mac_icon(full, base * 2).save(iconset / f"icon_{base}x{base}@2x.png")
            subprocess.run(["iconutil", "-c", "icns", "-o", str(DESKTOP_PACKAGING / "WinLottery.icns"), str(iconset)],
                           check=True)
    else:
        print("未找到 iconutil，跳过 macOS .icns（需在 macOS 上运行）")

    # 鸿蒙：分层图标与启动窗口图标
    export_harmony()
    print("图标已更新")


if __name__ == "__main__":
    main()
