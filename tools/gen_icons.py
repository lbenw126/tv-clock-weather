#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 TV 时钟天气 App 的启动图标与 Android TV 横幅 banner。"""
import math
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

RES = "/workspace/TvClockWeather/res"
S = 1024  # 母版尺寸

MIPMAPS = {
    "mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192,
}

CJK_FONTS = [
    "/usr/share/fonts/truetype/wqy/wqy-microhei.ttc",
    "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc",
    "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
]


def find_cjk_font():
    for p in CJK_FONTS:
        if os.path.exists(p):
            return p
    return None


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def rounded_bg(size, radius, c_top, c_bot):
    """深色对角渐变圆角方形背景，返回 RGBA。"""
    yy, xx = np.mgrid[0:size, 0:size]
    t = (xx / size * 0.45 + yy / size * 0.55)
    arr = np.zeros((size, size, 4), dtype=np.uint8)
    for i in range(3):
        arr[..., i] = np.clip(c_top[i] + (c_bot[i] - c_top[i]) * t, 0, 255).astype(np.uint8)
    arr[..., 3] = 255
    img = Image.fromarray(arr, "RGBA")
    mask = Image.new("L", (size, size), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    img.putalpha(mask)
    return img


def polar(cx, cy, r, deg):
    a = math.radians(deg - 90)
    return cx + r * math.cos(a), cy + r * math.sin(a)


def draw_clock(d, cx, cy, r):
    """绘制时钟表盘：外环 + 刻度 + 时针分针 + 中心点。"""
    ring = max(6, int(r * 0.055))
    # 外环
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(230, 245, 255, 255), width=ring)
    # 刻度
    for i in range(12):
        ang = i * 30
        inner = r * (0.78 if i % 3 == 0 else 0.84)
        outer = r * 0.90
        x1, y1 = polar(cx, cy, inner, ang)
        x2, y2 = polar(cx, cy, outer, ang)
        w = max(4, int(r * 0.028)) if i % 3 == 0 else max(2, int(r * 0.014))
        col = (120, 220, 235, 255) if i % 3 == 0 else (170, 200, 215, 255)
        d.line([x1, y1, x2, y2], fill=col, width=w)
    # 时针（指向约 10 点）
    hx, hy = polar(cx, cy, r * 0.46, 305)
    d.line([cx, cy, hx, hy], fill=(255, 255, 255, 255), width=max(8, int(r * 0.075)))
    # 分针（指向约 2 点）
    mx, my = polar(cx, cy, r * 0.70, 60)
    d.line([cx, cy, mx, my], fill=(255, 255, 255, 255), width=max(6, int(r * 0.05)))
    # 中心点
    cr = max(10, int(r * 0.08))
    d.ellipse([cx - cr, cy - cr, cx + cr, cy + cr], fill=(255, 170, 70, 255))
    d.ellipse([cx - cr // 2, cy - cr // 2, cx + cr // 2, cy + cr // 2], fill=(255, 230, 180, 255))


def draw_sun(d, cx, cy, r):
    """绘制太阳：暖色圆 + 光芒。"""
    for i in range(12):
        ang = i * 30
        x1, y1 = polar(cx, cy, r * 1.15, ang)
        x2, y2 = polar(cx, cy, r * 1.55, ang)
        d.line([x1, y1, x2, y2], fill=(255, 190, 90, 255), width=max(4, int(r * 0.11)))
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(255, 205, 110, 255))


def draw_cloud(d, cx, cy, scale):
    """绘制云朵（三个圆叠加）。"""
    w = (235, 245, 255, 245)
    d.ellipse([cx - 0.9 * scale, cy - 0.35 * scale, cx + 0.2 * scale, cy + 0.45 * scale], fill=w)
    d.ellipse([cx - 0.35 * scale, cy - 0.75 * scale, cx + 0.6 * scale, cy + 0.4 * scale], fill=w)
    d.ellipse([cx + 0.15 * scale, cy - 0.3 * scale, cx + 1.05 * scale, cy + 0.5 * scale], fill=w)
    d.rounded_rectangle([cx - 0.85 * scale, cy, cx + 0.95 * scale, cy + 0.5 * scale],
                        radius=int(scale * 0.25), fill=w)


def make_icon():
    img = rounded_bg(S, int(S * 0.22), (16, 22, 34), (10, 14, 22))
    # 柔和光晕
    glow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([S * 0.15, S * 0.05, S * 0.85, S * 0.75], fill=(40, 90, 120, 70))
    glow = glow.filter(ImageFilter.GaussianBlur(S * 0.12))
    img = Image.alpha_composite(img, glow)

    d = ImageDraw.Draw(img)
    draw_clock(d, S * 0.47, S * 0.49, S * 0.30)
    draw_sun(d, S * 0.80, S * 0.21, S * 0.075)
    draw_cloud(d, S * 0.74, S * 0.79, S * 0.13)

    # 底部左侧小字 "TV" 点缀
    f = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", int(S * 0.075))
    d.text((S * 0.10, S * 0.82), "TV", font=f, fill=(120, 220, 235, 255))
    return img


def make_banner(icon, cjk_font):
    """Android TV 横幅 320x180（按 2x 绘制再缩小）。"""
    W, H = 640, 360
    yy, xx = np.mgrid[0:H, 0:W]
    t = xx / W
    arr = np.zeros((H, W, 4), dtype=np.uint8)
    for i in range(3):
        arr[..., i] = np.clip(14 + (26 - 14) * t + 6 * (yy / H), 0, 255).astype(np.uint8)
    arr[..., 3] = 255
    img = Image.fromarray(arr, "RGBA")
    # 左侧图标
    ic = icon.resize((245, 245), Image.LANCZOS)
    img.alpha_composite(ic, (25, 58))
    d = ImageDraw.Draw(img)
    if cjk_font:
        f1 = ImageFont.truetype(cjk_font, 68)
        f2 = ImageFont.truetype(cjk_font, 30)
        d.text((300, 105), "时钟天气", font=f1, fill=(240, 248, 255, 255))
        d.text((302, 200), "时间 · 天气 · 5 日预报", font=f2, fill=(120, 220, 235, 255))
    else:
        f1 = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 54)
        f2 = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 28)
        d.text((300, 105), "CLOCK & WEATHER", font=f1, fill=(240, 248, 255, 255))
        d.text((302, 195), "Time - Weather - 5-Day Forecast", font=f2, fill=(120, 220, 235, 255))
    return img.resize((320, 180), Image.LANCZOS)


def main():
    os.makedirs(RES + "/drawable-xhdpi", exist_ok=True)
    icon = make_icon()

    for name, size in MIPMAPS.items():
        d = RES + "/mipmap-" + name
        os.makedirs(d, exist_ok=True)
        icon.resize((size, size), Image.LANCZOS).save(d + "/ic_launcher.png")
        print("icon", name, size)

    cjk = find_cjk_font()
    banner = make_banner(icon, cjk)
    banner.save(RES + "/drawable-xhdpi/banner.png")
    print("banner 320x180, cjk font:", cjk)


if __name__ == "__main__":
    main()
