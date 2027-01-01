//! The chord and the key of the music playing (YouTube in the OS), as the music app (Röststudio's
//! jam tab) hears Spotify: a look every 220 ms at the last third of a second, spectral peaks
//! folded into a pitch-class profile (and one for the bass alone), held about a second for the
//! chord and half a minute for the key, then the best of 48 chord templates (major, minor,
//! augmented, flat-five), the key's own notes preferred, a new chord shown once two looks agree.
//!
//! Ported from the music app's `DSP.chromaFromSpectrum`, `DSP.liveChord` and `DSP.detectKey`
//! and its jam's `updateChord`, with its measured settings. One difference: the music is first
//! brought down to about 12 kHz (filtered, then every fourth sample), so the same third of a
//! second is a 4096-point look instead of 16 384 points, with the same 3 Hz between bins.

use std::f32::consts::PI;

use crate::dsp::{Biquad, Kind};

/// Look length at the reduced rate (340 ms at 12 kHz, as the music app's 16 384 at 48 kHz).
pub const LOOK: usize = 4096;
/// Major and natural minor, from the root.
const MAJOR: [u8; 7] = [0, 2, 4, 5, 7, 9, 11];
const MINOR: [u8; 7] = [0, 2, 3, 5, 7, 8, 10];
/// Krumhansl-Schmuckler key profiles.
const KS_MAJ: [f32; 12] = [6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88];
const KS_MIN: [f32; 12] = [6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17];
/// The music app's measured chord settings: how much clearer an augmented or flat-five chord
/// must be than a plain one, the cost of each tone outside the key, how much a non-root bass
/// note counts.
const EXT_PEN: f32 = 0.03;
const KEY_PEN: f32 = 0.12;
const BASS_ANY: f32 = 0.7;
/// The analyser's smoothing between looks (Web Audio's smoothingTimeConstant).
const SMOOTH: f32 = 0.6;

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum Quality {
    #[default]
    Major = 0,
    Minor = 1,
    Aug = 2,
    FlatFive = 3,
}

impl Quality {
    fn intervals(self) -> &'static [u8] {
        match self {
            Quality::Major => &[0, 4, 7],
            Quality::Minor => &[0, 3, 7],
            Quality::Aug => &[0, 4, 8],
            Quality::FlatFive => &[0, 4, 6],
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Chord {
    pub root: u8,
    pub q: Quality,
    pub score: f32,
    pub margin: f32,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Key {
    pub root: u8,
    pub minor: bool,
}

struct Template {
    root: u8,
    q: Quality,
    v: [f32; 12],
    tones: [u8; 3],
    ext: bool,
}

fn templates() -> Vec<Template> {
    let mut t = Vec::with_capacity(48);
    for r in 0..12u8 {
        for q in [Quality::Major, Quality::Minor, Quality::Aug, Quality::FlatFive] {
            let mut v = [0f32; 12];
            let mut tones = [0u8; 3];
            for (i, iv) in q.intervals().iter().enumerate() {
                let p = (r + iv) % 12;
                tones[i] = p;
                v[p as usize] = if i == 0 { 1.15 } else { 1.0 };
            }
            // (a weak leak of the fifth's harmonic helps real recordings)
            if matches!(q, Quality::Major | Quality::Minor) {
                v[((r + 7) % 12) as usize] += 0.1;
            }
            t.push(Template { root: r, q, v, tones, ext: !matches!(q, Quality::Major | Quality::Minor) });
        }
    }
    t
}

/// Pearson correlation of two profiles.
fn corr(a: &[f32; 12], b: &[f32; 12]) -> f32 {
    let ma = a.iter().sum::<f32>() / 12.0;
    let mb = b.iter().sum::<f32>() / 12.0;
    let (mut s, mut sa, mut sb) = (0f32, 0f32, 0f32);
    for i in 0..12 {
        let x = a[i] - ma;
        let y = b[i] - mb;
        s += x * y;
        sa += x * x;
        sb += y * y;
    }
    s / (sa * sb + 1e-12).sqrt()
}

/// The keys from best to worst for a pitch-class profile (Krumhansl-Schmuckler).
pub fn detect_key(profile: &[f32; 12]) -> Key {
    let mut best = (f32::MIN, Key { root: 0, minor: false });
    for r in 0..12usize {
        for (minor, prof) in [(false, &KS_MAJ), (true, &KS_MIN)] {
            let mut rot = [0f32; 12];
            for (i, v) in rot.iter_mut().enumerate() {
                *v = prof[(i + 12 - r) % 12];
            }
            let s = corr(profile, &rot);
            if s > best.0 {
                best = (s, Key { root: r as u8, minor });
            }
        }
    }
    best.1
}

/// The notes that belong to a key (minor: also the raised 6th and 7th).
pub fn key_tones(k: Key) -> [bool; 12] {
    let mut s = [false; 12];
    for iv in if k.minor { MINOR } else { MAJOR } {
        s[((k.root + iv) % 12) as usize] = true;
    }
    if k.minor {
        s[((k.root + 9) % 12) as usize] = true;
        s[((k.root + 11) % 12) as usize] = true;
    }
    s
}

/// The chord of one moment from a chroma `v` and a bass chroma `bs` (the music app's liveChord).
fn live_chord(tpl: &[Template], v: &[f32; 12], bs: &[f32; 12], key: Option<Key>) -> Option<Chord> {
    let in_key = key.map(key_tones);
    let vmax = v.iter().cloned().fold(0f32, f32::max);
    let bmax = bs.iter().cloned().fold(0f32, f32::max);
    if vmax <= 0.0 {
        return None;
    }
    let mut best: Option<Chord> = None;
    let mut second = f32::MIN;
    for t in tpl {
        let mut sc = corr(v, &t.v);
        for &p in &t.tones {
            if v[p as usize] < 0.14 * vmax {
                sc -= 0.14;
            }
        }
        if bmax > 0.0 {
            let mut bo = 0f32;
            for &p in &t.tones {
                if p != t.root {
                    bo = bo.max(bs[p as usize]);
                }
            }
            sc += 0.12 * bs[t.root as usize].max(BASS_ANY * bo) / bmax - 0.04;
        }
        if t.ext {
            sc -= EXT_PEN;
        }
        if let Some(k) = &in_key {
            for &p in &t.tones {
                if !k[p as usize] {
                    sc -= KEY_PEN;
                }
            }
        }
        match best {
            Some(b) if sc <= b.score => {
                if sc > second {
                    second = sc;
                }
            }
            _ => {
                if let Some(b) = best {
                    second = second.max(b.score);
                }
                best = Some(Chord { root: t.root, q: t.q, score: sc, margin: 0.0 });
            }
        }
    }
    best.map(|mut b| {
        b.margin = b.score - second;
        b
    })
}

/// In-place radix-2 FFT (re, im), n a power of two.
fn fft(re: &mut [f32], im: &mut [f32], cos: &[f32], sin: &[f32]) {
    let n = re.len();
    let mut j = 0usize;
    for i in 1..n {
        let mut bit = n >> 1;
        while j & bit != 0 {
            j ^= bit;
            bit >>= 1;
        }
        j |= bit;
        if i < j {
            re.swap(i, j);
            im.swap(i, j);
        }
    }
    let mut len = 2;
    while len <= n {
        let step = n / len;
        for s in (0..n).step_by(len) {
            for k in 0..len / 2 {
                let (wr, wi) = (cos[k * step], -sin[k * step]);
                let a = s + k;
                let b = a + len / 2;
                let xr = re[b] * wr - im[b] * wi;
                let xi = re[b] * wi + im[b] * wr;
                re[b] = re[a] - xr;
                im[b] = im[a] - xi;
                re[a] += xr;
                im[a] += xi;
            }
        }
        len <<= 1;
    }
}

/// What a look found.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct SongLook {
    pub chord: Option<Chord>,
    pub key: Option<Key>,
    /// How much clear music there is (0 = none).
    pub energy: f32,
    /// Whether music came in the last 1.5 s.
    pub alive: bool,
    /// The chords before this one, oldest first: (root, quality), the first `recent_n`.
    pub recent: [(u8, Quality); 3],
    pub recent_n: u8,
    /// How far the music has come, in seconds of the music itself, as it was fed.
    pub at_s: f32,
    /// Where in the music the chord now began ([CHORD_LATE] taken out).
    pub began_s: f32,
}

/// How long after a chord has begun in the music the ear says so: about a second of memory and two
/// looks that agree (measured on the demo song, `the_ear_knows_when_a_chord_began`).
const CHORD_LATE: f32 = 0.90;

/// A chord kept in the chords before only once it held this many looks (0.66 s): the ear between
/// two chords, a passing note, is not one of them.
const HIST_LOOKS: u32 = 3;
/// A new key only once it has won this many looks in a row (8 s): C major and A minor share
/// their notes, and an A minor bar in a C major song must not turn the whole song's names.
const KEY_LOOKS: u32 = 36;
/// The first key of a song waits for this many looks in a row saying it (3 s): the very first
/// look hears one chord, and its key was said at once.
const FIRST_KEY_LOOKS: u32 = 14;

/// The ear on the music: fed the music's samples as it plays, looked at every 220 ms.
pub struct SongEar {
    in_sr: f32,
    dec: usize,
    lp: [Biquad; 2],
    dec_n: usize,
    ring: Vec<f32>,
    w: usize,
    filled: usize,
    win: Vec<f32>,
    cos: Vec<f32>,
    sin: Vec<f32>,
    re: Vec<f32>,
    im: Vec<f32>,
    smooth: Vec<f32>,
    db: Vec<f32>,
    tpl: Vec<Template>,
    chroma: [f32; 12],
    bass: [f32; 12],
    key_prof: [f32; 12],
    energy: f32,
    key: Option<Key>,
    chord: Option<Chord>,
    cand: Option<Chord>,
    cand_n: u32,
    /// The key that would come in, and for how many looks it has won.
    key_cand: Option<Key>,
    key_cand_n: u32,
    /// The chords before ([SongLook::recent]); the chord heard last (kept through a quiet bar)
    /// and for how many looks.
    recent: [(u8, Quality); 3],
    recent_n: u8,
    hist_held: Option<(u8, Quality)>,
    hist_looks: u32,
    /// Looks since a sample that wasn't silence came in.
    quiet_looks: u32,
    heard: bool,
    /// Looks by itself every 220 ms of the music fed (the OS: never late because the screen is busy).
    pub auto: bool,
    since: usize,
    last: SongLook,
    /// The music's samples fed in all (at the look rate): how far the music has come.
    pub fed: u64,
    /// [fed] as the chord now was first heard.
    began: u64,
}

impl SongEar {
    pub fn new() -> SongEar {
        let win = (0..LOOK).map(|i| {
            // Web Audio's analyser window: Blackman (alpha 0.16)
            let x = i as f32 / LOOK as f32;
            0.42 - 0.5 * (2.0 * PI * x).cos() + 0.08 * (4.0 * PI * x).cos()
        });
        let mut e = SongEar {
            in_sr: 48_000.0,
            dec: 4,
            lp: [Biquad::new(Kind::Lowpass, 48_000.0, 4_800.0, 0.5412, 0.0), Biquad::new(Kind::Lowpass, 48_000.0, 4_800.0, 1.3066, 0.0)],
            dec_n: 0,
            ring: vec![0.0; LOOK],
            w: 0,
            filled: 0,
            win: win.collect(),
            cos: (0..LOOK / 2).map(|k| (2.0 * PI * k as f32 / LOOK as f32).cos()).collect(),
            sin: (0..LOOK / 2).map(|k| (2.0 * PI * k as f32 / LOOK as f32).sin()).collect(),
            re: vec![0.0; LOOK],
            im: vec![0.0; LOOK],
            smooth: vec![0.0; LOOK / 2],
            db: vec![0.0; LOOK / 2],
            tpl: templates(),
            chroma: [0.0; 12],
            bass: [0.0; 12],
            key_prof: [0.0; 12],
            energy: 0.0,
            key: None,
            chord: None,
            cand: None,
            cand_n: 0,
            key_cand: None,
            key_cand_n: 0,
            recent: [(0, Quality::Major); 3],
            recent_n: 0,
            hist_held: None,
            hist_looks: 0,
            quiet_looks: 99,
            heard: false,
            auto: false,
            since: 0,
            last: SongLook::default(),
            fed: 0,
            began: 0,
        };
        e.set_rate(48_000.0);
        e
    }

    /// The music's own rate (44.1 or 48 kHz): brought down to about 12 kHz.
    fn set_rate(&mut self, sr: f32) {
        self.in_sr = sr.clamp(8_000.0, 192_000.0);
        self.dec = ((self.in_sr / 12_000.0).round() as usize).max(1);
        let cut = 0.4 * self.in_sr / self.dec as f32;
        self.lp = [
            Biquad::new(Kind::Lowpass, self.in_sr, cut, 0.5412, 0.0),
            Biquad::new(Kind::Lowpass, self.in_sr, cut, 1.3066, 0.0),
        ];
        self.dec_n = 0;
    }

    /// The rate the looks are at.
    pub fn look_rate(&self) -> f32 {
        self.in_sr / self.dec as f32
    }

    /// The chords turned off for a moment: what was heard goes, the song's key stays (the same
    /// song most likely goes on; a new one changes the key in its own time).
    pub fn forget_chords(&mut self) {
        let (key, prof) = (self.key, self.key_prof);
        self.reset();
        self.key = key;
        self.key_prof = prof;
    }

    /// Starts over (another song, the music stopped): nothing kept, the key too.
    pub fn reset(&mut self) {
        self.ring.iter_mut().for_each(|v| *v = 0.0);
        self.smooth.iter_mut().for_each(|v| *v = 0.0);
        self.w = 0;
        self.filled = 0;
        self.chroma = [0.0; 12];
        self.bass = [0.0; 12];
        self.key_prof = [0.0; 12];
        self.energy = 0.0;
        self.key = None;
        self.chord = None;
        self.cand = None;
        self.cand_n = 0;
        self.key_cand = None;
        self.key_cand_n = 0;
        self.recent_n = 0;
        self.hist_held = None;
        self.hist_looks = 0;
        self.quiet_looks = 99;
        self.since = 0;
        self.last = SongLook::default();
        for b in self.lp.iter_mut() {
            b.reset();
        }
    }

    /// What the last look found (with [auto] on, the looks the music itself paced).
    pub fn latest(&self) -> SongLook {
        self.last
    }

    /// Music in: `frames` frames of `ch` interleaved channels at `sr`, as `get(i)` gives sample i.
    pub fn feed_with(&mut self, sr: f32, ch: usize, frames: usize, get: impl Fn(usize) -> f32) {
        if (sr - self.in_sr).abs() > 1.0 {
            self.set_rate(sr);
        }
        let ch = ch.max(1);
        let norm = 1.0 / ch as f32;
        for f in 0..frames {
            let mut x = 0f32;
            for c in 0..ch {
                x += get(f * ch + c);
            }
            let x = if x.is_finite() { x * norm } else { 0.0 };
            if x != 0.0 {
                self.heard = true;
            }
            let y0 = self.lp[0].run(x);
            let y = self.lp[1].run(y0);
            self.dec_n += 1;
            if self.dec_n >= self.dec {
                self.dec_n = 0;
                self.ring[self.w] = y;
                self.w = (self.w + 1) % LOOK;
                self.filled = (self.filled + 1).min(LOOK);
                self.fed += 1;
                if self.auto {
                    self.since += 1;
                    if self.since as f32 >= 0.22 * self.look_rate() {
                        self.since = 0;
                        self.last = self.look();
                    }
                }
            }
        }
    }

    pub fn feed_f32(&mut self, sr: f32, ch: usize, data: &[f32]) {
        let frames = data.len() / ch.max(1);
        self.feed_with(sr, ch, frames, |i| data[i]);
    }

    pub fn feed_i16(&mut self, sr: f32, ch: usize, data: &[i16]) {
        let frames = data.len() / ch.max(1);
        self.feed_with(sr, ch, frames, |i| data[i] as f32 / 32_768.0);
    }

    /// One look (every 220 ms, as the music app): the spectrum's peaks, the chord, the key.
    pub fn look(&mut self) -> SongLook {
        if self.heard {
            self.quiet_looks = 0;
            self.heard = false;
        } else {
            self.quiet_looks = self.quiet_looks.saturating_add(1);
        }
        // (1.5 s with nothing but silence: no chord)
        let alive = self.quiet_looks < 7;
        if self.filled < LOOK / 2 {
            // (the key kept over the chords off and on stays said while the ear fills again)
            return SongLook { alive, key: self.key, ..Default::default() };
        }
        // the last LOOK samples, windowed
        for i in 0..LOOK {
            self.re[i] = self.ring[(self.w + i) % LOOK] * self.win[i];
            self.im[i] = 0.0;
        }
        fft(&mut self.re, &mut self.im, &self.cos, &self.sin);
        let n = LOOK as f32;
        for k in 0..LOOK / 2 {
            let m = (self.re[k] * self.re[k] + self.im[k] * self.im[k]).sqrt() / n;
            self.smooth[k] = SMOOTH * self.smooth[k] + (1.0 - SMOOTH) * m;
            self.db[k] = 20.0 * self.smooth[k].max(1e-20).log10();
        }
        let (v, bs, e) = chroma_from_spectrum(&self.db, self.look_rate(), LOOK);
        self.energy = self.energy * 0.6 + e * 0.4;
        // about a second of memory for the chord, half a minute for the key
        for p in 0..12 {
            self.chroma[p] = self.chroma[p] * 0.75 + v[p] * 0.25;
            self.bass[p] = self.bass[p] * 0.75 + bs[p] * 0.25;
            self.key_prof[p] = self.key_prof[p] * 0.993 + v[p] * 0.007 + bs[p] * 0.004;
        }
        if self.key_prof.iter().sum::<f32>() > 0.05 {
            let k = detect_key(&self.key_prof);
            match self.key {
                None => {
                    if self.key_cand == Some(k) {
                        self.key_cand_n += 1;
                    } else {
                        self.key_cand = Some(k);
                        self.key_cand_n = 1;
                    }
                    if self.key_cand_n >= FIRST_KEY_LOOKS {
                        self.key = Some(k);
                        self.key_cand = None;
                    }
                }
                Some(now) if now == k => self.key_cand = None,
                Some(_) => {
                    if self.key_cand == Some(k) {
                        self.key_cand_n += 1;
                    } else {
                        self.key_cand = Some(k);
                        self.key_cand_n = 1;
                    }
                    if self.key_cand_n >= KEY_LOOKS {
                        self.key = Some(k);
                        self.key_cand = None;
                    }
                }
            }
        }
        if !alive || e < 1e-3 {
            self.chord = None;
            self.cand = None;
            return self.said();
        }
        let was = self.chord.map(|c| (c.root, c.q));
        if let Some(ch) = live_chord(&self.tpl, &self.chroma, &self.bass, self.key) {
            // a new chord once it holds for two looks (no flicker)
            let same = |x: &Option<Chord>| x.map_or(false, |x| x.root == ch.root && x.q == ch.q);
            if same(&self.chord) {
                if let Some(c) = self.chord.as_mut() {
                    c.margin = ch.margin;
                }
                self.cand = None;
            } else if same(&self.cand) {
                self.cand_n += 1;
                if self.cand_n >= 2 || self.chord.is_none() {
                    self.chord = Some(ch);
                    self.cand = None;
                }
            } else {
                self.cand = Some(ch);
                self.cand_n = 1;
                if self.chord.is_none() {
                    self.chord = Some(ch);
                }
            }
        }
        if self.chord.map(|c| (c.root, c.q)) != was {
            self.began = self.fed;
        }
        self.remember();
        let mut l = self.said();
        l.alive = alive;
        l
    }

    /// The chords before: the chord heard last goes in once another takes its place, if it held
    /// [HIST_LOOKS]; back to the chord before after a moment's other, that one comes out again.
    /// Never the chord now as the last of them.
    fn remember(&mut self) {
        let Some(c) = self.chord.map(|c| (c.root, c.q)) else { return };
        match self.hist_held {
            Some(was) if was != c => {
                let n = self.recent_n as usize;
                let last = if n > 0 { Some(self.recent[n - 1]) } else { None };
                if self.hist_looks >= HIST_LOOKS {
                    if last != Some(was) {
                        if n == 3 {
                            self.recent.rotate_left(1);
                            self.recent[2] = was;
                        } else {
                            self.recent[n] = was;
                            self.recent_n += 1;
                        }
                    }
                } else if last == Some(c) {
                    self.recent_n -= 1;
                }
                self.hist_held = Some(c);
                self.hist_looks = 1;
            }
            Some(_) => self.hist_looks += 1,
            None => {
                self.hist_held = Some(c);
                self.hist_looks = 1;
            }
        }
    }

    fn said(&self) -> SongLook {
        SongLook {
            chord: self.chord,
            key: self.key,
            energy: self.energy,
            alive: self.quiet_looks < 7,
            recent: self.recent,
            recent_n: self.recent_n,
            at_s: self.fed as f32 / self.look_rate(),
            began_s: (self.began as f32 / self.look_rate() - CHORD_LATE).max(0.0),
        }
    }
}

impl Default for SongEar {
    fn default() -> Self {
        Self::new()
    }
}

/// A moment's pitch-class profile from a spectrum in dB: its peaks only (90 Hz to 2 kHz), and the
/// bass's alone (under 260 Hz); with how much of it there is.
pub fn chroma_from_spectrum(db: &[f32], sr: f32, size: usize) -> ([f32; 12], [f32; 12], f32) {
    let mut v = [0f32; 12];
    let mut bs = [0f32; 12];
    let bin = sr / size as f32;
    let lo = ((35.0 / bin).floor() as usize).max(2);
    let hi = ((2000.0 / bin).ceil() as usize).min(db.len().saturating_sub(2));
    if hi <= lo + 2 {
        return (v, bs, 0.0);
    }
    let mx = db[lo..=hi].iter().cloned().fold(f32::MIN, f32::max);
    if !mx.is_finite() || mx < -100.0 {
        return (v, bs, 0.0);
    }
    let mut energy = 0f32;
    for k in lo + 1..hi {
        let (a, m0, c) = (db[k - 1], db[k], db[k + 1]);
        if m0 < mx - 45.0 || m0 <= a || m0 < c {
            continue;
        }
        let den = a - 2.0 * m0 + c;
        let dp = if den < 0.0 { 0.5 * (a - c) / den } else { 0.0 };
        let f = (k as f32 + dp) * bin;
        let mm = 69.0 + 12.0 * (f / 440.0).log2();
        let rr = mm.round();
        let w0 = (1.0 - (mm - rr).abs() * 2.5).max(0.0);
        if w0 <= 0.0 {
            continue;
        }
        let lin = 10f32.powf((m0 - mx) / 20.0);
        energy += lin;
        let p = (rr as i32).rem_euclid(12) as usize;
        if f >= 90.0 {
            v[p] += w0 * lin;
        }
        if f < 260.0 {
            bs[p] += w0 * lin;
        }
    }
    (v, bs, energy)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_key_of_a_c_major_profile_is_c_major() {
        let mut p = [0f32; 12];
        for (i, v) in KS_MAJ.iter().enumerate() {
            p[i] = *v;
        }
        assert_eq!(detect_key(&p), Key { root: 0, minor: false });
        let mut m = [0f32; 12];
        for (i, v) in KS_MIN.iter().enumerate() {
            m[(i + 9) % 12] = *v;
        }
        assert_eq!(detect_key(&m), Key { root: 9, minor: true });
    }

    #[test]
    fn the_demo_song_keeps_its_key_and_the_chords_before_it() {
        // C, Am, F, G, two seconds each: the key stays C major through the A minor bars, and the
        // chords before are always the three before the chord now, in the loop's order
        let sr = 48_000.0;
        let mut demo = SongDemo::new(sr);
        let mut ear = SongEar::new();
        let mut buf = vec![0f32; 480];
        let order = [(0u8, Quality::Major), (9, Quality::Minor), (5, Quality::Major), (7, Quality::Major)];
        let mut t = 0.0f32;
        let mut next = 0.22f32;
        let mut checked = 0;
        while t < 40.0 {
            demo.fill(&mut buf);
            ear.feed_f32(sr, 1, &buf);
            t += 0.01;
            if t < next {
                continue;
            }
            next += 0.22;
            let l = ear.look();
            if t > 5.0 {
                assert_eq!(l.key, Some(Key { root: 0, minor: false }), "key at {t}");
            }
            let Some(c) = l.chord else { continue };
            let i = order.iter().position(|o| *o == (c.root, c.q)).expect("a chord of the song");
            if t > 10.0 {
                assert_eq!(l.recent_n, 3, "at {t}");
                for k in 0..3 {
                    assert_eq!(l.recent[k], order[(i + 1 + k) % 4], "chords before at {t}");
                }
                checked += 1;
            }
        }
        assert!(checked > 100);
    }

    #[test]
    fn the_chords_off_and_on_keep_the_songs_key() {
        // C, Am, F, G heard 12 s (C major), the chords off for a moment, on again in the A minor
        // bar: the key is still C major, and the chords before start afresh
        let sr = 48_000.0;
        let mut demo = SongDemo::new(sr);
        let mut ear = SongEar::new();
        let mut buf = vec![0f32; 480];
        let mut t = 0.0f32;
        let mut next = 0.22f32;
        fn run(ear: &mut SongEar, demo: &mut SongDemo, buf: &mut [f32], until: f32, t: &mut f32, next: &mut f32, check: bool) {
            while *t < until {
                demo.fill(buf);
                ear.feed_f32(48_000.0, 1, buf);
                *t += 0.01;
                if *t < *next {
                    continue;
                }
                *next += 0.22;
                let l = ear.look();
                if check {
                    assert_eq!(l.key, Some(Key { root: 0, minor: false }), "key at {t}");
                }
            }
        }
        run(&mut ear, &mut demo, &mut buf, 12.0, &mut t, &mut next, false);
        assert_eq!(ear.look().key, Some(Key { root: 0, minor: false }));
        ear.forget_chords();
        assert_eq!(ear.look().recent_n, 0);
        // (off 2.6 s: the song goes on unheard, into its A minor bar)
        for _ in 0..260 {
            demo.fill(&mut buf);
        }
        run(&mut ear, &mut demo, &mut buf, 40.0, &mut t, &mut next, true);
    }

    #[test]
    fn a_moment_of_another_chord_leaves_no_trace() {
        let mut ear = SongEar::new();
        let c = |r: u8, q: Quality| Some(Chord { root: r, q, score: 1.0, margin: 1.0 });
        for (ch, n) in [(c(0, Quality::Major), 9), (c(9, Quality::Minor), 9), (c(0, Quality::Major), 1), (c(9, Quality::Minor), 5), (c(5, Quality::Major), 4)] {
            for _ in 0..n {
                ear.chord = ch;
                ear.remember();
            }
        }
        // C, Am (a flash of C between) then F: C · Am before F
        assert_eq!(ear.recent_n, 2);
        assert_eq!(&ear.recent[..2], &[(0, Quality::Major), (9, Quality::Minor)]);
    }

    #[test]
    fn the_ear_knows_when_a_chord_began() {
        // (the line under the record lights the next root on the song's own beat: a chord's start
        // is found again within a fifth of a second, whatever the song's tempo)
        let sr = 48_000.0;
        let mut demo = SongDemo::new(sr);
        let mut ear = SongEar::new();
        let mut buf = vec![0f32; 480];
        let (mut t, mut next, mut was, mut off) = (0.0f32, 0.22f32, None, Vec::new());
        while t < 60.0 {
            demo.fill(&mut buf);
            ear.feed_f32(sr, 1, &buf);
            t += 0.01;
            if t < next {
                continue;
            }
            next += 0.22;
            let l = ear.look();
            let now = l.chord.map(|c| (c.root, c.q));
            if now != was && t > 6.0 {
                off.push(l.began_s - (l.began_s / 2.0).round() * 2.0);
                assert!((l.at_s - t).abs() < 0.02, "the music's clock {} at {t}", l.at_s);
            }
            was = now;
        }
        let mean = off.iter().sum::<f32>() / off.len() as f32;
        eprintln!("{} changes, off by {mean:.3} s on the mean: {off:.2?}", off.len());
        assert!(off.len() > 20 && mean.abs() < 0.08 && off.iter().all(|o| o.abs() < 0.24), "{mean} {off:?}");
    }

    #[test]
    fn a_clean_triad_profile_is_its_chord() {
        let tpl = templates();
        let mut v = [0f32; 12];
        v[9] = 1.0;
        v[0] = 0.9;
        v[4] = 0.8;
        let mut bs = [0f32; 12];
        bs[9] = 1.0;
        let c = live_chord(&tpl, &v, &bs, None).unwrap();
        assert_eq!((c.root, c.q), (9, Quality::Minor));
    }
}

/// A song to show the chord view with where no music plays (the emulator in CI): C, Am, F and G
/// on a soft electric piano over a bass, two seconds each, round and round. Heard by the ear
/// only, never played out.
pub struct SongDemo {
    sr: f32,
    n: u64,
}

impl SongDemo {
    /// (root midi, minor) of each chord.
    pub const CHORDS: [(f32, bool); 4] = [(60.0, false), (57.0, true), (53.0, false), (55.0, false)];
    pub const SECS: f32 = 2.0;

    pub fn new(sr: f32) -> SongDemo {
        SongDemo { sr, n: 0 }
    }

    fn voice(f0: f32, t: f32, harmonics: usize, sr: f32) -> f32 {
        let mut x = 0.0;
        for h in 1..=harmonics {
            let f = f0 * h as f32;
            if f > sr * 0.45 {
                break;
            }
            x += (2.0 * PI * f * t).sin() / (h as f32).powf(1.3);
        }
        x
    }

    /// The next `out.len()` samples (mono).
    pub fn fill(&mut self, out: &mut [f32]) {
        let len = (Self::SECS * self.sr) as u64;
        for o in out.iter_mut() {
            let k = self.n / len;
            let (root, minor) = Self::CHORDS[(k % 4) as usize];
            let t = (self.n % len) as f32 / self.sr;
            let env = (-t * 1.2).exp() * (1.0 - (-t * 200.0).exp());
            let mut x = 0.0;
            for iv in [0.0, if minor { 3.0 } else { 4.0 }, 7.0] {
                x += 0.12 * Self::voice(440.0 * 2f32.powf((root + iv - 69.0) / 12.0), t, 8, self.sr);
            }
            // the bass on the root, twice a chord
            let tb = t % (Self::SECS / 2.0);
            let envb = (-tb * 1.5).exp() * (1.0 - (-tb * 300.0).exp());
            x = x * env + 0.25 * envb * Self::voice(440.0 * 2f32.powf((root - 24.0 - 69.0) / 12.0), tb, 5, self.sr);
            *o = x * 0.5;
            self.n += 1;
        }
    }
}
