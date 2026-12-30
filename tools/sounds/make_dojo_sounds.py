# Bass Dojo's reward sounds (Neon Tokyo OS): bells that climb a pentatonic scale with the combo,
# stars, a level fanfare, a belt fanfare, a soft miss. Writes WAVs here; the app keeps them as Ogg
# (ffmpeg -i x.wav -c:a libvorbis -q:a 4 app/src/os/assets/dojo/fx/x.ogg).
import numpy as np, wave, sys, os
SR = 44100
def env(n, a, d):
    t = np.arange(n) / SR
    e = np.minimum(1, t / max(a, 1e-4)) * np.exp(-t / d)
    return e
def bell(f, dur, d=0.35, bright=1.0):
    n = int(SR * dur); t = np.arange(n) / SR
    # soft mallet: fundamental + inharmonic partials (marimba/glass mix)
    parts = [(1, 1.0, d), (2.0, 0.35 * bright, d * 0.6), (3.01, 0.18 * bright, d * 0.4), (4.17, 0.1 * bright, d * 0.25), (5.43, 0.05 * bright, d * 0.18)]
    y = np.zeros(n)
    for m, g, dd in parts:
        y += g * np.sin(2 * np.pi * f * m * t) * env(n, 0.002, dd)
    return y
def sparkle(dur, base=2600, count=7, seed=1):
    rng = np.random.default_rng(seed)
    n = int(SR * dur); y = np.zeros(n)
    for i in range(count):
        st = int(rng.uniform(0, 0.25) * SR)
        f = base * rng.uniform(1, 2.2)
        m = min(n - st, int(0.25 * SR))
        t = np.arange(m) / SR
        y[st:st+m] += 0.12 * np.sin(2*np.pi*f*t) * np.exp(-t / 0.05) * np.minimum(1, t/0.001)
    return y
def verb(y, mix=0.25, room=0.35):
    # cheap feedback comb + allpass
    # use convolution with a synthetic decaying noise tail
    rng = np.random.default_rng(3)
    L = int(room * SR * 3)
    ir = rng.standard_normal(L) * np.exp(-np.arange(L) / (room * SR))
    # lowpass the tail
    ir = np.convolve(ir, np.ones(6) / 6, mode='same')
    ir /= np.sqrt(np.sum(ir ** 2))
    from numpy.fft import rfft, irfft
    N = len(y) + L
    wet = irfft(rfft(y, N) * rfft(ir, N), N)[:N]
    dry = np.concatenate([y, np.zeros(L)])[:N]
    return dry * (1 - mix) + wet * mix
def pad_len(y, dur):
    n = int(SR * dur)
    return np.concatenate([y, np.zeros(max(0, n - len(y)))])[:n] if n else y
def write(name, y, peak_db=-12):
    y = y / (np.max(np.abs(y)) + 1e-9) * (10 ** (peak_db / 20))
    # fade out the end
    f = min(len(y), int(0.03 * SR)); y[-f:] *= np.linspace(1, 0, f)
    with wave.open(name + '.wav', 'w') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((y * 32767).astype('<i2').tobytes())
mid = lambda m: 440 * 2 ** ((m - 69) / 12)
# hits: a pentatonic climb as the combo grows (C5 D5 E5 G5 A5 C6)
for i, m in enumerate([72, 74, 76, 79, 81, 84]):
    y = bell(mid(m), 0.6, d=0.22) + 0.5 * bell(mid(m + 12), 0.6, d=0.12, bright=0.5)
    write(f'dojo_hit{i}', verb(y, 0.2, 0.25), -13)
# perfect: the hit plus a glint
y = bell(mid(84), 0.7, d=0.2) * 0.6 + sparkle(0.7, 3200, 6, 2)
write('dojo_perfect', verb(y, 0.25, 0.3), -15)
# miss: a soft low wooden bonk
n = int(0.25 * SR); t = np.arange(n) / SR
y = np.sin(2*np.pi*(180 * np.exp(-t/0.05) + 90) * t) * np.exp(-t/0.05) * np.minimum(1, t/0.002)
write('dojo_miss', y, -16)
# stars: three rising pings
for i, m in enumerate([88, 91, 96]):
    y = bell(mid(m), 0.9, d=0.3, bright=0.7) + sparkle(0.9, 3500 + i * 500, 5, 10 + i) * 0.8
    write(f'dojo_star{i}', verb(y, 0.3, 0.4), -13)
# complete: C E G C' arpeggio + soft chord bloom
dur = 2.2; y = np.zeros(int(SR * dur))
for k, m in enumerate([72, 76, 79, 84]):
    st = int(k * 0.09 * SR); b = bell(mid(m), dur - k * 0.09, d=0.5)
    y[st:st+len(b)] += b
t = np.arange(len(y)) / SR
padc = sum(np.sin(2*np.pi*mid(m)*t) for m in [60, 64, 67, 72]) * 0.08 * np.minimum(1, t/0.3) * np.exp(-t/0.9)
y += padc + sparkle(dur, 3000, 10, 7)
write('dojo_complete', verb(y, 0.3, 0.45), -11)
# belt up: bigger, two-octave climb then a held major chord
dur = 3.2; y = np.zeros(int(SR * dur))
seq = [60, 64, 67, 72, 76, 79, 84]
for k, m in enumerate(seq):
    st = int(k * 0.07 * SR); b = bell(mid(m), dur - k * 0.07, d=0.6)
    y[st:st+len(b)] += b * (0.7 + 0.05 * k)
t = np.arange(len(y)) / SR
chord = sum(np.sin(2*np.pi*mid(m)*t) + 0.3*np.sin(2*np.pi*2*mid(m)*t) for m in [48, 60, 64, 67, 72]) * 0.06
chord *= np.clip((t - 0.45) / 0.25, 0, 1) * np.exp(-np.clip(t - 0.45, 0, None) / 1.4)
y += chord + sparkle(dur, 2800, 16, 9) * 1.2
write('dojo_beltup', verb(y, 0.35, 0.6), -10)
# in tune: a calm two-note ding
y = bell(mid(79), 0.9, d=0.35) + 0.6 * np.concatenate([np.zeros(int(0.08 * SR)), bell(mid(84), 0.82, d=0.35)])[:int(0.9 * SR)]
write('dojo_tuned', verb(y, 0.25, 0.3), -14)
# count-in and go: a soft wood click, and a brighter one for "go"
for name, f in [('dojo_tick', 1600), ('dojo_go', 2400)]:
    n = int(0.12 * SR); t = np.arange(n) / SR
    y = np.sin(2*np.pi*f*t) * np.exp(-t/0.012) + 0.4*np.sin(2*np.pi*f*1.5*t) * np.exp(-t/0.008)
    write(name, y, -16)
print('ok')
