//! An M3U playlist read as it streams in, line by line, as Kotlin's M3uParser did: the same
//! attributes, the same names and the same films and series left out, so every channel keeps the
//! id its favourites are saved under. Kotlin still makes the channels (ids, numbers, catch-up)
//! from what this hands back; the work of a provider's tens of thousands of lines (the line
//! scanning and the attribute matching, a regular expression per line in Kotlin) is done here.

use crate::out::Out;

/// The attributes Kotlin's channel needs, in the order they are written out.
pub const ATTRS: [&[u8]; 11] = [
    b"tvg-id", b"tvg-name", b"group-title", b"tvg-logo", b"tvg-chno", b"catchup", b"catchup-type",
    b"catchup-source", b"catchup-days", b"timeshift", b"tvg-rec",
];

#[derive(Debug, Default, Clone, PartialEq)]
pub struct Entry {
    pub name: String,
    pub url: String,
    pub group: String,
    pub attrs: [Option<String>; 11],
}

#[derive(Default)]
pub struct Playlist {
    buf: Vec<u8>,
    pub epg: String,
    pending: Option<[Option<String>; 11]>,
    pending_name: String,
    pending_group: String,
    pub entries: Vec<Entry>,
}

impl Playlist {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn feed(&mut self, data: &[u8]) {
        self.buf.extend_from_slice(data);
        let buf = std::mem::take(&mut self.buf);
        let mut start = 0;
        while let Some(rel) = memchr::memchr2(b'\n', b'\r', &buf[start..]) {
            self.line(&buf[start..start + rel]);
            start += rel + 1;
        }
        self.buf = buf;
        self.buf.drain(..start);
    }

    /// The last line, with no line end after it.
    pub fn flush(&mut self) {
        if !self.buf.is_empty() {
            let rest = std::mem::take(&mut self.buf);
            self.line(&rest);
        }
    }

    pub fn finish(mut self) -> Vec<u8> {
        self.flush();
        let mut o = Out::new();
        o.str(&self.epg);
        o.u32(self.entries.len() as u32);
        for e in &self.entries {
            o.str(&e.name);
            o.str(&e.url);
            o.str(&e.group);
            for a in &e.attrs {
                match a {
                    Some(v) => {
                        o.u32(1);
                        o.str(v);
                    }
                    None => o.u32(0),
                }
            }
        }
        o.into_inner()
    }

    fn line(&mut self, raw: &[u8]) {
        let text = String::from_utf8_lossy(raw);
        let line = text.trim();
        if line.is_empty() {
            return;
        }
        let b = line.as_bytes();
        if starts_with_ci(b, b"#EXTM3U") {
            let pairs = attributes(line);
            let get = |k: &str| pairs.iter().rev().find(|(n, _)| n == k).map(|(_, v)| v.clone());
            if let Some(url) = get("url-tvg").or_else(|| get("x-tvg-url")) {
                self.epg = url;
            }
            // (some lists name several guides; the first is the one to use)
            self.epg = self.epg.split(',').next().unwrap_or("").trim().to_string();
        } else if starts_with_ci(b, b"#EXTINF") {
            let head = line.split_once(',').map(|(h, _)| h).unwrap_or(line);
            let pairs = attributes(head);
            let mut wanted: [Option<String>; 11] = Default::default();
            for (i, k) in ATTRS.iter().enumerate() {
                // (a name given twice: the last one counts, as a map made from the list keeps it)
                wanted[i] = pairs.iter().rev().find(|(n, _)| n.as_bytes() == *k).map(|(_, v)| v.clone());
            }
            self.pending = Some(wanted);
            self.pending_name = line.rsplit_once(',').map(|(_, n)| n.trim().to_string()).unwrap_or_default();
            self.pending_group.clear();
        } else if starts_with_ci(b, b"#EXTGRP:") {
            self.pending_group = line[line.find(':').map(|i| i + 1).unwrap_or(line.len())..].trim().to_string();
        } else if b[0] == b'#' {
        } else {
            let attrs = self.pending.take().unwrap_or_default();
            if is_vod(line) {
                return;
            }
            self.entries.push(Entry {
                name: std::mem::take(&mut self.pending_name),
                url: line.to_string(),
                group: std::mem::take(&mut self.pending_group),
                attrs,
            });
        }
    }
}

fn starts_with_ci(b: &[u8], p: &[u8]) -> bool {
    b.len() >= p.len() && b[..p.len()].eq_ignore_ascii_case(p)
}

fn word(c: u8) -> bool {
    c.is_ascii_alphanumeric() || c == b'_' || c == b'-'
}

/// Every `name="value"` in [text], as Kotlin's `([\w-]+)="([^"]*)"` finds them: names lowered,
/// values trimmed, in order.
pub fn attributes(text: &str) -> Vec<(String, String)> {
    let b = text.as_bytes();
    let mut out = Vec::new();
    let mut from = 0;
    while let Some(rel) = memchr::memmem::find(&b[from..], b"=\"") {
        let eq = from + rel;
        let mut k = eq;
        while k > from && word(b[k - 1]) {
            k -= 1;
        }
        let vstart = eq + 2;
        if k == eq {
            from = vstart;
            continue;
        }
        let Some(vlen) = memchr::memchr(b'"', &b[vstart..]) else { break };
        let key = text[k..eq].to_ascii_lowercase();
        let value = text[vstart..vstart + vlen].trim().to_string();
        out.push((key, value));
        from = vstart + vlen + 1;
    }
    out
}

/// A film or an episode that an Xtream "m3u_plus" list mixes in with the channels.
pub fn is_vod(url: &str) -> bool {
    let path = url.split('?').next().unwrap_or("").to_lowercase();
    path.contains("/movie/") || path.contains("/series/") || path.ends_with(".mp4") || path.ends_with(".mkv") || path.ends_with(".avi")
}

#[cfg(test)]
mod tests {
    use super::*;

    const LIST: &str = "#EXTM3U url-tvg=\"http://g.example/epg.xml.gz,http://other\"\r\n\
#EXTINF:-1 tvg-id=\"svt1.se\" tvg-name=\"SVT1 HD\" tvg-logo=\"http://l/svt1.png\" group-title=\"Sverige\" tvg-chno=\"1\",SVT1 HD\r\n\
http://p.example/live/u/p/1.ts\r\n\
#EXTINF:-1 tvg-id=\"\" GROUP-TITLE=\" Sport \" catchup=\"xc\" catchup-days=\"7\",Sport, Live\n\
#EXTGRP:Ignored when group-title is there\n\
http://p.example/live/u/p/2.ts\n\
#EXTINF:-1 group-title=\"Filmer\",A film\n\
http://p.example/movie/u/p/3.mkv\n\
#EXTINF:-1,Bare\n\
#EXTGRP:Grupp\n\
#EXTVLCOPT:http-user-agent=x\n\
http://p.example/live/u/p/4.m3u8?token=1\n\
http://p.example/live/u/p/5.ts";

    fn get<'a>(e: &'a Entry, k: &str) -> Option<&'a str> {
        ATTRS.iter().position(|a| *a == k.as_bytes()).and_then(|i| e.attrs[i].as_deref())
    }

    #[test]
    fn as_kotlin_reads_it() {
        let mut last = Playlist::new();
        last.feed(LIST.as_bytes());
        last.flush();
        let e = &last.entries;
        assert_eq!(last.epg, "http://g.example/epg.xml.gz");
        assert_eq!(e.len(), 4);
        assert_eq!(e[0].name, "SVT1 HD");
        assert_eq!(get(&e[0], "tvg-id"), Some("svt1.se"));
        assert_eq!(get(&e[0], "tvg-chno"), Some("1"));
        assert_eq!(get(&e[0], "group-title"), Some("Sverige"));
        // (the name after the last comma, as Kotlin's substringAfterLast)
        assert_eq!(e[1].name, "Live");
        assert_eq!(get(&e[1], "tvg-id"), Some(""));
        assert_eq!(get(&e[1], "group-title"), Some("Sport"));
        assert_eq!(get(&e[1], "catchup"), Some("xc"));
        assert_eq!(get(&e[1], "tvg-logo"), None);
        // (the film is left out, the group line before it kept for the next channel, as in Kotlin)
        assert_eq!(e[2].name, "Bare");
        assert_eq!(e[2].group, "Grupp");
        assert_eq!(e[2].url, "http://p.example/live/u/p/4.m3u8?token=1");
        assert_eq!(e[3].name, "");
        assert_eq!(e[3].url, "http://p.example/live/u/p/5.ts");
        assert!(e[3].attrs.iter().all(|a| a.is_none()));
    }

    #[test]
    fn chunks_change_nothing() {
        let read = |size: usize| {
            let mut p = Playlist::new();
            for c in LIST.as_bytes().chunks(size) {
                p.feed(c);
            }
            p.finish()
        };
        let whole = read(LIST.len());
        for s in [1, 2, 5, 17, 64] {
            assert_eq!(read(s), whole, "chunks of {s}");
        }
    }

    #[test]
    fn attribute_matching() {
        assert_eq!(attributes("a b-c=\"x\" d=\" y \""), vec![("b-c".into(), "x".into()), ("d".into(), "y".into())]);
        assert_eq!(attributes(" =\"tvg-id=\"5\""), vec![("tvg-id".into(), "5".into())]);
        assert_eq!(attributes("k=\"open"), vec![]);
    }
}
