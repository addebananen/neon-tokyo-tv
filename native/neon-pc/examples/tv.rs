//! A TV that is not one, for trying the Windows program on its own machine: answers the shout, says
//! yes to the digits, then starts [what] on the PC and says what came of it. Writes what happens to stdout.
//! cargo run --example tv -- own:prov.url
use neon_pc::link::{stand_in::{take_in, Came}, Tv, PORT};
use serde_json::json;
use std::net::{TcpListener, UdpSocket};
fn main() {
    let what = std::env::args().nth(1).unwrap_or_default();
    std::thread::spawn(|| { let u = UdpSocket::bind(("0.0.0.0", PORT)).expect("the shout's port"); let mut b = [0; 128]; while let Ok((n, who)) = u.recv_from(&mut b) { if b[..n].starts_with(b"NEONTOKYO? 1 ") { let _ = u.send_to(format!("NEONTOKYO! 1 tv1 {PORT} 1").as_bytes(), who); } } });
    let l = TcpListener::bind(("0.0.0.0", PORT)).expect("the door"); let mut pc: Option<Tv> = None; println!("open");
    for s in l.incoming().flatten() {
        match take_in(s, "tv1", pc.as_ref(), |d| { println!("digits {d}"); true }) {
            Ok(Came::Paired(k)) => { println!("paired"); pc = Some(k) }
            Ok(Came::Call(mut ear, mut mouth)) => { println!("in touch"); while let Ok(m) = ear.hear() { println!("{m}"); if m["t"] == "games" { mouth.say(&json!({"t": "start", "id": what, "q": 1})).expect("said"); } if m["t"] == "did" { println!("done {}", m["ok"]); return; } } }
            Err(e) => println!("out: {e}"),
        }
    }
}
