"""Film-start sounds for Neon Tokyo OS cut from free (CC0) recordings.

Adrian (2026-12-16) found the synthesised cues too ringing ("klingande") and asked for free
samples that feel neutral and satisfying. These come from the USC Cinema sound effects library
on the Internet Archive (SSE Library, CC0 1.0; credits in third_party/sounds/CREDITS.md):

  ignite      one soft low thump as the tube catches, the coil hum swelling in under it
  hum         2 s seamless loop of a Tesla-coil hum (all under ~300 Hz)
  overcharge  0.5 s: the tail of a dark swish played backwards, so it draws in to the tear
  tear        2.2 s: a dark swish (under ~2 kHz) over the same low thump as the halves open

Nothing bright, nothing tonal above the low hum. Usage, with the four source WAVs in one folder:
    python3 tools/sounds/make_film_start_samples.py /path/to/sse
(scifiswish.wav = SWOOSHES/WHOOSH "Scifi swish by", thump.wav = SCIFI/ENERGY "Rhythmic low
frequency thump or throb", tesla.wav = ELECTRICITY/BUZZ & HUM "Tesla coil hum".)
Writes 48 kHz Ogg Vorbis (the hum loop as WAV) to app/src/os/assets/sounds/.
"""
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
from make_film_start import SR, write, onepole_lp, hp, norm  # noqa: E402


def load(path):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, "<f4").astype(np.float64)


def cut(x, a, b):
    return x[int(a * SR):int(b * SR)].copy()


def fade(x, fin=0.005, fout=0.005):
    n = len(x)
    i, o = int(fin * SR), int(fout * SR)
    if i: x[:i] *= np.sin(np.pi / 2 * np.arange(i) / i) ** 2
    if o: x[n - o:] *= np.cos(np.pi / 2 * np.arange(o) / o) ** 2
    return x


def clean(x, lo=28, hi=3500):
    """Rumble and tape hiss off: two poles each side."""
    return onepole_lp(onepole_lp(hp(hp(x, lo), lo), hi), hi)


def stereo(x, width=0.0, delay_ms=11):
    """A touch of width from a short delayed copy, mid kept intact."""
    d = int(delay_ms * SR / 1000)
    side = np.concatenate([np.zeros(d), x[:-d]]) - x
    return np.stack([x + width * side, x - width * side])


def first_thump(th):
    """The first full beat of the throb, trimmed at its own silence."""
    env = np.abs(th)
    k = int(0.02 * SR)
    sm = np.convolve(env, np.ones(k) / k, "same")
    start = int(np.argmax(sm > sm.max() * 0.15))
    peak = start + int(np.argmax(sm[start:start + SR // 2]))
    end = peak + int(np.argmax(sm[peak:] < sm[peak] * 0.05))
    return fade(th[max(0, start - SR // 100):end].copy(), 0.004, 0.08)


def main(src):
    swish = clean(load(os.path.join(src, "scifiswish.wav")), 40, 2600)
    thump = clean(load(os.path.join(src, "thump.wav")), 24, 400)
    coil = clean(load(os.path.join(src, "tesla.wav")), 35, 900)
    one = first_thump(thump)

    # hum: 2 s of steady coil, its end crossfaded into its start so it loops without a seam
    seg = cut(coil, 12.0, 14.3)
    L, xf = int(2.0 * SR), int(0.3 * SR)
    hum = seg[:L].copy()
    r = np.arange(xf) / xf
    hum[:xf] = seg[L:L + xf] * np.cos(np.pi / 2 * r) + seg[:xf] * np.sin(np.pi / 2 * r)
    hum = norm(hum, -6)

    # ignite: thump at 0.25 s, the hum rising under it to its loop level by 1.1 s
    n = int(1.4 * SR)
    ig = np.zeros(n)
    at = int(0.25 * SR)
    ig[at:at + len(one)] += norm(one, -3)[: n - at]
    t = np.arange(n) / SR
    rise = np.clip((t - .25) / .85, 0, 1) ** 2
    # the loop takes over at 1.1 s (the app ramps it in over 0.3 s), so this hands off to it
    hand = np.cos(np.pi / 2 * np.clip((t - 1.1) / .3, 0, 1)) ** 2
    ig += np.resize(hum, n) * rise * hand * 0.55
    ig = fade(ig, 0.002, 0.05)

    # overcharge: the decay of a swish, reversed, so it gathers toward the tear
    tail = cut(swish, 50.05, 50.55)[::-1]
    # peaks at the tear (0.4 s) and hands over to it in a 100 ms fade: no edge to click
    oc = fade(norm(tail, -3) * np.linspace(0.35, 1, len(tail)) ** 1.5, 0.12, 0.1)

    # tear: a dark swish with the thump under its start
    sw = cut(swish, 47.00, 49.20)
    sw = fade(sw, 0.01, 0.6)
    tear = norm(sw, -4)
    tear[:len(one)] += norm(one, -5)[: len(tear)]
    tear = norm(np.tanh(tear * 1.1), -3)

    write("film_start_ignite", stereo(ig, 0.15))
    write("film_start_hum", stereo(hum, 0.1), ogg=False)
    write("film_start_overcharge", stereo(oc, 0.25))
    write("film_start_tear", stereo(tear, 0.35))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else ".")
