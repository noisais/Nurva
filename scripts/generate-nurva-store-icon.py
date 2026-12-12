#!/usr/bin/env python3
"""Render the Nurva adaptive launcher mark as a 512px store icon."""

import math
import struct
import zlib
from pathlib import Path


SIZE = 512
SCALE = 3
ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "fastlane/metadata/android/en-US/images/icon.png"
BACKGROUND = (11, 16, 32)
LAVENDER = (185, 168, 255)
TEAL = (86, 224, 208)
WHITE = (245, 246, 250)


def rounded_rect_distance(x, y, left, top, right, bottom, radius):
    dx = abs(x - (left + right) / 2) - ((right - left) / 2 - radius)
    dy = abs(y - (top + bottom) / 2) - ((bottom - top) / 2 - radius)
    return math.hypot(max(dx, 0), max(dy, 0)) + min(max(dx, dy), 0) - radius


def line_distance(x, y, start, end):
    sx, sy = start
    ex, ey = end
    dx, dy = ex - sx, ey - sy
    length_squared = dx * dx + dy * dy
    projection = max(0, min(1, ((x - sx) * dx + (y - sy) * dy) / length_squared))
    return math.hypot(x - (sx + projection * dx), y - (sy + projection * dy))


def icon_color(x, y):
    # Geometry mirrors app/src/main/res/drawable-v24/ic_launcher_foreground.xml.
    scale = SIZE / 108
    point = (x / scale, y / scale)
    color = BACKGROUND
    if abs(rounded_rect_distance(*point, 23, 25, 56, 83, 8)) <= 2:
        color = LAVENDER
    if abs(rounded_rect_distance(*point, 47, 31, 81, 85, 8)) <= 2:
        color = TEAL
    if (
        line_distance(*point, (42, 51), (54, 61)) <= 2
        or line_distance(*point, (54, 61), (67, 48)) <= 2
    ):
        color = WHITE
    return color


def png_chunk(kind, data):
    payload = kind + data
    return struct.pack(">I", len(data)) + payload + struct.pack(">I", zlib.crc32(payload) & 0xFFFFFFFF)


def main():
    rows = bytearray()
    for y in range(SIZE):
        rows.append(0)
        for x in range(SIZE):
            samples = [0, 0, 0]
            for sy in range(SCALE):
                for sx in range(SCALE):
                    color = icon_color(x + (sx + 0.5) / SCALE, y + (sy + 0.5) / SCALE)
                    for channel in range(3):
                        samples[channel] += color[channel]
            rows.extend(channel // (SCALE * SCALE) for channel in samples)

    header = struct.pack(">2I5B", SIZE, SIZE, 8, 2, 0, 0, 0)
    content = b"\x89PNG\r\n\x1a\n"
    content += png_chunk(b"IHDR", header)
    content += png_chunk(b"IDAT", zlib.compress(bytes(rows), 9))
    content += png_chunk(b"IEND", b"")
    OUTPUT.write_bytes(content)


if __name__ == "__main__":
    main()
