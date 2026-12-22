//! The modes: every bass sound and guitar preset of the music app (Röststudio), plus the OS's own
//! Octave bass. One list for the panel (through JNI), the practice app and the tests, so the
//! level matching measured in the tests is the one that plays.

use crate::params::{self as p, Params};

pub struct Preset {
    pub key: &'static str,
    pub name: &'static str,
    pub what: &'static str,
    pub guitar: bool,
    /// Only what differs from the instrument's starting board.
    pub set: &'static [(usize, f32)],
}

/// The bass's board before a sound is chosen: compressor, amp and cabinet in; the rest out.
const BASS_BASE: &[(usize, f32)] = &[
    (p::GATE_ON, 0.0),
    (p::GATE_THR_DB, -62.0),
    (p::COMP_ON, 1.0),
    (p::COMP_AMT, 0.5),
    (p::OCT_ON, 0.0),
    (p::OCT_SUB, 0.6),
    (p::OCT_DRY, 0.8),
    (p::DRIVE_ON, 0.0),
    (p::AMP_ON, 1.0),
    (p::AMP_MODEL, 0.0),
    (p::AMP_GAIN, 0.15),
    (p::AMP_BASS, 3.0),
    (p::AMP_MID, -1.0),
    (p::AMP_TREBLE, -2.0),
    (p::AMP_PRESENCE, 0.0),
    (p::CAB_ON, 1.0),
    (p::CAB_TONE, 5000.0),
    (p::CHORUS_ON, 0.0),
    (p::CHORUS_RATE, 0.7),
    (p::CHORUS_DEPTH, 0.45),
    (p::CHORUS_MIX, 0.4),
    (p::DELAY_ON, 0.0),
    (p::DELAY_MS, 375.0),
    (p::DELAY_FB, 0.3),
    (p::DELAY_MIX, 0.22),
    (p::REVERB_ON, 0.0),
    (p::REVERB_TYPE, 0.0),
    (p::REVERB_SIZE, 0.35),
    (p::REVERB_MIX, 0.12),
    (p::PRESET_VOL_DB, 0.0),
];

/// The guitar's (the music app's DEF): gate and spring reverb in, a clean amp.
const GUITAR_BASE: &[(usize, f32)] = &[
    (p::GATE_ON, 1.0),
    (p::GATE_THR_DB, -62.0),
    (p::COMP_ON, 0.0),
    (p::COMP_AMT, 0.35),
    (p::OCT_ON, 0.0),
    (p::DRIVE_ON, 0.0),
    (p::DRIVE_TYPE, 0.0),
    (p::DRIVE_AMT, 0.35),
    (p::DRIVE_TONE, 0.5),
    (p::DRIVE_LEVEL_DB, 0.0),
    (p::AMP_ON, 1.0),
    (p::AMP_MODEL, 0.0),
    (p::AMP_GAIN, 0.35),
    (p::AMP_BASS, 0.0),
    (p::AMP_MID, 0.0),
    (p::AMP_TREBLE, 0.0),
    (p::AMP_PRESENCE, 0.0),
    (p::CAB_ON, 1.0),
    (p::CHORUS_ON, 0.0),
    (p::CHORUS_RATE, 0.7),
    (p::CHORUS_DEPTH, 0.45),
    (p::CHORUS_MIX, 0.4),
    (p::DELAY_ON, 0.0),
    (p::DELAY_MS, 380.0),
    (p::DELAY_FB, 0.3),
    (p::DELAY_MIX, 0.22),
    (p::REVERB_ON, 1.0),
    (p::REVERB_TYPE, 1.0),
    (p::REVERB_SIZE, 0.45),
    (p::REVERB_MIX, 0.2),
    (p::PRESET_VOL_DB, 0.0),
];

const fn bass(drive: f32, b: f32, m: f32, t: f32, comp: f32, cab: f32) -> [(usize, f32); 6] {
    [(p::AMP_GAIN, drive), (p::AMP_BASS, b), (p::AMP_MID, m), (p::AMP_TREBLE, t), (p::COMP_AMT, comp), (p::CAB_TONE, cab)]
}

const B_CLEAN: [(usize, f32); 6] = bass(0.0, 0.0, 0.0, 0.0, 0.2, 12000.0);
const B_WARM: [(usize, f32); 6] = bass(0.15, 3.0, -1.0, -2.0, 0.5, 5000.0);
const B_ROCK: [(usize, f32); 6] = bass(0.55, 2.0, 3.0, 1.0, 0.6, 4000.0);
const B_FUNK: [(usize, f32); 6] = bass(0.0, 2.0, -4.0, 5.0, 0.7, 9000.0);
const B_MOTOWN: [(usize, f32); 6] = bass(0.08, 4.0, 1.0, -6.0, 0.55, 2800.0);
const B_DEEP: [(usize, f32); 6] = bass(0.0, 6.0, -3.0, -5.0, 0.6, 2400.0);

macro_rules! with {
    ($base:expr, $($extra:expr),* $(,)?) => {{
        const B: [(usize, f32); 6] = $base;
        &[B[0], B[1], B[2], B[3], B[4], B[5], $($extra),*]
    }};
}

/// Number keys 1-8 in the panel pick these.
pub const BASS: [Preset; 8] = [
    Preset { key: "clean", name: "Clean", what: "Straight in (DI), like the desk: nothing added", guitar: false, set: with!(B_CLEAN, (p::PRESET_VOL_DB, 0.61)) },
    Preset { key: "warm", name: "Warm", what: "Round and soft, the top end tucked away: fits almost anything", guitar: false, set: with!(B_WARM, (p::PRESET_VOL_DB, -12.12)) },
    Preset { key: "rock", name: "Rock", what: "A little dirty, the mids forward: cuts through a rock song", guitar: false, set: with!(B_ROCK, (p::PRESET_VOL_DB, -10.08)) },
    Preset { key: "funk", name: "Funk", what: "Sharp top and scooped mids: for slap and funk", guitar: false, set: with!(B_FUNK, (p::PRESET_VOL_DB, -6.01)) },
    Preset { key: "motown", name: "Motown", what: "Dark and thick like an old soul bass: play with your thumb", guitar: false, set: with!(B_MOTOWN, (p::PRESET_VOL_DB, -12.23)) },
    Preset { key: "deep", name: "Deep", what: "Lots of bottom, almost no top: reggae, dub and ballads", guitar: false, set: with!(B_DEEP, (p::PRESET_VOL_DB, -7.85)) },
    Preset {
        key: "fuzz",
        name: "Fuzz",
        what: "Heavily broken up and fat: for heavy riffs",
        guitar: false,
        set: &[
            (p::AMP_GAIN, 0.9),
            (p::AMP_BASS, 3.0),
            (p::AMP_MID, 4.0),
            (p::AMP_TREBLE, 2.0),
            (p::COMP_AMT, 0.7),
            (p::CAB_TONE, 4500.0),
            (p::GATE_ON, 1.0),
            (p::GATE_THR_DB, -64.0),
            (p::PRESET_VOL_DB, -8.62),
        ],
    },
    Preset {
        key: "octave",
        name: "Octave",
        what: "A second bass an octave below follows every note: huge and synth-like",
        guitar: false,
        set: &[
            (p::AMP_GAIN, 0.1),
            (p::AMP_BASS, 2.0),
            (p::AMP_MID, 0.0),
            (p::AMP_TREBLE, -3.0),
            (p::COMP_AMT, 0.6),
            (p::CAB_TONE, 3200.0),
            (p::OCT_ON, 1.0),
            (p::OCT_SUB, 0.7),
            (p::OCT_DRY, 0.7),
            (p::PRESET_VOL_DB, -12.03),
        ],
    },
];

/// Number keys 1-9 and 0 in the panel pick these (the music app's ten, in its order).
pub const GUITAR: [Preset; 10] = [
    Preset {
        key: "clean",
        name: "Clean",
        what: "Clear with a little spring reverb: chords and picking",
        guitar: true,
        set: &[(p::COMP_ON, 1.0), (p::COMP_AMT, 0.25), (p::AMP_MODEL, 0.0), (p::AMP_GAIN, 0.3), (p::AMP_TREBLE, 1.0), (p::AMP_PRESENCE, 1.0), (p::PRESET_VOL_DB, -8.94)],
    },
    Preset {
        key: "glassy",
        name: "Glassy",
        what: "Clean with chorus and plate: shimmering chords",
        guitar: true,
        set: &[
            (p::COMP_ON, 1.0),
            (p::COMP_AMT, 0.3),
            (p::AMP_GAIN, 0.25),
            (p::AMP_BASS, -1.0),
            (p::AMP_TREBLE, 2.0),
            (p::AMP_PRESENCE, 2.0),
            (p::CHORUS_ON, 1.0),
            (p::CHORUS_RATE, 0.6),
            (p::CHORUS_DEPTH, 0.5),
            (p::CHORUS_MIX, 0.45),
            (p::REVERB_TYPE, 2.0),
            (p::REVERB_SIZE, 0.5),
            (p::REVERB_MIX, 0.28),
            (p::PRESET_VOL_DB, -9.47),
        ],
    },
    Preset {
        key: "funk",
        name: "Funk",
        what: "Compressed and bright: short, bouncy chords",
        guitar: true,
        set: &[
            (p::COMP_ON, 1.0),
            (p::COMP_AMT, 0.7),
            (p::AMP_GAIN, 0.22),
            (p::AMP_BASS, -3.0),
            (p::AMP_MID, -2.0),
            (p::AMP_TREBLE, 4.0),
            (p::AMP_PRESENCE, 3.0),
            (p::REVERB_TYPE, 0.0),
            (p::REVERB_SIZE, 0.3),
            (p::REVERB_MIX, 0.1),
            (p::PRESET_VOL_DB, -11.76),
        ],
    },
    Preset {
        key: "blues",
        name: "Blues",
        what: "An overdrive into an amp on the edge: warm and touch-sensitive",
        guitar: true,
        set: &[
            (p::DRIVE_ON, 1.0),
            (p::DRIVE_TYPE, 0.0),
            (p::DRIVE_AMT, 0.3),
            (p::DRIVE_TONE, 0.45),
            (p::DRIVE_LEVEL_DB, 3.0),
            (p::AMP_MODEL, 1.0),
            (p::AMP_GAIN, 0.22),
            (p::AMP_MID, 2.0),
            (p::AMP_TREBLE, -1.0),
            (p::REVERB_SIZE, 0.4),
            (p::REVERB_MIX, 0.18),
            (p::PRESET_VOL_DB, -7.16),
        ],
    },
    Preset {
        key: "crunch",
        name: "Crunch",
        what: "A classic rock amp right on the edge: riffs and power chords",
        guitar: true,
        set: &[
            (p::AMP_MODEL, 1.0),
            (p::AMP_GAIN, 0.6),
            (p::AMP_MID, 1.0),
            (p::AMP_TREBLE, 1.0),
            (p::AMP_PRESENCE, 1.0),
            (p::REVERB_TYPE, 0.0),
            (p::REVERB_SIZE, 0.35),
            (p::REVERB_MIX, 0.12),
            (p::PRESET_VOL_DB, -8.02),
        ],
    },
    Preset {
        key: "rock",
        name: "Rock",
        what: "Lots of gain, focused in the mids: big chords",
        guitar: true,
        set: &[
            (p::GATE_THR_DB, -58.0),
            (p::DRIVE_ON, 1.0),
            (p::DRIVE_TYPE, 0.0),
            (p::DRIVE_AMT, 0.1),
            (p::DRIVE_TONE, 0.55),
            (p::DRIVE_LEVEL_DB, 6.0),
            (p::AMP_MODEL, 2.0),
            (p::AMP_GAIN, 0.45),
            (p::AMP_BASS, 1.0),
            (p::AMP_MID, 2.0),
            (p::AMP_TREBLE, 1.0),
            (p::AMP_PRESENCE, 2.0),
            (p::REVERB_TYPE, 2.0),
            (p::REVERB_SIZE, 0.4),
            (p::REVERB_MIX, 0.12),
            (p::PRESET_VOL_DB, -8.68),
        ],
    },
    Preset {
        key: "solo",
        name: "Solo",
        what: "Sings for ages, with echo and hall: for solos",
        guitar: true,
        set: &[
            (p::GATE_THR_DB, -58.0),
            (p::COMP_ON, 1.0),
            (p::COMP_AMT, 0.2),
            (p::AMP_MODEL, 2.0),
            (p::AMP_GAIN, 0.75),
            (p::AMP_MID, 3.0),
            (p::AMP_PRESENCE, 2.0),
            (p::DELAY_ON, 1.0),
            (p::DELAY_MS, 380.0),
            (p::DELAY_FB, 0.32),
            (p::DELAY_MIX, 0.22),
            (p::REVERB_TYPE, 3.0),
            (p::REVERB_SIZE, 0.55),
            (p::REVERB_MIX, 0.2),
            (p::PRESET_VOL_DB, -9.74),
        ],
    },
    Preset {
        key: "metal",
        name: "Metal",
        what: "Tight high gain with a boost: riffs and palm mutes",
        guitar: true,
        set: &[
            (p::GATE_THR_DB, -52.0),
            (p::DRIVE_ON, 1.0),
            (p::DRIVE_TYPE, 0.0),
            (p::DRIVE_AMT, 0.0),
            (p::DRIVE_TONE, 0.6),
            (p::DRIVE_LEVEL_DB, 8.0),
            (p::AMP_MODEL, 3.0),
            (p::AMP_GAIN, 0.65),
            (p::AMP_BASS, 2.0),
            (p::AMP_MID, -2.0),
            (p::AMP_TREBLE, 2.0),
            (p::AMP_PRESENCE, 3.0),
            (p::REVERB_TYPE, 0.0),
            (p::REVERB_SIZE, 0.3),
            (p::REVERB_MIX, 0.07),
            (p::PRESET_VOL_DB, -8.68),
        ],
    },
    Preset {
        key: "ambient",
        name: "Ambient",
        what: "Long echoes and a huge hall: pads and swells",
        guitar: true,
        set: &[
            (p::COMP_ON, 1.0),
            (p::COMP_AMT, 0.3),
            (p::AMP_GAIN, 0.3),
            (p::AMP_BASS, -2.0),
            (p::AMP_TREBLE, 1.0),
            (p::AMP_PRESENCE, 1.0),
            (p::CHORUS_ON, 1.0),
            (p::CHORUS_RATE, 0.25),
            (p::CHORUS_DEPTH, 0.6),
            (p::CHORUS_MIX, 0.35),
            (p::DELAY_ON, 1.0),
            (p::DELAY_MS, 500.0),
            (p::DELAY_FB, 0.55),
            (p::DELAY_MIX, 0.32),
            (p::REVERB_TYPE, 3.0),
            (p::REVERB_SIZE, 0.95),
            (p::REVERB_MIX, 0.42),
            (p::PRESET_VOL_DB, -9.25),
        ],
    },
    Preset {
        key: "acoustic",
        name: "Acoustic",
        what: "For an acoustic guitar with a pickup: natural, a little air and room",
        guitar: true,
        set: &[
            (p::GATE_ON, 0.0),
            (p::GATE_THR_DB, -70.0),
            (p::COMP_ON, 1.0),
            (p::COMP_AMT, 0.35),
            (p::AMP_MODEL, 4.0),
            (p::AMP_GAIN, 0.0),
            (p::AMP_BASS, -2.0),
            (p::AMP_MID, -1.0),
            (p::AMP_TREBLE, 2.0),
            (p::AMP_PRESENCE, 2.0),
            (p::REVERB_TYPE, 0.0),
            (p::REVERB_SIZE, 0.4),
            (p::REVERB_MIX, 0.15),
            (p::PRESET_VOL_DB, -8.88),
        ],
    },
];

pub fn list(guitar: bool) -> &'static [Preset] {
    if guitar {
        &GUITAR
    } else {
        &BASS
    }
}

/// Puts a mode on the board: the instrument's starting board, then what the mode changes,
/// all seen together by the audio thread.
pub fn apply(prm: &Params, pr: &Preset) {
    let base = if pr.guitar { GUITAR_BASE } else { BASS_BASE };
    let mut all: Vec<(usize, f32)> = Vec::with_capacity(base.len() + pr.set.len() + 1);
    all.push((p::INSTRUMENT, if pr.guitar { 1.0 } else { 0.0 }));
    all.extend_from_slice(base);
    all.extend_from_slice(pr.set);
    prm.set_many(&all);
}
