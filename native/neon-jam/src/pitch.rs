//! Which note is sounding: McLeod's normalised square difference (the same method as Winter
//! arc's detectPitch, so the practice levels hear as they did there), on the cable's clean
//! signal instead of a microphone.

pub struct Pitch {
    x: Vec<f32>,
    sq: Vec<f32>,
    nsdf: Vec<f32>,
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Reading {
    pub hz: f32,
    /// How sure: the height of the chosen peak, 0..1 (0.9+ is a clear note).
    pub clarity: f32,
    pub rms: f32,
}

/// Quieter than this (rms) is no note at all.
pub const QUIET: f32 = 0.0015;

impl Pitch {
    pub fn new(max_len: usize) -> Self {
        Pitch { x: vec![0.0; max_len], sq: vec![0.0; max_len + 1], nsdf: vec![0.0; max_len + 2] }
    }

    /// The pitch of `buf` (sampled at `sr`) between `min_f` and `max_f`, or None for no clear note.
    pub fn detect(&mut self, buf: &[f32], sr: f32, min_f: f32, max_f: f32) -> (Option<Reading>, f32) {
        let n = buf.len().min(self.x.len());
        if n < 64 {
            return (None, 0.0);
        }
        let mut mean = 0.0f32;
        for i in 0..n {
            self.x[i] = buf[i];
            mean += buf[i];
        }
        mean /= n as f32;
        self.sq[0] = 0.0;
        for i in 0..n {
            self.x[i] -= mean;
            self.sq[i + 1] = self.sq[i] + self.x[i] * self.x[i];
        }
        let rms = (self.sq[n] / n as f32).sqrt();
        if rms < QUIET {
            return (None, rms);
        }
        let min_lag = ((sr / max_f).floor() as usize).max(2);
        let max_lag = ((sr / min_f).ceil() as usize).min((n >> 1) - 1);
        if max_lag <= min_lag + 2 {
            return (None, rms);
        }
        for lag in 1..=max_lag + 1 {
            let end = n - lag;
            let mut ac = 0.0f32;
            for i in 0..end {
                ac += self.x[i] * self.x[i + lag];
            }
            let m = self.sq[end] + self.sq[n] - self.sq[lag];
            self.nsdf[lag] = if m > 0.0 { 2.0 * ac / m } else { 0.0 };
        }
        // skip the lobe around lag 0, then the highest point of each positive region (a key maximum);
        // the first close to the best is the fundamental, later ones are octaves below
        let mut lag = 1;
        while lag <= max_lag && self.nsdf[lag] > 0.0 {
            lag += 1;
        }
        let mut peaks: [usize; 64] = [0; 64];
        let mut np = 0;
        let mut top = 0.0f32;
        let mut cur: isize = -1;
        while lag <= max_lag {
            let v = self.nsdf[lag];
            if v > 0.0 {
                if v > self.nsdf[lag - 1] && v >= self.nsdf[lag + 1] && (cur < 0 || v > self.nsdf[cur as usize]) {
                    cur = lag as isize;
                }
            } else if cur >= 0 {
                if cur as usize >= min_lag && np < peaks.len() {
                    peaks[np] = cur as usize;
                    np += 1;
                    top = top.max(self.nsdf[cur as usize]);
                }
                cur = -1;
            }
            lag += 1;
        }
        if cur >= 0 && cur as usize >= min_lag && np < peaks.len() {
            peaks[np] = cur as usize;
            np += 1;
            top = top.max(self.nsdf[cur as usize]);
        }
        if top < 0.5 || np == 0 {
            return (None, rms);
        }
        let pick = peaks[..np].iter().copied().find(|l| self.nsdf[*l] >= 0.9 * top).unwrap_or(peaks[0]);
        let (a, b, c) = (self.nsdf[pick - 1], self.nsdf[pick], self.nsdf[pick + 1]);
        let den = a - 2.0 * b + c;
        let shift = if den.abs() > 1e-9 { (a - c) / (2.0 * den) } else { 0.0 };
        let shift = if shift.is_finite() && shift.abs() < 1.0 { shift } else { 0.0 };
        (Some(Reading { hz: sr / (pick as f32 + shift), clarity: b, rms }), rms)
    }
}

pub fn midi_of(hz: f32) -> f32 {
    69.0 + 12.0 * (hz / 440.0).log2()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tone(hz: f32, sr: f32, n: usize) -> Vec<f32> {
        // a plucked-string-like tone: fundamental plus strong overtones
        (0..n)
            .map(|i| {
                let t = i as f32 / sr;
                let w = 2.0 * std::f32::consts::PI * hz * t;
                0.3 * (w.sin() + 0.6 * (2.0 * w).sin() + 0.4 * (3.0 * w).sin() + 0.2 * (4.0 * w).sin())
            })
            .collect()
    }

    #[test]
    fn hears_every_bass_and_guitar_note() {
        let sr = 12_000.0;
        let mut p = Pitch::new(4096);
        // low B (5-string) to the guitar's 12th fret on the high E
        for midi in 23..=76 {
            let hz = 440.0 * 2f32.powf((midi as f32 - 69.0) / 12.0);
            let (r, _) = p.detect(&tone(hz, sr, 2048), sr, 28.0, 1400.0);
            let r = r.unwrap_or_else(|| panic!("no pitch for midi {midi}"));
            let got = midi_of(r.hz);
            assert!((got - midi as f32).abs() < 0.2, "midi {midi}: heard {got}");
        }
    }

    #[test]
    fn silence_is_no_note() {
        let mut p = Pitch::new(2048);
        let (r, _) = p.detect(&vec![0.0; 2048], 12_000.0, 28.0, 1400.0);
        assert!(r.is_none());
    }
}
