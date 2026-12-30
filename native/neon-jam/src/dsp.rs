//! The small parts every sound is made of: filters, smoothing, delay lines, envelopes and the
//! curves that make an amp break up. Nothing here allocates once made, so all of it may run on
//! the audio thread.

use std::f32::consts::PI;

#[inline]
pub fn db_to_gain(db: f32) -> f32 {
    10f32.powf(db / 20.0)
}

#[inline]
pub fn gain_to_db(g: f32) -> f32 {
    if g <= 1e-9 {
        -180.0
    } else {
        20.0 * g.log10()
    }
}

/// A value that glides to where it is sent instead of jumping (a jump in a gain is a click).
#[derive(Clone, Copy, Debug)]
pub struct Smooth {
    pub v: f32,
    target: f32,
    coef: f32,
}

impl Smooth {
    pub fn new(v: f32, sr: f32, ms: f32) -> Self {
        let mut s = Smooth { v, target: v, coef: 0.0 };
        s.set_time(sr, ms);
        s
    }
    pub fn set_time(&mut self, sr: f32, ms: f32) {
        self.coef = 1.0 - (-1.0 / (0.001 * ms.max(0.01) * sr)).exp();
    }
    #[inline]
    pub fn to(&mut self, t: f32) {
        self.target = t;
    }
    #[inline]
    pub fn jump(&mut self, t: f32) {
        self.target = t;
        self.v = t;
    }
    #[inline]
    pub fn tick(&mut self) -> f32 {
        self.v += (self.target - self.v) * self.coef;
        self.v
    }
    pub fn target(&self) -> f32 {
        self.target
    }
    pub fn settled(&self) -> bool {
        (self.target - self.v).abs() < 1e-5
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Kind {
    Lowpass,
    Highpass,
    Peak,
    LowShelf,
    HighShelf,
    Bandpass,
}

/// One second-order filter (the cookbook's), transposed direct form II.
#[derive(Clone, Copy, Debug)]
pub struct Biquad {
    b0: f32,
    b1: f32,
    b2: f32,
    a1: f32,
    a2: f32,
    z1: f32,
    z2: f32,
    kind: Kind,
    f: f32,
    q: f32,
    g: f32,
}

impl Biquad {
    pub fn new(kind: Kind, sr: f32, f: f32, q: f32, gain_db: f32) -> Self {
        let mut b = Biquad { b0: 1.0, b1: 0.0, b2: 0.0, a1: 0.0, a2: 0.0, z1: 0.0, z2: 0.0, kind, f: -1.0, q: -1.0, g: f32::NAN };
        b.set(sr, f, q, gain_db);
        b
    }

    /// A filter that passes everything as it is.
    pub fn flat() -> Self {
        Biquad { b0: 1.0, b1: 0.0, b2: 0.0, a1: 0.0, a2: 0.0, z1: 0.0, z2: 0.0, kind: Kind::Peak, f: 1000.0, q: 1.0, g: 0.0 }
    }

    pub fn set_kind(&mut self, sr: f32, kind: Kind, f: f32, q: f32, gain_db: f32) {
        self.kind = kind;
        self.f = -1.0;
        self.set(sr, f, q, gain_db);
    }

    /// New corner, Q and gain; the work is only done when one of them really moved.
    pub fn set(&mut self, sr: f32, f: f32, q: f32, gain_db: f32) {
        let f = f.clamp(5.0, sr * 0.49);
        let q = q.max(0.05);
        if (f - self.f).abs() < 1e-3 && (q - self.q).abs() < 1e-5 && (gain_db - self.g).abs() < 1e-4 {
            return;
        }
        self.f = f;
        self.q = q;
        self.g = gain_db;
        let w = 2.0 * PI * f / sr;
        let (sw, cw) = w.sin_cos();
        let alpha = sw / (2.0 * q);
        let a = 10f32.powf(gain_db / 40.0);
        let (b0, b1, b2, a0, a1, a2) = match self.kind {
            Kind::Lowpass => ((1.0 - cw) / 2.0, 1.0 - cw, (1.0 - cw) / 2.0, 1.0 + alpha, -2.0 * cw, 1.0 - alpha),
            Kind::Highpass => ((1.0 + cw) / 2.0, -(1.0 + cw), (1.0 + cw) / 2.0, 1.0 + alpha, -2.0 * cw, 1.0 - alpha),
            Kind::Bandpass => (alpha, 0.0, -alpha, 1.0 + alpha, -2.0 * cw, 1.0 - alpha),
            Kind::Peak => (1.0 + alpha * a, -2.0 * cw, 1.0 - alpha * a, 1.0 + alpha / a, -2.0 * cw, 1.0 - alpha / a),
            Kind::LowShelf => {
                // (shelf slope 1, as the web's lowshelf: alpha = sin w / 2 * sqrt 2)
                let two_sqrt_a_alpha = 2.0 * a.sqrt() * (sw / 2.0 * std::f32::consts::SQRT_2);
                (
                    a * ((a + 1.0) - (a - 1.0) * cw + two_sqrt_a_alpha),
                    2.0 * a * ((a - 1.0) - (a + 1.0) * cw),
                    a * ((a + 1.0) - (a - 1.0) * cw - two_sqrt_a_alpha),
                    (a + 1.0) + (a - 1.0) * cw + two_sqrt_a_alpha,
                    -2.0 * ((a - 1.0) + (a + 1.0) * cw),
                    (a + 1.0) + (a - 1.0) * cw - two_sqrt_a_alpha,
                )
            }
            Kind::HighShelf => {
                let two_sqrt_a_alpha = 2.0 * a.sqrt() * (sw / 2.0 * std::f32::consts::SQRT_2);
                (
                    a * ((a + 1.0) + (a - 1.0) * cw + two_sqrt_a_alpha),
                    -2.0 * a * ((a - 1.0) + (a + 1.0) * cw),
                    a * ((a + 1.0) + (a - 1.0) * cw - two_sqrt_a_alpha),
                    (a + 1.0) - (a - 1.0) * cw + two_sqrt_a_alpha,
                    2.0 * ((a - 1.0) - (a + 1.0) * cw),
                    (a + 1.0) - (a - 1.0) * cw - two_sqrt_a_alpha,
                )
            }
        };
        self.b0 = b0 / a0;
        self.b1 = b1 / a0;
        self.b2 = b2 / a0;
        self.a1 = a1 / a0;
        self.a2 = a2 / a0;
    }

    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        let y = self.b0 * x + self.z1;
        self.z1 = self.b1 * x - self.a1 * y + self.z2;
        self.z2 = self.b2 * x - self.a2 * y;
        y
    }

    pub fn reset(&mut self) {
        self.z1 = 0.0;
        self.z2 = 0.0;
    }

    /// How loud the filter makes a sine at `f` (dB), for the curves the panel draws.
    pub fn response_db(&self, sr: f32, f: f32) -> f32 {
        let w = 2.0 * PI * f / sr;
        let (s1, c1) = w.sin_cos();
        let (s2, c2) = (2.0 * w).sin_cos();
        let nr = self.b0 + self.b1 * c1 + self.b2 * c2;
        let ni = -(self.b1 * s1 + self.b2 * s2);
        let dr = 1.0 + self.a1 * c1 + self.a2 * c2;
        let di = -(self.a1 * s1 + self.a2 * s2);
        let num = nr * nr + ni * ni;
        let den = (dr * dr + di * di).max(1e-20);
        10.0 * (num / den).max(1e-20).log10()
    }
}

/// Takes away the slow drift a signal can have (a dc offset or a step when a cable goes in).
#[derive(Clone, Copy, Debug)]
pub struct DcBlock {
    x1: f32,
    y1: f32,
    r: f32,
}

impl DcBlock {
    pub fn new(sr: f32, hz: f32) -> Self {
        DcBlock { x1: 0.0, y1: 0.0, r: (-2.0 * PI * hz / sr).exp() }
    }
    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        let y = x - self.x1 + self.r * self.y1;
        self.x1 = x;
        self.y1 = y;
        y
    }
    pub fn reset(&mut self) {
        self.x1 = 0.0;
        self.y1 = 0.0;
    }
}

/// A delay line with a fractional read (for chorus and echoes). Its length is fixed when made.
#[derive(Clone, Debug)]
pub struct DelayLine {
    buf: Vec<f32>,
    mask: usize,
    w: usize,
}

impl DelayLine {
    pub fn new(max_samples: usize) -> Self {
        let n = (max_samples + 4).next_power_of_two();
        DelayLine { buf: vec![0.0; n], mask: n - 1, w: 0 }
    }
    #[inline]
    pub fn push(&mut self, x: f32) {
        self.buf[self.w] = x;
        self.w = (self.w + 1) & self.mask;
    }
    /// The sample `d` samples ago (d >= 2), read between samples with a cubic.
    #[inline]
    pub fn read(&self, d: f32) -> f32 {
        let d = d.clamp(2.0, (self.mask - 3) as f32);
        let i = d.floor();
        let t = d - i;
        let i = i as usize;
        let at = |k: usize| self.buf[(self.w.wrapping_sub(k)) & self.mask];
        let (y0, y1, y2, y3) = (at(i - 1), at(i), at(i + 1), at(i + 2));
        // (Catmull-Rom through the four around the point)
        let a = -0.5 * y0 + 1.5 * y1 - 1.5 * y2 + 0.5 * y3;
        let b = y0 - 2.5 * y1 + 2.0 * y2 - 0.5 * y3;
        let c = -0.5 * y0 + 0.5 * y2;
        ((a * t + b) * t + c) * t + y1
    }
    #[inline]
    pub fn tap(&self, d: usize) -> f32 {
        self.buf[(self.w.wrapping_sub(d.max(1))) & self.mask]
    }
    pub fn reset(&mut self) {
        self.buf.iter_mut().for_each(|v| *v = 0.0);
    }
}

/// How loud the signal is just now: up at once, down slowly.
#[derive(Clone, Copy, Debug)]
pub struct Envelope {
    pub v: f32,
    att: f32,
    rel: f32,
}

impl Envelope {
    pub fn new(sr: f32, attack_ms: f32, release_ms: f32) -> Self {
        let c = |ms: f32| 1.0 - (-1.0 / (0.001 * ms.max(0.001) * sr)).exp();
        Envelope { v: 0.0, att: c(attack_ms), rel: c(release_ms) }
    }
    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        let a = x.abs();
        self.v += (a - self.v) * if a > self.v { self.att } else { self.rel };
        self.v
    }
}

// ---------------------------------------------------------------- the curves (with ADAA)

/// ln(cosh(x)) without overflow, the antiderivative of tanh.
#[inline]
fn logcosh(x: f64) -> f64 {
    let a = x.abs();
    a + (-2.0 * a).exp().ln_1p() - std::f64::consts::LN_2
}

/// Runs `f` with the FPU flushing denormal numbers to zero (the decaying tail of a reverb or a
/// filter otherwise ends in numbers so small some cores slow down a hundredfold on them, a
/// crackle on a quiet note), then puts the thread's own mode back. On 64-bit ARM (the box) the
/// FPCR's FZ bit; elsewhere (the tests) as it is.
#[inline]
pub fn flush_denormals<R>(f: impl FnOnce() -> R) -> R {
    #[cfg(target_arch = "aarch64")]
    {
        let old: u64;
        unsafe {
            std::arch::asm!("mrs {0}, fpcr", out(reg) old, options(nostack, preserves_flags));
            std::arch::asm!("msr fpcr, {0}", in(reg) old | (1 << 24), options(nostack, preserves_flags));
        }
        let r = f();
        unsafe {
            std::arch::asm!("msr fpcr, {0}", in(reg) old, options(nostack, preserves_flags));
        }
        r
    }
    #[cfg(not(target_arch = "aarch64"))]
    {
        f()
    }
}

/// A curve that breaks a signal up, with first-order antiderivative anti-aliasing: the curve's
/// average between two samples instead of its value, which takes most of the harsh fold-over
/// (aliasing) a plain curve makes, at the cost of half a sample.
#[derive(Clone, Copy, Debug)]
pub struct Shaper {
    shape: Shape,
    // (the antiderivative's difference in doubles: in floats two close values of a large
    // antiderivative cancel into audible hiss on a slow, loud note)
    x1: f64,
    f1: f64,
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Shape {
    /// Straight through.
    Linear,
    /// The music app's bass curve: (1 + k) x / (1 + k |x|), flat past ±1.
    Soft { k: f32 },
    /// (tanh(h (x + b)) - tanh(h b)) / tanh(h): a tube's even harmonics with b, harder with h.
    Tanh { h: f32, b: f32 },
}

impl Shaper {
    pub fn new(shape: Shape) -> Self {
        Shaper { shape, x1: 0.0, f1: 0.0 }
    }
    pub fn set(&mut self, shape: Shape) {
        if shape != self.shape {
            self.shape = shape;
            self.f1 = Self::anti(shape, self.x1);
        }
    }
    #[inline]
    fn value(shape: Shape, x: f32) -> f32 {
        match shape {
            Shape::Linear => x,
            Shape::Soft { k } => {
                if x.abs() >= 1.0 {
                    x.signum()
                } else {
                    (1.0 + k) * x / (1.0 + k * x.abs())
                }
            }
            Shape::Tanh { h, b } => ((h * (x + b)).tanh() - (h * b).tanh()) / h.tanh(),
        }
    }
    #[inline]
    fn anti(shape: Shape, x: f64) -> f64 {
        match shape {
            Shape::Linear => 0.5 * x * x,
            Shape::Soft { k } => {
                let k = k as f64;
                let a = x.abs();
                if k < 1e-4 {
                    if a <= 1.0 {
                        0.5 * x * x
                    } else {
                        0.5 + (a - 1.0)
                    }
                } else {
                    let f = |a: f64| (1.0 + k) / k * (a - (k * a).ln_1p() / k);
                    if a <= 1.0 {
                        f(a)
                    } else {
                        f(1.0) + (a - 1.0)
                    }
                }
            }
            Shape::Tanh { h, b } => {
                let (h, b) = (h as f64, b as f64);
                (logcosh(h * (x + b)) / h - (h * b).tanh() * x) / h.tanh()
            }
        }
    }
    #[inline]
    pub fn run(&mut self, x: f32) -> f32 {
        let x = x.clamp(-64.0, 64.0) as f64;
        let f = Self::anti(self.shape, x);
        let d = x - self.x1;
        let y = if d.abs() > 1e-5 {
            ((f - self.f1) / d) as f32
        } else {
            Self::value(self.shape, (0.5 * (x + self.x1)) as f32)
        };
        self.x1 = x;
        self.f1 = f;
        y
    }
    pub fn reset(&mut self) {
        self.x1 = 0.0;
        self.f1 = Self::anti(self.shape, 0.0);
    }
}

// ---------------------------------------------------------------- dynamics

/// A compressor as the web's DynamicsCompressor behaves (soft knee, its own make-up gain), so the
/// modes sound as they did in the music app. Mono detector, the gain on whatever passes through.
#[derive(Clone, Copy, Debug)]
pub struct Compressor {
    sr: f32,
    pub threshold: f32,
    pub ratio: f32,
    pub knee: f32,
    att: f32,
    rel: f32,
    env_db: f32,
    /// How much it is turning down now, dB (0 or less), for the meter.
    pub reduction: f32,
    makeup: f32,
    pub extra_makeup_db: f32,
}

impl Compressor {
    pub fn new(sr: f32) -> Self {
        let mut c = Compressor { sr, threshold: -24.0, ratio: 4.0, knee: 6.0, att: 0.0, rel: 0.0, env_db: -120.0, reduction: 0.0, makeup: 1.0, extra_makeup_db: 0.0 };
        c.set_times(10.0, 150.0);
        c.set(-24.0, 4.0, 6.0);
        c
    }
    pub fn set_times(&mut self, attack_ms: f32, release_ms: f32) {
        self.att = 1.0 - (-1.0 / (0.001 * attack_ms * self.sr)).exp();
        self.rel = 1.0 - (-1.0 / (0.001 * release_ms * self.sr)).exp();
    }
    pub fn set(&mut self, threshold: f32, ratio: f32, knee: f32) {
        self.threshold = threshold;
        self.ratio = ratio.max(1.0);
        self.knee = knee.max(0.0);
        // the web's own make-up: what a full-scale signal is turned down by, made up to the 0.6th power
        let full = self.curve(0.0);
        self.makeup = db_to_gain(-full * 0.6 + self.extra_makeup_db);
    }
    /// The gain change (dB, 0 or less) for a level `x` dB.
    #[inline]
    fn curve(&self, x: f32) -> f32 {
        let t = self.threshold;
        let k = self.knee;
        let r = self.ratio;
        let over = x - t;
        if 2.0 * over < -k {
            0.0
        } else if k > 0.0 && 2.0 * over.abs() <= k {
            (1.0 / r - 1.0) * (over + k / 2.0).powi(2) / (2.0 * k)
        } else {
            (1.0 / r - 1.0) * over
        }
    }
    #[inline]
    pub fn gain(&mut self, detector: f32) -> f32 {
        let lvl = gain_to_db(detector.abs().max(1e-7));
        // (the envelope in dB: an attack and a release as the web's)
        self.env_db += (lvl - self.env_db) * if lvl > self.env_db { self.att } else { self.rel };
        let gr = self.curve(self.env_db);
        self.reduction = gr;
        db_to_gain(gr) * self.makeup
    }
    pub fn reset(&mut self) {
        self.env_db = -120.0;
        self.reduction = 0.0;
    }
}

/// The music app's noise gate: shuts the hum and hiss between notes, opens at once on a note,
/// lets it ring out softly. Same numbers as its worklet.
#[derive(Clone, Copy, Debug)]
pub struct Gate {
    env: f32,
    g: f32,
    hold: u32,
    open: bool,
    att: f32,
    rel: f32,
    env_rel: f32,
    hold_n: u32,
}

impl Gate {
    pub fn new(sr: f32) -> Self {
        Gate {
            env: 0.0,
            g: 1.0,
            hold: 0,
            open: true,
            att: 1.0 - (-1.0 / (0.0006 * sr)).exp(),
            rel: 1.0 - (-1.0 / (0.1 * sr)).exp(),
            env_rel: 1.0 - (-1.0 / (0.025 * sr)).exp(),
            hold_n: (0.07 * sr) as u32,
        }
    }
    /// The gain for this sample of `x`, with the gate open above `thr` (linear).
    #[inline]
    pub fn gain(&mut self, x: f32, thr: f32, on: bool) -> f32 {
        let a = x.abs();
        self.env = if a > self.env { a } else { self.env + (a - self.env) * self.env_rel };
        if self.env > thr {
            self.open = true;
            self.hold = self.hold_n;
        } else if self.env < thr * 0.5 {
            if self.hold > 0 {
                self.hold -= 1;
            } else {
                self.open = false;
            }
        }
        let target = if !on || self.open { 1.0 } else { 0.0005 };
        self.g += (target - self.g) * if target > self.g { self.att } else { self.rel };
        self.g
    }
    pub fn is_open(&self) -> bool {
        self.open
    }
    pub fn reset(&mut self) {
        self.env = 0.0;
        self.g = 1.0;
        self.open = true;
        self.hold = 0;
    }
}

/// Switches a pedal in or out without a click: the dry and the pedal's sound cross over 20 ms.
#[derive(Clone, Copy, Debug)]
pub struct Bypass {
    pub wet: Smooth,
}

impl Bypass {
    pub fn new(sr: f32, on: bool) -> Self {
        Bypass { wet: Smooth::new(if on { 1.0 } else { 0.0 }, sr, 12.0) }
    }
    #[inline]
    pub fn set(&mut self, on: bool) {
        self.wet.to(if on { 1.0 } else { 0.0 });
    }
    /// Whether the pedal's own path needs to run at all (on, or still fading).
    #[inline]
    pub fn active(&self) -> bool {
        self.wet.target() > 0.5 || self.wet.v > 1e-4
    }
    #[inline]
    pub fn mix(&mut self, dry: f32, wet: f32) -> f32 {
        let w = self.wet.tick();
        dry + (wet - dry) * w
    }
}

/// A sine for slow movement (chorus).
#[derive(Clone, Copy, Debug)]
pub struct Lfo {
    ph: f32,
}

impl Lfo {
    pub fn new() -> Self {
        Lfo { ph: 0.0 }
    }
    #[inline]
    pub fn tick(&mut self, sr: f32, hz: f32) -> f32 {
        self.ph += hz / sr;
        if self.ph >= 1.0 {
            self.ph -= 1.0;
        }
        (2.0 * PI * self.ph).sin()
    }
}

impl Default for Lfo {
    fn default() -> Self {
        Self::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn shelves_and_peaks_have_their_gain() {
        let sr = 48_000.0;
        let ls = Biquad::new(Kind::LowShelf, sr, 90.0, 0.707, 6.0);
        assert!((ls.response_db(sr, 20.0) - 6.0).abs() < 0.6, "{}", ls.response_db(sr, 20.0));
        assert!(ls.response_db(sr, 5000.0).abs() < 0.3);
        let hs = Biquad::new(Kind::HighShelf, sr, 2500.0, 0.707, -6.0);
        assert!((hs.response_db(sr, 15_000.0) + 6.0).abs() < 0.6, "{}", hs.response_db(sr, 15_000.0));
        assert!(hs.response_db(sr, 100.0).abs() < 0.3);
        let pk = Biquad::new(Kind::Peak, sr, 650.0, 0.9, 4.0);
        assert!((pk.response_db(sr, 650.0) - 4.0).abs() < 0.05);
        let hp = Biquad::new(Kind::Highpass, sr, 30.0, 0.707, 0.0);
        assert!(hp.response_db(sr, 10.0) < -15.0);
        assert!(hp.response_db(sr, 200.0).abs() < 0.2);
    }

    #[test]
    fn adaa_follows_the_curve() {
        for shape in [Shape::Soft { k: 12.0 }, Shape::Tanh { h: 1.0, b: 0.2 }, Shape::Linear] {
            let mut s = Shaper::new(shape);
            s.reset();
            // a slow sine: the averaged curve is the curve
            let mut err = 0.0f32;
            let mut prev = 0.0;
            for i in 0..4800 {
                let x = 1.5 * (2.0 * PI * 50.0 * i as f32 / 48_000.0).sin();
                let y = s.run(x);
                if i > 10 {
                    let mid = Shaper::value(shape, 0.5 * (x + prev));
                    err = err.max((y - mid).abs());
                }
                prev = x;
            }
            assert!(err < 0.01, "{shape:?}: {err}");
        }
    }

    #[test]
    fn compressor_turns_loud_down() {
        let mut c = Compressor::new(48_000.0);
        c.set(-20.0, 4.0, 0.0);
        let mut g = 1.0;
        for _ in 0..48_000 {
            g = c.gain(1.0);
        }
        // 20 dB over at 4:1 = 15 dB down, then the make-up of 0.6 * 15
        assert!((gain_to_db(g) - (-15.0 + 9.0)).abs() < 0.3, "{}", gain_to_db(g));
    }
}
