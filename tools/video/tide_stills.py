"""Deep Blue's painting relit in each look, for the OS Home to show while the film loads (and in its
place on a TV that can't play it), so the change to the relit film never shows. From tools/video:
    python3 tide_stills.py ../../app/src/main/res/drawable-nodpi/home_style_deepblue.webp ../../app/src/os/assets/tide deepblue_painting_depth.png
deepblue_painting_depth.png: the painting's depth from Depth Anything V2 small (depth_still.py), so the near shapes
(the whale, the girl, the fish) get their neon rim and the far water its haze.
"""
import sys, os, cv2, numpy as np
import tide

src, out = sys.argv[1], sys.argv[2]
img = cv2.cvtColor(cv2.imread(src), cv2.COLOR_BGR2RGB).astype(np.float32) / 255
def read_depth(path):
    return cv2.imread(path, cv2.IMREAD_GRAYSCALE).astype(np.float32) / 255 if path.endswith('.png') else np.load(path)
depth = tide.nearness(read_depth(sys.argv[3])) if len(sys.argv) > 3 else None
# A still stands still, so a glowing mote frozen under Home's words stays there for as long as it
# shows (round 23: one sat by the Home tab in every look): none under the clock, the tabs and
# the row names on the left, nor under the buttons at the top right. The live film's move on.
H, W = img.shape[:2]
u, v = np.meshgrid((np.arange(W) + .5) / W, (np.arange(H) + .5) / H)
def box(x0, x1, y0, y1, f=.035):
    return (tide.smooth(x0 - f, x0, u) * (1 - tide.smooth(x1, x1 + f, u))
            * tide.smooth(y0 - f, y0, v) * (1 - tide.smooth(y1, y1 + f, v)))
quiet = 1 - np.maximum(box(0.0, 0.40, 0.03, 0.52), box(0.74, 1.0, 0.0, 0.15))
only = set(os.environ.get('LOOKS', '').split(',')) - {''}
for k in tide.LOOKS:
    p = tide.params(k)
    if p['mix'] <= 0: continue          # day is the painting as made
    if only and k not in only: continue
    o = tide.tide(img, p, t=3.0, depth=depth, quiet=quiet)
    o8 = cv2.cvtColor((np.clip(o, 0, 1) * 255 + .5).astype(np.uint8), cv2.COLOR_RGB2BGR)
    path = os.path.join(out, f'still_{k}.webp')
    cv2.imwrite(path, o8, [cv2.IMWRITE_WEBP_QUALITY, 82])
    print(k, os.path.getsize(path) // 1024, 'KB')
