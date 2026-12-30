//! The pedal board: the bass's chain and the guitar's, set from the shared settings each block.
//!
//! Bass:   gate → compressor → octave → amp → cabinet → chorus → (delay → reverb)
//! Guitar: gate → compressor → drive → amp (with its cabinet) → chorus → delay → reverb
//! Every pedal crosses over from dry to its own sound, so switching one never clicks.

use crate::amps::{BassAmp, BassCab, Drive, GuitarAmp};
use crate::dsp::{db_to_gain, Biquad, Bypass, Compressor, Gate, Kind, Smooth};
use crate::fx::{Chorus, Octave, PingPong, Reverb, Room};
use crate::params::{self as p, Params};

pub struct Rig {
    pub guitar: bool,
    pending_guitar: bool,
    switch: Smooth,
    hp: Biquad,
    gate: Gate,
    gate_on: bool,
    gate_thr: f32,
    comp: Compressor,
    comp_b: Bypass,
    oct: Octave,
    oct_b: Bypass,
    oct_sub: f32,
    oct_dry: f32,
    drive: Drive,
    drive_b: Bypass,
    bass_amp: BassAmp,
    bass_amp_b: Bypass,
    bass_cab: BassCab,
    bass_cab_b: Bypass,
    gtr_amp: GuitarAmp,
    chorus: Chorus,
    chorus_b: Bypass,
    ch: (f32, f32, f32),
    delay: PingPong,
    delay_wet: Smooth,
    delay_ms: f32,
    delay_fb: f32,
    reverb: Reverb,
    reverb_wet: Smooth,
    /// The echo and the room hold sound from while they were on.
    delay_rang: bool,
    reverb_rang: bool,
    vol: Smooth,
    last_gen: u32,
}

impl Rig {
    pub fn new(sr: f32) -> Self {
        Rig {
            guitar: false,
            pending_guitar: false,
            switch: Smooth::new(1.0, sr, 6.0),
            hp: Biquad::new(Kind::Highpass, sr, 30.0, 0.6, 0.0),
            gate: Gate::new(sr),
            gate_on: false,
            gate_thr: db_to_gain(-62.0),
            comp: Compressor::new(sr),
            comp_b: Bypass::new(sr, true),
            oct: Octave::new(sr),
            oct_b: Bypass::new(sr, false),
            oct_sub: 0.6,
            oct_dry: 0.8,
            drive: Drive::new(sr),
            drive_b: Bypass::new(sr, false),
            bass_amp: BassAmp::new(sr),
            bass_amp_b: Bypass::new(sr, true),
            bass_cab: BassCab::new(sr),
            bass_cab_b: Bypass::new(sr, true),
            gtr_amp: GuitarAmp::new(sr),
            chorus: {
                let mut c = Chorus::new(sr);
                c.keep_lows = true;
                c
            },
            chorus_b: Bypass::new(sr, false),
            ch: (0.7, 0.45, 0.4),
            delay: PingPong::new(sr),
            delay_wet: Smooth::new(0.0, sr, 20.0),
            delay_ms: 375.0,
            delay_fb: 0.3,
            reverb: Reverb::new(sr),
            reverb_wet: Smooth::new(0.0, sr, 20.0),
            delay_rang: false,
            reverb_rang: false,
            vol: Smooth::new(1.0, sr, 30.0),
            last_gen: 0,
        }
    }

    /// Reads the settings when they changed since the last block.
    pub fn update(&mut self, prm: &Params) {
        let gen = prm.generation();
        if gen == self.last_gen {
            return;
        }
        self.last_gen = gen;
        let guitar = prm.on(p::INSTRUMENT);
        if guitar != self.guitar {
            // (down for a few ms, swapped, back up: no click between the two chains)
            self.pending_guitar = guitar;
            self.switch.to(0.0);
        }
        self.gate_on = prm.on(p::GATE_ON);
        self.gate_thr = db_to_gain(prm.get(p::GATE_THR_DB));
        let amt = prm.get(p::COMP_AMT);
        if guitar {
            self.comp.set_times(4.0, 160.0);
            self.comp.extra_makeup_db = amt * 8.0;
            self.comp.set(-10.0 - amt * 28.0, 2.5 + amt * 6.0, 10.0);
        } else {
            self.comp.set_times(10.0, 150.0);
            self.comp.extra_makeup_db = 0.0;
            self.comp.set(-6.0 - amt * 24.0, 1.5 + amt * 5.0, 6.0);
        }
        self.comp_b.set(prm.on(p::COMP_ON));
        self.oct_b.set(prm.on(p::OCT_ON) && !guitar);
        self.oct_sub = prm.get(p::OCT_SUB);
        self.oct_dry = prm.get(p::OCT_DRY);
        self.drive.set(prm.get(p::DRIVE_TYPE).round() as usize, prm.get(p::DRIVE_AMT), prm.get(p::DRIVE_TONE), prm.get(p::DRIVE_LEVEL_DB));
        self.drive_b.set(prm.on(p::DRIVE_ON) && guitar);
        self.bass_amp.set(prm.get(p::AMP_GAIN), prm.get(p::AMP_BASS), prm.get(p::AMP_MID), prm.get(p::AMP_TREBLE));
        self.bass_amp_b.set(prm.on(p::AMP_ON));
        self.bass_cab.set(prm.get(p::CAB_TONE));
        self.bass_cab_b.set(prm.on(p::CAB_ON));
        self.gtr_amp.set(
            prm.get(p::AMP_MODEL).round() as usize,
            prm.get(p::AMP_GAIN),
            prm.get(p::AMP_BASS),
            prm.get(p::AMP_MID),
            prm.get(p::AMP_TREBLE),
            prm.get(p::AMP_PRESENCE),
        );
        self.chorus_b.set(prm.on(p::CHORUS_ON));
        self.ch = (prm.get(p::CHORUS_RATE), prm.get(p::CHORUS_DEPTH), prm.get(p::CHORUS_MIX));
        self.delay_wet.to(if prm.on(p::DELAY_ON) { prm.get(p::DELAY_MIX) } else { 0.0 });
        self.delay_ms = prm.get(p::DELAY_MS);
        self.delay_fb = prm.get(p::DELAY_FB);
        self.reverb.set(Room::from(prm.get(p::REVERB_TYPE)), prm.get(p::REVERB_SIZE));
        self.reverb_wet.to(if prm.on(p::REVERB_ON) { prm.get(p::REVERB_MIX) * 1.4 } else { 0.0 });
        self.vol.to(db_to_gain(prm.get(p::PRESET_VOL_DB)));
    }

    /// Gain reduction of the compressor now (dB, 0 or less), for its pedal's meter.
    pub fn comp_reduction(&self) -> f32 {
        if self.comp_b.active() {
            self.comp.reduction
        } else {
            0.0
        }
    }

    pub fn gate_open(&self) -> bool {
        !self.gate_on || self.gate.is_open()
    }

    pub fn reset(&mut self) {
        self.hp.reset();
        self.gate.reset();
        self.comp.reset();
        self.oct.reset();
        self.drive.reset();
        self.bass_amp.reset();
        self.bass_cab.reset();
        self.gtr_amp.reset();
        self.chorus.reset();
        self.delay.reset();
        self.reverb.reset();
    }

    /// One sample of the instrument in, the two sides out.
    #[inline]
    pub fn run(&mut self, x: f32) -> (f32, f32) {
        // (the chain swap happens once the sound is down)
        let sw = self.switch.tick();
        if self.switch.target() < 0.5 && sw < 0.001 {
            self.guitar = self.pending_guitar;
            self.chorus.keep_lows = !self.guitar;
            self.reset();
            self.switch.to(1.0);
        }
        let mut y = self.hp.run(x);
        y *= self.gate.gain(y, self.gate_thr, self.gate_on);
        if self.comp_b.active() {
            let g = self.comp.gain(y);
            y = self.comp_b.mix(y, y * g);
        }
        if self.guitar {
            if self.drive_b.active() {
                let d = self.drive.run(y);
                y = self.drive_b.mix(y, d);
            }
            y = self.gtr_amp.run(y);
        } else {
            if self.oct_b.active() {
                let sub = self.oct.run(y);
                let o = y * self.oct_dry + sub * self.oct_sub * 1.6;
                y = self.oct_b.mix(y, o);
            }
            if self.bass_amp_b.active() {
                let a = self.bass_amp.run(y);
                y = self.bass_amp_b.mix(y, a);
            }
            if self.bass_cab_b.active() {
                let c = self.bass_cab.run(y);
                y = self.bass_cab_b.mix(y, c);
            }
        }
        let (mut l, mut r) = (y, y);
        if self.chorus_b.active() {
            let (cl, cr) = self.chorus.run(y, self.ch.0, self.ch.1, self.ch.2);
            l = self.chorus_b.mix(y, cl);
            r = self.chorus_b.wet.v * (cr - y) + y;
        }
        let dw = self.delay_wet.tick();
        if dw > 1e-4 || self.delay_wet.target() > 0.0 {
            self.delay_rang = true;
            let (el, er) = self.delay.run(l, r, self.delay_ms, self.delay_fb);
            l += el * dw;
            r += er * dw;
        } else if self.delay_rang {
            // (off now: what it still held was played when it came on again, minutes later)
            self.delay_rang = false;
            self.delay.reset();
        }
        let rw = self.reverb_wet.tick();
        if rw > 1e-4 || self.reverb_wet.target() > 0.0 {
            self.reverb_rang = true;
            let (vl, vr) = self.reverb.run(l, r);
            l += vl * rw;
            r += vr * rw;
        } else if self.reverb_rang {
            self.reverb_rang = false;
            self.reverb.reset();
        }
        let v = self.vol.tick() * sw;
        (l * v, r * v)
    }
}

/// The amp's tone curve for the settings as they stand (dB at each frequency), for the panel's
/// drawing: worked out on the caller's thread with its own amp, never touching the audio's.
pub fn tone_curve(prm: &Params, sr: f32, freqs: &[f32], out: &mut [f32]) {
    if prm.on(p::INSTRUMENT) {
        let mut a = GuitarAmp::new(sr);
        a.set(
            prm.get(p::AMP_MODEL).round() as usize,
            prm.get(p::AMP_GAIN),
            prm.get(p::AMP_BASS),
            prm.get(p::AMP_MID),
            prm.get(p::AMP_TREBLE),
            prm.get(p::AMP_PRESENCE),
        );
        for (o, f) in out.iter_mut().zip(freqs.iter()) {
            *o = a.response_db(*f);
        }
    } else {
        let mut a = BassAmp::new(sr);
        a.set(prm.get(p::AMP_GAIN), prm.get(p::AMP_BASS), prm.get(p::AMP_MID), prm.get(p::AMP_TREBLE));
        let mut c = BassCab::new(sr);
        c.set(prm.get(p::CAB_TONE));
        let cab = prm.on(p::CAB_ON);
        for (o, f) in out.iter_mut().zip(freqs.iter()) {
            *o = a.response_db(*f) + if cab { c.response_db(*f) } else { 0.0 };
        }
    }
}
