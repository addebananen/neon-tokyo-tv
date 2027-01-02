//! The thread that keeps in touch with the TV: it looks for it, calls it, says which games there
//! are, and starts the one that is asked for. What it knows is in [Shared]; the window only reads it.
use crate::desk;
use neon_pc::{games::{self, Game, Start}, link::{self, Mouth, Tv}};
use serde_json::json;
use std::net::SocketAddr;
use std::sync::{mpsc, Arc, Condvar, Mutex};
use std::time::{Duration, Instant};

#[derive(Clone, PartialEq, Debug)]
pub enum Face { /** No TV yet: it looks for one with its pairing page up. */ Looking, /** The digits both show. */ Same(String), /** Yes was said here; the TV's is waited for. */ Waits, /** In touch. */ Linked, /** Paired, but the TV is off or away. */ Away }

pub struct State { pub face: Face, pub me: String, pub tv: Option<Tv>, pub games: Vec<Game>, pub open: bool, pub mouth: Option<Arc<Mutex<Mouth>>>, pub said: Option<mpsc::Sender<bool>> }
pub struct Shared { pub s: Mutex<State>, pub wake: Condvar }

impl Shared {
    fn set(&self, f: Face) { let mut s = self.s.lock().unwrap(); if s.face != f { s.face = f; drop(s); desk::changed(); } }
    /** Something changed (the window opened, the PC woke): look again now. */
    pub fn stir(&self) { self.wake.notify_all(); }
    fn rest(&self, d: Duration) { let s = self.s.lock().unwrap(); let _ = self.wake.wait_timeout(s, d); }
    /** The owner said whether the digits are the same. */
    pub fn answer(&self, yes: bool) { let mut s = self.s.lock().unwrap(); if let Some(t) = s.said.take() { let _ = t.send(yes); s.face = if yes { Face::Waits } else { Face::Looking }; } drop(s); desk::changed(); }
    pub fn forget(&self) { let mut s = self.s.lock().unwrap(); s.tv = None; s.face = Face::Looking; if let Some(m) = s.mouth.take() { m.lock().unwrap().end(); } desk::keep(&s.me, None); drop(s); self.stir(); desk::changed(); }
    /** The call is over (the PC slept): a new one. */
    pub fn hang_up(&self) { let m = self.s.lock().unwrap().mouth.take(); if let Some(m) = m { m.lock().unwrap().end(); } self.stir(); }
}

pub fn run(at: Arc<Shared>) {
    std::thread::spawn({ let at = at.clone(); move || loop { let g = desk::games(); let mut s = at.s.lock().unwrap(); if s.games != g { s.games = g; let (m, w) = (s.mouth.clone(), list(&s.games)); drop(s); if let Some(m) = m { let _ = m.lock().unwrap().say(&w); } desk::changed(); } else { drop(s); } std::thread::sleep(Duration::from_secs(300)); } });
    std::thread::spawn(move || { let mut misses = 0u32; loop { misses = if once(&at) { 0 } else { misses + 1 }; let open = at.s.lock().unwrap().open; at.rest(Duration::from_secs(if open { 1 } else { (3 * misses as u64).clamp(2, 30) })); } });
}

fn list(g: &[Game]) -> serde_json::Value { json!({"t": "games", "games": g.iter().map(Game::said).collect::<Vec<_>>()}) }

/** One try: true when it was in touch. */
fn once(at: &Arc<Shared>) -> bool {
    let (me, tv, open) = { let s = at.s.lock().unwrap(); (s.me.clone(), s.tv.clone(), s.open) };
    let Some(tv) = tv else {
        // (nobody is looked for unless the owner has the window up)
        if open { pair(at, &me); }
        return false;
    };
    let straight = tv.last.map(|ip| SocketAddr::new(ip, link::PORT));
    let mut met = straight.and_then(|a| match link::meet(a, &me, &tv) { Ok(x) => Some(Ok((a, x))), Err(e) if e.kind() == std::io::ErrorKind::PermissionDenied => Some(Err(e)), Err(_) => None });
    if !matches!(met, Some(Ok(_))) { if let Some(f) = link::find(&me, Duration::from_secs(2)).into_iter().find(|f| f.id == tv.id) { met = link::meet(f.at, &me, &tv).ok().map(|x| Ok((f.at, x))); } else { met = None; } }
    let Some(Ok((a, (mut ear, mouth)))) = met else { at.set(Face::Away); return false };
    if tv.last != Some(a.ip()) { let mut s = at.s.lock().unwrap(); if let Some(t) = s.tv.as_mut() { t.last = Some(a.ip()); let t = t.clone(); desk::keep(&me, Some(&t)); } }
    let mouth = Arc::new(Mutex::new(mouth));
    let first = { let mut s = at.s.lock().unwrap(); s.mouth = Some(mouth.clone()); list(&s.games) };
    let ok = { let mut m = mouth.lock().unwrap(); m.say(&json!({"t": "hi", "name": desk::name(), "mac": desk::mac(link::own_address()), "streams": desk::streams(), "version": env!("CARGO_PKG_VERSION")})).and_then(|_| m.say(&first)).is_ok() };
    if ok {
        at.set(Face::Linked);
        let beats = mouth.clone();
        std::thread::spawn(move || { let mut from = Instant::now(); loop { std::thread::sleep(Duration::from_secs(1)); if Arc::strong_count(&beats) < 2 { return; } if from.elapsed() > Duration::from_secs(25) { from = Instant::now(); if beats.lock().unwrap().say(&json!({"t": "beat"})).is_err() { beats.lock().unwrap().end(); return; } } } });
        while let Ok(m) = ear.hear() {
            let did = match m["t"].as_str() {
                // (only what stands in the list, and by its id alone)
                Some("start") => { let g = { let s = at.s.lock().unwrap(); s.games.iter().find(|g| m["id"] == g.id.as_str()).cloned() }; g.map_or(false, |g| match g.start { Start::Link(l) => desk::open(&l, None), Start::File(f, d) => desk::open(&f.to_string_lossy(), Some(&d.to_string_lossy())) }) }
                Some("sleep") => { std::thread::spawn(|| { std::thread::sleep(Duration::from_millis(600)); desk::sleep(); }); true }
                // (the TV asks whether it is awake at all, before it says that it is)
                Some("ping") => true,
                _ => continue,
            };
            if mouth.lock().unwrap().say(&json!({"t": "did", "q": m["q"], "ok": did})).is_err() { break; }
        }
    }
    mouth.lock().unwrap().end();
    at.s.lock().unwrap().mouth = None;
    if at.s.lock().unwrap().tv.is_some() { at.set(Face::Away); }
    true
}

fn pair(at: &Arc<Shared>, me: &str) {
    at.set(Face::Looking);
    let Some(f) = link::find(me, Duration::from_secs(2)).into_iter().find(|f| f.pairs) else { return };
    let shows = at.clone();
    let r = link::pair(f.at, me, &desk::name(), move |d| {
        let (t, r) = mpsc::channel();
        { let mut s = shows.s.lock().unwrap(); s.said = Some(t); s.face = Face::Same(d.to_string()); }
        desk::changed();
        r.recv_timeout(Duration::from_secs(120)).unwrap_or(false)
    });
    let mut s = at.s.lock().unwrap(); s.said = None;
    match r { Ok(tv) => { desk::keep(me, Some(&tv)); s.tv = Some(tv); s.face = Face::Away; } Err(_) => s.face = Face::Looking }
    drop(s); desk::changed();
}

pub fn scan(steam: Option<&std::path::Path>, epic: &std::path::Path, own: &std::path::Path, gog: Vec<Game>) -> Vec<Game> {
    let mut all = steam.map(games::steam).unwrap_or_default();
    all.extend(games::epic(epic)); all.extend(gog); all.extend(games::own(own));
    games::together(all)
}
