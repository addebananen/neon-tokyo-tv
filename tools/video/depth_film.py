"""Depth of the Deep Blue film at 8 fps with Depth Anything V2 small (Apache-2.0, ONNX, on the CPU):
    python3 depth_film.py <film.mp4> depth8.npy
Raw depth kept at 512x288, float16, for depth_atlas.py. About 2.5 min of CPU for the 50 s film.
The model (onnx-community/depth-anything-v2-small, ~99 MB) is not kept in the repo: /tmp/models/da2s.onnx.
"""
import subprocess, sys, time, numpy as np, onnxruntime as ort
from PIL import Image
F = sys.argv[1]; OUT = sys.argv[2]
W, H = 924, 518
so = ort.SessionOptions(); so.intra_op_num_threads = 4
s = ort.InferenceSession("/tmp/models/da2s.onnx", so, providers=["CPUExecutionProvider"])
mean = np.array([0.485,0.456,0.406],np.float32); std=np.array([0.229,0.224,0.225],np.float32)
p = subprocess.Popen(["ffmpeg","-v","error","-i",F,"-vf",f"fps=8,scale={W}:{H}","-f","rawvideo","-pix_fmt","rgb24","-"], stdout=subprocess.PIPE)
out = []; t0 = time.time()
while True:
    b = p.stdout.read(W*H*3)
    if len(b) < W*H*3: break
    im = np.frombuffer(b, np.uint8).reshape(H, W, 3).astype(np.float32) / 255.0
    x = ((im-mean)/std).transpose(2,0,1)[None]
    d = s.run(None, {"pixel_values": x})[0][0]
    d = np.asarray(Image.fromarray(d.astype(np.float32)).resize((512, 288), Image.BILINEAR), np.float32)
    out.append(d.astype(np.float16))
    if len(out) % 25 == 0: print(len(out), round(time.time()-t0), flush=True)
np.save(OUT, np.stack(out)); print("done", len(out), round(time.time()-t0))
