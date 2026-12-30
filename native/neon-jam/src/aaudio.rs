//! The sound card, through Android's AAudio, as one full-duplex stream: the output's callback
//! reads what the input has gathered (never waiting for it) and plays the engine's answer in the
//! same breath, the way Oboe's FullDuplexStream does. AAudio is reached with dlopen, so nothing
//! links against a newer Android than the app's.

#![allow(unused_unsafe)]

use std::ffi::{c_void, CStr};
use std::os::raw::{c_char, c_int};
use std::ptr;
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
use std::sync::Arc;

use crate::engine::{Engine, Shared, C_DRIFT, C_XRUNS, S_DISCONNECTED, S_ERROR, S_EXCLUSIVE, S_RUNNING};

type Stream = c_void;
type Builder = c_void;
type DataCb = extern "C" fn(*mut Stream, *mut c_void, *mut c_void, i32) -> i32;
type ErrorCb = extern "C" fn(*mut Stream, *mut c_void, i32);

const DIRECTION_OUTPUT: i32 = 0;
const DIRECTION_INPUT: i32 = 1;
const SHARING_EXCLUSIVE: i32 = 0;
const SHARING_SHARED: i32 = 1;
const FORMAT_I16: i32 = 1;
const FORMAT_FLOAT: i32 = 2;
const PERF_LOW_LATENCY: i32 = 12;
const USAGE_GAME: i32 = 14;
const CONTENT_MUSIC: i32 = 2;
const PRESET_UNPROCESSED: i32 = 9;
const PRESET_VOICE_PERFORMANCE: i32 = 10;
const CALLBACK_CONTINUE: i32 = 0;
const STATE_STOPPING: i32 = 9;
const CLOCK_MONOTONIC: i32 = 1;

extern "C" {
    fn dlopen(filename: *const c_char, flag: c_int) -> *mut c_void;
    fn dlsym(handle: *mut c_void, symbol: *const c_char) -> *mut c_void;
}
const RTLD_NOW: c_int = 2;

macro_rules! api {
    ($($name:ident : fn($($arg:ty),*) -> $ret:ty, $req:literal;)*) => {
        #[allow(non_snake_case)]
        struct Api { $($name: Option<unsafe extern "C" fn($($arg),*) -> $ret>,)* }
        impl Api {
            fn load() -> Option<Api> {
                unsafe {
                    let h = dlopen(b"libaaudio.so\0".as_ptr() as *const c_char, RTLD_NOW);
                    if h.is_null() {
                        return None;
                    }
                    let api = Api { $($name: {
                        let p = dlsym(h, concat!(stringify!($name), "\0").as_ptr() as *const c_char);
                        if p.is_null() { None } else { Some(std::mem::transmute::<*mut c_void, unsafe extern "C" fn($($arg),*) -> $ret>(p)) }
                    },)* };
                    // (everything marked needed must be there; the rest is Android 9+)
                    $( if $req && api.$name.is_none() { return None; } )*
                    Some(api)
                }
            }
        }
    };
}

api! {
    AAudio_createStreamBuilder: fn(*mut *mut Builder) -> i32, true;
    AAudio_convertResultToText: fn(i32) -> *const c_char, true;
    AAudioStreamBuilder_setDeviceId: fn(*mut Builder, i32) -> (), true;
    AAudioStreamBuilder_setDirection: fn(*mut Builder, i32) -> (), true;
    AAudioStreamBuilder_setSharingMode: fn(*mut Builder, i32) -> (), true;
    AAudioStreamBuilder_setSampleRate: fn(*mut Builder, i32) -> (), true;
    AAudioStreamBuilder_setChannelCount: fn(*mut Builder, i32) -> (), true;
    AAudioStreamBuilder_setFormat: fn(*mut Builder, i32) -> (), true;
    AAudioStreamBuilder_setPerformanceMode: fn(*mut Builder, i32) -> (), true;
    AAudioStreamBuilder_setDataCallback: fn(*mut Builder, Option<DataCb>, *mut c_void) -> (), true;
    AAudioStreamBuilder_setErrorCallback: fn(*mut Builder, Option<ErrorCb>, *mut c_void) -> (), true;
    AAudioStreamBuilder_setUsage: fn(*mut Builder, i32) -> (), false;
    AAudioStreamBuilder_setContentType: fn(*mut Builder, i32) -> (), false;
    AAudioStreamBuilder_setInputPreset: fn(*mut Builder, i32) -> (), false;
    AAudioStreamBuilder_openStream: fn(*mut Builder, *mut *mut Stream) -> i32, true;
    AAudioStreamBuilder_delete: fn(*mut Builder) -> i32, true;
    AAudioStream_requestStart: fn(*mut Stream) -> i32, true;
    AAudioStream_requestStop: fn(*mut Stream) -> i32, true;
    AAudioStream_close: fn(*mut Stream) -> i32, true;
    AAudioStream_waitForStateChange: fn(*mut Stream, i32, *mut i32, i64) -> i32, true;
    AAudioStream_getState: fn(*mut Stream) -> i32, true;
    AAudioStream_read: fn(*mut Stream, *mut c_void, i32, i64) -> i32, true;
    AAudioStream_getSampleRate: fn(*mut Stream) -> i32, true;
    AAudioStream_getChannelCount: fn(*mut Stream) -> i32, true;
    AAudioStream_getFormat: fn(*mut Stream) -> i32, true;
    AAudioStream_getSharingMode: fn(*mut Stream) -> i32, true;
    AAudioStream_getFramesPerBurst: fn(*mut Stream) -> i32, true;
    AAudioStream_getBufferSizeInFrames: fn(*mut Stream) -> i32, true;
    AAudioStream_setBufferSizeInFrames: fn(*mut Stream, i32) -> i32, true;
    AAudioStream_getBufferCapacityInFrames: fn(*mut Stream) -> i32, true;
    AAudioStream_getXRunCount: fn(*mut Stream) -> i32, true;
    AAudioStream_getDeviceId: fn(*mut Stream) -> i32, true;
    AAudioStream_getPerformanceMode: fn(*mut Stream) -> i32, true;
    AAudioStream_getFramesWritten: fn(*mut Stream) -> i64, true;
    AAudioStream_getFramesRead: fn(*mut Stream) -> i64, true;
    AAudioStream_getTimestamp: fn(*mut Stream, i32, *mut i64, *mut i64) -> i32, true;
}

macro_rules! call {
    ($api:expr, $name:ident ( $($a:expr),* )) => {
        unsafe { ($api.$name.expect(stringify!($name)))($($a),*) }
    };
}

/// What was opened, for the panel's "Sound card" line and the logs.
#[derive(Clone, Copy, Debug, Default)]
pub struct Info {
    pub sample_rate: i32,
    pub in_channels: i32,
    pub out_channels: i32,
    pub burst: i32,
    pub buffer: i32,
    pub in_exclusive: bool,
    pub out_exclusive: bool,
    pub in_float: bool,
    pub out_float: bool,
    pub in_device: i32,
    pub out_device: i32,
    pub low_latency: bool,
}

/// Lives behind the callback's user pointer: touched only on the audio thread once started.
struct Duplex {
    api: Arc<Api>,
    input: *mut Stream,
    output: *mut Stream,
    engine: Engine,
    shared: Arc<Shared>,
    in_ch: usize,
    out_ch: usize,
    in_float: bool,
    out_float: bool,
    in_f: Vec<f32>,
    in_i: Vec<i16>,
    out_f: Vec<f32>,
    drain: u32,
    cushion: u32,
    discard: u32,
    burst: i32,
    xruns: i32,
    checks: u32,
    stopping: Arc<AtomicBool>,
    /// A stop asked for: 0 none, 1 fade now, 2 faded (the callback says so; stop() then ends it).
    fade: Arc<AtomicU32>,
    fading: bool,
    /// The input's last sample per channel (for [fill_short]).
    last_in: [f32; 2],
    /// The input's own burst (USB input lands in chunks of it).
    in_burst: i32,
    /// Drift: the lowest input fill over the current quarter second, the frames counted in it,
    /// the frames still to drop (a few per correction, crossfaded) and a ramp in after a big skip.
    trough: i64,
    win: usize,
    pending_drop: i64,
    ramp_in: usize,
    /// Frames in a row with no input at all (a stalled input is an error, not a silent "Live").
    starved: usize,
    /// The input failed: the sound fades out, then the callback stops.
    failing: bool,
}

// (the raw stream pointers are only used by the callback thread and by stop() after the callback ended)
unsafe impl Send for Duplex {}

extern "C" fn on_audio(_s: *mut Stream, user: *mut c_void, data: *mut c_void, frames: i32) -> i32 {
    let d = unsafe { &mut *(user as *mut Duplex) };
    let n = frames.max(0) as usize;
    if d.stopping.load(Ordering::Acquire) {
        d.silence(data, n);
        return CALLBACK_CONTINUE;
    }
    // A panic in the sound (a bug) never leaves this thread: silence from here on and the error
    // flag up, and the app stops and starts again from its own thread (unwinding out of an
    // extern "C" callback would abort the whole OS app).
    let dp: *mut Duplex = d;
    let ok = crate::dsp::flush_denormals(|| std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| render(unsafe { &mut *dp }, data, n))));
    if ok.is_err() {
        let d = unsafe { &mut *dp };
        d.stopping.store(true, Ordering::Release);
        d.silence(data, n);
        d.shared.set_state(S_ERROR, true);
        d.shared.set_state(S_RUNNING, false);
    }
    CALLBACK_CONTINUE
}

/// One callback's sound: the input read, the engine run, the output written.
fn render(d: &mut Duplex, data: *mut c_void, n: usize) {
    // a stop: the sound fades over a few ms here, on the audio thread, before the stream ends
    if !d.fading && d.fade.load(Ordering::Acquire) == 1 {
        d.fading = true;
        d.engine.fade_out();
    }
    let mut done = 0;
    while done < n {
        // (a callback bigger than the buffers is worked through in pieces)
        let k = (n - done).min(d.out_f.len() / d.out_ch.max(1)).min(d.in_f.len() / d.in_ch.max(1));
        if k == 0 {
            break;
        }
        let got = d.read_input(k);
        d.fill_short(got, k);
        let out_ch = d.out_ch;
        let (inp, out) = (&d.in_f[..k * d.in_ch], &mut d.out_f[..k * out_ch]);
        d.engine.process(inp, d.in_ch, out, out_ch, k);
        d.write_output(data, done, k);
        done += k;
    }
    if done < n {
        d.silence_from(data, done, n);
    }
    d.tune_buffer();
    if d.fading && d.engine.faded() {
        d.fade.store(2, Ordering::Release);
        if d.failing {
            d.stopping.store(true, Ordering::Release);
        }
    }
}

extern "C" fn on_error(_s: *mut Stream, user: *mut c_void, err: i32) {
    // (never close a stream here: the app hears the flag and starts again from its own thread)
    let d = unsafe { &*(user as *const Duplex) };
    d.stopping.store(true, Ordering::Release);
    d.shared.set_state(S_DISCONNECTED, err == -899);
    d.shared.set_state(S_ERROR, err != -899);
    d.shared.set_state(S_RUNNING, false);
}

impl Duplex {
    /// Reads up to `k` frames of input without waiting, after the start-up rounds: drain what
    /// piled up before the output ran, give the input a burst of cushion, drop a few more rounds
    /// while both settle. Returns the frames read.
    fn read_input(&mut self, k: usize) -> usize {
        if self.input.is_null() || self.in_ch == 0 {
            return 0;
        }
        let ptr: *mut c_void = if self.in_float { self.in_f.as_mut_ptr() as *mut c_void } else { self.in_i.as_mut_ptr() as *mut c_void };
        if self.drain > 0 {
            let mut total = 0;
            loop {
                let r = call!(self.api, AAudioStream_read(self.input, ptr, k as i32, 0));
                if r <= 0 {
                    break;
                }
                total += r;
            }
            if total > 0 {
                self.drain -= 1;
                self.starved = 0;
            } else {
                // (an input that never sends its first block: it was drained for, "Live" and
                // silent, for as long as the card stayed in; a slow adapter gets 2 s to begin)
                self.starve(k, 2.0);
            }
            return 0;
        }
        if self.cushion > 0 {
            self.cushion -= 1;
            return 0;
        }
        // Two clocks (an iRig adapter in, the TV out; or the Scarlett in, HDMI out) drift apart.
        // The input lands in chunks, so the fill at one moment says nothing: what counts is the
        // lowest it got over a quarter second. Above two bursts of slack, the excess goes a few
        // frames at a time, each drop crossfaded over 32 frames (no splice to hear); a pile-up
        // (after a stall) goes at once, the sound ramped in from where it was. When the input
        // runs behind, the short block is held and faded ([fill_short]), never a step to zero.
        let mut drop = 0usize;
        if self.discard == 0 && self.burst > 0 {
            let avail = call!(self.api, AAudioStream_getFramesWritten(self.input)) - call!(self.api, AAudioStream_getFramesRead(self.input));
            self.trough = self.trough.min(avail);
            self.win += k;
            if self.win as f32 >= self.engine.sample_rate() * 0.25 {
                let slack = 2 * self.burst.max(self.in_burst) as i64;
                let excess = self.trough - k as i64 - slack;
                if excess > 0 {
                    self.pending_drop = excess;
                }
                self.trough = i64::MAX;
                self.win = 0;
            }
            if self.pending_drop > (self.engine.sample_rate() * 0.01) as i64 {
                let mut left = self.pending_drop;
                while left > 0 {
                    let c = left.min(k as i64) as i32;
                    let r = call!(self.api, AAudioStream_read(self.input, ptr, c, 0));
                    if r <= 0 {
                        break;
                    }
                    left -= r as i64;
                    self.shared.add_counter(C_DRIFT, r as u64);
                }
                self.pending_drop = 0;
                self.ramp_in = 32;
            } else if self.pending_drop > 0 {
                drop = self.pending_drop.min(4) as usize;
                self.pending_drop -= drop as i64;
            }
        }
        let r = call!(self.api, AAudioStream_read(self.input, ptr, (k + drop) as i32, 0));
        if r < 0 {
            // the way in failed while the way out still runs: said, so the app starts again
            // (never "Live" with a silent input), the sound faded out first (no step to zero)
            self.shared.set_state(S_DISCONNECTED, r == -899);
            self.shared.set_state(S_ERROR, r != -899);
            self.fail();
            return 0;
        }
        let mut got = r as usize;
        if self.discard > 0 {
            self.discard -= 1;
            return 0;
        }
        // nothing at all for 300 ms: the input stalled (an adapter that stopped sending)
        if got == 0 {
            self.starve(k, 0.3);
            return 0;
        }
        self.starved = 0;
        if !self.in_float {
            for i in 0..got * self.in_ch {
                self.in_f[i] = self.in_i[i] as f32 * (1.0 / 32_768.0);
            }
        }
        let ch = self.in_ch;
        if drop > 0 {
            if got <= drop {
                return 0;
            }
            // the frames slide `drop` ahead: the first 32 cross from where the stream was to
            // where it now is (read ahead of where it writes, so in place is safe)
            let n = got - drop;
            let m = n.min(32);
            for i in 0..n {
                for c in 0..ch {
                    let new = self.in_f[(i + drop) * ch + c];
                    self.in_f[i * ch + c] = if i < m {
                        let w = (i + 1) as f32 / (m + 1) as f32;
                        self.in_f[i * ch + c] * (1.0 - w) + new * w
                    } else {
                        new
                    };
                }
            }
            self.shared.add_counter(C_DRIFT, drop as u64);
            got = n;
        }
        if self.ramp_in > 0 {
            // after a big skip: in from the last sample heard
            let m = got.min(self.ramp_in);
            for i in 0..m {
                let w = (i + 1) as f32 / (m + 1) as f32;
                for c in 0..ch.min(2) {
                    let v = &mut self.in_f[i * ch + c];
                    *v = self.last_in[c] * (1.0 - w) + *v * w;
                }
            }
            self.ramp_in = 0;
        }
        got
    }

    /// A block with nothing from the input: after `limit` seconds of them the input has stalled.
    fn starve(&mut self, k: usize, limit: f32) {
        self.starved += k;
        if self.starved as f32 > self.engine.sample_rate() * limit && !self.failing {
            self.shared.set_state(S_ERROR, true);
            self.fail();
        }
    }

    /// The input failed: fade out (the callback stops once faded), the app restarts it.
    fn fail(&mut self) {
        self.failing = true;
        let _ = self.fade.compare_exchange(0, 1, Ordering::AcqRel, Ordering::Acquire);
    }

    /// The input's frames past `got` (a short read): each channel's last sample held and faded
    /// out over the gap, so a late input never cuts to zero with a click.
    fn fill_short(&mut self, got: usize, k: usize) {
        let ch = self.in_ch;
        if ch == 0 || got >= k {
            if got > 0 && ch > 0 {
                for c in 0..ch.min(2) {
                    self.last_in[c] = self.in_f[(got - 1) * ch + c];
                }
            }
            return;
        }
        for c in 0..ch {
            let mut v = if c < 2 { self.last_in[c] } else { 0.0 };
            if got > 0 {
                v = self.in_f[(got - 1) * ch + c];
            }
            for i in got..k {
                v *= 0.96;
                self.in_f[i * ch + c] = v;
            }
            if c < 2 {
                self.last_in[c] = v;
            }
        }
    }

    fn write_output(&mut self, data: *mut c_void, at: usize, k: usize) {
        let ch = self.out_ch;
        if self.out_float {
            let out = unsafe { std::slice::from_raw_parts_mut((data as *mut f32).add(at * ch), k * ch) };
            out.copy_from_slice(&self.out_f[..k * ch]);
        } else {
            let out = unsafe { std::slice::from_raw_parts_mut((data as *mut i16).add(at * ch), k * ch) };
            for (o, v) in out.iter_mut().zip(self.out_f.iter()) {
                *o = (v.clamp(-1.0, 1.0) * 32_767.0) as i16;
            }
        }
    }

    fn silence(&mut self, data: *mut c_void, n: usize) {
        self.silence_from(data, 0, n);
    }

    fn silence_from(&mut self, data: *mut c_void, from: usize, n: usize) {
        let ch = self.out_ch;
        unsafe {
            if self.out_float {
                ptr::write_bytes((data as *mut f32).add(from * ch), 0, (n - from) * ch);
            } else {
                ptr::write_bytes((data as *mut i16).add(from * ch), 0, (n - from) * ch);
            }
        }
    }

    /// Every ~50 callbacks: a missed block grows the output buffer by one burst (as Oboe's
    /// latency tuner), so it settles at the smallest size this box can keep up with.
    fn tune_buffer(&mut self) {
        self.checks += 1;
        if self.checks < 50 {
            return;
        }
        self.checks = 0;
        let x = call!(self.api, AAudioStream_getXRunCount(self.output));
        if x > self.xruns {
            self.shared.add_counter(C_XRUNS, (x - self.xruns) as u64);
            self.xruns = x;
            let size = call!(self.api, AAudioStream_getBufferSizeInFrames(self.output));
            let cap = call!(self.api, AAudioStream_getBufferCapacityInFrames(self.output));
            if size + self.burst <= cap {
                call!(self.api, AAudioStream_setBufferSizeInFrames(self.output, size + self.burst));
            }
        }
    }
}

/// The running stream pair.
pub struct Driver {
    api: Arc<Api>,
    duplex: *mut Duplex,
    stopping: Arc<AtomicBool>,
    fade: Arc<AtomicU32>,
    pub info: Info,
}

unsafe impl Send for Driver {}
unsafe impl Sync for Driver {}

fn text(api: &Api, r: i32) -> String {
    let p = call!(api, AAudio_convertResultToText(r));
    if p.is_null() {
        return format!("{r}");
    }
    unsafe { CStr::from_ptr(p) }.to_string_lossy().into_owned()
}

#[allow(clippy::too_many_arguments)]
fn open(api: &Api, dir: i32, device: i32, sr: i32, ch: i32, exclusive: bool, cb: Option<(DataCb, ErrorCb, *mut c_void)>) -> Result<*mut Stream, i32> {
    let mut b: *mut Builder = ptr::null_mut();
    let r = call!(api, AAudio_createStreamBuilder(&mut b));
    if r < 0 {
        return Err(r);
    }
    call!(api, AAudioStreamBuilder_setDirection(b, dir));
    call!(api, AAudioStreamBuilder_setDeviceId(b, device));
    call!(api, AAudioStreamBuilder_setSharingMode(b, if exclusive { SHARING_EXCLUSIVE } else { SHARING_SHARED }));
    call!(api, AAudioStreamBuilder_setPerformanceMode(b, PERF_LOW_LATENCY));
    call!(api, AAudioStreamBuilder_setFormat(b, FORMAT_FLOAT));
    if sr > 0 {
        call!(api, AAudioStreamBuilder_setSampleRate(b, sr));
    }
    if ch > 0 {
        call!(api, AAudioStreamBuilder_setChannelCount(b, ch));
    }
    if dir == DIRECTION_OUTPUT {
        if let Some(f) = api.AAudioStreamBuilder_setUsage {
            unsafe { f(b, USAGE_GAME) };
        }
        if let Some(f) = api.AAudioStreamBuilder_setContentType {
            unsafe { f(b, CONTENT_MUSIC) };
        }
    } else if let Some(f) = api.AAudioStreamBuilder_setInputPreset {
        // (no voice processing at all: the cable's sound as it is)
        unsafe { f(b, PRESET_UNPROCESSED) };
    }
    if let Some((d, e, user)) = cb {
        call!(api, AAudioStreamBuilder_setDataCallback(b, Some(d), user));
        call!(api, AAudioStreamBuilder_setErrorCallback(b, Some(e), user));
    }
    let mut s: *mut Stream = ptr::null_mut();
    let r = call!(api, AAudioStreamBuilder_openStream(b, &mut s));
    call!(api, AAudioStreamBuilder_delete(b));
    if r < 0 || s.is_null() {
        // (some boxes refuse UNPROCESSED for a USB card: try the music preset before giving up)
        if dir == DIRECTION_INPUT && api.AAudioStreamBuilder_setInputPreset.is_some() && cb.is_none() {
            let mut b: *mut Builder = ptr::null_mut();
            if call!(api, AAudio_createStreamBuilder(&mut b)) >= 0 {
                call!(api, AAudioStreamBuilder_setDirection(b, dir));
                call!(api, AAudioStreamBuilder_setDeviceId(b, device));
                call!(api, AAudioStreamBuilder_setSharingMode(b, SHARING_SHARED));
                call!(api, AAudioStreamBuilder_setPerformanceMode(b, PERF_LOW_LATENCY));
                call!(api, AAudioStreamBuilder_setFormat(b, FORMAT_FLOAT));
                if sr > 0 {
                    call!(api, AAudioStreamBuilder_setSampleRate(b, sr));
                }
                unsafe { (api.AAudioStreamBuilder_setInputPreset.unwrap())(b, PRESET_VOICE_PERFORMANCE) };
                let mut s2: *mut Stream = ptr::null_mut();
                let r2 = call!(api, AAudioStreamBuilder_openStream(b, &mut s2));
                call!(api, AAudioStreamBuilder_delete(b));
                if r2 >= 0 && !s2.is_null() {
                    return Ok(s2);
                }
            }
        }
        return Err(if r < 0 { r } else { -1 });
    }
    Ok(s)
}

fn close(api: &Api, s: *mut Stream) {
    if s.is_null() {
        return;
    }
    call!(api, AAudioStream_requestStop(s));
    let mut next = 0;
    let st = call!(api, AAudioStream_getState(s));
    if st == STATE_STOPPING {
        call!(api, AAudioStream_waitForStateChange(s, STATE_STOPPING, &mut next, 500_000_000));
    }
    call!(api, AAudioStream_close(s));
}

impl Driver {
    /// Opens the pair and starts. `in_device`/`out_device` are Android AudioDeviceInfo ids (0 =
    /// the system's choice); the output's rate is the one both use.
    pub fn start(shared: Arc<Shared>, in_device: i32, out_device: i32, want_sr: i32, exclusive: bool) -> Result<Driver, String> {
        let api = Arc::new(Api::load().ok_or_else(|| "AAudio is not on this box".to_string())?);
        let stopping = Arc::new(AtomicBool::new(false));
        let fade = Arc::new(AtomicU32::new(0));
        // the duplex first (the output's callback needs its address), its streams after
        let d = Box::into_raw(Box::new(Duplex {
            api: api.clone(),
            input: ptr::null_mut(),
            output: ptr::null_mut(),
            engine: Engine::new(shared.clone(), if want_sr > 0 { want_sr as f32 } else { 48_000.0 }),
            shared: shared.clone(),
            in_ch: 0,
            out_ch: 2,
            in_float: true,
            out_float: true,
            in_f: Vec::new(),
            in_i: Vec::new(),
            out_f: Vec::new(),
            drain: 20,
            cushion: 1,
            discard: 30,
            burst: 0,
            xruns: 0,
            checks: 0,
            stopping: stopping.clone(),
            fade: fade.clone(),
            fading: false,
            last_in: [0.0; 2],
            in_burst: 0,
            trough: i64::MAX,
            win: 0,
            pending_drop: 0,
            ramp_in: 0,
            starved: 0,
            failing: false,
        }));
        let fail = |msg: String, d: *mut Duplex| -> Result<Driver, String> {
            unsafe {
                close(&(*d).api, (*d).output);
                close(&(*d).api, (*d).input);
                drop(Box::from_raw(d));
            }
            Err(msg)
        };
        // The way out is always shared: YouTube (and the practice app's own sounds) play on the same
        // speakers at the same time, which an exclusive stream would shut out. Only the way in may
        // be exclusive (nothing else listens to the sound card's input).
        let out = match open(&api, DIRECTION_OUTPUT, out_device, want_sr, 2, false, Some((on_audio, on_error, d as *mut c_void))) {
            Ok(s) => s,
            Err(r) => return fail(format!("output: {}", text(&api, r)), d),
        };
        let sr = call!(api, AAudioStream_getSampleRate(out));
        let input = match open(&api, DIRECTION_INPUT, in_device, sr, 0, exclusive, None) {
            Ok(s) => s,
            Err(_) if exclusive => match open(&api, DIRECTION_INPUT, in_device, sr, 0, false, None) {
                Ok(s) => s,
                Err(r) => {
                    unsafe { (*d).output = out };
                    return fail(format!("input: {}", text(&api, r)), d);
                }
            },
            Err(r) => {
                unsafe { (*d).output = out };
                return fail(format!("input: {}", text(&api, r)), d);
            }
        };
        let info = Info {
            sample_rate: sr,
            in_channels: call!(api, AAudioStream_getChannelCount(input)),
            out_channels: call!(api, AAudioStream_getChannelCount(out)),
            burst: call!(api, AAudioStream_getFramesPerBurst(out)),
            buffer: 0,
            in_exclusive: call!(api, AAudioStream_getSharingMode(input)) == SHARING_EXCLUSIVE,
            out_exclusive: call!(api, AAudioStream_getSharingMode(out)) == SHARING_EXCLUSIVE,
            in_float: call!(api, AAudioStream_getFormat(input)) == FORMAT_FLOAT,
            out_float: call!(api, AAudioStream_getFormat(out)) == FORMAT_FLOAT,
            in_device: call!(api, AAudioStream_getDeviceId(input)),
            out_device: call!(api, AAudioStream_getDeviceId(out)),
            low_latency: call!(api, AAudioStream_getPerformanceMode(out)) == PERF_LOW_LATENCY,
        };
        let in_rate = call!(api, AAudioStream_getSampleRate(input));
        if in_rate != sr {
            unsafe {
                (*d).input = input;
                (*d).output = out;
            }
            return fail(format!("the card's input runs at {in_rate} Hz and its output at {sr} Hz"), d);
        }
        let fmt_ok = |f: i32| f == FORMAT_FLOAT || f == FORMAT_I16;
        if !fmt_ok(call!(api, AAudioStream_getFormat(input))) || !fmt_ok(call!(api, AAudioStream_getFormat(out))) {
            unsafe {
                (*d).input = input;
                (*d).output = out;
            }
            return fail("an unknown sample format".into(), d);
        }
        // the smallest buffer that holds: two bursts to start, the tuner grows it on a missed block
        let burst = info.burst.max(16);
        call!(api, AAudioStream_setBufferSizeInFrames(out, burst * 2));
        let cap = call!(api, AAudioStream_getBufferCapacityInFrames(out)).max(burst * 4).max(1024) as usize;
        unsafe {
            let dd = &mut *d;
            dd.input = input;
            dd.output = out;
            dd.in_ch = info.in_channels.max(1) as usize;
            dd.out_ch = info.out_channels.max(1) as usize;
            dd.in_float = info.in_float;
            dd.out_float = info.out_float;
            // (room for a few frames more than a block: a drift correction reads them in one go)
            dd.in_f = vec![0.0; (cap + 8) * dd.in_ch];
            dd.in_i = vec![0; (cap + 8) * dd.in_ch];
            dd.in_burst = call!(api, AAudioStream_getFramesPerBurst(input)).max(1);
            dd.out_f = vec![0.0; cap * dd.out_ch];
            dd.burst = burst;
            dd.xruns = call!(api, AAudioStream_getXRunCount(out));
            if (dd.engine.sample_rate() - sr as f32).abs() > 0.5 {
                dd.engine = Engine::new(shared.clone(), sr as f32);
            }
            dd.engine.open();
        }
        // input first, so it is gathering when the output asks
        let r = call!(api, AAudioStream_requestStart(input));
        if r < 0 {
            return fail(format!("input start: {}", text(&api, r)), d);
        }
        let r = call!(api, AAudioStream_requestStart(out));
        if r < 0 {
            return fail(format!("output start: {}", text(&api, r)), d);
        }
        shared.set_state(S_DISCONNECTED, false);
        shared.set_state(S_ERROR, false);
        shared.set_state(S_EXCLUSIVE, info.in_exclusive);
        shared.set_state(S_RUNNING, true);
        let mut info = info;
        info.buffer = call!(api, AAudioStream_getBufferSizeInFrames(out));
        Ok(Driver { api, duplex: d, stopping, fade, info })
    }

    /// Round trip as the streams' clocks tell it, frames: what the output still holds plus what the
    /// input has gathered but not been read. None until both have a timestamp.
    pub fn measure(&self) -> Option<(f32, f32)> {
        let d = unsafe { &*self.duplex };
        let (mut pos, mut t) = (0i64, 0i64);
        let now = {
            // (a timespec: two C longs, 32 or 64 bits by the build)
            let mut ts = std::mem::MaybeUninit::<[std::os::raw::c_long; 2]>::uninit();
            extern "C" {
                fn clock_gettime(clk: c_int, tp: *mut c_void) -> c_int;
            }
            unsafe {
                clock_gettime(CLOCK_MONOTONIC, ts.as_mut_ptr() as *mut c_void);
                let ts = ts.assume_init();
                ts[0] as i64 * 1_000_000_000 + ts[1] as i64
            }
        };
        let sr = self.info.sample_rate.max(1) as f64;
        if call!(self.api, AAudioStream_getTimestamp(d.output, CLOCK_MONOTONIC, &mut pos, &mut t)) < 0 {
            return None;
        }
        let written = call!(self.api, AAudioStream_getFramesWritten(d.output));
        // (frames written but not yet heard, as of now)
        let out_frames = (written - pos) as f64 - (now - t) as f64 * sr / 1e9;
        if call!(self.api, AAudioStream_getTimestamp(d.input, CLOCK_MONOTONIC, &mut pos, &mut t)) < 0 {
            return None;
        }
        let read = call!(self.api, AAudioStream_getFramesRead(d.input));
        // (frames the card has taken in but we have not read yet, as of now)
        let in_frames = (pos - read) as f64 + (now - t) as f64 * sr / 1e9;
        let o = out_frames.max(0.0) as f32;
        let i = in_frames.max(0.0) as f32;
        d.shared.set_device_latency((o + i) as u32);
        Some((i, o))
    }

    pub fn buffer_frames(&self) -> i32 {
        let d = unsafe { &*self.duplex };
        call!(self.api, AAudioStream_getBufferSizeInFrames(d.output))
    }

    pub fn stop(&mut self) {
        if self.duplex.is_null() {
            return;
        }
        // fade first (the callback turns it down over a few ms and says when it is silent), at
        // most 80 ms: a stream that has stopped calling back has nothing left to hear
        if !self.stopping.load(Ordering::Acquire) {
            self.fade.store(1, Ordering::Release);
            let t0 = std::time::Instant::now();
            while self.fade.load(Ordering::Acquire) != 2 && t0.elapsed() < std::time::Duration::from_millis(80) {
                std::thread::sleep(std::time::Duration::from_millis(2));
            }
        }
        self.stopping.store(true, Ordering::Release);
        unsafe {
            let d = &mut *self.duplex;
            d.shared.set_state(S_RUNNING, false);
            // (the output first: its callback is the one that reads the input)
            close(&self.api, d.output);
            close(&self.api, d.input);
            drop(Box::from_raw(self.duplex));
        }
        self.duplex = ptr::null_mut();
    }
}

impl Drop for Driver {
    fn drop(&mut self) {
        self.stop();
    }
}
