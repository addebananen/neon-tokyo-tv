//! What the app holds on to: the shared settings and readings, the stand-in driver, the tuner's
//! pitch search. The AAudio driver joins it on Android (jni_api.rs).

use std::sync::{Arc, Mutex};

use crate::engine::{Shared, SCOPE_DECIMATE};
use crate::pitch::{midi_of, Pitch};
use crate::rig::tone_curve;
use crate::sim::Sim;

/// The tuner looks at this much of the input (2048 samples at 12 kHz: 170 ms, five cycles of
/// the low B).
pub const TUNER_WINDOW: usize = 2048;

pub struct Host {
    pub shared: Arc<Shared>,
    sim: Option<Sim>,
    tuner: Mutex<(Pitch, Vec<f32>)>,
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
        Host { shared: Shared::new(), sim: None, tuner: Mutex::new((Pitch::new(TUNER_WINDOW), vec![0.0; TUNER_WINDOW])) }
    }

    pub fn start_sim(&mut self, sr: f32) {
        self.stop_sim();
        self.sim = Some(Sim::start(self.shared.clone(), sr));
    }

    pub fn stop_sim(&mut self) {
        if let Some(mut s) = self.sim.take() {
            s.stop();
        }
    }

    pub fn simulating(&self) -> bool {
        self.sim.is_some()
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
        self.stop_sim();
    }
}
