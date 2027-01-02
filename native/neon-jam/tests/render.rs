//! Offline renders of the whole engine: every mode, hot input, broken input, a feedback loop,
//! the click, the tuner and note starts. What the speakers would get is checked sample by sample.

use std::sync::Arc;
use std::time::Instant;

use neon_jam::dsp::{db_to_gain, gain_to_db};
use neon_jam::engine::*;
use neon_jam::params as p;
use neon_jam::pitch::{midi_of, Pitch};
use neon_jam::presets::{self, Preset};

const SR: f32 = 48_000.0;
const BLOCK: usize = 192;

struct Run {
    sh: Arc<Shared>,
    e: Engine,
    l: Vec<f32>,
    r: Vec<f32>,
}

impl Run {
    fn new() -> Run {
        let sh = Shared::new();
        let mut e = Engine::new(sh.clone(), SR);
        e.open();
        Run { sh, e, l: Vec::new(), r: Vec::new() }
    }
    fn set(&self, i: usize, v: f32) {
        self.sh.params.set(i, v);
    }
    /// Renders `secs` with `input` (mono) or the test source; returns where it started.
    fn render(&mut self, secs: f32, input: Option<&dyn Fn(usize) -> f32>) -> usize {
        let n = (secs * SR) as usize;
        let at = self.l.len();
        let mut out = vec![0f32; BLOCK * 2];
        let mut inp = vec![0f32; BLOCK];
        let mut i = 0;
        while i < n {
            let k = BLOCK.min(n - i);
            if let Some(f) = input {
                for j in 0..k {
                    inp[j] = f(at + i + j);
                }
                self.e.process(&inp[..k], 1, &mut out[..k * 2], 2, k);
            } else {
                self.e.process(&[], 0, &mut out[..k * 2], 2, k);
            }
            for j in 0..k {
                self.l.push(out[2 * j]);
                self.r.push(out[2 * j + 1]);
            }
            i += k;
        }
        at
    }
    fn rms(&self, from: usize) -> f32 {
        (self.l[from..].iter().map(|v| v * v).sum::<f32>() / (self.l.len() - from) as f32).sqrt()
    }
    fn peak(&self, from: usize) -> f32 {
        self.l[from..].iter().chain(self.r[from..].iter()).fold(0f32, |m, v| m.max(v.abs()))
    }
    /// Loudness as ears hear it (ITU-R BS.1770 K-weighting at 48 kHz), dB.
    fn loudness(&self, from: usize, to: usize) -> f32 {
        let k = |x: &[f32]| -> f64 {
            let (b1, a1) = ([1.53512485958697, -2.69169618940638, 1.19839281085285], [-1.69065929318241, 0.73248077421585]);
            let (b2, a2) = ([1.0, -2.0, 1.0], [-1.99004745483398, 0.99007225036621]);
            let (mut z1, mut z2, mut w1, mut w2) = ([0f64; 2], [0f64; 2], [0f64; 2], [0f64; 2]);
            let mut acc = 0.0;
            for (i, v) in x.iter().enumerate() {
                let v = *v as f64;
                let y = b1[0] * v + b1[1] * z1[0] + b1[2] * z1[1] - a1[0] * z2[0] - a1[1] * z2[1];
                z1 = [v, z1[0]];
                z2 = [y, z2[0]];
                let o = b2[0] * y + b2[1] * w1[0] + b2[2] * w1[1] - a2[0] * w2[0] - a2[1] * w2[1];
                w1 = [y, w1[0]];
                w2 = [o, w2[0]];
                if i >= from {
                    acc += o * o;
                }
            }
            acc
        };
        let s = k(&self.l[..to]) + k(&self.r[..to]);
        (10.0 * (s / (to - from) as f64).log10() - 0.691) as f32
    }
}

fn all_modes() -> Vec<&'static Preset> {
    presets::BASS.iter().chain(presets::GUITAR.iter()).collect()
}

#[test]
fn every_mode_stays_under_the_ceiling_with_a_hot_input() {
    for ceiling in [-6.0f32, -1.0] {
        for pr in all_modes() {
            let mut run = Run::new();
            presets::apply(&run.sh.params, pr);
            run.set(p::TEST_SOURCE, if pr.guitar { 2.0 } else { 1.0 });
            run.set(p::IN_GAIN_DB, 24.0);
            run.set(p::LEVEL_DB, 6.0);
            run.set(p::CEILING_DB, ceiling);
            run.set(p::SPEAKERS, 2.0);
            run.render(4.0, None);
            let pk = run.peak(0);
            let c = db_to_gain(ceiling);
            assert!(run.l.iter().chain(run.r.iter()).all(|v| v.is_finite()), "{}: not finite", pr.name);
            assert!(pk <= c * 1.0001, "{} ({} dB): peak {:.2} dB", pr.name, ceiling, gain_to_db(pk));
            assert_eq!(run.sh.counter(C_CLAMPED), 0, "{}: the limiter alone must hold it", pr.name);
        }
    }
}

#[test]
fn headphones_never_get_more_than_minus_12() {
    // the app asks for a -1 dB ceiling with headphones as the output: the engine holds -12 itself
    let mut run = Run::new();
    presets::apply(&run.sh.params, &presets::BASS[6]);
    run.set(p::TEST_SOURCE, 1.0);
    run.set(p::IN_GAIN_DB, 24.0);
    run.set(p::LEVEL_DB, 6.0);
    run.set(p::CEILING_DB, -1.0);
    run.set(p::SPEAKERS, 0.0);
    // (the app sets the output's settings before the stream opens: the engine starts with them)
    run.e = Engine::new(run.sh.clone(), SR);
    run.e.open();
    run.render(3.0, None);
    let pk = run.peak(0);
    assert!(pk <= db_to_gain(-12.0) * 1.0001, "headphones got {:.2} dBFS", gain_to_db(pk));
    // and switched to headphones while playing: down to -12 within a tenth of a second
    run.set(p::SPEAKERS, 2.0);
    run.render(1.0, None);
    run.set(p::SPEAKERS, 0.0);
    let at = run.render(2.0, None);
    let pk = run.peak(at + (0.1 * SR) as usize);
    assert!(pk <= db_to_gain(-12.0) * 1.0001, "after the switch headphones got {:.2} dBFS", gain_to_db(pk));
}

#[test]
fn broken_and_clipping_input_never_reaches_the_speakers() {
    let mut run = Run::new();
    presets::apply(&run.sh.params, &presets::BASS[6]);
    run.set(p::LEVEL_DB, 6.0);
    run.set(p::IN_GAIN_DB, 24.0);
    let f = |i: usize| match i % 1000 {
        0 => f32::NAN,
        1 => f32::INFINITY,
        2 => -1e30,
        _ => if (i / 4800) % 2 == 0 { 1.0 } else { -1.0 },
    };
    run.render(3.0, Some(&f));
    assert!(run.l.iter().chain(run.r.iter()).all(|v| v.is_finite()));
    assert!(run.peak(0) <= db_to_gain(-6.0) * 1.0001);
    assert!(run.sh.counter(C_IN_CLIP) > 0, "the clipping input is noticed");
}

/// Every mode as loud as the others (as ears hear it), so changing mode never jumps the volume:
/// a DI bass or guitar peaking at -12 dBFS comes out at this loudness with the level at 0 dB.
const TARGET_LUFS: f32 = -19.0;

#[test]
fn modes_are_level_matched() {
    let mut rows = Vec::new();
    for guitar in [false, true] {
        for pr in presets::list(guitar) {
            let mut run = Run::new();
            presets::apply(&run.sh.params, pr);
            run.set(p::TEST_SOURCE, if guitar { 2.0 } else { 1.0 });
            run.set(p::LEVEL_DB, 0.0);
            run.set(p::CEILING_DB, -1.0);
            run.set(p::SPEAKERS, 2.0);
            run.render(6.0, None);
            let db = run.loudness((1.0 * SR) as usize, (6.0 * SR) as usize);
            let vol = pr.set.iter().find(|(i, _)| *i == p::PRESET_VOL_DB).map(|v| v.1).unwrap_or(0.0);
            eprintln!("SUGGEST {} {} {:.2}", if guitar { "guitar" } else { "bass" }, pr.key, vol - (db - TARGET_LUFS));
            eprintln!("{:7} {:9} {:6.2} LUFS, peak {:6.2} dB", if guitar { "guitar" } else { "bass" }, pr.name, db, gain_to_db(run.peak(SR as usize)));
            rows.push((pr.name, db));
        }
    }
    for (name, db) in rows {
        assert!((db - TARGET_LUFS).abs() <= 1.0, "{name} is {:+.2} dB off", db - TARGET_LUFS);
    }
}

#[test]
fn notes_are_heard_on_time_and_only_once() {
    let mut run = Run::new();
    presets::apply(&run.sh.params, &presets::BASS[1]);
    run.set(p::TEST_SOURCE, 3.0);
    // a bass line: low B, legato eighths on one note, octaves, a run up, guitar range at the end
    let notes: Vec<(f32, f32)> = vec![
        (23.0, 0.5), (28.0, 1.0), (28.0, 1.25), (28.0, 1.5), (28.0, 1.75), (40.0, 2.0), (28.0, 2.25), (31.0, 2.5), (33.0, 2.625),
        (35.0, 2.75), (36.0, 2.875), (38.0, 3.0), (43.0, 3.5), (55.0, 4.0), (59.0, 4.125), (64.0, 4.25), (76.0, 4.5),
    ];
    for (m, t) in notes.iter() {
        assert!(run.sh.notes.push(*m, (t * SR) as u64));
    }
    run.render(5.5, None);
    let mut on = Vec::new();
    run.sh.onsets.read_since(0, &mut on);
    let got: Vec<f64> = on.iter().map(|(f, _)| *f as f64 / SR as f64).collect();
    eprintln!("onsets: {:?}", got.iter().map(|t| format!("{t:.4}")).collect::<Vec<_>>());
    assert_eq!(got.len(), notes.len(), "one start per note");
    for ((m, t), g) in notes.iter().zip(got.iter()) {
        let d = (g - *t as f64) * 1000.0;
        assert!((-0.5..=6.0).contains(&d), "note {m} at {t}: heard {d:+.2} ms off");
    }
}

#[test]
fn the_tuner_hears_the_note_played() {
    let mut run = Run::new();
    presets::apply(&run.sh.params, &presets::BASS[0]);
    run.set(p::TEST_SOURCE, 3.0);
    let mut pitch = Pitch::new(4096);
    let rate = SR / SCOPE_DECIMATE as f32;
    let mut buf = vec![0f32; 2048];
    for m in [23.0f32, 28.0, 33.0, 38.0, 43.0, 45.5, 52.0, 59.0, 64.0, 71.0, 76.0] {
        let now = run.sh.frame();
        run.sh.notes.push(m, now + 10);
        run.render(0.35, None);
        run.sh.scope.latest(&mut buf);
        let (rd, _) = pitch.detect(&buf, rate, 28.0, 1400.0);
        let rd = rd.unwrap_or_else(|| panic!("no pitch for {m}"));
        let cents = (midi_of(rd.hz) - m) * 100.0;
        assert!(cents.abs() < 8.0, "midi {m}: {cents:+.1} cents (clarity {:.2})", rd.clarity);
    }
}

#[test]
fn the_click_lands_on_its_grid() {
    let mut run = Run::new();
    run.set(p::MONITOR, 0.0);
    run.set(p::METRO_BPM, 120.0);
    run.set(p::METRO_LEVEL_DB, -6.0);
    run.set(p::METRO_ON, 1.0);
    run.render(3.2, None);
    let g = run.sh.grid();
    assert!(g.on && (g.period - 24_000.0).abs() < 1e-6, "{g:?}");
    let lat = run.sh.round_trip() as f64; // the safety chain's hold-back (no device here)
    let mut starts = Vec::new();
    let mut quiet = 0;
    for (i, v) in run.l.iter().enumerate() {
        if v.abs() > 0.004 {
            if quiet > 2400 {
                starts.push(i);
            }
            quiet = 0;
        } else {
            quiet += 1;
        }
    }
    assert!(starts.len() >= 5, "{starts:?}");
    for (k, s) in starts.iter().enumerate() {
        let want = g.anchor + (k as u64 + g.beat) as f64 * g.period + lat;
        assert!((*s as f64 - want).abs() <= 3.0, "click {k} at {s}, grid says {want}");
    }
}

#[test]
fn a_feedback_loop_is_caught() {
    let mut run = Run::new();
    presets::apply(&run.sh.params, &presets::BASS[6]);
    run.set(p::LEVEL_DB, 6.0);
    // the output leaking back into the input, three times louder, a block later
    let mut out = vec![0f32; BLOCK * 2];
    let mut inp = vec![0f32; BLOCK];
    let mut seed = 3u32;
    let mut worst = 0f32;
    for _ in 0..(6.0 * SR / BLOCK as f32) as usize {
        for j in 0..BLOCK {
            seed = seed.wrapping_mul(1_103_515_245).wrapping_add(12_345);
            let noise = ((seed >> 9) as f32 / (1u32 << 22) as f32 - 1.0) * 1e-4;
            inp[j] = 3.0 * out[2 * j] + noise;
        }
        run.e.process(&inp, 1, &mut out, 2, BLOCK);
        for v in out.iter() {
            worst = worst.max(v.abs());
        }
    }
    assert!(worst <= db_to_gain(-6.0) * 1.0001, "{worst}");
    assert!(run.sh.counter(C_HOWL) >= 1, "the howl was not caught");
}

/// A quiet loop (an iRig on a headset jack, the speakers close: the loop loses 30 dB, the fuzz
/// gains it back, the input near -45 dBFS, the output at the top), started by one note. Returns
/// each 10 ms block's output peak and the blocks where the guard caught it.
fn quiet_loop(run: &mut Run, secs: f32, kick: bool, seed: &mut u32, out: &mut Vec<f32>) -> (Vec<f32>, Vec<usize>) {
    let mut inp = vec![0f32; BLOCK];
    let mut peaks = Vec::new();
    let mut caught = Vec::new();
    let mut last = run.sh.counter(C_HOWL);
    for b in 0..(secs * SR / BLOCK as f32) as usize {
        for j in 0..BLOCK {
            *seed = seed.wrapping_mul(1_103_515_245).wrapping_add(12_345);
            let noise = ((*seed >> 9) as f32 / (1u32 << 22) as f32 - 1.0) * 1e-4;
            // (a note starts it, then only the loop keeps it going)
            let k = if kick && b < 25 { 0.2 * ((b * BLOCK + j) as f32 * 41.2 * std::f32::consts::TAU / SR).sin() } else { 0.0 };
            // (close enough that the loop rings on even while the guard holds it down 24 dB)
            inp[j] = (1.0 * out[2 * j]).clamp(-0.006, 0.006) + noise + k;
        }
        run.e.process(&inp, 1, out, 2, BLOCK);
        peaks.push(out.iter().fold(0f32, |m, v| m.max(v.abs())));
        let c = run.sh.counter(C_HOWL);
        if c > last {
            caught.push(b);
            last = c;
        }
    }
    (peaks, caught)
}

fn quiet_loop_run() -> Run {
    let run = Run::new();
    presets::apply(&run.sh.params, &presets::BASS[6]);
    run.set(p::LEVEL_DB, 6.0);
    run
}

#[test]
fn a_quiet_feedback_loop_is_caught_and_held_when_it_returns() {
    let mut run = quiet_loop_run();
    let mut out = vec![0f32; BLOCK * 2];
    let mut seed = 7u32;
    let secs = 150.0;
    let (peaks, caught) = quiet_loop(&mut run, secs, true, &mut seed, &mut out);
    let at = |b: usize| (b * BLOCK) as f32 / SR;
    assert!(!caught.is_empty() && at(caught[0]) < 6.0, "the quiet loop was not caught within 6 s ({caught:?})");
    assert!(caught.len() >= 2, "caught only {caught:?}");
    // once caught twice, it never reaches the top again: no louder than 12 dB under the ceiling
    // for the rest of the 150 s (round 2's critic: the third catch let it back for 1.5 s)
    // (from half a second after it: the turn-down glides in over 30 ms, the meter's blocks lag)
    let after = caught[1] + 50;
    let worst = peaks[after..].iter().fold(0f32, |m, v| m.max(*v));
    let ceiling = db_to_gain(-6.0);
    assert!(
        gain_to_db(worst / ceiling) <= -11.5,
        "after the 2nd catch the loop came back to {:.1} dB under the ceiling (catches at {:?} s)",
        gain_to_db(worst / ceiling),
        caught.iter().map(|b| at(*b)).collect::<Vec<_>>()
    );
    // and in all 150 s, under 4 s at the top
    let top = peaks.iter().filter(|v| **v > ceiling * db_to_gain(-3.0)).count() as f32 * BLOCK as f32 / SR;
    assert!(top < 4.0, "{top:.1} s at the top");
}

#[test]
fn the_guard_remembers_a_loop_over_a_restart() {
    let mut run = quiet_loop_run();
    let mut out = vec![0f32; BLOCK * 2];
    let mut seed = 11u32;
    let (_, caught) = quiet_loop(&mut run, 12.0, true, &mut seed, &mut out);
    assert!(caught.len() >= 2, "caught {caught:?}");
    // the stream restarts (an output change): a new engine on the same shared state, the loop
    // still there
    // (the old engine goes first, as the driver closes one stream before it opens the next)
    drop(std::mem::replace(&mut run.e, Engine::new(Shared::new(), SR)));
    run.e = Engine::new(run.sh.clone(), SR);
    run.e.open();
    let (peaks, _) = quiet_loop(&mut run, 20.0, true, &mut seed, &mut out);
    let worst = peaks.iter().fold(0f32, |m, v| m.max(*v));
    assert!(gain_to_db(worst / db_to_gain(-6.0)) <= -11.5, "after the restart the loop rang at {:.1} dB under the ceiling", gain_to_db(worst / db_to_gain(-6.0)));
}

#[test]
fn a_stop_fades_without_a_step() {
    let mut run = Run::new();
    presets::apply(&run.sh.params, &presets::BASS[2]);
    run.set(p::TEST_SOURCE, 1.0);
    run.set(p::CEILING_DB, -1.0);
    run.render(1.5, None);
    let playing = run.peak(run.l.len() - (0.3 * SR) as usize);
    run.e.fade_out();
    let at = run.l.len();
    let mut blocks = 0;
    while !run.e.faded() {
        run.render(BLOCK as f32 / SR, None);
        blocks += 1;
        assert!(blocks < 200, "never faded");
    }
    let took_ms = (run.l.len() - at) as f32 / SR * 1000.0;
    assert!(took_ms < 60.0, "the fade took {took_ms} ms");
    // (no sample after the fade began is louder than the playing was, and the last are silent)
    let fade_peak = run.peak(at);
    assert!(fade_peak <= playing * 1.05, "fade peak {fade_peak} over playing {playing}");
    let tail = run.l[run.l.len() - 8..].iter().fold(0f32, |m, v| m.max(v.abs()));
    assert!(tail < 1e-3, "{tail}");
}

#[test]
fn switching_instrument_and_mode_never_jumps() {
    let mut run = Run::new();
    presets::apply(&run.sh.params, &presets::BASS[1]);
    run.set(p::TEST_SOURCE, 1.0);
    run.set(p::CEILING_DB, -1.0);
    run.render(2.0, None);
    let order = [&presets::GUITAR[0], &presets::BASS[6], &presets::GUITAR[7], &presets::BASS[0], &presets::GUITAR[9], &presets::BASS[7]];
    for pr in order.iter() {
        let before = run.peak(run.l.len() - (0.6 * SR) as usize);
        presets::apply(&run.sh.params, pr);
        run.set(p::TEST_SOURCE, if pr.guitar { 2.0 } else { 1.0 });
        let at = run.render(0.08, None);
        let switch = run.peak(at);
        let after_at = run.render(1.5, None) + (0.3 * SR) as usize;
        let after = run.peak(after_at);
        // (the switch dips the sound and comes up on the new mode: never a pop over either)
        assert!(switch <= before.max(after) * 1.12, "to {}: switch peak {:.2} dB, playing {:.2} / {:.2} dB", pr.name, gain_to_db(switch), gain_to_db(before), gain_to_db(after));
    }
}

#[test]
fn heavy_modes_run_far_faster_than_real_time() {
    for pr in [&presets::GUITAR[8], &presets::GUITAR[7], &presets::BASS[7], &presets::BASS[6]] {
        let mut run = Run::new();
        presets::apply(&run.sh.params, pr);
        run.set(p::TEST_SOURCE, if pr.guitar { 2.0 } else { 1.0 });
        run.set(p::METRO_ON, 1.0);
        let t = Instant::now();
        run.render(10.0, None);
        let rt = t.elapsed().as_secs_f32() / 10.0;
        eprintln!("{} {}: {:.2}% of real time", if pr.guitar { "guitar" } else { "bass" }, pr.name, rt * 100.0);
        assert!(rt < 0.08, "{} takes {:.1}% of real time", pr.name, rt * 100.0);
    }
}

#[test]
fn a_ringing_note_is_one_note() {
    // a string with a wide vibrato, and one with another string ringing along a little out of
    // tune (a third as loud, as a sympathetic string: the two beat)
    for (detune, vib_cents) in [(0.0f32, 25.0f32), (0.6, 0.0), (1.5, 15.0)] {
        let mut run = Run::new();
        presets::apply(&run.sh.params, &presets::BASS[1]);
        let f0 = 55.0f32;
        let tone = move |i: usize| -> f32 {
            let t = i as f32 / SR;
            if t < 0.2 {
                return 0.0;
            }
            let t = t - 0.2;
            // (the phase of a 5 Hz vibrato, integrated: f0 * 2^(c/1200 sin 2pi5t))
            let dev = vib_cents / 1200.0 * std::f32::consts::LN_2;
            let warp = t + dev / (2.0 * std::f32::consts::PI * 5.0) * (1.0 - (2.0 * std::f32::consts::PI * 5.0 * t).cos());
            let mut y = 0.0;
            for k in 1..=16 {
                let kf = k as f32;
                let a = 0.25 / kf.powf(1.3) * (-t * (0.6 + 0.5 * kf)).exp() * (1.0 - (-t * 2000.0).exp());
                let ph = 2.0 * std::f32::consts::PI * kf * f0 * warp;
                let ph2 = 2.0 * std::f32::consts::PI * kf * (f0 + detune) * t;
                y += a * (ph.sin() + if detune > 0.0 { 0.33 * ph2.sin() } else { 0.0 });
            }
            y
        };
        run.render(3.0, Some(&tone));
        let mut on = Vec::new();
        run.sh.onsets.read_since(0, &mut on);
        assert_eq!(on.len(), 1, "detune {detune} Hz, vibrato {vib_cents} cents: {:?}", on.iter().map(|(f, _)| *f as f32 / SR).collect::<Vec<_>>());
    }
}

#[test]
fn a_plucks_note_is_read_from_its_onset_however_late_it_is_asked() {
    // the Dojo's demo: notes queued on the test source (a slip, then the right one; two quick
    // ones), their onsets found, and each pluck's note asked for only now and then (a slow screen
    // on a busy box asks every 400 ms or less often): every one is still heard, and right
    let plan: [(f32, f32); 6] = [(0.5, 31.0), (1.6, 45.0), (2.5, 47.0), (2.72, 40.0), (3.6, 28.0), (4.3, 55.0)];
    for ask_every in [0.02f32, 0.4, 0.9] {
        let host = neon_jam::host::Host::new();
        let sh = host.shared.clone();
        let mut e = Engine::new(sh.clone(), SR);
        e.open();
        presets::apply(&sh.params, &presets::BASS[1]);
        sh.params.set(p::TEST_SOURCE, 3.0);
        for (t, m) in plan {
            assert!(sh.notes.push(m, (t * SR) as u64));
        }
        let mut out = vec![0f32; BLOCK * 2];
        let mut cursor = 0u64;
        let mut pending: Vec<u64> = Vec::new();
        let mut heard: Vec<(u64, f32)> = Vec::new();
        let mut gave_up = 0;
        let every = ((ask_every * SR) as usize / BLOCK).max(1);
        for b in 0..(5.5 * SR / BLOCK as f32) as usize {
            e.process(&[], 0, &mut out, 2, BLOCK);
            if b % every != 0 {
                continue;
            }
            let mut on = Vec::new();
            cursor = sh.onsets.read_since(cursor, &mut on);
            pending.extend(on.iter().map(|(f, _)| *f));
            while let Some(&o) = pending.first() {
                let r = host.pluck_pitch(o, 36.0, 450.0);
                match r.status {
                    1 => { heard.push((o, r.midi)); pending.remove(0); }
                    -1 => { gave_up += 1; pending.remove(0); }
                    _ => break,
                }
            }
        }
        let notes: Vec<i32> = heard.iter().map(|(_, m)| m.round() as i32).collect();
        assert_eq!(notes, vec![31, 45, 47, 40, 28, 55], "asked every {ask_every} s: heard {heard:?}, {gave_up} with no clear note");
        for ((o, _), (t, _)) in heard.iter().zip(plan.iter()) {
            let late = (*o as f32 / SR - t) * 1000.0;
            assert!((-5.0..=25.0).contains(&late), "asked every {ask_every} s: onset {late:.1} ms from the note");
        }
    }
}

/// The echo and the room off, silence, on again: nothing of what they held is played (the speed
/// critic, round 24: the last note before it was switched off came back, minutes later).
#[test]
fn an_echo_switched_on_again_is_empty() {
    for (on, mix) in [(p::DELAY_ON, p::DELAY_MIX), (p::REVERB_ON, p::REVERB_MIX)] {
        let mut run = Run::new();
        run.set(p::GATE_ON, 0.0);
        run.set(on, 1.0);
        run.set(mix, 0.8);
        let note = |i: usize| (i as f32 * 110.0 * std::f32::consts::TAU / SR).sin() * 0.3;
        run.render(1.5, Some(&note));
        run.set(on, 0.0);
        run.render(0.5, Some(&note));
        // (quiet long enough for the amp itself to be still)
        run.render(3.0, Some(&|_| 0.0));
        run.set(on, 1.0);
        let at = run.render(1.5, Some(&|_| 0.0));
        let was = run.peak(at);
        assert!(was < db_to_gain(-70.0), "the old tail came back at {:.1} dB", gain_to_db(was));
    }
}

/// Eight bars kept and played back beside the player: on the very frame, never past the ceiling.
#[test]
fn tape_comes_back_on_its_frame() {
    let mut run = Run::new();
    run.set(p::TEST_SOURCE, 3.0);
    run.set(p::CEILING_DB, -6.0);
    run.render(0.5, None);
    let at = run.sh.frame() + 4_800;
    let len = 48_000usize;
    assert!(run.sh.tape.record(at, len));
    assert!(run.sh.notes.push(33.0, at + 9_600));
    run.render(1.5, None);
    let mut kept = vec![0i16; len + 100];
    assert_eq!(run.sh.tape.recorded(&mut kept), len, "all of it, and no more");
    let first = kept.iter().position(|v| v.abs() > 300).expect("the note is on it");
    assert!((9_600..9_600 + 480).contains(&first), "where it was played: {first}");

    // played back with the bass silent: the same note, as far in (after the chain's own hold-back)
    let mut run = Run::new();
    run.set(p::CEILING_DB, -6.0);
    run.render(0.5, None);
    assert_eq!(run.sh.tape.load(&kept[..len]), len);
    let at = run.sh.frame() + 4_800;
    run.sh.tape.play(at, 1.0);
    let from = run.render(1.4, None);
    let heard = run.l[from..].iter().position(|v| v.abs() > 0.008).expect("it is heard") as i64;
    let want = 4_800 + first as i64 + run.sh.round_trip() as i64;
    assert!((heard - want).abs() < 480, "heard at {heard}, wanted {want}");

    // as loud as there is, on top of a hot bass: still under the ceiling
    let mut run = Run::new();
    run.set(p::CEILING_DB, -6.0);
    run.set(p::LEVEL_DB, 6.0);
    run.sh.tape.load(&vec![i16::MAX; len]);
    run.sh.tape.play(0, 2.0);
    run.render(0.9, Some(&|i| (i as f32 * 0.02).sin()));
    assert!(run.peak(0) <= db_to_gain(-6.0) * 1.001, "{}", run.peak(0));

    // stopped in the middle: it fades, never a step
    let mut run = Run::new();
    let tone: Vec<i16> = (0..len).map(|i| ((i as f32 * 0.02).sin() * 9_000.0) as i16).collect();
    run.sh.tape.load(&tone);
    run.sh.tape.play(0, 1.0);
    run.render(0.4, None);
    run.sh.tape.stop();
    let from = run.render(0.3, None);
    let step = run.l[from..].windows(2).fold(0f32, |m, w| m.max((w[1] - w[0]).abs()));
    assert!(step < 0.02, "{step}");
    assert!(run.l[from + 9_600..].iter().all(|v| v.abs() < 1e-3), "and is gone");
    assert!(!run.sh.tape.record(0, neon_jam::tape::TAPE_LEN + 1), "more than there is room for");
}

/// The drummer hears the demo bass through the engine's own ear (eighths at 100), plays under the
/// ceiling without leaning on the limiter, and stops when the bass does.
#[test]
fn the_drummer_plays_with_the_bass_and_stops_with_it() {
    for (k, m) in presets::BASS.iter().enumerate() {
        let bare = {
            let mut r = Run::new();
            presets::apply(&r.sh.params, m);
            r.set(p::TEST_SOURCE, 1.0);
            r.render(1.0, None);
            let at = r.render(7.0, None);
            r.rms(at)
        };
        let mut r = Run::new();
        presets::apply(&r.sh.params, m);
        r.set(p::TEST_SOURCE, 1.0);
        r.set(p::DRUMMER_ON, 1.0);
        r.render(4.0, None);
        let v = r.sh.drums.read();
        assert_eq!(v.mood, 3, "{v:?}");
        assert!((60.0 * SR as f64 / v.period - 100.0).abs() < 1.0, "{v:?}");
        let mut mt = [0f32; M_COUNT];
        r.sh.meters(&mut mt);
        let at = r.render(6.0, None);
        r.sh.meters(&mut mt);
        let peak = r.peak(at);
        let both = r.rms(at);
        println!("{k}: bass {:.1} dB, both {:.1} dB, peak {:.1}, limiter {:.1}", gain_to_db(bare), gain_to_db(both), gain_to_db(peak), mt[M_LIMIT_DB]);
        assert!(peak <= db_to_gain(-6.0) + 1e-4);
        assert!(mt[M_LIMIT_DB] < 6.0, "the drums lean on the limiter: {}", mt[M_LIMIT_DB]);
        r.set(p::TEST_SOURCE, 0.0);
        r.render(6.0, None);
        assert_eq!(r.sh.drums.read().mood, 5);
        let at = r.render(1.0, None);
        assert!(r.peak(at) < 1e-3, "still sounding: {}", r.peak(at));
    }
}
