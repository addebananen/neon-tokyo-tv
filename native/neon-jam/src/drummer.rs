//! The drummer who waits. He says nothing until he has heard four even notes, comes in on the next
//! bar at their tempo, follows it as it moves, puts his kick where the player's notes fall, and
//! stops when the player stops: down to the hi-hat, then silent, listening. The first note after
//! that is the new "one", and he is in on it.
//!
//! Everything here runs in the audio callback: no locks, no memory asked for. The player's notes
//! come in as engine frames ([Drummer::note]); what is heard back is placed so that it meets them
//! at the ear (a drum leaves the round trip earlier than a note arrives).

use std::f32::consts::PI;
use std::sync::atomic::{fence, AtomicU32, AtomicU64, Ordering};

/// What he is doing, as the panel says it.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Mood {
    Off = 0,
    /// Nothing heard yet (or not for a long time).
    Waiting = 1,
    /// Counting the player's first notes.
    Hearing = 2,
    /// Counting in, or playing.
    Playing = 3,
    /// The player stopped: the hi-hat alone, going down.
    Holding = 4,
    /// Silent, the tempo still in his foot: the next note is the one.
    Ready = 5,
}

/// The sixteenths of a bar.
const BAR: i64 = 16;
/// Four notes this far apart are the beat itself (s): 166 to 55 BPM. Only shorter ones are parts of it ...
const BEAT_MIN: f64 = 0.36;
const BEAT_MAX: f64 = 1.1;
/// ... and a little beyond once he follows.
const FOLLOW_MIN: f64 = 0.3;
const FOLLOW_MAX: f64 = 1.3;
/// A note this near his beat (s) is on it. Whoever plays to a drummer lands a little early or late
/// all the time: answered, that ran away with the tempo (20 ms early: 100 BPM was 133 in 32 beats).
const ON_IT: f64 = 0.030;
/// The same while the player's own notes say that the tempo moves.
const MOVING: f64 = 0.010;
/// Once it does, for this many beats more.
const STAYS: f64 = 2.0;
/// So much of a beat, every beat, is a tempo that moves and not a hand that is uneven.
const GOES: f64 = 0.010;
/// Softer than this beside the usual is a hand on the strings, not a note to go by (dB).
const TOUCH: f32 = 12.0;
/// ... and before there is a usual.
const FLOOR: f32 = -42.0;
/// How long he remembers the tempo after the last sound (s).
const REMEMBERS: f64 = 14.0;
/// Two notes further apart than this are not a beat (s).
const LOST: f64 = 2.2;
const KEPT: usize = 8;
const FITS: usize = 16;

/// What the panel draws, written by the audio thread and read by copying.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct DrumView {
    pub mood: u32,
    /// The notes counted so far, 0 to 4.
    pub heard: u32,
    /// Frames to a beat (0: not known).
    pub period: f64,
    /// The engine frame the first bar's first beat falls on, as the tempo stands now.
    pub anchor: f64,
    /// Where in the bar the kick is, bit 0 the one, an eighth each.
    pub kicks: u32,
    /// The bar he came in on (in bars from `anchor`): before it he counts in.
    pub enters: i64,
}

pub struct DrumCell {
    ver: AtomicU32,
    mood: AtomicU32,
    heard: AtomicU32,
    period: AtomicU64,
    anchor: AtomicU64,
    kicks: AtomicU32,
    enters: AtomicU64,
}

impl DrumCell {
    pub fn new() -> Self {
        DrumCell { ver: AtomicU32::new(0), mood: AtomicU32::new(0), heard: AtomicU32::new(0), period: AtomicU64::new(0), anchor: AtomicU64::new(0), kicks: AtomicU32::new(0), enters: AtomicU64::new(0) }
    }
    fn write(&self, v: &DrumView) {
        self.ver.fetch_add(1, Ordering::AcqRel);
        self.mood.store(v.mood, Ordering::Relaxed);
        self.heard.store(v.heard, Ordering::Relaxed);
        self.period.store(v.period.to_bits(), Ordering::Relaxed);
        self.anchor.store(v.anchor.to_bits(), Ordering::Relaxed);
        self.kicks.store(v.kicks, Ordering::Relaxed);
        self.enters.store(v.enters as u64, Ordering::Relaxed);
        self.ver.fetch_add(1, Ordering::Release);
    }
    pub fn read(&self) -> DrumView {
        loop {
            let v1 = self.ver.load(Ordering::Acquire);
            if v1 % 2 == 1 {
                std::hint::spin_loop();
                continue;
            }
            let v = DrumView {
                mood: self.mood.load(Ordering::Relaxed),
                heard: self.heard.load(Ordering::Relaxed),
                period: f64::from_bits(self.period.load(Ordering::Relaxed)),
                anchor: f64::from_bits(self.anchor.load(Ordering::Relaxed)),
                kicks: self.kicks.load(Ordering::Relaxed),
                enters: self.enters.load(Ordering::Relaxed) as i64,
            };
            fence(Ordering::Acquire);
            if self.ver.load(Ordering::Relaxed) == v1 {
                return v;
            }
        }
    }
}

impl Default for DrumCell {
    fn default() -> Self {
        Self::new()
    }
}

/// White noise, and the same with its lows taken out.
struct Noise {
    seed: u32,
    last: f32,
    last2: f32,
}

impl Noise {
    #[inline]
    fn white(&mut self) -> f32 {
        self.seed = self.seed.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
        (self.seed >> 9) as f32 / (1u32 << 22) as f32 - 1.0
    }
    /// Twice differentiated: what a cymbal has.
    #[inline]
    fn bright(&mut self) -> f32 {
        let n = self.white();
        let y = n - 2.0 * self.last + self.last2;
        self.last2 = self.last;
        self.last = n;
        y * 0.3
    }
}

/// One drum: how loud it is struck and how long ago (in samples; past its end it is silent).
#[derive(Clone, Copy)]
struct Struck {
    vel: f32,
    t: u32,
    ph: f32,
    ph2: f32,
}

impl Struck {
    const REST: Struck = Struck { vel: 0.0, t: u32::MAX, ph: 0.0, ph2: 0.0 };
    fn hit(&mut self, vel: f32) {
        *self = Struck { vel, t: 0, ph: 0.0, ph2: 0.0 };
    }
}

/// An eighties drum machine: a round kick, a short fat snare, a dry hi-hat, a crash.
struct Kit {
    sr: f32,
    kick: Struck,
    snare: Struck,
    hat: Struck,
    hat_len: f32,
    crash: Struck,
    noise: Noise,
    /// The snare's noise through one pole each way.
    lo: f32,
    hi: f32,
    /// What the kick and the snare gave last, and what is left of a sound cut off by the next.
    was: [f32; 2],
    rest: f32,
    last: f32,
}

impl Kit {
    fn new(sr: f32) -> Self {
        Kit { sr, kick: Struck::REST, snare: Struck::REST, hat: Struck::REST, hat_len: 0.03, crash: Struck::REST, noise: Noise { seed: 77, last: 0.0, last2: 0.0 }, lo: 0.0, hi: 0.0, was: [0.0; 2], rest: 0.0, last: 0.0 }
    }
    /// A drum struck again while it sounds: what it was at goes down in 3 ms under the new one, no step.
    fn kick(&mut self, vel: f32) {
        self.rest += self.was[0];
        self.kick.hit(vel);
    }
    fn snare(&mut self, vel: f32) {
        self.rest += self.was[1];
        self.snare.hit(vel);
    }
    /// All of it stops, as softly.
    fn quiet(&mut self) {
        self.rest = self.last;
        self.was = [0.0; 2];
        self.kick = Struck::REST;
        self.snare = Struck::REST;
        self.hat = Struck::REST;
        self.crash = Struck::REST;
    }
    #[inline]
    fn tick(&mut self) -> f32 {
        let sr = self.sr;
        let mut y = self.rest;
        self.rest -= self.rest * (1000.0 / sr).min(0.5);
        if self.rest.abs() < 1e-6 {
            self.rest = 0.0;
        }
        self.was = [0.0; 2];
        if self.kick.t < (0.45 * sr) as u32 {
            let t = self.kick.t as f32 / sr;
            // (falls from a knock to its note; the note over 50 Hz, with its octave, so that a TV's
            // small speakers have something of it)
            let f = 52.0 + 130.0 * (-t / 0.016).exp();
            self.kick.ph = (self.kick.ph + f / sr).fract();
            let w = 2.0 * PI * self.kick.ph;
            let body = (w.sin() + 0.22 * (2.0 * w).sin()) * (-t / 0.13).exp();
            let knock = self.noise.white() * (-t / 0.0022).exp() * 0.35;
            // (to nought by its end, not cut there)
            self.was[0] = (1.5 * (body + knock)).tanh() * 0.72 * self.kick.vel * (t / 0.0006).min(1.0) * ((0.45 - t) / 0.03).clamp(0.0, 1.0);
            y += self.was[0];
            self.kick.t += 1;
        }
        if self.snare.t < (0.35 * sr) as u32 {
            let t = self.snare.t as f32 / sr;
            self.snare.ph = (self.snare.ph + (182.0 + 60.0 * (-t / 0.01).exp()) / sr).fract();
            self.snare.ph2 = (self.snare.ph2 + 331.0 / sr).fract();
            let skin = ((2.0 * PI * self.snare.ph).sin() + 0.5 * (2.0 * PI * self.snare.ph2).sin()) * (-t / 0.045).exp();
            let n = self.noise.white();
            self.lo += (n - self.lo) * (2.0 * PI * 6_500.0 / sr).min(0.9);
            self.hi += (self.lo - self.hi) * (2.0 * PI * 900.0 / sr).min(0.9);
            // (the room behind it, shut early: the sound of those years)
            let tail = if t < 0.11 { 0.35 + 0.65 * (-t / 0.05).exp() } else { 0.42 * (-(t - 0.11) / 0.014).exp() };
            self.was[1] = (0.42 * skin + 0.62 * (self.lo - self.hi) * tail) * 0.85 * self.snare.vel * (t / 0.0004).min(1.0);
            y += self.was[1];
            self.snare.t += 1;
        }
        if self.hat.t < (self.hat_len * 7.0 * sr) as u32 {
            let t = self.hat.t as f32 / sr;
            y += self.noise.bright() * (-t / self.hat_len).exp() * 0.5 * self.hat.vel;
            self.hat.t += 1;
        }
        if self.crash.t < (2.2 * sr) as u32 {
            let t = self.crash.t as f32 / sr;
            y += self.noise.bright() * (0.55 * (-t / 0.5).exp() + 0.45 * (-t / 0.06).exp()) * 0.42 * self.crash.vel;
            self.crash.t += 1;
        }
        self.last = y;
        y
    }
}

pub struct Drummer {
    sr: f64,
    kit: Kit,
    mood: Mood,
    gain: f32,
    gain_to: f32,
    /// A sound leaving now is heard with a note that arrives this many frames later.
    trip: f64,
    /// What the output adds after the box (a TV's own delay), frames.
    after: f64,
    notes: [f64; KEPT],
    n: usize,
    /// Frames to a beat, and the frame of beat nought.
    period: f64,
    anchor: f64,
    /// The next sixteenth to play, from `anchor`.
    step: i64,
    /// The sixteenth he comes in on.
    enters: i64,
    last_note: f64,
    /// Where in the bar (beats from anchor) the last note that fitted was.
    last_fit: f64,
    /// The longest the player lets a note ring, in beats (slowly forgotten).
    longest: f64,
    /// How far beside his beat the player's notes fall, lately.
    slip: f64,
    held_from: f64,
    /// The notes that fell on his grid: when, on which beat, and where he had that beat (the newest last).
    fits: [(f64, f64, f64); FITS],
    nf: usize,
    /// The beat their tempo last said that it moves.
    moved: f64,
    /// How much the player swings: notes on the last third of a beat against those on its half, -1 to 1.
    sway: f32,
    swings: bool,
    /// The bar was turned round once already, and for how many bars it has seemed wrong.
    turned: bool,
    seems: u32,
    /// The player asked for half or double time (a count of the asks), not yet done.
    asks: u32,
    flip: bool,
    /// His own last strikes, to know them again when a microphone hears them.
    struck: [f64; 8],
    ns: usize,
    /// Soft notes heard one after the other: three are a soft player, not a hand.
    softs: u32,
    soft_at: f64,
    usual: bool,
    falls: [f32; 8],
    kicks: u32,
    /// The player's strength, now and as usual (dB).
    now_db: f32,
    usual_db: f32,
    changed: bool,
    #[cfg(test)]
    pub log: Vec<(char, f64)>,
}

impl Drummer {
    pub fn new(sr: f32) -> Self {
        Drummer {
            sr: sr as f64, kit: Kit::new(sr), mood: Mood::Off, gain: 0.0, gain_to: 0.3, trip: 0.0, after: 0.0, notes: [0.0; KEPT], n: 0, period: 0.0, anchor: 0.0, step: 0, enters: 0,
            last_note: -1e18, last_fit: 0.0, longest: 1.0, slip: 0.0, held_from: 0.0, fits: [(0.0, 0.0, 0.0); FITS], nf: 0, moved: -1e9, sway: 0.0, swings: false, turned: false, seems: 0, asks: 0, flip: false, struck: [-1e18; 8], ns: 0, softs: 0, soft_at: -1e18, usual: false, falls: [0.0; 8], kicks: 0b0011_0001, now_db: -20.0, usual_db: -20.0, changed: true,
            #[cfg(test)]
            log: Vec::new(),
        }
    }

    pub fn configure(&mut self, on: bool, gain: f32, asks: u32, after_ms: f32) {
        self.gain_to = gain;
        self.after = after_ms as f64 / 1000.0 * self.sr;
        if asks != self.asks {
            self.asks = asks;
            self.half_or_double();
        }
        if on == (self.mood != Mood::Off) {
            return;
        }
        self.n = 0;
        self.period = 0.0;
        self.kicks = 0b0011_0001;
        self.falls = [0.0; 8];
        self.usual = false;
        self.flip = false;
        if on {
            // (what may still ring from the last time goes, softly)
            self.kit.quiet();
        }
        self.to(if on { Mood::Waiting } else { Mood::Off });
    }

    /// Four even notes can be a slow tune's beat or a fast one's halves: the player says which.
    /// Playing, it turns at the next bar line.
    fn half_or_double(&mut self) {
        if self.period <= 0.0 || self.mood == Mood::Off {
            return;
        }
        if self.mood == Mood::Playing {
            self.flip = !self.flip;
        } else {
            self.period = self.other_time();
            self.changed = true;
        }
    }

    fn other_time(&self) -> f64 {
        // (whichever of the two is a tempo to play in; a slow one doubles, the others halve)
        if self.period < 0.62 * self.sr { self.period * 2.0 } else { self.period / 2.0 }
    }

    /// The beat starts to count anew at `self.anchor`: nothing that fitted before fits now.
    fn forget_fits(&mut self) {
        self.nf = 0;
        self.moved = -1e9;
        self.slip = 0.0;
    }

    /// Over the last `span` beats of the notes that fell on the grid: the player's own tempo (frames
    /// to a beat), and how fast they leave his beat (frames a beat). Who plays along with him, however
    /// early or late, never leaves it.
    fn theirs(&self, span: f64) -> Option<(f64, f64)> {
        let f = &self.fits[..self.nf];
        let last = f.last()?;
        let from = f.iter().position(|(_, g, _)| last.1 - g <= span + 0.01)?;
        let f = &f[from..];
        if f.len() < 4 || last.1 - f[0].1 < 3.9 {
            return None;
        }
        let n = f.len() as f64;
        let mg = f.iter().map(|(_, g, _)| g - last.1).sum::<f64>() / n;
        let (mut a, mut b, mut c) = (0.0, 0.0, 0.0);
        for (t, g, w) in f {
            let x = g - last.1 - mg;
            a += (t - last.0) * x;
            b += x * x;
            c += (t - w) * x;
        }
        if b > 0.0 { Some((a / b, c / b)) } else { None }
    }

    fn fits_at(&mut self, t: f64, g: f64) {
        let was = self.anchor + g * self.period;
        if self.nf == FITS {
            self.fits.copy_within(1.., 0);
            self.nf -= 1;
        }
        self.fits[self.nf] = (t, g, was);
        self.nf += 1;
    }

    /// A touch, or his own drum heard by a microphone: not a note to go by.
    fn is_none(&mut self, t: f64, db: f32) -> bool {
        // (struck at `frame`, a drum is heard with a note that arrives `trip` later: this one)
        if self.usual && self.mood != Mood::Waiting && db < self.usual_db - 10.0 && self.struck.iter().any(|s| (t - s).abs() < 0.025 * self.sr) {
            self.usual_db += (db - self.usual_db) * 0.002;
            return true;
        }
        if matches!(self.mood, Mood::Playing) {
            return false;
        }
        let soft = db < if self.usual { (self.usual_db - TOUCH).max(FLOOR) } else { FLOOR };
        if !soft {
            self.softs = 0;
            return false;
        }
        if db < FLOOR {
            return true;
        }
        self.softs = if t - self.soft_at < LOST * self.sr { self.softs + 1 } else { 1 };
        self.soft_at = t;
        if self.softs >= 3 {
            self.softs = 0;
            self.usual = false;
            return false;
        }
        true
    }

    fn to(&mut self, m: Mood) {
        self.mood = m;
        self.changed = true;
    }

    pub fn view(&self) -> DrumView {
        DrumView {
            mood: self.mood as u32,
            heard: if self.mood == Mood::Hearing { self.n.min(4) as u32 } else if self.period > 0.0 { 4 } else { 0 },
            period: self.period,
            anchor: self.anchor,
            kicks: self.kicks,
            enters: self.enters.div_euclid(BAR),
        }
    }

    /// Writes what changed for the panel (once a block).
    pub fn tell(&mut self, cell: &DrumCell) {
        if self.changed {
            self.changed = false;
            cell.write(&self.view());
        }
    }

    /// The even beat in the notes kept, if there is one: (frames to a beat, the frame it starts on).
    fn beat_in(&self, from: usize) -> Option<(f64, f64)> {
        let t = &self.notes[from..self.n];
        if t.len() < 4 {
            return None;
        }
        let mut least = f64::MAX;
        for w in t.windows(2) {
            least = least.min(w[1] - w[0]);
        }
        for part in [1.0, 2.0] {
            let mut p = least / part;
            // (the shortest gap as the unit; what it gives is made finer by all the gaps together)
            let mut even = true;
            for _ in 0..2 {
                let (mut sum, mut units) = (0.0, 0.0);
                even = true;
                for w in t.windows(2) {
                    let d = w[1] - w[0];
                    let m = (d / p).round();
                    if m < 1.0 || m > 8.0 || (d / p - m).abs() > 0.17 * m.sqrt() {
                        even = false;
                        break;
                    }
                    sum += d;
                    units += m;
                }
                if !even {
                    break;
                }
                p = sum / units;
            }
            // (four notes of one length are enough, mixed ones want a fifth)
            let mixed = t.windows(2).any(|w| ((w[1] - w[0]) / p).round() != 1.0);
            if !even || (mixed && t.len() < 5) {
                continue;
            }
            if mixed {
                if let Some(b) = Self::shuffle(t, p) {
                    if b.0 >= BEAT_MIN * self.sr && b.0 <= BEAT_MAX * self.sr {
                        return Some(b);
                    }
                }
            }
            let mut beat = p;
            while beat < BEAT_MIN * self.sr {
                beat *= 2.0;
            }
            while beat > BEAT_MAX * self.sr {
                beat /= 2.0;
            }
            return Some((beat, t[0]));
        }
        None
    }

    /// Long and short by turns, two to one: the beat is the two together. (beat, a note on it)
    fn shuffle(t: &[f64], p: f64) -> Option<(f64, f64)> {
        let (mut n, mut at) = ([0u32; 3], 0i64);
        let (mut first, mut last) = ([(0.0, 0i64); 3], [(0.0, 0i64); 3]);
        for (i, x) in t.iter().enumerate() {
            if i > 0 {
                at += ((x - t[i - 1]) / p).round() as i64;
            }
            let k = at.rem_euclid(3) as usize;
            n[k] += 1;
            if n[k] == 1 {
                first[k] = (*x, at);
            }
            last[k] = (*x, at);
        }
        // (on the beat and on its last third, the middle one empty; begun on either of them)
        for (on, swung, none) in [(0, 2, 1), (1, 0, 2)] {
            if n[none] == 0 && n[on] >= 2 && n[swung] >= 2 {
                // (from the notes on the beat: nobody swings exactly two to one)
                let beats = (last[on].1 - first[on].1) as f64 / 3.0;
                return Some(((last[on].0 - first[on].0) / beats, first[on].0));
            }
        }
        None
    }

    fn keep(&mut self, t: f64) {
        if self.n == KEPT {
            self.notes.copy_within(1.., 0);
            self.n -= 1;
        }
        self.notes[self.n] = t;
        self.n += 1;
    }

    /// A note of the player's: where it started (engine frame) and how loud.
    pub fn note(&mut self, at: u64, db: f32) {
        if self.mood == Mood::Off {
            return;
        }
        let t = at as f64 - self.trip;
        if self.is_none(t, db) {
            return;
        }
        let gap = t - self.last_note;
        self.last_note = t;
        self.now_db += (db - self.now_db) * 0.35;
        if !self.usual {
            self.usual_db = db;
            self.now_db = db;
            self.usual = true;
        }
        self.usual_db += (db - self.usual_db) * 0.04;
        match self.mood {
            Mood::Off => {}
            Mood::Waiting | Mood::Hearing => {
                if gap > LOST * self.sr {
                    self.n = 0;
                }
                self.keep(t);
                self.to(Mood::Hearing);
                for from in 0..self.n.saturating_sub(3) {
                    if let Some((beat, first)) = self.beat_in(from) {
                        self.come_in(beat, first, t);
                        break;
                    }
                }
            }
            Mood::Ready => {
                // (the tempo is still in his foot: this note is the one)
                self.n = 0;
                self.keep(t);
                self.again(t);
            }
            Mood::Holding => {
                // (the hi-hat still counts: a note anywhere on its grid is in the same bar, swung and
                // pushed ones too. Only one beside all of it is a new "one")
                let x = (t - self.anchor) / self.period;
                let d = [4.0, 3.0].iter().map(|n| (x - (x * n).round() / n).abs()).fold(1.0, f64::min);
                if d < 0.07 {
                    self.to(Mood::Playing);
                    self.follow(t);
                } else {
                    self.n = 0;
                    self.keep(t);
                    self.again(t);
                }
            }
            Mood::Playing => {
                self.keep(t);
                self.follow(t);
            }
        }
    }

    fn come_in(&mut self, beat: f64, first: f64, t: f64) {
        self.period = beat;
        self.anchor = first;
        let x = (t - first) / beat * 4.0;
        // (the count-in from the next beat, in on the next bar)
        self.step = ((x + 0.5) / 4.0).ceil() as i64 * 4;
        self.enters = ((x + 0.5) / BAR as f64).ceil() as i64 * BAR;
        self.last_fit = x / 4.0;
        self.longest = 1.0;
        self.forget_fits();
        self.falls = [0.0; 8];
        self.turned = false;
        self.seems = 0;
        self.flip = false;
        let (mut swung, mut straight) = (0, 0);
        for k in 0..self.n {
            let x = (self.notes[k] - first) / beat;
            let g = (x * 2.0).round();
            if g < 0.0 {
                continue;
            }
            self.falls[(g as i64).rem_euclid(8) as usize] += 1.0;
            let part = x - x.floor();
            if (part - 2.0 / 3.0).abs() < 0.08 {
                swung += 1;
            } else {
                if (part - 0.5).abs() < 0.08 {
                    straight += 1;
                }
                self.fits_at(self.notes[k], g / 2.0);
            }
        }
        self.swings = swung > straight;
        self.sway = if self.swings { 0.8 } else if straight > 0 { -0.8 } else { 0.0 };
        self.choose_kicks();
        self.to(Mood::Playing);
    }

    fn again(&mut self, t: f64) {
        self.anchor = t;
        self.step = 0;
        self.enters = 0;
        self.last_fit = 0.0;
        self.forget_fits();
        self.turned = false;
        self.seems = 0;
        self.fits_at(t, 0.0);
        self.to(Mood::Playing);
    }

    /// The tempo and the beat, a little nearer to where the player's note fell, and only when it is
    /// the player who moves: whoever plays along with him is where he is, a little early or late.
    fn follow(&mut self, t: f64) {
        let x = (t - self.anchor) / self.period;
        let g = (x * 2.0).round() / 2.0;
        let d = x - g;
        let third = (x * 3.0).round() / 3.0;
        // (a triplet or a swung note: it moves nothing, but says how the player swings)
        let swung = (third - third.round()).abs() > 0.1 && (x - third).abs() < d.abs();
        let since = x - self.last_fit;
        if since > 0.25 {
            self.longest = (self.longest * 0.9).max(since.min(8.0));
        }
        if swung && third - third.floor() > 0.5 {
            self.sway += (1.0 - self.sway) * 0.3;
        } else if swung {
            // (the middle one of three is a triplet: nobody who swings plays it)
            self.sway = self.sway * 0.5 - 0.3;
        } else if g != g.round() && d.abs() < 0.07 {
            self.sway += (-1.0 - self.sway) * 0.3;
        }
        // (note after note beside his beat, and even among themselves: the player went elsewhere)
        self.slip = self.slip * 0.7 + d.abs();
        if self.slip > 0.2 {
            if let Some((beat, _)) = self.beat_in(self.n.saturating_sub(5)) {
                let r = beat / self.period;
                // (thirds are quicker than the beat: even notes slower than it are a tempo of their own)
                let quick = self.n > 1 && self.notes[self.n - 1] - self.notes[self.n - 2] < 0.9 * self.period;
                // (the same tempo in halves or doubles, or in thirds: a shuffle, triplets)
                let same = [0.5, 1.0, 2.0].iter().any(|m| (r / m - 1.0).abs() < 0.12) || quick && [1.0 / 3.0, 2.0 / 3.0, 4.0 / 3.0, 1.5, 3.0].iter().any(|m| (r / m - 1.0).abs() < 0.035);
                if !same {
                    // (the same bar goes on, this note on the nearest beat of the new tempo)
                    let k = x.round();
                    self.period = beat;
                    self.anchor = t - k * beat;
                    self.step = self.step.max((k * 4.0) as i64 + 1);
                    self.last_fit = k;
                    self.forget_fits();
                    self.fits_at(t, k);
                    self.changed = true;
                    return;
                }
            }
        }
        if swung {
            self.last_fit = third;
            self.falls[((third.floor() * 2.0) as i64 + if third - third.floor() > 0.5 { 1 } else { 0 }).rem_euclid(8) as usize] += 1.0;
            return;
        }
        if d.abs() > 0.17 {
            // (a syncope or a slip: he stays where he is)
            return;
        }
        let before = if self.nf > 0 { self.fits[self.nf - 1].1 } else { g - 1.0 };
        self.fits_at(t, g);
        let was = self.anchor + g * self.period;
        let off = t - was;
        let theirs = self.theirs(7.0);
        let lately = self.theirs(4.0);
        // (it moves when their own notes say another tempo than his and leave his beat by it)
        let p = self.period;
        // (the first bars with him they only find each other: it takes more then)
        let most = if g - self.enters as f64 / 4.0 < 10.0 { 1.5 * GOES } else { GOES };
        let goes = |x: Option<(f64, f64)>| x.map_or(false, |(b, d)| (b / p - 1.0).abs() > most && d.abs() > most * p && d * (b - p) > 0.0);
        let moves = goes(theirs) || (goes(lately) && off.abs() > 0.6 * ON_IT * self.sr);
        // (and for some beats after: a tempo on the move seldom stops at once)
        if moves {
            self.moved = g;
        }
        let moves = moves || (g - self.moved).abs() < STAYS;
        let room = if moves { MOVING } else { ON_IT } * self.sr;
        let past = off.signum() * (off.abs() - room).max(0.0);
        // (and the last of it slowly: a beat is never left beside theirs, nor chased)
        let to = was + 0.6 * past + 0.05 * (g - before).clamp(0.25, 1.0) * (off - past);
        if moves {
            let k = 1.0 + (0.32 * past / self.period / since.max(0.5)).clamp(-0.05, 0.05);
            self.period *= k;
        }
        // (on the move, their last four beats: the longer look is always behind)
        if let Some((b, _)) = if moves { lately } else { theirs } {
            self.period += (b - self.period) * (if moves { 0.08 } else if past != 0.0 { 0.12 } else { 0.08 } * (g - before).clamp(0.25, 2.0));
        }
        self.period = self.period.clamp(FOLLOW_MIN * self.sr, FOLLOW_MAX * self.sr);
        self.anchor = to - g * self.period;
        self.last_fit = g;
        self.falls[((g * 2.0) as i64).rem_euclid(8) as usize] += 1.0;
        self.changed = true;
    }

    /// The kick where the player's notes fall, the backbeat left to the snare.
    fn choose_kicks(&mut self) {
        let most = self.falls.iter().cloned().fold(0.0, f32::max);
        let mut m = 1u32;
        if most > 0.5 {
            for (i, f) in self.falls.iter().enumerate() {
                if i != 2 && i != 6 && *f > 0.5 * most {
                    m |= 1 << i;
                }
            }
        }
        // (straight eighths, or nothing but the one: a drummer's own)
        if m.count_ones() > 4 || m == 1 {
            m = 0b0011_0001;
        }
        if m != self.kicks {
            self.kicks = m;
            self.changed = true;
        }
        for f in self.falls.iter_mut() {
            *f *= 0.6;
        }
    }

    fn strike(&mut self, what: char, vel: f32, at: f64) {
        // (as hard as the player plays, within reason)
        let v = vel * 10f32.powf(((self.now_db - self.usual_db) * 0.5).clamp(-4.0, 3.0) / 20.0);
        match what {
            'k' => self.kit.kick(v),
            's' | 'f' => self.kit.snare(v),
            'h' => {
                self.kit.hat_len = 0.02;
                self.kit.hat.hit(v)
            }
            'o' => {
                self.kit.hat_len = 0.09;
                self.kit.hat.hit(v)
            }
            _ => self.kit.crash.hit(v),
        }
        self.struck[self.ns % 8] = at;
        self.ns = (self.ns + 1) % 8;
        #[cfg(test)]
        self.log.push((what, at));
    }

    fn play(&mut self, k: i64, at: f64) {
        let s = k.rem_euclid(BAR);
        let slot = (s / 2) as u32;
        if self.mood == Mood::Holding {
            if s % 4 == 0 {
                let gone = ((at - self.held_from) / (4.0 * self.period)).clamp(0.0, 1.0) as f32;
                self.strike('h', 0.7 * (1.0 - 0.75 * gone), at);
            }
            return;
        }
        if k < self.enters {
            // (the count-in: the hi-hat on the beats)
            if s % 4 == 0 {
                self.strike('h', 0.8, at);
            }
            return;
        }
        let bar = (k - self.enters).div_euclid(BAR);
        if s == 0 && k > self.enters {
            // (the player's weight on the third beat and nothing on the first, two bars running: a
            // pick-up was taken for the one. The bar turns round, once)
            self.seems = if !self.turned && self.falls[4] > 0.9 && self.falls[4] > 2.5 * self.falls[0] { self.seems + 1 } else { 0 };
            if self.seems >= 2 {
                self.turned = true;
                self.falls.rotate_left(4);
                self.anchor -= 2.0 * self.period;
                self.step += BAR / 2;
                self.last_fit += 2.0;
                for f in self.fits[..self.nf].iter_mut() {
                    f.1 += 2.0;
                }
                self.changed = true;
                self.choose_kicks();
                return self.play(k + BAR / 2, at);
            }
            self.choose_kicks();
            self.swings = if self.swings { self.sway > -0.2 } else { self.sway > 0.4 };
            if self.flip {
                self.flip = false;
                self.period = self.other_time();
                self.anchor = at;
                self.step = 1;
                self.enters = 0;
                self.last_fit = 0.0;
                self.forget_fits();
                self.falls = [0.0; 8];
                self.changed = true;
                return self.play(0, at);
            }
        }
        if s == 0 && bar % 8 == 0 {
            self.strike('c', if bar == 0 { 0.7 } else { 0.9 }, at);
        }
        // (the end of every eighth bar: round the snare and into the next)
        let fill = bar % 8 == 7 && s >= 12;
        if fill {
            self.strike('f', 0.5 + 0.15 * (s - 12) as f32, at);
            if s == 12 {
                self.strike('k', 0.8, at);
            }
            return;
        }
        if s % 2 != 0 {
            return;
        }
        if self.kicks >> slot & 1 == 1 {
            self.strike('k', if slot == 0 { 1.0 } else { 0.88 }, at);
        }
        if slot == 2 || slot == 6 {
            self.strike('s', 0.95, at);
        }
        if slot == 7 && bar % 4 == 3 {
            self.strike('o', 0.6, at);
        } else {
            self.strike('h', if slot % 2 == 0 { 0.62 } else { 0.4 }, at);
        }
    }

    /// One sample of him. `silent`: nothing rings on the player's strings.
    #[inline]
    pub fn tick(&mut self, frame: u64) -> f32 {
        if self.mood == Mood::Off && self.gain < 1e-4 {
            return 0.0;
        }
        if matches!(self.mood, Mood::Playing | Mood::Holding) {
            // (swung, the second half of a beat comes on its last third)
            let late = if !self.swings { 0.0 } else { [0.0, 1.0 / 12.0, 1.0 / 6.0, 1.0 / 12.0][self.step.rem_euclid(4) as usize] };
            let due = self.anchor + (self.step as f64 / 4.0 + late) * self.period;
            if frame as f64 >= due {
                let k = self.step;
                self.step += 1;
                // (more than a sixteenth late: the tempo jumped over it)
                if frame as f64 - due < self.period / 4.0 {
                    self.play(k, frame as f64);
                }
            }
        }
        let to = if self.mood == Mood::Off { 0.0 } else { self.gain_to };
        self.gain += (to - self.gain) * 0.001;
        self.kit.tick() * self.gain
    }

    /// Once a block: whether the player still plays. `rings`: the strings are not silent; `trip`: the
    /// round trip as the card tells it now (frames).
    pub fn listen(&mut self, frame: u64, rings: bool, trip: u32) {
        self.trip = trip as f64 + self.after;
        let quiet = frame as f64 - self.trip - self.last_note;
        match self.mood {
            Mood::Hearing if quiet > LOST * self.sr => {
                self.n = 0;
                self.to(Mood::Waiting);
            }
            Mood::Playing => {
                // (as long as the player's own long notes, and half a beat; sooner when the strings are stopped)
                let patience = if rings { (self.longest * 1.25 + 1.0).max(2.5) } else { (self.longest + 0.6).max(1.6) };
                if quiet > patience * self.period && self.step >= self.enters {
                    self.held_from = frame as f64;
                    self.n = 0;
                    self.to(Mood::Holding);
                }
            }
            Mood::Holding if frame as f64 - self.held_from > 4.0 * self.period => self.to(Mood::Ready),
            Mood::Ready if quiet > REMEMBERS * self.sr => {
                self.usual = false;
                self.period = 0.0;
                self.n = 0;
                self.to(Mood::Waiting);
            }
            Mood::Off if self.gain < 1e-4 => self.kit.quiet(),
            _ => {}
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const SR: f32 = 48_000.0;

    /// Plays notes at these seconds and lets him run to `end`.
    fn run(notes: &[f64], end: f64) -> Drummer {
        let mut d = Drummer::new(SR);
        d.configure(true, 0.3, 0, 0.0);
        let mut i = 0;
        for f in 0..(end * SR as f64) as u64 {
            // (told 6 ms after it, as the engine's ear does)
            while i < notes.len() && f as f64 >= (notes[i] + 0.006) * SR as f64 {
                d.note((notes[i] * SR as f64) as u64, -18.0);
                i += 1;
            }
            let y = d.tick(f);
            assert!(y.is_finite() && y.abs() < 1.0, "{y}");
            if f % 96 == 0 {
                let rings = notes[..i].last().map_or(false, |l| f as f64 / SR as f64 - l < 1.5);
                d.listen(f, rings, 0);
            }
        }
        d
    }
    fn times(d: &Drummer, c: char) -> Vec<f64> {
        d.log.iter().filter(|(k, _)| *k == c).map(|(_, t)| t / SR as f64).collect()
    }
    fn near(a: f64, b: f64, by: f64) {
        assert!((a - b).abs() < by, "{a} is not {b}");
    }
    /// A hand's unevenness, ± `ms`.
    fn hand(i: usize, ms: f64) -> f64 {
        (((i * 7919 + 13) % 101) as f64 / 50.0 - 1.0) * ms / 1000.0
    }

    #[test]
    fn four_quarters_and_he_is_in_on_the_fifth() {
        let n: Vec<f64> = (0..16).map(|i| 1.0 + 0.6 * i as f64).collect();
        let d = run(&n, 10.0);
        assert_eq!(d.mood, Mood::Playing);
        near(d.period / SR as f64, 0.6, 0.002);
        let k = times(&d, 'k');
        near(k[0], 1.0 + 4.0 * 0.6, 0.004);
        near(times(&d, 's')[0], 1.0 + 5.0 * 0.6, 0.004);
        assert!(times(&d, 'h')[0] > 1.0 + 3.0 * 0.6);
    }

    #[test]
    fn eighths_are_eighths() {
        // (the demo bass: eighths at 100)
        let n: Vec<f64> = (0..40).map(|i| 0.5 + 0.3 * i as f64).collect();
        let d = run(&n, 12.0);
        near(d.period / SR as f64, 0.6, 0.002);
        // (in on the next bar, the ninth eighth; the beats before it on the hat)
        near(times(&d, 'k')[0], 0.5 + 8.0 * 0.3, 0.004);
        near(times(&d, 'h')[0], 0.5 + 4.0 * 0.3, 0.004);
    }

    #[test]
    fn an_uneven_hand_still_has_a_tempo() {
        let n: Vec<f64> = (0..48).map(|i| 1.0 + 0.55 * i as f64 + hand(i, 22.0)).collect();
        let d = run(&n, 26.0);
        near(d.period / SR as f64, 0.55, 0.012);
        for s in times(&d, 's').iter().skip(2) {
            let x = (s - 1.0) / 0.55;
            near(x, x.round(), 0.07);
        }
    }

    /// 90 notes, down to `low` BPM over 40 beats and up to `to`: every backbeat within `by` of a note.
    fn moving(from: f64, low: f64, to: f64, by: f64) {
        let mut t = 1.0;
        let mut n = vec![];
        for i in 0..90 {
            n.push(t + hand(i, 8.0));
            let bpm = if i < 40 { from + (low - from) * i as f64 / 40.0 } else { low + (to - low) * ((i - 40) as f64 / 40.0).min(1.0) };
            t += 60.0 / bpm;
        }
        let d = run(&n, n[n.len() - 1] + 0.2);
        near(60.0 * SR as f64 / d.period, to, 2.5);
        let mut off: Vec<f64> = times(&d, 's').iter().map(|s| n.iter().map(|x| (x - s).abs()).fold(9.0, f64::min)).collect();
        off.sort_by(|a, b| a.partial_cmp(b).unwrap());
        // (half of his backbeats much nearer than the worst one)
        println!("{from} {low} {to}: {:.3} in the middle, {:.3} at worst", off[off.len() / 2], off[off.len() - 1]);
        assert!(off[off.len() - 1] < by && off[off.len() / 2] < 0.6 * by, "{off:?}");
    }

    #[test]
    fn he_follows_a_tempo_that_moves() {
        // (as a player drifts; and as nobody does, but he must come out of it at the right tempo)
        moving(104.0, 96.0, 108.0, 0.055);
        moving(110.0, 84.0, 120.0, 0.080);
    }

    #[test]
    fn he_stops_with_the_player_and_is_in_on_the_next_note() {
        let mut n: Vec<f64> = (0..24).map(|i| 1.0 + 0.5 * i as f64).collect();
        let stop = *n.last().unwrap();
        // four seconds of nothing, then a note off every grid
        n.extend((0..8).map(|i| stop + 6.37 + 0.5 * i as f64));
        let d = run(&n, stop + 6.37 + 3.9);
        let all: Vec<f64> = d.log.iter().map(|(_, t)| t / SR as f64).collect();
        // (kick and snare silent within three beats, all of him within seven)
        assert!(!d.log.iter().any(|(c, t)| *c != 'h' && (stop + 1.6..stop + 6.3).contains(&(t / SR as f64))));
        assert!(!all.iter().any(|t| (stop + 3.9..stop + 6.3).contains(t)), "{all:?}");
        let k = times(&d, 'k').into_iter().find(|t| *t > stop + 4.0).unwrap();
        near(k, stop + 6.37, 0.012);
        assert_eq!(d.mood, Mood::Playing);
    }

    #[test]
    fn long_notes_are_not_a_stop() {
        let mut n: Vec<f64> = (0..8).map(|i| 1.0 + 0.5 * i as f64).collect();
        // (halves, then whole notes, ringing)
        n.extend([5.0, 6.0, 7.0, 8.0, 9.0, 11.0, 13.0, 15.0, 17.0]);
        let d = run(&n, 18.0);
        assert_eq!(d.mood, Mood::Playing);
        let s = times(&d, 's');
        for w in s.windows(2) {
            assert!(w[1] - w[0] < 1.1, "a gap at {}", w[0]);
        }
    }

    #[test]
    fn the_kick_goes_with_the_player() {
        // one, the and of two, three: every bar
        let mut n: Vec<f64> = (0..4).map(|i| 1.0 + 0.5 * i as f64).collect();
        for b in 0..10 {
            for s in [0.0, 1.5, 2.0] {
                n.push(3.0 + 2.0 * b as f64 + 0.5 * s);
            }
        }
        let d = run(&n, 22.0);
        assert_eq!(d.kicks, 0b0001_1001, "{:#b}", d.kicks);
    }

    #[test]
    fn noodling_is_no_tempo() {
        let n = [1.0, 1.31, 1.9, 2.07, 2.9, 3.33, 3.5, 4.6, 5.02, 5.13, 6.0, 6.77];
        let d = run(&n, 7.0);
        assert!(times(&d, 'k').is_empty(), "{:?}", times(&d, 'k'));
    }

    #[test]
    fn a_new_tempo_is_found_again() {
        // (not half as slow again: that is the same tempo in dotted notes)
        let mut n: Vec<f64> = (0..16).map(|i| 1.0 + 0.5 * i as f64).collect();
        let from = *n.last().unwrap();
        n.extend((1..24).map(|i| from + 0.64 * i as f64));
        let d = run(&n, from + 17.0);
        near(d.period / SR as f64, 0.64, 0.02);
    }

    /// Somebody who plays along with him: each note on his next beat (or half of it, `per` 2), `bias`
    /// seconds beside it and as uneven as a hand. Gives the tempo after `beats`, BPM.
    fn along(beats: usize, per: usize, bias: f64, uneven: f64, tv: f64) -> f64 {
        let mut d = Drummer::new(SR);
        d.configure(true, 0.3, 0, 0.0);
        let sr = SR as f64;
        let mut next = 1.0 * sr;
        let mut i = 0;
        let mut f = 0u64;
        while i < beats * per + 4 {
            if f as f64 >= next + 0.006 * sr {
                d.note(next as u64, -18.0);
                i += 1;
                next = if d.mood == Mood::Playing && i > 4 {
                    // (what is heard is late by what the TV adds and nobody told him)
                    let p = d.period / per as f64;
                    let k = ((next - (bias + tv) * sr - d.anchor) / p).round() + 1.0;
                    d.anchor + k * p + (bias + tv + hand(i, uneven)) * sr
                } else {
                    next + 0.6 * sr
                };
            }
            d.tick(f);
            if f % 96 == 0 {
                d.listen(f, true, 0);
            }
            f += 1;
        }
        60.0 * sr / d.period
    }

    #[test]
    fn who_plays_along_does_not_move_him() {
        for per in [1, 2] {
            for bias in [-0.025, -0.02, -0.01, 0.0, 0.01, 0.02, 0.025] {
                let b = along(70, per, bias, 0.0, 0.0);
                assert!((b - 100.0).abs() < if bias.abs() > 0.015 { 4.0 } else { 1.5 }, "{per} a beat, {bias}: {b}");
            }
            for (bias, uneven) in [(-0.02, 15.0), (0.0, 15.0), (0.02, 15.0), (-0.015, 20.0), (0.0, 20.0), (0.015, 20.0), (-0.03, 8.0), (0.03, 8.0)] {
                for beats in [40, 70, 140] {
                    let b = along(beats, per, bias, uneven, 0.0);
                    assert!((b - 100.0).abs() < if bias.abs() > 0.029 { 18.0 } else { 8.0 }, "{per} a beat, {bias} uneven: {b}");
                }
            }
        }
    }

    #[test]
    fn a_shuffle_keeps_its_tempo_and_he_swings() {
        for bpm in [80.0, 95.0, 110.0, 130.0] {
            let b = 60.0 / bpm;
            // (from the first note; and after four quarters)
            for lead in [0, 4] {
                let mut n: Vec<f64> = (0..lead).map(|i| 1.0 + b * i as f64).collect();
                for i in 0..24 {
                    let on = 1.0 + b * (lead + i) as f64;
                    n.extend([on + hand(i, 6.0), on + b * 0.66]);
                }
                let d = run(&n, n[n.len() - 1] + 0.05);
                near(60.0 * SR as f64 / d.period, bpm, 1.5);
                assert!(d.swings, "{bpm} from {lead}");
                let h = times(&d, 'h');
                let x = (h[h.len() - 1] - 1.0) / b;
                let part = x - x.floor();
                assert!((part - 0.667).abs() < 0.06 || part < 0.05 || part > 0.95, "{part}");
            }
        }
    }

    #[test]
    fn a_triplet_fill_is_only_a_fill() {
        let mut n = vec![];
        for i in 0..40 {
            let on = 1.0 + 0.6 * i as f64;
            n.push(on);
            if i > 4 && i % 4 == 3 {
                n.extend([on + 0.2, on + 0.4]);
            }
        }
        let d = run(&n, 24.5);
        near(d.period / SR as f64, 0.6, 0.006);
        assert!(!d.swings);
    }

    #[test]
    fn slow_and_fast_quarters_are_quarters_and_can_be_turned() {
        for bpm in [58.0, 66.0, 100.0, 155.0] {
            let n: Vec<f64> = (0..14).map(|i| 1.0 + 60.0 / bpm * i as f64).collect();
            let mut d = run(&n, n[13] + 0.05);
            near(60.0 * SR as f64 / d.period, bpm, 1.0);
            d.configure(true, 0.3, 1, 0.0);
            let from = (n[13] + 0.05) * SR as f64;
            let (mut f, mut i) = (from as u64, 14);
            while (f as f64) < from + 6.0 * 60.0 / bpm * SR as f64 {
                if f as f64 >= (1.006 + 60.0 / bpm * i as f64) * SR as f64 {
                    d.note(((1.0 + 60.0 / bpm * i as f64) * SR as f64) as u64, -18.0);
                    i += 1;
                }
                d.tick(f);
                if f % 96 == 0 { d.listen(f, true, 0); }
                f += 1;
            }
            let want = if bpm > 97.0 { bpm / 2.0 } else { bpm * 2.0 };
            near(60.0 * SR as f64 / d.period, want, 2.0);
        }
    }

    #[test]
    fn a_hand_on_the_strings_is_no_note() {
        let n: Vec<f64> = (0..16).map(|i| 1.0 + 0.5 * i as f64).collect();
        let mut d = run(&n, 15.0);
        assert_eq!(d.mood, Mood::Ready);
        let from = d.log.len();
        d.note(15 * 48_000, -36.0);
        for f in 15 * 48_000..16 * 48_000u64 {
            d.tick(f);
        }
        assert_eq!((d.mood, d.log.len()), (Mood::Ready, from));
        d.note(16 * 48_000, -20.0);
        assert_eq!(d.mood, Mood::Playing);
    }

    #[test]
    fn his_own_drums_do_not_keep_him_going() {
        // a microphone hears each of his strikes, 14 dB under the player
        let mut d = Drummer::new(SR);
        d.configure(true, 0.3, 0, 0.0);
        let mut echo: Vec<u64> = vec![];
        let (mut i, mut seen) = (0, 0);
        for f in 0..20 * 48_000u64 {
            if i < 16 && f as f64 >= (1.006 + 0.5 * i as f64) * SR as f64 {
                d.note(((1.0 + 0.5 * i as f64) * SR as f64) as u64, -18.0);
                i += 1;
            }
            d.tick(f);
            while seen < d.log.len() {
                echo.push(d.log[seen].1 as u64);
                seen += 1;
            }
            while echo.first().map_or(false, |e| f >= e + 480 + 400) {
                let e = echo.remove(0);
                d.note(e + 480 + 150, -32.0);
            }
            if f % 96 == 0 {
                d.listen(f, true, 480);
            }
        }
        assert_eq!(d.mood, Mood::Ready);
    }

    #[test]
    fn a_pick_up_is_not_the_one_for_long() {
        // two beats of pick-up, then a line that leans on the one and leaves the three alone
        let mut n = vec![1.0, 1.5];
        for b in 0..10 {
            for s in [0.0, 1.0, 1.5, 3.0] {
                n.push(2.0 + 2.0 * b as f64 + 0.5 * s);
            }
        }
        let d = run(&n, 21.0);
        near(d.period / SR as f64, 0.5, 0.01);
        let x = ((d.anchor / SR as f64 - 2.0) / 2.0).abs();
        near(x, x.round(), 0.05);
    }

    #[test]
    fn no_drum_is_cut_off_with_a_step() {
        let mut k = Kit::new(SR);
        // (the noises out: what is left is the drums' bodies, smooth all the way)
        k.kick(1.0);
        let (mut last, mut most) = (0.0f32, 0.0f32);
        for i in 0..60_000 {
            if i == 9_000 || i == 14_000 {
                k.kick(0.9);
            }
            let y = k.tick();
            if (600..9_000).contains(&i) || (9_600..14_000).contains(&i) || i > 14_600 {
                most = most.max((y - last).abs());
            }
            if i == 9_000 || i == 14_000 {
                assert!((y - last).abs() < 0.03, "{}", (y - last).abs());
            }
            last = y;
        }
        assert!(most < 0.05, "{most}");
        k.kick(1.0);
        for _ in 0..3_000 { last = k.tick(); }
        k.quiet();
        assert!((k.tick() - last).abs() < 0.03);
    }

    #[test]
    fn off_is_silence() {
        let mut d = Drummer::new(SR);
        for f in 0..48_000u64 {
            d.note(f, -10.0);
            assert_eq!(d.tick(f), 0.0);
        }
    }
}
