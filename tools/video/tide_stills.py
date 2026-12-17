"""Deep Blue's painting relit in each look, for the OS Home to show while the film loads (and in its
place on a TV that can't play it), so the change to the relit film never shows. From tools/video:
    python3 tide_stills.py ../../app/src/main/res/drawable-nodpi/home_style_deepblue.webp ../../app/src/os/assets/tide
"""
import sys, os, cv2, numpy as np
import tide

src, out = sys.argv[1], sys.argv[2]
img = cv2.cvtColor(cv2.imread(src), cv2.COLOR_BGR2RGB).astype(np.float32) / 255
for k in tide.LOOKS:
    p = tide.params(k)
    if p['mix'] <= 0: continue          # day is the painting as made
    o = tide.tide(img, p, t=3.0)
    o8 = cv2.cvtColor((np.clip(o, 0, 1) * 255 + .5).astype(np.uint8), cv2.COLOR_RGB2BGR)
    path = os.path.join(out, f'still_{k}.webp')
    cv2.imwrite(path, o8, [cv2.IMWRITE_WEBP_QUALITY, 82])
    print(k, os.path.getsize(path) // 1024, 'KB')
