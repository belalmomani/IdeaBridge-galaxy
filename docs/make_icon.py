import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import math, os

BG = (10, 16, 32)

def sphere(size, cx, cy, r, c_light, c_dark):
    y, x = np.mgrid[0:size, 0:size].astype(np.float32)
    dx, dy = (x - cx) / r, (y - cy) / r
    d2 = dx * dx + dy * dy
    mask = d2 <= 1.0
    # light from upper-left
    lx, ly = -0.45, -0.5
    t = np.clip(1 - np.sqrt((dx - lx) ** 2 + (dy - ly) ** 2) / 1.5, 0, 1) ** 1.2
    rim = np.clip(d2, 0, 1) ** 4 * 0.25
    out = np.zeros((size, size, 4), np.float32)
    for i in range(3):
        out[..., i] = c_dark[i] + (c_light[i] - c_dark[i]) * t + 255 * rim * 0.15
    # soft edge
    edge = np.clip((1.0 - np.sqrt(d2)) * r / 1.5, 0, 1)
    out[..., 3] = np.where(mask, 255 * edge, 0)
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGBA")

def art(size, width_frac):
    """Transparent layer with the logo: two planets joined by a glowing bridge arc."""
    S = size * 2  # supersample
    layer = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    w = S * width_frac
    ox, oy = (S - w) / 2, (S - w) / 2 + w * 0.03
    P = lambda u, v: (ox + u * w, oy + v * w)

    a = P(0.24, 0.64); ra = 0.215 * w
    b = P(0.78, 0.56); rb = 0.15 * w
    mid = P(0.51, 0.18)  # control point of the bridge

    def bez(t):
        x = (1 - t) ** 2 * a[0] + 2 * (1 - t) * t * mid[0] + t * t * b[0]
        y = (1 - t) ** 2 * a[1] + 2 * (1 - t) * t * mid[1] + t * t * b[1]
        return x, y
    pts = [bez(i / 120) for i in range(121)]

    # glow of the bridge
    glow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.line(pts, fill=(120, 220, 255, 255), width=int(w * 0.07), joint="curve")
    glow = glow.filter(ImageFilter.GaussianBlur(w * 0.045))
    layer.alpha_composite(glow)
    # crisp bridge
    d = ImageDraw.Draw(layer)
    d.line(pts, fill=(190, 240, 255, 255), width=int(w * 0.028), joint="curve")

    # planets glow
    for (c, r, col) in ((a, ra, (140, 120, 255)), (b, rb, (90, 235, 215))):
        g = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        ImageDraw.Draw(g).ellipse([c[0] - r * 1.25, c[1] - r * 1.25, c[0] + r * 1.25, c[1] + r * 1.25], fill=col + (150,))
        layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(r * 0.35)))

    layer.alpha_composite(sphere(S, a[0], a[1], ra, (200, 190, 255), (70, 50, 190)))
    layer.alpha_composite(sphere(S, b[0], b[1], rb, (190, 255, 245), (20, 140, 150)))

    # spark node on the bridge (the "new idea")
    sx, sy = bez(0.5)
    sr = w * 0.05
    g = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(g).ellipse([sx - sr * 2, sy - sr * 2, sx + sr * 2, sy + sr * 2], fill=(255, 235, 150, 200))
    layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(sr)))
    ImageDraw.Draw(layer).ellipse([sx - sr, sy - sr, sx + sr, sy + sr], fill=(255, 244, 200, 255))

    # a few small stars
    rnd = np.random.RandomState(7)
    dd = ImageDraw.Draw(layer)
    for _ in range(9):
        u, v = rnd.uniform(0.05, 0.95), rnd.uniform(0.05, 0.95)
        px, py = P(u, v)
        if min(math.dist((px, py), a) - ra, math.dist((px, py), b) - rb) < w * 0.08:
            continue
        rr = w * rnd.uniform(0.006, 0.013)
        dd.ellipse([px - rr, py - rr, px + rr, py + rr], fill=(255, 255, 255, 190))
    return layer.resize((size, size), Image.LANCZOS)

def background(size):
    y, x = np.mgrid[0:size, 0:size].astype(np.float32) / size
    t = np.clip(1 - np.sqrt((x - 0.5) ** 2 + (y - 0.45) ** 2) / 0.8, 0, 1)
    out = np.zeros((size, size, 4), np.uint8)
    top, bot = np.array([22, 32, 70]), np.array(BG)
    for i in range(3):
        out[..., i] = (bot[i] + (top[i] - bot[i]) * t).astype(np.uint8)
    out[..., 3] = 255
    return Image.fromarray(out, "RGBA")

def full(size, frac):
    img = background(size); img.alpha_composite(art(size, frac)); return img

def round_icon(size, frac):
    img = full(size, frac)
    m = Image.new("L", (size * 4, size * 4), 0)
    ImageDraw.Draw(m).ellipse([0, 0, size * 4 - 1, size * 4 - 1], fill=255)
    img.putalpha(m.resize((size, size), Image.LANCZOS))
    return img

ROOT = "/home/claude/repo/IdeaBridge-galaxy-main"
legacy = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
fg = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
for d in legacy:
    base = f"{ROOT}/app/src/main/res/mipmap-{d}"
    full(legacy[d], 0.80).save(f"{base}/ic_launcher.png")
    round_icon(legacy[d], 0.74).save(f"{base}/ic_launcher_round.png")
    # adaptive foreground: art stays inside the central safe zone (66/108 of the canvas)
    art(fg[d], 0.56).save(f"{base}/ic_launcher_foreground.png")
# Play store icon: full square, 512x512, no rounded corners (Google applies the mask)
full(512, 0.80).convert("RGB").save(f"{ROOT}/store_icon_512.png", optimize=True)
print("done")
