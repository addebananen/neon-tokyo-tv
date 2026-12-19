#!/usr/bin/env python3
"""Lists (and optionally extracts) a Rockchip resource.img (RSCE): boot logos and device trees.

Usage: rsce.py resource.img [outdir]
"""
import os
import struct
import sys

BLOCK = 512


def main():
    src = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else None
    with open(src, "rb") as f:
        head = f.read(BLOCK)
        if head[:4] != b"RSCE":
            raise SystemExit("not an RSCE resource image")
        # version u16, c_version u16, blks: header, tbl_offset, tbl_entry_blks, tbl_entry_num
        hdr_blks, tbl_off, entry_blks, entry_num = struct.unpack_from("<BBBI", head, 8)[0], \
            head[9], head[10], struct.unpack_from("<I", head, 11)[0]
        f.seek(tbl_off * BLOCK)
        for i in range(entry_num):
            ent = f.read(entry_blks * BLOCK)
            if ent[:4] != b"ENTR":
                break
            name = ent[4:260].split(b"\0", 1)[0].decode("latin-1")
            off_blk, size = struct.unpack_from("<II", ent, 260)
            extra = ""
            pos = f.tell()
            f.seek(off_blk * BLOCK)
            data = f.read(size)
            f.seek(pos)
            if data[:2] == b"BM":
                w, h = struct.unpack_from("<ii", data, 18)
                bpp, = struct.unpack_from("<H", data, 28)
                extra = f"  BMP {w}x{abs(h)} {bpp}bpp"
            print(f"{name:<40} {size:>10}{extra}")
            if out and name.lower().endswith(".bmp"):
                os.makedirs(out, exist_ok=True)
                with open(os.path.join(out, os.path.basename(name)), "wb") as o:
                    o.write(data)


if __name__ == "__main__":
    main()
