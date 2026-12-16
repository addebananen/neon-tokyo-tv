"""Sounds for the Neon Tokyo OS film start (ui/player/os/NeonFilmStart.kt).

Four cues, all synthesised here so they are ours to ship:
  ignite      0-1.4 s  spark sizzle at the horizon, the starter clack and thump as the tube
                       catches (0.25 s), its two stutters, the hum swelling in, a glassy shimmer
                       as the title lights
  hum         1 s loop 50 Hz mains hum with buzzing odd harmonics and a faint tube whine
  overcharge  0.45 s   the hum climbing into a whine with a thickening crackle
  tear        2.2 s    zap + sub drop as the screen tears, a stereo whoosh opening outward,
                       spark crackle falling away

Writes 48 kHz Ogg Vorbis to app/src/os/assets/sounds/ (the hum loop as WAV: Vorbis padding clicks at the loop point). Needs numpy and ffmpeg.
    python3 tools/sounds/make_film_start.py
"""
import os
import subprocess
import sys
import tempfile
import wave

import numpy as np

SR = 48000
rng = np.random.default_rng(1983)
OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "os", "assets", "sounds")


def t_axis(sec):
    return np.arange(int(SR * sec)) / SR


def env(t, a, d):
    """Attack a seconds, then exponential decay with time constant d."""
    return np.where(t < a, t / max(a, 1e-6), np.exp(-(t - a) / d))


def onepole_lp(x, fc):
    k = np.exp(-2 * np.pi * fc / SR)
    y = np.empty_like(x)
    acc = 0.0
    for i, v in enumerate(x):
        acc = (1 - k) * v + k * acc
        y[i] = acc
    return y


def hp(x, fc):
    return x - onepole_lp(x, fc)


def bp(x, lo, hi):
    """Two poles each side, so noise stays in its band."""
    return onepole_lp(onepole_lp(hp(hp(x, lo), lo), hi), hi)


def crackle(n, density, seed):
    """Sparse random clicks: electrical arcing."""
    r = np.random.default_rng(seed)
    x = np.zeros(n)
    dens = np.broadcast_to(density, (n,))
    hits = r.random(n) < dens / SR
    idx = np.nonzero(hits)[0]
    for i in idx:
        L = r.integers(20, 160)
        seg = r.standard_normal(L) * np.exp(-np.arange(L) / (L / 4)) * r.uniform(.3, 1)
        x[i:i + L] += seg[: max(0, min(L, n - i))]
    return x


def hum_wave(t, level=1.0):
    y = np.zeros_like(t)
    for h, a in [(1, .55), (2, .25), (3, .30), (5, .18), (7, .10), (9, .06), (11, .035), (13, .02)]:
        y += a * np.sin(2 * np.pi * 50 * h * t + h * .7)
    y = np.tanh(1.8 * y) * .6                        # transformer buzz
    y += .015 * np.sin(2 * np.pi * 7950 * t)          # the tube's faint whine (integer Hz: loops clean)
    return y * level


def rain(n, rms_db, periodic=False):
    """Rain hiss and street room tone (1-20 kHz hiss over a low rumble). Periodic noise loops without a seam."""
    r = np.random.default_rng(77)
    if periodic:
        spec = np.exp(2j * np.pi * r.random(n // 2 + 1))
        f = np.fft.rfftfreq(n, 1 / SR)
        shape = np.where((f > 1000) & (f < 20000), 1.0, 0.0) + np.where((f > 40) & (f < 250), .5, 0.0)
        x = np.fft.irfft(spec * shape, n)
    else:
        w = r.standard_normal(n)
        x = bp(w, 1000, 20000) + .5 * bp(r.standard_normal(n), 40, 250)
    x /= np.sqrt(np.mean(x ** 2)) or 1
    return x * 10 ** (rms_db / 20)


def norm(x, peak_db=-3.0):
    m = np.max(np.abs(x)) or 1
    return x / m * 10 ** (peak_db / 20)


def write(name, x, ogg=True):
    x = np.atleast_2d(x)
    if x.shape[0] > x.shape[1]:
        x = x.T
    pcm = (np.clip(x, -1, 1) * 32767).astype("<i2")
    os.makedirs(OUT, exist_ok=True)
    with tempfile.TemporaryDirectory() as d:
        w = os.path.join(d, name + ".wav")
        with wave.open(w, "wb") as f:
            f.setnchannels(pcm.shape[0]); f.setsampwidth(2); f.setframerate(SR)
            f.writeframes(pcm.T.tobytes())
        dst = os.path.join(OUT, name + (".ogg" if ogg else ".wav"))
        if ogg:
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", w, "-c:a", "libvorbis", "-q:a", "5", dst], check=True)
        else:
            with open(w, "rb") as a, open(dst, "wb") as b:
                b.write(a.read())
    print(name, os.path.getsize(dst), "bytes", file=sys.stderr)


def ignite():
    t = t_axis(1.4)
    n = len(t)
    y = np.zeros(n)
    # spark at the horizon: a sizzle that tightens toward the strike
    sz = (t < .26) * np.clip(t / .25, 0, 1) ** 2
    y += bp(crackle(n, 900 * sz + 1, 1), 1800, 9000) * .9
    y += bp(rng.standard_normal(n), 3000, 11000) * sz * .06
    # starter clack + the thump of the tube catching at 0.25 s
    c = t - .25
    on = c >= 0
    y += on * bp(rng.standard_normal(n), 900, 5000) * np.exp(-np.maximum(c, 0) / .012) * .9
    y += on * np.sin(2 * np.pi * (55 + 60 * np.exp(-np.maximum(c, 0) / .05)) * np.maximum(c, 0)) * np.exp(-np.maximum(c, 0) / .16) * .9
    # the hum, with its two stutters (tube reach stalls at 0.34-0.364 and 0.436-0.454)
    lvl = np.clip((t - .25) / .3, 0, 1) ** .7
    gate = np.ones(n)
    gate[(t > .34) & (t < .364)] = .2
    gate[(t > .436) & (t < .454)] = .3
    gate = onepole_lp(gate, 120)
    y += hum_wave(t, .55) * lvl * gate
    # a draw-out zip while the tube runs out to both ends
    run = onepole_lp(((t > .25) & (t < .56)).astype(float), 1 / (2 * np.pi * .06))   # ~60 ms tail, no hard stop
    y += bp(crackle(n, 2500 * run, 2), 2500, 12000) * .35 * gate
    # the title lighting: soft glassy plinks, one per letter-ish, then a shimmer
    for k in range(9):
        s = .55 + k * .045 + rng.uniform(-.01, .01)
        d = t - s
        m = d >= 0
        f = rng.choice([1567.98, 2093.0, 2349.3, 2637.0, 3135.96])
        y += m * np.sin(2 * np.pi * f * np.maximum(d, 0)) * np.exp(-np.maximum(d, 0) / .09) * .05
    sh = np.clip((t - .55) / .25, 0, 1) * np.exp(-np.maximum(t - .8, 0) / .3)
    y += bp(rng.standard_normal(n), 5000, 14000) * sh * .03
    # hand over to the loop: the hum fades over the last 0.3 s while the loop fades in
    y *= np.clip((1.4 - t) / .3, 0, 1)
    # rain on the street from the first frame (level set for the app's 0.2 volume: about -48 dBFS RMS)
    return norm(y, -4) + rain(n, -34) * np.clip(t / .2, 0, 1) * np.clip((1.4 - t) / .3, 0, 1)


def hum():
    t = t_axis(1.0)
    return norm(hum_wave(t), -10) + rain(len(t), -29, periodic=True)


def overcharge():
    t = t_axis(0.45)
    n = len(t)
    u = t / .45
    f = 300 + 2600 * u ** 2.2
    ph = 2 * np.pi * np.cumsum(f) / SR
    whine = (np.sin(ph) + .4 * np.sin(2 * ph) + .2 * np.sin(3 * ph)) * (.15 + .6 * u ** 1.5)
    y = whine + hum_wave(t, .7 + .8 * u)
    y += bp(crackle(n, 300 + 5000 * u ** 2, 3), 1500, 12000) * (.3 + .9 * u) * np.clip(t / .15, 0, 1)
    y += np.sin(2 * np.pi * 40 * t) * u ** 2 * .5           # sub swell under it
    # 150 ms equal-power fade-in: the overcharge grows out of the hum, it doesn't switch on
    return norm(np.tanh(1.3 * y), -3) * np.sin(np.pi / 2 * np.clip(t / .15, 0, 1))


def tear():
    t = t_axis(2.2)
    n = len(t)
    zap = bp(rng.standard_normal(n), 1200, 16000) * np.exp(-t / .03)
    zap += np.sin(2 * np.pi * (3200 * np.exp(-t / .02) + 200) * t) * np.exp(-t / .04) * .6
    sub_f = 32 + 60 * np.exp(-t / .12)
    sub = np.sin(2 * np.pi * np.cumsum(sub_f) / SR) * env(t, .006, .55) * 1.1
    # whoosh: noise with a falling band, widening from the middle outward (the halves opening)
    w = rng.standard_normal(n)
    wl = bp(w, 300, 4000) * env(t, .02, .22)
    wr = bp(np.roll(w, 37), 300, 4000) * env(t, .02, .22)
    spread = np.clip(t / .35, 0, 1)
    L = .9 * wl + .1 * wr * (1 - spread)
    R = .9 * wr + .1 * wl * (1 - spread)
    # spark crackle falling away (the cap sparks), alternating sides
    cr_l = bp(crackle(n, 4000 * np.exp(-t / .2), 4), 2000, 14000) * np.exp(-t / .35) * .5
    cr_r = bp(crackle(n, 4000 * np.exp(-t / .2), 5), 2000, 14000) * np.exp(-t / .35) * .5
    # the hum dying with the tube
    hum_tail = hum_wave(t, .5) * np.exp(-t / .05)
    mono = zap * .8 + sub + hum_tail
    left = mono + L * .6 + cr_l
    right = mono + R * .6 + cr_r
    st = np.stack([left, right])
    fade = np.clip((2.2 - t) / .8, 0, 1)
    return norm(np.tanh(st * fade), -2)


if __name__ == "__main__":
    write("film_start_ignite", ignite())
    write("film_start_hum", hum(), ogg=False)
    write("film_start_overcharge", overcharge())
    write("film_start_tear", tear())
