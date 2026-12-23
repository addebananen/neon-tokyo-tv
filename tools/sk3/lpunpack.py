#!/usr/bin/env python3
"""Lists and extracts the logical partitions of a raw (non-sparse) Android super.img.

Usage: lpunpack.py super.img [outdir [name ...]]

Implements just enough of the liblp format (geometry at 4096, primary metadata slot 0 at
12288, linear extents) to read what a Rockchip build writes. Without outdir it only lists.
"""
import os
import struct
import sys

GEOMETRY_MAGIC = 0x616C4467
HEADER_MAGIC = 0x414C5030
SECTOR = 512


def main():
    src = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else None
    wanted = set(sys.argv[3:])
    with open(src, "rb") as f:
        f.seek(4096)
        geo = f.read(52)
        magic, struct_size = struct.unpack_from("<II", geo, 0)
        if magic != GEOMETRY_MAGIC:
            raise SystemExit("not a super image (no LP geometry); sparse? run simg2img first")
        metadata_max, slots, block_size = struct.unpack_from("<III", geo, 40)
        f.seek(4096 + 4096 * 2)
        hdr = f.read(256)
        hmagic, major, minor, header_size = struct.unpack_from("<IHHI", hdr, 0)
        if hmagic != HEADER_MAGIC:
            raise SystemExit("bad LP header magic")
        tables_size, = struct.unpack_from("<I", hdr, 44)
        p_off, p_num, p_size = struct.unpack_from("<III", hdr, 80)
        e_off, e_num, e_size = struct.unpack_from("<III", hdr, 92)
        g_off, g_num, g_size = struct.unpack_from("<III", hdr, 104)
        f.seek(4096 + 4096 * 2 + header_size)
        tables = f.read(tables_size)
        groups = [tables[g_off + i * g_size:g_off + i * g_size + 36].split(b"\0", 1)[0].decode()
                  for i in range(g_num)]
        extents = [struct.unpack_from("<QIQI", tables, e_off + i * e_size) for i in range(e_num)]
        print(f"LP metadata v{major}.{minor}, {slots} slots, block {block_size}, groups {groups}")
        for i in range(p_num):
            base = p_off + i * p_size
            name = tables[base:base + 36].split(b"\0", 1)[0].decode()
            attrs, first, count, group = struct.unpack_from("<IIII", tables, base + 36)
            mine = extents[first:first + count]
            size = sum(n * SECTOR for n, _, _, _ in mine)
            print(f"{name:<24} {size:>12} bytes  group {groups[group] if group < len(groups) else group}"
                  f"  attrs {attrs:#x}  extents {count}")
            if not out or size == 0 or (wanted and name not in wanted):
                continue
            os.makedirs(out, exist_ok=True)
            with open(os.path.join(out, name + ".img"), "wb") as o:
                for nsec, ttype, tdata, _ in mine:
                    if ttype != 0:
                        o.write(b"\0" * nsec * SECTOR)
                        continue
                    f.seek(tdata * SECTOR)
                    left = nsec * SECTOR
                    while left:
                        buf = f.read(min(left, 8 << 20))
                        o.write(buf)
                        left -= len(buf)


if __name__ == "__main__":
    main()
