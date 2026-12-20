"""Series banners, "Lattice Lock" design: a glowing lattice field, a padlock wrapped in qubit orbits, small text.

Usage: uv run --with pillow --with numpy python docs/articles/banners.py [--only devto,medium]
See BANNER_DESIGN.md for the idea. Renders at 2x and downsamples, so lines and glows stay smooth.
"""

import argparse
import math
import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
SS = 2  # supersampling factor

# name: (background top-left, background bottom-right, accent, companion)
PALETTES = {
    "teal": ("#03121c", "#0a2a3a", "#2dd4bf", "#38bdf8"),
    "violet": ("#0d0820", "#231147", "#a78bfa", "#f0abfc"),
    "amber": ("#140c04", "#2e1a08", "#fbbf24", "#fb7185"),
    "ice": ("#05101f", "#0f2744", "#7dd3fc", "#e0f2fe"),
    "lime": ("#06120a", "#0f2a18", "#a3e635", "#2dd4bf"),
    "magenta": ("#170614", "#33102c", "#f472b6", "#a78bfa"),
    "azure": ("#040b1f", "#0b1f4d", "#60a5fa", "#a5b4fc"),
    "coral": ("#160807", "#331512", "#fb923c", "#fcd34d"),
    "mint": ("#04130f", "#0b2b24", "#6ee7b7", "#93c5fd"),
    "rose": ("#13070d", "#2d0f1f", "#fda4af", "#c4b5fd"),
    "steel": ("#080c12", "#18222f", "#cbd5e1", "#38bdf8"),
}

# out path, size, palette, text, seed
BANNERS = {
    "readme": ("docs/images/banner.png", (1280, 400), "teal", "Quantum-safe Java", 3),
    # Dev.to's proxy serves covers at 1000x420; upload 2x so it downscales from a crisp source.
    "devto": ("docs/articles/devto/banner.png", (2000, 840), "azure", "Quantum-safe Java", 11),
    "dzone": ("docs/articles/dzone/banner.jpg", (1200, 628), "steel", "Govern the migration", 12),
    "medium": ("docs/articles/medium/banner.png", (1200, 627), "violet", "Already late?", 13),
    "linkedin": ("docs/articles/linkedin/banner.png", (1920, 1080), "ice", "Hybrid by design", 14),
    "substack": ("docs/articles/substack/banner.png", (1200, 630), "amber", "Check your JVM", 15),
    "infoq": ("docs/articles/infoq/banner.jpg", (1024, 768), "mint", "Standards to defaults", 16),
    "javapro": ("docs/articles/javapro/banner.png", (1200, 630), "coral", "Tested PQC in Java", 17),
    "hashnode": ("docs/articles/hashnode/banner.png", (1600, 840), "lime", "Explained with tests", 18),
    "hackernoon": ("docs/articles/hackernoon/banner.png", (1400, 600), "magenta", "Nobody noticed", 19),
}


def rgb(hex_color: str) -> tuple[int, int, int]:
    h = hex_color.lstrip("#")
    return tuple(int(h[i : i + 2], 16) for i in (0, 2, 4))


def font(size: int) -> ImageFont.FreeTypeFont:
    path = "/System/Library/Fonts/Avenir Next.ttc"
    for index in range(12):
        try:
            f = ImageFont.truetype(path, size, index=index)
        except OSError:
            break
        if f.getname()[1] == "Medium":
            return f
    return ImageFont.truetype("/System/Library/Fonts/Helvetica.ttc", size)


def background(w: int, h: int, top: str, bottom: str, accent: str, focus: tuple[float, float]) -> Image.Image:
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    t = np.clip((xx / w) * 0.6 + (yy / h) * 0.4, 0, 1)[..., None]
    img = np.array(rgb(top), np.float32) * (1 - t) + np.array(rgb(bottom), np.float32) * t
    # soft accent glow behind the focal point
    d = np.hypot((xx - focus[0]) / w, (yy - focus[1]) / h)
    glow = np.exp(-(d / 0.28) ** 2)[..., None] * 0.22
    img = img * (1 - glow) + np.array(rgb(accent), np.float32) * glow
    # gentle vignette
    v = np.hypot(xx / w - 0.5, yy / h - 0.5)
    img *= (1 - 0.35 * np.clip(v - 0.25, 0, 1))[..., None]
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))


def lattice(draw: ImageDraw.ImageDraw, w: int, h: int, focus, accent, companion, rng: random.Random) -> None:
    """Skewed 2D lattice: points, faint basis edges, brighter near the lock."""
    step = h / 7.5
    b1 = (step, step * 0.22)
    b2 = (step * 0.38, step)
    ax, cx = rgb(accent), rgb(companion)
    reach = max(w, h)
    for i in range(-30, 31):
        for j in range(-30, 31):
            x = focus[0] + i * b1[0] + j * b2[0]
            y = focus[1] + i * b1[1] + j * b2[1]
            if not (-step < x < w + step and -step < y < h + step):
                continue
            dist = math.hypot(x - focus[0], y - focus[1]) / reach
            fade = max(0.0, 1 - dist * 1.7)
            if fade <= 0:
                continue
            for nx, ny in ((x + b1[0], y + b1[1]), (x + b2[0], y + b2[1])):
                a = int(70 * fade)
                draw.line([(x, y), (nx, ny)], fill=(*cx, a), width=max(1, SS))
            r = (1.6 + 2.6 * fade) * SS
            a = int(90 + 165 * fade) if rng.random() > 0.15 else int(40 * fade)
            draw.ellipse([x - r, y - r, x + r, y + r], fill=(*ax, a))


def ellipse_points(cx, cy, rx, ry, angle, start=0.0, end=2 * math.pi, n=240):
    ca, sa = math.cos(angle), math.sin(angle)
    pts = []
    for k in range(n + 1):
        t = start + (end - start) * k / n
        x, y = rx * math.cos(t), ry * math.sin(t)
        pts.append((cx + x * ca - y * sa, cy + x * sa + y * ca))
    return pts


def lock_and_orbits(layer: Image.Image, focus, size, accent, companion, shade, rng: random.Random) -> None:
    d = ImageDraw.Draw(layer)
    ax, cx = rgb(accent), rgb(companion)
    fx, fy = focus
    s = size
    stroke = max(2, int(s * 0.035))
    bw, bh = s * 0.62, s * 0.5
    body = [fx - bw / 2, fy - bh * 0.15, fx + bw / 2, fy + bh * 0.85]
    # qubit orbits first: tilted ellipses with a bright state dot each; the lock body hides what passes behind it
    for k, (tilt, rx, ry) in enumerate(((0.35, 1.05, 0.34), (-0.55, 0.98, 0.28), (1.25, 0.9, 0.22))):
        pts = ellipse_points(fx, fy + bh * 0.2, s * rx, s * ry, tilt)
        color = (*(cx if k % 2 else ax), 150)
        d.line(pts, fill=color, width=max(1, stroke // 3), joint="curve")
        px, py = pts[rng.randrange(len(pts))]
        r = stroke * 0.8
        d.ellipse([px - r, py - r, px + r, py + r], fill=(255, 255, 255, 255))
    # padlock: shackle arc, filled body, keyhole
    sr = bw * 0.32
    d.arc([fx - sr, body[1] - sr * 1.15, fx + sr, body[1] + sr * 1.15], 180, 360, fill=(*ax, 255), width=stroke)
    d.rounded_rectangle(body, radius=s * 0.08, fill=(*rgb(shade), 235), outline=(*ax, 255), width=stroke)
    kr = s * 0.055
    ky = fy + bh * 0.28
    d.ellipse([fx - kr, ky - kr, fx + kr, ky + kr], outline=(*cx, 255), width=max(2, stroke // 2))
    d.line([(fx, ky + kr), (fx, ky + kr * 2.6)], fill=(*cx, 255), width=max(2, stroke // 2))


def glow(layer: Image.Image, radius: float) -> Image.Image:
    halo = layer.filter(ImageFilter.GaussianBlur(radius))
    return Image.alpha_composite(Image.alpha_composite(halo, halo), layer)


def grain(img: Image.Image, rng_seed: int) -> Image.Image:
    arr = np.asarray(img).astype(np.int16)
    noise = np.random.default_rng(rng_seed).normal(0, 3.0, arr.shape[:2])[..., None]
    return Image.fromarray(np.clip(arr + noise, 0, 255).astype(np.uint8))


# Feeds that show a centred crop (width/height): Medium's ~3:2 thumbnail, Dev.to's 1200x627 social card.
CROP = {"docs/articles/medium/banner.png": 1.5, "docs/articles/devto/banner.png": 1200 / 627}


def text_x(w: int, h: int, crop: float | None) -> float:
    """Left edge of the words: 7% in, or 5% inside the platform's centred crop."""
    return w * max(0.07, (1 - crop * h / w) / 2 + 0.05) if crop else w * 0.07


def render(size: tuple[int, int], palette: str, text: str, seed: int, crop: float | None = None) -> Image.Image:
    rng = random.Random(seed)
    top, bottom, accent, companion = PALETTES[palette]
    w, h = size[0] * SS, size[1] * SS
    focus = (w * (0.70 if text else 0.5), h * 0.47)
    img = background(w, h, top, bottom, accent, focus).convert("RGBA")

    grid = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    lattice(ImageDraw.Draw(grid), w, h, focus, accent, companion, rng)
    img = Image.alpha_composite(img, glow(grid, 3 * SS))

    lock = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    lock_and_orbits(lock, focus, min(w * 0.25, h * 0.52), accent, companion, bottom, rng)
    img = Image.alpha_composite(img, glow(lock, 10 * SS))
    img = Image.alpha_composite(img, glow(lock, 3 * SS))

    if text:
        d = ImageDraw.Draw(img)
        fsize = int(min(h * 0.075, w * 0.028))
        f = font(fsize)
        x, y = text_x(w, h, crop), h * 0.5 - fsize * 0.6
        d.line([(x, y - fsize * 0.55), (x + fsize * 1.4, y - fsize * 0.55)], fill=(*rgb(accent), 255),
               width=max(2, SS * 2))
        d.text((x, y), text, font=f, fill=(236, 242, 248, 255))

    out = img.convert("RGB").resize(size, Image.LANCZOS)
    return grain(out, seed)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--only", default="", help="comma-separated banner names")
    only = {n for n in parser.parse_args().only.split(",") if n}
    for name, (path, size, palette, text, seed) in BANNERS.items():
        if only and name not in only:
            continue
        out = ROOT / path
        out.parent.mkdir(parents=True, exist_ok=True)
        img = render(size, palette, text, seed, CROP.get(path))
        if out.suffix == ".jpg":
            img.save(out, quality=88, optimize=True, progressive=True)
        else:
            img.save(out, optimize=True)
        print(f"{name:11} {size[0]}x{size[1]} {out.stat().st_size // 1024} KB  {out.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
