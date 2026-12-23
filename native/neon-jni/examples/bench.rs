//! A big provider's guide made up (20 000 channels, a week each), read in 64 KB chunks as the TV
//! downloads it: how long the read takes. `cargo run --release --example bench`
use std::time::Instant;

fn main() {
    let mut xml = String::from("<?xml version=\"1.0\"?>\n<tv>\n");
    let channels = 20_000;
    for c in 0..channels {
        xml.push_str(&format!("<channel id=\"ch{c}.se\"><display-name>Channel {c}</display-name></channel>\n"));
    }
    let base = 1_798_000_000i64;
    for c in 0..channels {
        for p in 0..40 {
            let s = base + p * 3600;
            xml.push_str(&format!(
                "<programme start=\"{}\" stop=\"{}\" channel=\"ch{c}.se\"><title lang=\"sv\">Programme {p} &amp; more</title><desc lang=\"sv\">A description of programme {p} on channel {c}, long enough to look like a real one in a guide.</desc></programme>\n",
                stamp(s), stamp(s + 3600)
            ));
        }
    }
    xml.push_str("</tv>\n");
    let wanted: Vec<String> = (0..2_000).map(|c| format!("ch{}.se", c * 10)).collect();
    let from = base * 1000;
    let t = Instant::now();
    let mut g = neon_fast::xmltv::Guide::new(wanted, from, from + 6 * 3_600_000, from + 3 * 3_600_000, 16, 240, 0);
    for c in xml.as_bytes().chunks(64 * 1024) {
        g.feed(c);
    }
    let seen = g.seen;
    let out = g.finish();
    println!("guide {} MB, {} programmes seen, {} KB out, in {} ms", xml.len() / 1_000_000, seen, out.len() / 1024, t.elapsed().as_millis());
}

fn stamp(epoch_s: i64) -> String {
    let days = epoch_s.div_euclid(86_400);
    let secs = epoch_s.rem_euclid(86_400);
    let (y, m, d) = civil(days);
    format!("{y:04}{m:02}{d:02}{:02}{:02}{:02} +0000", secs / 3600, secs / 60 % 60, secs % 60)
}

fn civil(z: i64) -> (i64, i64, i64) {
    let z = z + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    (if m <= 2 { y + 1 } else { y }, m, d)
}
