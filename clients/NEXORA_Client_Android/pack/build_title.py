#!/usr/bin/env python3
"""Generate the NEXORA Bedrock start-screen logo texture using only Python stdlib."""
import struct, zlib
from pathlib import Path
W, H = 512, 128
pixels = bytearray(W * H * 4)
def put(x, y, rgba):
    if 0 <= x < W and 0 <= y < H:
        i = (y * W + x) * 4
        pixels[i:i+4] = bytes(rgba)
def rect(x0, y0, x1, y1, color):
    for y in range(y0, y1):
        for x in range(x0, x1):
            put(x, y, color)
# Transparent canvas, dark rounded-looking panel (square corners softened by inset rows).
rect(18, 8, W-18, H-8, (4, 13, 31, 245))
rect(30, 3, W-30, H-3, (4, 13, 31, 245))
for x in range(25, W-25):
    put(x, 8, (60, 178, 255, 255)); put(x, H-9, (60, 178, 255, 255))
for y in range(8, H-8):
    put(18, y, (60, 178, 255, 255)); put(W-19, y, (60, 178, 255, 255))
glyphs = {
'N': ["10001","11001","10101","10101","10011","10011","10001"],
'E': ["11111","10000","10000","11110","10000","10000","11111"],
'X': ["10001","01010","00100","00100","00100","01010","10001"],
'O': ["01110","10001","10001","10001","10001","10001","01110"],
'R': ["11110","10001","10001","11110","10100","10010","10001"],
'A': ["01110","10001","10001","11111","10001","10001","10001"]
}
word = "NEXORA"; scale = 12; spacing = 12
word_w = len(word) * 5 * scale + (len(word)-1)*spacing
sx = (W-word_w)//2; sy = 21
for n, ch in enumerate(word):
    for gy, row in enumerate(glyphs[ch]):
        for gx, bit in enumerate(row):
            if bit == "1":
                rect(sx+n*(5*scale+spacing)+gx*scale, sy+gy*scale,
                     sx+n*(5*scale+spacing)+(gx+1)*scale, sy+(gy+1)*scale,
                     (242, 250, 255, 255))
def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind+data)&0xffffffff)
raw = b"".join(b"\x00" + bytes(pixels[y*W*4:(y+1)*W*4]) for y in range(H))
png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">2I5B", W, H, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
out = Path(__file__).parent / "textures" / "ui" / "title.png"
out.parent.mkdir(parents=True, exist_ok=True)
out.write_bytes(png)
print(f"Generated {out} ({len(png)} bytes)")
