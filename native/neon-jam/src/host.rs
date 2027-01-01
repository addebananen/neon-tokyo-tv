//! What the app holds on to: the shared settings and readings, the stand-in driver, the tuner's
//! pitch search. The AAudio driver joins it on Android (jni_api.rs).

use std::sync::{Arc, Mutex};

use std::sync::atomic::{AtomicBool, Ordering};

use crate::chords::{SongDemo, SongEar, SongLook};
use crate::engine::{Shared, SCOPE_DECIMATE};
use crate::pitch::{midi_of, Pitch};
use crate::rig::tone_curve;
use crate::sim::Sim;

/// The tuner looks at this much of the input (2048 samples at 12 kHz: 170 ms, five cycles of
/// the low B).
pub const TUNER_WINDOW: usize = 2048;

pub struct Host {
    pub shared: Arc<Shared>,
    /// The demo's own clock, when it runs (started and stopped from the app's one engine thread,
    /// read from any).
    sim: Mutex<Option<Sim>>,
    tuner: Mutex<(Pitch, Vec<f32>)>,
    /// The chord view's ear on the music (YouTube's samples come in on its player's thread).
    song: Arc<Mutex<SongEar>>,
    /// When music last came in (none for 1.5 s: no chord, the music has stopped).
    song_fed_at: Arc<Mutex<Option<std::time::Instant>>>,
    song_demo: Mutex<Option<(Arc<AtomicBool>, std::thread::JoinHandle<()>)>>,
}

/// A pluck's note is clear from this clarity on.
pub const PLUCK_CLEAR: f32 = 0.88;

/// What [Host::pluck_pitch] made of a pluck.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct PluckReading {
    /// 1 its note was heard (hz, midi), 0 not yet (too little played since), -1 no clear note
    /// before the next pluck or 450 ms (a muted or ghost note: it still counts for timing).
    pub status: i32,
    pub hz: f32,
    pub midi: f32,
    pub clarity: f32,
}

/// One look of the tuner.
#[derive(Clone, Copy, Debug, Default)]
pub struct TunerReading {
    pub hz: f32,
    pub midi: f32,
    pub clarity: f32,
    pub rms: f32,
}

impl Host {
    pub fn new() -> Self {
        Host {
            shared: Shared::new(),
            sim: Mutex::new(None),
            tuner: Mutex::new((Pitch::new(TUNER_WINDOW), vec![0.0; TUNER_WINDOW])),
            song: Arc::new(Mutex::new({
                // (it looks as the music comes in: on YouTube's thread, paced by the music itself)
                let mut e = SongEar::new();
                e.auto = true;
                e
            })),
            song_fed_at: Arc::new(Mutex::new(None)),
            song_demo: Mutex::new(None),
        }
    }

    pub fn start_sim(&self, sr: f32) {
        let mut g = self.sim.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(mut s) = g.take() {
            s.stop();
        }
        *g = Some(Sim::start(self.shared.clone(), sr));
    }

    pub fn stop_sim(&self) {
        let old = self.sim.lock().unwrap_or_else(|e| e.into_inner()).take();
        if let Some(mut s) = old {
            s.stop();
        }
    }

    pub fn simulating(&self) -> bool {
        self.sim.lock().map(|g| g.is_some()).unwrap_or(false)
    }

    /// The note sounding now, if any (hz 0 when none). Bass and guitar: 28 Hz to 1.4 kHz.
    pub fn tuner(&self, min_hz: f32, max_hz: f32) -> TunerReading {
        let mut g = self.tuner.lock().unwrap_or_else(|e| e.into_inner());
        let (pitch, buf) = &mut *g;
        self.shared.scope.latest(buf);
        let rate = self.shared.sample_rate() / SCOPE_DECIMATE as f32;
        let (rd, rms) = pitch.detect(buf, rate, min_hz.max(20.0), max_hz.min(rate * 0.4));
        match rd {
            Some(r) => TunerReading { hz: r.hz, midi: midi_of(r.hz), clarity: r.clarity, rms },
            None => TunerReading { hz: 0.0, midi: 0.0, clarity: 0.0, rms },
        }
    }

    /// The note of the pluck that started at engine frame `onset`, from what rang after it only:
    /// looks of two and a half cycles of `min_hz` from 15 ms after it (past the attack), 20 ms
    /// apart, until two in a row agree on the note. Read from the kept history, so the answer is
    /// the same however late it is asked (a slow frame loses nothing), and never from past the
    /// next pluck. A look is only taken once 18 ms more have been played than it needs, so a
    /// pluck in that time is already known (a start is said 6 ms after it, and a burst later).
    pub fn pluck_pitch(&self, onset: u64, min_hz: f32, max_hz: f32) -> PluckReading {
        let sr = self.shared.sample_rate();
        let dec = SCOPE_DECIMATE as u64;
        let rate = sr / SCOPE_DECIMATE as f32;
        let lo = min_hz.max(20.0);
        let hi = max_hz.min(rate * 0.4);
        let need = (((2.5 * rate / lo) as usize).max((0.04 * rate) as usize)).min(TUNER_WINDOW);
        let span = need as u64 * dec;
        let now = self.shared.frame();
        let mut end = onset + (0.45 * sr) as u64;
        if let Some(next) = self.shared.onsets.next_after(onset) {
            end = end.min(next);
        }
        let step = ((0.02 * sr) as u64).max(1);
        let settle = (0.018 * sr) as u64;
        let mut t = onset + (0.015 * sr) as u64;
        let mut prev: Option<i32> = None;
        let mut g = self.tuner.lock().unwrap_or_else(|e| e.into_inner());
        let (pitch, buf) = &mut *g;
        while t + span <= end {
            if t + span + settle > now {
                return PluckReading::default();
            }
            if !self.shared.scope_from(t, &mut buf[..need]) {
                // (gone from the history: asked far too late)
                return PluckReading { status: -1, ..Default::default() };
            }
            let (rd, _) = pitch.detect(&buf[..need], rate, lo, hi);
            match rd {
                Some(r) if r.clarity >= PLUCK_CLEAR && r.hz > 0.0 => {
                    let m = midi_of(r.hz);
                    let k = m.round() as i32;
                    if prev == Some(k) {
                        return PluckReading { status: 1, hz: r.hz, midi: m, clarity: r.clarity };
                    }
                    prev = Some(k);
                }
                _ => prev = None,
            }
            t += step;
        }
        // every look there was room for, and no two agreed (or the next pluck came too soon)
        if end <= now {
            PluckReading { status: -1, ..Default::default() }
        } else {
            PluckReading::default()
        }
    }

    /// The music playing, in (interleaved, at its own rate).
    pub fn song_feed_i16(&self, sr: f32, ch: usize, data: &[i16]) {
        self.song.lock().unwrap_or_else(|e| e.into_inner()).feed_i16(sr, ch, data);
        *self.song_fed_at.lock().unwrap_or_else(|e| e.into_inner()) = Some(std::time::Instant::now());
    }

    pub fn song_feed_f32(&self, sr: f32, ch: usize, data: &[f32]) {
        self.song.lock().unwrap_or_else(|e| e.into_inner()).feed_f32(sr, ch, data);
        *self.song_fed_at.lock().unwrap_or_else(|e| e.into_inner()) = Some(std::time::Instant::now());
    }

    /// The chord view's latest look (its ear looks by itself as the music comes in; read as
    /// often as the screen likes). No music for 1.5 s: no chord.
    pub fn song_look(&self) -> SongLook {
        let mut l = self.song.lock().unwrap_or_else(|e| e.into_inner()).latest();
        let fresh = self.song_fed_at.lock().unwrap_or_else(|e| e.into_inner()).map_or(false, |t| t.elapsed().as_secs_f32() < 1.5);
        if !fresh {
            l.alive = false;
            l.chord = None;
        }
        l
    }

    /// The ear starts over; [keep_key]: the chords were only off a moment, the song's key stays.
    pub fn song_reset(&self, keep_key: bool) {
        let mut ear = self.song.lock().unwrap_or_else(|e| e.into_inner());
        if keep_key { ear.forget_chords() } else { ear.reset() }
        drop(ear);
        *self.song_fed_at.lock().unwrap_or_else(|e| e.into_inner()) = None;
    }

    /// The demo song into the chord view's ear, in real time (on: true), or stopped.
    pub fn song_demo(&self, on: bool) {
        let mut g = self.song_demo.lock().unwrap_or_else(|e| e.into_inner());
        if let Some((stop, t)) = g.take() {
            stop.store(true, Ordering::Release);
            let _ = t.join();
        }
        if !on {
            return;
        }
        let stop = Arc::new(AtomicBool::new(false));
        let st = stop.clone();
        let song = self.song.clone();
        let fed_at = self.song_fed_at.clone();
        let t = std::thread::Builder::new().name("neon-jam-song".into()).spawn(move || {
            let sr = 48_000.0;
            let mut demo = SongDemo::new(sr);
            let mut buf = vec![0f32; 480];
            let t0 = std::time::Instant::now();
            let mut n: u64 = 0;
            while !st.load(Ordering::Acquire) {
                demo.fill(&mut buf);
                song.lock().unwrap_or_else(|e| e.into_inner()).feed_f32(sr, 1, &buf);
                *fed_at.lock().unwrap_or_else(|e| e.into_inner()) = Some(std::time::Instant::now());
                n += 1;
                let due = t0 + std::time::Duration::from_millis(n * 10);
                let now = std::time::Instant::now();
                if due > now {
                    std::thread::sleep(due - now);
                }
            }
        });
        if let Ok(t) = t {
            *g = Some((stop, t));
        }
    }

    pub fn curve(&self, freqs: &[f32], out: &mut [f32]) {
        tone_curve(&self.shared.params, self.shared.sample_rate(), freqs, out);
    }
}

impl Default for Host {
    fn default() -> Self {
        Self::new()
    }
}

impl Drop for Host {
    fn drop(&mut self) {
        self.song_demo(false);
        self.stop_sim();
    }
}
