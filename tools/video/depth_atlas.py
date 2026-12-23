"""Deep Blue's depth through the film, as one texture the GPU relights the film in layers with.
    python3 depth_atlas.py depth8.npy ../../app/src/os/assets/tide/depth.bin
depth8.npy: Depth Anything V2 small (Apache-2.0) run on every 1/8 s of the film at 924x518 and kept
at 512x288 (raw values), see depth_film.py. Each 1/8 s becomes a 256x144 tile, 16 across and 25
down (4096x3600, 400 tiles = 50 s), two bytes a texel as GL_LUMINANCE_ALPHA:
    L = nearness (tide.nearness: the whale near, the girl and the fish in front of their water)
    A = the water just outside a near shape, where the neon rim goes (tide.layers' "outer")
so FS_TIDE reads two texels a pixel (this 1/8 s and the next) and needs no blur of its own.
"""
import sys, numpy as np, cv2
import tide

COLS, ROWS, TW, TH = 16, 25, 256, 144

def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)

raw = np.load(sys.argv[1], mmap_mode='r')
frames = raw.shape[0]
assert frames <= COLS * ROWS, frames
sample = np.asarray(raw[::10], np.float32)
lo, hi = np.percentile(sample, 2), np.percentile(sample, 99.5)
atlas = np.zeros((ROWS * TH, COLS * TW, 2), np.uint8)
for i in range(frames):
    d = np.clip((np.asarray(raw[i], np.float32) - lo) / (hi - lo), 0, 1)
    n = tide.nearness(d)
    W = n.shape[1]
    near = smooth(.45, .8, n)
    o1 = np.clip((cv2.GaussianBlur(n, (0, 0), W / 480) - n) * 9, 0, 1)
    o2 = np.clip((cv2.GaussianBlur(n, (0, 0), W / 140) - n) * 5, 0, 1)
    outer = np.maximum(o1, o2 * .55) * (1 - near)
    t = np.dstack([cv2.resize(n, (TW, TH), interpolation=cv2.INTER_AREA),
                   cv2.resize(outer, (TW, TH), interpolation=cv2.INTER_AREA)])
    r, c = divmod(i, COLS)
    atlas[r * TH:(r + 1) * TH, c * TW:(c + 1) * TW] = (np.clip(t, 0, 1) * 255 + .5).astype(np.uint8)
# the last tiles (if the film ran short of 400) hold the first frame, so the loop's seam blends to it
for i in range(frames, COLS * ROWS):
    r, c = divmod(i, COLS)
    atlas[r * TH:(r + 1) * TH, c * TW:(c + 1) * TW] = atlas[0:TH, 0:TW]
atlas.tofile(sys.argv[2])
cv2.imwrite(sys.argv[2] + '.png', np.dstack([atlas[..., 0], atlas[..., 1], np.zeros_like(atlas[..., 0])]))
print(frames, 'frames', atlas.shape, 'lo/hi', round(float(lo), 3), round(float(hi), 3))
