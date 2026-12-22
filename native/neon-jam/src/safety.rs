//! What keeps speakers and ears safe, after every sound and always on: a broken number never
//! reaches the output, nothing below what the speakers can play is sent to them, the sound
//! fades in and out instead of jumping, and a look-ahead limiter makes sure no sample is ever
//! louder than the ceiling. A feedback guard turns a howl down before it grows.

use crate::dsp::{db_to_gain, gain_to_db, Biquad, DcBlock, Kind, Smooth};

/// Where the sound goes, which decides how deep it may reach.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Speakers {
    /// Headphones: everything down to 20 Hz.
    Headphones = 0,
    /// A TV's or small speakers: nothing under 55 Hz (they can't play it and only strain).
    Small = 1,
    /// Hi-fi speakers or a bass amp: down to 28 Hz, the low B string's fundamental.
    Big = 2,
}

impl Speakers {
    pub fn from(v: f32) -> Speakers {
        match v.round() as i32 {
            0 => Speakers::Headphones,
            2 => Speakers::Big,
            _ => Speakers::Small,
        }
    }
    fn low_cut(self) -> f32 {
        match self {
            Speakers::Headphones => 20.0,
            Speakers::Small => 55.0,
            Speakers::Big => 28.0,
        }
    }
}

/// The highest ceiling anyone can set: never closer than 1 dB to full scale.
pub const MAX_CEILING_DB: f32 = -1.0;
pub const MIN_CEILING_DB: f32 = -24.0;
/// How far ahead the limiter looks (1 ms).
pub const LOOKAHEAD_MS: f32 = 1.0;

pub struct Safety {
    sr: f32,
    dc_l: DcBlock,
    dc_r: DcBlock,
    hp_l: [Biquad; 2],
    hp_r: [Biquad; 2],
    speakers: Speakers,
    level: Smooth,
    start: Smooth,
    mute: Smooth,
    duck: Smooth,
    ceiling: Smooth,
    /// The level and ceiling not yet set (the first setting is jumped to, not glided to).
    fresh: bool,
    // the limiter
    look: usize,
    dl_l: Vec<f32>,
    dl_r: Vec<f32>,
    req: Vec<f32>,
    env: f32,
    boxbuf: Vec<f32>,
    box_sum: f64,
    pos: usize,
    rel: f32,
    /// The limiter's turn-down just now, dB (0 or less), for the meter.
    pub reduction_db: f32,
    /// How many samples were not finite and were thrown away (never sent on).
    pub bad_samples: u64,
    /// Samples the final clamp had to touch (should stay 0: the limiter comes first).
    pub clamped: u64,
}

impl Safety {
    pub fn new(sr: f32) -> Self {
        let look = ((LOOKAHEAD_MS * 0.001 * sr).round() as usize).max(8);
        let mut s = Safety {
            sr,
            dc_l: DcBlock::new(sr, 5.0),
            dc_r: DcBlock::new(sr, 5.0),
            hp_l: [Biquad::flat(), Biquad::flat()],
            hp_r: [Biquad::flat(), Biquad::flat()],
            speakers: Speakers::Headphones,
            level: Smooth::new(db_to_gain(-3.0), sr, 40.0),
            start: Smooth::new(0.0, sr, 180.0),
            mute: Smooth::new(1.0, sr, 8.0),
            duck: Smooth::new(1.0, sr, 30.0),
            ceiling: Smooth::new(db_to_gain(-6.0), sr, 30.0),
            fresh: true,
            look,
            dl_l: vec![0.0; look],
            dl_r: vec![0.0; look],
            req: vec![1.0; look + 1],
            env: 1.0,
            boxbuf: vec![1.0; look],
            box_sum: look as f64,
            pos: 0,
            rel: 1.0 - (-1.0 / (0.08 * sr)).exp(),
            reduction_db: 0.0,
            bad_samples: 0,
            clamped: 0,
        };
        s.set_speakers(Speakers::Small);
        s
    }

    /// The limiter holds every sample back exactly this long.
    pub fn latency_samples(&self) -> usize {
        self.look
    }

    pub fn set_speakers(&mut self, sp: Speakers) {
        if sp == self.speakers {
            return;
        }
        self.speakers = sp;
        let f = sp.low_cut();
        // a 4th-order Butterworth low cut (two sections), so the cut is steep and nothing rings
        for (i, q) in [0.5412f32, 1.3066].iter().enumerate() {
            self.hp_l[i].set_kind(self.sr, Kind::Highpass, f, *q, 0.0);
            self.hp_r[i].set_kind(self.sr, Kind::Highpass, f, *q, 0.0);
        }
    }

    /// The instrument's level (dB, capped at +6) and the ceiling (dB, held between -24 and -1).
    pub fn set_level(&mut self, level_db: f32, ceiling_db: f32) {
        let level = db_to_gain(level_db.clamp(-60.0, 6.0));
        let ceiling = db_to_gain(ceiling_db.clamp(MIN_CEILING_DB, MAX_CEILING_DB));
        if self.fresh {
            // (a lower ceiling than the default holds from the first sample, never glides down to it)
            self.fresh = false;
            self.level.jump(level);
            self.ceiling.jump(ceiling);
        } else {
            self.level.to(level);
            // down quickly (headphones just chosen), up gently
            if ceiling < self.ceiling.target() {
                self.ceiling.set_time(self.sr, 8.0);
            } else {
                self.ceiling.set_time(self.sr, 30.0);
            }
            self.ceiling.to(ceiling);
        }
    }

    /// The sound may come up now: a soft fade in over about half a second.
    pub fn open(&mut self) {
        self.start.set_time(self.sr, 180.0);
        self.start.to(1.0);
    }

    /// Silence at once: only for a stream already gone (an unplug, an error), where nothing more
    /// is heard anyway. A stop fades ([fade_out]).
    pub fn close(&mut self) {
        self.start.jump(0.0);
    }

    /// Down to silence over a few milliseconds, with no step: every stop, restart and change of
    /// output goes through this before the stream ends.
    pub fn fade_out(&mut self) {
        self.start.set_time(self.sr, 6.0);
        self.start.to(0.0);
    }

    /// The fade has reached silence.
    pub fn faded(&self) -> bool {
        self.start.target() < 0.5 && self.start.v < 1e-4
    }

    pub fn is_open(&self) -> bool {
        self.start.target() > 0.5
    }

    pub fn set_mute(&mut self, muted: bool) {
        self.mute.to(if muted { 0.0 } else { 1.0 });
    }

    /// The feedback guard's turn-down (1 = none).
    pub fn set_duck(&mut self, g: f32) {
        self.duck.to(g.clamp(0.0, 1.0));
    }

    /// The same, at once (a stream that starts while the guard holds a loop down).
    pub fn set_duck_now(&mut self, g: f32) {
        self.duck.jump(g.clamp(0.0, 1.0));
    }

    pub fn reset(&mut self) {
        self.dc_l.reset();
        self.dc_r.reset();
        for b in self.hp_l.iter_mut().chain(self.hp_r.iter_mut()) {
            b.reset();
        }
        self.dl_l.iter_mut().for_each(|v| *v = 0.0);
        self.dl_r.iter_mut().for_each(|v| *v = 0.0);
        self.req.iter_mut().for_each(|v| *v = 1.0);
        self.boxbuf.iter_mut().for_each(|v| *v = 1.0);
        self.box_sum = self.look as f64;
        self.env = 1.0;
        self.pos = 0;
    }

    /// One stereo sample through it all. The output is never louder than the ceiling.
    #[inline]
    pub fn run(&mut self, l: f32, r: f32) -> (f32, f32) {
        let (mut l, mut r) = (l, r);
        if !l.is_finite() || !r.is_finite() {
            self.bad_samples += 1;
            l = 0.0;
            r = 0.0;
        }
        // (far out of any sane range is a fault upstream: held, the limiter takes the rest)
        l = l.clamp(-64.0, 64.0);
        r = r.clamp(-64.0, 64.0);
        l = self.dc_l.run(l);
        r = self.dc_r.run(r);
        for b in self.hp_l.iter_mut() {
            l = b.run(l);
        }
        for b in self.hp_r.iter_mut() {
            r = b.run(r);
        }
        let g = self.level.tick() * self.start.tick() * self.mute.tick() * self.duck.tick();
        l *= g;
        r *= g;

        // ---- the look-ahead limiter (stereo-linked) ----
        let ceil = self.ceiling.tick();
        let peak = l.abs().max(r.abs());
        let need = if peak > ceil { ceil / peak } else { 1.0 };
        // the smallest gain any sample in the window needs
        let n = self.req.len();
        self.req[self.pos % n] = need;
        let mut hold = 1.0f32;
        for v in self.req.iter() {
            if *v < hold {
                hold = *v;
            }
        }
        // down at once, back up slowly
        self.env = if hold < self.env { hold } else { self.env + (hold - self.env) * self.rel };
        // averaged over the look-ahead, so the gain is already down when the peak comes out
        let bi = self.pos % self.look;
        self.box_sum += (self.env - self.boxbuf[bi]) as f64;
        self.boxbuf[bi] = self.env;
        let gain = ((self.box_sum / self.look as f64) as f32).min(1.0);
        // the delayed sample comes out now
        let di = self.pos % self.look;
        let (ol, or) = (self.dl_l[di], self.dl_r[di]);
        self.dl_l[di] = l;
        self.dl_r[di] = r;
        self.pos = self.pos.wrapping_add(1);
        // (the running sum is made fresh now and then, so rounding never builds up)
        if self.pos % 65_536 == 0 {
            self.box_sum = self.boxbuf.iter().map(|v| *v as f64).sum();
        }
        let mut yl = ol * gain;
        let mut yr = or * gain;
        self.reduction_db = gain_to_db(gain).min(0.0);
        // the last word: a hard stop exactly at the ceiling (never needed when all is well)
        let c = ceil * 1.0001;
        if yl.abs() > c || yr.abs() > c {
            self.clamped += 1;
            yl = yl.clamp(-c, c);
            yr = yr.clamp(-c, c);
        }
        (yl, yr)
    }
}

/// Hears a feedback loop (the instrument's input picking up its own output, as an iRig on a
/// headset jack can) by what makes it different from playing: the input keeps growing while the
/// limiter is already holding the output down. Played notes die away; a howl grows.
pub struct HowlGuard {
    hist: [f32; 160],
    n: usize,
    /// Time left at [hold_db], ms.
    hold_ms: f32,
    /// How deep the hold turns down, dB (deeper when the loop came back).
    hold_db: f32,
    /// After a hold: time left rising from [hold_db] to [cap_db], ms.
    ramp_ms: f32,
    /// The most let through after a hold that wasn't the first (dB, <= 0), held for
    /// [probation_ms] then eased back to 0 over its last 5 s.
    cap_db: f32,
    probation_ms: f32,
    /// Time since the level was last fully back, ms (a catch within 30 s of it is the loop again).
    since_ms: f32,
    /// Catches in a row, each within 30 s of the last one's end.
    strikes: u32,
    pinned: u32,
    /// How many times it has stepped in (for the panel's note).
    pub caught: u32,
}

/// What the guard knows, kept over a stream restart (an output change, a recovery) so a loop it
/// already knows is not let through at full level again.
#[derive(Clone, Copy, Debug, Default)]
pub struct HowlMemory {
    pub hold_ms: f32,
    pub hold_db: f32,
    pub ramp_ms: f32,
    pub cap_db: f32,
    pub probation_ms: f32,
    pub since_ms: f32,
    pub strikes: u32,
}

impl HowlGuard {
    pub fn new() -> Self {
        HowlGuard {
            hist: [-120.0; 160],
            n: 0,
            hold_ms: 0.0,
            hold_db: -24.0,
            ramp_ms: 0.0,
            cap_db: 0.0,
            probation_ms: 0.0,
            since_ms: 1.0e9,
            strikes: 0,
            pinned: 0,
            caught: 0,
        }
    }

    /// The hold, the cap and the strikes, for the next stream.
    pub fn memory(&self) -> HowlMemory {
        HowlMemory {
            hold_ms: self.hold_ms,
            hold_db: self.hold_db,
            ramp_ms: self.ramp_ms,
            cap_db: self.cap_db,
            probation_ms: self.probation_ms,
            since_ms: self.since_ms,
            strikes: self.strikes,
        }
    }

    /// Takes up where the last stream's guard was, [away_ms] later.
    pub fn recall(&mut self, m: HowlMemory, away_ms: f32) {
        let away = away_ms.max(0.0);
        self.hold_db = m.hold_db;
        self.cap_db = m.cap_db;
        self.strikes = m.strikes;
        self.hold_ms = (m.hold_ms - away).max(0.0);
        let mut left = (away - m.hold_ms).max(0.0);
        if m.hold_ms > 0.0 && self.hold_ms <= 0.0 {
            // the hold ran out while no stream played: rise from it as if it just had
            self.ramp_ms = 2000.0;
            left = 0.0;
        } else {
            self.ramp_ms = (m.ramp_ms - left).max(0.0);
            left = (left - m.ramp_ms).max(0.0);
        }
        self.probation_ms = if self.hold_ms > 0.0 || self.ramp_ms > 0.0 { m.probation_ms } else { (m.probation_ms - left).max(0.0) };
        self.since_ms = if self.hold_ms > 0.0 || self.ramp_ms > 0.0 || self.probation_ms > 0.0 { 0.0 } else { m.since_ms + away };
    }

    /// The turn-down it holds now, as a gain (for a stream starting in the middle of a hold).
    pub fn gain_now(&self) -> f32 {
        if self.hold_ms > 0.0 {
            return db_to_gain(self.hold_db);
        }
        let db = if self.ramp_ms > 0.0 {
            self.cap_db + (self.hold_db - self.cap_db) * (self.ramp_ms / 2000.0).clamp(0.0, 1.0)
        } else if self.probation_ms > 0.0 {
            if self.probation_ms <= 5000.0 { self.cap_db * (self.probation_ms / 5000.0) } else { self.cap_db }
        } else {
            0.0
        };
        db_to_gain(db)
    }

    /// The turn-down now, dB (<= 0), after a hold.
    fn after_db(&mut self) -> f32 {
        if self.ramp_ms > 0.0 {
            self.ramp_ms -= 10.0;
            let k = (self.ramp_ms / 2000.0).clamp(0.0, 1.0);
            return self.cap_db + (self.hold_db - self.cap_db) * k;
        }
        if self.probation_ms > 0.0 {
            self.probation_ms -= 10.0;
            return if self.probation_ms <= 5000.0 { self.cap_db * (self.probation_ms / 5000.0).max(0.0) } else { self.cap_db };
        }
        0.0
    }

    /// Fed every 10 ms with the input's loudness (dB), the limiter's turn-down (dB, <= 0) and how
    /// far the output's peak (before this guard's own turn-down) stayed under the ceiling (dB,
    /// >= 0). Returns the duck gain (1 = none).
    pub fn tick(&mut self, in_db: f32, limiter_db: f32, headroom_db: f32) -> f32 {
        let i = self.n % self.hist.len();
        self.hist[i] = in_db;
        self.n += 1;
        if self.hold_ms > 0.0 {
            self.hold_ms -= 10.0;
            if self.hold_ms <= 0.0 {
                self.ramp_ms = 2000.0;
            }
            self.pinned = 0;
            return db_to_gain(self.hold_db);
        }
        // the way back up (and the cap after a second catch): watched all the time, a loop that
        // returns while it rises is caught again
        let now_db = self.after_db();
        if now_db < -0.01 {
            self.since_ms = 0.0;
        } else {
            self.since_ms += 10.0;
            if self.since_ms >= 30_000.0 {
                self.strikes = 0;
            }
        }
        // (the output up at the top: the limiter holding it, or a fuzz's own ceiling near it)
        let hot = limiter_db < -3.0 || headroom_db < 6.0;
        if hot {
            self.pinned += 1;
        } else {
            self.pinned = 0;
        }
        if self.n < 110 {
            return db_to_gain(now_db);
        }
        // the last second: always loud, mostly growing, 6 dB more now than a second ago
        let at = |k: usize| self.hist[(self.n - 1 - k) % self.hist.len()];
        let now = at(0);
        let then = at(100);
        let mut up = 0;
        let mut loud = true;
        for k in 0..100 {
            if at(k) < -30.0 {
                loud = false;
                break;
            }
            if at(k) + 0.5 >= at(k + 1) {
                up += 1;
            }
        }
        let growing = loud && now - then > 6.0 && up >= 85 && (limiter_db < -2.0 || headroom_db < 3.0);
        // a howl that already reached the top: the input stands still, loud, for 1.5 s while the
        // output stays up there the whole time (a plucked string always dies away)
        let stuck = self.pinned >= 150 && {
            let (mut lo, mut hi) = (f32::MAX, f32::MIN);
            for k in 0..150 {
                lo = lo.min(at(k));
                hi = hi.max(at(k));
            }
            // (a quiet loop too: an iRig on a headset jack can sit at -45 dB in and still hold
            // the output at the top through a fuzz; a string never stands this still)
            lo > -60.0 && hi - lo < 1.0
        };
        if growing || stuck {
            self.caught += 1;
            // once: 5 s at -24 dB, then all the way back. Back within 30 s of that: the loop is
            // still there, 30 s at -40 dB, then 35 s no louder than -12 dB (-20 from the third
            // time on) before it eases back: a loop that needs the last 12 dB to ring dies there.
            self.strikes = if self.since_ms < 30_000.0 { self.strikes + 1 } else { 1 };
            let again = self.strikes >= 2;
            self.hold_db = if again { -40.0 } else { -24.0 };
            self.hold_ms = if again { 30_000.0 } else { 5000.0 };
            self.cap_db = match self.strikes {
                0 | 1 => 0.0,
                2 => -12.0,
                _ => -20.0,
            };
            self.probation_ms = if again { 35_000.0 } else { 0.0 };
            self.ramp_ms = 0.0;
            self.since_ms = 0.0;
            self.pinned = 0;
            return db_to_gain(self.hold_db);
        }
        db_to_gain(now_db)
    }

    /// Clears what it heard (a device change), not what it caught: a hold and its strikes stay.
    pub fn reset(&mut self) {
        let (caught, m) = (self.caught, self.memory());
        *self = HowlGuard::new();
        self.recall(m, 0.0);
        self.caught = caught;
    }
}

impl Default for HowlGuard {
    fn default() -> Self {
        Self::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn nothing_passes_the_ceiling() {
        let sr = 48_000.0;
        let mut s = Safety::new(sr);
        s.set_speakers(Speakers::Big);
        s.set_level(6.0, -6.0);
        s.open();
        let ceil = db_to_gain(-6.0);
        let mut worst = 0f32;
        let mut seed = 1u32;
        for i in 0..(sr as usize * 4) {
            seed = seed.wrapping_mul(1_103_515_245).wrapping_add(12_345);
            let noise = (seed >> 9) as f32 / (1u32 << 23) as f32 * 2.0 - 1.0;
            // bursts far over full scale, a square wave, then a sudden spike
            let x = if i % 9_600 < 300 { 40.0 * noise } else if i % 4_000 < 2_000 { 3.0 } else { -3.0 };
            let (l, r) = s.run(x, -x * 0.7);
            worst = worst.max(l.abs()).max(r.abs());
        }
        assert!(worst <= ceil * 1.0001, "peak {} over ceiling {}", worst, ceil);
        assert_eq!(s.clamped, 0, "the limiter alone must hold the ceiling");
    }

    #[test]
    fn broken_numbers_never_come_out() {
        let mut s = Safety::new(48_000.0);
        s.open();
        for i in 0..48_000 {
            let x = if i % 100 == 0 { f32::NAN } else if i % 333 == 0 { f32::INFINITY } else { 0.1 };
            let (l, r) = s.run(x, x);
            assert!(l.is_finite() && r.is_finite());
        }
        assert!(s.bad_samples > 0);
    }

    #[test]
    fn it_fades_in() {
        let sr = 48_000.0;
        let mut s = Safety::new(sr);
        s.set_level(0.0, -1.0);
        let tone = |i: usize| 0.5 * (2.0 * std::f32::consts::PI * 200.0 * i as f32 / sr).sin();
        // closed: silence
        for i in 0..4_800 {
            let (l, _) = s.run(tone(i), tone(i));
            assert!(l.abs() < 1e-6);
        }
        s.open();
        // the first 10 ms after opening stay far below the signal (no jump) ...
        let mut first = 0f32;
        for i in 4_800..5_280 {
            first = first.max(s.run(tone(i), tone(i)).0.abs());
        }
        assert!(first < 0.05, "{first}");
        // ... and a second later it is all there
        let mut later = 0f32;
        for i in 5_280..(5_280 + sr as usize) {
            let y = s.run(tone(i), tone(i)).0.abs();
            if i > 5_280 + 38_400 {
                later = later.max(y);
            }
        }
        assert!(later > 0.45, "{later}");
    }

    #[test]
    fn subsonic_is_cut_for_small_speakers() {
        let sr = 48_000.0;
        let mut s = Safety::new(sr);
        s.set_speakers(Speakers::Small);
        s.set_level(0.0, -1.0);
        s.open();
        let mut pk = 0f32;
        for i in 0..(sr as usize * 2) {
            let x = 0.3 * (2.0 * std::f32::consts::PI * 25.0 * i as f32 / sr).sin();
            let (l, _) = s.run(x, x);
            if i > sr as usize {
                pk = pk.max(l.abs());
            }
        }
        // 25 Hz into a 55 Hz 4th-order cut: about -27 dB
        assert!(pk < 0.3 * 0.06, "{pk}");
    }

    #[test]
    fn a_growing_howl_is_caught_and_playing_is_not() {
        let mut h = HowlGuard::new();
        // played notes: loud attacks that die away, over and over
        let mut ducked = false;
        for t in 0..1000 {
            let db = -10.0 - (t % 50) as f32 * 0.4;
            if h.tick(db, -3.0, 0.0) < 1.0 {
                ducked = true;
            }
        }
        assert!(!ducked, "playing was taken for feedback");
        // one long note that rings and rings (1 dB a second) with the output up at the top
        let mut h = HowlGuard::new();
        for t in 0..600 {
            let db = -12.0 - t as f32 * 0.01;
            assert!(h.tick(db, -4.0, 0.0) >= 1.0, "a long note was taken for feedback at {t}");
        }
        // a howl: steadily growing
        let mut h = HowlGuard::new();
        let mut caught_at = None;
        for t in 0..400 {
            let db = -28.0 + t as f32 * 0.08;
            if h.tick(db, -6.0, 0.0) < 1.0 && caught_at.is_none() {
                caught_at = Some(t);
            }
        }
        assert!(caught_at.is_some(), "the howl was not caught");
    }
}
