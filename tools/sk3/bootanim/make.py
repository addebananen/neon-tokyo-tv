#!/usr/bin/env python3
"""Builds the Deep Blue boot animation for Neon Tokyo OS from Adrian's own Deep Blue film.

Usage: make.py <deepblue.mp4> <font.ttf> <width> <height> <out bootanimation.zip> [preview.mp4]

part0 (once, 3 s): the sea fades up from black, the NEON TOKYO wordmark settles in with a soft
cyan glow while its letter spacing closes. part1 (loops while Android boots, 3 s): a seamless
cross-faded loop of the same water. part2 (plays once when boot completes, 0.8 s): the wordmark
lets go, so Neon Home, which opens on the same film, takes over without a cut.
Frames are JPEG (Android 12's bootanimation decodes them) and stored uncompressed in the zip.
"""
import io
import math
import os
import subprocess
import sys
import tempfile
import zipfile

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

FPS = 30
START = 6.0          # seconds into the film: whale-free calm water with light rays
P0, P1, P2 = 3.0, 3.0, 0.8
XFADE = 0.6          # seconds of cross-fade that close the loop
QUALITY = 88


def frames(video, w, h, start, seconds):
    cmd = ["ffmpeg", "-v", "error", "-ss", f"{start}", "-i", video, "-t", f"{seconds}",
           "-vf", f"fps={FPS},scale={w}:{h}:flags=lanczos,format=rgb24", "-f", "rawvideo", "-"]
    raw = subprocess.run(cmd, check=True, capture_output=True).stdout
    size = w * h * 3
    return [Image.frombuffer("RGB", (w, h), raw[i:i + size]) for i in range(0, len(raw) - size + 1, size)]


def ease(t):
    t = min(max(t, 0.0), 1.0)
    return 1 - (1 - t) ** 3


def wordmark(font_path, w, h, spacing_em, glow_alpha):
    """RGBA layer with NEON TOKYO in the darker water under the girl, clear of the light."""
    size = int(h * 0.075)
    font = ImageFont.truetype(font_path, size)
    text = "NEON TOKYO"
    gap = spacing_em * size
    widths = [font.getlength(c) for c in text]
    total = sum(widths) + gap * (len(text) - 1)
    x = (w - total) / 2
    y = h * 0.76 - size / 2
    layer = Image.new("L", (w, h), 0)
    d = ImageDraw.Draw(layer)
    for c, cw in zip(text, widths):
        d.text((x, y), c, font=font, fill=255)
        x += cw + gap
    # thin rule under the word, like the Home clock divider
    rule_w = total * 0.18
    ry = y + size * 1.45
    d.rectangle([(w - rule_w) / 2, ry, (w + rule_w) / 2, ry + max(1, h // 720)], fill=150)
    glow = layer.filter(ImageFilter.GaussianBlur(h / 90)).point(lambda v: int(v * glow_alpha))
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # a deep-navy halo first, so the letters hold on bright water too
    shadow = Image.new("RGBA", (w, h), (0, 14, 28, 0))
    shadow.putalpha(layer.filter(ImageFilter.GaussianBlur(h / 60)).point(lambda v: int(min(255, v * 1.6) * 0.55)))
    out = Image.alpha_composite(out, shadow)
    cyan = Image.new("RGBA", (w, h), (127, 246, 255, 0))
    cyan.putalpha(glow)
    out = Image.alpha_composite(out, cyan)
    white = Image.new("RGBA", (w, h), (241, 253, 255, 0))
    white.putalpha(layer)
    return Image.alpha_composite(out, white)


def vignette(w, h):
    small = Image.new("L", (64, 36), 0)
    px = small.load()
    for j in range(36):
        for i in range(64):
            dx, dy = (i - 31.5) / 32, (j - 17.5) / 18
            px[i, j] = int(min(1.0, (dx * dx + dy * dy) ** 0.5 * 0.75) ** 2 * 150)
    return small.resize((w, h), Image.BICUBIC)


def main():
    video, font_path, w, h, out = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]), sys.argv[5]
    preview = sys.argv[6] if len(sys.argv) > 6 else None
    total = P0 + P1 + XFADE + P2
    src = frames(video, w, h, START, total + 0.2)
    shade = Image.new("RGB", (w, h), (0, 10, 18))
    vig = vignette(w, h)
    src = [Image.composite(shade, f, vig) for f in src]
    n0, n1, nx, n2 = int(P0 * FPS), int(P1 * FPS), int(XFADE * FPS), int(P2 * FPS)
    final_mark = wordmark(font_path, w, h, 0.32, 0.55)
    marks = {}

    def mark_at(t):
        # letter spacing closes from 0.55 em to 0.32 em while the word fades in
        k = round(ease((t - 0.7) / 1.5) * 20) / 20
        if k >= 1:
            return final_mark
        if k not in marks:
            marks[k] = wordmark(font_path, w, h, 0.55 - 0.23 * k, 0.55)
        return marks[k]

    def compose(base, mark, alpha, black):
        img = base.convert("RGBA")
        if alpha > 0:
            m = mark.copy()
            m.putalpha(m.getchannel("A").point(lambda v: int(v * alpha)))
            img = Image.alpha_composite(img, m)
        img = img.convert("RGB")
        if black > 0:
            img = Image.blend(img, Image.new("RGB", (w, h)), black)
        return img

    parts = {"part0": [], "part1": [], "part2": []}
    for i in range(n0):
        t = i / FPS
        parts["part0"].append(compose(src[n1 + i], mark_at(t), ease((t - 0.7) / 1.3), 1 - ease(t / 1.1)))
    # part0 ends on src[n0+n1-1] and the loop opens on src[n0+n1], so nothing jumps going in.
    # loop: frames n0 .. n0+n1, with the first nx frames blended toward the frames after the loop end
    for i in range(n1):
        base = src[n0 + i]
        if i < nx:
            base = Image.blend(src[n0 + n1 + i], base, i / nx)
        parts["part1"].append(compose(base, final_mark, 1.0, 0))
    for i in range(n2):
        a = 1 - ease(i / (n2 - 1))
        parts["part2"].append(compose(src[n0 + n1 + i], final_mark, a, 0))

    with zipfile.ZipFile(out, "w", zipfile.ZIP_STORED) as z:
        z.writestr("desc.txt", f"{w} {h} {FPS}\np 1 0 part0\np 0 0 part1\nc 1 0 part2\n")
        for name, imgs in parts.items():
            for k, img in enumerate(imgs):
                buf = io.BytesIO()
                img.save(buf, "JPEG", quality=QUALITY, optimize=True)
                z.writestr(f"{name}/{k:03d}.jpg", buf.getvalue())
    print(f"{out}: {os.path.getsize(out) // 1024} KB, frames {[len(v) for v in parts.values()]}")

    if preview:
        with tempfile.TemporaryDirectory() as td:
            seq = parts["part0"] + parts["part1"] * 2 + parts["part2"]
            for k, img in enumerate(seq):
                img.save(os.path.join(td, f"{k:04d}.jpg"), quality=90)
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-framerate", str(FPS), "-i", os.path.join(td, "%04d.jpg"),
                            "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "20", preview], check=True)


if __name__ == "__main__":
    main()
