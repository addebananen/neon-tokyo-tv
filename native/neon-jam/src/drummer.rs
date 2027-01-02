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
/// A beat is never faster or slower than this (s): 150 to 68 BPM for the first guess ...
const BEAT_MIN: f64 = 0.40;
const BEAT_MAX: f64 = 0.88;
/// ... and a little beyond once he follows.
const FOLLOW_MIN: f64 = 0.33;
const FOLLOW_MAX: f64 = 1.1;
/// How long he remembers the tempo after the last sound (s).
const REMEMBERS: f64 = 14.0;
/// Two notes further apart than this are not a beat (s).
const LOST: f64 = 2.2;
const KEPT: usize = 8;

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
}

impl Kit {
    fn new(sr: f32) -> Self {
        Kit { sr, kick: Struck::REST, snare: Struck::REST, hat: Struck::REST, hat_len: 0.03, crash: Struck::REST, noise: Noise { seed: 77, last: 0.0, last2: 0.0 }, lo: 0.0, hi: 0.0 }
    }
    fn quiet(&mut self) {
        self.kick = Struck::REST;
        self.snare = Struck::REST;
        self.hat = Struck::REST;
        self.crash = Struck::REST;
    }
    #[inline]
    fn tick(&mut self) -> f32 {
        let sr = self.sr;
        let mut y = 0.0;
        if self.kick.t < (0.45 * sr) as u32 {
            let t = self.kick.t as f32 / sr;
            // (falls from a knock to its note; the note over 50 Hz, with its octave, so that a TV's
            // small speakers have something of it)
            let f = 52.0 + 130.0 * (-t / 0.016).exp();
            self.kick.ph = (self.kick.ph + f / sr).fract();
            let w = 2.0 * PI * self.kick.ph;
            let body = (w.sin() + 0.22 * (2.0 * w).sin()) * (-t / 0.13).exp();
            let knock = self.noise.white() * (-t / 0.0022).exp() * 0.35;
            y += (1.5 * (body + knock)).tanh() * 0.72 * self.kick.vel * (t / 0.0006).min(1.0);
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
            y += (0.42 * skin + 0.62 * (self.lo - self.hi) * tail) * 0.85 * self.snare.vel * (t / 0.0004).min(1.0);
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
            sr: sr as f64, kit: Kit::new(sr), mood: Mood::Off, gain: 0.0, gain_to: 0.3, trip: 0.0, notes: [0.0; KEPT], n: 0, period: 0.0, anchor: 0.0, step: 0, enters: 0,
            last_note: -1e18, last_fit: 0.0, longest: 1.0, slip: 0.0, held_from: 0.0, falls: [0.0; 8], kicks: 0b0011_0001, now_db: -20.0, usual_db: -20.0, changed: true,
            #[cfg(test)]
            log: Vec::new(),
        }
    }

    pub fn configure(&mut self, on: bool, gain: f32) {
        self.gain_to = gain;
        if on == (self.mood != Mood::Off) {
            return;
        }
        self.n = 0;
        self.period = 0.0;
        self.kicks = 0b0011_0001;
        self.falls = [0.0; 8];
        self.to(if on { Mood::Waiting } else { Mood::Off });
        if on {
            self.gain = gain;
        }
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
        let gap = t - self.last_note;
        self.last_note = t;
        self.now_db += (db - self.now_db) * 0.35;
        self.usual_db += (db - self.usual_db) * if gap > 4.0 * self.sr { 1.0 } else { 0.04 };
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
                let x = (t - self.anchor) / self.period;
                let d = x - (x * 2.0).round() / 2.0;
                if d.abs() < 0.12 {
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
        self.slip = 0.0;
        self.falls = [0.0; 8];
        for k in 0..self.n {
            let g = ((self.notes[k] - first) / beat * 2.0).round() as i64;
            if g >= 0 {
                self.falls[g.rem_euclid(8) as usize] += 1.0;
            }
        }
        self.choose_kicks();
        self.to(Mood::Playing);
    }

    fn again(&mut self, t: f64) {
        self.anchor = t;
        self.step = 0;
        self.enters = 0;
        self.last_fit = 0.0;
        self.slip = 0.0;
        self.to(Mood::Playing);
    }

    /// The tempo and the beat, a little nearer to where the player's note fell.
    fn follow(&mut self, t: f64) {
        let x = (t - self.anchor) / self.period;
        let g = (x * 2.0).round() / 2.0;
        let d = x - g;
        let since = x - self.last_fit;
        if since > 0.25 {
            self.longest = (self.longest * 0.9).max(since.min(8.0));
        }
        // (note after note beside his beat, and even among themselves: the player went elsewhere)
        self.slip = self.slip * 0.7 + d.abs();
        if self.slip > 0.2 {
            if let Some((beat, _)) = self.beat_in(self.n.saturating_sub(5)) {
                let same = [0.5, 1.0, 2.0].iter().any(|m| (beat / self.period / m - 1.0).abs() < 0.12);
                if !same {
                    // (the same bar goes on, this note on the nearest beat of the new tempo)
                    let k = x.round();
                    self.period = beat;
                    self.anchor = t - k * beat;
                    self.step = self.step.max((k * 4.0) as i64 + 1);
                    self.last_fit = k;
                    self.slip = 0.0;
                    self.changed = true;
                    return;
                }
            }
        }
        if d.abs() > 0.17 {
            // (a syncope or a slip: he stays where he is)
            return;
        }
        let was = self.anchor + g * self.period;
        let to = was + 0.4 * (t - was);
        let k = 1.0 + (0.24 * d / since.max(0.5)).clamp(-0.05, 0.05);
        self.period = (self.period * k).clamp(FOLLOW_MIN * self.sr, FOLLOW_MAX * self.sr);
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
            'k' => self.kit.kick.hit(v),
            's' | 'f' => self.kit.snare.hit(v),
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
        #[cfg(test)]
        self.log.push((what, at));
        #[cfg(not(test))]
        let _ = at;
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
            self.choose_kicks();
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
            let due = self.anchor + self.step as f64 * self.period / 4.0;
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
        self.trip = trip as f64;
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
        d.configure(true, 0.3);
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

    #[test]
    fn he_follows_a_tempo_that_moves() {
        // 110 down to 84 BPM over 40 beats, then up to 120
        let mut t = 1.0;
        let mut n = vec![];
        for i in 0..90 {
            n.push(t + hand(i, 8.0));
            let bpm = if i < 40 { 110.0 - 26.0 * i as f64 / 40.0 } else { 84.0 + 36.0 * ((i - 40) as f64 / 40.0).min(1.0) };
            t += 60.0 / bpm;
        }
        let end = n[n.len() - 1];
        let d = run(&n, end + 0.2);
        near(60.0 * SR as f64 / d.period, 120.0, 2.0);
        // every backbeat with a note of the player's, never more than 45 ms from it
        for s in times(&d, 's') {
            let best = n.iter().map(|x| (x - s).abs()).fold(9.0, f64::min);
            assert!(best < 0.045, "{best} at {s}");
        }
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

    #[test]
    fn off_is_silence() {
        let mut d = Drummer::new(SR);
        for f in 0..48_000u64 {
            d.note(f, -10.0);
            assert_eq!(d.tick(f), 0.0);
        }
    }
}
