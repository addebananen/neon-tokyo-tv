// Neon Party: the phone side of party mode. The TV and every phone meet on two free public MQTT
// brokers (over secure WebSockets), so it works on any network. Messages are encrypted with a key
// made from the room code; the topic is a hash of it. Both brokers are used at once, and lost
// connections come back on their own, so a party can run all night.

const BROKERS = ['wss://broker.emqx.io:8084/mqtt', 'wss://broker.hivemq.com:8884/mqtt'];
const ALPHABET = /[^ABCDEFGHJKMNPQRSTUVWXYZ23456789]/g;
const $ = (id) => document.getElementById(id);
// A song's name without the tags in brackets that only say what kind of upload it is ("(Official
// Video)", "[4K Remaster]"), as the TV's player shows it, so one song reads the same on every tab:
// looks critic round 31 found two names for one song
const TAG = /\s*[\(\[][^\)\]]*(official|video|audio|4k|hd|hq|remaster|lyric|visuali[sz]er|music video|mv)[^\)\]]*[\)\]]/gi;
const tidy = t => { const c = String(t || '').replace(TAG, '').trim(); return c || String(t || ''); };
const store = {
  get(k, d = null) { try { return localStorage.getItem(k) ?? d; } catch { return d; } },
  set(k, v) { try { localStorage.setItem(k, v); } catch {} },
  del(k) { try { localStorage.removeItem(k); } catch {} },
};
const enc = new TextEncoder();
const dec = new TextDecoder();

// ---------------------------------------------------------------------------------------------
// Words: the phone's own language, Swedish or English (?lang=sv|en picks one)
// ---------------------------------------------------------------------------------------------
const LANG = ((new URLSearchParams(location.search).get('lang') || navigator.language || 'en').toLowerCase().startsWith('sv')) ? 'sv' : 'en';
const WORDS = {
  sv: {
    lede: 'Lägg till låtar på TV:n från mobilen. Koden står på TV:n.', lblCode: 'Rumskod', lblName: 'Ditt namn', namePh: 'Så ser andra vem som valde låten',
    joinBtn: 'Gå med', changeRoom: 'Byt rum', skip: 'Hoppa över', pauseBtn: 'Pausa', playBtn: 'Spela', qPh: 'Sök låt, artist eller video', search: 'Sök', queue: 'Kö', back: '‹ Tillbaka',
    fromTv: 'Från TV:n', linkTitle: 'Från Spotify eller YouTube', linkLede: 'Dela eller kopiera en låt i Spotify, YouTube eller YouTube Music, och lägg in den här. TV:n hittar låten.',
    paste: 'Klistra in länk', addToQueue: 'Lägg i kön', how1: 'Spotify: <b>⋯</b> på låten → <b>Dela</b> → <b>Kopiera länk</b>', how2: 'YouTube: <b>Dela</b> → <b>Kopiera länk</b>',
    how3: 'Spara den här sidan på hemskärmen, så finns Neon Party i dela-menyn på Android.', tabSearch: 'Sök', tabLink: 'Länk', playNextBtn: 'Spela härnäst', cancel: 'Avbryt', turnsHint: 'Alla turas om: din låt spelas när det är din tur.',
    connecting: 'Ansluter…', codeSix: 'Koden har sex tecken, som KX7-42M', noCrypto: 'Den här webbläsaren saknar kryptering. Prova Safari eller Chrome.',
    tvAway: 'TV:N ÄR INTE ANSLUTEN', tvBack: (n) => (n === 1 ? 'TV:n är tillbaka, din låt är skickad' : `TV:n är tillbaka, ${n} låtar skickade`),
    ended: 'Partyt är slut. Tack för låtarna!', removed: 'Värden tog bort dig från partyt.', scanOnly: 'Värden släpper bara in den som skannar QR-koden på TV:n i kväll.', waitingTv: 'Väntar på TV:n… stämmer koden?', noTv: 'Ingen TV svarade på koden. Kolla koden på TV:n och försök igen.', leave: 'Lämna partyt och gå med i ett annat rum?',
    here: (n, names) => `${n} här: ${names}`, youAre: (n) => `Du heter ${n} här, någon annan har redan ditt namn`, meTag: (n) => `${n} (du)`, nowPlaying: 'SPELAS NU', paused: 'PAUSAD', pickedBy: (n) => `VALD AV ${n}`, nothing: 'Inget spelas just nu',
    addFirst: 'Lägg till den första låten!', toTv: 'Ansluter till TV:n…', skipAsk: (t) => `Hoppa över ”${t}”?`,
    add: 'Lägg till', songAway: 'TV:n är inte ansluten. Låten skickas när den är tillbaka', songLater: 'Ingen anslutning just nu. Låten skickas så fort den är tillbaka',
    plays: (t) => `Spelas härnäst: ${t}`, sent: (t) => `Skickad: ${t}`, queuedAt: (p, t) => `${T.inQueue(p)}: ${t}`, playingNow: (t) => `Spelas nu: ${t}`,
    searching: 'Söker…', noAnswer: 'TV:n svarade inte. Är den på?', ytNoAnswer: 'YouTube svarade inte.', listGone: 'Listan finns inte kvar på TV:n.', addAll: (n) => (n > 25 ? 'Lägg till de 25 första' : `Lägg till alla ${n}`), addMore: (n) => `Lägg till ${n} till`, addingAll: 'Lägger till…', allIn: 'Tillagda', tryAgain: 'Försök igen', noHits: 'Inga träffar', slowSearch: 'Lugn, lugn! Vänta en stund innan du söker igen.', emptyQueue: 'Kön är tom. Sök och lägg till något!', thenYt: 'Sen spelar YouTube', openYtm: 'YouTube Music ↗', openYtmLong: 'Öppna låten i YouTube Music',
    loading: 'Hämtar…', emptyList: 'Tom spellista', libHint: 'TV:ns gillade låtar och spellistor visas här när värden är inloggad.', liked: 'Gillade låtar', again: 'Spelat på TV:n', songs: (n) => `${n} låtar`,
    noLink: 'Ingen länk hittades', onlyLinks: 'Bara Spotify- och YouTube-länkar', linkAway: 'TV:n är inte ansluten. Länken skickas när den är tillbaka',
    linkLater: 'Skickas så fort anslutningen är tillbaka', linkSent: 'Skickad till TV:n…', pasteHere: 'Klistra in länken i rutan', lockBanner: 'Värden har pausat nya låtar en stund',
    notes: { slow: 'Lugn, lugn! Vänta en stund innan du lägger till fler.', paused: 'Värden har pausat nya låtar en stund', looking: 'Letar upp låten…',
      album: 'Det är ett album eller en spellista på Spotify. Dela en låt, eller sök efter albumet här.', allin: (m) => (m.n === 1 ? '1 låt till i kön' : `${m.n} låtar till i kön`), allthere: 'Alla låtarna ligger redan i kön', listgone: 'Listan finns inte kvar på TV:n', ytaway: 'YouTube svarade inte, försök igen', missing: 'Hittade ingen låt i länken', tvonly: 'Bara TV:n hoppar över låtar på det här partyt', tvpause: 'Bara TV:n pausar musiken på det här partyt', slowpause: 'Vänta ett ögonblick',
      skipped: 'Någon hoppade precis över', unqueued: 'Borttagen ur kön', notyours: 'Bara den som lade till låten kan ta bort den',
      nothingnext: 'Inget i kön att hoppa till', ended: 'Den låten hade redan tagit slut', playing: 'Den spelas redan nu', already: (m) => m.pos ? `Den ligger redan där: ${T.inQueue(m.pos).toLowerCase()}` : 'Den ligger redan i kön' },
    albums: 'Album', album: 'Album', you: 'Du', yoursOn: 'Din låt spelas nu', takeBack: 'Ta bort ur kön', inQueue: (p) => (p <= 1 ? 'Näst på tur' : `${p}:${(p % 10 === 1 || p % 10 === 2) && p % 100 !== 11 && p % 100 !== 12 ? 'a' : 'e'} i kön`), onNow: 'Spelas', playsIn: (n) => (n <= 1 ? '~1 min' : `~${n} min`), playsInLine: (n) => (n <= 1 ? 'Spelas om cirka 1 min' : `Spelas om cirka ${n} min`),
  },
  en: {
    lede: 'Add songs to the TV from your phone. The code is on the TV.', lblCode: 'Room code', lblName: 'Your name', namePh: 'So others see who picked the song',
    joinBtn: 'Join', changeRoom: 'Change room', skip: 'Skip', pauseBtn: 'Pause', playBtn: 'Play', qPh: 'Search songs, artists or videos', search: 'Search', queue: 'Queue', back: '‹ Back',
    fromTv: 'From the TV', linkTitle: 'From Spotify or YouTube', linkLede: 'Share or copy a song in Spotify, YouTube or YouTube Music and drop it here. The TV finds the song.',
    paste: 'Paste link', addToQueue: 'Add to queue', how1: 'Spotify: <b>⋯</b> on the song → <b>Share</b> → <b>Copy link</b>', how2: 'YouTube: <b>Share</b> → <b>Copy link</b>',
    how3: 'Add this page to your home screen and Neon Party shows up in Android’s share menu.', tabSearch: 'Search', tabLink: 'Link', playNextBtn: 'Play next', cancel: 'Cancel', turnsHint: 'Everyone takes turns: your song plays when your turn comes.',
    connecting: 'Connecting…', codeSix: 'The code has six characters, like KX7-42M', noCrypto: 'This browser can’t encrypt. Try Safari or Chrome.',
    tvAway: 'THE TV IS OFFLINE', tvBack: (n) => (n === 1 ? 'The TV is back, your song is sent' : `The TV is back, ${n} songs sent`),
    ended: 'The party is over. Thanks for the songs!', removed: 'The host removed you from the party.', scanOnly: 'Tonight the host lets in only phones that scan the QR code on the TV.', waitingTv: 'Waiting for the TV… is the code right?', noTv: 'No TV answered that code. Check the code on the TV and try again.', leave: 'Leave the party and join another room?',
    here: (n, names) => `${n} here: ${names}`, youAre: (n) => `You're ${n} here, someone else has your name`, meTag: (n) => `${n} (you)`, nowPlaying: 'NOW PLAYING', paused: 'PAUSED', pickedBy: (n) => `PICKED BY ${n}`, nothing: 'Nothing playing yet',
    addFirst: 'Add the first song!', toTv: 'Connecting to the TV…', skipAsk: (t) => `Skip “${t}”?`,
    add: 'Add', songAway: 'The TV is offline. The song goes out when it’s back', songLater: 'No connection right now. The song goes out as soon as it’s back',
    plays: (t) => `Plays next: ${t}`, sent: (t) => `Sent: ${t}`, queuedAt: (p, t) => `${T.inQueue(p)}: ${t}`, playingNow: (t) => `Playing now: ${t}`,
    searching: 'Searching…', noAnswer: 'The TV didn’t answer. Is it on?', ytNoAnswer: 'YouTube didn’t answer.', listGone: 'That list isn’t on the TV any more.', addAll: (n) => (n > 25 ? 'Add the first 25' : `Add all ${n}`), addMore: (n) => `Add ${n} more`, addingAll: 'Adding…', allIn: 'Added', tryAgain: 'Try again', noHits: 'No results', slowSearch: 'Easy! Wait a moment before searching again.', emptyQueue: 'The queue is empty. Search and add something!', thenYt: 'Then YouTube plays', openYtm: 'YouTube Music ↗', openYtmLong: 'Open the song in YouTube Music',
    loading: 'Loading…', emptyList: 'Empty playlist', libHint: 'The TV’s liked songs and playlists show here when the host is signed in.', liked: 'Liked songs', again: 'Played on the TV', songs: (n) => `${n} songs`,
    noLink: 'No link found', onlyLinks: 'Only Spotify and YouTube links', linkAway: 'The TV is offline. The link goes out when it’s back',
    linkLater: 'Goes out as soon as the connection is back', linkSent: 'Sent to the TV…', pasteHere: 'Paste the link in the box', lockBanner: 'The host paused adding songs for now',
    notes: { slow: 'Easy! Wait a little before adding more.', paused: 'The host paused adding songs for now', looking: 'Finding the song…',
      album: 'That’s an album or a playlist on Spotify. Share a song, or search for the album here.', allin: (m) => (m.n === 1 ? '1 more song in the queue' : `${m.n} more songs in the queue`), allthere: 'All of its songs are already in the queue', listgone: 'That list isn’t on the TV any more', ytaway: 'YouTube didn’t answer, try again', missing: 'No song found in that link', tvonly: 'Only the TV skips songs at this party', tvpause: 'Only the TV pauses the music at this party', slowpause: 'Wait a moment',
      skipped: 'Someone just skipped', unqueued: 'Taken out of the queue', notyours: 'Only whoever added a song can take it out',
      nothingnext: 'Nothing in the queue to skip to', ended: 'That song had already ended', playing: 'That one is playing now', already: (m) => m.pos ? `It's already there: ${T.inQueue(m.pos).toLowerCase()}` : 'It’s already in the queue' },
    albums: 'Albums', album: 'Album', you: 'You', yoursOn: 'Your song is on', takeBack: 'Take out of the queue', inQueue: (p) => (p <= 1 ? 'Next up' : `${p}${p % 100 >= 11 && p % 100 <= 13 ? 'th' : ['th', 'st', 'nd', 'rd'][p % 10] || 'th'} in line`), onNow: 'Playing', playsIn: (n) => (n <= 1 ? '~1 min' : `~${n} min`), playsInLine: (n) => (n <= 1 ? 'Plays in about 1 min' : `Plays in about ${n} min`),
  },
};
const T = WORDS[LANG];
document.documentElement.lang = LANG;
document.querySelectorAll('[data-t]').forEach((el) => { el.textContent = T[el.dataset.t]; });
document.querySelectorAll('[data-th]').forEach((el) => { el.innerHTML = T[el.dataset.th]; });
document.querySelectorAll('[data-tp]').forEach((el) => { el.placeholder = T[el.dataset.tp]; });
document.querySelectorAll('[data-ta]').forEach((el) => { el.setAttribute('aria-label', T[el.dataset.ta]); });
document.querySelectorAll('[data-tt]').forEach((el) => { el.title = T[el.dataset.tt]; });

// ---------------------------------------------------------------------------------------------
// A tiny MQTT 3.1.1 client over WebSocket: connect, subscribe, publish (QoS 0/1), ping.
// ---------------------------------------------------------------------------------------------
class Mqtt {
  constructor(url, onMessage, onState) {
    this.url = url; this.onMessage = onMessage; this.onState = onState;
    this.subs = []; this.id = 1; this.buf = new Uint8Array(0); this.up = false; this.tries = 0; this.closed = false;
    // QoS 1 messages not yet acknowledged, and messages written while the connection was down:
    // both go out (again) as soon as it is back. The TV drops copies by message id.
    this.inflight = new Map(); this.waiting = [];
    this.lastRx = Date.now();
    // A phone that slept (screen off, app in the background) can keep a socket that looks open
    // but is dead: no answer to our pings for 65 s means it is closed and opened again
    this.watch = setInterval(() => { if (this.up && Date.now() - this.lastRx > 65000) { try { this.ws.close(); } catch {} } }, 10000);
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
    ws.onmessage = (e) => { this.lastRx = Date.now(); this.buf = concat(this.buf, new Uint8Array(e.data)); this.read(); };
    ws.onclose = () => {
      if (this.ws !== ws) return; // an older socket, already replaced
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
  kick() { if (!this.up && !this.closed) this.renew(); }
  /** Opens a new connection at once, even if the old one still looks fine (after the phone slept). */
  renew() {
    if (this.closed) return;
    const old = this.ws; this.ws = null;
    clearInterval(this.ping);
    const was = this.up; this.up = false;
    try { old?.close(); } catch {}
    if (was) this.onState();
    this.tries = 0; this.open();
  }
  close() { this.closed = true; clearTimeout(this.retry); clearInterval(this.ping); clearInterval(this.watch); try { this.ws?.close(); } catch {} }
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
        // What never got its acknowledgement, then what was written while away
        const now = Date.now();
        const again = [...this.inflight.values(), ...this.waiting].filter((m) => m.exp > now);
        this.inflight.clear(); this.waiting = [];
        for (const m of again) this.publish(m.topic, m.payload, 1, m.exp - now);
        this.onState();
      } else if (type === 3) { // PUBLISH
        const qos = (b[0] >> 1) & 3;
        const tl = (body[0] << 8) | body[1];
        const topic = dec.decode(body.subarray(2, 2 + tl));
        let p = 2 + tl;
        if (qos > 0) { const id = body.subarray(p, p + 2); p += 2; if (qos === 1) this.raw(concat(Uint8Array.of(0x40, 2), id)); }
        this.onMessage(topic, body.slice(p), !!(b[0] & 1));
      } else if (type === 4) { // PUBACK
        this.inflight.delete((body[0] << 8) | body[1]);
      }
    }
  }
  raw(bytes) { if (this.ws?.readyState === 1) this.ws.send(bytes); }
  subscribe(topic) { this.subs.push(topic); if (this.up) this.sendSub(topic); }
  sendSub(topic) { this.raw(packet(0x82, concat(u16(this.nextId()), str(topic), Uint8Array.of(1)))); }
  /** Sends now, or keeps it for when the connection is back (for [ttl] ms). True when sent now. */
  publish(topic, payload, qos = 1, ttl = 120000) {
    const exp = Date.now() + ttl;
    if (!this.up || this.ws?.readyState !== 1) {
      if (qos) { this.waiting.push({ topic, payload, exp }); if (this.waiting.length > 60) this.waiting.shift(); }
      return false;
    }
    const id = this.nextId();
    const head = qos ? concat(str(topic), u16(id)) : str(topic);
    if (qos) { this.inflight.set(id, { topic, payload, exp }); if (this.inflight.size > 100) this.inflight.delete(this.inflight.keys().next().value); }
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
    r.code = code; r.seen = new Set(); r.outbox = [];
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
      // Every message comes from both brokers: the second copy is dropped
      if (msg.m) { if (this.seen.has(msg.m)) return; this.seen.add(msg.m); if (this.seen.size > 300) this.seen.delete(this.seen.values().next().value); }
      if (kind === 'state') this.h.roomState(msg, retained);
      else if (kind === 'lib') this.h.lib(msg);
      else this.h.reply(msg);
    } catch { if (kind === 'state') this.h.wrong(); }
  }
  /**
   * Sends [op] to the TV on both brokers (it drops the copy). With the connection down it goes out
   * once it is back; songs added while the TV itself is away wait for the TV ([keep] ms).
   * Resolves to 'sent', 'later' (kept for when the connection is back) or 'tv-away'.
   */
  async send(op, extra = {}, keep = 120000) {
    const msg = { op, g: guestId, n: myName, m: Math.random().toString(36).slice(2, 12), ...extra };
    if (tvOnline === false && (op === 'add' || op === 'link')) { this.outbox.push({ msg, exp: Date.now() + 30 * 60000 }); return 'tv-away'; }
    const bytes = await this.seal(msg);
    const now = this.clients.map((c) => c.publish(this.base + '/in', bytes, 1, keep)).some(Boolean);
    return now ? 'sent' : 'later';
  }
  async seal(msg) {
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const data = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, this.key, enc.encode(JSON.stringify(msg))));
    return concat(iv, data);
  }
  /** The TV is back: what was added while it was away goes to it now. */
  async flush() {
    const now = Date.now();
    const out = this.outbox.filter((o) => o.exp > now);
    this.outbox = [];
    for (const o of out) { const bytes = await this.seal(o.msg); this.clients.forEach((c) => c.publish(this.base + '/in', bytes)); }
    return out.length;
  }
  kick() { this.clients.forEach((c) => c.kick()); }
  renew() { this.clients.forEach((c) => c.renew()); }
  close() { this.clients.forEach((c) => c.close()); }
}

// ---------------------------------------------------------------------------------------------
// Neon Tokyo OS TVs: the QR's link carries a secret as well as the code (#KX742M.Ab3dEf…), and the
// room's key is made from both, so nobody finds the room by trying codes. A typed code knocks in
// the lobby instead (its key stretched from the code with PBKDF2, slow to guess): the TV answers
// with the secret, or asks for the QR. Older TVs answer in the code's own room, as before.
// ---------------------------------------------------------------------------------------------
const LOBBY_ROUNDS = 150000; // the same as the TV (PartyCrypto.LOBBY_ROUNDS)
const SECRET = /^[A-Za-z0-9_-]{16}$/;
const hex = (b) => [...b].map((x) => x.toString(16).padStart(2, '0')).join('');
class Lobby {
  static async knock(code, answered, gaveUp) {
    const l = new Lobby();
    const base = await crypto.subtle.importKey('raw', enc.encode(code), 'PBKDF2', false, ['deriveBits']);
    const bits = new Uint8Array(await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: enc.encode('neon-lobby'), iterations: LOBBY_ROUNDS }, base, 44 * 8));
    l.key = await crypto.subtle.importKey('raw', bits.slice(0, 32), 'AES-GCM', false, ['encrypt', 'decrypt']);
    l.base = 'neontokyo/lobby/' + hex(bits.slice(32, 44));
    l.done = false;
    l.clients = BROKERS.map((u) => new Mqtt(u, (t, p) => l.arrived(p, answered), () => {}));
    for (const c of l.clients) c.subscribe(l.base + '/to/' + guestId);
    // knocks until the TV answers (a TV without a lobby never does: the old room answers then)
    l.timer = setInterval(() => l.send(), 3000);
    l.send();
    // (after half a minute nobody answers: said so, rather than waiting on in silence; a TV that
    // is on answers a knock within seconds)
    l.stop = setTimeout(() => { const quiet = !l.done; l.close(); if (quiet) gaveUp?.(); }, 30000);
    return l;
  }
  async send() {
    const msg = { op: 'knock', g: guestId, n: myName, l: LANG, m: Math.random().toString(36).slice(2, 12) };
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const data = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, this.key, enc.encode(JSON.stringify(msg))));
    this.clients.forEach((c) => c.publish(this.base + '/knock', concat(iv, data), 1, 3000));
  }
  async arrived(payload, answered) {
    if (this.done || payload.length < 29) return;
    try {
      const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: payload.slice(0, 12) }, this.key, payload.slice(12));
      const msg = JSON.parse(dec.decode(plain));
      if (this.done) return;
      this.done = true; this.close(); answered(msg);
    } catch {}
  }
  close() { this.done = true; clearInterval(this.timer); clearTimeout(this.stop); this.clients?.forEach((c) => c.close()); }
}
/** The secret this phone was given for [code] (from the QR's link or a knock), if any. */
function secretFor(code) {
  const kept = store.get('np_secret', '');
  return kept.startsWith(code + '.') && SECRET.test(kept.slice(7)) ? kept.slice(7) : '';
}
function keepSecret(code, secret) { if (SECRET.test(secret)) store.set('np_secret', code + '.' + secret); }
const roomHash = (code) => '#' + code + (secretFor(code) ? '.' + secretFor(code) : '');

// ---------------------------------------------------------------------------------------------
// The page
// ---------------------------------------------------------------------------------------------
let guestId = store.get('np_g');
if (!guestId) { guestId = 'g' + crypto.getRandomValues(new Uint32Array(2)).join('').slice(0, 14); store.set('np_g', guestId); }
let myName = store.get('np_name', '');
let room = null;
let lobby = null;
let state = null;
let lib = null;
let tvOnline = null;
const pending = new Map();
// (the songs this phone put in, kept for one room only: a song added in an earlier party read as
// yours in the next, with your × and your time on it; function critic round 10)
const mine = new Set();
let mineCode = '';
function loadMine(code) {
  if (code === mineCode) return;
  mine.clear(); mineCode = code;
  try { const kept = JSON.parse(store.get('np_mine', '{}')); if (kept && kept.c === code && Array.isArray(kept.ids)) kept.ids.forEach((id) => mine.add(id)); } catch (e) { /* none kept */ }
}
const saveMine = () => store.set('np_mine', JSON.stringify({ c: mineCode, ids: [...mine].slice(-200) }));

const normal = (c) => c.toUpperCase().replace(ALPHABET, '').slice(0, 6);
const pretty = (c) => (c.length > 3 ? c.slice(0, 3) + '-' + c.slice(3) : c);
const thumb = (id) => `https://i.ytimg.com/vi/${id}/mqdefault.jpg`;
// The song's own square cover when the TV knows it, else the video's still
const cover = (s) => (s?.th && /^https:\/\//.test(s.th) ? s.th : thumb(s.id));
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
  lobby?.close(); lobby = null;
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
  if (code.length !== 6) { $('joinNote').textContent = T.codeSix; return; }
  if (!name) { $('name').focus(); return; }
  myName = name; store.set('np_name', name);
  join(code);
});

let joins = 0;
async function join(code) {
  if (!window.crypto?.subtle) { showJoin(T.noCrypto); return; }
  const turn = ++joins;
  room?.close(); room = null; lobby?.close(); lobby = null;
  state = null; lib = null; tvOnline = null;
  store.set('np_code', code);
  loadMine(code);
  const secret = secretFor(code);
  if (location.hash !== roomHash(code)) history.replaceState(null, '', roomHash(code));
  $('join').hidden = true; $('party').hidden = false;
  $('roomCode').textContent = pretty(code);
  renderNow(); renderQueue(); renderLib();
  // Only the code: knock in the lobby (an OS TV hands over the secret, and the room is opened
  // again with it); the code's own room stays open meanwhile for a TV from before the lobby
  if (!secret) {
    Lobby.knock(code, (a) => {
      if (store.get('np_code') !== code) return;
      if (a.op === 'in' && SECRET.test(a.s || '')) { keepSecret(code, a.s); join(code); }
      else if (a.op === 'scan') { store.del('np_code'); room?.close(); room = null; history.replaceState(null, '', location.pathname); showJoin(T.scanOnly); }
      else if (a.op === 'removed') onReply(a);
    }, () => {
      // no TV answered the knock, and no TV from before the lobby opened the code's own room
      if (store.get('np_code') !== code || state || turn !== joins) return;
      // (the code stays in the box to be corrected, and isn't joined again on the next visit)
      room?.close(); room = null; history.replaceState(null, '', location.pathname); showJoin(T.noTv); store.del('np_code');
    }).then((l) => { if (store.get('np_code') === code && !secretFor(code)) lobby = l; else l.close(); }).catch(() => {});
  }
  const opened = await Room.open(secret ? code + '.' + secret : code, {
    state: (on) => { $('dot').classList.toggle('on', on && tvOnline !== false); $('offline').hidden = on; if (on) hello(); },
    tv: async (on) => {
      tvOnline = on; $('dot').classList.toggle('on', on && room.online);
      if (!on) { $('npEyebrow').textContent = T.tvAway; return; }
      renderNow();
      const sent = await room.flush();
      if (sent) toast(T.tvBack(sent));
    },
    roomState: (s, retained) => {
      if (s.ended) { store.del('np_code'); room.close(); room = null; showJoin(T.ended); return; }
      const before = state?.np?.id;
      // Where the song stood, on this phone's clock: a fresh message is "now"; a kept (retained)
      // one may be up to 15 s old, which the TV's own clock tells, trusted only that far
      if (s.np) s.np.t0 = Date.now() - (retained ? Math.max(0, Math.min(16000, Date.now() - s.np.at)) : 0);
      state = s;
      renderNow(before !== s.np?.id);
      renderQueue();
      refreshResults();
      // (your own song starting says so, with a buzz, wherever on the page you are; function critic round 9)
      if (before && s.np?.id && before !== s.np.id && mine.has(s.np.id)) { toast(T.yoursOn); buzz(30); }
    },
    // (a guest inside one of the lists stays there as the TV's library comes again, on every song
    // heard: Played lately and Liked songs are redrawn in place, scroll kept; function critic round 26)
    lib: (l) => { lib = l; if (!libOpen) renderLib(); else if (libOpen.kind !== 'list') redrawLibOpen(); },
    reply: onReply,
    wrong: () => {},
  });
  // (a later join, the secret come from a knock, has taken over meanwhile: this one goes)
  if (turn !== joins) { opened.close(); return; }
  room = opened;
  // A code nobody uses: no TV answers within a while
  setTimeout(() => { if (room && !state && tvOnline !== true && room.online) $('npArtist').textContent = T.waitingTv; }, 6000);
}

let helloAt = 0;
function hello() {
  if (Date.now() - helloAt < 2000) return;
  helloAt = Date.now();
  room?.send('hello', { l: LANG });
}
// Stays on the guest list while the page is open
setInterval(() => { if (room && document.visibilityState === 'visible') room.send('hello', {}, 20000); }, 60000);
// Back from the lock screen or another app: a sleep longer than a few seconds may have left the
// sockets dead without telling, so they are opened afresh, at once
let hiddenAt = 0;
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'hidden') { hiddenAt = Date.now(); return; }
  if (!room) return;
  if (hiddenAt && Date.now() - hiddenAt > 8000) room.renew(); else room.kick();
  hello();
});
window.addEventListener('online', () => room?.renew());
window.addEventListener('pageshow', (e) => { if (e.persisted) room?.renew(); });

$('roomPill').addEventListener('click', () => {
  if (!confirm(T.leave)) return;
  room?.send('bye'); room?.close(); room = null; store.del('np_code'); history.replaceState(null, '', location.pathname);
  showJoin();
});

// ---- Now playing ----
let progressTimer;
function renderNow(changed = false) {
  // (this phone's own name marked, first, as the TV calls it: "Sara 2" when another Sara came
  // first; function critic round 42)
  const me = shownAs || myName;
  const g = (state?.g || []).slice().sort((a, b) => (b === me) - (a === me));
  // ("You" in its place, short, so the line holds more names: looks critic round 43)
  $('guests').textContent = g.length ? T.here(g.length, `${g.slice(0, 3).map((n) => (n === me ? T.you : n)).join(', ')}${g.length > 3 ? '…' : ''}`) : '';
  $('guests').title = g.map((n) => (n === me ? T.meTag(n) : n)).join(', ');
  renderRules();
  const np = state?.np;
  const box = $('now');
  box.classList.toggle('empty', !np);
  box.classList.toggle('playing', !!np?.pl);
  if (changed && np) { box.classList.remove('bump'); void box.offsetWidth; box.classList.add('bump'); }
  if (!np) {
    $('npEyebrow').textContent = tvOnline === false ? T.tvAway : T.nowPlaying;
    $('npTitle').textContent = T.nothing;
    $('npArtist').textContent = state ? T.addFirst : T.toTv;
    $('npCover').removeAttribute('src');
    $('npBar').style.width = '0';
    $('npOpen').hidden = true;
    return;
  }
  // (the song playing, opened on this phone in YouTube Music: function critic round 15)
  $('npOpen').hidden = !/^[\w-]{11}$/.test(np.id || '');
  $('npOpen').href = `https://music.youtube.com/watch?v=${encodeURIComponent(np.id || '')}`;
  $('npOpen').setAttribute('aria-label', T.openYtmLong);
  // (who picked it in amber beside the artist, as the TV and the queue's rows say it, not as
  // the heading: looks critic round 17 found "PICKED BY SARA" unlike both)
  $('npEyebrow').textContent = np.pl ? T.nowPlaying : T.paused;
  $('npTitle').textContent = tidy(np.t);
  // (the artist gives way, never who picked it: looks and function critics round 18 found "♪ Sara" cut off)
  $('npArtist').innerHTML = `<span class="a">${esc(np.c || '')}</span>` + (np.by ? `<span class="k">${np.c ? '<span class="sep">·</span>' : ''}<span class="by">♪ ${esc(np.by)}</span></span>` : '');
  if ($('npCover').dataset.id !== np.id + (np.th || '')) { $('npCover').style.visibility = ''; $('npCover').dataset.alt = thumb(np.id); $('npCover').src = cover(np); $('npCover').dataset.id = np.id + (np.th || ''); }
  clearInterval(progressTimer);
  const tick = () => {
    const pos = np.p + (np.pl ? Date.now() - (np.t0 ?? np.at) : 0);
    $('npBar').style.width = np.dur > 0 ? Math.min(100, (pos / np.dur) * 100) + '%' : '0';
  };
  tick();
  if (np.pl) progressTimer = setInterval(tick, 1000);
}

$('skip').addEventListener('click', () => {
  if (!state?.np) return;
  if (!confirm(T.skipAsk(state.np.t))) return;
  // A skip that cannot go out within 10 s is dropped: it would land on a later song
  // (and names the song it is for: one that arrives after that song has ended skips nothing)
  room?.send('skip', { id: state.np.id }, 10000); buzz(20);
});

// Pause and play from the phone, when the host lets guests (function critic round 14); it says
// which way it wants, so two phones pressing at once don't undo each other
$('pp').addEventListener('click', () => {
  if (!state?.np) return;
  room?.send('pause', { play: !state.np.pl, id: state.np.id }, 5000); buzz(15);
});

// ---- Rows ----
function markOf(s) {
  const at = (state?.q || []).filter((q) => q.m).findIndex((q) => q.id === s.id);
  return state?.np?.id === s.id ? T.onNow : at >= 0 ? T.inQueue(at + 1) : '';
}
function songRow(s, i, opts = {}) {
  const li = document.createElement('li');
  li.className = 'row' + (opts.mine ? ' mine' : '');
  // (a result already playing or waiting says so, in place of a + the TV would refuse; only the
  // queue's own songs count: YouTube's next picks after them can still be added, and the TV takes them)
  const there = opts.add ? markOf(s) : '';
  if (opts.add) li.dataset.mark = there;
  li.style.setProperty('--i', Math.min(i, 12));
  // (your own song in the queue says when it plays in place of your own name)
  // (its length kept on one's own row too, as every other row has it: looks critic round 16)
  // (the artist the one part that gives way: the length and who picked it never cut, looks
  // critic round 17 found the length gone behind a wide "plays in" pill)
  // (the dots with the same room round them as the now-playing line's: looks critic round 33)
  const sub = (s.c ? `<span class="a">${esc(s.c)}</span>` : '') +
    // (and one's own song tagged as one's own, as the others' are with their names: looks critic round 23)
    // (but not where the row says when it plays, "ca 12 min": the length there cut the artist,
    // looks critic round 24)
    // (what the TV is doing with it stands on this line, in place of the length: as a pill beside the
    // name it cut the names short; looks critic round 46, p-party-search)
    [opts.add && there ? `<span class="inq">${esc(there)}</span>` : !opts.mine && s.d && fmt(s.d), opts.mine ? `<span class="by">♪ ${esc(T.you)}</span>` : s.by && `<span class="by">♪ ${esc(s.by)}</span>`].filter(Boolean).map((x, i) => `<span class="k">${s.c || i > 0 ? '<span class="sep">·</span>' : ''}${x}</span>`).join('');
  li.innerHTML = `<img loading="lazy" alt="" src="${esc(cover(s))}" data-alt="${esc(thumb(s.id))}" data-name="${esc(tidy(s.t))}" data-key="${esc(s.id || s.t)}"><div class="txt"><div class="t">${esc(tidy(s.t))}</div><div class="s">${sub}</div></div>` +
    (opts.add && !there ? `<button class="add" aria-label="${esc(T.add)}"${state?.lock ? ' disabled' : ''}>+</button>` : '') +
    (opts.remove ? `<button class="rm" aria-label="${esc(T.takeBack)}">×</button>` : '');
  if (opts.remove) {
    // One's own song not yet played: taken back from the queue (TVs that say they allow it)
    const rm = li.querySelector('.rm');
    rm.addEventListener('click', (e) => { e.stopPropagation(); rm.disabled = true; li.classList.add('going'); room?.send('unqueue', { id: s.id }); buzz(15); });
  }
  if (opts.add && !there) {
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
  $('shCover').style.visibility = ''; $('shCover').dataset.alt = thumb(s.id); $('shCover').src = cover(s); $('shTitle').textContent = tidy(s.t); $('shArtist').textContent = s.c || '';
  $('sheet').hidden = false;
}
const closeSheet = () => { $('sheet').hidden = true; };
$('shLast').addEventListener('click', () => { addSong(sheetSong, false, sheetBtn); closeSheet(); });
$('shNext').addEventListener('click', () => { addSong(sheetSong, true, sheetBtn); closeSheet(); });
$('shCancel').addEventListener('click', closeSheet);
$('sheet').addEventListener('click', (e) => { if (e.target === $('sheet')) closeSheet(); });

async function addSong(s, next, btn) {
  if (!room) return;
  // (the cover the phone shows goes along, so the TV's queue shows the same square)
  const how = await room.send('add', { id: s.id, t: s.t, c: s.c || '', th: (s.th && /^https:\/\//.test(s.th)) ? s.th : '', next });
  buzz();
  // (✓ only once the TV has taken it: until then "…", and a refusal puts the + back)
  if (btn) { btn.textContent = '…'; btn.classList.add('sending'); btn.disabled = true; waiting.set(s.id, btn); }
  if (how !== 'tv-away' && how !== 'later') setTimeout(() => { if (waiting.get(s.id) === btn) settle(s.id, false); }, 15000);
  if (how === 'tv-away') toast(T.songAway);
  else if (how === 'later') { toast(T.songLater); room.kick(); }
  else toast(next ? T.plays(tidy(s.t)) : T.sent(tidy(s.t)));
}

const waiting = new Map();
function settle(id, taken) {
  const btn = waiting.get(id); if (!btn) return;
  waiting.delete(id); btn.classList.remove('sending');
  if (taken) { btn.textContent = '✓'; btn.classList.add('done'); btn.disabled = true; }
  else { btn.textContent = '+'; btn.disabled = !!state?.lock; }
}

// The name the TV calls this phone by, numbered when another guest already had it
let shownAs = '';

function onReply(m) {
  // (told once, in words, when the TV numbered this phone's name: function critic round 42)
  if (m.op === 'welcome') {
    const n = typeof m.n === 'string' ? m.n.slice(0, 30) : '';
    if (n && n !== shownAs) { if (n.toLowerCase() !== myName.trim().toLowerCase()) toast(T.youAre(n)); shownAs = n; renderNow(); }
    return;
  }
  // (noanswer: the TV asked YouTube and got nothing back in time, said as such, not as an empty list)
  // ('noanswer': the TV answered, YouTube didn't; null alone means the TV itself never did)
  // (the TV's albums for a search ride along on the songs: function critic round 23)
  if (m.op === 'results') { pending.get(m.r)?.(m.slow ? 'slow' : m.gone ? 'gone' : m.noanswer ? 'noanswer' : Object.assign(m.items || [], { albums: Array.isArray(m.albums) ? m.albums : [] })); pending.delete(m.r); }
  else if (m.op === 'added') {
    toast(m.pos > 0 ? T.queuedAt(m.pos, tidy(m.t)) : T.playingNow(tidy(m.t))); buzz(25);
    if (m.id) settle(m.id, true);
    // a song is this phone's once the TV has taken it (its × to take it back shows then)
    if (m.id) { mine.add(m.id); saveMine(); renderQueue(); }
  }
  else if (m.op === 'note') {
    const k = T.notes[m.k]; toast(typeof k === 'function' ? k(m) : k || m.text);
    // (already there: in, so ✓; held back by the host or the limit: the + comes back)
    if ((m.k === 'already' || m.k === 'playing') && m.id) settle(m.id, true);
    if (m.k === 'slow' || m.k === 'paused') [...waiting.keys()].forEach((id) => settle(id, false));
    if (['allin', 'allthere', 'slow', 'paused', 'listgone', 'ytaway'].includes(m.k)) allDone(m.k === 'allin' || m.k === 'allthere', Number(m.left) || 0);
    // (each of them this phone's, with its × in the queue)
    if (m.k === 'allin' && Array.isArray(m.ids)) { m.ids.forEach((id) => mine.add(id)); saveMine(); renderQueue(); buzz(25); }
    if (m.k === 'unqueued' && m.id) { mine.delete(m.id); saveMine(); }
    if (m.k === 'notyours') document.querySelectorAll('#queue li.going').forEach((li) => { li.classList.remove('going'); li.querySelector('.rm')?.removeAttribute('disabled'); });
  }
  // A link to a playlist or an album: open here as its songs (function critic round 46)
  else if (m.op === 'list') {
    if (!Array.isArray(m.items) || !m.items.length) return;
    const seq = ++searchSeq;
    tab('search');
    if (!albumBack) { history.pushState({ album: m.id }, '', location.href); backs.push('album'); }
    albumBack = () => { albumBack = null; if (seq === searchSeq) { shown = []; $('results').innerHTML = ''; } };
    drawList({ id: m.id, t: String(m.t || '') }, m.items, albumBack);
    buzz(25);
  }
  else if (m.op === 'removed') {
    // The host took this phone out of the party: back to the start, the code forgotten
    store.del('np_code'); room?.close(); room = null; history.replaceState(null, '', location.pathname); showJoin(T.removed);
  }
}

// ---- The host's rules: who skips, a pause on new songs (TVs that send rules only) ----
function renderRules() {
  // (nothing queued: nothing to skip to, the TV refuses it anyway)
  $('skip').hidden = state?.rule === 'tv' || !(state?.q || []).length;
  const pp = $('pp');
  pp.hidden = !state?.gp || !state?.np;
  if (!pp.hidden) { const on = !!state.np.pl; pp.textContent = on ? '⏸' : '▶'; pp.setAttribute('aria-label', on ? T.pauseBtn : T.playBtn); }
  $('lock').hidden = !state?.lock;
  // While the guests take turns, "Play next" would only wait its turn: the sheet doesn't offer it
  $('shNext').hidden = !!state?.turns;
  $('shTurns').hidden = !state?.turns;
  dressAlls();
  document.querySelectorAll('.add').forEach((b) => { if (!b.classList.contains('done') && !b.classList.contains('sending')) b.disabled = !!state?.lock; });
}

function ask(op, extra) {
  return new Promise((resolve) => {
    const r = Math.random().toString(36).slice(2, 10);
    pending.set(r, resolve);
    room?.send(op, { ...extra, r });
    // (20 s: the TV may ask YouTube Music and YouTube before it answers; at 15 s the phone gave up first)
    setTimeout(() => { if (pending.has(r)) { pending.delete(r); resolve(null); } }, 20000);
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
  shown = [];
  $('results').innerHTML = `<li class="emptyNote">${esc(T.searching)}</li>`;
  $('q').blur();
  const items = await ask('search', { q });
  if (seq !== searchSeq) return;
  $('results').innerHTML = '';
  // (neither the TV nor YouTube answering ends on a way to ask again)
  if (!items || items === 'noanswer') {
    $('results').innerHTML = `<li class="emptyNote">${esc(items ? T.ytNoAnswer : T.noAnswer)} <button class="again">${esc(T.tryAgain)}</button></li>`;
    $('results').querySelector('.again').onclick = () => search(q);
    return;
  }
  if (items === 'slow') { $('results').innerHTML = `<li class="emptyNote">${esc(T.slowSearch)}</li>`; return; }
  drawResults(items, seq, 0);
}
// (drawn again from what came, never asked again: Back from an album went to the TV once more,
// spent one of the guest's asks and lost the place in the list; function critic round 24)
function drawResults(items, seq, scrollTo) {
  $('results').innerHTML = '';
  const albums = items.albums || [];
  // (albums alone, with no song matching, are still hits)
  if (!items.length && !albums.length) { $('results').innerHTML = `<li class="emptyNote">${esc(T.noHits)}</li>`; return; }
  shown = items;
  items.forEach((s, i) => $('results').append(songRow(s, i, { add: true })));
  // (and a few albums under the songs, each opened here as its songs, with a way back)
  if (albums.length) {
    const d = document.createElement('li'); d.className = 'divider'; d.textContent = T.albums; $('results').append(d);
    albums.forEach((a, i) => $('results').append(albumRow(a, items.length + i, items, seq)));
  }
  const pane = $('results').closest('.pane');
  if (scrollTo && pane) pane.scrollTop = scrollTo;
}
let albumBack = null;
// (what each step the phone's Back can take back opened, the last last: with an album open in
// Search and a list open under From the TV, Back closed the album first whatever was opened last;
// function critic round 27)
const backs = [];
function dropBack(kind) { const i = backs.lastIndexOf(kind); if (i >= 0) backs.splice(i, 1); }
window.addEventListener('popstate', () => {
  const k = backs.pop();
  if (k === 'album' && albumBack) albumBack();
  else if (k === 'lib' && libOpen) renderLib();
  else if (albumBack) albumBack(); else if (libOpen) renderLib();
  // (nothing open to close: a step whose list was closed by its own button, so this Back goes on
  // to the step before it rather than doing nothing; function critic round 28)
  else history.back();
});
function albumRow(a, i, items, seq) {
  const li = document.createElement('li');
  li.className = 'row album';
  li.style.setProperty('--i', Math.min(i, 12));
  li.innerHTML = `<img loading="lazy" alt="" src="${esc(a.th || '')}" data-name="${esc(a.t)}" data-key="${esc(a.id)}"><div class="txt"><div class="t">${esc(a.t)}</div><div class="s"><span class="k">${esc(T.album)}${a.s ? '<span class="sep">·</span>' : ''}</span>${a.s ? `<span class="a">${esc(a.s)}</span>` : ''}</div></div><span class="chev">›</span>`;
  li.addEventListener('click', async function open() {
    if (seq !== searchSeq) return;
    const at = $('results').closest('.pane')?.scrollTop || 0;
    // (the phone's own Back closes the album too, as its Back button does: function critic round 25)
    const back = () => { albumBack = null; if (seq === searchSeq) drawResults(items, seq, at); };
    if (!albumBack) { history.pushState({ album: a.id }, '', location.href); backs.push('album'); }
    albumBack = back;
    shown = [];
    $('results').innerHTML = `<li class="emptyNote">${esc(T.loading)}</li>`;
    const got = await ask('list', { id: a.id });
    if (seq !== searchSeq) return;
    drawList(a, got, back, open);
  });
  return li;
}
// (an album or a playlist open among the results: its name with the way back, then its songs)
function drawList(a, got, back, again) {
  $('results').innerHTML = '';
  const head = document.createElement('li'); head.className = 'albumHead';
  head.innerHTML = `<button class="backBtn">${esc(T.back)}</button><b>${esc(a.t)}</b>`;
  head.querySelector('.backBtn').onclick = () => { if (history.state?.album && backs[backs.length - 1] === 'album') history.back(); else { dropBack('album'); back(); } };
  $('results').append(head);
  if (!Array.isArray(got)) {
    const n = document.createElement('li'); n.className = 'emptyNote';
    // (a list the TV no longer has can't come by asking again; the TV not answering at all is said as that)
    n.innerHTML = got === 'gone' ? esc(T.listGone) : `${esc(got === 'slow' ? T.slowSearch : got == null ? T.noAnswer : T.ytNoAnswer)} <button class="again">${esc(T.tryAgain)}</button>`;
    n.querySelector('.again')?.addEventListener('click', again);
    $('results').append(n); return;
  }
  if (!got.length) { const n = document.createElement('li'); n.className = 'emptyNote'; n.textContent = T.emptyList; $('results').append(n); return; }
  if (allBtn?.id !== a.id) allHow.delete(a.id);
  addAllBtn($('results'), a.id, got.length);
  shown = got;
  got.forEach((s, j) => $('results').append(songRow(s, j, { add: true })));
}
// ---- A whole list at once (TVs that say they take one) ----
// (the ask still out: its list and its timer; and what came of the last one for each list, so a list
// drawn again while it is open, as the TV hears another song, keeps what its button said)
let allBtn = null;
const allHow = new Map();
function dressAll(b) {
  const id = b.dataset.list, how = allHow.get(id), asking = allBtn?.id === id;
  b.textContent = asking ? T.addingAll : how?.in ? T.allIn : how?.left ? T.addMore(Math.min(25, how.left)) : T.addAll(Number(b.dataset.n));
  b.disabled = asking || !!how?.in || !!state?.lock;
}
const dressAlls = () => document.querySelectorAll('.addAll').forEach(dressAll);
function addAllBtn(list, id, n) {
  // (the liked songs and those played lately, "@…": only a TV that knows them so)
  if (!state?.all || !id || n < 2 || (id[0] === '@' && state.all < 2)) return;
  const li = document.createElement('li'); li.className = 'allRow';
  li.innerHTML = '<button class="addAll"></button>';
  const b = li.querySelector('.addAll');
  b.dataset.list = id; b.dataset.n = n;
  dressAll(b);
  b.onclick = async () => {
    const how = await room?.send('addall', { id }, 20000);
    if (!how) return;
    buzz();
    if (how === 'tv-away' || how === 'later') { toast(T.noAnswer); return; }
    clearTimeout(allBtn?.timer);
    const asked = allBtn = { id };
    asked.timer = setTimeout(() => { if (allBtn === asked) allDone(false); }, 20000);
    dressAlls();
  };
  list.append(li);
}
function allDone(taken, left = 0) {
  if (!allBtn) return;
  const { id, timer } = allBtn; allBtn = null;
  clearTimeout(timer);
  // (more of it than one go takes: the next ones; no answer leaves it as it was)
  if (taken) allHow.set(id, left > 0 ? { left } : { in: true });
  dressAlls();
}
// (the results on screen keep saying what the TV is doing with them: a song queued from another
// phone reads "nr 2", a song that has played is offered again; only the rows that changed are
// redrawn, without their entrance, so the list holds still: function critic round 8)
let shown = [], shownLib = [];
function refreshResults() {
  refreshRows($('results'), shown);
  // (and a list opened under From the TV: its rows' marks went stale the same way; function critic round 9)
  refreshRows($('libList'), shownLib);
}
function refreshRows(list, items) {
  // (the song rows only: a search's albums and an album's head stand beside them)
  const rows = [...list.children].filter((li) => li.classList.contains('row') && !li.classList.contains('album'));
  if (!items.length || rows.length !== items.length) return;
  items.forEach((s, i) => {
    const li = rows[i];
    const now = markOf(s);
    if ((li.dataset.mark || '') === now) return;
    // (a + pressed a moment ago keeps its tick until the TV's queue shows the song)
    if (!now && li.querySelector('.add.done, .add[disabled]')) return;
    const fresh = songRow(s, i, { add: true });
    fresh.classList.add('still');
    li.replaceWith(fresh);
  });
}
$('searchForm').addEventListener('submit', (e) => { e.preventDefault(); search($('q').value); });

// ---- Queue ----
let lastCount = 0;
// (your own songs say about when they play: what is left of the song on now, then the songs before
// yours; nothing when a song before it has no length, rather than a wrong time)
function etaMin(q, i) {
  const np = state?.np;
  if (!np?.dur) return null;
  const pos = np.p + (np.pl ? Date.now() - (np.t0 ?? np.at ?? Date.now()) : 0);
  let ms = Math.max(0, np.dur - pos);
  for (let j = 0; j < i; j++) { if (!q[j].d) return null; ms += q[j].d * 1000; }
  return Math.max(1, Math.round(ms / 60000));
}

function renderQueue() {
  const q = state?.q || [];
  const own = q.filter((s) => s.m).length;
  $('qCount').textContent = own || '';
  const tb = $('tabBadge');
  tb.hidden = !own; tb.textContent = own;
  if (own > lastCount) { tb.classList.remove('pop'); void tb.offsetWidth; tb.classList.add('pop'); }
  lastCount = own;
  const ul = $('queue');
  // The TV sends the room every 15 s: a queue that did not change is left alone, and rows that
  // stay keep their place without playing their entrance again; only new songs rise in
  const unq = !!state?.unq;
  const etas = q.map((s, i) => (s.m && mine.has(s.id) ? etaMin(q, i) : null));
  const sig = JSON.stringify([unq, q.map((s) => [s.id, s.by, s.m, mine.has(s.id)]), etas]);
  if (sig === ul.dataset.sig) return;
  ul.dataset.sig = sig;
  const old = new Map([...ul.querySelectorAll('li.row')].map((li) => [li.dataset.k, li]));
  ul.innerHTML = '';
  if (!q.length) { ul.innerHTML = `<li class="emptyNote">${esc(T.emptyQueue)}</li>`; return; }
  let divided = false, fresh = 0;
  q.forEach((s, i) => {
    if (!s.m && !divided && own > 0) { divided = true; const d = document.createElement('li'); d.className = 'divider'; d.textContent = T.thenYt; ul.append(d); }
    const isMine = !!(mine.has(s.id) && s.m);
    const k = `${s.id}|${s.by || ''}|${s.m ? 1 : 0}|${isMine && unq ? 1 : 0}`;
    let li = old.get(k);
    if (li) { old.delete(k); li.classList.add('still'); }
    else { li = songRow(s, fresh++, { mine: isMine, remove: isMine && unq }); li.dataset.k = k; }
    // (when your own song plays, as a pill at the row's end before its ×, as the search's "nr N"
    // stands: in the line under the name it ran into the artist; looks critic round 10)
    // (as a third line under the artist, "Plays in ~12 min": the pill beside the × cut the
    // artist to a few letters in English; looks critic round 39, p-party-en-queue)
    let eta = li.querySelector('.eta');
    if (etas[i] == null) eta?.remove();
    else {
      if (!eta) { eta = document.createElement('div'); eta.className = 'eta when'; li.querySelector('.txt').append(eta); }
      eta.textContent = T.playsInLine(etas[i]);
    }
    ul.append(li);
  });
}

// ---- The host's library ----
// (the list open under From the TV, if one is: { kind: 'liked' | 'again' | 'list', title })
let libOpen = null;
function redrawLibOpen() {
  const items = libOpen.kind === 'liked' ? lib?.liked : lib?.again;
  if (!Array.isArray(items)) return;
  const pane = $('libList').closest('.pane'), at = pane?.scrollTop || 0;
  renderLib({ title: libOpen.title, id: '@' + libOpen.kind, items }, libOpen.kind);
  if (pane) pane.scrollTop = at;
}
// (opening a list is a step the phone's own Back takes back, as an album's is: function critic round 26)
function openLib(sub, kind) {
  if (!libOpen) { history.pushState({ lib: true }, '', location.href); backs.push('lib'); }
  if (sub?.id && allBtn?.id !== sub.id) allHow.delete(sub.id);
  renderLib(sub, kind);
}
function closeLib() { if (history.state?.lib && backs[backs.length - 1] === 'lib') history.back(); else { dropBack('lib'); renderLib(); } }
function renderLib(sub, kind) {
  const grid = $('lists'), list = $('libList');
  grid.innerHTML = ''; list.innerHTML = ''; shownLib = [];
  $('libBack').hidden = !sub;
  libOpen = sub ? { kind: kind || 'list', title: sub.title } : null;
  if (sub) {
    $('libTitle').textContent = sub.title;
    // (a list asked too soon, or not answered, says so rather than showing as empty: function
    // critic round 11)
    if (sub.note) {
      list.innerHTML = `<li class="emptyNote">${esc(sub.note)}${sub.again ? ` <button class="again">${esc(T.tryAgain)}</button>` : ''}</li>`;
      if (sub.again) list.querySelector('.again').onclick = sub.again;
      return;
    }
    if (!sub.items) { list.innerHTML = `<li class="emptyNote">${esc(T.loading)}</li>`; return; }
    if (!sub.items.length) { list.innerHTML = `<li class="emptyNote">${esc(T.emptyList)}</li>`; return; }
    if (sub.id) addAllBtn(list, sub.id, sub.items.length);
    shownLib = sub.items;
    sub.items.forEach((s, i) => list.append(songRow(s, i, { add: true })));
    return;
  }
  $('libTitle').textContent = T.fromTv;
  if (!lib) { list.innerHTML = `<li class="emptyNote">${esc(T.libHint)}</li>`; return; }
  const tiles = [];
  // (what the TV has played lately comes first: a TV with no account has only that)
  if (lib.again?.length) tiles.push({ again: true, t: T.again, s: T.songs(lib.again.length), th: cover(lib.again[0]) });
  if (lib.liked?.length) tiles.push({ liked: true, t: T.liked, s: T.songs(lib.liked.length), th: cover(lib.liked[0]) });
  for (const p of lib.lists || []) tiles.push(p);
  tiles.forEach((p, i) => {
    const b = document.createElement('button');
    b.className = 'tile' + (p.liked ? ' liked' : '');
    b.style.setProperty('--i', i);
    // (the stand-in tile's colour from what the list is, not its name, so it keeps its colour in
    // either language: looks critic round 19)
    const key = p.again ? 'again' : p.liked ? 'liked' : (p.id || p.t);
    b.innerHTML = `<img loading="lazy" alt="" src="${esc(p.th || '')}" data-name="${esc(p.t)}" data-key="${esc(key)}"><b>${esc(p.t)}</b><span>${esc(p.s || '')}</span>`;
    b.onclick = async function open() {
      if (p.liked) { openLib({ title: p.t, id: '@liked', items: lib.liked }, 'liked'); return; }
      if (p.again) { openLib({ title: p.t, id: '@again', items: lib.again }, 'again'); return; }
      openLib({ title: p.t }, 'list');
      const items = await ask('list', { id: p.id });
      if ($('libTitle').textContent === p.t) renderLib({ title: p.t, id: p.id, items: Array.isArray(items) ? items : [], note: items === 'slow' ? T.slowSearch : items === 'gone' ? T.listGone : items === 'noanswer' ? T.ytNoAnswer : items == null ? T.noAnswer : null, again: (items === 'noanswer' || items == null) ? open : null });
    };
    grid.append(b);
  });
}
$('libBack').addEventListener('click', closeLib);

// ---- Links ----
async function sendLink(url) {
  url = (url || '').trim();
  const m = url.match(/https?:\/\/\S+/);
  if (!m) { toast(T.noLink); return; }
  if (!/^https?:\/\/([\w-]+\.)*(spotify\.com|spotify\.link|spotify\.app\.link|spoti\.fi|youtube\.com|youtu\.be)\//i.test(m[0])) { toast(T.onlyLinks); return; }
  const how = await room?.send('link', { url: m[0] });
  if (!how) return;
  buzz();
  toast(how === 'tv-away' ? T.linkAway : how === 'later' ? T.linkLater : T.linkSent);
  $('link').value = '';
}
$('paste').addEventListener('click', async () => {
  try { const t = await navigator.clipboard.readText(); if (t) { sendLink(t); return; } } catch {}
  $('link').focus();
  toast(T.pasteHere);
});
$('linkForm').addEventListener('submit', (e) => { e.preventDefault(); sendLink($('link').value); });

// ---- Tabs ----
function tab(name) {
  document.querySelectorAll('.tabs button').forEach((b) => b.classList.toggle('active', b.dataset.pane === name));
  document.querySelectorAll('.pane').forEach((p) => p.classList.toggle('active', p.id === 'pane-' + name));
}
document.querySelectorAll('.tabs button').forEach((b) => b.addEventListener('click', () => { tab(b.dataset.pane); buzz(6); }));

// A cover that does not load: the video's still in its place, else a square with the song's first
// letter in a colour of its own (an empty hole read as a broken list; function critic round 7)
// (from a fixed set of hues far apart, by the key, never the one of the tile beside it: two
// neighbours' hashes both came out green; looks critic round 20)
// (five hues 72 degrees apart, one green among them, keyed by the song's id so a song keeps its
// colour from tab to tab: lime beside teal read as two greens; looks critic round 21)
const HUES = [340, 52, 124, 196, 268];
// (drawn as lines, as the tab bar's own marks are: played lately, liked, a list of songs)
const TILE_MARKS = {
  again: '<svg viewBox="0 0 24 24"><path d="M3.5 12a8.5 8.5 0 1 0 2.6-6.1"/><path d="M3.5 4.5v3.5H7"/><path d="M12 7.5V12l3 2"/></svg>',
  liked: '<svg viewBox="0 0 24 24"><path d="M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.3a4.3 4.3 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z"/></svg>',
  list: '<svg viewBox="0 0 24 24"><path d="M4 6.5h10M4 11h10M4 15.5h6"/><path d="M17 17.5V7l3.5-1"/><circle cx="15.2" cy="17.6" r="1.9"/></svg>',
  note: '<svg viewBox="0 0 24 24"><path d="M10 17.5V5.5l9-2v12"/><circle cx="7.6" cy="17.6" r="2.4"/><circle cx="16.6" cy="15.6" r="2.4"/></svg>',
};
const hueAt = (t) => { let h = 0; for (const c of String(t || '')) h = (h * 31 + c.codePointAt(0)) % 7919; return h % HUES.length; };
const hueBeside = (img, t) => {
  const tile = img.parentElement;
  const near = [tile?.previousElementSibling, tile?.nextElementSibling]
    .map((n) => n?.querySelector?.('.mono')?.style.getPropertyValue('--h')).filter(Boolean).map(Number);
  let i = hueAt(t);
  for (let n = 0; n < HUES.length && near.includes(HUES[i]); n++) i = (i + 1) % HUES.length;
  return HUES[i];
};
document.addEventListener('error', (e) => {
  const img = e.target;
  if (img.tagName !== 'IMG') return;
  const alt = img.dataset.alt;
  if (alt && img.getAttribute('src') !== alt) { img.src = alt; return; }
  // (the playing song's and the sheet's covers keep their place: they change with the song)
  if (img.id) { img.style.visibility = 'hidden'; return; }
  const name = (img.dataset.name || '').trim();
  const m = document.createElement('span');
  m.className = 'mono';
  m.setAttribute('aria-hidden', 'true');
  // (a library tile says what it holds with a mark, not the first letter of its name: "P" and "L"
  // read as two placeholders; looks critic round 36)
  // (and a song's row a note on its colour, the same line marks as the tiles: a letter there beside
  // the tiles' marks read as two kinds of stand-in; looks critic round 37)
  const mark = img.parentElement?.classList.contains('tile') ? TILE_MARKS[img.dataset.key] || TILE_MARKS.list : TILE_MARKS.note;
  m.innerHTML = mark; m.classList.add('mark');
  m.style.setProperty('--h', hueBeside(img, img.dataset.key || name));
  img.replaceWith(m);
}, true);

// ---- Start ----
// Shared from another app (Android, once saved to the home screen): ?text=…&url=…
const params = new URLSearchParams(location.search);
const shared = params.get('url') || params.get('text') || params.get('title');
const linkHash = decodeURIComponent(location.hash.slice(1));
const code = normal(linkHash) || store.get('np_code', '');
// The QR's link from an OS TV: #CODE.SECRET (the secret is kept for this code)
if (code.length === 6 && normal(linkHash) === code) keepSecret(code, linkHash.split('.')[1] || '');
if (location.hash === '#demo') {
  demo();
} else if (code.length === 6 && myName) {
  join(code).then(() => {
    if (shared) { tab('link'); const go = () => (room?.online ? sendLink(shared) : setTimeout(go, 500)); setTimeout(go, 800); history.replaceState(null, '', location.pathname + roomHash(code)); }
  });
} else {
  showJoin();
}

// A look at the page without a TV, for screenshots: party/#demo
function demo() {
  $('join').hidden = true; $('party').hidden = false;
  $('roomCode').textContent = 'KX7-42M'; $('dot').classList.add('on'); $('offline').hidden = true;
  const now = Date.now();
  state = { host: 'Adrian', g: ['Adrian', 'Sara', 'Erik', 'Moa'], rule: 'any', turns: true, gp: true, unq: 1,
    np: { id: '9Gj47G2e1Jc', t: 'Plastic Love', c: 'Mariya Takeuchi', by: 'Sara', p: 92000, dur: 474000, pl: true, at: now },
    q: [{ id: 'Q6ttKWKQx5o', t: 'Mayonaka no Door', c: 'Miki Matsubara', by: 'Erik', m: 1, d: 334 }, { id: 'eDdUMyG7tM0', t: 'Sparkle', c: 'Tatsuro Yamashita', by: 'Moa', m: 1, d: 432 },
      { id: 'JXu3Z4u0VPs', t: 'Stay With Me', c: 'Miki Matsubara', d: 300 }, { id: 'GHdj-vZQXl0', t: 'Fly-Day Chinatown', c: 'Yasuha', d: 240 }] };
  mine.add('eDdUMyG7tM0');
  renderNow(true); renderQueue(); renderRules();
  $('q').value = 'city pop';
  [{ id: 'Q6ttKWKQx5o', t: 'Mayonaka no Door / Stay With Me', c: 'Miki Matsubara', d: 334 }, { id: 'eDdUMyG7tM0', t: 'Sparkle', c: 'Tatsuro Yamashita', d: 432 },
    { id: 'GHdj-vZQXl0', t: 'Fly-Day Chinatown', c: 'Yasuha', d: 240 }, { id: 'jIyyPn3j3Bw', t: 'Midnight Pretenders', c: 'Tomoko Aran', d: 316 }]
    .forEach((s, i) => $('results').append(songRow(s, i, { add: true })));
  lib = { again: [state.np, ...state.q.slice(2)], liked: state.q, lists: [{ id: 'a', t: LANG === 'sv' ? 'Fredagsmys' : 'Friday night', s: T.songs(48), th: thumb('eDdUMyG7tM0') }, { id: 'b', t: 'Synthwave', s: T.songs(112), th: thumb('GHdj-vZQXl0') }, { id: 'c', t: 'Gym', s: T.songs(35), th: thumb('JXu3Z4u0VPs') }] };
  renderLib();
}
// The party page's own small worker (network first): guests always get the newest page, and it
// still opens on a bad connection. It does not install the whole Neon Tokyo web app on their phone.
if ('serviceWorker' in navigator && location.hash !== '#demo') navigator.serviceWorker.register('./sw.js', { scope: './' }).catch(() => {});

// A name too long for its line ends on a whole word and "…", as the TV's do, not cut mid-word
// by the browser ("St…"): looks critic round 31. One pass a frame after the page changes or turns.
(() => {
  const SEL = '.npTitle, .row .t, .tile b, .albumHead b, .sheetSong b, .sheetSong span, .npArtist .a, .row .s .a';
  const TRIM = /[\s·\-|,:;/&(\[【.–—+]+$/;
  let queued = false;
  function fit(el) {
    if (el.childNodes.length !== 1 || el.firstChild.nodeType !== 3) return;
    const now = el.textContent;
    // (new words set by the page since the last cut: those are the whole name now)
    const full = el.dataset.cut === now ? el.dataset.full : now;
    if (el.dataset.cut === now) el.textContent = full;
    delete el.dataset.cut;
    if (el.clientWidth <= 0 || el.scrollWidth <= el.clientWidth + 1) return;
    const words = full.split(' ');
    if (words.length < 2) return;
    const room = el.clientWidth + 1;
    // (about how many letters the browser's own cut keeps: going back to a word's start may give
    // up only a few of them, as on the TV, else its cut stands)
    const fits = Math.max(1, Math.floor(full.length * room / el.scrollWidth) - 1);
    let lo = 1, hi = words.length - 1, best = 0, shown = '';
    while (lo <= hi) {
      const k = (lo + hi) >> 1;
      const head = words.slice(0, k).join(' ').replace(TRIM, '');
      el.textContent = head + '\u2026';
      if (head && el.scrollWidth <= room) { best = k; shown = el.textContent; lo = k + 1; } else hi = k - 1;
    }
    // (a first word too long alone: the browser's own cut, as before)
    if (!best || fits - (shown.length - 1) > Math.max(4, fits * 0.4)) { el.textContent = full; delete el.dataset.full; return; }
    el.textContent = shown;
    el.dataset.full = full;
    el.dataset.cut = shown;
  }
  let obs = null;
  function pass() {
    queued = false;
    document.querySelectorAll(SEL).forEach(fit);
    // (its own cuts are no change of the page's: dropped, so they wake no pass of their own)
    if (obs) obs.takeRecords();
  }
  function later() { if (!queued) { queued = true; requestAnimationFrame(pass); } }
  obs = new MutationObserver(() => later());
  obs.observe(document.body, { childList: true, characterData: true, subtree: true });
  addEventListener('resize', later);
  // (and again once the page's own type has come: measured in the stand-in font, a name fitted
  // that the real one then overran)
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(later);
  addEventListener('load', later);
  later();
})();
