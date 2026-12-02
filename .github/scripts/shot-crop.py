"""Prints a crop of a raw `adb exec-out screencap` (no -p) as a base64 PNG, halved, between markers.

The Siri test's artifacts can't always be fetched, its log can: this puts small shots in the log.
    shot-crop.py <raw> <name> <x0> <y0> <x1> <y1>
"""
import base64
import struct
import sys
import zlib

raw = open(sys.argv[1], "rb").read()
name = sys.argv[2]
x0, y0, x1, y1 = (int(v) for v in sys.argv[3:7])
w, h = struct.unpack("<II", raw[:8])
off = len(raw) - w * h * 4
x1, y1 = min(x1, w), min(y1, h)
rows = []
for y in range(y0, y1, 2):
    line = bytearray([0])
    base = off + y * w * 4
    for x in range(x0, x1, 2):
        p = base + x * 4
        line += raw[p:p + 3]
    rows.append(bytes(line))
cw = len(range(x0, x1, 2))
ch = len(rows)

def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", cw, ch, 8, 2, 0, 0, 0)) \
    + chunk(b"IDAT", zlib.compress(b"".join(rows), 9)) + chunk(b"IEND", b"")
text = base64.b64encode(png).decode()
print(f"BTSHOT-BEGIN {name}")
for i in range(0, len(text), 100):
    print("BTSHOT " + text[i:i + 100])
print(f"BTSHOT-END {name}")
