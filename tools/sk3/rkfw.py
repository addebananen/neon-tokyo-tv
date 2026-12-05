#!/usr/bin/env python3
"""Unpacks a Rockchip update.img (RKFW wrapper around an RKAF package) into its parts.

Usage: rkfw.py update.img outdir

Read-only toward the input. Writes each part (parameter.txt, MiniLoaderAll.bin, boot.img,
super.img ...) to outdir and prints a table of what it found. Layout follows the open
afptool / img_unpack sources: RKAF header with up to 16 parts of 112 bytes each.
"""
import os
import struct
import sys

PART = struct.Struct("<32s60sIIIII")  # name, filename, nand_size, pos, nand_addr, padded_size, size


def cstr(b):
    return b.split(b"\0", 1)[0].decode("latin-1").strip()


def find_rkaf(f, size):
    """RKFW keeps the RKAF image at image_offset; scan for the magic as a fallback."""
    f.seek(0)
    head = f.read(64)
    if head[:4] == b"RKAF":
        return 0
    if head[:4] == b"RKFW":
        image_offset, image_length = struct.unpack_from("<II", head, 33)
        f.seek(image_offset)
        if f.read(4) == b"RKAF":
            return image_offset
    step = 1 << 20
    pos = 0
    while pos < size:
        f.seek(pos)
        chunk = f.read(step + 4)
        i = chunk.find(b"RKAF")
        if i >= 0:
            return pos + i
        pos += step
    raise SystemExit("no RKAF package inside " + f.name)


def main():
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    size = os.path.getsize(src)
    with open(src, "rb") as f:
        head = f.read(64)
        if head[:4] == b"RKFW":
            loader_off, loader_len = struct.unpack_from("<II", head, 25)
            f.seek(loader_off)
            with open(os.path.join(out, "_rkfw_loader.bin"), "wb") as o:
                o.write(f.read(loader_len))
        base = find_rkaf(f, size)
        f.seek(base)
        hdr = f.read(0x8C + 16 * PART.size)
        length, = struct.unpack_from("<I", hdr, 4)
        model = cstr(hdr[8:0x2A])
        manufacturer = cstr(hdr[0x48:0x80])
        version, num_parts = struct.unpack_from("<II", hdr, 0x84)
        print(f"RKAF at {base}, length {length}, model '{model}', manufacturer '{manufacturer}', "
              f"version 0x{version:08x}, {num_parts} parts")
        if num_parts > 16:
            raise SystemExit("bad part count")
        print(f"{'name':<24} {'file':<36} {'size':>12} {'nand_addr':>10}")
        for i in range(num_parts):
            name, filename, nand_size, pos, nand_addr, padded, psize = PART.unpack_from(hdr, 0x8C + i * PART.size)
            name, filename = cstr(name), cstr(filename)
            print(f"{name:<24} {filename:<36} {psize:>12} {nand_addr:>#10x}")
            if filename in ("", "SELF", "RESERVED") or psize == 0:
                continue
            if base + pos + psize > size:
                print(f"  !! {filename} runs past the end of the file (pos {pos}), skipped")
                continue
            dest = os.path.join(out, os.path.basename(filename))
            f.seek(base + pos)
            left = psize
            with open(dest, "wb") as o:
                while left:
                    buf = f.read(min(left, 8 << 20))
                    if not buf:
                        break
                    o.write(buf)
                    left -= len(buf)


if __name__ == "__main__":
    main()
