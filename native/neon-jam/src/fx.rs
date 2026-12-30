//! The pedals that are not the amp: octave, chorus, the ping-pong delay and the reverb.

use crate::dsp::{Biquad, DelayLine, Envelope, Kind, Lfo, Smooth};

/// A sub-octave like the classic analog bass pedals: the note's fundamental is found by its
/// zero crossings, divided by two, and given the note's own envelope, so the sub follows the
/// playing and goes quiet with it.
pub struct Octave {
    sr: f32,
    lp1: Biquad,
    lp2: Biquad,
    out_lp: Biquad,
    out_lp2: Biquad,
    /// (two sections at 35 Hz: the octave under a low E is 20.6 Hz, under a low B 15 Hz, which
    /// no speaker plays and every cone hates)
    sub_hp: [Biquad; 2],
    env: Envelope,
    high: bool,
    flip: f32,
}

impl Octave {
    pub fn new(sr: f32) -> Self {
        Octave {
            sr,
            lp1: Biquad::new(Kind::Lowpass, sr, 260.0, 0.707, 0.0),
            lp2: Biquad::new(Kind::Lowpass, sr, 260.0, 0.707, 0.0),
            out_lp: Biquad::new(Kind::Lowpass, sr, 380.0, 0.707, 0.0),
            out_lp2: Biquad::new(Kind::Lowpass, sr, 380.0, 0.707, 0.0),
            sub_hp: [Biquad::new(Kind::Highpass, sr, 35.0, 0.5412, 0.0), Biquad::new(Kind::Highpass, sr, 35.0, 1.3066, 0.0)],
            env: Envelope::new(sr, 3.0, 70.0),
            high: false,
            flip: 1.0,
        }
    }
    /// The sub-octave alone for this sample.
    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        let f = self.lp2.run(self.lp1.run(x));
        let e = self.env.run(x);
        // (a trigger with room either side, so the hum near zero never flips it)
        let h = 0.12 * e + 1e-5;
        if !self.high && f > h {
            self.high = true;
            self.flip = -self.flip;
        } else if self.high && f < -h {
            self.high = false;
        }
        let gate = if e > 0.0025 { 1.0 } else { e / 0.0025 };
        let _ = self.sr;
        let sub = self.out_lp2.run(self.out_lp.run(self.flip * e * 1.3 * gate));
        let once = self.sub_hp[0].run(sub);
        self.sub_hp[1].run(once)
    }
    pub fn reset(&mut self) {
        self.lp1.reset();
        self.lp2.reset();
        self.out_lp.reset();
        self.out_lp2.reset();
        self.sub_hp.iter_mut().for_each(|b| b.reset());
        self.env.v = 0.0;
    }
}

/// Two short delays that move slowly, one each side: the shimmer of a chorus.
pub struct Chorus {
    sr: f32,
    dl: DelayLine,
    lfo: Lfo,
    /// The bass's chorus leaves its lows alone: under 150 Hz it stays dry and steady (as a bass
    /// chorus pedal's low cut does), so the low end never wobbles or thins.
    pub keep_lows: bool,
    lo_cut: Biquad,
}

impl Chorus {
    pub fn new(sr: f32) -> Self {
        Chorus {
            sr,
            dl: DelayLine::new((0.05 * sr) as usize),
            lfo: Lfo::new(),
            keep_lows: false,
            lo_cut: Biquad::new(Kind::Highpass, sr, 150.0, 0.707, 0.0),
        }
    }
    /// Mono in, the two sides out (dry and wet mixed as the music app's: dry 1 - 0.45 mix, wet 0.8 mix).
    #[inline]
    pub fn run(&mut self, x: f32, rate: f32, depth: f32, mix: f32) -> (f32, f32) {
        // (only what is over the low cut is chorused and traded for the wet; the lows go by as they were)
        let w = if self.keep_lows { self.lo_cut.run(x) } else { x };
        self.dl.push(w);
        let m = self.lfo.tick(self.sr, rate);
        let base = 0.012 * self.sr;
        let sw = 0.0045 * depth * self.sr;
        let l = self.dl.read(base + sw * m);
        let r = self.dl.read(base - sw * m);
        let dry = x - w * mix * 0.45;
        (dry + l * mix * 0.8, dry + r * mix * 0.8)
    }
    pub fn reset(&mut self) {
        self.dl.reset();
        self.lo_cut.reset();
    }
}

/// The ping-pong echo: the first repeat left, the next right, each darker and thinner.
pub struct PingPong {
    sr: f32,
    l: DelayLine,
    r: DelayLine,
    hp: Biquad,
    tone: Biquad,
    time: Smooth,
}

impl PingPong {
    pub fn new(sr: f32) -> Self {
        PingPong {
            sr,
            l: DelayLine::new((2.5 * sr) as usize),
            r: DelayLine::new((2.5 * sr) as usize),
            hp: Biquad::new(Kind::Highpass, sr, 160.0, 0.6, 0.0),
            tone: Biquad::new(Kind::Lowpass, sr, 3600.0, 0.6, 0.0),
            time: Smooth::new(0.375 * sr, sr, 120.0),
        }
    }
    /// The echoes alone for this sample (the dry stays outside).
    #[inline]
    pub fn run(&mut self, inl: f32, inr: f32, ms: f32, fb: f32) -> (f32, f32) {
        self.time.to((ms * 0.001 * self.sr).clamp(2.0, 2.4 * self.sr));
        let d = self.time.tick();
        let fb = fb.min(0.9);
        let ol = self.l.read(d);
        let or = self.r.read(d);
        let into_l = self.hp.run(0.5 * (inl + inr)) + or * fb;
        let into_r = self.tone.run(ol) * fb;
        self.l.push(into_l);
        self.r.push(into_r);
        (ol, or)
    }
    pub fn reset(&mut self) {
        self.l.reset();
        self.r.reset();
        self.hp.reset();
        self.tone.reset();
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Room {
    Room = 0,
    Spring = 1,
    Plate = 2,
    Hall = 3,
}

impl Room {
    pub fn from(v: f32) -> Room {
        match v.round() as i32 {
            1 => Room::Spring,
            2 => Room::Plate,
            3 => Room::Hall,
            _ => Room::Room,
        }
    }
}

const LINES: usize = 8;

struct Allpass {
    dl: DelayLine,
    n: usize,
    g: f32,
}

impl Allpass {
    fn new(n: usize, g: f32) -> Self {
        Allpass { dl: DelayLine::new(n + 2), n: n.max(1), g }
    }
    #[inline]
    fn run(&mut self, x: f32) -> f32 {
        let d = self.dl.tap(self.n);
        let v = x + self.g * d;
        self.dl.push(v);
        d - self.g * v
    }
    fn reset(&mut self) {
        self.dl.reset();
    }
}

/// A reverb of eight delay lines mixed into each other (a feedback delay network). Each kind
/// (room, spring, plate, hall) has its own lengths, time and colour; the spring also runs
/// through a chain of all-passes for its "drip".
pub struct Reverb {
    sr: f32,
    lines: Vec<DelayLine>,
    lens: [f32; LINES],
    gains: [f32; LINES],
    damp: [Biquad; LINES],
    damp_z: [f32; LINES],
    damp_a: f32,
    diff: Vec<Allpass>,
    spring: Vec<Allpass>,
    pre: DelayLine,
    out_hp_l: Biquad,
    out_hp_r: Biquad,
    lfo: Lfo,
    kind: Room,
    size: f32,
    norm: f32,
}

impl Reverb {
    pub fn new(sr: f32) -> Self {
        let lines = (0..LINES).map(|_| DelayLine::new((0.11 * sr) as usize)).collect();
        let diff = [4.7f32, 3.6, 12.7, 9.3].iter().map(|ms| Allpass::new((ms * 0.001 * sr) as usize, 0.62)).collect();
        let spring = (0..10).map(|i| Allpass::new(1 + i % 3, 0.62)).collect();
        let mut r = Reverb {
            sr,
            lines,
            lens: [0.0; LINES],
            gains: [0.0; LINES],
            damp: [Biquad::flat(); LINES],
            damp_z: [0.0; LINES],
            damp_a: 0.3,
            diff,
            spring,
            pre: DelayLine::new((0.1 * sr) as usize),
            out_hp_l: Biquad::new(Kind::Highpass, sr, 80.0, 0.7, 0.0),
            out_hp_r: Biquad::new(Kind::Highpass, sr, 80.0, 0.7, 0.0),
            lfo: Lfo::new(),
            kind: Room::Hall,
            size: -1.0,
            norm: 1.0,
        };
        r.set(Room::Spring, 0.45);
        r
    }

    /// The kind and size; only recalculated when either changes.
    pub fn set(&mut self, kind: Room, size: f32) {
        let size = size.clamp(0.0, 1.0);
        if kind == self.kind && (size - self.size).abs() < 1e-3 {
            return;
        }
        self.kind = kind;
        self.size = size;
        let (base, scale, rt, damp_hz, hp): ([f32; LINES], f32, f32, f32, f32) = match kind {
            Room::Room => ([11.3, 13.7, 15.1, 17.9, 19.3, 22.1, 24.7, 27.3], 0.6 + size * 0.8, 0.3 + size * 0.9, 6500.0, 90.0),
            Room::Plate => ([9.1, 11.7, 13.3, 16.9, 19.7, 21.1, 25.3, 28.9], 0.9 + size * 0.5, 0.9 + size * 2.4, 9500.0, 120.0),
            Room::Hall => ([29.3, 33.7, 37.1, 41.9, 46.3, 51.1, 57.7, 63.1], 0.75 + size * 0.6, 1.4 + size * 3.0, 5200.0, 70.0),
            Room::Spring => ([7.3, 8.9, 10.1, 11.9, 13.7, 15.1, 16.9, 19.3], 0.85 + size * 0.4, 1.0 + size * 1.8, 4200.0, 220.0),
        };
        for i in 0..LINES {
            self.lens[i] = (base[i] * scale * 0.001 * self.sr).min(0.105 * self.sr);
            self.gains[i] = 10f32.powf(-3.0 * self.lens[i] / (rt * self.sr));
            self.damp[i] = Biquad::flat();
        }
        // (one pole in the loop: the tail loses its top, as air and walls take it)
        self.damp_a = (-2.0 * std::f32::consts::PI * damp_hz / self.sr).exp();
        self.out_hp_l.set(self.sr, hp, 0.7, 0.0);
        self.out_hp_r.set(self.sr, hp, 0.7, 0.0);
        // (about the same loudness for every kind and size: a longer tail is turned down)
        self.norm = 0.55 / (1.0 + 0.35 * rt);
    }

    /// The reverb alone (wet) for a stereo input.
    #[inline]
    pub fn run(&mut self, inl: f32, inr: f32) -> (f32, f32) {
        let mut x = 0.5 * (inl + inr);
        self.pre.push(x);
        x = self.pre.tap((0.01 * self.sr) as usize);
        if self.kind == Room::Spring {
            for a in self.spring.iter_mut() {
                x = a.run(x);
            }
        }
        let diffuse = self.kind != Room::Room;
        if diffuse {
            for a in self.diff.iter_mut() {
                x = a.run(x);
            }
        }
        // the lines' outputs, with a slow wobble on two of them (no metallic ring)
        let m = self.lfo.tick(self.sr, 0.45);
        let mut o = [0f32; LINES];
        for i in 0..LINES {
            let wob = if i == 2 { m } else if i == 5 { -m } else { 0.0 } * 0.0004 * self.sr;
            let raw = self.lines[i].read(self.lens[i] + wob);
            // damping, a one-pole low-pass in the loop
            self.damp_z[i] = raw * (1.0 - self.damp_a) + self.damp_z[i] * self.damp_a;
            o[i] = self.damp_z[i] * self.gains[i];
        }
        // mix them into each other (a Hadamard matrix, energy kept)
        let mut h = o;
        let mut len = 1;
        while len < LINES {
            for i in (0..LINES).step_by(len * 2) {
                for j in i..i + len {
                    let (a, b) = (h[j], h[j + len]);
                    h[j] = a + b;
                    h[j + len] = a - b;
                }
            }
            len *= 2;
        }
        let s = 1.0 / (LINES as f32).sqrt();
        for i in 0..LINES {
            self.lines[i].push(h[i] * s + x * if i % 2 == 0 { 1.0 } else { -1.0 } * 0.5);
        }
        let l = o[0] - o[2] + o[4] - o[6] + 0.5 * (o[1] + o[5]);
        let r = o[1] - o[3] + o[5] - o[7] + 0.5 * (o[2] + o[6]);
        (self.out_hp_l.run(l * self.norm), self.out_hp_r.run(r * self.norm))
    }

    pub fn reset(&mut self) {
        for l in self.lines.iter_mut() {
            l.reset();
        }
        for a in self.diff.iter_mut().chain(self.spring.iter_mut()) {
            a.reset();
        }
        self.damp_z = [0.0; LINES];
        self.pre.reset();
        self.out_hp_l.reset();
        self.out_hp_r.reset();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The low E's fundamental (41 Hz) through the bass's chorus: as loud as it came in and
    /// steady, never wobbling with the sweep; a guitar's chorus still sweeps what it is given.
    #[test]
    fn the_bass_chorus_leaves_the_low_end_steady() {
        let sr = 48_000.0;
        let run = |keep: bool, hz: f32| {
            let mut c = Chorus::new(sr);
            c.keep_lows = keep;
            let mut lo = f32::MAX;
            let mut hi = 0f32;
            // one period's peak at a time, after a second to settle
            let per = (sr / hz) as usize;
            let mut pk = 0f32;
            for i in 0..(4 * sr as usize) {
                let x = (2.0 * std::f32::consts::PI * hz * i as f32 / sr).sin() * 0.5;
                let (l, _) = c.run(x, 0.7, 0.45, 0.4);
                if i > sr as usize {
                    pk = pk.max(l.abs());
                    if i % per == 0 {
                        lo = lo.min(pk);
                        hi = hi.max(pk);
                        pk = 0.0;
                    }
                }
            }
            (20.0 * (hi / lo).log10(), 20.0 * (hi / 0.5).log10())
        };
        let (wobble, level) = run(true, 41.2);
        assert!(wobble < 0.6, "the bass's low E wobbles {wobble:.2} dB");
        assert!(level.abs() < 1.0, "the bass's low E is {level:.2} dB off");
        let (sweep, _) = run(false, 1000.0);
        assert!(sweep > 1.0, "the guitar's chorus doesn't sweep ({sweep:.2} dB)");
    }
}
