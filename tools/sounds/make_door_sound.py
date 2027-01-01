"""Neon Tokyo OS: someone at the door. Two low, round notes one after the other, A4 and F4, as a felt
mallet on a large bowl would have them: a soft rise, no strike to speak of, each ringing out under the
next. Made here from nothing, and as faint in the file as the other interface sounds (Adrian: calm,
never bright, never loud).

Usage: python3 tools/sounds/make_door_sound.py
Writes 48 kHz mono 16-bit WAV to app/src/os/assets/sounds/ui_door.wav.
"""
import os
import wave

import numpy as np

SR = 48000
OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "os", "assets", "sounds", "ui_door.wav")


def bowl(f, sec, decay):
    t = np.arange(int(sec * SR)) / SR
    x = np.sin(2 * np.pi * f * t) * np.exp(-t / decay)
    # two of its own overtones, a hair apart, so it turns slowly as it dies; they go long before it
    x += 0.10 * (np.sin(2 * np.pi * f * 2.0 * t) + np.sin(2 * np.pi * (f * 2.0 + 1.1) * t)) * np.exp(-t / (decay * 0.45))
    x += 0.05 * np.sin(2 * np.pi * f * 2.76 * t) * np.exp(-t / (decay * 0.2))
    rise = int(0.014 * SR)
    x[:rise] *= np.sin(np.pi / 2 * np.arange(rise) / rise) ** 2
    return x


a, b = bowl(440.0, 1.9, 0.42), bowl(349.23, 1.5, 0.5)
at = int(0.42 * SR)
x = np.zeros(max(len(a), at + len(b)))
x[:len(a)] += 0.82 * a
x[at:at + len(b)] += b
out = int(0.35 * SR)
x[-out:] *= np.cos(np.pi / 2 * np.arange(out) / out) ** 2
x *= 10 ** (-22 / 20) / np.max(np.abs(x))
with wave.open(OUT, "wb") as w:
    w.setnchannels(1)
    w.setsampwidth(2)
    w.setframerate(SR)
    w.writeframes((x * 32767).astype("<i2").tobytes())
print(os.path.getsize(OUT), "bytes")
