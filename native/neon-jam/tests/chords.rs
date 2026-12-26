//! The chord view on songs made here: triads on a piano-like sound over a bass and a little noise,
//! as the music app would hear them from Spotify.

use neon_jam::chords::{Key, Quality, SongEar};

const SR: f32 = 48_000.0;

/// A plucked tone's samples: harmonics falling off, the whole note fading.
fn tone(out: &mut [f32], sr: f32, start: usize, len: usize, midi: f32, amp: f32, harmonics: usize) {
    let f0 = 440.0 * 2f32.powf((midi - 69.0) / 12.0);
    for i in 0..len.min(out.len().saturating_sub(start)) {
        let t = i as f32 / sr;
        let env = (-t * 1.2).exp() * (1.0 - (-t * 200.0).exp());
        let mut x = 0.0;
        for h in 1..=harmonics {
            let f = f0 * h as f32;
            if f > sr * 0.45 {
                break;
            }
            x += (2.0 * std::f32::consts::PI * f * t).sin() / (h as f32).powf(1.3);
        }
        out[start + i] += amp * env * x;
    }
}

/// (root midi in octave 4, minor) chords, two seconds each, with the bass on the root.
fn song(chords: &[(f32, bool)], secs: f32, seed: u32) -> Vec<f32> {
    let n = (chords.len() as f32 * secs * SR) as usize;
    let mut x = vec![0f32; n];
    let mut r = seed;
    for (i, &(root, minor)) in chords.iter().enumerate() {
        let s = (i as f32 * secs * SR) as usize;
        let len = (secs * SR) as usize;
        for iv in [0.0, if minor { 3.0 } else { 4.0 }, 7.0] {
            tone(&mut x, SR, s, len, root + iv, 0.12, 8);
        }
        // the bass twice a chord, two octaves down
        for b in 0..2 {
            tone(&mut x, SR, s + b * len / 2, len / 2, root - 24.0, 0.25, 5);
        }
    }
    // a little noise (the room, the drums' hiss)
    for v in x.iter_mut() {
        r = r.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
        *v += ((r >> 8) as f32 / (1u32 << 24) as f32 - 0.5) * 0.01;
    }
    x
}

/// Plays a song through the ear in 10 ms pieces (stereo, the same on both sides), a look every
/// 220 ms; what it said at each look, with the time.
fn listen(x: &[f32]) -> Vec<(f32, Option<(u8, Quality)>, Option<Key>)> {
    let mut ear = SongEar::new();
    let block = (SR / 100.0) as usize;
    let mut out = Vec::new();
    let mut next_look = 0.22;
    let mut st = vec![0f32; block * 2];
    for (b, c) in x.chunks(block).enumerate() {
        for (i, v) in c.iter().enumerate() {
            st[2 * i] = *v;
            st[2 * i + 1] = *v;
        }
        ear.feed_f32(SR, 2, &st[..c.len() * 2]);
        let t = (b + 1) as f32 * block as f32 / SR;
        if t >= next_look {
            next_look += 0.22;
            let l = ear.look();
            out.push((t, l.chord.map(|c| (c.root, c.q)), l.key));
        }
    }
    out
}

fn check(chords: &[(f32, bool)], key: Key, name: &str) {
    let secs = 2.0;
    let x = song(chords, secs, 7);
    let looks = listen(&x);
    // in the second half of each chord (the first half is the change coming through), at least
    // four looks in five say it
    for (i, &(root, minor)) in chords.iter().enumerate() {
        let want = ((root as i32).rem_euclid(12) as u8, if minor { Quality::Minor } else { Quality::Major });
        let (a, b) = (i as f32 * secs + secs * 0.5, (i + 1) as f32 * secs);
        let mine: Vec<_> = looks.iter().filter(|(t, _, _)| *t > a && *t <= b).collect();
        let right = mine.iter().filter(|(_, c, _)| *c == Some(want)).count();
        assert!(right * 5 >= mine.len() * 4, "{name}: chord {i} {want:?}: {right} of {}: {:?}", mine.len(), mine);
    }
    // the key, by the end
    let last = looks.last().unwrap().2;
    assert_eq!(last, Some(key), "{name}: key");
}

#[test]
fn a_pop_progression_in_c_is_heard_chord_by_chord() {
    // C Am F G, twice
    let c = [(60.0, false), (57.0, true), (53.0, false), (55.0, false)];
    let song: Vec<_> = c.iter().chain(c.iter()).cloned().collect();
    check(&song, Key { root: 0, minor: false }, "C Am F G");
}

#[test]
fn a_minor_song_with_its_major_fifth_is_heard() {
    // Am Dm E Am F G E Am (harmonic minor: E major's G sharp belongs)
    let song = [(57.0, true), (62.0, true), (52.0, false), (57.0, true), (53.0, false), (55.0, false), (52.0, false), (57.0, true)];
    check(&song, Key { root: 9, minor: true }, "Am Dm E Am");
}

#[test]
fn silence_shows_no_chord_and_44_1_khz_works() {
    let mut ear = SongEar::new();
    let quiet = vec![0f32; 4410 * 2];
    for _ in 0..30 {
        ear.feed_f32(44_100.0, 2, &quiet);
        let l = ear.look();
        assert!(l.chord.is_none());
    }
    // a G major chord at 44.1 kHz
    let n = (3.0 * 44_100.0) as usize;
    let mut x = vec![0f32; n];
    for iv in [0.0, 4.0, 7.0] {
        tone(&mut x, 44_100.0, 0, n, 55.0 + iv, 0.12, 8);
    }
    tone(&mut x, 44_100.0, 0, n, 43.0 - 12.0, 0.25, 5);
    let mut got = None;
    for c in x.chunks(441) {
        ear.feed_f32(44_100.0, 1, c);
    }
    for _ in 0..3 {
        got = ear.look().chord.map(|c| (c.root, c.q));
    }
    assert_eq!(got, Some((7, Quality::Major)));
}

#[test]
fn the_demo_song_is_heard_as_c_am_f_g() {
    let mut demo = neon_jam::chords::SongDemo::new(SR);
    let mut x = vec![0f32; (16.0 * SR) as usize];
    demo.fill(&mut x);
    let looks = listen(&x);
    let want = [(0u8, Quality::Major), (9, Quality::Minor), (5, Quality::Major), (7, Quality::Major)];
    for seg in 0..8 {
        let (a, b) = (seg as f32 * 2.0 + 1.0, seg as f32 * 2.0 + 2.0);
        let mine: Vec<_> = looks.iter().filter(|(t, _, _)| *t > a && *t <= b).collect();
        assert!(mine.iter().all(|(_, c, _)| *c == Some(want[seg % 4])), "demo chord {seg}: {mine:?}");
    }
    assert_eq!(looks.last().unwrap().2, Some(Key { root: 0, minor: false }));
}

/// In the OS the ear looks by itself as the music comes in, and the screen reads it whenever it
/// can (a busy 4K screen: every few hundred ms, unevenly). Every chord of the demo song is still
/// heard, in order, about when it plays.
#[test]
fn the_ear_paces_its_own_looks_however_seldom_it_is_read() {
    use neon_jam::chords::SongDemo;
    let mut e = SongEar::new();
    e.auto = true;
    let mut demo = SongDemo::new(SR);
    let mut seen: Vec<(u8, Quality)> = Vec::new();
    let mut r = 12345u32;
    let mut t = 0f32;
    let mut next_read = 0.3f32;
    // blocks of uneven size, as a player hands them over
    while t < 4.0 * 2.0 * 2.0 {
        r = r.wrapping_mul(1_103_515_245).wrapping_add(12_345);
        let n = 256 + (r >> 16) as usize % 2048;
        let mut buf = vec![0f32; n];
        demo.fill(&mut buf);
        e.feed_f32(SR, 1, &buf);
        t += n as f32 / SR;
        if t >= next_read {
            // read 0.2 to 1.2 s apart
            next_read = t + 0.2 + ((r >> 8) % 1000) as f32 / 1000.0;
            if let Some(c) = e.latest().chord {
                if seen.last().map_or(true, |&(root, q)| root != c.root || q != c.q) {
                    seen.push((c.root, c.q));
                }
            }
        }
    }
    let want = [(0u8, Quality::Major), (9, Quality::Minor), (5, Quality::Major), (7, Quality::Major)];
    for w in want {
        assert!(seen.contains(&w), "never heard {w:?}; heard {seen:?}");
    }
    assert!(seen.len() >= 6, "the chords should come round twice: {seen:?}");
    assert_eq!(e.latest().key, Some(Key { root: 0, minor: false }));
}
