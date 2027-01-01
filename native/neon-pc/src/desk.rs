//! Windows itself: the small window, the drop beside the clock, starting with the PC, and keeping the
//! key where only this user of this PC can read it (DPAPI).
use crate::{draw::{self, Look, Sheet}, talk::{self, Face, Shared, State}};
use neon_pc::{games::{Game, Start}, link::{self, Tv}};
use serde_json::{json, Value};
use std::net::IpAddr;
use std::path::PathBuf;
use std::ptr::{null, null_mut};
use std::sync::{atomic::{AtomicIsize, AtomicU32, Ordering}, Arc, Condvar, Mutex, OnceLock};
use windows_sys::{core::PCWSTR, Win32::{Foundation::*, Globalization::GetUserDefaultUILanguage, Graphics::{Dwm::DwmSetWindowAttribute, Gdi::*}, NetworkManagement::IpHelper::*, Networking::WinSock::{AF_INET, SOCKADDR_IN}, Security::{Cryptography::*, *}, System::{LibraryLoader::GetModuleHandleW, Power::SetSuspendState, Registry::*, Threading::*}, UI::{HiDpi::*, Input::KeyboardAndMouse::*, Shell::*, WindowsAndMessaging::*}}};

static WINDOW: AtomicIsize = AtomicIsize::new(0);
static TRAY_AGAIN: AtomicU32 = AtomicU32::new(0);
static HOVER: AtomicIsize = AtomicIsize::new(-1);
static AT: OnceLock<Arc<Shared>> = OnceLock::new();
/// The TV's own letters, so the two look like one thing.
/// (both files call themselves "Outfit Thin"; which is which they tell by their weight, 400 and 600)
const LETTERS: [&[u8]; 2] = [include_bytes!("../../../app/src/main/res/font/outfit_regular.ttf"), include_bytes!("../../../app/src/main/res/font/outfit_semibold.ttf")];
unsafe fn own_letters() { for f in LETTERS { let n = 0u32; AddFontMemResourceEx(f.as_ptr() as _, f.len() as u32, null(), &n); } }
const CLASS: &str = "NeonTokyoPC";
const WM_TRAY: u32 = WM_APP + 1; const WM_CHANGED: u32 = WM_APP + 2; const WM_SHOWN: u32 = WM_APP + 3; const WM_MAKE_WAY: u32 = WM_APP + 4;
const W: i32 = 420; const H: i32 = 452;

fn w(s: &str) -> Vec<u16> { s.encode_utf16().chain([0]).collect() }
/// Swedish in the pictures even where Windows is not.
static IN_SWEDISH: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
fn sv() -> bool { IN_SWEDISH.load(Ordering::Relaxed) || (unsafe { GetUserDefaultUILanguage() } & 0x3ff) == 0x1d }
fn t(s: &'static str, e: &'static str) -> &'static str { if sv() { s } else { e } }
fn home() -> PathBuf { PathBuf::from(std::env::var_os("LOCALAPPDATA").unwrap_or_default()).join("NeonTokyo") }
fn own_games() -> PathBuf { home().join(t("Egna spel", "My games")) }
pub fn name() -> String { std::env::var("COMPUTERNAME").unwrap_or("PC".into()) }
pub fn changed() { let h = WINDOW.load(Ordering::Relaxed); if h != 0 { unsafe { PostMessageW(h as HWND, WM_CHANGED, 0, 0); } } }

// ── what it keeps ──

fn dpapi(b: &[u8], lock: bool) -> Option<Vec<u8>> {
    unsafe {
        let i = CRYPT_INTEGER_BLOB { cbData: b.len() as u32, pbData: b.as_ptr() as *mut u8 }; let mut o = CRYPT_INTEGER_BLOB { cbData: 0, pbData: null_mut() };
        let ok = if lock { CryptProtectData(&i, null(), null(), null(), null(), CRYPTPROTECT_UI_FORBIDDEN, &mut o) } else { CryptUnprotectData(&i, null_mut(), null(), null(), null(), CRYPTPROTECT_UI_FORBIDDEN, &mut o) };
        if ok == 0 { return None; }
        let v = std::slice::from_raw_parts(o.pbData, o.cbData as usize).to_vec(); LocalFree(o.pbData as _); Some(v)
    }
}
pub fn keep(me: &str, tv: Option<&Tv>) {
    let v = json!({"me": me, "tv": tv.map(|t| json!({"id": t.id, "key": link::hex(&t.key), "last": t.last.map(|a| a.to_string())}))});
    if let Some(b) = dpapi(v.to_string().as_bytes(), true) { let f = home().join("link.new"); if std::fs::write(&f, b).is_ok() { let _ = std::fs::rename(&f, home().join("link.bin")); } }
}
fn kept() -> (String, Option<Tv>) {
    let v: Option<Value> = std::fs::read(home().join("link.bin")).ok().and_then(|b| dpapi(&b, false)).and_then(|b| serde_json::from_slice(&b).ok());
    let Some(v) = v else { let me = link::hex(&link::random::<8>()); keep(&me, None); return (me, None) };
    let tv = v["tv"]["key"].as_str().and_then(link::unhex).and_then(|k| k.try_into().ok()).map(|key| Tv { id: v["tv"]["id"].as_str().unwrap_or("").into(), key, last: v["tv"]["last"].as_str().and_then(|a| a.parse().ok()) });
    (v["me"].as_str().unwrap_or("").into(), tv)
}

fn reg(root: HKEY, path: &str, name: &str) -> Option<String> {
    let mut b = [0u16; 1024]; let mut n = (b.len() * 2) as u32;
    let ok = unsafe { RegGetValueW(root, w(path).as_ptr(), w(name).as_ptr(), RRF_RT_REG_SZ | RRF_RT_REG_EXPAND_SZ, null_mut(), b.as_mut_ptr() as _, &mut n) };
    (ok == 0).then(|| String::from_utf16_lossy(&b[..(n as usize / 2).saturating_sub(1)]))
}
const RUN: &str = "Software\\Microsoft\\Windows\\CurrentVersion\\Run";
fn with_windows() -> bool { reg(HKEY_CURRENT_USER, RUN, CLASS).is_some() }
fn start_with_windows(on: bool) {
    unsafe {
        // (made if it is not there: a new account has none yet)
        let mut k: HKEY = null_mut(); if RegCreateKeyExW(HKEY_CURRENT_USER, w(RUN).as_ptr(), 0, null(), 0, KEY_SET_VALUE, null(), &mut k, null_mut()) != 0 { return; }
        if on { let v = w(&format!("\"{}\" --quiet", home().join("neon-pc.exe").display())); RegSetValueExW(k, w(CLASS).as_ptr(), 0, REG_SZ, v.as_ptr() as _, (v.len() * 2) as u32); } else { RegDeleteValueW(k, w(CLASS).as_ptr()); }
        RegCloseKey(k);
    }
}

// ── the PC ──

pub fn games() -> Vec<Game> {
    let steam = reg(HKEY_CURRENT_USER, "Software\\Valve\\Steam", "SteamPath").map(PathBuf::from);
    let data = PathBuf::from(std::env::var_os("PROGRAMDATA").unwrap_or_default());
    talk::scan(steam.as_deref(), &data.join("Epic\\EpicGamesLauncher\\Data\\Manifests"), &own_games(), gog())
}
fn gog() -> Vec<Game> {
    let root = "SOFTWARE\\WOW6432Node\\GOG.com\\Games"; let mut out = vec![];
    unsafe {
        let mut k: HKEY = null_mut(); if RegOpenKeyExW(HKEY_LOCAL_MACHINE, w(root).as_ptr(), 0, KEY_READ, &mut k) != 0 { return out; }
        for i in 0.. { let mut b = [0u16; 128]; let mut n = 128u32; if RegEnumKeyExW(k, i, b.as_mut_ptr(), &mut n, null(), null_mut(), null_mut(), null_mut()) != 0 { break; }
            let id = String::from_utf16_lossy(&b[..n as usize]); let p = format!("{root}\\{id}"); let v = |x: &str| reg(HKEY_LOCAL_MACHINE, &p, x).unwrap_or_default();
            let exe = PathBuf::from(v("exe")); if v("gameName").is_empty() || !v("dependsOn").is_empty() || !exe.is_file() { continue; }
            let dir = Some(v("workingDir")).filter(|d| !d.is_empty()).map(PathBuf::from).or(exe.parent().map(|p| p.to_path_buf())).unwrap_or_default();
            out.push(Game { id: format!("gog:{id}"), title: v("gameName"), store: "GOG", start: Start::File(exe, dir) }); }
        RegCloseKey(k);
    }
    out
}
pub fn open(what: &str, dir: Option<&str>) -> bool { let d = dir.map(w); unsafe { ShellExecuteW(null_mut(), w("open").as_ptr(), w(what).as_ptr(), null(), d.as_ref().map_or(null(), |d| d.as_ptr()), SW_SHOWNORMAL) as isize > 32 } }
/// Something that streams games (Apollo, Sunshine) answers on this PC.
pub fn streams() -> bool { std::net::TcpStream::connect_timeout(&([127, 0, 0, 1], 47989).into(), std::time::Duration::from_millis(400)).is_ok() }
pub fn sleep() {
    unsafe {
        let mut tok: HANDLE = null_mut();
        if OpenProcessToken(GetCurrentProcess(), TOKEN_ADJUST_PRIVILEGES | TOKEN_QUERY, &mut tok) != 0 {
            let mut p: TOKEN_PRIVILEGES = std::mem::zeroed(); p.PrivilegeCount = 1; p.Privileges[0].Attributes = SE_PRIVILEGE_ENABLED;
            if LookupPrivilegeValueW(null(), w("SeShutdownPrivilege").as_ptr(), &mut p.Privileges[0].Luid) != 0 { AdjustTokenPrivileges(tok, 0, &p, 0, null_mut(), null_mut()); }
            CloseHandle(tok);
        }
        SetSuspendState(0, 0, 0);
    }
}
/// The number of the network card that has [ip]: the TV wakes the PC by it.
pub fn mac(ip: Option<IpAddr>) -> Option<String> {
    let Some(IpAddr::V4(ip)) = ip else { return None };
    let mut n = 32_768u32; let mut b = vec![0u64; n as usize / 8];
    unsafe {
        if GetAdaptersAddresses(AF_INET as u32, GAA_FLAG_SKIP_ANYCAST | GAA_FLAG_SKIP_MULTICAST | GAA_FLAG_SKIP_DNS_SERVER, null(), b.as_mut_ptr() as _, &mut n) != 0 { return None; }
        let mut a = b.as_ptr() as *const IP_ADAPTER_ADDRESSES_LH;
        while !a.is_null() {
            let mut u = (*a).FirstUnicastAddress;
            while !u.is_null() { let s = (*u).Address.lpSockaddr as *const SOCKADDR_IN; if !s.is_null() && (*s).sin_family == AF_INET && (*s).sin_addr.S_un.S_addr == u32::from_ne_bytes(ip.octets()) && (*a).PhysicalAddressLength == 6 { let p = (*a).PhysicalAddress; return Some(p[..6].iter().map(|x| format!("{x:02X}")).collect::<Vec<_>>().join(":")); } u = (*u).Next; }
            a = (*a).Next;
        }
    }
    None
}

// ── the window ──

struct Words { title: String, text: String, digits: Option<String>, buttons: Vec<(&'static str, bool)> }
fn words(f: &Face, games: usize) -> Words {
    let found = if games == 0 { t("Inga spel hittade än. Lägg en genväg i mappen Egna spel så kommer den med.", "No games found yet. Put a shortcut in the folder My games and it is listed.").to_string() } else if sv() && games == 1 { "Ett spel på den här datorn kan startas från TV:n.".into() } else if sv() { format!("{games} spel på den här datorn kan startas från TV:n.") } else if games == 1 { "One game on this PC can be started from the TV.".into() } else { format!("{games} games on this PC can be started from the TV.") };
    match f {
        Face::Looking => Words { title: t("Letar efter din TV", "Looking for your TV").into(), text: t("Öppna Settings › Voice & calendar › Your PC på TV:n. Resten sköter vi.", "On the TV, open Settings › Voice & calendar › Your PC. We do the rest.").into(), digits: None, buttons: vec![(t("Stäng", "Close"), false)] },
        Face::Same(d) => Words { title: t("Står det samma på TV:n?", "Does the TV say the same?").into(), text: String::new(), digits: Some(format!("{} {}", &d[..3], &d[3..])), buttons: vec![(t("Nej", "No"), false), (t("Ja, samma", "Yes, the same"), true)] },
        Face::Waits => Words { title: t("Säg ja på TV:n också", "Say yes on the TV too").into(), text: t("Tryck OK på fjärrkontrollen.", "Press OK on the remote.").into(), digits: None, buttons: vec![] },
        Face::Linked => Words { title: t("Ihop med din TV", "Together with your TV").into(), text: format!("{found} {}", t("Jag startar med datorn och håller mig i bakgrunden.", "I start with the PC and stay in the background.")), digits: None, buttons: vec![(t("Klart", "Done"), true)] },
        Face::Away => Words { title: t("TV:n är av just nu", "The TV is off right now").into(), text: format!("{} {found}", t("Vi hittar varandra så fort den är på.", "We find each other as soon as it is on.")), digits: None, buttons: vec![(t("Stäng", "Close"), false)] },
    }
}
/// How it looks at each: about it for the TV, down at the digits, up at the TV, glad, asleep as the TV is.
fn look(f: &Face) -> Look { match f { Face::Looking => Look::At(if LEFT.load(Ordering::Relaxed) { -0.85 } else { 0.85 }, -0.12), Face::Same(_) => Look::At(0., 0.85), Face::Waits => Look::At(0., -0.75), Face::Linked => Look::Glad, Face::Away => Look::Shut } }
static LEFT: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

/** Each button's place, in the window's own measure. */
fn places(n: usize) -> Vec<(i32, i32, i32, i32)> { let bw = if n > 1 { 166 } else { 190 }; let all = bw * n as i32 + 14 * (n as i32 - 1).max(0); (0..n as i32).map(|i| ((W - all) / 2 + i * (bw + 14), H - 84, bw, 46)).collect() }

unsafe fn letters(dc: HDC, s: &str, size: i32, weight: i32, col: u32, r: (i32, i32, i32, i32), k: f32, more: u32) {
    let px = |v: i32| (v as f32 * k).round() as i32;
    let f = CreateFontW(-px(size), 0, 0, 0, weight, 0, 0, 0, DEFAULT_CHARSET as u32, OUT_TT_PRECIS as u32, CLIP_DEFAULT_PRECIS as u32, ANTIALIASED_QUALITY as u32, 0, w("Outfit Thin").as_ptr());
    let old = SelectObject(dc, f as _); SetTextColor(dc, col); SetBkMode(dc, TRANSPARENT as i32);
    let mut q = RECT { left: px(r.0), top: px(r.1), right: px(r.0 + r.2), bottom: px(r.1 + r.3) }; let s: Vec<u16> = s.encode_utf16().collect();
    DrawTextW(dc, s.as_ptr() as PCWSTR as _, s.len() as i32, &mut q, DT_CENTER | DT_NOPREFIX | more); SelectObject(dc, old); DeleteObject(f as _);
}

/** The whole window drawn once at scale [k]; [done] gets it. */
unsafe fn picture(f: &Face, games: usize, k: f32, hover: isize, done: impl FnOnce(HDC, i32, i32, &[u32])) {
    let (pw, ph) = ((W as f32 * k) as i32, (H as f32 * k) as i32);
    let mut i: BITMAPINFO = std::mem::zeroed(); i.bmiHeader.biSize = std::mem::size_of::<BITMAPINFOHEADER>() as u32; i.bmiHeader.biWidth = pw; i.bmiHeader.biHeight = -ph; i.bmiHeader.biPlanes = 1; i.bmiHeader.biBitCount = 32;
    let dc = CreateCompatibleDC(null_mut()); let mut bits = null_mut(); let b = CreateDIBSection(dc, &i, DIB_RGB_COLORS, &mut bits, null_mut(), 0); if b.is_null() { DeleteDC(dc); return; }
    let old = SelectObject(dc, b as _); let px = std::slice::from_raw_parts_mut(bits as *mut u32, (pw * ph) as usize); let x = words(f, games); let n = x.buttons.len();
    { let mut s = Sheet { px, w: pw as usize, h: ph as usize }; s.night((W as f32 * k / 2., 112. * k), 300. * k); s.drop(W as f32 * k / 2., 110. * k, 172. * k, look(f));
      for (j, ((_, main), (bx, by, bw, bh))) in x.buttons.iter().zip(places(n)).enumerate() { let over = hover == j as isize; let (c, a) = if *main { ((244., 247., 255.), if over { 1. } else { 0.93 }) } else { ((200., 215., 255.), if over { 0.26 } else { 0.15 }) }; s.pill(bx as f32 * k, by as f32 * k, bw as f32 * k, bh as f32 * k, c, a); } }
    letters(dc, &x.title, 25, 600, 0xFFF7F4, (20, 206, W - 40, 40), k, DT_SINGLELINE);
    if let Some(d) = &x.digits { letters(dc, d, 58, 600, 0xFFEFC8, (20, 254, W - 40, 80), k, DT_SINGLELINE) } else { letters(dc, &x.text, 16, 400, 0xE6CFC0, (44, 252, W - 88, 110), k, DT_WORDBREAK) }
    for ((s, main), (bx, by, bw, bh)) in x.buttons.iter().zip(places(n)) { letters(dc, s, 16, 600, if *main { 0x2A1208 } else { 0xFFF7F4 }, (bx, by, bw, bh), k, DT_SINGLELINE | DT_VCENTER); }
    GdiFlush(); done(dc, pw, ph, std::slice::from_raw_parts(bits as *const u32, (pw * ph) as usize)); SelectObject(dc, old); DeleteObject(b as _); DeleteDC(dc);
}

unsafe fn icon(n: i32) -> HICON {
    let mut i: BITMAPINFO = std::mem::zeroed(); i.bmiHeader.biSize = std::mem::size_of::<BITMAPINFOHEADER>() as u32; i.bmiHeader.biWidth = n; i.bmiHeader.biHeight = -n; i.bmiHeader.biPlanes = 1; i.bmiHeader.biBitCount = 32;
    let mut bits = null_mut(); let c = CreateDIBSection(null_mut(), &i, DIB_RGB_COLORS, &mut bits, null_mut(), 0); if c.is_null() { return null_mut(); }
    let d = draw::icon(n as usize); std::ptr::copy_nonoverlapping(d.as_ptr(), bits as *mut u8, d.len());
    let m = CreateBitmap(n, n, 1, 1, null()); let r = CreateIconIndirect(&ICONINFO { fIcon: 1, xHotspot: 0, yHotspot: 0, hbmMask: m, hbmColor: c }); DeleteObject(c as _); DeleteObject(m as _); r
}
unsafe fn tray(h: HWND, what: u32, f: &Face) {
    let mut d: NOTIFYICONDATAW = std::mem::zeroed(); d.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32; d.hWnd = h; d.uID = 1; d.uFlags = NIF_ICON | NIF_MESSAGE | NIF_TIP; d.uCallbackMessage = WM_TRAY;
    static ICON: OnceLock<isize> = OnceLock::new(); d.hIcon = *ICON.get_or_init(|| icon(GetSystemMetrics(SM_CXSMICON)) as isize) as HICON;
    let s = match f { Face::Linked => t("Neon Tokyo: ihop med TV:n", "Neon Tokyo: together with the TV"), Face::Away => t("Neon Tokyo: TV:n är av", "Neon Tokyo: the TV is off"), _ => t("Neon Tokyo: ingen TV än", "Neon Tokyo: no TV yet") };
    for (a, b) in d.szTip.iter_mut().zip(w(s)) { *a = b; }
    Shell_NotifyIconW(what, &d);
}
unsafe fn menu(h: HWND) {
    let m = CreatePopupMenu(); let paired = AT.get().unwrap().s.lock().unwrap().tv.is_some();
    AppendMenuW(m, MF_STRING, 1, w(t("Visa", "Show")).as_ptr()); AppendMenuW(m, MF_STRING, 2, w(t("Egna spel (mapp)", "My games (folder)")).as_ptr());
    AppendMenuW(m, MF_STRING | if with_windows() { MF_CHECKED } else { 0 }, 3, w(t("Starta med datorn", "Start with Windows")).as_ptr()); AppendMenuW(m, MF_SEPARATOR, 0, null());
    if paired { AppendMenuW(m, MF_STRING, 4, w(t("Glöm TV:n", "Forget the TV")).as_ptr()); }
    AppendMenuW(m, MF_STRING, 5, w(t("Avsluta", "Quit")).as_ptr());
    let mut p = POINT { x: 0, y: 0 }; GetCursorPos(&mut p); SetForegroundWindow(h);
    match TrackPopupMenu(m, TPM_RETURNCMD | TPM_RIGHTBUTTON, p.x, p.y, 0, h, null()) { 1 => show(h, true), 2 => { let _ = std::fs::create_dir_all(own_games()); open(&own_games().to_string_lossy(), None); } 3 => start_with_windows(!with_windows()), 4 => AT.get().unwrap().forget(), 5 => { DestroyWindow(h); } _ => {} }
    DestroyMenu(m);
}
unsafe fn show(h: HWND, on: bool) { let at = AT.get().unwrap(); if !on { at.answer(false); } at.s.lock().unwrap().open = on; ShowWindow(h, if on { SW_SHOWNORMAL } else { SW_HIDE }); if on { SetTimer(h, 1, 1700, None); } else { KillTimer(h, 1); } if on { SetForegroundWindow(h); at.stir(); } }
fn press(h: HWND, which: usize) { let at = AT.get().unwrap(); let f = at.s.lock().unwrap().face.clone(); match f { Face::Same(_) => at.answer(which == 1), _ => unsafe { show(h, false) } } }

unsafe extern "system" fn proc(h: HWND, m: u32, a: WPARAM, l: LPARAM) -> LRESULT {
    let at = AT.get().unwrap(); let k = GetDpiForWindow(h).max(96) as f32 / 96.;
    let under = || { let (x, y) = (((l & 0xffff) as i16) as f32 / k, ((l >> 16 & 0xffff) as i16) as f32 / k); let s = at.s.lock().unwrap(); let n = words(&s.face, s.games.len()).buttons.len(); places(n).iter().position(|b| x >= b.0 as f32 && x < (b.0 + b.2) as f32 && y >= b.1 as f32 && y < (b.1 + b.3) as f32).map_or(-1, |i| i as isize) };
    match m {
        WM_PAINT => { let (f, n) = { let s = at.s.lock().unwrap(); (s.face.clone(), s.games.len()) }; let mut p: PAINTSTRUCT = std::mem::zeroed(); let dc = BeginPaint(h, &mut p); picture(&f, n, k, HOVER.load(Ordering::Relaxed), |d, pw, ph, _| { BitBlt(dc, 0, 0, pw, ph, d, 0, 0, SRCCOPY); }); EndPaint(h, &p); 0 }
        WM_ERASEBKGND => 1,
        WM_TIMER => { if matches!(at.s.lock().unwrap().face, Face::Looking) { LEFT.fetch_xor(true, Ordering::Relaxed); InvalidateRect(h, null(), 0); } 0 }
        WM_MOUSEMOVE => { let n = under(); if HOVER.swap(n, Ordering::Relaxed) != n { InvalidateRect(h, null(), 0); } 0 }
        WM_LBUTTONUP => { let n = under(); if n >= 0 { press(h, n as usize); } 0 }
        WM_KEYDOWN => { if a as u16 == VK_RETURN { let n = { let s = at.s.lock().unwrap(); words(&s.face, 0).buttons.len() }; if n > 0 { press(h, n - 1); } } else if a as u16 == VK_ESCAPE { let same = matches!(at.s.lock().unwrap().face, Face::Same(_)); if same { press(h, 0) } else { show(h, false) } } 0 }
        WM_CHANGED => { let f = at.s.lock().unwrap().face.clone(); tray(h, NIM_MODIFY, &f); if matches!(f, Face::Same(_)) { show(h, true); } InvalidateRect(h, null(), 0); 0 }
        WM_TRAY => { match l as u32 { WM_LBUTTONUP => show(h, true), WM_RBUTTONUP => menu(h), _ => {} } 0 }
        WM_SHOWN => { show(h, true); 0 }
        WM_DPICHANGED => { let r = &*(l as *const RECT); SetWindowPos(h, null_mut(), r.left, r.top, r.right - r.left, r.bottom - r.top, SWP_NOZORDER | SWP_NOACTIVATE); InvalidateRect(h, null(), 0); 0 }
        // (awake again: the old call is dead, a new one at once)
        WM_POWERBROADCAST => { if a as u32 == PBT_APMRESUMEAUTOMATIC { at.hang_up(); } 1 }
        WM_CLOSE => { show(h, false); 0 }
        WM_MAKE_WAY => { DestroyWindow(h); 0 }
        WM_DESTROY => { tray(h, NIM_DELETE, &Face::Away); PostQuitMessage(0); 0 }
        _ if m == TRAY_AGAIN.load(Ordering::Relaxed) => { let f = at.s.lock().unwrap().face.clone(); tray(h, NIM_ADD, &f); 0 }
        _ => DefWindowProcW(h, m, a, l),
    }
}

/** Every face of the window as a picture in [dir], for looking at without a PC. */
unsafe fn shots(dir: &str) {
    IN_SWEDISH.store(true, Ordering::Relaxed);
    for (n, f) in [("letar", Face::Looking), ("siffror", Face::Same("196210".into())), ("vantar", Face::Waits), ("ihop", Face::Linked), ("tv-av", Face::Away)] {
        picture(&f, 42, 2., if n == "siffror" { 1 } else { -1 }, |_, pw, ph, px| {
            let mut b: Vec<u8> = vec![]; let size = 54 + px.len() * 4; b.extend(b"BM"); b.extend((size as u32).to_le_bytes()); b.extend([0; 4]); b.extend(54u32.to_le_bytes()); b.extend(40u32.to_le_bytes()); b.extend(pw.to_le_bytes()); b.extend((-ph).to_le_bytes()); b.extend(1u16.to_le_bytes()); b.extend(32u16.to_le_bytes()); b.extend([0; 24]);
            for p in px { b.extend((p | 0xff00_0000).to_le_bytes()); }
            let _ = std::fs::write(PathBuf::from(dir).join(format!("pc-{n}.bmp")), b);
        });
    }
}

pub fn run() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    unsafe {
        SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2); own_letters();
        if args.first().map_or(false, |a| a == "--shots") { shots(args.get(1).map_or(".", |s| s.as_str())); return; }
        if args.first().map_or(false, |a| a == "--games") { let _ = std::fs::write(args.get(1).map_or("games.json", |s| s.as_str()), json!(games().iter().map(Game::said).collect::<Vec<_>>()).to_string()); return; }
        // it lives in a folder of its own: the file that was downloaded puts itself there, and may be thrown away
        let _ = std::fs::create_dir_all(home()); let mine = home().join("neon-pc.exe"); let here = std::env::current_exe().unwrap_or_default();
        let there = FindWindowW(w(CLASS).as_ptr(), null());
        if !here.to_string_lossy().eq_ignore_ascii_case(&mine.to_string_lossy()) && !args.iter().any(|a| a == "--here") {
            if !there.is_null() { PostMessageW(there, WM_MAKE_WAY, 0, 0); for _ in 0..30 { if FindWindowW(w(CLASS).as_ptr(), null()).is_null() { break; } std::thread::sleep(std::time::Duration::from_millis(100)); } }
            let old = home().join("neon-pc.old"); let _ = std::fs::remove_file(&old); let _ = std::fs::rename(&mine, &old);
            if std::fs::copy(&here, &mine).is_ok() { start_with_windows(true); open(&mine.to_string_lossy(), None); return; }
            let _ = std::fs::rename(&old, &mine);
        }
        let _only = CreateMutexW(null(), 1, w("Local\\NeonTokyoPC").as_ptr());
        if GetLastError() == ERROR_ALREADY_EXISTS { if !there.is_null() { PostMessageW(there, WM_SHOWN, 0, 0); } return; }
        let (me, tv) = kept(); let quiet = args.iter().any(|a| a == "--quiet"); let _ = std::fs::create_dir_all(own_games());
        let at = Arc::new(Shared { s: Mutex::new(State { face: if tv.is_some() { Face::Away } else { Face::Looking }, me, tv, games: vec![], open: false, mouth: None, said: None }), wake: Condvar::new() });
        let _ = AT.set(at.clone());
        let hi = GetModuleHandleW(null()); let c = w(CLASS);
        let mut wc: WNDCLASSEXW = std::mem::zeroed(); wc.cbSize = std::mem::size_of::<WNDCLASSEXW>() as u32; wc.lpfnWndProc = Some(proc); wc.hInstance = hi; wc.lpszClassName = c.as_ptr(); wc.hCursor = LoadCursorW(null_mut(), IDC_ARROW); wc.hIcon = icon(GetSystemMetrics(SM_CXICON)); wc.hIconSm = icon(GetSystemMetrics(SM_CXSMICON));
        RegisterClassExW(&wc); TRAY_AGAIN.store(RegisterWindowMessageW(w("TaskbarCreated").as_ptr()), Ordering::Relaxed);
        let style = WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX; let k = GetDpiForSystem() as f32 / 96.;
        let mut r = RECT { left: 0, top: 0, right: (W as f32 * k) as i32, bottom: (H as f32 * k) as i32 }; AdjustWindowRectExForDpi(&mut r, style, 0, 0, GetDpiForSystem());
        let (ww, wh) = (r.right - r.left, r.bottom - r.top);
        let h = CreateWindowExW(0, c.as_ptr(), w("Neon Tokyo").as_ptr(), style, (GetSystemMetrics(SM_CXSCREEN) - ww) / 2, (GetSystemMetrics(SM_CYSCREEN) - wh) / 2, ww, wh, null_mut(), null_mut(), hi, null());
        if h.is_null() { return; }
        let dark = 1i32; DwmSetWindowAttribute(h, 20, &dark as *const _ as _, 4); let cap = 0x0032180Du32; DwmSetWindowAttribute(h, 35, &cap as *const _ as _, 4);
        WINDOW.store(h as isize, Ordering::Relaxed);
        tray(h, NIM_ADD, &at.s.lock().unwrap().face.clone());
        talk::run(at);
        if !quiet { show(h, true); }
        let mut m: MSG = std::mem::zeroed(); while GetMessageW(&mut m, null_mut(), 0, 0) > 0 { TranslateMessage(&m); DispatchMessageW(&m); }
    }
}
