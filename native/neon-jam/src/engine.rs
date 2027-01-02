//! The engine: one block of the instrument in, the speakers' sound out, and everything the panel
//! and the practice app read without a lock: meters, the tuner's signal, where notes start, the
//! click's beat grid.
//!
//! In → input gain → DC block → (tuner feed, note starts, howl guard)
//!    → the pedal board × level × monitor + click → the safety chain → out

use std::sync::atomic::{fence, AtomicU32, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Instant;

use crate::amps::InputClean;
use crate::drummer::{DrumCell, Drummer};
use crate::dsp::{db_to_gain, gain_to_db, Biquad, Kind, Smooth};
use crate::params::{self as p, Params};
use crate::rig::Rig;
use crate::safety::{HowlGuard, HowlMemory, Safety, Speakers};
use crate::tape::{Tape, TapeHead};
use crate::testsrc::TestSource;

// ---- meters: f32 in atomics. "Taken" ones hold the most since the last read.
/// Raw input peak, linear (taken): what the sound card gives, before any gain.
pub const M_IN_PEAK: usize = 0;
/// Output peak, linear (taken).
pub const M_OUT_PEAK: usize = 1;
/// Input loudness, dB (about 300 ms).
pub const M_IN_RMS_DB: usize = 2;
/// Output loudness, dB (about 300 ms).
pub const M_OUT_RMS_DB: usize = 3;
/// The limiter's deepest turn-down, dB as a positive number (taken).
pub const M_LIMIT_DB: usize = 4;
/// The compressor's deepest turn-down, dB as a positive number (taken).
pub const M_COMP_DB: usize = 5;
/// 1 when the gate is letting sound through.
pub const M_GATE: usize = 6;
/// The howl guard's turn-down now, dB as a positive number.
pub const M_DUCK_DB: usize = 7;
/// The busiest block's share of its time (taken): 1.0 would be too slow.
pub const M_CPU: usize = 8;
pub const M_COUNT: usize = 9;

// ---- counters (only grow)
pub const C_HOWL: usize = 0;
pub const C_BAD: usize = 1;
pub const C_CLAMPED: usize = 2;
/// Input samples at or over full scale: the sound card's own gain is too high.
pub const C_IN_CLIP: usize = 3;
/// Set by the driver: blocks the device missed.
pub const C_XRUNS: usize = 4;
pub const C_BLOCKS: usize = 5;
/// Note starts heard (all time).
pub const C_ONSETS: usize = 6;
/// Input frames skipped because the input's clock ran ahead of the output's.
pub const C_DRIFT: usize = 7;
pub const C_COUNT: usize = 8;

// ---- state flags
pub const S_RUNNING: u32 = 1;
pub const S_SIMULATED: u32 = 2;
pub const S_DISCONNECTED: u32 = 4;
pub const S_EXCLUSIVE: u32 = 8;
pub const S_ERROR: u32 = 16;

/// The tuner hears the input at a quarter of the rate (12 kHz from 48 kHz): plenty up to the
/// guitar's top E, and the pitch search costs a sixteenth.
pub const SCOPE_DECIMATE: u32 = 4;
/// Two and a half seconds of the tuner's feed: a pluck's pitch can still be read from it when the
/// app asks late (a slow frame, a busy moment).
const SCOPE_LEN: usize = 32_768;
const EVENTS_LEN: usize = 256;
const NOTES_LEN: usize = 128;

#[inline]
fn fmax(a: &AtomicU32, v: f32) {
    // (non-negative floats sort as their bits do)
    a.fetch_max(v.max(0.0).to_bits(), Ordering::Relaxed);
}

/// The input as the tuner hears it: the newest samples, read by copying.
pub struct Scope {
    buf: Vec<AtomicU32>,
    w: AtomicU64,
}

impl Scope {
    fn new() -> Self {
        Scope { buf: (0..SCOPE_LEN).map(|_| AtomicU32::new(0)).collect(), w: AtomicU64::new(0) }
    }
    /// Copies the newest `out.len()` samples (oldest first); returns how many were ever written.
    pub fn latest(&self, out: &mut [f32]) -> u64 {
        let w = self.w.load(Ordering::Acquire);
        let len = out.len();
        // (no more than the ring holds, with room for what is written while we copy)
        let n = len.min(SCOPE_LEN - 512);
        for (k, o) in out.iter_mut().enumerate() {
            let back = (len - k) as u64; // this sample is `back` before the newest + 1
            *o = if k < len - n || back > w { 0.0 } else { f32::from_bits(self.buf[((w - back) as usize) % SCOPE_LEN].load(Ordering::Relaxed)) };
        }
        w
    }

    /// Copies the samples from absolute index `start` on (the `start`-th sample ever written),
    /// oldest first. False when they aren't all written yet, or are gone from the ring.
    pub fn at(&self, start: u64, out: &mut [f32]) -> bool {
        let w = self.w.load(Ordering::Acquire);
        let end = start + out.len() as u64;
        if end > w || w - start > (SCOPE_LEN - 512) as u64 {
            return false;
        }
        for (k, o) in out.iter_mut().enumerate() {
            *o = f32::from_bits(self.buf[((start + k as u64) as usize) % SCOPE_LEN].load(Ordering::Relaxed));
        }
        // (still there after the copy: the writer didn't lap what was read)
        self.w.load(Ordering::Acquire) - start <= (SCOPE_LEN - 512) as u64
    }
}

/// Note starts: (frame, loudness dB), newest kept.
pub struct Events {
    frames: Vec<AtomicU64>,
    vals: Vec<AtomicU32>,
    w: AtomicU64,
}

impl Events {
    fn new() -> Self {
        Events {
            frames: (0..EVENTS_LEN).map(|_| AtomicU64::new(0)).collect(),
            vals: (0..EVENTS_LEN).map(|_| AtomicU32::new(0)).collect(),
            w: AtomicU64::new(0),
        }
    }
    fn push(&self, frame: u64, v: f32) {
        let w = self.w.load(Ordering::Relaxed);
        let i = (w as usize) % EVENTS_LEN;
        self.frames[i].store(frame, Ordering::Relaxed);
        self.vals[i].store(v.to_bits(), Ordering::Relaxed);
        self.w.store(w + 1, Ordering::Release);
    }
    /// Everything after `since` (a count from an earlier call); returns the new count.
    pub fn read_since(&self, since: u64, out: &mut Vec<(u64, f32)>) -> u64 {
        let w = self.w.load(Ordering::Acquire);
        let from = since.max(w.saturating_sub(EVENTS_LEN as u64 - 8));
        for k in from..w {
            let i = (k as usize) % EVENTS_LEN;
            out.push((self.frames[i].load(Ordering::Relaxed), f32::from_bits(self.vals[i].load(Ordering::Relaxed))));
        }
        w
    }

    /// The first note start after `frame` that is still kept, if any.
    pub fn next_after(&self, frame: u64) -> Option<u64> {
        let w = self.w.load(Ordering::Acquire);
        let from = w.saturating_sub(EVENTS_LEN as u64 - 8);
        let mut best: Option<u64> = None;
        for k in from..w {
            let f = self.frames[(k as usize) % EVENTS_LEN].load(Ordering::Relaxed);
            if f > frame && best.map_or(true, |b| f < b) {
                best = Some(f);
            }
        }
        best
    }
}

/// Notes the test source should play (the practice app's demo and CI): midi, at a frame.
pub struct NoteQueue {
    midi: Vec<AtomicU32>,
    at: Vec<AtomicU64>,
    w: AtomicU64,
    r: AtomicU64,
    /// Notes queued before this index are dropped unplayed (a lesson left mid-demo).
    cut: AtomicU64,
    lock: Mutex<()>,
}

impl NoteQueue {
    fn new() -> Self {
        NoteQueue {
            midi: (0..NOTES_LEN).map(|_| AtomicU32::new(0)).collect(),
            at: (0..NOTES_LEN).map(|_| AtomicU64::new(0)).collect(),
            w: AtomicU64::new(0),
            r: AtomicU64::new(0),
            cut: AtomicU64::new(0),
            lock: Mutex::new(()),
        }
    }
    /// Drops every note queued and not yet played (the audio thread skips them).
    pub fn clear(&self) {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        self.cut.store(self.w.load(Ordering::Relaxed), Ordering::Release);
    }
    /// Queues a note (in time order); false when full.
    pub fn push(&self, midi: f32, at_frame: u64) -> bool {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let w = self.w.load(Ordering::Relaxed);
        if w - self.r.load(Ordering::Acquire) >= NOTES_LEN as u64 {
            return false;
        }
        let i = (w as usize) % NOTES_LEN;
        self.midi[i].store(midi.to_bits(), Ordering::Relaxed);
        self.at[i].store(at_frame, Ordering::Relaxed);
        self.w.store(w + 1, Ordering::Release);
        true
    }
    /// The next note due before `end` (audio thread only).
    fn pop_due(&self, end: u64) -> Option<(f32, u64)> {
        let mut r = self.r.load(Ordering::Relaxed);
        let cut = self.cut.load(Ordering::Acquire);
        if r < cut {
            r = cut;
            self.r.store(r, Ordering::Release);
        }
        if r >= self.w.load(Ordering::Acquire) {
            return None;
        }
        let i = (r as usize) % NOTES_LEN;
        let at = self.at[i].load(Ordering::Relaxed);
        if at >= end {
            return None;
        }
        let m = f32::from_bits(self.midi[i].load(Ordering::Relaxed));
        self.r.store(r + 1, Ordering::Release);
        Some((m, at))
    }
}

/// The click's beat grid: beat `beat` falls on output frame `anchor`, then one every `period`.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Grid {
    pub on: bool,
    pub anchor: f64,
    pub beat: u64,
    pub period: f64,
    pub beats_per_bar: u32,
}

struct GridCell {
    ver: AtomicU32,
    on: AtomicU32,
    anchor: AtomicU64,
    beat: AtomicU64,
    period: AtomicU64,
    bar: AtomicU32,
}

impl GridCell {
    fn new() -> Self {
        GridCell { ver: AtomicU32::new(0), on: AtomicU32::new(0), anchor: AtomicU64::new(0), beat: AtomicU64::new(0), period: AtomicU64::new(0), bar: AtomicU32::new(4) }
    }
    fn write(&self, g: &Grid) {
        self.ver.fetch_add(1, Ordering::AcqRel);
        self.on.store(g.on as u32, Ordering::Relaxed);
        self.anchor.store(g.anchor.to_bits(), Ordering::Relaxed);
        self.beat.store(g.beat, Ordering::Relaxed);
        self.period.store(g.period.to_bits(), Ordering::Relaxed);
        self.bar.store(g.beats_per_bar, Ordering::Relaxed);
        self.ver.fetch_add(1, Ordering::Release);
    }
    fn read(&self) -> Grid {
        loop {
            let v1 = self.ver.load(Ordering::Acquire);
            if v1 % 2 == 1 {
                std::hint::spin_loop();
                continue;
            }
            let g = Grid {
                on: self.on.load(Ordering::Relaxed) != 0,
                anchor: f64::from_bits(self.anchor.load(Ordering::Relaxed)),
                beat: self.beat.load(Ordering::Relaxed),
                period: f64::from_bits(self.period.load(Ordering::Relaxed)),
                beats_per_bar: self.bar.load(Ordering::Relaxed),
            };
            fence(Ordering::Acquire);
            if self.ver.load(Ordering::Relaxed) == v1 {
                return g;
            }
        }
    }
}

/// Everything shared between the audio thread and the rest, alive across streams.
pub struct Shared {
    pub params: Params,
    sr: AtomicU32,
    frame: AtomicU64,
    meters: Vec<AtomicU32>,
    counters: Vec<AtomicU64>,
    state: AtomicU32,
    /// The device's round trip (input + output), frames, as the driver measured it.
    device_latency: AtomicU32,
    /// The safety chain's own hold-back, frames.
    chain_latency: AtomicU32,
    pub scope: Scope,
    /// The engine frame of the scope's sample 0 (frame = base + SCOPE_DECIMATE * index), set as
    /// each engine starts.
    scope_base: std::sync::atomic::AtomicI64,
    pub onsets: Events,
    pub notes: NoteQueue,
    /// What the player kept, and what plays back beside them.
    pub tape: Tape,
    grid: GridCell,
    /// The drummer, as the panel draws him.
    pub drums: DrumCell,
    metro_restart: AtomicU32,
    /// The howl guard's hold and strikes as the last stream left them, and when (kept over a
    /// restart; only touched when an engine is made or dropped, never on the audio thread).
    howl_memory: std::sync::Mutex<Option<(HowlMemory, std::time::Instant)>>,
}

impl Shared {
    pub fn new() -> Arc<Self> {
        Arc::new(Shared {
            params: Params::new(),
            sr: AtomicU32::new(48_000f32.to_bits()),
            frame: AtomicU64::new(0),
            meters: (0..M_COUNT).map(|_| AtomicU32::new(0)).collect(),
            counters: (0..C_COUNT).map(|_| AtomicU64::new(0)).collect(),
            state: AtomicU32::new(0),
            device_latency: AtomicU32::new(0),
            chain_latency: AtomicU32::new(0),
            scope: Scope::new(),
            scope_base: std::sync::atomic::AtomicI64::new(0),
            onsets: Events::new(),
            notes: NoteQueue::new(),
            tape: Tape::new(),
            grid: GridCell::new(),
            drums: DrumCell::new(),
            metro_restart: AtomicU32::new(0),
            howl_memory: std::sync::Mutex::new(None),
        })
    }
    pub fn sample_rate(&self) -> f32 {
        f32::from_bits(self.sr.load(Ordering::Relaxed))
    }
    /// Frames the engine has made since it started (the clock every frame number refers to).
    pub fn frame(&self) -> u64 {
        self.frame.load(Ordering::Acquire)
    }
    /// The tuner's feed from engine frame `from` on (`out.len()` samples at a quarter of the
    /// rate); false when it isn't all played yet or is no longer kept.
    pub fn scope_from(&self, from: u64, out: &mut [f32]) -> bool {
        let base = self.scope_base.load(Ordering::Acquire);
        let rel = from as i64 - base;
        if rel < 0 {
            return false;
        }
        let start = (rel as u64).div_ceil(SCOPE_DECIMATE as u64);
        self.scope.at(start, out)
    }
    /// Reads the meters; the taken ones start again from zero.
    pub fn meters(&self, out: &mut [f32]) {
        for (i, o) in out.iter_mut().enumerate().take(M_COUNT) {
            let taken = matches!(i, M_IN_PEAK | M_OUT_PEAK | M_LIMIT_DB | M_COMP_DB | M_CPU);
            *o = f32::from_bits(if taken { self.meters[i].swap(0, Ordering::Relaxed) } else { self.meters[i].load(Ordering::Relaxed) });
        }
    }
    pub fn counter(&self, i: usize) -> u64 {
        self.counters.get(i).map(|c| c.load(Ordering::Relaxed)).unwrap_or(0)
    }
    pub fn add_counter(&self, i: usize, n: u64) {
        if let Some(c) = self.counters.get(i) {
            c.fetch_add(n, Ordering::Relaxed);
        }
    }
    pub fn state(&self) -> u32 {
        self.state.load(Ordering::Acquire)
    }
    pub fn set_state(&self, flag: u32, on: bool) {
        if on {
            self.state.fetch_or(flag, Ordering::AcqRel);
        } else {
            self.state.fetch_and(!flag, Ordering::AcqRel);
        }
    }
    pub fn set_device_latency(&self, frames: u32) {
        self.device_latency.store(frames, Ordering::Relaxed);
    }
    /// From a sound leaving the engine to it coming back in, frames: device round trip plus the
    /// safety chain. A note played on the click shows up this much after the click's frame.
    pub fn round_trip(&self) -> u32 {
        self.device_latency.load(Ordering::Relaxed) + self.chain_latency.load(Ordering::Relaxed)
    }
    pub fn grid(&self) -> Grid {
        self.grid.read()
    }
    /// The click starts again from beat 1 (just after the next block).
    pub fn restart_click(&self) {
        self.metro_restart.fetch_add(1, Ordering::Release);
    }
}

/// The metronome: a short woodblock-like tick, the bar's first beat higher.
struct Metro {
    on: bool,
    bpm: f32,
    bar: u32,
    gain: f32,
    next: f64,
    beat: u64,
    period: f64,
    restart_seen: u32,
    // the tick being played
    ph: f32,
    inc: f32,
    env: f32,
    decay: f32,
    left: u32,
    age: u32,
    noise: u32,
}

impl Metro {
    fn new() -> Self {
        Metro { on: false, bpm: 90.0, bar: 4, gain: 0.25, next: 0.0, beat: 0, period: 0.0, restart_seen: 0, ph: 0.0, inc: 0.0, env: 0.0, decay: 0.0, left: 0, age: 0, noise: 1 }
    }

    fn configure(&mut self, prm: &Params, sh: &Shared, now: u64, sr: f32) {
        let on = prm.on(p::METRO_ON);
        let bpm = prm.get(p::METRO_BPM);
        let bar = prm.get(p::METRO_BEATS).round().max(1.0) as u32;
        self.gain = db_to_gain(prm.get(p::METRO_LEVEL_DB));
        let restart = sh.metro_restart.load(Ordering::Acquire);
        let period = 60.0 * sr as f64 / bpm as f64;
        let mut changed = false;
        if on && (!self.on || restart != self.restart_seen) {
            // (a little ahead, so the first tick is whole)
            self.next = now as f64 + 0.06 * sr as f64;
            self.beat = 0;
            self.period = period;
            changed = true;
        } else if on && ((bpm - self.bpm).abs() > 1e-3 || bar != self.bar) {
            // a new tempo from the coming beat on: the grid starts there
            self.period = period;
            changed = true;
        }
        if on != self.on {
            changed = true;
        }
        self.restart_seen = restart;
        self.on = on;
        self.bpm = bpm;
        self.bar = bar;
        if changed {
            sh.grid.write(&Grid { on, anchor: self.next, beat: self.beat, period: self.period, beats_per_bar: bar });
        }
    }

    #[inline]
    fn tick(&mut self, frame: u64, sr: f32) -> f32 {
        if self.on && frame as f64 >= self.next {
            let accent = self.beat % self.bar as u64 == 0 && self.bar > 1;
            self.inc = (if accent { 1_760.0 } else { 1_175.0 }) / sr;
            self.ph = 0.0;
            self.env = if accent { 1.0 } else { 0.7 };
            self.decay = (-1.0 / (0.018 * sr)).exp();
            self.left = (0.06 * sr) as u32;
            self.age = 0;
            self.beat += 1;
            self.next += self.period;
        }
        if self.left == 0 {
            return 0.0;
        }
        self.left -= 1;
        self.age += 1;
        self.ph += self.inc;
        if self.ph >= 1.0 {
            self.ph -= 1.0;
        }
        // a sine for the pitch, a breath of noise for the first 2 ms: a tick, not a beep
        let mut y = (2.0 * std::f32::consts::PI * self.ph).sin();
        if (self.age as f32) < 0.002 * sr {
            self.noise = self.noise.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            y += 0.35 * ((self.noise >> 9) as f32 / (1u32 << 22) as f32 - 1.0);
        }
        let out = y * self.env * self.gain;
        self.env *= self.decay;
        out
    }
}

/// One band of the note-start ear, kept as the biggest sample of each millisecond: the newest
/// 3 ms against the biggest of the 40 ms before them (longer than the low B's whole cycle, 32 ms).
/// A ringing or dying note never beats its own last cycle; a new pluck does.
struct Band {
    blocks: [f32; 64],
    bi: usize,
    cur: f32,
    recent: f32,
    before: f32,
}

impl Band {
    fn new() -> Self {
        Band { blocks: [0.0; 64], bi: 0, cur: 0.0, recent: 0.0, before: 0.0 }
    }
    #[inline]
    fn add(&mut self, a: f32) {
        self.cur = self.cur.max(a);
    }
    /// The newest 3 ms (including this millisecond so far).
    #[inline]
    fn now(&self) -> f32 {
        self.recent.max(self.cur)
    }
    /// Once a millisecond.
    fn step(&mut self) {
        let n = self.blocks.len();
        self.bi = (self.bi + 1) % n;
        self.blocks[self.bi] = self.cur;
        self.cur = 0.0;
        let at = |k: usize| self.blocks[(self.bi + n - k) % n];
        self.recent = at(0).max(at(1));
        let mut m = 0f32;
        for k in 3..=43 {
            m = m.max(at(k));
        }
        self.before = m;
    }
    fn reset(&mut self) {
        self.blocks = [0.0; 64];
        self.cur = 0.0;
        self.recent = 0.0;
        self.before = 0.0;
    }
}

/// Hears where notes start, in the input's own frames. The whole sound and four bands of it
/// (under 180 Hz, to 600, to 1800, above), each its newest 3 ms against its own last cycles: a
/// note out of silence or a louder one lifts the whole; a fresh pluck on a ringing string (legato,
/// repeated notes) or a new pitch lifts some bands even when the whole stays level. Their rises are
/// added up (spectral flux), so a dying, bending or beating note stays one note.
struct Onsets {
    lp0: Biquad,
    hp1: Biquad,
    lp1: Biquad,
    hp2: Biquad,
    lp2: Biquad,
    hp3: Biquad,
    full: Band,
    bands: [Band; 4],
    ms_n: u32,
    ms_left: u32,
    since: u32,
    refractory: u32,
    /// A start heard, waiting 6 ms for its peak: (frame, samples left, loudest so far).
    pending: Option<(u64, u32, f32)>,
    settle: u32,
}

/// Quieter than this (about -50 dBFS) is never a note.
const ONSET_MIN: f32 = 0.003;
/// A new note: the whole sound jumps this far over its last cycles ...
const ONSET_RATIO: f32 = 1.3;
/// ... or the bands' rises add up to this much (natural log: 0.3 is about 2.6 dB). A ringing,
/// bending or beating note stays under 0.15 (tests/render.rs, a_ringing_note_is_one_note).
const ONSET_FLUX: f32 = 0.3;

impl Onsets {
    fn new(sr: f32) -> Self {
        let q = std::f32::consts::FRAC_1_SQRT_2;
        Onsets {
            lp0: Biquad::new(Kind::Lowpass, sr, 180.0, q, 0.0),
            hp1: Biquad::new(Kind::Highpass, sr, 180.0, q, 0.0),
            lp1: Biquad::new(Kind::Lowpass, sr, 600.0, q, 0.0),
            hp2: Biquad::new(Kind::Highpass, sr, 600.0, q, 0.0),
            lp2: Biquad::new(Kind::Lowpass, sr, 1800.0, q, 0.0),
            hp3: Biquad::new(Kind::Highpass, sr, 1800.0, q, 0.0),
            full: Band::new(),
            bands: [Band::new(), Band::new(), Band::new(), Band::new()],
            ms_n: ((0.001 * sr) as u32).max(1),
            ms_left: 0,
            since: u32::MAX / 2,
            refractory: (0.06 * sr) as u32,
            pending: None,
            settle: (0.006 * sr) as u32,
        }
    }
    /// A note start, told 6 ms after it with its peak by then: (its frame, loudness linear).
    #[inline]
    fn run(&mut self, x: f32, frame: u64) -> Option<(u64, f32)> {
        let mut told = None;
        if let Some((at, left, pk)) = self.pending {
            let pk = pk.max(x.abs());
            self.pending = if left <= 1 {
                told = Some((at, pk));
                None
            } else {
                Some((at, left - 1, pk))
            };
        }
        if self.detect(x) {
            self.pending = Some((frame, self.settle, x.abs()));
        }
        told
    }
    #[inline]
    fn detect(&mut self, x: f32) -> bool {
        let b0 = self.lp0.run(x);
        let h1 = self.hp1.run(x);
        let b1 = self.lp1.run(h1);
        let h2 = self.hp2.run(x);
        let b2 = self.lp2.run(h2);
        let b3 = self.hp3.run(x);
        self.full.add(x.abs());
        self.bands[0].add(b0.abs());
        self.bands[1].add(b1.abs());
        self.bands[2].add(b2.abs());
        self.bands[3].add(b3.abs());
        if self.ms_left == 0 {
            self.ms_left = self.ms_n;
            self.full.step();
            for b in self.bands.iter_mut() {
                b.step();
            }
        }
        self.ms_left -= 1;
        self.since = self.since.saturating_add(1);
        if self.since <= self.refractory {
            return false;
        }
        let f = self.full.now();
        if f < ONSET_MIN {
            return false;
        }
        let jump = f > self.full.before * ONSET_RATIO + 0.002;
        // (a band far under the whole is hiss: it counts only by what it adds over 2 % of the whole)
        let floor = 0.02 * f + 1e-4;
        let mut flux = 0.0;
        for b in self.bands.iter() {
            let n = b.now();
            if n > b.before {
                flux += ((n + floor) / (b.before + floor)).ln();
            }
        }
        if jump || flux > ONSET_FLUX {
            self.since = 0;
            return true;
        }
        false
    }
    fn reset(&mut self) {
        self.pending = None;
        self.full.reset();
        for b in self.bands.iter_mut() {
            b.reset();
        }
        for f in [&mut self.lp0, &mut self.hp1, &mut self.lp1, &mut self.hp2, &mut self.lp2, &mut self.hp3] {
            f.reset();
        }
    }
}

pub struct Engine {
    pub shared: Arc<Shared>,
    sr: f32,
    last_gen: u32,
    in_gain: Smooth,
    in_channel: u32,
    /// Each input's own fade in and out (see [input_at]).
    in_w: [Smooth; 2],
    clean: InputClean,
    rig: Rig,
    level: Smooth,
    monitor: Smooth,
    safety: Safety,
    howl: HowlGuard,
    howl_acc: f32,
    howl_n: u32,
    howl_len: u32,
    howl_lim: f32,
    howl_out: f32,
    ceiling: f32,
    duck: f32,
    dec: [Biquad; 2],
    dec_n: u32,
    scope_w: u64,
    onsets: Onsets,
    in_ms: f32,
    out_ms: f32,
    ms_k: f32,
    metro: Metro,
    drummer: Drummer,
    tape: TapeHead,
    test: TestSource,
    test_mode: u32,
    frame: u64,
    open: bool,
    told: [u64; 3],
}

impl Engine {
    pub fn new(shared: Arc<Shared>, sr: f32) -> Self {
        let sr = sr.clamp(8_000.0, 192_000.0);
        shared.sr.store(sr.to_bits(), Ordering::Relaxed);
        let safety = Safety::new(sr);
        shared.chain_latency.store(safety.latency_samples() as u32, Ordering::Relaxed);
        let frame = shared.frame();
        let mut e = Engine {
            sr,
            last_gen: 0,
            in_gain: Smooth::new(1.0, sr, 30.0),
            in_channel: 0,
            in_w: [Smooth::new(1.0, sr, 10.0), Smooth::new(1.0, sr, 10.0)],
            clean: InputClean::new(sr),
            rig: Rig::new(sr),
            level: Smooth::new(db_to_gain(-3.0), sr, 40.0),
            monitor: Smooth::new(1.0, sr, 20.0),
            safety,
            howl: HowlGuard::new(),
            howl_acc: 0.0,
            howl_n: 0,
            howl_len: (0.01 * sr) as u32,
            howl_lim: 0.0,
            howl_out: 0.0,
            ceiling: db_to_gain(-6.0),
            duck: 1.0,
            // (a 4th-order low pass at a fifth of the new rate: 2.4 kHz from 48 kHz)
            dec: [
                Biquad::new(Kind::Lowpass, sr, 0.2 * sr / SCOPE_DECIMATE as f32, 0.5412, 0.0),
                Biquad::new(Kind::Lowpass, sr, 0.2 * sr / SCOPE_DECIMATE as f32, 1.3066, 0.0),
            ],
            dec_n: 0,
            scope_w: shared.scope.w.load(Ordering::Relaxed),
            onsets: Onsets::new(sr),
            in_ms: 0.0,
            out_ms: 0.0,
            ms_k: 1.0 - (-1.0 / (0.3 * sr)).exp(),
            metro: Metro::new(),
            drummer: Drummer::new(sr),
            tape: TapeHead::new(sr),
            test: TestSource::new(sr),
            test_mode: 0,
            frame,
            open: false,
            told: [0; 3],
            shared,
        };
        // a loop the last stream's guard caught is still held (an output change, a restart)
        let mem = *e.shared.howl_memory.lock().unwrap_or_else(|p| p.into_inner());
        if let Some((m, at)) = mem {
            e.howl.recall(m, at.elapsed().as_secs_f32() * 1000.0);
            e.duck = e.howl.gain_now();
            e.safety.set_duck_now(e.duck);
        }
        // (the scope's first sample from this engine is written on its frame + 3: the fourth)
        let base = e.frame as i64 + (SCOPE_DECIMATE as i64 - 1) - SCOPE_DECIMATE as i64 * e.scope_w as i64;
        e.shared.scope_base.store(base, Ordering::Release);
        e.apply_params();
        e
    }

    pub fn sample_rate(&self) -> f32 {
        self.sr
    }

    /// The sound may come up (a soft fade in).
    pub fn open(&mut self) {
        self.open = true;
        self.safety.open();
    }

    /// Silence now, from wherever it stands (a stream already gone).
    pub fn close(&mut self) {
        self.open = false;
        self.safety.close();
    }

    /// Down to silence over a few ms (every stop): [faded] says when it is there.
    pub fn fade_out(&mut self) {
        self.open = false;
        self.safety.fade_out();
    }

    pub fn faded(&self) -> bool {
        self.safety.faded()
    }

    fn apply_params(&mut self) {
        let sh = self.shared.clone();
        let prm = &sh.params;
        let gen = prm.generation();
        let restart = sh.metro_restart.load(Ordering::Acquire);
        if gen == self.last_gen && restart == self.metro.restart_seen {
            return;
        }
        self.last_gen = gen;
        self.in_gain.to(db_to_gain(prm.get(p::IN_GAIN_DB)));
        self.in_channel = prm.get(p::IN_CHANNEL).round() as u32;
        self.level.to(db_to_gain(prm.get(p::LEVEL_DB)));
        self.monitor.to(if prm.on(p::MONITOR) { 1.0 } else { 0.0 });
        // (the instrument's level is applied here, so the click keeps its own; the safety chain
        // gets 0 dB and the ceiling)
        // headphones: never over -12 dBFS, whatever the ceiling asked (held here too, not only
        // by the app)
        let spk = Speakers::from(prm.get(p::SPEAKERS));
        let ceil = if matches!(spk, Speakers::Headphones) { prm.get(p::CEILING_DB).min(-12.0) } else { prm.get(p::CEILING_DB) };
        self.safety.set_level(0.0, ceil);
        self.ceiling = db_to_gain(ceil);
        self.safety.set_speakers(spk);
        self.safety.set_mute(prm.on(p::MUTE));
        let tm = prm.get(p::TEST_SOURCE).round() as u32;
        if tm != self.test_mode {
            self.test_mode = tm;
            self.test.set_mode(tm);
        }
        self.metro.configure(prm, &sh, self.frame, self.sr);
        self.drummer.configure(prm.on(p::DRUMMER_ON), db_to_gain(prm.get(p::DRUMMER_LEVEL_DB)), prm.get(p::DRUMMER_TURNS) as u32, prm.get(p::DRUMMER_AFTER_MS));
        self.rig.update(prm);
    }

    /// The instrument's sample from the card's inputs, and the loudest raw input sample (for the
    /// clip count, before any choosing or adding). Each input comes in through its own 10 ms
    /// fade, so changing input (bass on 1, guitar on 2) never clicks.
    #[inline]
    fn input_at(&mut self, input: &[f32], in_ch: usize, i: usize) -> (f32, f32) {
        let (w0, w1) = match self.in_channel {
            1 => (1.0, 0.0),
            2 => (0.0, 1.0),
            // both: an instrument on either input is heard, one on each adds
            _ => (1.0, 1.0),
        };
        self.in_w[0].to(w0);
        self.in_w[1].to(w1);
        let (g0, g1) = (self.in_w[0].tick(), self.in_w[1].tick());
        if in_ch == 0 {
            return (0.0, 0.0);
        }
        let base = i * in_ch;
        if base + in_ch > input.len() {
            return (0.0, 0.0);
        }
        let a = input[base];
        let a = if a.is_finite() { a } else { 0.0 };
        if in_ch == 1 {
            return (a, a.abs());
        }
        let b = input[base + 1];
        let b = if b.is_finite() { b } else { 0.0 };
        // (the level and the clip count of the input this instrument is on: a guitar on input 2
        // never sets the bass's level on input 1)
        let pk = (if w0 > 0.5 { a.abs() } else { 0.0 }).max(if w1 > 0.5 { b.abs() } else { 0.0 });
        (a * g0 + b * g1, pk)
    }

    /// One block. `input` holds `in_ch` interleaved channels (empty or 0 channels = silence);
    /// `out` gets `out_ch` interleaved channels, every sample within the ceiling.
    pub fn process(&mut self, input: &[f32], in_ch: usize, out: &mut [f32], out_ch: usize, frames: usize) {
        let t0 = Instant::now();
        self.apply_params();
        let sh = self.shared.clone();
        let sr = self.sr;
        let start = self.frame;
        self.tape.begin(&sh.tape);
        let mut in_pk = 0f32;
        let mut out_pk = 0f32;
        let mut lim = 0f32;
        let mut comp = 0f32;
        let mut clips = 0u64;
        let mut onsets = 0u64;
        let mut due = sh.notes.pop_due(start + frames as u64);
        for i in 0..frames {
            let frame = start + i as u64;
            // notes asked of the test source start on their own frame
            while let Some((m, at)) = due {
                if at > frame {
                    break;
                }
                self.test.note(m);
                due = sh.notes.pop_due(start + frames as u64);
            }
            let (raw, ra) = self.input_at(input, in_ch, i);
            in_pk = in_pk.max(ra);
            if ra >= 0.999 {
                clips += 1;
            }
            let src = if self.test_mode != 0 { self.test.tick() } else { raw };
            let mut x = self.clean.run(src * self.in_gain.tick());
            if !x.is_finite() {
                // (a filter of its own blew up: cleared, so one bad moment never leaves it silent)
                self.clean.reset();
                x = 0.0;
            }

            // the tuner's feed (a quarter rate, filtered first so nothing folds down)
            let d0 = self.dec[0].run(x);
            let d = self.dec[1].run(d0);
            self.dec_n += 1;
            if self.dec_n >= SCOPE_DECIMATE {
                self.dec_n = 0;
                let k = (self.scope_w as usize) % SCOPE_LEN;
                sh.scope.buf[k].store(d.to_bits(), Ordering::Relaxed);
                self.scope_w += 1;
            }
            if let Some((at, v)) = self.onsets.run(x, frame) {
                sh.onsets.push(at, gain_to_db(v));
                self.drummer.note(at, gain_to_db(v));
                onsets += 1;
            }
            self.in_ms += (x * x - self.in_ms) * self.ms_k;

            // the howl guard listens every 10 ms
            self.howl_acc += x * x;
            self.howl_n += 1;
            if self.howl_n >= self.howl_len {
                let db = gain_to_db((self.howl_acc / self.howl_n as f32).sqrt().max(1e-9));
                let headroom = gain_to_db(self.ceiling) - gain_to_db(self.howl_out.max(1e-9));
                let g = self.howl.tick(db, -self.howl_lim, headroom.max(0.0));
                if (g - self.duck).abs() > 1e-6 {
                    self.duck = g;
                    self.safety.set_duck(g);
                }
                self.howl_acc = 0.0;
                self.howl_n = 0;
                self.howl_lim = 0.0;
                self.howl_out = 0.0;
            }

            let (l, r) = self.rig.run(x);
            if !(l.is_finite() && r.is_finite()) {
                // a pedal blew up (the safety stage silences this sample and counts it): every
                // pedal cleared at once, the next sample plays again instead of silence for good
                self.rig.reset();
            }
            let level = self.level.tick();
            let g = level * self.monitor.tick();
            // (what was kept is heard at the instrument's own level, also with its sound off here)
            let c = self.metro.tick(frame, sr) + self.drummer.tick(frame) + self.tape.tick(&sh.tape, frame, 0.5 * (l + r)) * level;
            let (yl, yr) = self.safety.run(l * g + c, r * g + c);
            let red = -self.safety.reduction_db;
            lim = lim.max(red);
            self.howl_lim = self.howl_lim.max(red);
            comp = comp.max(-self.rig.comp_reduction());
            out_pk = out_pk.max(yl.abs()).max(yr.abs());
            // (what the guard weighs is the sound before its own duck: a ducked howl is still one)
            self.howl_out = self.howl_out.max(yl.abs().max(yr.abs()) / self.duck.max(1e-3));
            self.out_ms += (0.5 * (yl * yl + yr * yr) - self.out_ms) * self.ms_k;
            let o = i * out_ch;
            if o + out_ch <= out.len() {
                match out_ch {
                    0 => {}
                    1 => out[o] = 0.5 * (yl + yr),
                    _ => {
                        out[o] = yl;
                        out[o + 1] = yr;
                        for v in out[o + 2..o + out_ch].iter_mut() {
                            *v = 0.0;
                        }
                    }
                }
            }
        }
        self.frame = start + frames as u64;
        // (the strings' own loudness says whether they still ring: about -46 dB is a hand on them)
        self.drummer.listen(self.frame, self.in_ms > 2.5e-5, sh.round_trip());
        self.drummer.tell(&sh.drums);
        sh.scope.w.store(self.scope_w, Ordering::Release);
        sh.frame.store(self.frame, Ordering::Release);
        fmax(&sh.meters[M_IN_PEAK], in_pk);
        fmax(&sh.meters[M_OUT_PEAK], out_pk);
        fmax(&sh.meters[M_LIMIT_DB], lim);
        fmax(&sh.meters[M_COMP_DB], comp);
        sh.meters[M_IN_RMS_DB].store(gain_to_db(self.in_ms.sqrt().max(1e-9)).to_bits(), Ordering::Relaxed);
        sh.meters[M_OUT_RMS_DB].store(gain_to_db(self.out_ms.sqrt().max(1e-9)).to_bits(), Ordering::Relaxed);
        sh.meters[M_GATE].store((if self.rig.gate_open() { 1.0f32 } else { 0.0 }).to_bits(), Ordering::Relaxed);
        sh.meters[M_DUCK_DB].store((-gain_to_db(self.duck.max(1e-6))).max(0.0).to_bits(), Ordering::Relaxed);
        // (this engine's own counts, passed on as they grow)
        for (k, (c, now)) in [(C_HOWL, self.howl.caught as u64), (C_BAD, self.safety.bad_samples), (C_CLAMPED, self.safety.clamped)].into_iter().enumerate() {
            if now > self.told[k] {
                sh.add_counter(c, now - self.told[k]);
                self.told[k] = now;
            }
        }
        if clips > 0 {
            sh.add_counter(C_IN_CLIP, clips);
        }
        if onsets > 0 {
            sh.add_counter(C_ONSETS, onsets);
        }
        sh.add_counter(C_BLOCKS, 1);
        let took = t0.elapsed().as_secs_f32();
        if frames > 0 {
            fmax(&sh.meters[M_CPU], took / (frames as f32 / sr));
        }
    }

    /// Clears every filter and echo (after a device change), keeping the settings.
    pub fn reset(&mut self) {
        self.rig.reset();
        self.safety.reset();
        self.howl.reset();
        self.onsets.reset();
        self.clean.reset();
        for b in self.dec.iter_mut() {
            b.reset();
        }
        // (the guard keeps a loop it caught held down over the change)
        self.duck = self.howl.gain_now();
        self.safety.set_duck_now(self.duck);
    }
}

impl Drop for Engine {
    fn drop(&mut self) {
        // (the guard's hold and strikes for the next stream; dropped off the audio thread)
        *self.shared.howl_memory.lock().unwrap_or_else(|p| p.into_inner()) = Some((self.howl.memory(), std::time::Instant::now()));
    }
}

#[cfg(test)]
mod note_queue_tests {
    use super::NoteQueue;

    #[test]
    fn clear_drops_the_notes_still_to_come() {
        let q = NoteQueue::new();
        assert!(q.push(40.0, 100));
        assert!(q.push(43.0, 200));
        assert_eq!(q.pop_due(150), Some((40.0, 100)));
        assert!(q.push(45.0, 300));
        q.clear();
        // (the next lesson's demo: only its notes play)
        assert!(q.push(35.0, 400));
        assert_eq!(q.pop_due(1_000), Some((35.0, 400)));
        assert_eq!(q.pop_due(1_000), None);
    }
}

#[cfg(test)]
mod event_tests {
    use super::Events;

    /// A lesson that starts listening after two hundred notes hears only what comes from then on.
    #[test]
    fn a_reader_that_starts_past_the_end_gets_only_what_comes_after() {
        let e = Events::new();
        for i in 0..200 {
            e.push(i * 1_000, 0.1);
        }
        let mut out = Vec::new();
        let next = e.read_since(i64::MAX as u64, &mut out);
        assert!(out.is_empty());
        e.push(500_000, 0.2);
        e.read_since(next, &mut out);
        assert_eq!(out, vec![(500_000, 0.2)]);
    }
}
