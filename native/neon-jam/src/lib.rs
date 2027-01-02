//! Neon Tokyo OS's bass and guitar engine: the cable in, amps and pedals, a safety chain no
//! sound can get past, a tuner and note starts for the practice app, out to the speakers with as
//! little delay as the box allows (AAudio, full duplex).

pub mod amps;
pub mod chords;
pub mod drummer;
pub mod dsp;
pub mod engine;
pub mod fx;
pub mod host;
pub mod params;
pub mod pitch;
pub mod presets;
pub mod rig;
pub mod safety;
pub mod sim;
pub mod tape;
pub mod testsrc;

#[cfg(target_os = "android")]
mod aaudio;
#[cfg(target_os = "android")]
mod jni_api;
