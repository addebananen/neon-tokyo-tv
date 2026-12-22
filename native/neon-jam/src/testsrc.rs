//! A plucked string the engine can play instead of the cable: for the tests, the CI pictures and
//! the practice app's demo. Each note is a sum of harmonics that ring down, the high ones first,
//! with the pluck's position taking some out, as a real string does; pitch is exact, so the tuner
//! and the practice levels can be checked against it.

use std::f32::consts::PI;

const HARMONICS: usize = 24;

#[derive(Clone, Copy)]
struct Partial {
    re: f32,
    im: f32,
    c: f32,
    s: f32,
    decay: f32,
}

#[derive(Clone, Copy)]
struct Voice {
    p: [Partial; HARMONICS],
    n: usize,
    fade: f32,
    fade_k: f32,
    attack: f32,
    attack_k: f32,
    live: bool,
}

impl Voice {
    fn silent() -> Self {
        Voice {
            p: [Partial { re: 0.0, im: 0.0, c: 1.0, s: 0.0, decay: 0.0 }; HARMONICS],
            n: 0,
            fade: 1.0,
            fade_k: 1.0,
            attack: 1.0,
            attack_k: 0.0,
            live: false,
        }
    }

    fn pluck(sr: f32, midi: f32, guitar: bool, vel: f32) -> Self {
        let f0 = 440.0 * 2f32.powf((midi - 69.0) / 12.0);
        let mut v = Voice::silent();
        // (bass: long and round; guitar: shorter and brighter)
        let (tau0, bright, pos) = if guitar { (1.3, 1.0, 0.13) } else { (2.2, 1.35, 0.2) };
        let mut n = 0;
        // (the partials start together at their peak: their sum is the note's first peak, `vel`)
        let mut sum = 0.0;
        for k in 1..=HARMONICS {
            if f0 * k as f32 > sr * 0.42 {
                break;
            }
            sum += (PI * k as f32 * pos).sin().abs().max(0.05) / (k as f32).powf(bright);
        }
        for k in 1..=HARMONICS {
            let f = f0 * k as f32;
            if f > sr * 0.42 {
                break;
            }
            let kf = k as f32;
            let amp = vel / sum * (PI * kf * pos).sin().abs().max(0.05) / kf.powf(bright);
            let tau = tau0 / (1.0 + 0.55 * (kf - 1.0) + f / 2_500.0);
            let w = 2.0 * PI * f / sr;
            // (starting at the peak of a cosine gives the pluck its edge; the 1 ms attack keeps it from clicking)
            v.p[n] = Partial { re: amp, im: 0.0, c: w.cos(), s: w.sin(), decay: (-1.0 / (tau * sr)).exp() };
            n += 1;
        }
        v.n = n;
        v.attack = 0.0;
        v.attack_k = 1.0 / (0.001 * sr);
        v.live = true;
        v
    }

    #[inline]
    fn tick(&mut self) -> f32 {
        if !self.live {
            return 0.0;
        }
        let mut y = 0.0;
        for p in self.p[..self.n].iter_mut() {
            let re = p.re * p.c - p.im * p.s;
            let im = p.re * p.s + p.im * p.c;
            p.re = re * p.decay;
            p.im = im * p.decay;
            y += p.re;
        }
        if self.attack < 1.0 {
            self.attack = (self.attack + self.attack_k).min(1.0);
        }
        y *= self.attack * self.fade;
        if self.fade_k < 1.0 {
            self.fade *= self.fade_k;
            if self.fade < 1e-4 {
                self.live = false;
            }
        }
        y
    }

    /// A fret hand letting go: gone in about 15 ms.
    fn release(&mut self, sr: f32) {
        self.fade_k = (-1.0 / (0.004 * sr)).exp();
    }
}

/// The riffs it can play by itself (eighths at 100 BPM): a bass line and a guitar line.
const BASS_RIFF: [f32; 16] = [28.0, 28.0, 40.0, 28.0, 31.0, 33.0, 35.0, 33.0, 28.0, 28.0, 40.0, 38.0, 36.0, 35.0, 33.0, 31.0];
const GUITAR_RIFF: [f32; 16] = [52.0, 55.0, 57.0, 59.0, 62.0, 59.0, 57.0, 55.0, 64.0, 62.0, 59.0, 57.0, 59.0, 57.0, 55.0, 52.0];

pub struct TestSource {
    sr: f32,
    mode: u32,
    voices: [Voice; 2],
    cur: usize,
    step: usize,
    next: u64,
    t: u64,
    level: f32,
    seed: u32,
}

impl TestSource {
    pub fn new(sr: f32) -> Self {
        TestSource { sr, mode: 0, voices: [Voice::silent(); 2], cur: 0, step: 0, next: 0, t: 0, level: 0.25, seed: 7 }
    }

    /// 0 off, 1 the bass riff, 2 the guitar riff, 3 only notes asked for.
    pub fn set_mode(&mut self, mode: u32) {
        self.mode = mode;
        self.step = 0;
        self.next = self.t + (0.05 * self.sr) as u64;
    }

    /// Plays a note now (midi; a guitar's sound above the bass's range).
    pub fn note(&mut self, midi: f32) {
        let guitar = self.mode == 2 || midi >= 47.0 && self.mode != 1;
        self.seed = self.seed.wrapping_mul(1_103_515_245).wrapping_add(12_345);
        // (a hand never plucks twice the same: +-1.5 dB)
        let vel = self.level * (0.84 + 0.32 * ((self.seed >> 16) & 0x7fff) as f32 / 32_767.0);
        self.voices[self.cur].release(self.sr);
        self.cur ^= 1;
        self.voices[self.cur] = Voice::pluck(self.sr, midi, guitar, vel);
    }

    #[inline]
    pub fn tick(&mut self) -> f32 {
        if self.mode == 1 || self.mode == 2 {
            if self.t >= self.next {
                let riff = if self.mode == 1 { &BASS_RIFF } else { &GUITAR_RIFF };
                let m = riff[self.step % riff.len()];
                self.note(m);
                self.step += 1;
                self.next += (60.0 / 100.0 / 2.0 * self.sr) as u64;
            }
        }
        self.t += 1;
        self.voices[0].tick() + self.voices[1].tick()
    }
}
