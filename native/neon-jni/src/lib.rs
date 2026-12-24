//! Neon Tokyo's hot data paths in Rust, for the Google TV app on the TCL TVs (32-bit ARM Cortex-A55
//! cores, 2.4 GB): the IPTV guide ([xmltv]) and playlists ([m3u]), each fed the download as it
//! arrives in chunks and handing back one byte array for Kotlin to read. Kotlin keeps its own
//! readers as the fallback when this library can't load.

pub mod m3u;
pub mod out;
pub mod text;
pub mod xmltv;

use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jbyteArray, jint, jlong};
use jni::JNIEnv;

/// A parser and its scratch buffer for the chunks Kotlin hands over.
struct Handle<T> {
    parser: T,
    scratch: Vec<i8>,
}

impl<T> Handle<T> {
    fn new(parser: T) -> jlong {
        Box::into_raw(Box::new(Handle { parser, scratch: Vec::new() })) as jlong
    }
}

/// # Safety
/// `h` must come from the matching `*Open` and not be finished or freed.
unsafe fn handle<'a, T>(h: jlong) -> &'a mut Handle<T> {
    &mut *(h as *mut Handle<T>)
}

/// Feeds `len` bytes of `data` to the handle's parser, through its scratch buffer.
fn feed_with<T>(env: &mut JNIEnv, h: &mut Handle<T>, data: &JByteArray, len: jint, feed: impl FnOnce(&mut T, &[u8])) {
    let len = len.max(0) as usize;
    let mut scratch = std::mem::take(&mut h.scratch);
    if scratch.len() < len {
        scratch.resize(len, 0);
    }
    if env.get_byte_array_region(data, 0, &mut scratch[..len]).is_ok() {
        // (i8 and u8 have one layout)
        let bytes = unsafe { std::slice::from_raw_parts(scratch.as_ptr() as *const u8, len) };
        feed(&mut h.parser, bytes);
    }
    h.scratch = scratch;
}

fn to_java(env: &mut JNIEnv, bytes: Vec<u8>) -> jbyteArray {
    match env.byte_array_from_slice(&bytes) {
        Ok(a) => a.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

// ---- the guide ----

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_lumera_app_fast_NeonFast_guideOpen(
    mut env: JNIEnv,
    _class: JClass,
    wanted: JString,
    from: jlong,
    until: jlong,
    detail_until: jlong,
    max_per: jint,
    max_desc: jint,
    local_offset_ms: jlong,
) -> jlong {
    let wanted: String = match env.get_string(&wanted) {
        Ok(s) => s.into(),
        Err(_) => return 0,
    };
    let ids = wanted.split('\n').filter(|s| !s.is_empty()).map(str::to_string).collect::<Vec<_>>();
    Handle::new(xmltv::Guide::new(ids, from, until, detail_until, max_per.max(0) as usize, max_desc.max(0) as usize, local_offset_ms))
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_fast_NeonFast_guideFeed(mut env: JNIEnv, _class: JClass, h: jlong, data: JByteArray, len: jint) {
    if h == 0 {
        return;
    }
    let hd = unsafe { handle::<xmltv::Guide>(h) };
    feed_with(&mut env, hd, &data, len, |p, b| p.feed(b));
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_fast_NeonFast_guideFinish(mut env: JNIEnv, _class: JClass, h: jlong) -> jbyteArray {
    if h == 0 {
        return std::ptr::null_mut();
    }
    let hd = unsafe { Box::from_raw(h as *mut Handle<xmltv::Guide>) };
    let bytes = hd.parser.finish();
    to_java(&mut env, bytes)
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_fast_NeonFast_guideFree(_env: JNIEnv, _class: JClass, h: jlong) {
    if h != 0 {
        drop(unsafe { Box::from_raw(h as *mut Handle<xmltv::Guide>) });
    }
}

// ---- the playlist ----

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_fast_NeonFast_m3uOpen(_env: JNIEnv, _class: JClass) -> jlong {
    Handle::new(m3u::Playlist::new())
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_fast_NeonFast_m3uFeed(mut env: JNIEnv, _class: JClass, h: jlong, data: JByteArray, len: jint) {
    if h == 0 {
        return;
    }
    let hd = unsafe { handle::<m3u::Playlist>(h) };
    feed_with(&mut env, hd, &data, len, |p, b| p.feed(b));
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_fast_NeonFast_m3uFinish(mut env: JNIEnv, _class: JClass, h: jlong) -> jbyteArray {
    if h == 0 {
        return std::ptr::null_mut();
    }
    let hd = unsafe { Box::from_raw(h as *mut Handle<m3u::Playlist>) };
    let bytes = hd.parser.finish();
    to_java(&mut env, bytes)
}

#[no_mangle]
pub extern "system" fn Java_com_lumera_app_fast_NeonFast_m3uFree(_env: JNIEnv, _class: JClass, h: jlong) {
    if h != 0 {
        drop(unsafe { Box::from_raw(h as *mut Handle<m3u::Playlist>) });
    }
}
