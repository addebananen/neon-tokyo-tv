//! The games on this PC: what Steam, Epic and GOG have installed, and the ones the owner put in the
//! folder of their own (any shortcut: an Xbox game, an emulator, an old favourite). Only what
//! stands in this list can ever be started from the TV, and only by its id here.
use serde_json::{json, Value};
use std::path::{Path, PathBuf};

#[derive(Clone, Debug, PartialEq)]
pub struct Game { pub id: String, pub title: String, pub store: &'static str, pub start: Start }

#[derive(Clone, Debug, PartialEq)]
pub enum Start { /** An address Windows gives to the store. */ Link(String), /** A file, started in its own folder. */ File(PathBuf, PathBuf) }

impl Game { pub fn said(&self) -> Value { json!({"id": self.id, "title": self.title, "store": self.store}) } }

/// The quoted words of one of Steam's text files, in order, with its braces.
fn words(text: &str) -> Vec<String> {
    let mut out = vec![]; let mut c = text.chars();
    while let Some(x) = c.next() {
        match x {
            '"' => { let mut w = String::new(); while let Some(y) = c.next() { match y { '\\' => if let Some(z) = c.next() { w.push(z) }, '"' => break, _ => w.push(y) } } out.push(w); }
            '{' | '}' => out.push(x.to_string()),
            _ => {}
        }
    }
    out
}
fn value(w: &[String], key: &str) -> Option<String> { w.windows(2).find(|p| p[0].eq_ignore_ascii_case(key)).map(|p| p[1].clone()) }

/// Steam's folders of games: its own, and the ones on other drives.
pub fn steam_folders(root: &Path) -> Vec<PathBuf> {
    let mut out = vec![root.to_path_buf()];
    if let Ok(t) = std::fs::read_to_string(root.join("steamapps").join("libraryfolders.vdf")) {
        for p in words(&t).windows(2).filter(|p| p[0].eq_ignore_ascii_case("path")) { let f = PathBuf::from(&p[1]); if !out.iter().any(|x| same(x, &f)) { out.push(f); } }
    }
    out
}
fn same(a: &Path, b: &Path) -> bool { let n = |p: &Path| p.to_string_lossy().replace('/', "\\").trim_end_matches('\\').to_lowercase(); n(a) == n(b) }

/// What Steam keeps beside the games: its own parts are not games.
fn part_of_steam(id: &str, name: &str) -> bool {
    let n = name.to_lowercase();
    ["228980", "250820", "1070560", "1391110", "1628350"].contains(&id) || n.starts_with("steamworks common") || n.starts_with("proton ") || n.starts_with("steam linux runtime") || n.ends_with(" dedicated server") || n.ends_with(" sdk")
}

pub fn steam(root: &Path) -> Vec<Game> {
    let mut out: Vec<Game> = vec![];
    for f in steam_folders(root) {
        let Ok(d) = std::fs::read_dir(f.join("steamapps")) else { continue };
        for e in d.flatten() {
            let n = e.file_name().to_string_lossy().to_lowercase();
            if !n.starts_with("appmanifest_") || !n.ends_with(".acf") { continue; }
            let Ok(t) = std::fs::read_to_string(e.path()) else { continue };
            let w = words(&t);
            let (Some(id), Some(name)) = (value(&w, "appid"), value(&w, "name")) else { continue };
            // (4: it is all there)
            let whole = value(&w, "StateFlags").and_then(|s| s.parse::<u32>().ok()).map_or(true, |s| s & 4 != 0);
            if !whole || id.is_empty() || !id.bytes().all(|b| b.is_ascii_digit()) || part_of_steam(&id, &name) { continue; }
            let id2 = format!("steam:{id}");
            if out.iter().all(|g| g.id != id2) { out.push(Game { id: id2, title: clean(&name), store: "Steam", start: Start::Link(format!("steam://rungameid/{id}")) }); }
        }
    }
    out
}

/// Epic's games: one small file each, in [folder].
pub fn epic(folder: &Path) -> Vec<Game> {
    let Ok(d) = std::fs::read_dir(folder) else { return vec![] };
    d.flatten().filter(|e| e.path().extension().map_or(false, |x| x.eq_ignore_ascii_case("item"))).filter_map(|e| {
        let v: Value = serde_json::from_str(&std::fs::read_to_string(e.path()).ok()?).ok()?;
        let s = |k: &str| v[k].as_str().unwrap_or("").to_string();
        // (an extra to a game has the game's own file as its main one; half a game is none)
        if v["bIsIncompleteInstall"] == true || v["bIsApplication"] == false || (!s("MainGameAppName").is_empty() && s("MainGameAppName") != s("AppName")) { return None; }
        let (ns, item, app, name) = (s("CatalogNamespace"), s("CatalogItemId"), s("AppName"), s("DisplayName"));
        let safe = |x: &str| !x.is_empty() && x.bytes().all(|b| b.is_ascii_alphanumeric() || b"-_.".contains(&b));
        if !safe(&app) || name.is_empty() { return None; }
        let at = if safe(&ns) && safe(&item) { format!("{ns}%3A{item}%3A{app}") } else { app.clone() };
        Some(Game { id: format!("epic:{app}"), title: clean(&name), store: "Epic", start: Start::Link(format!("com.epicgames.launcher://apps/{at}?action=launch&silent=true")) })
    }).collect()
}

/// Whatever the owner put in the folder of their own.
pub fn own(folder: &Path) -> Vec<Game> {
    let Ok(d) = std::fs::read_dir(folder) else { return vec![] };
    d.flatten().filter_map(|e| {
        let p = e.path(); let x = p.extension()?.to_string_lossy().to_lowercase();
        if !["lnk", "url", "exe"].contains(&x.as_str()) { return None; }
        let name = p.file_stem()?.to_string_lossy().to_string(); let name = name.strip_suffix(" - Shortcut").or(name.strip_suffix(" - genväg")).unwrap_or(&name).to_string();
        Some(Game { id: format!("own:{}", p.file_name()?.to_string_lossy()), title: clean(&name), store: "PC", start: Start::File(p.clone(), folder.to_path_buf()) })
    }).collect()
}

/// A title as one says it: without the signs the stores hang on it.
fn clean(t: &str) -> String { t.replace(['™', '®', '©'], "").split_whitespace().collect::<Vec<_>>().join(" ") }

/// The same game from two stores is one; by name.
pub fn together(all: Vec<Game>) -> Vec<Game> {
    let mut out: Vec<Game> = vec![];
    for g in all { if !out.iter().any(|x| x.id == g.id || x.title.eq_ignore_ascii_case(&g.title)) { out.push(g); } }
    out.sort_by_key(|g| g.title.to_lowercase());
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    fn dir(n: &str) -> PathBuf { let d = std::env::temp_dir().join(format!("neon-pc-{n}-{}", std::process::id())); let _ = std::fs::create_dir_all(d.join("steamapps")); d }
    // (Steam doubles each backslash in its files)
    fn said(p: &Path) -> String { p.display().to_string().replace('\\', "\\\\") }
    #[test] fn steam_is_read_and_its_own_parts_left_out() {
        let d = dir("steam"); let e = dir("steam2"); let a = |p: &Path, id: &str, n: &str, s: u32| std::fs::write(p.join(format!("steamapps/appmanifest_{id}.acf")), format!("\"AppState\"\n{{\n\t\"appid\"\t\t\"{id}\"\n\t\"name\"\t\t\"{n}\"\n\t\"StateFlags\"\t\t\"{s}\"\n}}")).unwrap();
        std::fs::write(d.join("steamapps/libraryfolders.vdf"), format!("\"libraryfolders\"\n{{\n \"0\" {{ \"path\" \"{}\" }}\n \"1\" {{ \"path\" \"{}\" }} }}", said(&d), said(&e))).unwrap();
        a(&d, "1245620", "ELDEN RING™", 4); a(&d, "228980", "Steamworks Common Redistributables", 4); a(&d, "10", "Half There", 1026); a(&e, "292030", "The Witcher® 3: Wild Hunt", 6);
        let g = together(steam(&d)); assert_eq!(g.iter().map(|x| x.title.as_str()).collect::<Vec<_>>(), ["ELDEN RING", "The Witcher 3: Wild Hunt"]);
        assert_eq!(g[0].start, Start::Link("steam://rungameid/1245620".into()));
    }
    #[test] fn epic_is_read_and_an_odd_name_never_becomes_an_address() {
        let d = dir("epic"); let w = |n: &str, v: Value| std::fs::write(d.join(n), v.to_string()).unwrap();
        w("a.item", json!({"DisplayName": "Hades", "AppName": "Min", "CatalogNamespace": "min", "CatalogItemId": "abc"})); w("b.item", json!({"DisplayName": "Bad", "AppName": "x&y=\"", "CatalogNamespace": "n", "CatalogItemId": "i"})); w("c.item", json!({"DisplayName": "Extra", "AppName": "E", "MainGameAppName": "Min"}));
        let g = epic(&d); assert_eq!(g.len(), 1); assert_eq!(g[0].start, Start::Link("com.epicgames.launcher://apps/min%3Aabc%3AMin?action=launch&silent=true".into()));
    }
    #[test] fn a_shortcut_is_a_game() { let d = dir("own"); std::fs::write(d.join("Forza Horizon 5 - Shortcut.lnk"), "").unwrap(); std::fs::write(d.join("notes.txt"), "").unwrap(); let g = own(&d); assert_eq!((g.len(), g[0].title.as_str()), (1, "Forza Horizon 5")); }
}
