//! A stand-in for the sound card where there is none (the emulator in CI, a box with nothing
//! plugged in yet): the engine runs on its own clock, 10 ms at a time, so the panel, the meters,
//! the tuner and the practice app all work with the test source.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::thread::JoinHandle;
use std::time::{Duration, Instant};

use crate::engine::{Engine, Shared, S_ERROR, S_RUNNING, S_SIMULATED};

pub struct Sim {
    stop: Arc<AtomicBool>,
    thread: Option<JoinHandle<()>>,
}

impl Sim {
    pub fn start(shared: Arc<Shared>, sr: f32) -> Sim {
        let stop = Arc::new(AtomicBool::new(false));
        let st = stop.clone();
        let thread = std::thread::Builder::new()
            .name("neon-jam-sim".into())
            .spawn(move || {
                let block = (sr / 100.0) as usize;
                let mut engine = Engine::new(shared.clone(), sr);
                engine.open();
                shared.set_state(S_SIMULATED, true);
                shared.set_state(S_RUNNING, true);
                let mut out = vec![0f32; block * 2];
                let t0 = Instant::now();
                let mut n: u64 = 0;
                while !st.load(Ordering::Acquire) {
                    // (a panic in the sound ends the demo with the error flag, as on a card)
                    let ok = crate::dsp::flush_denormals(|| std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| engine.process(&[], 0, &mut out, 2, block))));
                    if ok.is_err() {
                        shared.set_state(S_ERROR, true);
                        break;
                    }
                    n += 1;
                    let due = t0 + Duration::from_micros(n * 10_000);
                    let now = Instant::now();
                    if due > now {
                        std::thread::sleep(due - now);
                    }
                }
                shared.set_state(S_RUNNING, false);
                shared.set_state(S_SIMULATED, false);
            })
            .ok();
        Sim { stop, thread }
    }

    pub fn stop(&mut self) {
        self.stop.store(true, Ordering::Release);
        if let Some(t) = self.thread.take() {
            let _ = t.join();
        }
    }
}

impl Drop for Sim {
    fn drop(&mut self) {
        self.stop();
    }
}
