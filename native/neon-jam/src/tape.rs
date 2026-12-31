//! Eight bars kept and played back beside the player: the bass as it sounded (after the amp, before
//! the level), written and read on the engine's own frames, so what was played on a beat is heard on
//! that very beat again. It goes into the mix before the safety chain, as everything here does.
//!
//! The audio thread never waits: the samples are atomics made once, off that thread, and what to do
//! is one atomic each for the recording and the playing.

use std::sync::atomic::{AtomicBool, AtomicI16, AtomicU32, AtomicU64, AtomicUsize, Ordering};
use std::sync::OnceLock;

use crate::dsp::Smooth;

/// A minute at 48 kHz: the longest there is room for.
pub const TAPE_LEN: usize = 48_000 * 60;

struct Reel {
    buf: OnceLock<Vec<AtomicI16>>,
    on: AtomicBool,
    from: AtomicU64,
    len: AtomicUsize,
}

impl Reel {
    fn new() -> Self {
        Reel { buf: OnceLock::new(), on: AtomicBool::new(false), from: AtomicU64::new(0), len: AtomicUsize::new(0) }
    }
    fn made(&self) -> &Vec<AtomicI16> {
        self.buf.get_or_init(|| (0..TAPE_LEN).map(|_| AtomicI16::new(0)).collect())
    }
}

/// Shared between the audio thread and the rest.
pub struct Tape {
    rec: Reel,
    play: Reel,
    /// Samples recorded so far, from the first.
    got: AtomicUsize,
    gain: AtomicU32,
}

impl Tape {
    #[allow(clippy::new_without_default)]
    pub fn new() -> Self {
        Tape { rec: Reel::new(), play: Reel::new(), got: AtomicUsize::new(0), gain: AtomicU32::new(1f32.to_bits()) }
    }

    /// Records `len` frames from engine frame `from` on. False when it doesn't fit.
    pub fn record(&self, from: u64, len: usize) -> bool {
        if len == 0 || len > TAPE_LEN {
            return false;
        }
        self.rec.on.store(false, Ordering::Release);
        for s in self.rec.made().iter().take(len) {
            s.store(0, Ordering::Relaxed);
        }
        self.rec.from.store(from, Ordering::Relaxed);
        self.rec.len.store(len, Ordering::Relaxed);
        self.got.store(0, Ordering::Relaxed);
        self.rec.on.store(true, Ordering::Release);
        true
    }

    /// The recording so far: how many samples are in `out`.
    pub fn recorded(&self, out: &mut [i16]) -> usize {
        let Some(b) = self.rec.buf.get() else { return 0 };
        let n = self.got.load(Ordering::Acquire).min(out.len());
        for (o, s) in out.iter_mut().zip(b.iter()).take(n) {
            *o = s.load(Ordering::Relaxed);
        }
        n
    }

    /// What to play back, put in place (what was playing stops). Returns how much of it fitted.
    pub fn load(&self, data: &[i16]) -> usize {
        self.play.on.store(false, Ordering::Release);
        let n = data.len().min(TAPE_LEN);
        for (s, v) in self.play.made().iter().zip(data.iter()) {
            s.store(*v, Ordering::Relaxed);
        }
        self.play.len.store(n, Ordering::Relaxed);
        n
    }

    /// Plays what is loaded, its first sample on engine frame `from`.
    pub fn play(&self, from: u64, gain: f32) {
        self.gain.store(if gain.is_finite() { gain.clamp(0.0, 2.0) } else { 1.0 }.to_bits(), Ordering::Relaxed);
        self.play.from.store(from, Ordering::Relaxed);
        self.play.on.store(true, Ordering::Release);
    }

    pub fn stop(&self) {
        self.rec.on.store(false, Ordering::Release);
        self.play.on.store(false, Ordering::Release);
    }
}

/// The audio thread's side.
pub struct TapeHead {
    fade: Smooth,
    rec: Option<(u64, usize)>,
    play: Option<(u64, usize)>,
    ramp: f32,
}

impl TapeHead {
    pub fn new(sr: f32) -> Self {
        TapeHead { fade: Smooth::new(0.0, sr, 12.0), rec: None, play: None, ramp: (0.004 * sr).max(1.0) }
    }

    /// Once a block, before its samples.
    pub fn begin(&mut self, t: &Tape) {
        self.rec = if t.rec.on.load(Ordering::Acquire) { Some((t.rec.from.load(Ordering::Relaxed), t.rec.len.load(Ordering::Relaxed))) } else { None };
        let on = t.play.on.load(Ordering::Acquire);
        if on {
            self.play = Some((t.play.from.load(Ordering::Relaxed), t.play.len.load(Ordering::Relaxed)));
        }
        // (stopped: it fades where it is, never cut)
        self.fade.to(if on { f32::from_bits(t.gain.load(Ordering::Relaxed)) } else { 0.0 });
    }

    /// Keeps `x` if this frame is one to keep, and gives what the tape plays on it.
    #[inline]
    pub fn tick(&mut self, t: &Tape, frame: u64, x: f32) -> f32 {
        if let (Some((from, len)), Some(b)) = (self.rec, t.rec.buf.get()) {
            if frame >= from && ((frame - from) as usize) < len {
                let i = (frame - from) as usize;
                let v = if x.is_finite() { x.clamp(-1.0, 1.0) } else { 0.0 };
                b[i].store((v * 32_767.0) as i16, Ordering::Relaxed);
                t.got.store(i + 1, Ordering::Release);
            }
        }
        let g = self.fade.tick();
        if let (Some((from, len)), Some(b)) = (self.play, t.play.buf.get()) {
            if g > 1e-5 && frame >= from && ((frame - from) as usize) < len.min(b.len()) {
                let i = (frame - from) as usize;
                // (its own ends softened: a string rung over the last bar line would click)
                let edge = ((i as f32 + 1.0).min((len - i) as f32) / self.ramp).min(1.0);
                return b[i].load(Ordering::Relaxed) as f32 / 32_767.0 * g * edge;
            }
        }
        0.0
    }
}
