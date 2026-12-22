"""Generate Heatmark's original dot-atlas mark and all launcher sizes.

Run: python3 scripts/generate_launcher_icon.py
Only generated icon assets are overwritten. No third-party image dependency.
"""
from pathlib import Path
import math
import struct
import zlib

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
COLORS = ["#6DBFA5", "#4968AC", "#9E4D91", "#F2B544", "#F4ED62"]
BG = "#101C24"


def circles():
    result = []
    for row in range(-3, 4):
        for col in range(-3, 4):
            radial = math.hypot(row, col) / 3.5
            if radial <= 1:
                band = min(4, max(0, round((1 - radial) * 5)))
                result.append((54 + col * 6.4, 50 + row * 6.4, 2.8 - radial * 0.8, COLORS[band]))
    # A small location tail distinguishes the mark from a generic loading grid.
    result.extend([(47.6, 75.6, 2.1, COLORS[2]), (54, 75.6, 2.5, COLORS[3]),
                   (60.4, 75.6, 2.1, COLORS[2]), (54, 82, 1.8, COLORS[0])])
    return result


def vector(monochrome=False):
    paths = []
    for x, y, r, color in circles():
        path = f"M{x-r:.3f},{y:.3f}a{r:.3f},{r:.3f} 0,1 0,{r*2:.3f},0a{r:.3f},{r:.3f} 0,1 0,{-r*2:.3f},0"
        paths.append(f'    <path android:fillColor="{"#FFFFFF" if monochrome else color}" android:pathData="{path}" />')
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" '
            'android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
            + "\n".join(paths) + "\n</vector>\n")


def png(size, shape=None):
    # 3x supersampling for crisp, identical artwork at every density.
    high = size * 3
    rgba = bytes.fromhex(BG[1:]) + b"\xff"
    pixels = bytearray(rgba * (high * high))
    if shape:
        for py in range(high):
            for px in range(high):
                dx, dy = abs((px + .5) / high - .5), abs((py + .5) / high - .5)
                inside = dx*dx + dy*dy <= .48**2 if shape == "round" else (max(dx-.30, 0)**2 + max(dy-.30, 0)**2 <= .18**2)
                if not inside:
                    pixels[(py*high+px)*4+3] = 0
    scale = high / 108
    for x, y, radius, color in circles():
        x, y, radius = x * scale, y * scale, radius * scale
        paint = bytes.fromhex(color[1:]) + b"\xff"
        for py in range(max(0, int(y-radius)), min(high, math.ceil(y+radius))):
            for px in range(max(0, int(x-radius)), min(high, math.ceil(x+radius))):
                if (px + .5 - x)**2 + (py + .5 - y)**2 <= radius**2:
                    at = (py * high + px) * 4
                    pixels[at:at+4] = paint
    scanlines = bytearray()
    for py in range(size):
        scanlines.append(0)
        for px in range(size):
            for channel in range(4):
                scanlines.append(sum(pixels[((py*3+dy)*high+px*3+dx)*4+channel]
                                     for dy in range(3) for dx in range(3)) // 9)
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind+data))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(bytes(scanlines), 9)) + chunk(b"IEND", b""))


def main():
    drawable = RES / "drawable"
    (drawable / "heatmark_mark.xml").write_text(vector())
    (drawable / "heatmark_mark_monochrome.xml").write_text(vector(True))
    (drawable / "heatmark_icon_background.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">'
        f'<solid android:color="{BG}" /></shape>\n')
    adaptive = RES / "mipmap-anydpi-v26"
    for name in ["heatmark_launcher", "heatmark_launcher_round"]:
        (adaptive / f"{name}.xml").write_text(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@drawable/heatmark_icon_background" />\n'
            '    <foreground android:drawable="@drawable/heatmark_mark" />\n'
            '    <monochrome android:drawable="@drawable/heatmark_mark_monochrome" />\n'
            '</adaptive-icon>\n')
        for density, size in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
            (RES / f"mipmap-{density}" / f"{name}.png").write_bytes(png(size, "round" if name.endswith("round") else "square"))
    (ROOT / "design/heatmark-icon.png").write_bytes(png(512))
    print("Generated adaptive, monochrome, five legacy densities and 512px preview.")


if __name__ == "__main__":
    main()
