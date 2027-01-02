//! A PC without Windows, for trying the TV's side: pairs at the address given, then calls and answers.
//! cargo run --example sim -- 127.0.0.1:8131 [rounds]
use neon_pc::link;
use serde_json::json;
fn main() -> std::io::Result<()> {
    let at = std::env::args().nth(1).unwrap_or("127.0.0.1:8131".into()).parse().expect("an address");
    let tv = link::pair(at, "0011aabb", "Spelrummet", |d| { println!("digits {d}"); true })?;
    println!("paired");
    // (a call with another key is thrown out)
    let mut wrong = tv.clone(); wrong.key[0] ^= 1;
    println!("wrong key let in: {}", link::meet(at, "0011aabb", &wrong).is_ok());
    let (mut ear, mut mouth) = link::meet(at, "0011aabb", &tv)?;
    mouth.say(&json!({"t": "hi", "name": "Spelrummet", "mac": "02:00:00:00:00:01", "streams": true}))?;
    mouth.say(&json!({"t": "games", "games": [{"id": "steam:1", "title": "ELDEN RING", "store": "Steam"}]}))?;
    loop {
        let m = ear.hear()?;
        println!("{m}");
        if m["t"] == "start" { mouth.say(&json!({"t": "did", "q": m["q"], "ok": m["id"] == "steam:1"}))?; }
        if m["t"] == "end" { mouth.end(); return Ok(()); }
    }
}
