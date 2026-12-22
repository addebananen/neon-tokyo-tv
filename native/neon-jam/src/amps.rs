//! The two amps, ported from Adrian's music app (Röststudio's bass-jam.js and guitar-fx.js) so a
//! mode sounds on the TV as it did there: the same curves, filters and levels.

use crate::dsp::{db_to_gain, Biquad, DcBlock, Kind, Shape, Shaper, Smooth};

/// The bass amp: a pre gain into a soft clip that gets harder with drive, back down after it,
/// then bass, middle and treble (90 Hz, 650 Hz, 2.5 kHz).
pub struct BassAmp {
    sr: f32,
    pre: Smooth,
    post: Smooth,
    shaper: Shaper,
    low: Biquad,
    mid: Biquad,
    high: Biquad,
    drive: f32,
}

impl BassAmp {
    pub fn new(sr: f32) -> Self {
        BassAmp {
            sr,
            pre: Smooth::new(1.0, sr, 20.0),
            post: Smooth::new(1.0, sr, 20.0),
            shaper: Shaper::new(Shape::Linear),
            low: Biquad::new(Kind::LowShelf, sr, 90.0, 0.707, 0.0),
            mid: Biquad::new(Kind::Peak, sr, 650.0, 0.9, 0.0),
            high: Biquad::new(Kind::HighShelf, sr, 2500.0, 0.707, 0.0),
            drive: -1.0,
        }
    }
    pub fn set(&mut self, drive: f32, bass: f32, mid: f32, treble: f32) {
        let drive = drive.clamp(0.0, 1.0);
        if (drive - self.drive).abs() > 1e-4 {
            self.drive = drive;
            self.shaper.set(if drive > 0.0 { Shape::Soft { k: drive * 30.0 } } else { Shape::Soft { k: 0.0 } });
        }
        self.pre.to(1.0 + drive * 4.0);
        self.post.to(1.0 / (1.0 + drive * 3.0));
        self.low.set(self.sr, 90.0, 0.707, bass);
        self.mid.set(self.sr, 650.0, 0.9, mid);
        self.high.set(self.sr, 2500.0, 0.707, treble);
    }
    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        let y = self.shaper.run(x * self.pre.tick()) * self.post.tick();
        self.high.run(self.mid.run(self.low.run(y)))
    }
    pub fn reset(&mut self) {
        self.shaper.reset();
        self.low.reset();
        self.mid.reset();
        self.high.reset();
    }
    /// The amp's tone curve at `f` (dB), for the panel's drawing.
    pub fn response_db(&self, f: f32) -> f32 {
        self.low.response_db(self.sr, f) + self.mid.response_db(self.sr, f) + self.high.response_db(self.sr, f)
    }
}

/// The bass cabinet: how much top end the speaker lets through.
pub struct BassCab {
    sr: f32,
    lp: Biquad,
}

impl BassCab {
    pub fn new(sr: f32) -> Self {
        BassCab { sr, lp: Biquad::new(Kind::Lowpass, sr, 5000.0, 0.7, 0.0) }
    }
    pub fn set(&mut self, hz: f32) {
        self.lp.set(self.sr, hz.clamp(1500.0, 16_000.0), 0.7, 0.0);
    }
    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        self.lp.run(x)
    }
    pub fn reset(&mut self) {
        self.lp.reset();
    }
    pub fn response_db(&self, f: f32) -> f32 {
        self.lp.response_db(self.sr, f)
    }
}

// ---------------------------------------------------------------- guitar

#[derive(Clone, Copy, Debug)]
pub struct AmpModel {
    pub g0: f32,
    pub g1: f32,
    pub stages: usize,
    pub asym: f32,
    pub tight: f32,
    pub mid: f32,
    pub scoop: f32,
    /// 0 none, 1 open 1x12, 2 closed 4x12
    pub cab: u8,
    pub trim: f32,
}

/// Clean, Crunch, Lead, High gain, Acoustic (the music app's AMPS, in its order).
pub const AMP_MODELS: [AmpModel; 5] = [
    AmpModel { g0: 0.8, g1: 5.0, stages: 1, asym: 0.08, tight: 70.0, mid: 600.0, scoop: -2.0, cab: 1, trim: 2.0 },
    AmpModel { g0: 3.0, g1: 28.0, stages: 2, asym: 0.25, tight: 90.0, mid: 750.0, scoop: 1.0, cab: 2, trim: -1.0 },
    AmpModel { g0: 12.0, g1: 110.0, stages: 2, asym: 0.2, tight: 110.0, mid: 720.0, scoop: 0.0, cab: 2, trim: -2.0 },
    AmpModel { g0: 30.0, g1: 260.0, stages: 3, asym: 0.12, tight: 150.0, mid: 650.0, scoop: -4.0, cab: 2, trim: -2.0 },
    AmpModel { g0: 1.0, g1: 1.0, stages: 0, asym: 0.0, tight: 60.0, mid: 800.0, scoop: 0.0, cab: 0, trim: 0.0 },
];

#[derive(Clone, Copy, Debug)]
pub struct DriveModel {
    pub g0: f32,
    pub g1: f32,
    pub hard: f32,
    pub bias: f32,
    pub low: f32,
    pub hump: f32,
}

/// Overdrive, Distortion, Fuzz.
pub const DRIVE_MODELS: [DriveModel; 3] = [
    DriveModel { g0: 1.5, g1: 40.0, hard: 1.2, bias: 0.05, low: -7.0, hump: 7.0 },
    DriveModel { g0: 6.0, g1: 220.0, hard: 3.0, bias: 0.0, low: -3.0, hump: 3.0 },
    DriveModel { g0: 20.0, g1: 600.0, hard: 6.0, bias: 0.25, low: 0.0, hump: 0.0 },
];

/// The drive pedal: low cut and a mid hump, the gain into its curve, a tone and a level.
pub struct Drive {
    sr: f32,
    low: Biquad,
    hump: Biquad,
    shaper: Shaper,
    dc: Biquad,
    tone: Biquad,
    gain: Smooth,
    level: Smooth,
    key: (i32, i32),
}

impl Drive {
    pub fn new(sr: f32) -> Self {
        Drive {
            sr,
            low: Biquad::new(Kind::LowShelf, sr, 220.0, 0.707, 0.0),
            hump: Biquad::new(Kind::Peak, sr, 720.0, 0.8, 0.0),
            shaper: Shaper::new(Shape::Tanh { h: 1.2, b: 0.05 }),
            dc: Biquad::new(Kind::Highpass, sr, 25.0, 0.7, 0.0),
            tone: Biquad::new(Kind::Lowpass, sr, 3000.0, 0.7, 0.0),
            gain: Smooth::new(1.0, sr, 20.0),
            level: Smooth::new(1.0, sr, 20.0),
            key: (-1, -1),
        }
    }
    pub fn set(&mut self, kind: usize, amt: f32, tone: f32, level_db: f32) {
        let d = DRIVE_MODELS[kind.min(2)];
        let amt = amt.clamp(0.0, 1.0);
        let dg = d.g0 * (d.g1 / d.g0).powf(amt);
        let key = (kind as i32, 0);
        if key != self.key {
            self.key = key;
            self.shaper.set(Shape::Tanh { h: d.hard, b: d.bias });
        }
        self.gain.to(dg);
        self.low.set(self.sr, 220.0, 0.707, d.low);
        self.hump.set(self.sr, 720.0, 0.8, d.hump);
        self.tone.set(self.sr, 900.0 * 9f32.powf(tone.clamp(0.0, 1.0)), 0.7, 0.0);
        // back to about the level that came in (times the level knob), as the music app worked it out
        let lvl = (0.35 * (dg * 0.12).max(1.0)).min(1.0) * 0.45 * db_to_gain(level_db) / (dg * 0.25).clamp(0.3, 1.0);
        self.level.to(lvl);
    }
    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        let x = self.hump.run(self.low.run(x));
        let y = self.shaper.run((x * self.gain.tick()).clamp(-8.0, 8.0));
        self.tone.run(self.dc.run(y)) * self.level.tick()
    }
    pub fn reset(&mut self) {
        self.low.reset();
        self.hump.reset();
        self.shaper.reset();
        self.dc.reset();
        self.tone.reset();
    }
}

struct Stage {
    gain: Smooth,
    shaper: Shaper,
    dc: Biquad,
    lp: Biquad,
}

/// The guitar amp: a tight low cut, up to three clipping stages, the tone stack, the power amp,
/// presence and the cabinet.
pub struct GuitarAmp {
    sr: f32,
    tight: Biquad,
    stages: [Stage; 3],
    n_stages: usize,
    ts_b: Biquad,
    ts_m: Biquad,
    ts_t: Biquad,
    pw: Shaper,
    pw_gain: Smooth,
    pres: Biquad,
    cab: [Biquad; 6],
    out: Smooth,
    model: i32,
}

impl GuitarAmp {
    pub fn new(sr: f32) -> Self {
        let st = || Stage {
            gain: Smooth::new(1.0, sr, 20.0),
            shaper: Shaper::new(Shape::Linear),
            dc: Biquad::new(Kind::Highpass, sr, 30.0, 0.7, 0.0),
            lp: Biquad::new(Kind::Lowpass, sr, 7500.0, 0.6, 0.0),
        };
        GuitarAmp {
            sr,
            tight: Biquad::new(Kind::Highpass, sr, 90.0, 0.7, 0.0),
            stages: [st(), st(), st()],
            n_stages: 1,
            ts_b: Biquad::new(Kind::LowShelf, sr, 110.0, 0.707, 0.0),
            ts_m: Biquad::new(Kind::Peak, sr, 700.0, 0.7, 0.0),
            ts_t: Biquad::new(Kind::HighShelf, sr, 2600.0, 0.707, 0.0),
            pw: Shaper::new(Shape::Linear),
            pw_gain: Smooth::new(1.0, sr, 20.0),
            pres: Biquad::new(Kind::HighShelf, sr, 4800.0, 0.707, 0.0),
            cab: [
                Biquad::new(Kind::Highpass, sr, 75.0, 0.9, 0.0),
                Biquad::new(Kind::Peak, sr, 110.0, 1.5, 0.0),
                Biquad::new(Kind::Peak, sr, 420.0, 1.2, 0.0),
                Biquad::new(Kind::Peak, sr, 2300.0, 1.3, 0.0),
                Biquad::new(Kind::Lowpass, sr, 5200.0, 0.8, 0.0),
                Biquad::new(Kind::Lowpass, sr, 6800.0, 0.6, 0.0),
            ],
            out: Smooth::new(1.0, sr, 20.0),
            model: -1,
        }
    }

    pub fn set(&mut self, model: usize, gain: f32, bass: f32, mid: f32, treble: f32, presence: f32) {
        let a = AMP_MODELS[model.min(AMP_MODELS.len() - 1)];
        let g = a.g0 * (a.g1 / a.g0).powf(gain.clamp(0.0, 1.0));
        let sr = self.sr;
        self.tight.set(sr, a.tight, 0.7, 0.0);
        let per = if a.stages > 0 { g.powf(1.0 / a.stages as f32) } else { 1.0 };
        if model as i32 != self.model {
            self.model = model as i32;
            self.n_stages = a.stages;
            for (i, s) in self.stages.iter_mut().enumerate() {
                let on = i < a.stages;
                s.shaper.set(if on { Shape::Tanh { h: 1.0, b: if i == 0 { a.asym } else { a.asym * 0.5 } } } else { Shape::Linear });
            }
            self.pw.set(if a.stages > 0 { Shape::Tanh { h: 1.0, b: 0.02 } } else { Shape::Linear });
            let cb: [f32; 6] = match a.cab {
                2 => [75.0, 3.0, -3.0, 3.5, 5200.0, 6800.0],
                1 => [65.0, 1.5, -1.5, 2.5, 6500.0, 8500.0],
                _ => [20.0, 0.0, 0.0, 0.0, 20_000.0, 20_000.0],
            };
            self.cab[0].set(sr, cb[0], 0.9, 0.0);
            self.cab[1].set(sr, 110.0, 1.5, cb[1]);
            self.cab[2].set(sr, 420.0, 1.2, cb[2]);
            self.cab[3].set(sr, 2300.0, 1.3, cb[3]);
            self.cab[4].set(sr, cb[4], 0.8, 0.0);
            self.cab[5].set(sr, cb[5], 0.6, 0.0);
        }
        for (i, s) in self.stages.iter_mut().enumerate() {
            let on = i < a.stages;
            s.gain.to(if on { per * if i == 0 { 1.0 } else { 2.2 } } else { 1.0 });
            s.lp.set(sr, if on { 7000.0 - i as f32 * 1200.0 } else { 20_000.0 }, 0.6, 0.0);
            s.dc.set(sr, if on { 30.0 } else { 5.0 }, 0.7, 0.0);
        }
        self.ts_b.set(sr, 110.0, 0.707, bass);
        self.ts_m.set(sr, a.mid, 0.7, a.scoop + mid);
        self.ts_t.set(sr, 2600.0, 0.707, treble);
        self.pw_gain.to(if a.stages > 0 { 0.9 } else { 1.0 });
        self.pres.set(sr, 4800.0, 0.707, presence);
        // the amp's own level: the clipping stages end near ±0.7 whatever the gain; a clean amp follows the input
        let lvl = if a.stages >= 2 { 0.32 } else if a.stages == 1 { 0.75 / g.clamp(1.0, 4.0) * 1.6 } else { 1.4 };
        self.out.to(lvl * db_to_gain(a.trim));
    }

    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        let mut y = self.tight.run(x);
        for i in 0..self.n_stages {
            let s = &mut self.stages[i];
            let v = s.shaper.run((y * s.gain.tick()).clamp(-8.0, 8.0));
            y = s.lp.run(s.dc.run(v));
        }
        y = self.ts_t.run(self.ts_m.run(self.ts_b.run(y)));
        y = if self.n_stages > 0 { self.pw.run((y * self.pw_gain.tick()).clamp(-4.0, 4.0)) } else { y };
        y = self.pres.run(y);
        for c in self.cab.iter_mut() {
            y = c.run(y);
        }
        y * self.out.tick()
    }

    pub fn reset(&mut self) {
        self.tight.reset();
        for s in self.stages.iter_mut() {
            s.shaper.reset();
            s.dc.reset();
            s.lp.reset();
        }
        self.ts_b.reset();
        self.ts_m.reset();
        self.ts_t.reset();
        self.pw.reset();
        self.pres.reset();
        for c in self.cab.iter_mut() {
            c.reset();
        }
    }

    pub fn response_db(&self, f: f32) -> f32 {
        let sr = self.sr;
        let mut d = self.ts_b.response_db(sr, f) + self.ts_m.response_db(sr, f) + self.ts_t.response_db(sr, f) + self.pres.response_db(sr, f);
        for c in self.cab.iter() {
            d += c.response_db(sr, f);
        }
        d
    }
}

/// The input's own clean-up: a dc blocker and a low cut under the lowest string.
pub struct InputClean {
    dc: DcBlock,
}

impl InputClean {
    pub fn new(sr: f32) -> Self {
        InputClean { dc: DcBlock::new(sr, 8.0) }
    }
    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        self.dc.run(x)
    }
    pub fn reset(&mut self) {
        self.dc.reset();
    }
}
