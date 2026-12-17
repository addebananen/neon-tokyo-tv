"""The depth of one picture (Deep Blue's painting) with Depth Anything V2 small (Apache-2.0), on the CPU:
    python3 depth_still.py <picture> <out.npy> [model.onnx]
The ONNX model (onnx-community/depth-anything-v2-small, ~99 MB) is not kept in the repo.
Writes the depth 0 far .. 1 near at 924x518 as float16, and a PNG of it beside.
"""
import sys, numpy as np, onnxruntime as ort, cv2
from PIL import Image
src = sys.argv[1]; out = sys.argv[2]
s = ort.InferenceSession(sys.argv[3] if len(sys.argv) > 3 else "/tmp/models/da2s.onnx", providers=["CPUExecutionProvider"])
im = Image.open(src).convert("RGB")
W, H = im.size
x = np.asarray(im.resize((924, 518), Image.BICUBIC), dtype=np.float32) / 255.0
mean = np.array([0.485,0.456,0.406],np.float32); std=np.array([0.229,0.224,0.225],np.float32)
x = ((x-mean)/std).transpose(2,0,1)[None]
d = s.run(None, {"pixel_values": x})[0][0]
lo, hi = np.percentile(d, 2), np.percentile(d, 99.5)
d = np.clip((d-lo)/(hi-lo), 0, 1)
np.save(out, d.astype(np.float16))
Image.fromarray((d*255).astype(np.uint8)).save(out.replace('.npy','.png'))
print(d.shape, float(d.mean()))
