//! Every setting the panel can change, shared with the audio thread without a lock: each is a
//! float in an atomic, read once per block. The Kotlin side (JamNative.kt) uses the same numbers.

use std::sync::atomic::{AtomicU32, Ordering};

pub const INSTRUMENT: usize = 0; // 0 bass, 1 guitar
pub const IN_GAIN_DB: usize = 1;
pub const IN_CHANNEL: usize = 2; // 0 both, 1 input 1, 2 input 2
pub const LEVEL_DB: usize = 3;
pub const MONITOR: usize = 4;
pub const CEILING_DB: usize = 5;
pub const SPEAKERS: usize = 6; // 0 headphones, 1 TV / small, 2 hi-fi / bass amp
pub const MUTE: usize = 7;
pub const TEST_SOURCE: usize = 8; // 0 off, 1 bass riff, 2 guitar riff, 3 notes on demand
pub const METRO_ON: usize = 9;
pub const METRO_BPM: usize = 10;
pub const METRO_LEVEL_DB: usize = 11;
pub const METRO_BEATS: usize = 12;
pub const PRESET_VOL_DB: usize = 13;
pub const DRUMMER_ON: usize = 14; // he plays with whoever plays (drummer.rs)
pub const DRUMMER_LEVEL_DB: usize = 15;
pub const DRUMMER_TURNS: usize = 16; // a count: one more is "half or double time, please"
pub const DRUMMER_AFTER_MS: usize = 17; // what the output adds after the box (a TV's own delay)

pub const GATE_ON: usize = 20;
pub const GATE_THR_DB: usize = 21;
pub const COMP_ON: usize = 22;
pub const COMP_AMT: usize = 23;
pub const OCT_ON: usize = 24;
pub const OCT_SUB: usize = 25;
pub const OCT_DRY: usize = 26;
pub const DRIVE_ON: usize = 27;
pub const DRIVE_TYPE: usize = 28;
pub const DRIVE_AMT: usize = 29;
pub const DRIVE_TONE: usize = 30;
pub const DRIVE_LEVEL_DB: usize = 31;
pub const AMP_ON: usize = 32;
pub const AMP_MODEL: usize = 33;
pub const AMP_GAIN: usize = 34;
pub const AMP_BASS: usize = 35;
pub const AMP_MID: usize = 36;
pub const AMP_TREBLE: usize = 37;
pub const AMP_PRESENCE: usize = 38;
pub const CAB_ON: usize = 39;
pub const CAB_TONE: usize = 40;
pub const CHORUS_ON: usize = 41;
pub const CHORUS_RATE: usize = 42;
pub const CHORUS_DEPTH: usize = 43;
pub const CHORUS_MIX: usize = 44;
pub const DELAY_ON: usize = 45;
pub const DELAY_MS: usize = 46;
pub const DELAY_FB: usize = 47;
pub const DELAY_MIX: usize = 48;
pub const REVERB_ON: usize = 49;
pub const REVERB_TYPE: usize = 50;
pub const REVERB_SIZE: usize = 51;
pub const REVERB_MIX: usize = 52;

pub const COUNT: usize = 53;

/// (default, min, max) of each setting; anything sent outside is held to it.
pub const SPEC: [(f32, f32, f32); COUNT] = {
    let mut s = [(0.0f32, 0.0f32, 1.0f32); COUNT];
    s[INSTRUMENT] = (0.0, 0.0, 1.0);
    s[IN_GAIN_DB] = (0.0, -24.0, 24.0);
    s[IN_CHANNEL] = (0.0, 0.0, 2.0);
    s[LEVEL_DB] = (-3.0, -40.0, 6.0);
    s[MONITOR] = (1.0, 0.0, 1.0);
    s[CEILING_DB] = (-6.0, -24.0, -1.0);
    s[SPEAKERS] = (1.0, 0.0, 2.0);
    s[MUTE] = (0.0, 0.0, 1.0);
    s[TEST_SOURCE] = (0.0, 0.0, 3.0);
    s[METRO_ON] = (0.0, 0.0, 1.0);
    s[METRO_BPM] = (90.0, 30.0, 260.0);
    s[METRO_LEVEL_DB] = (-12.0, -60.0, 0.0);
    s[METRO_BEATS] = (4.0, 1.0, 12.0);
    s[PRESET_VOL_DB] = (0.0, -18.0, 12.0);
    s[DRUMMER_ON] = (0.0, 0.0, 1.0);
    s[DRUMMER_LEVEL_DB] = (-9.0, -60.0, 0.0);
    s[DRUMMER_TURNS] = (0.0, 0.0, 1_000_000.0);
    s[DRUMMER_AFTER_MS] = (0.0, 0.0, 500.0);
    s[18] = (0.0, 0.0, 0.0);
    s[19] = (0.0, 0.0, 0.0);
    s[GATE_ON] = (0.0, 0.0, 1.0);
    s[GATE_THR_DB] = (-62.0, -90.0, -30.0);
    s[COMP_ON] = (1.0, 0.0, 1.0);
    s[COMP_AMT] = (0.5, 0.0, 1.0);
    s[OCT_ON] = (0.0, 0.0, 1.0);
    s[OCT_SUB] = (0.6, 0.0, 1.0);
    s[OCT_DRY] = (0.8, 0.0, 1.0);
    s[DRIVE_ON] = (0.0, 0.0, 1.0);
    s[DRIVE_TYPE] = (0.0, 0.0, 2.0);
    s[DRIVE_AMT] = (0.35, 0.0, 1.0);
    s[DRIVE_TONE] = (0.5, 0.0, 1.0);
    s[DRIVE_LEVEL_DB] = (0.0, -12.0, 12.0);
    s[AMP_ON] = (1.0, 0.0, 1.0);
    s[AMP_MODEL] = (0.0, 0.0, 4.0);
    s[AMP_GAIN] = (0.15, 0.0, 1.0);
    s[AMP_BASS] = (3.0, -12.0, 12.0);
    s[AMP_MID] = (-1.0, -12.0, 12.0);
    s[AMP_TREBLE] = (-2.0, -12.0, 12.0);
    s[AMP_PRESENCE] = (0.0, -12.0, 12.0);
    s[CAB_ON] = (1.0, 0.0, 1.0);
    s[CAB_TONE] = (5000.0, 1500.0, 16000.0);
    s[CHORUS_ON] = (0.0, 0.0, 1.0);
    s[CHORUS_RATE] = (0.7, 0.1, 4.0);
    s[CHORUS_DEPTH] = (0.45, 0.0, 1.0);
    s[CHORUS_MIX] = (0.4, 0.0, 1.0);
    s[DELAY_ON] = (0.0, 0.0, 1.0);
    s[DELAY_MS] = (375.0, 30.0, 1200.0);
    s[DELAY_FB] = (0.3, 0.0, 0.85);
    s[DELAY_MIX] = (0.22, 0.0, 0.8);
    s[REVERB_ON] = (0.0, 0.0, 1.0);
    s[REVERB_TYPE] = (1.0, 0.0, 3.0);
    s[REVERB_SIZE] = (0.45, 0.0, 1.0);
    s[REVERB_MIX] = (0.2, 0.0, 0.8);
    s
};

pub struct Params {
    vals: Vec<AtomicU32>,
    gen: AtomicU32,
}

impl Params {
    pub fn new() -> Self {
        Params { vals: SPEC.iter().map(|s| AtomicU32::new(s.0.to_bits())).collect(), gen: AtomicU32::new(1) }
    }
    /// Sets one, held to its range (a broken number is ignored).
    pub fn set(&self, i: usize, v: f32) {
        if i >= COUNT || !v.is_finite() {
            return;
        }
        let (_, lo, hi) = SPEC[i];
        self.vals[i].store(v.clamp(lo, hi).to_bits(), Ordering::Relaxed);
        self.gen.fetch_add(1, Ordering::Release);
    }
    /// Sets several at once; the audio thread sees them together at its next block.
    pub fn set_many(&self, vals: &[(usize, f32)]) {
        for (i, v) in vals {
            if *i < COUNT && v.is_finite() {
                let (_, lo, hi) = SPEC[*i];
                self.vals[*i].store(v.clamp(lo, hi).to_bits(), Ordering::Relaxed);
            }
        }
        self.gen.fetch_add(1, Ordering::Release);
    }
    #[inline]
    pub fn get(&self, i: usize) -> f32 {
        f32::from_bits(self.vals[i].load(Ordering::Relaxed))
    }
    #[inline]
    pub fn on(&self, i: usize) -> bool {
        self.get(i) > 0.5
    }
    #[inline]
    pub fn generation(&self) -> u32 {
        self.gen.load(Ordering::Acquire)
    }
}

impl Default for Params {
    fn default() -> Self {
        Self::new()
    }
}
