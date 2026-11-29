// Neon Party: the phone side of party mode. The TV and every phone meet on two free public MQTT
// brokers (over secure WebSockets), so it works on any network. Messages are encrypted with a key
// made from the room code; the topic is a hash of it. Both brokers are used at once, and lost
// connections come back on their own, so a party can run all night.

const BROKERS = ['wss://broker.emqx.io:8084/mqtt', 'wss://broker.hivemq.com:8884/mqtt'];
const ALPHABET = /[^ABCDEFGHJKMNPQRSTUVWXYZ23456789]/g;
const $ = (id) => document.getElementById(id);
const store = {
  get(k, d = null) { try { return localStorage.getItem(k) ?? d; } catch { return d; } },
  set(k, v) { try { localStorage.setItem(k, v); } catch {} },
  del(k) { try { localStorage.removeItem(k); } catch {} },
};
const enc = new TextEncoder();
const dec = new TextDecoder();

// ---------------------------------------------------------------------------------------------
// A tiny MQTT 3.1.1 client over WebSocket: connect, subscribe, publish (QoS 0/1), ping.
// ---------------------------------------------------------------------------------------------
class Mqtt {
  constructor(url, onMessage, onState) {
    this.url = url; this.onMessage = onMessage; this.onState = onState;
    this.subs = []; this.id = 1; this.buf = new Uint8Array(0); this.up = false; this.tries = 0; this.closed = false;
    this.open();
  }
  open() {
    if (this.closed) return;
    clearTimeout(this.retry);
    let ws;
    try { ws = new WebSocket(this.url, ['mqtt']); } catch { return this.later(); }
    ws.binaryType = 'arraybuffer';
    this.ws = ws;
    const timeout = setTimeout(() => { if (!this.up) ws.close(); }, 12000);
    ws.onopen = () => {
      const cid = 'np-' + Math.random().toString(36).slice(2, 12);
      // CONNECT: protocol MQTT level 4, clean session, keep-alive 30 s
      ws.send(packet(0x10, concat(str('MQTT'), Uint8Array.of(4, 0x02, 0, 30), str(cid))));
    };
    ws.onmessage = (e) => { this.buf = concat(this.buf, new Uint8Array(e.data)); this.read(); };
    ws.onclose = () => {
      clearTimeout(timeout); clearInterval(this.ping);
      const was = this.up; this.up = false;
      if (was) this.onState();
      this.later();
    };
    ws.onerror = () => {};
  }
  later() {
    if (this.closed) return;
    const wait = Math.min(15000, 800 * 2 ** this.tries++) + Math.random() * 500;
    this.retry = setTimeout(() => this.open(), wait);
  }
  kick() { if (!this.up && !this.closed) { this.tries = 0; try { this.ws?.close(); } catch {} this.open(); } }
  close() { this.closed = true; clearTimeout(this.retry); clearInterval(this.ping); try { this.ws?.close(); } catch {} }
  read() {
    for (;;) {
      const b = this.buf;
      if (b.length < 2) return;
      let len = 0, mul = 1, i = 1, byte;
      do { if (i >= b.length) return; byte = b[i++]; len += (byte & 127) * mul; mul *= 128; } while (byte & 128);
      if (b.length < i + len) return;
      const type = b[0] >> 4, body = b.subarray(i, i + len);
      this.buf = b.slice(i + len);
      if (type === 2) { // CONNACK
        if (body[1] !== 0) { this.ws.close(); return; }
        this.up = true; this.tries = 0;
        this.ping = setInterval(() => this.raw(Uint8Array.of(0xC0, 0)), 25000);
        for (const t of this.subs) this.sendSub(t);
        this.onState();
      } else if (type === 3) { // PUBLISH
        const qos = (b[0] >> 1) & 3;
        const tl = (body[0] << 8) | body[1];
        const topic = dec.decode(body.subarray(2, 2 + tl));
        let p = 2 + tl;
        if (qos > 0) { const id = body.subarray(p, p + 2); p += 2; if (qos === 1) this.raw(concat(Uint8Array.of(0x40, 2), id)); }
        this.onMessage(topic, body.slice(p), !!(b[0] & 1));
      }
    }
  }
  raw(bytes) { if (this.ws?.readyState === 1) this.ws.send(bytes); }
  subscribe(topic) { this.subs.push(topic); if (this.up) this.sendSub(topic); }
  sendSub(topic) { this.raw(packet(0x82, concat(u16(this.nextId()), str(topic), Uint8Array.of(1)))); }
  publish(topic, payload, qos = 1) {
    if (!this.up) return false;
    const head = qos ? concat(str(topic), u16(this.nextId())) : str(topic);
    this.raw(packet(qos ? 0x32 : 0x30, concat(head, payload)));
    return true;
  }
  nextId() { this.id = (this.id % 65535) + 1; return this.id; }
}
function u16(n) { return Uint8Array.of(n >> 8, n & 255); }
function str(s) { const b = enc.encode(s); return concat(u16(b.length), b); }
function concat(...parts) { const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0)); let o = 0; for (const p of parts) { out.set(p, o); o += p.length; } return out; }
function packet(head, body) {
  const len = []; let n = body.length;
  do { let d = n % 128; n = Math.floor(n / 128); if (n > 0) d |= 128; len.push(d); } while (n > 0);
  return concat(Uint8Array.of(head, ...len), body);
}

// ---------------------------------------------------------------------------------------------
// The room: key and topic from the code, the same as the TV (see YtParty.kt).
// ---------------------------------------------------------------------------------------------
async function sha(s) { return new Uint8Array(await crypto.subtle.digest('SHA-256', enc.encode(s))); }
class Room {
  static async open(code, handlers) {
    const r = new Room();
    r.code = code;
    r.key = await crypto.subtle.importKey('raw', await sha('neon-party|' + code), 'AES-GCM', false, ['encrypt', 'decrypt']);
    r.base = 'neontokyo/party/' + [...await sha('neon-topic|' + code)].map((x) => x.toString(16).padStart(2, '0')).join('').slice(0, 24);
    r.h = handlers;
    r.clients = BROKERS.map((u) => new Mqtt(u, (t, p, retained) => r.arrived(t, p, retained), () => r.h.state(r.online)));
    for (const c of r.clients) for (const t of ['state', 'lib', 'tv', 'out/' + guestId]) c.subscribe(r.base + '/' + t);
    return r;
  }
  get online() { return this.clients.some((c) => c.up); }
  async arrived(topic, payload, retained) {
    const kind = topic.slice(this.base.length + 1);
    if (kind === 'tv') { this.h.tv(payload.length > 0, retained); return; }
    if (!payload.length) { if (kind === 'lib') this.h.lib(null); return; }
    try {
      const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: payload.slice(0, 12) }, this.key, payload.slice(12));
      const msg = JSON.parse(dec.decode(plain));
      if (kind === 'state') this.h.roomState(msg);
      else if (kind === 'lib') this.h.lib(msg);
      else this.h.reply(msg);
    } catch { if (kind === 'state') this.h.wrong(); }
  }
  async send(op, extra = {}) {
    const msg = { op, g: guestId, n: myName, m: Math.random().toString(36).slice(2, 12), ...extra };
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const data = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, this.key, enc.encode(JSON.stringify(msg))));
    const bytes = concat(iv, data);
    // Sent on both brokers: the TV listens on both and drops the copy
    return this.clients.map((c) => c.publish(this.base + '/in', bytes)).some(Boolean);
  }
  kick() { this.clients.forEach((c) => c.kick()); }
  close() { this.clients.forEach((c) => c.close()); }
}

// ---------------------------------------------------------------------------------------------
// The page
// ---------------------------------------------------------------------------------------------
let guestId = store.get('np_g');
if (!guestId) { guestId = 'g' + crypto.getRandomValues(new Uint32Array(2)).join('').slice(0, 14); store.set('np_g', guestId); }
let myName = store.get('np_name', '');
let room = null;
let state = null;
let lib = null;
let tvOnline = null;
const pending = new Map();
const mine = new Set(JSON.parse(store.get('np_mine', '[]')));

const normal = (c) => c.toUpperCase().replace(ALPHABET, '').slice(0, 6);
const pretty = (c) => (c.length > 3 ? c.slice(0, 3) + '-' + c.slice(3) : c);
const thumb = (id) => `https://i.ytimg.com/vi/${id}/mqdefault.jpg`;
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const buzz = (ms = 12) => { try { navigator.vibrate?.(ms); } catch {} };

let toastTimer;
function toast(text) {
  const t = $('toast');
  t.textContent = text;
  t.classList.remove('show'); void t.offsetWidth; t.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.remove('show'), 2400);
}

function showJoin(note = '') {
  $('party').hidden = true; $('join').hidden = false;
  const fromLink = normal(decodeURIComponent(location.hash.slice(1)));
  $('code').value = pretty(fromLink || store.get('np_code', ''));
  $('name').value = myName;
  $('joinNote').textContent = note;
  (($('code').value.length >= 7) ? $('name') : $('code')).focus({ preventScroll: true });
}

$('code').addEventListener('input', (e) => {
  const c = normal(e.target.value);
  e.target.value = pretty(c);
  if (c.length === 6 && !$('name').value) $('name').focus();
});

$('joinForm').addEventListener('submit', (e) => {
  e.preventDefault();
  const code = normal($('code').value);
  const name = $('name').value.trim().slice(0, 24);
  if (code.length !== 6) { $('joinNote').textContent = 'Koden har sex tecken, som KX7-42M'; return; }
  if (!name) { $('name').focus(); return; }
  myName = name; store.set('np_name', name);
  join(code);
});

async function join(code) {
  if (!window.crypto?.subtle) { showJoin('Den här webbläsaren saknar kryptering. Prova Safari eller Chrome.'); return; }
  room?.close();
  state = null; lib = null; tvOnline = null;
  store.set('np_code', code);
  if (location.hash.slice(1) !== code) history.replaceState(null, '', '#' + code);
  $('join').hidden = true; $('party').hidden = false;
  $('roomCode').textContent = pretty(code);
  renderNow(); renderQueue(); renderLib();
  room = await Room.open(code, {
    state: (on) => { $('dot').classList.toggle('on', on && tvOnline !== false); $('offline').hidden = on; if (on) hello(); },
    tv: (on) => { tvOnline = on; $('dot').classList.toggle('on', on && room.online); if (!on) $('npEyebrow').textContent = 'TV:N ÄR INTE ANSLUTEN'; else renderNow(); },
    roomState: (s) => {
      if (s.ended) { store.del('np_code'); room.close(); room = null; showJoin('Partyt är slut. Tack för låtarna!'); return; }
      const before = state?.np?.id;
      state = s;
      renderNow(before !== s.np?.id);
      renderQueue();
    },
    lib: (l) => { lib = l; renderLib(); },
    reply: onReply,
    wrong: () => {},
  });
  // A code nobody uses: no TV answers within a while
  setTimeout(() => { if (room && !state && tvOnline !== true && room.online) $('npArtist').textContent = 'Väntar på TV:n… stämmer koden?'; }, 6000);
}

let helloAt = 0;
function hello() {
  if (Date.now() - helloAt < 2000) return;
  helloAt = Date.now();
  room?.send('hello');
}
// Stays on the guest list while the page is open
setInterval(() => { if (room && document.visibilityState === 'visible') room.send('hello'); }, 60000);
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible' && room) { room.kick(); hello(); } });
window.addEventListener('online', () => room?.kick());
window.addEventListener('pageshow', (e) => { if (e.persisted) room?.kick(); });

$('roomPill').addEventListener('click', () => {
  if (!confirm('Lämna partyt och gå med i ett annat rum?')) return;
  room?.send('bye'); room?.close(); room = null; store.del('np_code'); history.replaceState(null, '', location.pathname);
  showJoin();
});

// ---- Now playing ----
let progressTimer;
function renderNow(changed = false) {
  const g = state?.g || [];
  $('guests').textContent = g.length ? `${g.length} med · ${g.slice(0, 3).join(', ')}${g.length > 3 ? '…' : ''}` : '';
  const np = state?.np;
  const box = $('now');
  box.classList.toggle('empty', !np);
  box.classList.toggle('playing', !!np?.pl);
  if (changed && np) { box.classList.remove('bump'); void box.offsetWidth; box.classList.add('bump'); }
  if (!np) {
    $('npEyebrow').textContent = tvOnline === false ? 'TV:N ÄR INTE ANSLUTEN' : 'SPELAS NU';
    $('npTitle').textContent = 'Inget spelas just nu';
    $('npArtist').textContent = state ? 'Lägg till den första låten!' : 'Ansluter till TV:n…';
    $('npCover').removeAttribute('src');
    $('npBar').style.width = '0';
    return;
  }
  $('npEyebrow').textContent = np.by ? `VALD AV ${np.by.toUpperCase()}` : (np.pl ? 'SPELAS NU' : 'PAUSAD');
  $('npTitle').textContent = np.t;
  $('npArtist').textContent = np.c;
  if ($('npCover').dataset.id !== np.id) { $('npCover').src = thumb(np.id); $('npCover').dataset.id = np.id; }
  clearInterval(progressTimer);
  const tick = () => {
    const pos = np.p + (np.pl ? Date.now() - np.at : 0);
    $('npBar').style.width = np.dur > 0 ? Math.min(100, (pos / np.dur) * 100) + '%' : '0';
  };
  tick();
  if (np.pl) progressTimer = setInterval(tick, 1000);
}

$('skip').addEventListener('click', () => {
  if (!state?.np) return;
  if (!confirm(`Hoppa över ”${state.np.t}”?`)) return;
  room?.send('skip'); buzz(20);
});

// ---- Rows ----
function songRow(s, i, opts = {}) {
  const li = document.createElement('li');
  li.className = 'row' + (opts.mine ? ' mine' : '');
  li.style.setProperty('--i', Math.min(i, 12));
  const sub = [s.c && esc(s.c), s.d && fmt(s.d), s.by && `<span class="by">♪ ${esc(s.by)}</span>`].filter(Boolean).join(' · ');
  li.innerHTML = `<img loading="lazy" alt="" src="${thumb(s.id)}"><div class="txt"><div class="t">${esc(s.t)}</div><div class="s">${sub}</div></div>` +
    (opts.add ? `<button class="add" aria-label="Lägg till">+</button>` : '');
  if (opts.add) {
    const btn = li.querySelector('.add');
    btn.addEventListener('click', (e) => { e.stopPropagation(); addSong(s, false, btn); });
    li.addEventListener('click', () => openSheet(s, btn));
  }
  return li;
}
const fmt = (sec) => `${Math.floor(sec / 60)}:${String(sec % 60).padStart(2, '0')}`;

// ---- Adding ----
let sheetSong = null, sheetBtn = null;
function openSheet(s, btn) {
  sheetSong = s; sheetBtn = btn;
  $('shCover').src = thumb(s.id); $('shTitle').textContent = s.t; $('shArtist').textContent = s.c || '';
  $('sheet').hidden = false;
}
const closeSheet = () => { $('sheet').hidden = true; };
$('shLast').addEventListener('click', () => { addSong(sheetSong, false, sheetBtn); closeSheet(); });
$('shNext').addEventListener('click', () => { addSong(sheetSong, true, sheetBtn); closeSheet(); });
$('shCancel').addEventListener('click', closeSheet);
$('sheet').addEventListener('click', (e) => { if (e.target === $('sheet')) closeSheet(); });

async function addSong(s, next, btn) {
  if (!room) return;
  const ok = await room.send('add', { id: s.id, t: s.t, c: s.c || '', next });
  if (!ok) { toast('Ingen anslutning just nu, försöker igen…'); room.kick(); return; }
  buzz();
  if (btn) { btn.textContent = '✓'; btn.classList.add('done'); }
  mine.add(s.id); store.set('np_mine', JSON.stringify([...mine].slice(-200)));
  toast(next ? `Spelas härnäst: ${s.t}` : `Skickad: ${s.t}`);
}

function onReply(m) {
  if (m.op === 'results') { pending.get(m.r)?.(m.items || []); pending.delete(m.r); }
  else if (m.op === 'added') { toast(m.pos > 0 ? `I kön som nr ${m.pos}: ${m.t}` : `Spelas nu: ${m.t}`); buzz(25); }
  else if (m.op === 'note') { toast(m.text); }
}

function ask(op, extra) {
  return new Promise((resolve) => {
    const r = Math.random().toString(36).slice(2, 10);
    pending.set(r, resolve);
    room?.send(op, { ...extra, r });
    setTimeout(() => { if (pending.has(r)) { pending.delete(r); resolve(null); } }, 15000);
  });
}

// ---- Search ----
const recent = JSON.parse(store.get('np_recent', '[]'));
function renderRecent() {
  $('recent').innerHTML = '';
  for (const q of recent.slice(0, 8)) {
    const b = document.createElement('button');
    b.textContent = q;
    b.onclick = () => { $('q').value = q; search(q); };
    $('recent').append(b);
  }
}
renderRecent();
let searchSeq = 0;
async function search(q) {
  q = q.trim();
  if (!q || !room) return;
  recent.splice(0, recent.length, q, ...recent.filter((x) => x !== q).slice(0, 7));
  store.set('np_recent', JSON.stringify(recent)); renderRecent();
  const seq = ++searchSeq;
  $('results').innerHTML = '<li class="emptyNote">Söker…</li>';
  $('q').blur();
  const items = await ask('search', { q });
  if (seq !== searchSeq) return;
  $('results').innerHTML = '';
  if (!items) { $('results').innerHTML = '<li class="emptyNote">TV:n svarade inte. Är den på?</li>'; return; }
  if (!items.length) { $('results').innerHTML = '<li class="emptyNote">Inga träffar</li>'; return; }
  items.forEach((s, i) => $('results').append(songRow(s, i, { add: true })));
}
$('searchForm').addEventListener('submit', (e) => { e.preventDefault(); search($('q').value); });

// ---- Queue ----
let lastCount = 0;
function renderQueue() {
  const q = state?.q || [];
  const own = q.filter((s) => s.m).length;
  $('qCount').textContent = own || '';
  const tb = $('tabBadge');
  tb.hidden = !own; tb.textContent = own;
  if (own > lastCount) { tb.classList.remove('pop'); void tb.offsetWidth; tb.classList.add('pop'); }
  lastCount = own;
  const ul = $('queue');
  ul.innerHTML = '';
  if (!q.length) { ul.innerHTML = '<li class="emptyNote">Kön är tom. Sök och lägg till något!</li>'; return; }
  let divided = false;
  q.forEach((s, i) => {
    if (!s.m && !divided && own > 0) { divided = true; const d = document.createElement('li'); d.className = 'divider'; d.textContent = 'Sen väljer YouTube'; ul.append(d); }
    ul.append(songRow(s, i, { mine: mine.has(s.id) && s.m }));
  });
}

// ---- The host's library ----
function renderLib(sub) {
  const grid = $('lists'), list = $('libList');
  grid.innerHTML = ''; list.innerHTML = '';
  $('libBack').hidden = !sub;
  if (sub) {
    $('libTitle').textContent = sub.title;
    if (!sub.items) { list.innerHTML = '<li class="emptyNote">Hämtar…</li>'; return; }
    if (!sub.items.length) { list.innerHTML = '<li class="emptyNote">Tom spellista</li>'; return; }
    sub.items.forEach((s, i) => list.append(songRow(s, i, { add: true })));
    return;
  }
  $('libTitle').textContent = 'Från TV:n';
  if (!lib) { list.innerHTML = '<li class="emptyNote">TV:ns gillade låtar och spellistor visas här när värden är inloggad.</li>'; return; }
  const tiles = [];
  if (lib.liked?.length) tiles.push({ liked: true, t: 'Gillade låtar', s: `${lib.liked.length} låtar`, th: thumb(lib.liked[0].id) });
  for (const p of lib.lists || []) tiles.push(p);
  tiles.forEach((p, i) => {
    const b = document.createElement('button');
    b.className = 'tile' + (p.liked ? ' liked' : '');
    b.style.setProperty('--i', i);
    b.innerHTML = `<img loading="lazy" alt="" src="${esc(p.th || '')}"><b>${esc(p.t)}</b><span>${esc(p.s || '')}</span>`;
    b.onclick = async () => {
      if (p.liked) { renderLib({ title: p.t, items: lib.liked }); return; }
      renderLib({ title: p.t });
      const items = await ask('list', { id: p.id });
      if ($('libTitle').textContent === p.t) renderLib({ title: p.t, items: items || [] });
    };
    grid.append(b);
  });
}
$('libBack').addEventListener('click', () => renderLib());

// ---- Links ----
async function sendLink(url) {
  url = (url || '').trim();
  const m = url.match(/https?:\/\/\S+/);
  if (!m) { toast('Ingen länk hittades'); return; }
  if (!/spotify|youtu/.test(m[0])) { toast('Bara Spotify- och YouTube-länkar'); return; }
  const ok = await room?.send('link', { url: m[0] });
  if (!ok) { toast('Ingen anslutning just nu'); return; }
  buzz(); toast('Skickad till TV:n…');
  $('link').value = '';
}
$('paste').addEventListener('click', async () => {
  try { const t = await navigator.clipboard.readText(); if (t) { sendLink(t); return; } } catch {}
  $('link').focus();
  toast('Klistra in länken i rutan');
});
$('linkForm').addEventListener('submit', (e) => { e.preventDefault(); sendLink($('link').value); });

// ---- Tabs ----
function tab(name) {
  document.querySelectorAll('.tabs button').forEach((b) => b.classList.toggle('active', b.dataset.pane === name));
  document.querySelectorAll('.pane').forEach((p) => p.classList.toggle('active', p.id === 'pane-' + name));
}
document.querySelectorAll('.tabs button').forEach((b) => b.addEventListener('click', () => { tab(b.dataset.pane); buzz(6); }));

// Covers that do not load leave the panel colour, not a broken-image icon
document.addEventListener('error', (e) => { if (e.target.tagName === 'IMG') e.target.style.visibility = 'hidden'; }, true);

// ---- Start ----
// Shared from another app (Android, once saved to the home screen): ?text=…&url=…
const params = new URLSearchParams(location.search);
const shared = params.get('url') || params.get('text') || params.get('title');
const code = normal(decodeURIComponent(location.hash.slice(1))) || store.get('np_code', '');
if (location.hash === '#demo') {
  demo();
} else if (code.length === 6 && myName) {
  join(code).then(() => {
    if (shared) { tab('link'); const go = () => (room?.online ? sendLink(shared) : setTimeout(go, 500)); setTimeout(go, 800); history.replaceState(null, '', location.pathname + '#' + code); }
  });
} else {
  showJoin();
}

// A look at the page without a TV, for screenshots: party/#demo
function demo() {
  $('join').hidden = true; $('party').hidden = false;
  $('roomCode').textContent = 'KX7-42M'; $('dot').classList.add('on'); $('offline').hidden = true;
  const now = Date.now();
  state = { host: 'Adrian', g: ['Adrian', 'Sara', 'Erik', 'Moa'],
    np: { id: '9Gj47G2e1Jc', t: 'Plastic Love', c: 'Mariya Takeuchi', by: 'Sara', p: 92000, dur: 474000, pl: true, at: now },
    q: [{ id: 'Q6ttKWKQx5o', t: 'Mayonaka no Door', c: 'Miki Matsubara', by: 'Erik', m: 1 }, { id: 'eDdUMyG7tM0', t: 'Sparkle', c: 'Tatsuro Yamashita', by: 'Moa', m: 1 },
      { id: 'JXu3Z4u0VPs', t: 'Stay With Me', c: 'Miki Matsubara' }, { id: 'GHdj-vZQXl0', t: 'Fly-Day Chinatown', c: 'Yasuha' }] };
  mine.add('eDdUMyG7tM0');
  renderNow(true); renderQueue();
  $('q').value = 'city pop';
  [{ id: 'Q6ttKWKQx5o', t: 'Mayonaka no Door / Stay With Me', c: 'Miki Matsubara', d: 334 }, { id: 'eDdUMyG7tM0', t: 'Sparkle', c: 'Tatsuro Yamashita', d: 432 },
    { id: 'GHdj-vZQXl0', t: 'Fly-Day Chinatown', c: 'Yasuha', d: 240 }, { id: 'JXu3Z4u0VPs', t: 'Midnight Pretenders', c: 'Tomoko Aran', d: 316 }]
    .forEach((s, i) => $('results').append(songRow(s, i, { add: true })));
  lib = { liked: state.q, lists: [{ id: 'a', t: 'Fredagsmys', s: '48 låtar', th: thumb('eDdUMyG7tM0') }, { id: 'b', t: 'Synthwave natt', s: '112 låtar', th: thumb('GHdj-vZQXl0') }, { id: 'c', t: 'Gym', s: '35 låtar', th: thumb('JXu3Z4u0VPs') }] };
  renderLib();
}
if ('serviceWorker' in navigator && location.hash !== '#demo') navigator.serviceWorker.register('../sw.js').catch(() => {});
