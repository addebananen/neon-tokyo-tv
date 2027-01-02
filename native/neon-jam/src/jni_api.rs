//! The Kotlin side's door (com.lumera.app.jam.JamNative): one handle per app, every call quick
//! and safe from any thread; nothing here runs on the audio thread.

use std::sync::Mutex;

use jni::objects::{JClass, JDoubleArray, JFloatArray, JIntArray, JLongArray, JShortArray};
use jni::sys::{jboolean, jfloat, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

use crate::aaudio::Driver;
use crate::engine::{C_COUNT, M_COUNT};
use crate::host::Host;
use crate::params::COUNT;
use crate::presets;

struct Jam {
    host: Host,
    driver: Mutex<Option<Driver>>,
    last_error: Mutex<String>,
}

/// The handle's engine, shared: every call may come from another Java thread, so nothing is
/// borrowed mutably (the driver, the demo and the error each sit behind their own lock).
fn jam<'a>(h: jlong) -> Option<&'a Jam> {
    if h == 0 {
        None
    } else {
        Some(unsafe { &*(h as *const Jam) })
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeCreate(_env: JNIEnv, _c: JClass) -> jlong {
    let j = Box::new(Jam { host: Host::new(), driver: Mutex::new(None), last_error: Mutex::new(String::new()) });
    Box::into_raw(j) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeDestroy(_env: JNIEnv, _c: JClass, h: jlong) {
    if h != 0 {
        let j = unsafe { Box::from_raw(h as *mut Jam) };
        if let Some(mut d) = j.driver.lock().unwrap_or_else(|e| e.into_inner()).take() {
            d.stop();
        }
        j.host.stop_sim();
    }
}

/// Opens the sound card (Android device ids, 0 = the system's pick). 0 when playing; otherwise
/// negative, with the reason from nativeLastError.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeStart(_env: JNIEnv, _c: JClass, h: jlong, in_dev: jint, out_dev: jint, sr: jint, exclusive: jboolean) -> jint {
    let Some(j) = jam(h) else { return -1 };
    j.host.stop_sim();
    let mut g = j.driver.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(mut d) = g.take() {
        d.stop();
    }
    match Driver::start(j.host.shared.clone(), in_dev, out_dev, sr, exclusive == JNI_TRUE) {
        Ok(d) => {
            *g = Some(d);
            0
        }
        Err(e) => {
            *j.last_error.lock().unwrap_or_else(|e| e.into_inner()) = e;
            -2
        }
    }
}

/// Runs on its own clock with no card (the emulator, the demo).
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeStartSim(_env: JNIEnv, _c: JClass, h: jlong, sr: jint) {
    let Some(j) = jam(h) else { return };
    if let Some(mut d) = j.driver.lock().unwrap_or_else(|e| e.into_inner()).take() {
        d.stop();
    }
    j.host.start_sim(if sr > 0 { sr as f32 } else { 48_000.0 });
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeStop(_env: JNIEnv, _c: JClass, h: jlong) {
    let Some(j) = jam(h) else { return };
    if let Some(mut d) = j.driver.lock().unwrap_or_else(|e| e.into_inner()).take() {
        d.stop();
    }
    j.host.stop_sim();
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeLastError<'l>(env: JNIEnv<'l>, _c: JClass, h: jlong) -> jstring {
    let msg = jam(h).map(|j| j.last_error.lock().unwrap_or_else(|e| e.into_inner()).clone()).unwrap_or_default();
    env.new_string(msg).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeSetParam(_env: JNIEnv, _c: JClass, h: jlong, i: jint, v: jfloat) {
    if let Some(j) = jam(h) {
        j.host.shared.params.set(i.max(0) as usize, v);
    }
}

/// Every setting at once (COUNT floats), as one change.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeSetAll(env: JNIEnv, _c: JClass, h: jlong, vals: JFloatArray) {
    let Some(j) = jam(h) else { return };
    let mut buf = [0f32; COUNT];
    if env.get_float_array_region(&vals, 0, &mut buf).is_ok() {
        let all: Vec<(usize, f32)> = buf.iter().enumerate().map(|(i, v)| (i, *v)).collect();
        j.host.shared.params.set_many(&all);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeGetAll(env: JNIEnv, _c: JClass, h: jlong, out: JFloatArray) {
    let Some(j) = jam(h) else { return };
    let buf: Vec<f32> = (0..COUNT).map(|i| j.host.shared.params.get(i)).collect();
    let _ = env.set_float_array_region(&out, 0, &buf);
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeParamCount(_env: JNIEnv, _c: JClass) -> jint {
    COUNT as jint
}

/// (default, min, max) of setting i.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeParamSpec(env: JNIEnv, _c: JClass, i: jint, out: JFloatArray) {
    if let Some(s) = crate::params::SPEC.get(i.max(0) as usize) {
        let _ = env.set_float_array_region(&out, 0, &[s.0, s.1, s.2]);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativePresetCount(_env: JNIEnv, _c: JClass, guitar: jboolean) -> jint {
    presets::list(guitar == JNI_TRUE).len() as jint
}

/// "key\tname\twhat" of a mode.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativePresetInfo<'l>(env: JNIEnv<'l>, _c: JClass, guitar: jboolean, i: jint) -> jstring {
    let s = presets::list(guitar == JNI_TRUE).get(i.max(0) as usize).map(|p| format!("{}\t{}\t{}", p.key, p.name, p.what)).unwrap_or_default();
    env.new_string(s).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeApplyPreset(_env: JNIEnv, _c: JClass, h: jlong, guitar: jboolean, i: jint) {
    let Some(j) = jam(h) else { return };
    if let Some(p) = presets::list(guitar == JNI_TRUE).get(i.max(0) as usize) {
        presets::apply(&j.host.shared.params, p);
    }
}

/// The meters (engine.rs M_*), the taken ones restarting.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeMeters(env: JNIEnv, _c: JClass, h: jlong, out: JFloatArray) {
    let Some(j) = jam(h) else { return };
    let mut m = [0f32; M_COUNT];
    j.host.shared.meters(&mut m);
    let _ = env.set_float_array_region(&out, 0, &m);
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeCounters(env: JNIEnv, _c: JClass, h: jlong, out: JLongArray) {
    let Some(j) = jam(h) else { return };
    let c: Vec<i64> = (0..C_COUNT).map(|i| j.host.shared.counter(i) as i64).collect();
    let _ = env.set_long_array_region(&out, 0, &c);
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeState(_env: JNIEnv, _c: JClass, h: jlong) -> jint {
    jam(h).map(|j| j.host.shared.state() as jint).unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeFrame(_env: JNIEnv, _c: JClass, h: jlong) -> jlong {
    jam(h).map(|j| j.host.shared.frame() as jlong).unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeSampleRate(_env: JNIEnv, _c: JClass, h: jlong) -> jfloat {
    jam(h).map(|j| j.host.shared.sample_rate()).unwrap_or(48_000.0)
}

/// The tuner: [hz, midi, clarity, rms] (hz 0 = no clear note).
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeTuner(env: JNIEnv, _c: JClass, h: jlong, min_hz: jfloat, max_hz: jfloat, out: JFloatArray) {
    let Some(j) = jam(h) else { return };
    let r = j.host.tuner(min_hz, max_hz);
    let _ = env.set_float_array_region(&out, 0, &[r.hz, r.midi, r.clarity, r.rms]);
}

/// The note of the pluck at engine frame `onset` (see Host::pluck_pitch): [status, hz, midi,
/// clarity]; status 1 heard, 0 not yet, -1 no clear note.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativePluckPitch(env: JNIEnv, _c: JClass, h: jlong, onset: jlong, min_hz: jfloat, max_hz: jfloat, out: JFloatArray) {
    let Some(j) = jam(h) else { return };
    let r = j.host.pluck_pitch(onset.max(0) as u64, min_hz, max_hz);
    let _ = env.set_float_array_region(&out, 0, &[r.status as f32, r.hz, r.midi, r.clarity]);
}

/// The music playing (YouTube's samples, 16-bit), for the chord view: `n` samples of `ch`
/// interleaved channels at `sr`.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeSongFeedShort(env: JNIEnv, _c: JClass, h: jlong, data: JShortArray, n: jint, ch: jint, sr: jint) {
    let Some(j) = jam(h) else { return };
    let n = n.max(0) as usize;
    if n == 0 || ch <= 0 || sr <= 0 {
        return;
    }
    let mut buf = vec![0i16; n];
    if env.get_short_array_region(&data, 0, &mut buf).is_ok() {
        j.host.song_feed_i16(sr as f32, ch as usize, &buf);
    }
}

/// The same, as floats.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeSongFeedFloat(env: JNIEnv, _c: JClass, h: jlong, data: JFloatArray, n: jint, ch: jint, sr: jint) {
    let Some(j) = jam(h) else { return };
    let n = n.max(0) as usize;
    if n == 0 || ch <= 0 || sr <= 0 {
        return;
    }
    let mut buf = vec![0f32; n];
    if env.get_float_array_region(&data, 0, &mut buf).is_ok() {
        j.host.song_feed_f32(sr as f32, ch as usize, &buf);
    }
}

/// One look of the chord view: [chord root (-1 none), quality (0 major, 1 minor, 2 augmented,
/// 3 flat five), key root (-1 none), key minor (0/1), margin, energy, alive (0/1)].
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeSongLook(env: JNIEnv, _c: JClass, h: jlong, out: JFloatArray) {
    let Some(j) = jam(h) else { return };
    let l = j.host.song_look();
    let (root, q, margin) = l.chord.map_or((-1.0, 0.0, 0.0), |c| (c.root as f32, c.q as i32 as f32, c.margin));
    let (kr, km) = l.key.map_or((-1.0, 0.0), |k| (k.root as f32, if k.minor { 1.0 } else { 0.0 }));
    // (then the chords before: how many, and each one's root and quality, oldest first)
    // (last: when the chord now began, and how far the music has come, in its own seconds)
    let mut v = [0f32; 16];
    v[..7].copy_from_slice(&[root, q, kr, km, margin, l.energy, if l.alive { 1.0 } else { 0.0 }]);
    v[7] = l.recent_n as f32;
    for (i, (r, rq)) in l.recent.iter().take(l.recent_n as usize).enumerate() {
        v[8 + 2 * i] = *r as f32;
        v[9 + 2 * i] = *rq as i32 as f32;
    }
    v[14] = l.began_s;
    v[15] = l.at_s;
    let _ = env.set_float_array_region(&out, 0, &v);
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeSongReset(_env: JNIEnv, _c: JClass, h: jlong, keep_key: jboolean) {
    if let Some(j) = jam(h) {
        j.host.song_reset(keep_key != JNI_FALSE);
    }
}

/// The demo song into the chord view (CI: no YouTube there), or stopped.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeSongDemo(_env: JNIEnv, _c: JClass, h: jlong, on: jboolean) {
    if let Some(j) = jam(h) {
        j.host.song_demo(on != JNI_FALSE);
    }
}

/// Note starts since cursor[0]: their frames and loudness (dB); cursor[0] moves on. Returns how many.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeOnsets(env: JNIEnv, _c: JClass, h: jlong, cursor: JLongArray, frames: JLongArray, dbs: JFloatArray) -> jint {
    let Some(j) = jam(h) else { return 0 };
    let mut cur = [0i64; 1];
    if env.get_long_array_region(&cursor, 0, &mut cur).is_err() {
        return 0;
    }
    let cap = env.get_array_length(&frames).unwrap_or(0).max(0) as usize;
    let mut ev = Vec::new();
    let mut next = j.host.shared.onsets.read_since(cur[0].max(0) as u64, &mut ev);
    if ev.len() > cap {
        // (only what fits; the rest next time)
        next -= (ev.len() - cap) as u64;
        ev.truncate(cap);
    }
    let f: Vec<i64> = ev.iter().map(|e| e.0 as i64).collect();
    let d: Vec<f32> = ev.iter().map(|e| e.1).collect();
    let _ = env.set_long_array_region(&frames, 0, &f);
    let _ = env.set_float_array_region(&dbs, 0, &d);
    let _ = env.set_long_array_region(&cursor, 0, &[next as i64]);
    ev.len() as jint
}

/// The click's grid: [on, anchor frame, its beat, frames per beat, beats per bar].
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeGrid(env: JNIEnv, _c: JClass, h: jlong, out: JDoubleArray) {
    let Some(j) = jam(h) else { return };
    let g = j.host.shared.grid();
    let _ = env.set_double_array_region(&out, 0, &[if g.on { 1.0 } else { 0.0 }, g.anchor, g.beat as f64, g.period, g.beats_per_bar as f64]);
}

/// The drummer: [mood, notes heard, frames per beat, the first beat's frame, kicks (bits), the bar he came in on].
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeDrummer(env: JNIEnv, _c: JClass, h: jlong, out: JDoubleArray) {
    let Some(j) = jam(h) else { return };
    let d = j.host.shared.drums.read();
    let _ = env.set_double_array_region(&out, 0, &[d.mood as f64, d.heard as f64, d.period, d.anchor, d.kicks as f64, d.enters as f64]);
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeRestartClick(_env: JNIEnv, _c: JClass, h: jlong) {
    if let Some(j) = jam(h) {
        j.host.shared.restart_click();
    }
}

/// The test source plays `midi` at engine frame `at` (TEST_SOURCE 3).
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeTestNote(_env: JNIEnv, _c: JClass, h: jlong, midi: jfloat, at: jlong) -> jboolean {
    match jam(h) {
        Some(j) if j.host.shared.notes.push(midi, at.max(0) as u64) => JNI_TRUE,
        _ => JNI_FALSE,
    }
}

/// Drops the test source's notes still to come (a demo lesson left part way).
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeTestClear(_env: JNIEnv, _c: JClass, h: jlong) {
    if let Some(j) = jam(h) {
        j.host.shared.notes.clear();
    }
}

/// From a sound leaving to it coming back in, frames (device + safety chain).
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeRoundTrip(_env: JNIEnv, _c: JClass, h: jlong) -> jint {
    jam(h).map(|j| j.host.shared.round_trip() as jint).unwrap_or(0)
}

/// Measures the card's delay now: [input ms, output ms, buffer frames, burst frames]; -1s when
/// it can't tell yet (or no card).
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeMeasure(env: JNIEnv, _c: JClass, h: jlong, out: JFloatArray) {
    let Some(j) = jam(h) else { return };
    let g = j.driver.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = [-1f32; 4];
    if let Some(d) = g.as_ref() {
        let sr = d.info.sample_rate.max(1) as f32;
        if let Some((i, o)) = d.measure() {
            r[0] = i * 1000.0 / sr;
            r[1] = o * 1000.0 / sr;
        }
        r[2] = d.buffer_frames() as f32;
        r[3] = d.info.burst as f32;
    }
    let _ = env.set_float_array_region(&out, 0, &r);
}

/// What was opened: [rate, in ch, out ch, burst, buffer, in excl, out excl, in float, out float,
/// in device, out device, low latency]; all 0 with no card.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeDeviceInfo(env: JNIEnv, _c: JClass, h: jlong, out: JIntArray) {
    let Some(j) = jam(h) else { return };
    let g = j.driver.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = [0i32; 12];
    if let Some(d) = g.as_ref() {
        let i = d.info;
        r = [
            i.sample_rate,
            i.in_channels,
            i.out_channels,
            i.burst,
            d.buffer_frames(),
            i.in_exclusive as i32,
            i.out_exclusive as i32,
            i.in_float as i32,
            i.out_float as i32,
            i.in_device,
            i.out_device,
            i.low_latency as i32,
        ];
    }
    let _ = env.set_int_array_region(&out, 0, &r);
}

/// The amp's tone curve (dB) at the given frequencies, for the panel's drawing.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeCurve(env: JNIEnv, _c: JClass, h: jlong, freqs: JFloatArray, out: JFloatArray) {
    let Some(j) = jam(h) else { return };
    let n = env.get_array_length(&freqs).unwrap_or(0).max(0) as usize;
    let mut f = vec![0f32; n];
    if env.get_float_array_region(&freqs, 0, &mut f).is_err() {
        return;
    }
    let mut o = vec![0f32; n];
    j.host.curve(&f, &mut o);
    let _ = env.set_float_array_region(&out, 0, &o);
}


/// Keeps `len` frames of the bass as it sounds, from engine frame `from` on.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeTapeRecord(_env: JNIEnv, _c: JClass, h: jlong, from: jlong, len: jint) -> jboolean {
    match jam(h) {
        Some(j) if j.host.shared.tape.record(from.max(0) as u64, len.max(0) as usize) => JNI_TRUE,
        _ => JNI_FALSE,
    }
}

/// What was kept so far, into `out`: how many samples.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeTapeRead(env: JNIEnv, _c: JClass, h: jlong, out: JShortArray) -> jint {
    let Some(j) = jam(h) else { return 0 };
    let n = env.get_array_length(&out).unwrap_or(0).max(0) as usize;
    let mut v = vec![0i16; n.min(crate::tape::TAPE_LEN)];
    let got = j.host.shared.tape.recorded(&mut v);
    if env.set_short_array_region(&out, 0, &v[..got]).is_err() {
        return 0;
    }
    got as jint
}

/// Puts `n` samples in place to be played back.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeTapeLoad(env: JNIEnv, _c: JClass, h: jlong, data: JShortArray, n: jint) -> jint {
    let Some(j) = jam(h) else { return 0 };
    let len = env.get_array_length(&data).unwrap_or(0).max(0);
    let mut v = vec![0i16; n.clamp(0, len) as usize];
    if env.get_short_array_region(&data, 0, &mut v).is_err() {
        return 0;
    }
    j.host.shared.tape.load(&v) as jint
}

/// Plays it, its first sample on engine frame `from`.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeTapePlay(_env: JNIEnv, _c: JClass, h: jlong, from: jlong, gain: jfloat) {
    if let Some(j) = jam(h) {
        j.host.shared.tape.play(from.max(0) as u64, gain);
    }
}

/// Neither records nor plays any more.
#[no_mangle]
pub extern "system" fn Java_com_lumera_app_jam_JamNative_nativeTapeStop(_env: JNIEnv, _c: JClass, h: jlong) {
    if let Some(j) = jam(h) {
        j.host.shared.tape.stop();
    }
}
