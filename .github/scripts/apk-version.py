"""The same app as another version, for the test of going back (os-versions.sh): its version code and
name changed in place in the built APK's binary manifest, and with "broken" its application class
misspelt, so it dies at every start. Usage: apk-version.py <in.apk> <out.apk> <code> <name> [broken]"""
import struct, sys, zipfile

src, out, code, name = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4]
broken = len(sys.argv) > 5
z = zipfile.ZipFile(src)
m = bytearray(z.read("AndroidManifest.xml"))


def swap(old, new):
    n = 0
    for enc in ("utf-16-le", "utf-8"):
        a, b = old.encode(enc), new.encode(enc)
        assert len(a) == len(b), (old, new)
        i = m.find(a)
        while i >= 0:
            m[i:i + len(a)] = b
            n += 1
            i = m.find(a, i + len(b))
    assert n, f"{old} is not in the manifest"


# The attributes' resource ids: the first of a start tag's attributes whose id is versionCode's
pos, ids, was = 8, [], None
while pos < len(m):
    kind, head, size = struct.unpack_from("<HHI", m, pos)
    if kind == 0x0180:
        ids = struct.unpack_from(f"<{(size - head) // 4}I", m, pos + head)
    if kind == 0x0102 and was is None:
        start, each, count = struct.unpack_from("<HHH", m, pos + head + 8)
        for i in range(count):
            at = pos + head + start + i * each
            key = struct.unpack_from("<I", m, at + 4)[0]
            if key < len(ids) and ids[key] == 0x0101021B:
                was = struct.unpack_from("<I", m, at + 16)[0]
                struct.pack_into("<I", m, at + 16, code)
    pos += size
assert was is not None, "no version code in the manifest"
# (the name: the pool's own words, the same length)
base = sys.argv[4].rsplit(".", 1)[0]
digits = len(name) - len(base) - 1
swap(f"{base}.{was // 10:0{digits}d}", name)
if broken:
    swap("com.lumera.app.LumeraApplication", "com.lumera.app.LumeraApplicatioX")
with zipfile.ZipFile(out, "w") as o:
    for i in z.infolist():
        if i.filename.startswith("META-INF/") and i.filename.rsplit(".", 1)[-1] in ("SF", "RSA", "MF"):
            continue
        o.writestr(i, bytes(m) if i.filename == "AndroidManifest.xml" else z.read(i.filename))
print(f"{was} -> {code} ({name}){' broken' if broken else ''}")
