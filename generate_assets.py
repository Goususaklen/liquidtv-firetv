#!/usr/bin/env python3
import math
import os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

BASE = "/home/antigravity/LiquidTV/res"


def find_font(size, bold=False):
    candidates = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
    ]
    for path in candidates:
        if os.path.exists(path):
            return ImageFont.truetype(path, size)
    return ImageFont.load_default()


def add_radial_orb(img, cx, cy, radius, color, alpha):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    r, g, b = color
    steps = 36
    for i in range(steps, 0, -1):
        t = i / steps
        rad = radius * t
        a = int(alpha * ((1 - t) ** 1.75))
        if a <= 0:
            continue
        draw.ellipse([cx - rad, cy - rad, cx + rad, cy + rad], fill=(r, g, b, a))
    layer = layer.filter(ImageFilter.GaussianBlur(radius * 0.14))
    return Image.alpha_composite(img, layer)


def draw_liquid_icon_mark(size):
    """Render an ultra-clean iOS Liquid Glass rounded prism play/tv mark."""
    ss = size * 2
    img = Image.new("RGBA", (ss, ss), (8, 11, 20, 255))

    # Rich deep obsidian diagonal backdrop
    px = img.load()
    for y in range(ss):
        ty = y / max(1, ss - 1)
        for x in range(ss):
            tx = x / max(1, ss - 1)
            r = int(8 + 18 * (1 - ty) + 12 * tx)
            g = int(10 + 14 * (1 - ty) + 16 * (1 - tx))
            b = int(22 + 34 * (1 - ty) + 22 * tx)
            px[x, y] = (min(255, r), min(255, g), min(255, b), 255)

    # Liquid aurora glow orbs
    img = add_radial_orb(img, ss * 0.25, ss * 0.26, ss * 0.56, (56, 189, 248), 210)
    img = add_radial_orb(img, ss * 0.78, ss * 0.30, ss * 0.52, (168, 85, 247), 195)
    img = add_radial_orb(img, ss * 0.56, ss * 0.80, ss * 0.50, (244, 114, 182), 145)
    img = add_radial_orb(img, ss * 0.24, ss * 0.78, ss * 0.38, (45, 212, 191), 130)

    # Outer frosted glass squircle bezel
    pad = int(ss * 0.15)
    rad = int(ss * 0.22)
    glass_layer = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glass_layer)
    gd.rounded_rectangle([pad, pad, ss - pad, ss - pad], radius=rad, fill=(255, 255, 255, 36))
    gd.rounded_rectangle(
        [pad, pad, ss - pad, ss - pad],
        radius=rad,
        outline=(255, 255, 255, 195),
        width=max(3, int(ss * 0.015)),
    )

    # Inner specular top highlight arc
    hi = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    hd = ImageDraw.Draw(hi)
    hd.rounded_rectangle(
        [pad + int(ss * 0.02), pad + int(ss * 0.02), ss - pad - int(ss * 0.02), ss * 0.56],
        radius=int(rad * 0.88),
        fill=(255, 255, 255, 42),
    )
    hi = hi.filter(ImageFilter.GaussianBlur(ss * 0.025))
    mask = Image.new("L", (ss, ss), 0)
    ImageDraw.Draw(mask).rounded_rectangle([pad, pad, ss - pad, ss - pad], radius=rad, fill=255)
    glass_layer = Image.alpha_composite(glass_layer, Image.composite(hi, Image.new("RGBA", (ss, ss), (0, 0, 0, 0)), mask))

    # Crisp glass play droplet triangle centered inside
    cx, cy = ss * 0.52, ss * 0.50
    tri_r = ss * 0.175
    pts = [
        (cx - tri_r * 0.72, cy - tri_r * 0.96),
        (cx + tri_r * 1.04, cy),
        (cx - tri_r * 0.72, cy + tri_r * 0.96),
    ]
    glow_tri = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    ImageDraw.Draw(glow_tri).polygon(pts, fill=(255, 255, 255, 130))
    glow_tri = glow_tri.filter(ImageFilter.GaussianBlur(ss * 0.04))
    glass_layer = Image.alpha_composite(glass_layer, glow_tri)

    draw_tri = ImageDraw.Draw(glass_layer)
    draw_tri.polygon(pts, fill=(255, 255, 255, 238))

    # Subtle rounded edge dot highlight
    r_dot = int(ss * 0.032)
    draw_tri.ellipse(
        [pad + int(ss * 0.11), pad + int(ss * 0.10), pad + int(ss * 0.11) + r_dot * 2, pad + int(ss * 0.10) + r_dot * 2],
        fill=(255, 255, 255, 165),
    )

    out = Image.alpha_composite(img, glass_layer)
    # Apply subtle rounded square mask for clean launcher icon
    icon_mask = Image.new("L", (ss, ss), 0)
    ImageDraw.Draw(icon_mask).rounded_rectangle([0, 0, ss - 1, ss - 1], radius=int(ss * 0.22), fill=255)
    final = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    final.paste(out, (0, 0), icon_mask)
    return final.resize((size, size), Image.Resampling.LANCZOS)


def draw_tv_banner(w=640, h=360):
    """Render official 16:9 Fire TV Leanback Banner."""
    ss_w, ss_h = w * 2, h * 2
    img = Image.new("RGBA", (ss_w, ss_h), (7, 10, 18, 255))

    # Ambient liquid gradient orbs
    img = add_radial_orb(img, ss_w * 0.18, ss_h * 0.22, ss_h * 0.92, (56, 189, 248), 210)
    img = add_radial_orb(img, ss_w * 0.80, ss_h * 0.20, ss_h * 0.88, (139, 92, 246), 195)
    img = add_radial_orb(img, ss_w * 0.65, ss_h * 0.92, ss_h * 0.78, (236, 72, 153), 130)
    img = add_radial_orb(img, ss_w * 0.32, ss_h * 0.88, ss_h * 0.66, (45, 212, 191), 135)

    # Frosted pill plate across center
    overlay = Image.new("RGBA", (ss_w, ss_h), (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    mx, my = int(ss_w * 0.06), int(ss_h * 0.10)
    od.rounded_rectangle(
        [mx, my, ss_w - mx, ss_h - my],
        radius=int(ss_h * 0.14),
        fill=(255, 255, 255, 26),
        outline=(255, 255, 255, 110),
        width=4,
    )

    # Embedded Liquid icon tile on left
    icon_sz = int(ss_h * 0.40)
    icon_img = draw_liquid_icon_mark(icon_sz)
    ix = int(ss_w * 0.13)
    iy = (ss_h - icon_sz) // 2
    overlay.alpha_composite(icon_img, (ix, iy))

    # Crisp title typography sized to fit with generous margin inside the card
    title_font = find_font(int(ss_h * 0.185), bold=True)
    sub_font = find_font(int(ss_h * 0.060), bold=False)
    tx = ix + icon_sz + int(ss_w * 0.04)
    ty = iy + int(icon_sz * 0.14)
    od.text((tx, ty), "LiquidTV", font=title_font, fill=(255, 255, 255, 250))
    od.text((tx + 4, ty + int(ss_h * 0.22)), "LIQUID GLASS LAUNCHER", font=sub_font, fill=(220, 238, 255, 200))

    img = Image.alpha_composite(img, overlay)
    return img.resize((w, h), Image.Resampling.LANCZOS)


def main():
    for folder, sz in [
        ("mipmap-xhdpi", 96),
        ("mipmap-xxhdpi", 144),
        ("mipmap-xxxhdpi", 192),
    ]:
        out_path = os.path.join(BASE, folder, "ic_launcher.png")
        os.makedirs(os.path.dirname(out_path), exist_ok=True)
        draw_liquid_icon_mark(sz).save(out_path, "PNG")
        print("Wrote", out_path)

    banner_path = os.path.join(BASE, "drawable", "ic_banner.png")
    os.makedirs(os.path.dirname(banner_path), exist_ok=True)
    draw_tv_banner(640, 360).save(banner_path, "PNG")
    print("Wrote", banner_path)


if __name__ == "__main__":
    main()
