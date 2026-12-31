// The party page walked as a guest would, against a made-up TV and two made-up brokers (its WebSockets are
// answered here, no network): python3 -m http.server 8765 --directory web & node web/test/party.flow.cjs
const { chromium, devices } = require('playwright');
const { webcrypto: C } = require('crypto');
const enc = new TextEncoder(), dec = new TextDecoder();
const sha = async (s) => new Uint8Array(await C.subtle.digest('SHA-256', enc.encode(s)));
const CODE = 'KX742M', SECRET = 'abcdEFGH12345678';
let key, base; const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const u16 = (n) => [n >> 8, n & 255], str = (s) => { const b = enc.encode(s); return [...u16(b.length), ...b]; };
const pack = (h, b) => { const l = []; let n = b.length; do { let d = n % 128; n = Math.floor(n / 128); if (n) d |= 128; l.push(d); } while (n); return Buffer.from([h, ...l, ...b]); };
class Broker {
  constructor(n) { this.n = n; this.kept = new Map(); this.socks = new Set(); this.down = false; this.got = []; }
  attach(ws) {
    if (this.down) { ws.close(); return; }
    const s = { ws, subs: [], buf: Buffer.alloc(0) }; this.socks.add(s);
    ws.onMessage((m) => { s.buf = Buffer.concat([s.buf, Buffer.from(m)]); this.read(s); });
    ws.onClose(() => this.socks.delete(s));
  }
  read(s) {
    for (;;) {
      if (s.buf.length < 2) return; let len = 0, mul = 1, i = 1, b;
      do { b = s.buf[i++]; len += (b & 127) * mul; mul *= 128; } while (b & 128);
      if (s.buf.length < i + len) return;
      const type = s.buf[0] >> 4, q = (s.buf[0] >> 1) & 3, body = s.buf.subarray(i, i + len); s.buf = s.buf.subarray(i + len);
      if (type === 1) s.ws.send(Buffer.from([0x20, 2, 0, 0]));
      else if (type === 8) { const tl = body.readUInt16BE(2), t = body.subarray(4, 4 + tl).toString(); s.subs.push(t); s.ws.send(Buffer.from([0x90, 3, body[0], body[1], 1])); if (this.kept.has(t)) this.push(s, t, this.kept.get(t), true); }
      else if (type === 3) { const tl = body.readUInt16BE(0), t = body.subarray(2, 2 + tl).toString(); let p = 2 + tl; if (q) { const id = body.subarray(p, p + 2); p += 2; if (!this.mute) s.ws.send(Buffer.from([0x40, 2, ...id])); } this.arrive?.(t, body.subarray(p)); }
      else if (type === 12) s.ws.send(Buffer.from([0xd0, 0]));
    }
  }
  push(s, t, payload, kept) { s.ws.send(pack(0x30 | (kept ? 1 : 0), [...str(t), ...payload])); }
  publish(t, payload, retain) { if (this.tvOff) return; if (retain) { if (payload.length) this.kept.set(t, payload); else this.kept.delete(t); } for (const s of this.socks) if (s.subs.includes(t)) this.push(s, t, payload, false); }
  drop() { for (const s of this.socks) s.ws.close(); this.socks.clear(); }
}
const A = new Broker('a'), B = new Broker('b');
const seal = async (o) => { const iv = C.getRandomValues(new Uint8Array(12)); const d = new Uint8Array(await C.subtle.encrypt({ name: 'AES-GCM', iv }, key, enc.encode(JSON.stringify(o)))); return Buffer.concat([iv, d]); };
const open = async (b) => { try { return JSON.parse(dec.decode(await C.subtle.decrypt({ name: 'AES-GCM', iv: b.subarray(0, 12) }, key, b.subarray(12)))); } catch { return null; } };
// what the TV checks: each ask signed by the key its phone said hello with
const keys = new Map(), unsigned = []; const FIELDS = ['m', 'g', 'n', 'op', 'id', 'do', 'play', 'a'];
const signedWell = async (m) => {
  if (m.k && !keys.has(m.g)) keys.set(m.g, m.k);
  const k = keys.get(m.g); if (!k || !m.s) return false;
  const pub = await C.subtle.importKey('spki', Buffer.from(k, 'base64'), { name: 'ECDSA', namedCurve: 'P-256' }, false, ['verify']);
  return C.subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, pub, Buffer.from(m.s, 'base64'), enc.encode(FIELDS.map((f) => String(m[f] ?? '')).join('\n')));
};
const said = [], seen = new Set(); let onSaid = () => {};
for (const br of [A, B]) br.arrive = async (t, p) => { if (br.tvOff || t !== base + '/in') return; const m = await open(p); if (!m || seen.has(m.m)) return; seen.add(m.m); said.push(m); onSaid(m); if (!await signedWell(m)) unsigned.push(m.op); };
const tell = async (t, o, retain) => { const b = await seal({ ...o, m: Math.random().toString(36).slice(2) }); for (const x of [A, B]) x.publish(base + '/' + t, b, retain); };
const tv = (on, who = [A, B]) => who.forEach((x) => x.publish(base + '/tv', Buffer.from(on ? '1' : ''), true));
let ok = 0, bad = 0; const check = (n, c, extra = '') => { c ? ok++ : bad++; console.log((c ? 'ok   ' : 'FAIL ') + n + (c ? '' : ' ' + extra)); };
(async () => {
  key = await C.subtle.importKey('raw', await sha('neon-party|' + CODE + '.' + SECRET), 'AES-GCM', false, ['encrypt', 'decrypt']);
  base = 'neontokyo/party/' + Buffer.from(await sha('neon-topic|' + CODE + '.' + SECRET)).toString('hex').slice(0, 24);
  const b = await chromium.launch(); const ctx = await b.newContext({ ...devices['iPhone 13'], locale: 'en-US' });
  await ctx.addInitScript(() => { try { localStorage.setItem('np_name', 'Moa'); } catch {} window.confirm = () => true; });
  await ctx.routeWebSocket(/broker\.emqx/, (ws) => A.attach(ws)); await ctx.routeWebSocket(/broker\.hivemq/, (ws) => B.attach(ws));
  const p = await ctx.newPage(); const errs = []; p.on('pageerror', (e) => errs.push(e.message));
  const S = { v: 1, rule: 'any', turns: true, unq: 1, all: 2, v2: 2, g: ['Moa'], np: { id: 'aaaaaaaaaaa', t: 'Paper Lanterns', c: 'Mira Vale', p: 1000, dur: 200000, pl: true, at: Date.now() }, q: [] };
  const state = (x = {}, retain = true) => { Object.assign(S, x); S.np = S.np && { ...S.np, at: Date.now() }; return tell('state', S, retain); };
  const txt = (s) => p.locator(s).textContent(); const vis = (s) => p.locator(s).isVisible();
  tv(true); await state(); await tell('lib', { v: 1, liked: [{ id: 'lllllllllll', t: 'Harbour Days', c: 'Ola Berg', d: 200 }], again: [], lists: [] }, true);
  const find = [{ id: 'bbbbbbbbbbb', t: 'Harbour Night', c: 'Ola Berg', d: 210 }, { id: 'ccccccccccc', t: 'Long Mix', c: 'Ola Berg', d: 3600 }];
  onSaid = async (m) => {
    const g = 'out/' + m.g;
    if (m.op === 'hello') await tell(g, { op: 'welcome', n: 'Moa', host: false });
    if (m.op === 'search') await tell(g, m.q === 'zzzz' ? { op: 'results', r: m.r, items: [], noanswer: true } : { op: 'results', r: m.r, items: find });
    if (m.op === 'add' && !silent) { S.q.push({ id: m.id, t: m.t, c: m.c, by: 'Moa', m: 1, d: 200 }); await tell(g, { op: 'added', id: m.id, t: m.t, pos: S.q.length, ...(S.v2 ? { a: m.a } : {}) }); await state(); }
    if (m.op === 'host' && m.do === 'room') await tell(g, { op: 'room', sleep: 0, p: [{ i: m.g, n: 'Moa', s: 1, h: true }, { i: 'gerik', n: 'Erik', s: 2 }] });
    if (m.op === 'host' && m.do === 'louder') await tell(g, { op: 'vol', up: true });
    if (m.op === 'link' && !silent) await tell(g, { op: 'note', k: 'live', text: '', ...(S.v2 ? { a: m.a } : {}) });
  };
  let silent = false;
  await p.goto(`http://localhost:8765/party/?lang=en#${CODE}.${SECRET}`); await sleep(900);
  { // a room whose TV hasn't spoken yet: its shape, never "nothing playing" or "the queue is empty"
    const w = await ctx.newPage(); await w.goto(`http://localhost:8765/party/?lang=en#QQ7QQ7.${SECRET}`); await sleep(700);
    check('what is still to come is not said to be nothing', (await w.locator('#queue .ghost').count()) === 4 && !/Nothing playing/.test(await w.locator('#npTitle').textContent()) && !/empty/.test(await w.locator('#queue').textContent())); await w.close();
  }
  check('joins and shows what plays', (await txt('#npTitle')) === 'Paper Lanterns' && (await p.locator('#dot.on').count()) === 1);
  // one broker loses the TV: still online
  tv(false, [A]); await sleep(200); check('one broker without the TV is not the TV gone', (await txt('#npEyebrow')) === 'NOW PLAYING');
  tv(false, [B]); await sleep(200); check('both without it: offline', (await txt('#npEyebrow')) === 'THE TV IS OFFLINE' && !(await vis('#skip')));
  // typing: the hits stand above the keyboard, what plays and the tabs out of their way
  await p.focus('#q'); await sleep(100); check('typing clears the page for the hits', !(await vis('#now')) && !(await vis('.tabs')) && (await vis('#q')));
  await p.evaluate(() => document.activeElement.blur()); await sleep(300); check('and gives it back', (await vis('#now')) && (await vis('.tabs')));
  // typing: the TV's own first, then the found
  await p.fill('#q', 'harb'); await sleep(100); check('typing shows the TV\'s own at once', (await p.locator('#results .row').count()) === 1);
  // add while away, then back
  await p.locator('#results .add').first().click(); await sleep(200); check('a song while away waits', said.every((m) => m.op !== 'add') && /offline/.test(await txt('#toast')));
  tv(true); await sleep(500); check('goes out when the TV is back', said.filter((m) => m.op === 'add').length === 1, JSON.stringify(said.map((m) => m.op)));
  check('and is taken', (await p.evaluate(() => localStorage.getItem('np_mine'))).includes('lllllllllll') && (await p.evaluate(() => localStorage.getItem('np_out'))).includes('"items":[]'));
  await p.fill('#q', 'harbo'); await sleep(900); check('typed words find songs', said.some((m) => m.op === 'search' && m.typed && m.q === 'harbo') && (await p.locator('#results .row').count()) === 3, String(await p.locator('#results .row').count()));
  // (a song that stays among the hits is the same row, not a new one at every letter)
  await p.evaluate(() => { document.querySelectorAll('#results .row').forEach((li) => { li.kept = true; }); }); await p.fill('#q', 'harbou'); await sleep(900);
  check('the hits that stay are not built anew', await p.evaluate(() => { const l = [...document.querySelectorAll('#results .row')]; return l.length === 3 && l.every((li) => li.kept); }));
  await p.fill('#q', 'zzzz'); await sleep(900); check('no answer is not "no results"', /YouTube didn/.test(await txt('#results')), await txt('#results'));
  await p.fill('#q', 'harbo'); await sleep(900);
  // a link in the search box goes to the TV as a link
  await p.fill('#q', 'https://youtu.be/ddddddddddd'); await sleep(200); const sl = said.filter((m) => m.op === 'link').length; await p.click('#results .go'); await sleep(300);
  check('a link in the search box is sent as one', said.filter((m) => m.op === 'link').length === sl + 1 && !said.some((m) => m.op === 'search' && /youtu/.test(m.q)));
  await p.fill('#q', 'harbo'); await sleep(900);
  // paused by the host: no skip; the TV picks: said, and its songs can be put in
  await state({ hold: true }); await sleep(150); check('no skip while the host has paused', !(await vis('#skip'))); await state({ hold: undefined });
  const q0 = S.q.slice(); await state({ q: [{ id: 'rrrrrrrrrrr', t: 'Radio One', c: 'Z', d: 200 }], tv: true }); await sleep(150);
  await p.evaluate(() => document.querySelector('button[data-pane="queue"]').click()); await sleep(200);
  check('the TV picks, your song goes first', /TV picks/.test(await txt('#queue .divider')) && (await p.locator('#queue .add').count()) === 1);
  const a0 = said.filter((m) => m.op === 'add').length; await p.click('#queue .add'); await sleep(300); check('a song of the radio is put in from the queue', said.filter((m) => m.op === 'add' && m.id === 'rrrrrrrrrrr').length === 1 && said.filter((m) => m.op === 'add').length === a0 + 1);
  await state({ q: q0, tv: undefined }); await p.evaluate(() => document.querySelector('button[data-pane="search"]').click()); await sleep(200);
  await p.fill('#q', 'harbo'); await sleep(900);
  // the TV silent: sent again by itself, then said
  silent = true; const n0 = said.filter((m) => m.op === 'add').length; await p.locator('#results .add:not(.done)').first().click(); await sleep(15600);
  check('an unanswered song is sent again', said.filter((m) => m.op === 'add').length === n0 + 1 + 1, String(said.filter((m) => m.op === 'add').length - n0));
  const twice = said.filter((m) => m.op === 'add').slice(-2); check('as the same ask', twice[0].a && twice[0].a === twice[1].a && twice[0].m !== twice[1].m);
  // reload with it unanswered: kept
  await p.reload(); await sleep(1500); check('kept through a reload', said.filter((m) => m.op === 'add').length === n0 + 3, String(said.filter((m) => m.op === 'add').length - n0));
  // taken the first time, and played since: told so, not put in again, nothing of it left waiting
  await tell('out/' + said.at(-1).g, { op: 'added', again: true, id: twice[0].id, a: twice[0].a, t: '', pos: -1 }); await sleep(200);
  check('one that has played already is let go', (await p.evaluate(() => localStorage.getItem('np_out'))).includes('"items":[]') && !(await p.evaluate(() => localStorage.getItem('np_mine'))).includes(twice[0].id));
  // host's phone
  silent = false; const g = said.at(-1).g; await tell('out/' + g, { op: 'host', on: true }); await sleep(200); check('the host\'s controls show', await vis('#host'));
  await p.click('#host [data-do="last"]'); await sleep(200); check('last round asked for', said.some((m) => m.op === 'host' && m.do === 'last')); await state({ last: true }); await sleep(200); check('and its banner', /Last round/.test(await txt('#lock')));
  await state({ ends: Date.now() + 3600000 }); await sleep(150); check('and about when it ends', /Ends about/.test(await txt('#lock')), await txt('#lock'));
  await state({ cl: true }); await sleep(150); check('or that no more songs go in', /No more songs/.test(await txt('#lock'))); await state({ last: undefined, cl: undefined, ends: undefined });
  await p.click('#host [data-do="louder"]'); await sleep(200); check('a volume the TV has says which way', (await txt('#volNow')) === '▲');
  await p.click('#hostMore'); await sleep(300); check('the host\'s whole panel opens', (await p.locator('#menuList button').count()) === 5);
  await tell('out/' + g, { op: 'room', sleep: -1, p: [] }); await sleep(200); check('a timer set to the song\'s end is said', /After this song/.test(await txt('#menuList')));
  await state({ vf: true }); await sleep(150); check('no volume where only the TV\'s own remote has it', !(await vis('#volNow'))); await state({ vf: undefined });
  await p.locator('#menuList button').nth(0).click(); await sleep(150); await p.locator('#menuList button').nth(1).click(); await sleep(150); check('the last round planned for an hour', said.some((m) => m.op === 'host' && m.do === 'lastat' && Number(m.id) > Date.now()));
  await state({ lastAt: Date.now() + 1800000 }); await sleep(150); check('and said when it is near', /Last round at/.test(await txt('#lock'))); await state({ lastAt: undefined });
  await p.click('#hostMore'); await sleep(200); await p.locator('#menuList button').nth(3).click(); await sleep(300); await p.locator('#menuList button', { hasText: 'Erik' }).click(); await sleep(150); await p.locator('#menuList .danger').click(); await sleep(150);
  check('a guest taken out from the host\'s phone', said.some((m) => m.op === 'host' && m.do === 'remove' && m.id === 'gerik')); await p.click('#menuClose'); await sleep(150);
  await tell('out/' + g, { op: 'note', k: 'cantplay', id: 'lllllllllll', t: 'Harbour Days', c: 'Ola Berg' }); await sleep(200); check('told a song can\'t play', (await vis('#newsFind')) && /Harbour Days/.test(await txt('#newsText')));
  await p.click('#newsFind'); await sleep(300); check('and another looked for', said.some((m) => m.op === 'search' && m.q === 'Ola Berg Harbour Days' && !m.typed));
  await p.click('button[data-pane="link"]'); await p.fill('#link', 'https://youtu.be/ddddddddddd'); await p.click('#linkForm button'); await sleep(400); check('a live link is refused in words', /live stream/.test(await txt('#toast')) && (await p.evaluate(() => JSON.parse(localStorage.getItem('np_out')).items.filter((x) => x.op === 'link').length)) === 0);
  // own songs together
  await state({ q: [{ id: 'eeeeeeeeeee', t: 'Tide', c: 'X', by: 'Moa', m: 1, d: 200 }, { id: 'fffffffffff', t: 'Glow', c: 'Y', by: 'Erik', m: 1, d: 200 }, { id: 'lllllllllll', t: 'Harbour Days', c: 'Ola Berg', by: 'Moa', m: 1, d: 200 }] });
  await p.evaluate(() => 0); await tell('out/' + g, { op: 'added', id: 'eeeeeeeeeee', t: 'Tide', pos: 1 }); await tell('out/' + g, { op: 'added', id: 'lllllllllll', t: 'Harbour Days', pos: 3 }); await sleep(300);
  await p.click('button[data-pane="queue"]'); await sleep(500); check('one\'s own at the top', (await p.locator('.yoursRow').count()) === 2); await p.click('.yoursRow .up'); await sleep(200); check('swap asked', said.some((m) => m.op === 'swap' && m.id === 'lllllllllll')); check('and the two change places at once', /Harbour Days/.test(await p.locator('.yoursRow').first().innerText()), await p.locator('.yoursRow').first().innerText());
  // (the old order said once more keeps the wish; the new one ends it)
  await state(); await sleep(150); check('and stay so on a word sent before', /Harbour Days/.test(await p.locator('.yoursRow').first().innerText()));
  { const was = S.q; await state({ q: [was[2], was[1], was[0]] }); await sleep(150); await state({ q: was }); await sleep(150); }
  // (done, and undone for four seconds)
  await p.click('.yoursHead button'); await sleep(200); check('take all back can be undone', (await vis('#undo')) && (await p.locator('#queue li.row.going').count()) === 2 && !said.some((m) => m.op === 'unqueueall'));
  await p.click('#undoBtn'); await sleep(200); check('and is', !(await vis('#undo')) && (await p.locator('#queue li.row.going').count()) === 0);
  await p.click('.yoursHead button'); await sleep(4300); check('take all back asked', said.filter((m) => m.op === 'unqueueall').length === 1);
  check('host takes out another\'s', (await p.locator('#queue .rm').count()) === 3, String(await p.locator('#queue .rm').count()));
  await p.locator('#queue li.row').nth(2).locator('.txt').click(); await sleep(150); await p.locator('#menuList button').first().click(); await sleep(150); check('the host puts a song next', said.some((m) => m.op === 'host' && m.do === 'first' && m.id === 'lllllllllll'));
  // what has played tonight: at the queue's foot, on a hit, asked about before it goes in again
  const at = Date.now() - 600000; await tell('past', { v: 1, songs: [{ id: 'bbbbbbbbbbb', t: 'Harbour Night', c: 'Ola Berg', by: 'Erik', at }, { id: 'aaaaaaaaaaa', t: 'Paper Lanterns', c: 'Mira Vale', at: Date.now() }] }, true); await sleep(250);
  check('played tonight stands under the queue', (await p.locator('#queue .past').count()) === 1 && /Harbour Night/.test(await txt('#queue .past')) && (await p.locator('#queue .past a').getAttribute('href')).endsWith('v=bbbbbbbbbbb'));
  await p.click('button[data-pane="search"]'); await p.fill('#q', ''); await p.fill('#q', 'harbo'); await sleep(900);
  const hit = p.locator('#results .row', { hasText: 'Harbour Night' }).first(); check('a hit says it has played', /Played \d/.test(await hit.textContent()), await hit.textContent());
  { const n = said.filter((m) => m.op === 'add').length; await p.evaluate(() => { window.confirm = (t) => { window.asked = t; return false; }; }); await hit.locator('.add').click(); await sleep(250);
    check('and is asked about first', said.filter((m) => m.op === 'add').length === n && /Harbour Night.*played at/.test(await p.evaluate(() => window.asked))); await p.evaluate(() => { window.confirm = () => true; }); }
  // the last round takes aside, and gives back
  const held = () => p.evaluate(() => localStorage.getItem('np_mine'));
  await tell('out/' + g, { op: 'note', k: 'nottonight', n: 1, ids: ['eeeeeeeeeee'] }); await sleep(200); check('songs past the last round are said', /one of your songs won/.test(await txt('#newsText')) && !(await held()).includes('eeeeeeeeeee'));
  await tell('out/' + g, { op: 'note', k: 'backin', n: 1, ids: ['eeeeeeeeeee'] }); await sleep(200); check('and come back with it called off', (await held()).includes('eeeeeeeeeee'));
  await tell('out/' + g, { op: 'note', k: 'other', id: 'eeeeeeeeeee', to: 'ggggggggggg', t: 'Tide' }); await sleep(200); check('another version is still one\'s own', (await held()).includes('ggggggggggg') && !(await held()).includes('eeeeeeeeeee'));
  // links: an hour's mix is asked about, a list's songs are to put in, a few near ones to pick from
  { const was = onSaid; let give = null; onSaid = async (m) => { if (m.op === 'link') { give(m); return; } await was(m); };
    const link = async (u, f) => { give = f; await p.click('button[data-pane="link"]'); await p.fill('#link', u); await p.click('#linkForm button'); await sleep(500); };
    const n = said.filter((m) => m.op === 'add').length;
    await link('https://youtu.be/hhhhhhhhhhh', (m) => tell('out/' + m.g, { op: 'note', k: 'long', id: 'hhhhhhhhhhh', t: 'Night Mix', c: 'Ola Berg', d: 4000, a: m.a }));
    check('the page says it can ask', said.filter((m) => m.op === 'link').at(-1).asks === true); check('a long link is put in once agreed to', said.filter((m) => m.op === 'add' && m.id === 'hhhhhhhhhhh').length === 1 && said.filter((m) => m.op === 'add').length === n + 1);
    const items = [{ id: 'iiiiiiiiiii', t: 'One', c: 'Mira Vale', d: 200 }, { id: 'jjjjjjjjjjj', t: 'Two', c: 'Mira Vale', d: 200 }];
    await link('https://open.spotify.com/playlist/37i9dQZF1DX', (m) => tell('out/' + m.g, { op: 'list', id: 'sp:37i9dQZF1DX', t: 'Harbour Days', items, miss: 3, a: m.a }));
    check('a playlist from Spotify opens as its songs', (await p.locator('#results .row').count()) === 2 && (await p.locator('#results .allRow').count()) === 1 && /3 aren/.test(await txt('#toast')), await txt('#toast'));
    await link('https://open.spotify.com/track/37i9dQZF1DX', (m) => tell('out/' + m.g, { op: 'list', id: 'sp:t', t: 'Harbour Days', items, pick: true, a: m.a }));
    check('near ones are to pick from', (await p.locator('#results .allRow').count()) === 0 && /Which one/.test(await txt('#results')), await txt('#results')); onSaid = was; }
  // a TV of the fourth kind: one's own song may always be skipped, a whole list is asked for until it is
  // heard, the host's words are answered, and a song's place comes with about when it plays
  { const was = onSaid, other = said.at(-1).g; let all = null, hosts = true;
    onSaid = async (m) => { const o = 'out/' + m.g; if (m.op === 'addall') { all?.(m); return; } if (m.op === 'host') { if (hosts && m.do !== 'room') await tell(o, { op: 'did', a: m.a, do: m.do, id: m.id }); return; } await was(m); };
    await tell('out/' + other, { op: 'host', on: false }); const np = S.np, q = S.q;
    await state({ v2: 4, rule: 'tv', np: { id: 'ggggggggggg', t: 'Tide', c: 'X', by: 'Moa', p: 1000, dur: 200000, pl: true } }); await sleep(200); check('one\'s own song may be skipped where only the TV skips', await vis('#skip'));
    await state({ np }); await sleep(200); check('another\'s may not', !(await vis('#skip')));
    const line = Array.from({ length: 6 }, (_, i) => ({ id: 'qqqqqqqqqq' + i, t: 'Song ' + i, c: 'Y', by: 'Erik', m: 1, d: 300 }));
    await state({ rule: 'any', q: line }); await tell('out/' + other, { op: 'added', id: 'kkkkkkkkkkk', t: 'Harbour Lights', pos: 6 }); await sleep(200); check('its place comes with when it plays', /Plays about \d\d?:\d\d.*6th in line: Harbour Lights/.test(await txt('#toast')), await txt('#toast'));
    const far = Array.from({ length: 40 }, (_, i) => ({ id: 'rrrrrrrrr' + String(i).padStart(2, '0'), t: 'Song ' + i, c: 'Y', by: 'Erik', m: 1, d: 200 }));
    await state({ q: far, qn: 61 }); await tell('out/' + other, { op: 'added', id: 'sssssssssss', t: 'Harbour Bells', pos: 61 }); await sleep(200); check('a song behind more than the TV names is taken all the same', /61st in line: Harbour Bells/.test(await txt('#toast')) && (await p.evaluate(() => localStorage.getItem('np_mine') || '')).includes('sssssssssss'), await txt('#toast'));
    await state({ q: [...line, { id: 'sssssssssss', t: 'Harbour Bells', c: 'Ola Berg', by: 'Moa', m: 1, d: 200 }], qn: undefined }); await p.click('button[data-pane="queue"]'); await sleep(200); const plays = await txt('#queue');
    await state({ np: { ...np, pl: false } }); await sleep(200); check('the hour it plays is not said while the music stands', /\d\d?:\d\d/.test(plays) && !/about \d\d?:\d\d/.test(await txt('#queue')), plays.slice(0, 200) + ' | ' + (await txt('#queue')).slice(0, 200)); await state({ np, q: line }); await p.click('button[data-pane="search"]');
    await state({ hold: true }); await tell('out/' + other, { op: 'added', id: 'kkkkkkkkkkk', t: 'Harbour Lights', pos: 6 }); await sleep(200); check('and says when the music stands paused', /paused at the TV/.test(await txt('#toast')), await txt('#toast')); await state({ hold: undefined, q });
    const items = Array.from({ length: 30 }, (_, i) => ({ id: 'mmmmmmmmm' + String(i).padStart(2, '0'), t: 'Two ' + i, c: 'Mira Vale', d: 200 }));
    await tell('out/' + other, { op: 'list', id: 'sp:long', t: 'Harbour Days', items, miss: 4, late: 6, all: 100 }); await sleep(300);
    check('a long list says how much of it came', /first 40 of 100.*4 aren.*6 couldn/.test(await txt('#toast')), await txt('#toast'));
    await p.click('#results .addAll'); await sleep(15700); const asked = said.filter((m) => m.op === 'addall');
    check('a whole list unanswered is asked for again, as the same ask', asked.length === 2 && asked[0].a && asked[0].a === asked[1].a && /Adding/.test(await txt('#results .addAll')), String(asked.length));
    await tell('out/' + other, { op: 'note', k: 'allin', a: asked[0].a, n: 25, left: 5, ids: [] }); await sleep(200); check('and is done once it is heard', /Add 5 more/.test(await txt('#results .addAll')) && (await p.evaluate(() => localStorage.getItem('np_out'))).includes('"items":[]'), await txt('#results .addAll'));
    all = (m) => tell('out/' + m.g, { op: 'note', k: 'lastone', a: m.a }); await p.click('#results .addAll'); await sleep(300); check('a list turned away gives its button back', !(await p.locator('#results .addAll').isDisabled()) && /one song each/.test(await txt('#toast')), await txt('#toast'));
    // two lists asked for: each button says what came of its own; and one asked for while the TV is away
    const lists = []; all = (m) => { lists.push(m); }; await p.click('#results .addAll'); await sleep(200); await tell('out/' + other, { op: 'list', id: 'sp:two', t: 'Night Songs', items: items.slice(0, 5) }); await sleep(300); await p.click('#results .addAll'); await sleep(300);
    await tell('out/' + other, { op: 'note', k: 'allin', a: lists[0].a, n: 5, left: 0, ids: [] }); await sleep(200); check('one list\'s answer is not the other\'s', lists.length === 2 && /Adding/.test(await txt('#results .addAll')), await txt('#results .addAll'));
    await tell('out/' + other, { op: 'note', k: 'slow', a: lists[1].a }); await sleep(200); check('and the other hears its own', /Add all 5/.test(await txt('#results .addAll')) && !(await p.locator('#results .addAll').isDisabled()), await txt('#results .addAll'));
    tv(false); await sleep(200); await p.click('#results .addAll'); await sleep(300); check('a list asked for while the TV is away waits for it', lists.length === 2 && /Waits for the TV/.test(await txt('#results .addAll')) && /goes out when/.test(await txt('#toast')), await txt('#results .addAll') + ' ' + await txt('#toast'));
    tv(true); await state(); await sleep(400); check('and goes once it is back', lists.length === 3 && /Adding/.test(await txt('#results .addAll')), lists.length + ' ' + await txt('#results .addAll')); await tell('out/' + other, { op: 'note', k: 'allin', a: lists[2]?.a, n: 5, left: 0, ids: [] }); await sleep(200);
    await tell('out/' + other, { op: 'host', on: true }); await sleep(200); await p.click('#hostMore'); await sleep(200); await p.locator('#menuList button').nth(2).click(); await sleep(150); await p.locator('#menuList button').nth(1).click(); await sleep(250);
    check('the host is told what came of it', /The music stops at \d/.test(await txt('#toast')), await txt('#toast'));
    hosts = false; await p.click('#hostMore'); await sleep(200); await p.locator('#menuList button').nth(1).click(); await sleep(7300); check('or that it never got there', /didn.t reach the TV/.test(await txt('#toast')), await txt('#toast'));
    await tell('out/' + other, { op: 'host', on: false }); await p.click('button[data-pane="search"]'); await p.fill('#q', 'ha'); await sleep(900); check('two letters are enough', said.some((m) => m.op === 'search' && m.typed && m.q === 'ha') && (await p.locator('#results .row').count()) === 3, String(await p.locator('#results .row').count()));
    await p.fill('#q', 'hax'); await sleep(60); check('the hits stand while the next are looked for', (await p.locator('#results.stale .row').count()) === 2, String(await p.locator('#results .row').count())); await sleep(900); check('and give way to them', (await p.locator('#results.stale').count()) === 0);
    await state({ v2: 2 }); onSaid = was; }
  // the phone sleeps, both sockets dropped, the party ended meanwhile
  A.down = B.down = true; A.drop(); B.drop(); await tell('state', { v: 1, ended: true, songs: [{ id: 'aaaaaaaaaaa', t: 'Paper Lanterns', c: 'Mira Vale', by: 'Erik' }, { id: 'lllllllllll', t: 'Harbour Days', c: 'Ola Berg', by: 'Moa' }] }, true); A.down = B.down = false; await sleep(3000);
  check('the end reaches a phone that slept', (await vis('#over')) && (await p.locator('#overList li').count()) === 2 && /one of them yours/.test(await txt('#overLine')), await txt('#overLine'));
  await p.reload(); await sleep(500); check('the songs are still there after a reload', (await vis('#over')) && (await p.locator('#overList li').count()) === 2 && /one of them yours/.test(await txt('#overLine')), await txt('#overLine'));
  check('the night opens as one playlist', (await p.locator('#overAll a').getAttribute('href')).endsWith('video_ids=aaaaaaaaaaa,lllllllllll'), await p.locator('#overAll a').getAttribute('href'));
  await p.click('#overNew'); await sleep(200); check('and on to another', await vis('#join'));
  await p.reload(); await sleep(400); check('which lets the songs go', (await vis('#join')) && !(await vis('#over')));
  // shared from another app with no party kept: waits for the code
  await p.goto('about:blank'); await p.goto('http://localhost:8765/party/?lang=en&url=https%3A%2F%2Fyoutu.be%2Fddddddddddd'); await sleep(400);
  check('a song shared with no party waits', (await vis('#join')) && /you shared/.test(await txt('#joinNote')), await txt('#joinNote'));
  { const n = said.filter((m) => m.op === 'link').length; await tell('state', S, true); await p.fill('#code', CODE); await p.fill('#name', 'Moa'); await p.press('#name', 'Enter'); await sleep(2200); check('and goes once the code is in', said.filter((m) => m.op === 'link').length === n + 1, await txt('#joinNote')); }
  check('every ask says when it was said', said.every((m) => Math.abs(parseInt(m.m.split('.')[0], 36) - Date.now()) < 120000));
  // a TV from before all this: no ids sent back, a song and a link still settle
  onSaid = async (m) => { const g = 'out/' + m.g; if (m.op === 'search') await tell(g, { op: 'results', r: m.r, items: find }); if (m.op === 'add') await tell(g, { op: 'added', id: m.id, t: m.t, pos: 1 }); if (m.op === 'link') await tell(g, { op: 'note', k: 'missing', text: 'none' }); };
  delete S.v2; delete S.last; await tell('state', S, true); await p.goto('about:blank'); await p.goto(`http://localhost:8765/party/?lang=en#${CODE}.${SECRET}`); await sleep(900);
  await p.fill('#q', 'harb'); await p.press('#q', 'Enter'); await sleep(500); await p.locator('#results .add').last().click(); await sleep(300);
  await p.click('button[data-pane="link"]'); await p.fill('#link', 'https://youtu.be/ddddddddddd'); await p.click('#linkForm button'); await sleep(300);
  check('an older TV\'s answers settle both', (await p.evaluate(() => localStorage.getItem('np_out'))).includes('"items":[]'), await p.evaluate(() => localStorage.getItem('np_out')));
  // a phone taken out of a pocket: what became of its songs, once, and which ones are its own
  { const g = 'out/' + said.at(-1).g, words = [{ k: 'skipped', t: 'Harbour Days', id: 'lllllllllll', w: 'w1' }, { k: 'nottonight', ids: ['ggggggggggg'], n: 1, w: 'w2' }, { k: 'backin', ids: ['ggggggggggg'], w: 'w3' }, { k: 'cantplay', t: 'Night Ferry', c: 'Ola Berg', id: 'mmmmmmmmmmm', w: 'w4' }];
    await state({ v2: 5, rule: 'any', np: { id: 'aaaaaaaaaaa', t: 'Paper Lanterns', c: 'Mira Vale', p: 1000, dur: 200000, pl: true }, q: [{ id: 'eeeeeeeeeee', t: 'Tide', c: 'X', by: 'Moa', m: 1, d: 200 }, { id: 'zzzzzzzzzzz', t: 'Ola Berg - Glow (Official Video)', c: 'OlaBergVEVO', by: 'Erik', m: 1, d: 200 }] });
    await tell(g, { op: 'welcome', n: 'Moa', own: ['eeeeeeeeeee'], w: words }); await sleep(300);
    const told = await txt('#newsText'); check('what a phone in a pocket missed is told', /in your pocket/.test(told) && /Harbour Days/.test(told) && /Night Ferry/.test(told) && told.split('\n').length === 3 && (await vis('#newsFind')), told);
    await p.click('#newsClose'); await tell(g, { op: 'welcome', n: 'Moa', own: [], w: words }); await sleep(300); check('and told once', !(await vis('#news')));
    await p.click('button[data-pane="queue"]'); await sleep(200); check('its songs are its own again', (await p.locator('#queue li.mine').count()) === 1);
    // one song in two uploads is one song, and whose it is stands on it; another take of it is another
    const glows = [{ id: 'yyyyyyyyyyy', t: 'Glow', c: 'Ola Berg' }, { id: 'xxxxxxxxxxx', t: 'Glow (Live in Oslo)', c: 'Ola Berg' }, { id: 'wwwwwwwwwww', t: 'Glow', c: 'Mira Vale' }, { id: 'vvvvvvvvvvv', t: 'Glow (Official Live Video)', c: 'Ola Berg' }];
    onSaid = async (m) => { if (m.op === 'search') await tell('out/' + m.g, { op: 'results', r: m.r, items: glows }); };
    await p.click('button[data-pane="search"]'); await p.fill('#q', 'glow'); await p.press('#q', 'Enter'); await sleep(900);
    const marks = await p.evaluate(() => [...document.querySelectorAll('#results li.row')].map((li) => li.querySelector('.inq')?.textContent || ''));
    check('the same song in another upload is known', marks[0] === 'Erik · 2nd in line' && marks.length === 4 && !marks[1] && !marks[2] && !marks[3], marks.join('|'));
    await p.click('button[data-pane="queue"]'); await sleep(200);
    // (one known only by what a phone called it takes no other's place)
    await state({ q: S.q.map((x) => (x.by === 'Erik' ? { ...x, u: 1 } : x)) }); await p.click('button[data-pane="search"]'); await sleep(300);
    check('a song named by a phone hides no other', !(await p.evaluate(() => document.querySelector('#results li.row .inq')?.textContent || '')));
    await p.click('button[data-pane="queue"]'); await state({ sla: true }); await sleep(200);
    check('after the album: said, and no times', /after this album/.test(await txt('#lock')) && !/Plays/.test(await txt('#queue li.mine')), await txt('#lock')); await state({ sla: undefined });
    // the host's sleep timer: said, and no time promised past it
    await state({ sl: Date.now() + 5 * 60000 }); await sleep(200); check('the sleep timer is told', /The music stops at/.test(await txt('#lock')), await txt('#lock'));
    await state({ sl: Date.now() + 60000 }); await sleep(200); check('no time past it', !/Plays/.test(await txt('#queue li.mine')), await txt('#queue li.mine'));
    await state({ sl: undefined, slo: true, np: { ...S.np, pl: false } }); await sleep(200); check('and whose doing the silence is', /timer stopped/.test(await txt('#lock')), await txt('#lock'));
    // the last round: one who wants no more says so
    // what is pressed shows at the press, and is put back when the TV says no
    { const q2 = S.q; await state({ slo: undefined, gp: 1, np: { ...S.np, pl: true } }); await sleep(150);
      const playing = () => p.evaluate(() => document.querySelector('.now').classList.contains('playing'));
      await p.click('#pp'); await sleep(60); check('pause shows at the press', !(await playing()) && said.at(-1).op === 'pause');
      await state(); await sleep(120); check('and stands through a word sent before it', !(await playing()));
      await tell('out/' + said.at(-1).g, { op: 'note', k: 'behind' }); await sleep(120); check('refused, it plays again', await playing());
      await p.click('#skip'); await sleep(60); check('skip shows the next at the press', /Tide/.test(await txt('.now')) && !/Tide/.test(await txt('#queue')), await txt('.now'));
      await tell('out/' + said.at(-1).g, { op: 'note', k: 'nothingnext' }); await sleep(120); check('refused, the song is back', /Paper Lanterns/.test(await txt('.now')) && /Tide/.test(await txt('#queue')), await txt('.now'));
      await p.click('#skip'); await sleep(7300); check('no answer puts it back too', /Paper Lanterns/.test(await txt('.now')), await txt('.now'));
      await state({ gp: undefined, np: { ...S.np, p: 9000 }, q: q2 }); }
    await state({ slo: undefined, last: true, q: [], np: { ...S.np, pl: true } }); await sleep(200); check('the last round can be passed on', await vis('#pass')); await p.click('#pass'); await sleep(200); check('and is', said.at(-1).op === 'done' && !(await vis('#pass')));
    await state({ last: undefined }); }
  // gone home with songs still waiting: they are asked about, and go along
  await state({ v2: 4, q: [{ id: 'lllllllllll', t: 'Harbour Days', c: 'Ola Berg', by: 'Moa', m: 1, d: 200 }] }); await tell('out/' + said.at(-1).g, { op: 'added', id: 'lllllllllll', t: 'Harbour Days', pos: 1 }); await sleep(300);
  await p.click('#roomPill'); await sleep(200); await p.click('#inLeave'); await sleep(200); await state(); await sleep(200); check('and the question stands as the room speaks', await vis('#menu')); check('leaving asks about the songs that wait', /One of your songs/.test(await txt('#menuSub')) && !(await vis('#invite')), await txt('#menuSub'));
  { const n = said.length; await p.locator('#menuList .danger').click(); await sleep(700); check('and takes them along', said.slice(n).map((m) => m.op).join() === 'unqueueall,bye' && (await vis('#join')), said.slice(n).map((m) => m.op).join()); } await state({ v2: undefined });
  // a new code for the same party
  await tell('state', S, true); await p.goto('about:blank'); await p.goto(`http://localhost:8765/party/?lang=en#${CODE}.${SECRET}`); await sleep(900); await tell('state', { v: 1, ended: true, moved: true }, true); await sleep(300);
  check('a new code is said as that', (await vis('#join')) && /new code/.test(await txt('#joinNote')) && (await p.inputValue('#code')) === '', await txt('#joinNote') + ' ' + await p.inputValue('#code'));
  // yesterday's party, its TV gone without ending it: its songs, not "offline" for days
  onSaid = () => {}; await p.goto('about:blank'); tv(false); await tell('state', { ...S, ts: Date.now() - 20 * 3600000 }, true); await p.goto(`http://localhost:8765/party/?lang=en#${CODE}.${SECRET}`); await sleep(4900);
  check('last night is shown as over', (await vis('#over')) && (await p.locator('#overList li').count()) === 2, await txt('#npEyebrow'));
  // a TV that never answers
  onSaid = () => {}; A.kept.clear(); B.kept.clear(); await p.goto('about:blank'); await tell('state', S, true); await p.goto(`http://localhost:8765/party/?lang=en#${CODE}.${SECRET}`); await sleep(6800); check('a TV that is off reads as off', (await txt('#npEyebrow')) === 'THE TV IS OFFLINE' && (await p.locator('#now.playing').count()) === 0, await txt('#npEyebrow'));
  check('every ask signed by the phone\'s own key', unsigned.length === 0 && keys.size === 1, unsigned.join(','));
  console.log(`${ok} ok, ${bad} failed`, errs.length ? 'page errors: ' + errs.join(' | ') : ''); await b.close();
})();
