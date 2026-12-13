#!/usr/bin/env python3
# 生成一个简单的应用图标（192x192 RGBA PNG），无需 PIL
import struct, zlib, sys, os

W = H = 192
BG = (0x8E, 0x2D, 0x2D, 255)      # 深红
PAGE = (0xFA, 0xF3, 0xE4, 255)    # 纸色
EDGE = (0xD8, 0xC8, 0xA8, 255)
SPINE = (0x6E, 0x1F, 0x1F, 255)
ACCENT = (0xFF, 0xD2, 0x6E, 255)

img = [[BG for _ in range(W)] for _ in range(H)]

def rect(x0, y0, x1, y1, c):
    for y in range(max(0, y0), min(H, y1)):
        row = img[y]
        for x in range(max(0, x0), min(W, x1)):
            row[x] = c

# 圆角：把四角涂成透明
R = 34
for y in range(H):
    for x in range(W):
        dx = min(x, W - 1 - x)
        dy = min(y, H - 1 - y)
        if dx < R and dy < R:
            ddx = R - dx
            ddy = R - dy
            if ddx * ddx + ddy * ddy > R * R:
                img[y][x] = (0, 0, 0, 0)

# 书本两页
rect(34, 52, 92, 146, PAGE)
rect(100, 52, 158, 146, PAGE)
# 书脊
rect(92, 52, 100, 146, SPINE)
# 页边阴影
rect(34, 52, 92, 56, EDGE)
rect(100, 52, 158, 56, EDGE)
rect(34, 142, 92, 146, EDGE)
rect(100, 142, 158, 146, EDGE)

# 文字线条（模拟行）
for i in range(6):
    y = 66 + i * 12
    rect(42, y, 84, y + 4, (0x9A, 0x8B, 0x70, 255))
    rect(108, y, 150, y + 4, (0x9A, 0x8B, 0x70, 255))

# 下载箭头（底部）
rect(90, 150, 102, 170, ACCENT)
rect(78, 158, 114, 166, ACCENT)
for i in range(7):
    rect(84 - i, 162 + i, 108 + i, 170 + i, ACCENT)

raw = b"".join(b"\x00" + bytes(v for px in row for v in px) for row in img)

def chunk(tag, data):
    c = struct.pack(">I", len(data)) + tag + data
    return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

png = b"\x89PNG\r\n\x1a\n"
png += chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 6, 0, 0, 0))
png += chunk(b"IDAT", zlib.compress(raw, 9))
png += chunk(b"IEND", b"")

out = sys.argv[1] if len(sys.argv) > 1 else "ic_launcher.png"
os.makedirs(os.path.dirname(out) or ".", exist_ok=True)
open(out, "wb").write(png)
print("wrote", out, len(png), "bytes")
