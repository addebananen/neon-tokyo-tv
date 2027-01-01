//! How the PC and the TV find each other, pair, and talk.
//!
//! Finding: a shout on the home network (UDP [PORT]); the TV answers with its own id and its door.
//! Pairing: numeric comparison, as Bluetooth does it. The PC first sends only a seal (a hash) of its
//! key, then the TV its key, then the PC opens the seal: nobody in between can choose keys that
//! make the two screens show the same six digits. Both people-sides say yes before anything is kept.
//! Talking: each call makes fresh keys (P-256) mixed with the kept one (HKDF-SHA256); every message is
//! AES-256-GCM with a counter, so none can be read, changed, left out or sent twice.
use aes_gcm::{aead::{Aead, KeyInit}, Aes256Gcm, Nonce};
use hkdf::Hkdf;
use p256::{ecdh::EphemeralSecret, elliptic_curve::sec1::ToEncodedPoint, PublicKey};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::io::{self, Read, Write};
use std::net::{IpAddr, Ipv4Addr, SocketAddr, TcpStream, UdpSocket};
use std::time::{Duration, Instant};

pub const PORT: u16 = 8131;
/// No message is ever near this long; a longer one is not ours.
const LONGEST: usize = 512 * 1024;

pub fn random<const N: usize>() -> [u8; N] { let mut b = [0u8; N]; getrandom::getrandom(&mut b).expect("the system's randomness"); b }
pub fn hex(b: &[u8]) -> String { b.iter().map(|x| format!("{x:02x}")).collect() }
pub fn unhex(s: &str) -> Option<Vec<u8>> {
    if s.len() % 2 != 0 || !s.is_ascii() { return None; }
    (0..s.len()).step_by(2).map(|i| u8::from_str_radix(&s[i..i + 2], 16).ok()).collect()
}
fn bad(why: &str) -> io::Error { io::Error::new(io::ErrorKind::InvalidData, why.to_string()) }
fn sha(parts: &[&[u8]]) -> [u8; 32] { let mut h = Sha256::new(); for p in parts { h.update(p); } h.finalize().into() }
fn keys(secret: &[u8], salt: &[u8], what: &str) -> [u8; 32] { let mut o = [0u8; 32]; Hkdf::<Sha256>::new(Some(salt), secret).expand(what.as_bytes(), &mut o).expect("32 bytes"); o }

struct Own { secret: EphemeralSecret, open: Vec<u8> }
impl Own {
    fn new() -> Own { let secret = EphemeralSecret::random(&mut Os); let open = secret.public_key().to_encoded_point(false).as_bytes().to_vec(); Own { secret, open } }
    fn with(&self, other: &[u8]) -> io::Result<Vec<u8>> {
        let p = PublicKey::from_sec1_bytes(other).map_err(|_| bad("not a key"))?;
        Ok(self.secret.diffie_hellman(&p).raw_secret_bytes().to_vec())
    }
}
struct Os;
impl p256::elliptic_curve::rand_core::RngCore for Os {
    fn next_u32(&mut self) -> u32 { u32::from_le_bytes(random()) }
    fn next_u64(&mut self) -> u64 { u64::from_le_bytes(random()) }
    fn fill_bytes(&mut self, d: &mut [u8]) { getrandom::getrandom(d).expect("the system's randomness") }
    fn try_fill_bytes(&mut self, d: &mut [u8]) -> Result<(), p256::elliptic_curve::rand_core::Error> { self.fill_bytes(d); Ok(()) }
}
impl p256::elliptic_curve::rand_core::CryptoRng for Os {}

fn put(s: &mut impl Write, b: &[u8]) -> io::Result<()> { let mut f = (b.len() as u32).to_be_bytes().to_vec(); f.extend_from_slice(b); s.write_all(&f) }
fn take(s: &mut impl Read) -> io::Result<Vec<u8>> {
    let mut n = [0u8; 4]; s.read_exact(&mut n)?;
    let n = u32::from_be_bytes(n) as usize;
    if n > LONGEST { return Err(bad("too long")); }
    let mut b = vec![0u8; n]; s.read_exact(&mut b)?; Ok(b)
}
fn plain(s: &mut impl Write, v: &Value) -> io::Result<()> { put(s, v.to_string().as_bytes()) }
fn said(s: &mut impl Read) -> io::Result<Value> { serde_json::from_slice(&take(s)?).map_err(|_| bad("not a word of ours")) }
fn part(v: &Value, k: &str) -> io::Result<Vec<u8>> { v[k].as_str().and_then(unhex).ok_or_else(|| bad("something is missing")) }

/// One direction of a call: its key and how many messages have gone.
struct Lane { key: Aes256Gcm, n: u64 }
impl Lane {
    fn new(k: [u8; 32]) -> Lane { Lane { key: Aes256Gcm::new(&k.into()), n: 0 } }
    fn nonce(&mut self) -> [u8; 12] { let mut x = [0u8; 12]; x[4..].copy_from_slice(&self.n.to_be_bytes()); self.n += 1; x }
    fn seal(&mut self, b: &[u8]) -> Vec<u8> { let n = self.nonce(); self.key.encrypt(Nonce::from_slice(&n), b).expect("sealed") }
    fn open(&mut self, b: &[u8]) -> io::Result<Vec<u8>> { let n = self.nonce(); self.key.decrypt(Nonce::from_slice(&n), b).map_err(|_| bad("not from our TV")) }
}

/// The side of a call one reads, and the one that is written: each can have its own thread.
pub struct Ear { s: TcpStream, lane: Lane }
pub struct Mouth { s: TcpStream, lane: Lane }
impl Ear { pub fn hear(&mut self) -> io::Result<Value> { let b = take(&mut self.s)?; serde_json::from_slice(&self.lane.open(&b)?).map_err(|_| bad("not a word of ours")) } }
impl Mouth {
    pub fn say(&mut self, v: &Value) -> io::Result<()> { let b = self.lane.seal(v.to_string().as_bytes()); put(&mut self.s, &b) }
    pub fn end(&self) { let _ = self.s.shutdown(std::net::Shutdown::Both); }
}

/// A TV this PC is paired with.
#[derive(Clone, Debug, PartialEq)]
pub struct Tv { pub id: String, pub key: [u8; 32], pub last: Option<IpAddr> }

/// A TV that answered: [pairs]: it has its pairing page up.
#[derive(Clone, Debug)]
pub struct Found { pub id: String, pub at: SocketAddr, pub pairs: bool }

/// Asks the home network for TVs for [long].
pub fn find(me: &str, long: Duration) -> Vec<Found> {
    let mut out: Vec<Found> = vec![];
    let Ok(s) = UdpSocket::bind((Ipv4Addr::UNSPECIFIED, 0)) else { return out };
    let _ = s.set_broadcast(true);
    let _ = s.set_read_timeout(Some(Duration::from_millis(150)));
    let word = format!("NEONTOKYO? 1 {me}");
    let mut to = vec![Ipv4Addr::BROADCAST];
    // (a PC with more than one network, a virtual machine's say, sends the general one out on any of them: the home's own too)
    if let Some(IpAddr::V4(a)) = own_address() { let o = a.octets(); to.push(Ipv4Addr::new(o[0], o[1], o[2], 255)); }
    let from = Instant::now(); let mut sent = None::<Instant>;
    let mut b = [0u8; 256];
    while from.elapsed() < long {
        if sent.map_or(true, |t| t.elapsed() > Duration::from_millis(500)) { for a in &to { let _ = s.send_to(word.as_bytes(), (*a, PORT)); } sent = Some(Instant::now()); }
        if let Ok((n, who)) = s.recv_from(&mut b) {
            let w: Vec<&str> = std::str::from_utf8(&b[..n]).unwrap_or("").split(' ').collect();
            if w.len() == 5 && w[0] == "NEONTOKYO!" && w[1] == "1" {
                if let Ok(p) = w[3].parse::<u16>() {
                    let f = Found { id: w[2].to_string(), at: SocketAddr::new(who.ip(), p), pairs: w[4] == "1" };
                    if !out.iter().any(|x| x.id == f.id && x.pairs == f.pairs) { out.retain(|x| x.id != f.id); out.push(f); }
                }
            }
        }
    }
    out
}

/// This PC's own address on the home network (nothing is sent to find it out).
pub fn own_address() -> Option<IpAddr> { let s = UdpSocket::bind((Ipv4Addr::UNSPECIFIED, 0)).ok()?; s.connect((Ipv4Addr::new(192, 168, 1, 1), 9)).ok()?; s.local_addr().ok().map(|a| a.ip()) }

fn call(at: SocketAddr) -> io::Result<TcpStream> {
    let s = TcpStream::connect_timeout(&at, Duration::from_secs(4))?;
    s.set_nodelay(true)?; s.set_read_timeout(Some(Duration::from_secs(75)))?; s.set_write_timeout(Some(Duration::from_secs(10)))?;
    Ok(s)
}

fn lanes(s: TcpStream, secret: &[u8], salt: &[u8]) -> io::Result<(Ear, Mouth)> {
    Ok((Ear { s: s.try_clone()?, lane: Lane::new(keys(secret, salt, "neon tv to pc")) }, Mouth { s, lane: Lane::new(keys(secret, salt, "neon pc to tv")) }))
}

/// The six digits both screens show.
fn digits(t: &[u8; 32]) -> String { format!("{:06}", u64::from_be_bytes(t[..8].try_into().unwrap()) % 1_000_000) }

/// Pairs with the TV at [at]: [same] shows the digits and comes back with what the person here said.
pub fn pair(at: SocketAddr, me: &str, name: &str, same: impl FnOnce(&str) -> bool) -> io::Result<Tv> {
    let mut s = call(at)?;
    let own = Own::new(); let na = random::<16>();
    let seal = sha(&[b"neon seal", &own.open, &na]);
    plain(&mut s, &json!({"t": "pair", "v": 1, "pc": me, "name": name, "seal": hex(&seal)}))?;
    let r = said(&mut s)?;
    if r["t"] != "pair" { return Err(bad("the TV does not pair now")); }
    let (kb, nb) = (part(&r, "key")?, part(&r, "n")?); let id = r["tv"].as_str().unwrap_or("").to_string();
    if nb.len() != 16 || id.is_empty() { return Err(bad("something is missing")); }
    plain(&mut s, &json!({"key": hex(&own.open), "n": hex(&na)}))?;
    let t = sha(&[b"neon pair", &own.open, &kb, &na, &nb, me.as_bytes(), b"|", id.as_bytes()]);
    let shared = own.with(&kb)?;
    let (mut ear, mut mouth) = lanes(s, &shared, &t)?;
    let yes = same(&digits(&t));
    mouth.say(&json!({"t": if yes { "yes" } else { "no" }}))?;
    if !yes { return Err(bad("the digits were not the same")); }
    if ear.hear()?["t"] != "yes" { return Err(bad("the TV said no")); }
    Ok(Tv { id, key: keys(&shared, &t, "neon kept"), last: Some(at.ip()) })
}

/// Calls a TV it is paired with.
pub fn meet(at: SocketAddr, me: &str, tv: &Tv) -> io::Result<(Ear, Mouth)> {
    let mut s = call(at)?;
    let own = Own::new(); let na = random::<16>();
    plain(&mut s, &json!({"t": "meet", "v": 1, "pc": me, "key": hex(&own.open), "n": hex(&na)}))?;
    let r = said(&mut s)?;
    if r["t"] != "meet" { return Err(io::Error::new(io::ErrorKind::PermissionDenied, "the TV does not know this PC")); }
    let (kb, nb) = (part(&r, "key")?, part(&r, "n")?);
    let mut secret = tv.key.to_vec(); secret.extend(own.with(&kb)?);
    let t = sha(&[b"neon meet", &own.open, &kb, &na, &nb, me.as_bytes(), b"|", tv.id.as_bytes()]);
    let (mut ear, mut mouth) = lanes(s, &secret, &t)?;
    // (both prove that they have the kept key before a word is said)
    mouth.say(&json!({"t": "here"}))?;
    if ear.hear()?["t"] != "here" { return Err(bad("not our TV")); }
    Ok((ear, mouth))
}

/// The TV's side, for the tests and for trying the PC's without a TV (examples/tv.rs): one caller let
/// in. The real one is Kotlin (PcTalk.kt). Comes back with the pairing's key, or the call.
#[doc(hidden)]
pub mod stand_in {
    use super::*;
    pub enum Came { Paired(Tv), Call(Ear, Mouth) }
    pub fn take_in(mut s: TcpStream, me: &str, known: Option<&Tv>, same: impl FnOnce(&str) -> bool) -> io::Result<Came> {
        let r = said(&mut s)?; let pc = r["pc"].as_str().unwrap_or("").to_string(); let own = Own::new(); let nb = random::<16>();
        // (the lanes the other way round)
        let turn = |s: TcpStream, k: &[u8], t: &[u8]| -> io::Result<(Ear, Mouth)> { Ok((Ear { s: s.try_clone()?, lane: Lane::new(keys(k, t, "neon pc to tv")) }, Mouth { s, lane: Lane::new(keys(k, t, "neon tv to pc")) })) };
        if r["t"] == "pair" {
            plain(&mut s, &json!({"t": "pair", "tv": me, "key": hex(&own.open), "n": hex(&nb)}))?;
            let o = said(&mut s)?; let (ka, na) = (part(&o, "key")?, part(&o, "n")?);
            if sha(&[b"neon seal", &ka, &na]).to_vec() != part(&r, "seal")? { return Err(bad("the seal was broken")); }
            let t = sha(&[b"neon pair", &ka, &own.open, &na, &nb, pc.as_bytes(), b"|", me.as_bytes()]); let k = own.with(&ka)?; let (mut ear, mut mouth) = turn(s, &k, &t)?;
            let yes = same(&digits(&t)); mouth.say(&json!({"t": if yes { "yes" } else { "no" }}))?;
            if !yes || ear.hear()?["t"] != "yes" { return Err(bad("no")); }
            return Ok(Came::Paired(Tv { id: pc, key: keys(&k, &t, "neon kept"), last: None }));
        }
        let Some(tv) = known.filter(|k| k.id == pc) else { plain(&mut s, &json!({"t": "no"}))?; return Err(bad("a stranger")) };
        let (ka, na) = (part(&r, "key")?, part(&r, "n")?); let mut k = tv.key.to_vec(); k.extend(own.with(&ka)?);
        plain(&mut s, &json!({"t": "meet", "key": hex(&own.open), "n": hex(&nb)}))?;
        let (mut ear, mut mouth) = turn(s, &k, &sha(&[b"neon meet", &ka, &own.open, &na, &nb, pc.as_bytes(), b"|", me.as_bytes()]))?;
        if ear.hear()?["t"] != "here" { return Err(bad("not our PC")); }
        mouth.say(&json!({"t": "here"}))?;
        Ok(Came::Call(ear, mouth))
    }
}

#[cfg(test)]
mod tests {
    #[test] fn paired_then_met_and_a_stranger_kept_out() {
        use stand_in::*;
        let l = std::net::TcpListener::bind("127.0.0.1:0").unwrap(); let at = l.local_addr().unwrap(); let (t, r) = std::sync::mpsc::channel::<String>();
        let tv = std::thread::spawn(move || {
            let Came::Paired(pc) = take_in(l.accept().unwrap().0, "tv1", None, |d| { t.send(d.into()).unwrap(); true }).unwrap() else { panic!() };
            assert!(take_in(l.accept().unwrap().0, "tv1", Some(&pc), |_| true).is_err()); assert!(take_in(l.accept().unwrap().0, "tv1", Some(&pc), |_| true).is_err());
            let Came::Call(mut ear, mut mouth) = take_in(l.accept().unwrap().0, "tv1", Some(&pc), |_| true).unwrap() else { panic!() };
            assert_eq!(ear.hear().unwrap()["t"], "hi"); mouth.say(&json!({"t": "start", "id": "steam:1", "q": 1})).unwrap();
        });
        let mut mine = String::new(); let k = pair(at, "pc1", "Spelrummet", |d| { mine = d.into(); true }).unwrap(); assert_eq!(mine, r.recv().unwrap());
        assert_eq!(meet(at, "pc2", &k).err().unwrap().kind(), io::ErrorKind::PermissionDenied);
        let mut wrong = k.clone(); wrong.key[5] ^= 1; assert!(meet(at, "pc1", &wrong).is_err());
        let (mut ear, mut mouth) = meet(at, "pc1", &k).unwrap(); mouth.say(&json!({"t": "hi"})).unwrap(); assert_eq!(ear.hear().unwrap()["id"], "steam:1"); tv.join().unwrap();
    }
    use super::*;
    #[test] fn a_message_changed_or_sent_twice_is_refused() {
        let k = random(); let mut a = Lane::new(k); let mut b = Lane::new(k);
        let m = a.seal(b"start"); let mut x = m.clone(); x[2] ^= 1;
        assert!(Lane::new(k).open(&x).is_err());
        assert_eq!(b.open(&m).unwrap(), b"start"); assert!(b.open(&m).is_err());
    }
    #[test] fn the_digits_are_six() { assert_eq!(digits(&[0; 32]), "000000"); assert_eq!(digits(&sha(&[b"x"])).len(), 6); }
    #[test] fn hex_there_and_back() { assert_eq!(unhex(&hex(&[0, 15, 255])).unwrap(), [0, 15, 255]); assert!(unhex("zz").is_none() && unhex("å1").is_none()); }
}
