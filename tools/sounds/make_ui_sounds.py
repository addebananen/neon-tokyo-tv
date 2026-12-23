"""Neon Tokyo OS interface sounds, cut from free (CC0) packs on OpenGameArt.

Adrian (2026-12-17): sounds through the whole system, calm and satisfying for the ear, a sound
for each kind of press. Earlier he found bright synth cues tiring ("klingande") and wants OS
sounds faint. So every sound here is short, rounded at both ends, low-passed well under the
bright range, and quiet in the file; the app plays them lower still.

  move      focus moves: a soft felt tick (~45 ms)
  select    OK on something: a small water drop, the "bloop" falls in pitch
  back      Back: the same drop a little lower and shorter, so it reads as the way out
  open      a panel or menu opens: a low rounded swell (~0.2 s)
  close     it closes: the same tone falling away
  on / off  a switch: a soft double click, the "off" one lower
  key       a key on the OS keyboards: a muted key click
  delete    delete on the keyboards: a lower, duller key click
  edge      focus can't go further: a low soft bump, felt more than heard

Sources (credits in third_party/sounds/CREDITS.md), unzipped into one folder:
    kenney_interfaceSounds/Audio/   Kenney "Interface Sounds" (CC0)
    UI_SFX_Set/                     gopherapps "51 UI sound effects" (CC0)
    Click_Clips/                    MedicineStorm "87 Clickety Clips" (CC0)
Usage:
    python3 tools/sounds/make_ui_sounds.py /path/to/folder
Writes 48 kHz mono 16-bit WAV (SoundPool keeps them decoded, no codec delay on a tap) to
app/src/os/assets/sounds/ui_*.wav.
"""
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
from make_film_start import SR, write, onepole_lp, hp  # noqa: E402


def load(path, rate=1.0):
    """Mono at 48 kHz; rate < 1 plays it slower and lower, as a tape would."""
    sr_in = int(SR * rate)
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-f", "f32le", "-ac", "1", "-ar", str(sr_in), "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, "<f4").astype(np.float64)


def trim(x, floor_db=-48):
    a = np.abs(x)
    thr = a.max() * 10 ** (floor_db / 20)
    idx = np.where(a > thr)[0]
    return x[max(0, idx[0] - SR // 2000):idx[-1] + 1].copy()


def fade(x, fin=0.002, fout=0.02):
    n = len(x)
    i, o = min(int(fin * SR), n // 2), min(int(fout * SR), n // 2)
    if i: x[:i] *= np.sin(np.pi / 2 * np.arange(i) / i) ** 2
    if o: x[n - o:] *= np.cos(np.pi / 2 * np.arange(o) / o) ** 2
    return x


def soft(x, lo=60, hi=3800):
    """Rumble off, and two poles above [hi] so nothing is bright or sharp."""
    return onepole_lp(onepole_lp(hp(hp(x, lo), lo), hi), hi)


def level(x, peak_db):
    m = np.max(np.abs(x)) or 1
    return x / m * 10 ** (peak_db / 20)


def keep(x, sec):
    return x[:int(sec * SR)].copy()


def main(src):
    k = lambda n: os.path.join(src, "kenney_interfaceSounds", "Audio", n)  # noqa: E731
    out = {}
    # A felt tick: the first 45 ms of a muted click, darker still
    out["move"] = level(fade(soft(keep(trim(load(os.path.join(src, "UI_SFX_Set", "click2.wav"))), 0.045), 160, 2800), 0.001, 0.02), -20)
    drop = trim(load(k("drop_003.ogg")))
    out["select"] = level(fade(soft(keep(drop, 0.16), 80, 4200), 0.001, 0.07), -15)
    back = trim(load(k("drop_002.ogg"), rate=0.84))
    out["back"] = level(fade(soft(keep(back, 0.12), 70, 3400), 0.001, 0.06), -17)
    swell = trim(load(k("maximize_008.ogg")))
    out["open"] = level(fade(soft(swell, 60, 2200), 0.01, 0.05), -21)
    fall = trim(load(k("minimize_008.ogg")))
    out["close"] = level(fade(soft(fall, 60, 2200), 0.003, 0.08), -22)
    # TV speakers give little under ~180 Hz: the clicks keep their body above it
    out["on"] = level(fade(soft(trim(load(k("switch_006.ogg"))), 180, 3200), 0.001, 0.02), -18)
    out["off"] = level(fade(soft(trim(load(k("switch_006.ogg"), rate=0.82)), 160, 2600), 0.001, 0.02), -18)
    out["key"] = level(fade(soft(keep(trim(load(os.path.join(src, "Click_Clips", "click27.wav"))), 0.07), 200, 3200), 0.001, 0.03), -20)
    out["delete"] = level(fade(soft(keep(trim(load(os.path.join(src, "Click_Clips", "click27.wav"), rate=0.8)), 0.08), 170, 2400), 0.002, 0.04), -20)
    out["edge"] = level(fade(soft(keep(trim(load(k("bong_001.ogg"), rate=0.8)), 0.12), 120, 1400), 0.004, 0.06), -19)
    for name, x in out.items():
        write("ui_" + name, x, ogg=False)
    return out


if __name__ == "__main__":
    main(sys.argv[1])
