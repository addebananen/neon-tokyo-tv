//! An XMLTV guide read as it streams in. A provider's guide covers every channel for days and
//! can be a hundred megabytes; only the wanted channels' programmes in the window are kept, and
//! only those starting before `detail_until` keep their description. Everything else is skipped
//! as bytes, never made into strings: on the TCL's 32-bit cores the Java SAX reader this replaces
//! made a few million short-lived strings for a big guide, and the garbage collector's pauses
//! showed as stutter on Home while it ran.

use crate::out::Out;
use crate::text::{decode, take_utf16};
use memchr::memmem;
use std::collections::{HashMap, HashSet};

#[derive(Debug, Clone, PartialEq)]
pub struct Programme {
    pub start: i64,
    pub stop: i64,
    pub title: String,
    pub desc: String,
}

pub struct Guide {
    wanted: HashSet<Vec<u8>>,
    from: i64,
    until: i64,
    detail_until: i64,
    max_per: usize,
    max_desc: usize,
    /// The device's offset from UTC, for times written without one.
    local_offset_ms: i64,
    buf: Vec<u8>,
    out: HashMap<Vec<u8>, Vec<Programme>>,
    titles: HashSet<String>,
    pub seen: u64,
}

impl Guide {
    #[allow(clippy::too_many_arguments)]
    pub fn new(wanted: impl IntoIterator<Item = String>, from: i64, until: i64, detail_until: i64, max_per: usize, max_desc: usize, local_offset_ms: i64) -> Self {
        Guide {
            wanted: wanted.into_iter().map(|s| s.into_bytes()).collect(),
            from,
            until,
            detail_until,
            max_per,
            max_desc,
            local_offset_ms,
            buf: Vec::with_capacity(256 * 1024),
            out: HashMap::new(),
            titles: HashSet::new(),
            seen: 0,
        }
    }

    pub fn feed(&mut self, data: &[u8]) {
        self.buf.extend_from_slice(data);
        let buf = std::mem::take(&mut self.buf);
        let used = self.scan(&buf);
        self.buf = buf;
        self.buf.drain(..used);
    }

    /// Reads every whole programme in [buf]; how far it got (the rest waits for more bytes).
    fn scan(&mut self, buf: &[u8]) -> usize {
        let finder = memmem::Finder::new(b"<programme");
        let closer = memmem::Finder::new(b"</programme");
        let mut pos = 0;
        loop {
            let Some(rel) = finder.find(&buf[pos..]) else {
                // (a tag cut in two between chunks: its start is kept)
                return buf.len().saturating_sub(10).max(pos);
            };
            let start = pos + rel;
            let after = start + 10;
            let Some(&c) = buf.get(after) else { return start };
            if !matches!(c, b' ' | b'\t' | b'\n' | b'\r' | b'>' | b'/') {
                pos = after;
                continue;
            }
            let Some(gt) = memchr::memchr(b'>', &buf[after..]) else { return start };
            let open = &buf[after..after + gt];
            let body_start = after + gt + 1;
            let (body, next) = if open.last() == Some(&b'/') {
                (&buf[body_start..body_start], body_start)
            } else {
                match closer.find(&buf[body_start..]) {
                    Some(e) => (&buf[body_start..body_start + e], body_start + e + 11),
                    None => return start,
                }
            };
            self.seen += 1;
            self.programme(open, body);
            pos = next;
        }
    }

    fn programme(&mut self, open: &[u8], body: &[u8]) {
        let Some(channel) = attr(open, b"channel") else { return };
        let id = decode_attr(channel);
        if !self.wanted.contains(&id) {
            return;
        }
        let Some(start) = attr(open, b"start").and_then(|t| time(t, self.local_offset_ms)) else { return };
        let stop = attr(open, b"stop").and_then(|t| time(t, self.local_offset_ms)).unwrap_or(start + 30 * 60_000);
        if stop <= self.from || start >= self.until {
            return;
        }
        let list = self.out.entry(id).or_default();
        if list.len() >= self.max_per {
            return;
        }
        let title = element(body, b"title").map(decode).unwrap_or_default();
        // (many channels repeat the same titles: one copy of each)
        let title = match self.titles.get(&title) {
            Some(t) => t.clone(),
            None => {
                self.titles.insert(title.clone());
                title
            }
        };
        let desc = if start < self.detail_until {
            element(body, b"desc").map(|d| take_utf16(decode(d), self.max_desc)).unwrap_or_default()
        } else {
            String::new()
        };
        list.push(Programme { start, stop, title, desc });
    }

    /// The guide as [Out] writes it: per channel its id and programmes, each list by start.
    pub fn finish(mut self) -> Vec<u8> {
        let mut o = Out::new();
        o.u32(self.out.len() as u32);
        for (id, list) in self.out.iter_mut() {
            list.sort_by_key(|p| p.start);
            o.bytes(id);
            o.u32(list.len() as u32);
            for p in list.iter() {
                o.i64(p.start);
                o.i64(p.stop);
                o.str(&p.title);
                o.str(&p.desc);
            }
        }
        o.into_inner()
    }

    #[cfg(test)]
    pub fn result(&mut self) -> HashMap<String, Vec<Programme>> {
        let mut m = HashMap::new();
        for (k, v) in self.out.iter_mut() {
            v.sort_by_key(|p| p.start);
            m.insert(String::from_utf8_lossy(k).into_owned(), v.clone());
        }
        m
    }
}

/// An attribute's raw value in an open tag (`name="v"` or `name='v'`, at a word's start).
pub fn attr<'a>(tag: &'a [u8], name: &[u8]) -> Option<&'a [u8]> {
    let mut from = 0;
    while let Some(rel) = memmem::find(&tag[from..], name) {
        let at = from + rel;
        let before_ok = at == 0 || matches!(tag[at - 1], b' ' | b'\t' | b'\n' | b'\r');
        let mut i = at + name.len();
        while i < tag.len() && matches!(tag[i], b' ' | b'\t') {
            i += 1;
        }
        if before_ok && tag.get(i) == Some(&b'=') {
            i += 1;
            while i < tag.len() && matches!(tag[i], b' ' | b'\t') {
                i += 1;
            }
            let q = *tag.get(i)?;
            if q == b'"' || q == b'\'' {
                let end = memchr::memchr(q, &tag[i + 1..])?;
                return Some(&tag[i + 1..i + 1 + end]);
            }
        }
        from = at + name.len();
    }
    None
}

/// An attribute's value as text: entities decoded, nothing trimmed.
fn decode_attr(raw: &[u8]) -> Vec<u8> {
    if memchr::memchr(b'&', raw).is_none() {
        return raw.to_vec();
    }
    let d = decode(raw);
    d.into_bytes()
}

/// The body of the first `<name ...>...</name>` in [body].
fn element<'a>(body: &'a [u8], name: &[u8]) -> Option<&'a [u8]> {
    let mut open = Vec::with_capacity(name.len() + 1);
    open.push(b'<');
    open.extend_from_slice(name);
    let mut close = Vec::with_capacity(name.len() + 2);
    close.extend_from_slice(b"</");
    close.extend_from_slice(name);
    let mut from = 0;
    loop {
        let at = from + memmem::find(&body[from..], &open)?;
        let after = at + open.len();
        match body.get(after) {
            Some(b' ' | b'\t' | b'\n' | b'\r' | b'>') => {
                let gt = after + memchr::memchr(b'>', &body[after..])?;
                if body[gt - 1] == b'/' {
                    return Some(&body[gt..gt]);
                }
                let end = gt + 1 + memmem::find(&body[gt + 1..], &close)?;
                return Some(&body[gt + 1..end]);
            }
            Some(b'/') => return Some(&body[after..after]),
            _ => from = after,
        }
    }
}

/// An XMLTV time ("20261223183000 +0100", the offset optional) in epoch milliseconds.
pub fn time(raw: &[u8], local_offset_ms: i64) -> Option<i64> {
    let t: Vec<u8> = raw.iter().copied().filter(|c| !c.is_ascii_whitespace()).collect();
    let digits = t.iter().take_while(|c| c.is_ascii_digit()).count();
    if digits < 12 {
        return None;
    }
    let n = |a: usize, b: usize| -> i64 { t[a..b].iter().fold(0i64, |v, c| v * 10 + (c - b'0') as i64) };
    let (y, mo, d, h, mi) = (n(0, 4), n(4, 6), n(6, 8), n(8, 10), n(10, 12));
    let s = if digits >= 14 { n(12, 14) } else { 0 };
    if !(1..=12).contains(&mo) || !(1..=31).contains(&d) || h > 23 || mi > 59 || s > 60 {
        return None;
    }
    let mut rest = &t[digits..];
    let offset_ms = if let Some(&sign) = rest.first().filter(|c| **c == b'+' || **c == b'-') {
        rest = &rest[1..];
        let od: Vec<u8> = rest.iter().copied().filter(|c| c.is_ascii_digit()).take(4).collect();
        if od.len() < 4 {
            return None;
        }
        let oh = ((od[0] - b'0') * 10 + (od[1] - b'0')) as i64;
        let om = ((od[2] - b'0') * 10 + (od[3] - b'0')) as i64;
        let v = (oh * 60 + om) * 60_000;
        if sign == b'-' { -v } else { v }
    } else if rest.first() == Some(&b'Z') {
        0
    } else {
        local_offset_ms
    };
    let days = days_from_civil(y, mo, d);
    Some(((days * 24 + h) * 60 + mi) * 60_000 + s * 1000 - offset_ms)
}

/// Days since 1970-01-01 of a date (Howard Hinnant's algorithm).
fn days_from_civil(y: i64, m: i64, d: i64) -> i64 {
    let y = if m <= 2 { y - 1 } else { y };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let mp = (m + 9) % 12;
    let doy = (153 * mp + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146097 + doe - 719468
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn times() {
        // 2026-12-23 18:30:00 +0100 = 17:30 UTC
        assert_eq!(time(b"20261223183000 +0100", 0), Some(1_798_047_000_000));
        assert_eq!(time(b"20261223173000 +0000", 0), Some(1_798_047_000_000));
        assert_eq!(time(b"20261223173000Z", 0), Some(1_798_047_000_000));
        assert_eq!(time(b"20261223183000", 3_600_000), Some(1_798_047_000_000));
        assert_eq!(time(b"202612231830 +0100", 0), Some(1_798_047_000_000));
        assert_eq!(time(b"19700101000000 -0130", 0), Some(5_400_000));
        assert_eq!(time(b"bad", 0), None);
        assert_eq!(time(b"20261399000000 +0000", 0), None);
    }

    fn guide() -> Guide {
        let from = time(b"20261223170000 +0000", 0).unwrap();
        Guide::new(vec!["svt1.se".to_string(), "a&b".to_string()], from, from + 3 * 3_600_000, from + 3_600_000, 3, 10, 0)
    }

    const XML: &str = r#"<?xml version="1.0" encoding="UTF-8"?>
<tv generator-info-name="x">
  <channel id="svt1.se"><display-name>SVT1</display-name></channel>
  <programme start="20261223160000 +0000" stop="20261223170000 +0000" channel="svt1.se"><title>Gone</title></programme>
  <programme start="20261223170000 +0000" stop="20261223180000 +0000" channel="svt1.se"><title lang="sv">Rapport &amp; v&#228;der</title><desc lang="sv">A long description that is cut</desc></programme>
  <programme start="20261223190000 +0000" stop="20261223200000 +0000" channel="svt1.se"><title>Later</title><desc>No desc kept</desc></programme>
  <programme start="20261223180000 +0000" stop="20261223190000 +0000" channel="svt1.se"><title><![CDATA[Film & co]]></title></programme>
  <programme start="20261223183000 +0000" stop="20261223190000 +0000" channel="svt1.se"><title>Fourth is over the cap</title></programme>
  <programme start="20261223170000 +0000" channel="other"><title>Not wanted</title></programme>
  <programme channel='a&amp;b' start='20261223170000 +0000'><title>Quote and entity id</title></programme>
  <programmeX start="20261223170000 +0000" channel="svt1.se"><title>not a programme</title></programmeX>
</tv>"#;

    #[test]
    fn whole_guide_at_once() {
        let mut g = guide();
        g.feed(XML.as_bytes());
        let r = g.result();
        let svt = &r["svt1.se"];
        assert_eq!(svt.len(), 3);
        assert_eq!(svt[0].title, "Rapport & väder");
        assert_eq!(svt[0].desc, "A long des");
        assert_eq!(svt[1].title, "Film & co");
        assert_eq!(svt[2].title, "Later");
        assert_eq!(svt[2].desc, "");
        assert_eq!(r["a&b"][0].title, "Quote and entity id");
        assert_eq!(r["a&b"][0].stop - r["a&b"][0].start, 30 * 60_000);
        assert!(!r.contains_key("other"));
    }

    #[test]
    fn any_chunking_gives_the_same() {
        let mut whole = guide();
        whole.feed(XML.as_bytes());
        let want = whole.result();
        for size in [1usize, 2, 3, 7, 10, 11, 13, 64, 200] {
            let mut g = guide();
            for c in XML.as_bytes().chunks(size) {
                g.feed(c);
            }
            assert_eq!(g.result(), want, "chunks of {size}");
            assert!(g.buf.len() < 64, "kept {} bytes", g.buf.len());
        }
    }
}
