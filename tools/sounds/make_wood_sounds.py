"""Neon Tokyo OS interface sounds in a second voice, "Wood": a marimba played gently.

The theme picker's Sound tab offers the approved set (Soft) played in other ways; this is the one
voice with sounds of its own, made here from nothing (no samples): each sound is a few decaying
partials at a wooden bar's ratios (1 : 3.9 : 9.2, the upper ones dying fast) and a short knock of
filtered noise, low-passed well under the bright range and rounded at both ends. Adrian's rules
hold: calm, never bright ("klingande" synth cues tired him), faint in the file (the same peaks as
the Soft set, kind by kind), and the app plays them lower still.

  move      a small knock high on the bar (~45 ms)
  select    one warm note, A4
  back      the note lower and shorter, E4
  open      a little run up, C4 E4 G4
  close     the run down, G4 E4 C4
  on / off  two notes up / down
  key       a muted knock
  delete    a lower, duller knock
  edge      a low soft bump, felt more than heard

Usage:
    python3 tools/sounds/make_wood_sounds.py
Writes 48 kHz mono 16-bit WAV to app/src/os/assets/sounds/wood/ui_*.wav.
"""
import os
import wave

import numpy as np

SR = 48000
OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "os", "assets", "sounds", "wood")


def lp(x, fc):
    """One pole low-pass."""
    a = np.exp(-2 * np.pi * fc / SR)
    y = np.empty_like(x)
    acc = 0.0
    for i, v in enumerate(x):
        acc = (1 - a) * v + a * acc
        y[i] = acc
    return y


def hp(x, fc):
    return x - lp(x, fc)


def bar(f, sec, decay=0.09, bright=1.0, seed=0):
    """One stroke on a wooden bar at [f] Hz: three partials and a knock, [sec] long."""
    t = np.arange(int(sec * SR)) / SR
    x = np.sin(2 * np.pi * f * t) * np.exp(-t / decay)
    x += 0.35 * bright * np.sin(2 * np.pi * f * 3.9 * t) * np.exp(-t / (decay * 0.22))
    x += 0.12 * bright * np.sin(2 * np.pi * f * 9.2 * t) * np.exp(-t / (decay * 0.08))
    # the mallet's knock: 3 ms of noise around the bar's own pitch
    rng = np.random.default_rng(seed)
    knock = rng.standard_normal(len(t)) * np.exp(-t / 0.003)
    knock = lp(hp(knock, f * 0.8), f * 2.5)
    x += 0.5 * bright * knock / (np.max(np.abs(knock)) or 1)
    # a few ms of rise, so nothing clicks
    rise = min(len(t), int(0.0015 * SR))
    x[:rise] *= np.sin(np.pi / 2 * np.arange(rise) / rise) ** 2
    return x


def run(notes, gap, sec, **kw):
    """Notes one after another, [gap] s apart, each ringing on under the next."""
    n = int((gap * (len(notes) - 1) + sec) * SR)
    x = np.zeros(n)
    for i, f in enumerate(notes):
        s = bar(f, sec, seed=i, **kw) * (0.85 ** i)
        at = int(i * gap * SR)
        x[at:at + len(s)] += s
    return x


def finish(x, rms_db, peak_db, top=3200, fout=0.02):
    """Rumble off, two poles above [top], a soft end, and the Soft set's own level for that kind:
    its loudness (rms, as a tone is denser than a click at the same peak), never past its peak."""
    x = lp(lp(hp(x, 70), top), top)
    o = min(int(fout * SR), len(x) // 2)
    if o:
        x[len(x) - o:] *= np.cos(np.pi / 2 * np.arange(o) / o) ** 2
    x = x / (np.sqrt(np.mean(x ** 2)) or 1) * 10 ** (rms_db / 20)
    peak = np.max(np.abs(x))
    cap = 10 ** (peak_db / 20)
    return x * (cap / peak) if peak > cap else x


def write(name, x):
    os.makedirs(OUT, exist_ok=True)
    pcm = (np.clip(x, -1, 1) * 32767).astype("<i2")
    with wave.open(os.path.join(OUT, name + ".wav"), "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(SR)
        f.writeframes(pcm.tobytes())


C4, E4, G4, A4, C5, E5 = 261.63, 329.63, 392.0, 440.0, 523.25, 659.25
A3, E3 = 220.0, 164.81


def main():
    out = {
        "move": finish(bar(E5, 0.045, decay=0.018, bright=0.6), -34.8, -20, top=2600, fout=0.015),
        "select": finish(bar(A4, 0.16, decay=0.07), -31.3, -15, top=3000, fout=0.05),
        "back": finish(bar(E4, 0.12, decay=0.05), -32.7, -17, top=2600, fout=0.04),
        "open": finish(run([C4, E4, G4], 0.05, 0.11, decay=0.06, bright=0.7), -32.7, -21, top=2600, fout=0.05),
        "close": finish(run([G4, E4, C4], 0.05, 0.11, decay=0.06, bright=0.6), -34.1, -22, top=2400, fout=0.05),
        "on": finish(run([A4, C5], 0.05, 0.085, decay=0.04, bright=0.7), -35.5, -18, top=2800, fout=0.03),
        "off": finish(run([C5, A4], 0.05, 0.06, decay=0.035, bright=0.6), -34.1, -18, top=2400, fout=0.03),
        "key": finish(bar(C5, 0.07, decay=0.022, bright=0.5), -35.5, -20, top=2400, fout=0.02),
        "delete": finish(bar(A3, 0.075, decay=0.025, bright=0.4), -37.1, -20, top=1600, fout=0.025),
        "edge": finish(bar(E3, 0.096, decay=0.03, bright=0.25), -32.2, -19, top=900, fout=0.03),
    }
    for name, x in out.items():
        write("ui_" + name, x)
        print(f"ui_{name}.wav  {len(x) / SR:.3f} s")


if __name__ == "__main__":
    main()
