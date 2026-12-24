"""A live wallpaper film made ready for the SK3's Home: at 4K for the TV's video chip, its loop
point dissolved so it never jumps, and encoded in HEVC like Deep Blue.

  wallfilm.py source.mp4 out.mp4 [--ai 0.7] [--fade 30] [--weights realesr-animevideov3.pth]
              [--crf 21] [--frames N] [--still N out.png]

--ai: how much of Real-ESRGAN's anime video network goes into each frame (0 = none, a plain
Lanczos enlargement only). As for Deep Blue (deepblue.py) the network enlarges a 1280x720 copy
four times (crisp edges), which is blended with the plain enlargement of the source (keeps what
texture the source has). A 720p source wants most of it, a soft 4K one (an upscale already) some,
a sharp 4K one none.
--fade: the last N frames are dissolved into the first N and dropped, so the loop runs on without
a jump (0 for a film that already loops cleanly).
--frames N: only the first N frames, for a film that repeats itself (the synthwave drive is one
10 s loop three times over: frame 300 is frame 0 again).
--still N: one frame only, as a PNG, to judge --ai before the whole film runs.

At about 4 s a frame on four cores with --ai. Needs numpy, opencv-python-headless, onnx,
onnxruntime and ffmpeg."""
import argparse, json, os, subprocess, sys, time
import numpy as np, cv2

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

p = argparse.ArgumentParser()
p.add_argument('src'); p.add_argument('dst')
p.add_argument('--ai', type=float, default=0.0)
p.add_argument('--fade', type=int, default=0)
p.add_argument('--weights', default='realesr-animevideov3.pth')
p.add_argument('--crf', type=int, default=21)
p.add_argument('--still', type=int, default=-1)
p.add_argument('--frames', type=int, default=0)
a = p.parse_args()

info = json.loads(subprocess.run(['ffprobe', '-v', 'error', '-select_streams', 'v:0', '-count_packets', '-show_entries',
                                  'stream=width,height,r_frame_rate,nb_read_packets', '-of', 'json', a.src],
                                 capture_output=True, check=True).stdout)['streams'][0]
W, H, N = info['width'], info['height'], int(info['nb_read_packets'])
FPS = info['r_frame_rate']
OW, OH = 3840, 2160
sess = None
if a.ai > 0:
    from compact import session
    sess = session(a.weights)


def frames(start=0, count=0):
    vf = f'trim=start_frame={start},setpts=PTS-STARTPTS,format=rgb24'
    dec = subprocess.Popen(['ffmpeg', '-v', 'error', '-i', a.src, '-vf', vf, *(['-frames:v', str(count)] if count else []),
                            '-fps_mode', 'passthrough', '-f', 'rawvideo', '-'], stdout=subprocess.PIPE)
    while True:
        buf = dec.stdout.read(W * H * 3)
        if len(buf) < W * H * 3:
            break
        yield np.frombuffer(buf, np.uint8).reshape(H, W, 3)
    dec.wait()


def finish(f):
    """One source frame (uint8) at 4K, the network's share blended in."""
    plain = f if (W, H) == (OW, OH) else cv2.resize(f, (OW, OH), interpolation=cv2.INTER_LANCZOS4)
    if sess is None:
        return plain
    small = cv2.resize(f, (1280, 720), interpolation=cv2.INTER_AREA).astype(np.float32) / 255
    up = sess.run(None, {'input': np.ascontiguousarray(small.transpose(2, 0, 1)[None])})[0][0].transpose(1, 2, 0)
    up = cv2.resize(up, (OW, OH), interpolation=cv2.INTER_AREA)
    out = a.ai * up + (1 - a.ai) * (plain.astype(np.float32) / 255)
    return np.clip(out * 255 + 0.5, 0, 255).astype(np.uint8)


if a.still >= 0:
    f = next(frames(a.still, 1))
    cv2.imwrite(a.dst, cv2.cvtColor(finish(f), cv2.COLOR_RGB2BGR))
    sys.exit(0)

if a.frames:
    N = min(N, a.frames)
L = N - a.fade
tail = list(frames(L, a.fade)) if a.fade else []
enc = subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{OW}x{OH}', '-r', FPS,
                        '-i', '-', '-vf', 'scale=out_color_matrix=bt709:out_range=tv,format=yuv420p',
                        '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-color_range', 'tv',
                        '-c:v', 'libx265', '-preset', 'slow', '-crf', str(a.crf), '-tag:v', 'hvc1',
                        '-x265-params', 'log-level=error:keyint=60:min-keyint=60:aq-mode=3:deblock=-1,-1',
                        '-an', '-movflags', '+faststart', a.dst], stdin=subprocess.PIPE)
t0 = time.time()
for i, f in enumerate(frames(0, L)):
    if i < a.fade:
        # the film's end dissolving into its start: smoothstep, so neither end moves suddenly
        t = (i + 1) / (a.fade + 1)
        t = t * t * (3 - 2 * t)
        f = cv2.addWeighted(tail[i], 1 - t, f, t, 0)
    enc.stdin.write(finish(f).tobytes())
    if (i + 1) % 50 == 0:
        print(i + 1, '/', L, f'{(time.time() - t0) / (i + 1):.2f} s/frame', flush=True)
enc.stdin.close()
enc.wait()
print('done', L, 'frames', os.path.getsize(a.dst), 'bytes')
