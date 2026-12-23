//! XML text as a guide writes it: CDATA, the five named entities and numeric ones.

/// The text of an element's body, entities decoded, CDATA unwrapped, trimmed.
pub fn decode(raw: &[u8]) -> String {
    let mut out: Vec<u8> = Vec::with_capacity(raw.len());
    let mut i = 0;
    while i < raw.len() {
        let b = raw[i];
        if b == b'<' && raw[i..].starts_with(b"<![CDATA[") {
            let start = i + 9;
            match memchr::memmem::find(&raw[start..], b"]]>") {
                Some(end) => {
                    out.extend_from_slice(&raw[start..start + end]);
                    i = start + end + 3;
                }
                None => {
                    out.extend_from_slice(&raw[start..]);
                    i = raw.len();
                }
            }
            continue;
        }
        if b == b'&' {
            if let Some(semi) = raw[i..].iter().take(12).position(|&c| c == b';') {
                let name = &raw[i + 1..i + semi];
                let ch: Option<char> = match name {
                    b"amp" => Some('&'),
                    b"lt" => Some('<'),
                    b"gt" => Some('>'),
                    b"quot" => Some('"'),
                    b"apos" => Some('\''),
                    _ if name.first() == Some(&b'#') => {
                        let (digits, radix) = if name.get(1).map(|c| *c | 0x20) == Some(b'x') {
                            (&name[2..], 16)
                        } else {
                            (&name[1..], 10)
                        };
                        std::str::from_utf8(digits).ok().and_then(|d| u32::from_str_radix(d, radix).ok()).and_then(char::from_u32)
                    }
                    _ => None,
                };
                if let Some(c) = ch {
                    let mut tmp = [0u8; 4];
                    out.extend_from_slice(c.encode_utf8(&mut tmp).as_bytes());
                    i += semi + 1;
                    continue;
                }
            }
        }
        out.push(b);
        i += 1;
    }
    let s = String::from_utf8_lossy(&out);
    s.trim().to_string()
}

/// [s] cut to at most [max] UTF-16 units (as Kotlin's `take` counts), on a char boundary.
pub fn take_utf16(s: String, max: usize) -> String {
    let mut units = 0;
    for (at, c) in s.char_indices() {
        units += c.len_utf16();
        if units > max {
            return s[..at].to_string();
        }
    }
    s
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn entities_and_cdata() {
        assert_eq!(decode(b"  Tom &amp; Jerry &#39;s &#x41; &lt;b&gt; "), "Tom & Jerry 's A <b>");
        assert_eq!(decode(b"<![CDATA[Fish & <Chips>]]>"), "Fish & <Chips>");
        assert_eq!(decode(b"a &unknown; b"), "a &unknown; b");
        assert_eq!(decode("Sm\u{e5}land".as_bytes()), "Sm\u{e5}land");
    }

    #[test]
    fn utf16_cut() {
        assert_eq!(take_utf16("abcdef".into(), 3), "abc");
        assert_eq!(take_utf16("\u{1F600}ab".into(), 2), "\u{1F600}");
        assert_eq!(take_utf16("\u{1F600}ab".into(), 1), "");
    }
}
