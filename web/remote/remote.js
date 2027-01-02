/* Neon Remote: the phone as the Neon Tokyo TV's remote.
 *
 * Two homes, one file:
 *  - On the TV (http://<tv>:8765/) it is the remote itself: it talks to the TV's small server
 *    (app/…/remote_input/phone/PhoneRemoteServer.kt), with a key from the QR code or the code.
 *  - In Neon Tokyo Web (https://…/remote/) it can't reach the TV (browsers keep https pages away
 *    from http addresses on the home network), so it remembers your TVs and opens their remote.
 */
(() => {
  'use strict';

  const KEY = 'nt.remote.key';
  const TVS = 'nt.remote.tvs';
  const RECENT = 'nt.remote.recent';
  const WHERE = 'nt.remote.where';
  const APPS = 'nt.remote.apps';
  const PORT = 8765;

  const $ = (sel, root = document) => root.querySelector(sel);
  const app = $('#app');
  // Neon Tokyo OS: the box's own night instead of the app's dusk, from the first frame once known
  const OS_LOOK = 'nt.remote.os';
  try { if (localStorage.getItem(OS_LOOK) === '1') document.documentElement.classList.add('os'); } catch { /* private mode */ }
  const isOs = () => document.documentElement.classList.contains('os');
  /**
   * Neon Tokyo OS: the page is lit by the Home that is on the TV. The box says its light (three
   * numbers a colour) with its state; none is the Deep Blue the page is made in. Kept, so the next
   * opening wears it from the first frame; another Home's light comes on under the old one.
   */
  const LIGHT = 'nt.remote.light';
  const LIGHTS = { lit: '--lit', other: '--lit2', night: '--night', deep: '--deep' };
  let worn = '';
  const wears = (look, first) => {
    const three = (v) => /^\d{1,3},\d{1,3},\d{1,3}$/.test(v || '');
    const good = look && Object.keys(LIGHTS).every((k) => three(look[k])) ? look : null;
    const now = good ? Object.keys(LIGHTS).map((k) => good[k]).join(';') : '';
    if (now === worn) return;
    worn = now;
    const root = document.documentElement;
    const glow = document.querySelector('.glow');
    if (!first && glow) {
      const old = glow.cloneNode();
      for (const v of Object.values(LIGHTS)) old.style.setProperty(v, getComputedStyle(root).getPropertyValue(v));
      old.classList.add('leaving');
      old.addEventListener('animationend', () => old.remove());
      glow.after(old);
    }
    for (const [k, v] of Object.entries(LIGHTS)) good ? root.style.setProperty(v, good[k]) : root.style.removeProperty(v);
    document.querySelector('meta[name=theme-color]')?.setAttribute('content', `rgb(${good ? good.night : '5,10,26'})`);
    try { good ? localStorage.setItem(LIGHT, JSON.stringify(good)) : localStorage.removeItem(LIGHT); } catch { /* private mode */ }
  };
  if (isOs()) try { wears(JSON.parse(localStorage.getItem(LIGHT) || 'null'), true); } catch { /* private mode */ }
  const osLook = (on) => {
    document.documentElement.classList.toggle('os', on);
    if (on && !worn) document.querySelector('meta[name=theme-color]')?.setAttribute('content', 'rgb(5,10,26)');
    try { localStorage.setItem(OS_LOOK, on ? '1' : '0'); } catch { /* private mode */ }
  };
  const store = {
    get(k, d) { try { const v = localStorage.getItem(k); return v == null ? d : JSON.parse(v); } catch { return d; } },
    set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch { /* private mode */ } },
  };
  const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  // ---------- Icons ----------
  const I = {
    up: '<path d="M6 15l6-6 6 6"/>', down: '<path d="M6 9l6 6 6-6"/>', left: '<path d="M15 6l-6 6 6 6"/>', right: '<path d="M9 6l6 6-6 6"/>',
    back: '<path d="M9 14L4 9l5-5"/><path d="M4 9h10.5a5.5 5.5 0 010 11H11"/>',
    home: '<path d="M4 11l8-7 8 7"/><path d="M6 9.5V20h12V9.5"/>',
    play: '<path d="M7 5l11 7-11 7z" fill="currentColor" stroke="none"/>',
    playpause: '<path d="M4 5.5l8 6.5-8 6.5z" fill="currentColor" stroke="none"/><path d="M15.5 6v12M20 6v12" stroke-width="2.4"/>',
    mic: '<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5.5 11a6.5 6.5 0 0013 0M12 17.5V21"/>',
    kbd: '<rect x="2.5" y="6" width="19" height="12" rx="2.5"/><path d="M6 10h.01M9.5 10h.01M13 10h.01M16.5 10h.01M6.5 14h11"/>',
    volup: '<path d="M4 9.5h3.5L12 5v14l-4.5-4.5H4z"/><path d="M16 9a4 4 0 010 6M18.5 6.5a7.5 7.5 0 010 11"/>',
    voldown: '<path d="M4 9.5h3.5L12 5v14l-4.5-4.5H4z"/><path d="M16 9a4 4 0 010 6"/>',
    mute: '<path d="M4 9.5h3.5L12 5v14l-4.5-4.5H4z"/><path d="M16 9.5l5 5M21 9.5l-5 5"/>',
    control: '<rect x="3.5" y="3.5" width="7" height="7" rx="3.5"/><rect x="13.5" y="3.5" width="7" height="7" rx="2"/><rect x="3.5" y="13.5" width="7" height="7" rx="2"/><rect x="13.5" y="13.5" width="7" height="7" rx="3.5"/>',
    power: '<path d="M12 3v8"/><path d="M6.4 6.6a8 8 0 1011.2 0"/>',
    rewind: '<path d="M11 6l-7 6 7 6zM20 6l-7 6 7 6z" fill="currentColor" stroke="none"/>',
    prev: '<path d="M18 6l-9 6 9 6z" fill="currentColor" stroke="none"/><path d="M6.5 6v12" stroke-width="2.4"/>',
    next: '<path d="M6 6l9 6-9 6z" fill="currentColor" stroke="none"/><path d="M17.5 6v12" stroke-width="2.4"/>',
    back10: '<path d="M4.5 12a7.5 7.5 0 107.5-7.5H9"/><path d="M11 2l-2.5 2.5L11 7"/><text x="12" y="15.4" font-size="7.4" text-anchor="middle" fill="currentColor" stroke="none" font-family="inherit">10</text>',
    fwd10: '<path d="M19.5 12A7.5 7.5 0 1112 4.5h3"/><path d="M13 2l2.5 2.5L13 7"/><text x="12" y="15.4" font-size="7.4" text-anchor="middle" fill="currentColor" stroke="none" font-family="inherit">10</text>',
    forward: '<path d="M13 6l7 6-7 6zM4 6l7 6-7 6z" fill="currentColor" stroke="none"/>',
    remote: '<rect x="7" y="2.5" width="10" height="19" rx="5"/><circle cx="12" cy="8" r="2.2"/><path d="M12 14v.01M12 17v.01"/>',
    search: '<circle cx="11" cy="11" r="6.5"/><path d="M20 20l-4.2-4.2"/>',
    apps: '<rect x="3.5" y="3.5" width="7" height="7" rx="2"/><rect x="13.5" y="3.5" width="7" height="7" rx="2"/><rect x="3.5" y="13.5" width="7" height="7" rx="2"/><rect x="13.5" y="13.5" width="7" height="7" rx="2"/>',
    close: '<path d="M6 6l12 12M18 6L6 18"/>',
    moon: '<path d="M19.5 14.2A8 8 0 019.8 4.5a8 8 0 109.7 9.7z"/>',
    clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
    warn: '<path d="M12 4l9 16H3z"/><path d="M12 10v4.5M12 17.5v.01"/>',
    tv: '<rect x="2.5" y="4.5" width="19" height="13" rx="2.5"/><path d="M8 21h8"/>',
    // (a bell: a programme still to come, "Remind me")
    bell: '<path d="M6.2 16.5V11a5.8 5.8 0 0111.6 0v5.5l1.7 2H4.5z"/><path d="M10 21.2h4"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    send: '<path d="M5 12h13M13 6l6 6-6 6"/>',
    eye: '<path d="M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3"/>',
    eyeoff: '<path d="M4 4l16 16M9.9 5.7A10 10 0 0 1 12 5.5c6 0 9.5 6.5 9.5 6.5a17 17 0 0 1-3 3.9M6.3 7.6A17 17 0 0 0 2.5 12s3.5 6.5 9.5 6.5a9.7 9.7 0 0 0 4.4-1M9.9 9.9a3 3 0 0 0 4.2 4.2"/>',
    // (two film cards being swiped, a heart on the front one, the back one tucked behind it: at
    // 18 px the old popcorn tub read as a bin, round 53)
    // (a print with its white foot, one more behind it: a picture for the TV's wall)
    print: '<rect x="4" y="4.5" width="12.5" height="15" rx="1.8"/><path d="M4.2 15.2h12.1"/><path d="M6.3 13l2.6-3.2 2 2.2 1.2-1.3 2.2 2.3"/><path d="M19.2 7.2l1.3.4a1.4 1.4 0 01.9 1.7l-2.7 9.2"/>',
    popcorn: '<path d="M10.2 5H5.6a2 2 0 00-2 2v9.6a2 2 0 002 2h3.2" transform="rotate(-9 8.3 11.8)"/><rect x="10.4" y="5.4" width="10" height="14" rx="2.2" transform="rotate(7 15.4 12.4)"/><path d="M15.4 15.4l-2.5-2.4a1.6 1.6 0 012.5-1.9 1.6 1.6 0 012.5 1.9z" fill="currentColor" stroke="none" transform="rotate(7 15.4 12.4)"/>',
    // (a game pad: the games line of the phone's search)
    gamepad: '<path d="M7.5 8h9a4.5 4.5 0 014.4 5.5l-.8 3.4a2.2 2.2 0 01-3.8.9L14.5 15h-5l-1.8 2.8a2.2 2.2 0 01-3.8-.9l-.8-3.4A4.5 4.5 0 017.5 8z"/><path d="M8 10.5v3M6.5 12h3"/><path d="M15.5 11.2h.01M17.2 12.8h.01"/>',
    // (a screen with the waves of a phone casting to it: "Share my screen")
    cast: '<path d="M3.5 8V6.5a2 2 0 012-2h13a2 2 0 012 2v11a2 2 0 01-2 2H13"/><path d="M3.5 12.5a7 7 0 017 7M3.5 16a3.5 3.5 0 013.5 3.5"/><circle cx="3.9" cy="19.2" r="1" fill="currentColor" stroke="none"/>',
    // (two phones, the back one tucked behind: "Another phone")
    phones: '<rect x="9.5" y="3" width="9" height="16" rx="2.4"/><path d="M7 6.2H6.6A2.1 2.1 0 004.5 8.3v10.6A2.1 2.1 0 006.6 21h6.2a2.1 2.1 0 002-1.6"/><path d="M13 16h2"/>',
    // (headphones: the TV's sound along on this phone)
    along: '<path d="M4 14.5v-2a8 8 0 0116 0v2"/><rect x="3" y="13.5" width="4.6" height="7" rx="2.1"/><rect x="16.4" y="13.5" width="4.6" height="7" rx="2.1"/>',
    // (a phone's lock screen with the card on it)
    lock: '<rect x="6" y="2.5" width="12" height="19" rx="2.8"/><path d="M10.2 5.6h3.6"/><rect x="8.4" y="11" width="7.2" height="6.6" rx="1.5" fill="currentColor" stroke="none"/>',
    pause: '<path d="M8 5.5v13M16 5.5v13" stroke-width="3.4"/>',
    paste: '<path d="M9 5H7.500A2 2 0 005.500 7v12a2 2 0 002 2h9a2 2 0 002-2V7a2 2 0 00-2-2H15"/><rect x="9" y="3" width="6" height="4" rx="1.4"/><path d="M12 10.500v6M9.500 14.200l2.500 2.500 2.500-2.500"/>',
    copy: '<rect x="8" y="8" width="12" height="12" rx="2.5" fill="none" stroke="currentColor" stroke-width="1.8"/><path d="M16 8V6.5A2.5 2.5 0 0 0 13.5 4h-7A2.5 2.5 0 0 0 4 6.5v7A2.5 2.5 0 0 0 6.5 16H8" fill="none" stroke="currentColor" stroke-width="1.8"/>',
  };
  const svg = (name) => `<svg viewBox="0 0 24 24" aria-hidden="true">${I[name] || ''}</svg>`;

  // ---------- Haptics ----------
  // iOS 18 Safari ticks when a switch flips (no vibrate API there); elsewhere the vibrate API
  const hapticBox = $('#haptic');
  const haptic = (strong) => {
    try {
      if (navigator.vibrate) { navigator.vibrate(strong ? 18 : 8); return; }
      hapticBox?.click();
    } catch { /* fine without */ }
  };

  let toastTimer = 0;
  const toast = (text, warn = false, ms = 2200) => {
    let el = $('.toast');
    if (!el) { el = document.createElement('div'); el.className = 'toast'; el.setAttribute('role', 'status'); document.body.append(el); }
    el.textContent = text;
    el.classList.toggle('warn', warn);
    // (over an open sheet the toast sits just above it, not on its title)
    const sheet = $('.sheet.on');
    el.style.bottom = sheet ? `${Math.round(innerHeight - sheet.offsetTop + 12)}px` : '';
    requestAnimationFrame(() => el.classList.add('on'));
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('on'), ms);
  };

  // ---------- Where we are ----------
  const onTv = location.protocol === 'http:' && !/github\.io$/.test(location.hostname);
  if (onTv) tvRemote(); else launcher();

  // =====================================================================
  // In Neon Tokyo Web: remember the TVs and open their remote
  // =====================================================================
  function launcher() {
    const tvs = store.get(TVS, []);
    // Shared to Neon Tokyo from Android's share menu (the installed web app's share target): the
    // link goes on to the TV, which opens it where it belongs (Neon Tokyo OS boxes)
    const sp = new URLSearchParams(location.search);
    const shared = (sp.get('url') || sp.get('text') || sp.get('title') || '').trim().slice(0, 500);
    const hashTv = new URLSearchParams(location.hash.slice(1)).get('tv');
    if (hashTv) { remember(hashTv); open(hashTv); return; }
    if (shared && tvs.length === 1) { open(tvs[0].host); return; }

    function remember(host, name) {
      const list = store.get(TVS, []).filter((t) => t.host !== host);
      list.unshift({ host, name: name || 'TV', at: Date.now() });
      store.set(TVS, list.slice(0, 6));
    }
    function open(host, pin) {
      const h = new URLSearchParams();
      if (pin) h.set('pin', pin);
      if (shared) h.set('send', shared);
      const url = `http://${host}/${h.toString() ? `#${h.toString()}` : ''}`;
      location.href = url;
    }

    app.innerHTML = `
      <div class="top"><div class="who"><h1>Neon Remote</h1><div class="now">Your phone as the TV's remote</div></div>
        <a class="round" href="../" aria-label="Back to Neon Tokyo">${svg('close')}</a></div>
      <div class="center" style="justify-content:flex-start;padding-top:12px;overflow-y:auto">
        ${shared ? `<p class="say" style="margin:0 4px 6px">${tvs.length ? 'Send it to which TV?' : 'Add your TV, and what you shared goes to it.'}</p>` : ''}
        ${tvs.length ? `<div class="section">Your TVs</div><div class="list" style="gap:10px">${tvs.map((t) => `
          <button class="tv-row" data-host="${esc(t.host)}">${svg('tv')}<span class="who"><b>${esc(t.name)}</b><small>${esc(t.host)}</small></span>${svg('right')}</button>`).join('')}</div>` : ''}
        <div class="card">
          <h2 style="font-size:20px">${tvs.length ? 'Add another TV' : 'Connect to your TV'}</h2>
          <ol class="steps">
            <li>On the TV: <b>Neon Tokyo › Settings › Personalization › Phone remote › Show the code</b>.</li>
            <li>Easiest: scan the QR code with the iPhone's <b>Camera</b>. Done.</li>
            <li>Or type the TV's address and the four-digit code here.</li>
          </ol>
          <div class="field"><input id="host" inputmode="decimal" autocomplete="off" placeholder="192.168.1.20" aria-label="TV address"></div>
          <div class="field"><input id="pin" inputmode="numeric" maxlength="4" autocomplete="one-time-code" placeholder="Code on the TV" aria-label="Code"><button class="go" id="add" disabled>Connect</button></div>
          <p class="say">Phone and TV need to be on the same Wi-Fi. The remote opens from the TV itself, so it is quick and nothing goes over the internet.</p>
        </div>
      </div>`;

    app.querySelectorAll('.tv-row').forEach((b) => b.addEventListener('click', () => { haptic(); open(b.dataset.host); }));
    const host = $('#host'), pin = $('#pin'), add = $('#add');
    const norm = () => {
      let h = host.value.trim().replace(/^https?:\/\//, '').replace(/\/.*$/, '');
      if (!h) return '';
      if (!/:\d+$/.test(h)) h += `:${PORT}`;
      return h;
    };
    const ok = () => { add.disabled = !/^[\w.-]+:\d+$/.test(norm()) || !/^\d{4}$/.test(pin.value.trim()); };
    host.addEventListener('input', ok);
    pin.addEventListener('input', ok);
    if (!tvs.length) host.value = '192.168.1.';
    add.addEventListener('click', () => { const h = norm(); remember(h); haptic(true); open(h, pin.value.trim()); });
    pin.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !add.disabled) add.click(); });
  }

  // =====================================================================
  // On the TV: the remote
  // =====================================================================
  function tvRemote() {
    let key = '';
    const hash = new URLSearchParams(location.hash.slice(1));
    key = hash.get('k') || store.get(KEY, '') || '';
    const pinFromWeb = hash.get('pin');
    // Neon Tokyo OS: a guest's code for tonight: it rings at the TV, and someone there lets this phone in
    const guestWord = (hash.get('g') || '').slice(0, 40);
    // Something shared to the web app on its way to this TV (see launcher()); taken once
    const sharedText = (hash.get('send') || '').trim();
    // Neon Tokyo OS: the lock screen's card opened this on the pad or the keyboard (phone/, the apps)
    let wanted = hash.get('open') || '';
    // The Neon Remote app around this page, when there is one: what was copied on the phone, and its card
    const phoneApp = window.neonApp || null;
    if (phoneApp) document.documentElement.classList.add('inapp');

    // The key stays in the address: a home-screen remote on iOS starts with its own empty storage
    const keepKey = (k) => {
      key = k;
      store.set(KEY, k);
      history.replaceState(null, '', `${location.pathname}#k=${encodeURIComponent(k)}`);
    };

    // This phone's own word, so the TV gives it the same colour each time it comes
    let who = store.get('nt.who', '');
    if (!/^[a-z0-9]{16}$/.test(who)) { who = [...crypto.getRandomValues(new Uint8Array(16))].map((b) => (b % 36).toString(36)).join(''); store.set('nt.who', who); }

    const api = async (path, body) => {
      const res = await fetch(`/api/${path}`, {
        method: body ? 'POST' : 'GET',
        headers: { 'X-Neon-Key': key, ...(body ? { 'Content-Type': 'application/json' } : {}) },
        body: body ? JSON.stringify(body) : undefined,
        cache: 'no-store',
      });
      if (res.status === 401) { if (wasGuest()) over(); else pair(); throw new Error('pair'); }
      return res.json();
    };

    (async () => {
      if (pinFromWeb) {
        const k = await tryPin(pinFromWeb);
        if (!k) { pair('That code didn’t work. Show the code on the TV again.'); return; }
      }
      try {
        const hello = await (await fetch('/api/hello', { headers: { 'X-Neon-Key': key, 'X-Who': who }, cache: 'no-store' })).json();
        osLook(!!hello.os);
        if (!hello.paired) { if (guestWord) door(hello); else if (wasGuest()) over(hello.name); else pair(); return; }
        keepKey(key);
        remote(hello);
        toName(hello);
      } catch (e) {
        console.warn('remote', e);
        offline();
      }
    })();

    async function tryPin(code) {
      try {
        const res = await fetch('/api/pair', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ pin: code }) });
        if (!res.ok) return null;
        const { k } = await res.json();
        keepKey(k);
        return k;
      } catch { return null; }
    }

    // Neon Tokyo OS: from the box's IP to its name (neontokyo.local), once the phone can reach it:
    // the router may hand the box another IP after a power cut, and a remote saved to the Home
    // Screen from the name still finds it (fc4). Only from a page in a tab, before the first key.
    function toName(hello) {
      const name = hello.local;
      // (kept for the offline page: an address the box no longer has can still find its name)
      if (name) try { localStorage.setItem('nt.local', name); } catch { /* private mode */ }
      if (!name || !/^\d+\.\d+\.\d+\.\d+$/.test(location.hostname)) return;
      // (a remote on the Home Screen made at the box's address can't move: it stops working if
      // the router gives the box a new one, so it says how to make it again by the name, fc5)
      if (navigator.standalone || matchMedia('(display-mode: standalone)').matches) {
        let told = 0;
        try { told = Number(localStorage.getItem('nt.namehint') || 0); } catch { /* private mode */ }
        if (Date.now() - told < 7 * 86_400_000) return;
        const probe = new Image();
        const gone = setTimeout(() => { probe.src = ''; }, 2500);
        probe.onload = () => {
          clearTimeout(gone);
          if ($('#banner').innerHTML) return;
          $('#banner').innerHTML = `<div class="banner name-hint">${svg('remote')}<div>This remote finds the TV by its address, which can change. In Safari, open <b>${esc(name)}</b> and add it to the Home Screen again: that one always finds the TV. <button id="ban-x">OK</button></div></div>`;
          $('#ban-x').addEventListener('click', () => {
            $('#banner').innerHTML = '';
            try { localStorage.setItem('nt.namehint', String(Date.now())); } catch { /* private mode */ }
          });
        };
        probe.src = `http://${name}/icons/favicon-32.png?probe=${Date.now()}`;
        return;
      }
      if (sessionStorage.getItem('nt.toname') === name) return;
      sessionStorage.setItem('nt.toname', name);
      // (asked again 10 s on when the name didn't answer at first: a phone can take a moment to
      // learn a .local name, fc5; never once a key is pressed)
      probeName(name, 2500, () => !window.ntTouched).then((ok) => { if (!ok) setTimeout(() => probeName(name, 2500, () => !window.ntTouched), 7500); });
    }

    /** Whether the box answers at [name] within [ms]: then the page goes there (when [still] says so). */
    function probeName(name, ms, still = () => true) {
      return new Promise((done) => {
        const probe = new Image();
        const gone = setTimeout(() => { probe.src = ''; done(false); }, ms);
        probe.onload = () => {
          clearTimeout(gone);
          if (!still()) { done(false); return; }
          done(true);
          location.replace(`http://${name}${location.pathname}#k=${encodeURIComponent(key)}`);
        };
        probe.onerror = () => { clearTimeout(gone); done(false); };
        probe.src = `http://${name}/icons/favicon-32.png?probe=${Date.now()}`;
      });
    }

    /**
     * Neon Tokyo OS: a page at an address the box no longer has (a new one from the router) finds
     * the box by its name instead, saved from the box's hello. Asked at most every 10 s.
     */
    let soughtAt = 0;
    function seekName() {
      let name = null;
      try { name = localStorage.getItem('nt.local'); } catch { /* private mode */ }
      if (!name || !/^\d+\.\d+\.\d+\.\d+$/.test(location.hostname) || name.split(':')[0] === location.hostname) return;
      if (Date.now() - soughtAt < 10_000) return;
      soughtAt = Date.now();
      probeName(name, 4000);
    }

    function offline() {
      app.innerHTML = `<div class="center"><div class="logo">Neon Remote</div>
        <div class="card"><h2 style="font-size:20px">Can't reach the TV</h2>
        <p class="say">Make sure the TV is on and that the phone is on the same Wi-Fi. The remote comes back by itself.</p>
        <button class="go" id="again">Try again</button></div></div>`;
      $('#again').addEventListener('click', () => location.reload());
      // (back by itself once the box answers: the TV turned on, or the phone back on the Wi-Fi)
      const tick = setInterval(async () => {
        if (document.hidden) return;
        try {
          const r = await fetch('/api/hello', { headers: { 'X-Neon-Key': key, 'X-Who': who }, cache: 'no-store' });
          if (r.ok) { clearInterval(tick); location.reload(); }
        } catch { /* still away */ }
      }, 4000);
      seekName();
    }

    // ---------- At the door (Neon Tokyo OS) ----------
    // A guest's phone: who it is, a ring, and the same round window as on the TV until someone lets
    // it in. The key it gets is its own and good for tonight.
    function wasGuest() { return key.startsWith('g.'); }
    const SOMEONE = '<svg class="someone" viewBox="-100 -100 200 200" aria-hidden="true"><path d="M-66 110C-66 58-58 44-30 33-15 27-12 24-12 12-25 2-29-12-28-24-27-45-14-55 0-55 14-55 27-45 28-24 29-12 25 2 12 12 12 24 15 27 30 33 58 44 66 58 66 110Z"/></svg>';

    function door(hello) {
      const tv = hello.name || 'the TV';
      let id = '', timer = 0, turn = 0;
      app.innerHTML = `<div class="center door" data-step="name">
        <label class="porthole" id="porthole"><i class="bell"></i><i class="bell two"></i><div class="pane">${SOMEONE}</div>
          <input type="file" id="door-face" accept="image/*" capture="user" hidden><span class="face-say" id="face-say">Add your face</span></label>
        <div class="door-words"><h2 id="door-h">${esc(tv)}</h2><p class="say" id="door-say" aria-live="polite">You’re at the door. Say who you are, and ring.</p></div>
        <input class="pic-name" id="door-name" type="text" maxlength="18" autocomplete="given-name" autocapitalize="words" enterkeyhint="go" placeholder="Your name" aria-label="Your name">
        <button class="go ring" id="door-go">Ring</button></div>`;
      const box = $('.door'), name = $('#door-name'), go = $('#door-go');
      // Their own face in the window, if they like: a small square made here, which the TV holds in
      // its memory for the evening and never writes down
      let face = '';
      $('#porthole').addEventListener('click', (e) => { if (box.dataset.step !== 'name') e.preventDefault(); });
      $('#door-face').addEventListener('change', async (e) => {
        const f = e.target.files?.[0]; e.target.value = '';
        if (!f) return;
        const url = URL.createObjectURL(f), img = new Image();
        try {
          img.src = url; await img.decode();
          const n = Math.min(img.naturalWidth, img.naturalHeight), c = document.createElement('canvas');
          // (a face is above the middle of a picture taken standing up)
          const top = (img.naturalHeight - n) * (img.naturalHeight > img.naturalWidth ? 0.35 : 0.5);
          let out = '';
          for (const [side, q] of [[256, 0.72], [224, 0.66], [192, 0.6], [160, 0.55], [128, 0.5]]) {
            c.width = c.height = side;
            const g = c.getContext('2d'); g.imageSmoothingQuality = 'high';
            g.drawImage(img, (img.naturalWidth - n) / 2, top, n, n, 0, 0, side, side);
            out = c.toDataURL('image/jpeg', q).split(',')[1] || '';
            if (out && out.length <= 13600) break;
          }
          if (!out || out.length > 13600) throw new Error('size');
          face = out;
          const pane = $('.door .pane'); pane.innerHTML = `<img alt="Your face" src="data:image/jpeg;base64,${face}">`; $('#face-say').textContent = 'Take another';
          haptic(true);
        } catch { toast('This phone couldn’t read that picture', true); }
        URL.revokeObjectURL(url);
      });
      name.value = store.get('nt.name', '');
      const step = (st, head, text, button) => { box.dataset.step = st; $('#door-h').textContent = head; $('#door-say').textContent = text; go.hidden = !button; go.textContent = button || ''; name.hidden = st !== 'name'; };
      const knock = async (body) => (await fetch('/api/knock', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), cache: 'no-store' })).json();
      const back = (head, text) => { clearTimeout(timer); id = ''; step('name', head, text, 'Ring again'); };
      const hear = async (r, mine) => {
        if (mine !== turn) return;
        if (/^#[0-9a-f]{6}$/.test(r.color || '')) document.documentElement.style.setProperty('--me', r.color);
        if (r.id) id = r.id;
        if (r.result === 'wait') { timer = setTimeout(async () => { hear(await knock({ id }).catch(() => ({ result: 'wait' })), mine); }, 1100); return; }
        if (r.result === 'in' && r.k) {
          haptic(true);
          step('in', 'Come in', name.value.trim() ? `Good to see you, ${name.value.trim()}.` : 'Good to see you.', '');
          keepKey(r.k);
          const next = fetch('/api/hello', { headers: { 'X-Neon-Key': key, 'X-Who': who }, cache: 'no-store' }).then((x) => x.json()).catch(() => null);
          setTimeout(async () => { const h = await next; if (h?.paired) remote(h); else location.reload(); }, matchMedia('(prefers-reduced-motion: reduce)').matches ? 500 : 1250);
          return;
        }
        if (r.result === 'old') { clearTimeout(timer); step('old', 'This code has gone out', 'Codes are for one evening. Ask for tonight’s and scan it again.', ''); return; }
        if (r.result === 'no') { back('Not just now', 'Ask in the room, and ring again in a moment.'); return; }
        back('Nobody answered', `Someone lets you in on ${tv}, or from their own phone.`);
      };
      const ring = async () => {
        if (box.dataset.step !== 'name') return;
        haptic(true); name.blur();
        store.set('nt.name', name.value.trim());
        const mine = ++turn;
        step('ring', 'Ringing', `Someone at ${tv} lets you in.`, '');
        hear(await knock({ g: guestWord, who, name: name.value.trim(), ...(face ? { pic: face } : {}) }).catch(() => ({ result: 'late' })), mine);
      };
      go.addEventListener('click', ring);
      name.addEventListener('keydown', (e) => { if (e.key === 'Enter') ring(); });
    }

    /** A guest's evening is over: they said goodbye, or it is five in the morning. */
    function over(name) {
      store.set(KEY, ''); key = '';
      history.replaceState(null, '', location.pathname);
      app.innerHTML = `<div class="center door" data-step="over">
        <div class="porthole"><div class="pane">${SOMEONE}</div></div>
        <div class="door-words"><h2>Thanks for tonight</h2><p class="say">This phone has let go of ${esc(name || 'the TV')}. Next time, scan a new code and ring.</p></div></div>`;
    }

    // ---------- Pairing with the code ----------
    function pair(note) {
      app.innerHTML = `<div class="center">
        <div class="logo">Neon Remote</div>
        <div><h2 style="font-size:24px">Type the code on the TV</h2>
        <p class="say" id="pair-note">${esc(note || (document.documentElement.classList.contains('os')
          // (a Neon Tokyo OS box keeps it all in one place: the Control Center's Phone, or Settings)
          ? 'On the TV: the Control Center › Phone, or Settings › Phone & sharing › Connect a phone. Or scan its QR code with the Camera.'
          : 'On the TV: Neon Tokyo › Settings › Personalization › Phone remote › Show the code. Or scan its QR code with the Camera.'))}</p></div>
        <label class="pins" id="pins"><span></span><span></span><span></span><span></span>
          <input id="pin" inputmode="numeric" pattern="[0-9]*" maxlength="4" autocomplete="one-time-code" aria-label="Four-digit code"></label>
      </div>`;
      const input = $('#pin'), pins = $('#pins'), boxes = [...pins.querySelectorAll('span')];
      const draw = () => {
        const v = input.value.replace(/\D/g, '').slice(0, 4);
        input.value = v;
        boxes.forEach((b, i) => { b.textContent = v[i] || ''; b.classList.toggle('full', !!v[i]); b.classList.toggle('at', i === v.length); });
      };
      input.addEventListener('input', async () => {
        draw();
        pins.classList.remove('bad');
        if (input.value.length !== 4) return;
        haptic();
        const k = await tryPin(input.value);
        if (k) {
          haptic(true);
          try { remote(await (await fetch('/api/hello', { headers: { 'X-Neon-Key': k, 'X-Who': who } })).json()); } catch { offline(); }
        } else {
          pins.classList.add('bad');
          haptic(true);
          $('#pair-note').textContent = 'Wrong code, or the code screen on the TV has closed. Open it and try again.';
          setTimeout(() => { input.value = ''; draw(); }, 450);
        }
      });
      draw();
      setTimeout(() => input.focus(), 250);
    }

    // ---------- The remote ----------
    function remote(hello) {
      if (/^#[0-9a-f]{6}$/.test(hello.me || '')) document.documentElement.style.setProperty('--me', hello.me);
      let state = { name: hello.name || 'TV' };
      let page = 'remote';
      let where = store.get(WHERE, 'smart');
      // (someone who was let in for tonight: what it sends lies among everyone's, never on the house's wall)
      const guest = !!hello.guest;
      let warnedService = false;
      // Neon Tokyo OS: sharing has a tab of its own (the owner's "own mode"): the box's live
      // sharing state with Stop, Share my screen, the room, sending from other apps, YouTube's Cast
      const shareTab = !!(hello.os && hello.share);

      app.innerHTML = `
        <div class="top">
          <div class="who"><h1 id="tv-name">${esc(state.name)}</h1><div class="now"><i class="dot" id="dot"></i><span id="now">Connecting…</span></div></div>
          <button class="round" id="power" aria-label="Turn the TV off">${svg('power')}</button>
        </div>
        <div class="pages">
          <section class="page" data-page="remote">
            <div id="banner"></div>
            <button class="room-note" id="room-note" hidden>${svg('popcorn')}<span class="words"><b>What should we watch?</b></span><b class="pill">Join</b></button>
            <div class="np" id="np" hidden>
              <div class="np-words"><b id="np-title"></b><small id="np-sub"></small></div>
              ${hello.sound ? `<button class="round np-along" id="np-along" aria-label="Take the sound with you" hidden>${svg('along')}</button>` : ''}
              <div class="np-line"><i id="np-at"></i></div>
              <div class="np-keys">
                <button class="nk" data-key="previous" aria-label="Previous">${svg('prev')}</button>
                <button class="nk" data-key="back10" aria-label="Back 10 seconds">${svg('back10')}</button>
                <button class="nk big" data-key="playpause" aria-label="Play or pause" id="np-pp">${svg('playpause')}</button>
                <button class="nk" data-key="fwd10" aria-label="On 10 seconds">${svg('fwd10')}</button>
                <button class="nk" data-key="next" aria-label="Next">${svg('next')}</button>
              </div>
            </div>
            <div class="pad" id="pad" aria-label="Touchpad: swipe to move, tap to select">
              <div class="light"></div>
              <i class="edge up"></i><i class="edge down"></i><i class="edge left"></i><i class="edge right"></i>
              <div class="chev">${svg('up')}</div>
              <div class="hint">Swipe to move · tap to select</div>
            </div>
            ${hello.os ? '<div class="mine" id="mine" role="group" aria-label="Your buttons" hidden></div>' : ''}
            ${hello.os ? `<div class="keys labelled one">
              <button class="key" data-key="back" aria-label="Back">${svg('back')}<span class="lab">Back</span></button>
              <button class="key" data-key="home" aria-label="Home">${svg('home')}<span class="lab">Home</span></button>
              <button class="key mic" id="mic" aria-label="Talk">${svg('mic')}<span class="lab">Talk</span></button>
              <button class="key pp" data-key="playpause" aria-label="Play or pause">${svg('playpause')}<span class="lab">Play</span></button>
              <button class="key" data-key="control" aria-label="Control Center">${svg('control')}<span class="lab">Control</span></button>
              <button class="key" id="kbd" aria-label="Keyboard">${svg('kbd')}<span class="lab">Type</span></button>
            </div>
            <div class="vol blind" id="vol"><button class="round" data-key="mute" aria-label="Mute">${svg('mute')}</button><button class="round" data-key="voldown" data-repeat aria-label="Volume down">${svg('voldown')}</button><div class="bar"><i></i></div><button class="round" data-key="volup" data-repeat aria-label="Volume up">${svg('volup')}</button></div>` : `<div class="keys labelled">
              <button class="key" data-key="back" aria-label="Back">${svg('back')}<span class="lab">Back</span></button>
              <button class="key" data-key="home" aria-label="Home">${svg('home')}<span class="lab">Home</span></button>
              <button class="key mic" id="mic" aria-label="Talk">${svg('mic')}<span class="lab">Talk</span></button>
              <button class="key" data-key="playpause" aria-label="Play or pause">${svg('playpause')}<span class="lab">Play</span></button>
              <button class="key small" data-key="control" aria-label="Control Center">${svg('control')}<span class="lab">Control</span></button>
              <button class="key small" data-key="voldown" data-repeat aria-label="Volume down">${svg('voldown')}<span class="lab">Vol −</span></button>
              <button class="key small" data-key="volup" data-repeat aria-label="Volume up">${svg('volup')}<span class="lab">Vol +</span></button>
              <button class="key small" id="kbd" aria-label="Keyboard">${svg('kbd')}<span class="lab">Type</span></button>
            </div>
            <div class="vol" id="vol" hidden><button class="round" data-key="mute" aria-label="Mute">${svg('mute')}</button><div class="bar"><i></i></div></div>`}
          </section>
          <section class="page scroll away" data-page="search">
            <div class="field"><input id="q" type="search" enterkeyhint="search" autocomplete="off" autocorrect="off" spellcheck="false" placeholder="Search or say “open YouTube”"><button class="round" id="qmic" aria-label="Talk">${svg('mic')}</button></div>
            <div class="chips" id="where">
              <button class="chip" data-where="smart">Anything</button>
              <button class="chip" data-where="neon">Neon Tokyo</button>
              <button class="chip" data-where="youtube">YouTube</button>
              <button class="chip" data-where="spotify">Spotify</button>
              <button class="chip" data-where="youtube music">YT Music</button>
              <button class="chip" data-where="tv">Google TV</button>
            </div>
            <p class="say" id="where-say"></p>
            <div class="found" id="found" hidden>
              <div class="section" id="f-apps-h" hidden>Apps</div><div class="f-apps" id="f-apps"></div>
              <div class="section" id="f-titles-h" hidden>Films and series</div><div class="f-titles" id="f-titles"></div>
              <div class="section" id="f-games-h" hidden>Games</div><div class="list" id="f-games"></div>
              <div class="section" id="f-live-h" hidden>Live TV</div><div class="list" id="f-live"></div>
              <div class="section" id="f-shows-h" hidden>On TV</div><div class="list" id="f-shows"></div>
              <div class="section" id="f-videos-h" hidden>On YouTube</div><div class="list" id="f-videos"></div>
              <p class="say" id="f-none" hidden></p>
            </div>
            <div class="section" id="recent-h">Recent</div>
            <div class="list" id="recent"></div>
          </section>
          ${shareTab ? `<section class="page scroll away" data-page="share">
            <div class="share-now" id="share-now"><span class="sn-glow"></span>
              <div class="sn-words"><b id="sn-title">Ready to share</b><span id="sn-sub"></span></div>
              <button class="pill" id="sn-stop" hidden>Stop</button>
            </div>
            <div class="list" id="share-rows"></div>
          </section>` : ''}
          <section class="page scroll away" data-page="apps">
            <div class="apps" id="apps"></div>
          </section>
        </div>
        <nav class="tabs" id="tabs">
          <i class="mark"></i>
          <button class="tab on" data-page="remote">${svg('remote')}Remote</button>
          <button class="tab" data-page="search">${svg('search')}Search</button>
          ${shareTab ? `<button class="tab" data-page="share">${svg('cast')}Share</button>` : ''}
          <button class="tab" data-page="apps">${svg('apps')}Apps</button>
        </nav>
        <div class="scrim" id="scrim"></div>
        <div class="sheet" id="kb" role="dialog" aria-label="Type on the TV">
          <i class="grab"></i>
          <div class="head"><h2 id="kb-title">Type on the TV</h2><span class="step" id="kb-step" hidden></span><button class="round" id="kb-close" aria-label="Close">${svg('close')}</button></div>
          <div class="field"><input id="kb-in" type="text" enterkeyhint="go" autocomplete="off" autocorrect="off" autocapitalize="off" spellcheck="false"><button class="eye" id="kb-eye" hidden aria-label="Show the password">${svg('eye')}</button>${phoneApp || navigator.clipboard?.readText ? `<button class="eye" id="kb-paste" aria-label="Paste">${svg('paste')}</button>` : ''}<button class="go" id="kb-go" aria-label="Send">${svg('send')}</button></div>
          <div class="note" id="kb-note"></div>
        </div>
        ${hello.sound ? `<div class="sheet along" id="along" role="dialog" aria-label="Where the sound is">
          <i class="grab"></i>
          <div class="head"><h2 id="al-title">Where the sound is</h2><button class="round" id="al-close" aria-label="Close">${svg('close')}</button></div>
          <div class="al-stage">
            <button class="al-lamp" id="al-room"${guest ? ' disabled' : ''}><i>${svg('tv')}</i><b>${guest ? 'The TV' : 'Living room'}</b><small></small></button>
            <div class="al-way"><i></i><i></i><i></i></div>
            <button class="al-lamp me" id="al-me"><i>${svg('along')}</i><b>This phone</b><small></small></button>
          </div>
          <div class="note" id="al-note" aria-live="polite"></div>
        </div>` : ''}
        ${hello.card && !guest ? `<div class="sheet lock" id="lock" role="dialog" aria-label="On your lock screen">
          <i class="grab"></i>
          <div class="head"><h2>On your lock screen</h2><button class="round" id="lk-close" aria-label="Close">${svg('close')}</button></div>
          <div class="lk-card" id="lk-card" aria-hidden="true"><img id="lk-art" alt=""><div class="lk-in">
            <small id="lk-tv"></small><b id="lk-title"></b><span id="lk-sub"></span>
            <i class="lk-line"><i id="lk-at"></i></i>
            <div class="lk-keys">${svg('back10')}${svg('pause')}${svg('fwd10')}${svg('remote')}</div>
          </div></div>
          <div class="note" id="lk-note" aria-live="polite"></div>
          <div class="lk-go" id="lk-go"></div>
        </div>` : ''}
        ${hello.os ? `<div class="sheet mine-sheet" id="mine-sheet" role="dialog" aria-label="Your buttons">
          <i class="grab"></i>
          <div class="head"><h2>Your buttons</h2><button class="round" id="ms-close" aria-label="Close">${svg('close')}</button></div>
          <div class="mine-set" id="mine-set"></div>
          <div class="note" id="mine-say" aria-live="polite"></div>
          <div class="mine-all" id="mine-all"></div>
        </div>` : ''}
        <div class="sheet voice" id="voice" role="dialog" aria-label="Listening">
          <div class="orb" id="orb"><i>${svg('mic')}</i></div>
          <div class="heard dim" id="heard">Listening…</div>
          <div class="note" id="voice-note">Try “open YouTube”, “play city pop on Spotify” or a film.</div>
        </div>`;

      // ---------- Sending, in order ----------
      // (Neon Tokyo OS: keys and letters never wait behind a search, a shared link or the room,
      // which can take seconds on the box: those go in a lane of their own, function critic fc3)
      let chain = Promise.resolve(), slowChain = Promise.resolve();
      // (a game, a channel or an app being started too: Back after picking one came 4.8 s late, fc4)
      const SLOW = new Set(['search', 'share', 'watch', 'play', 'live', 'open']);
      const send = (path, body) => {
        window.ntTouched = true;
        const run = (c) => c.then(() => api(path, body)).catch((e) => {
          if (e.message !== 'pair') toast('The TV didn’t answer', true);
          return {};
        });
        if (isOs() && SLOW.has(path)) return (slowChain = run(slowChain));
        return (chain = run(chain));
      };
      const outcome = (r) => {
        if (r?.result === 'service') serviceHint();
        return r;
      };
      const press = (k) => {
        const g = isOs() ? guessKey(k) : null;
        return send('key', { key: k }).then((r) => { if (g && r?.result !== 'ok') g.no(); return outcome(r); });
      };

      // ---------- The answer on the press (Neon Tokyo OS) ----------
      // A press shows what it does at once: the volume's bar steps, the song stops, the app opened
      // is the one on the TV. The TV's own word ends the guess: the same, and nothing moves; a
      // "no", or nothing like it in time, and the page goes back to what the TV last said.
      let told = {};                 // the last state the TV sent
      const guesses = new Map();     // by name: { patch, same, timer }
      const missed = {};             // guesses in a row the TV never came to (a soundbar's own volume)
      const guess = (name, patch, same, ms = 1800) => {
        if (missed[name] > 1) return null;
        clearTimeout(guesses.get(name)?.timer);
        const g = { patch, same };
        const drop = () => { if (guesses.get(name) !== g) return false; clearTimeout(g.timer); guesses.delete(name); paint(seen()); return true; };
        g.timer = setTimeout(() => { if (drop()) missed[name] = (missed[name] || 0) + 1; }, ms);
        g.no = drop;
        guesses.set(name, g);
        paint(seen());
        return g;
      };
      const seen = () => { let s = told; guesses.forEach((g) => { s = { ...s, ...g.patch }; }); return s; };
      const settle = (s) => guesses.forEach((g, name) => {
        if (!g.same(s)) return;
        clearTimeout(g.timer); guesses.delete(name); missed[name] = 0;
      });
      function guessKey(k) {
        const now = seen();
        if (k === 'volup' || k === 'voldown' || k === 'mute') {
          const v = now.volume;
          if (!v || !(v.max > 0)) return null;
          const level = k === 'mute' ? v.level : Math.max(0, Math.min(v.max, v.level + (k === 'volup' ? 1 : -1)));
          const muted = k === 'mute' ? !v.muted : k === 'volup' ? false : !!v.muted;
          if (level === v.level && muted === !!v.muted) return null;
          return guess('volume', { volume: { ...v, level, muted } }, (s) => s.volume && s.volume.level === level && !!s.volume.muted === muted);
        }
        const n = now.playing;
        if (!n?.title) return null;
        const at = npPos();
        if (k === 'playpause') return guess('playing', { playing: { ...n, on: !n.on, speed: n.on ? 0 : 1, position: at, got: Date.now() } }, (s) => s.playing?.title !== n.title || !!s.playing.on === !n.on);
        if ((k === 'back10' || k === 'fwd10') && n.seek && n.duration > 0) {
          const to = Math.max(0, Math.min(n.duration, at + (k === 'fwd10' ? 10_000 : -10_000)));
          return guess('playing', { playing: { ...n, position: to, got: Date.now() } }, (s) => s.playing?.title !== n.title || Math.abs(s.playing.position - to) < 4000);
        }
        return null;
      }

      function serviceHint() {
        if (warnedService) { toast('Turn on Neon Tokyo overlays on the TV first', true); return; }
        warnedService = true;
        $('#banner').innerHTML = `<div class="banner">${svg('warn')}<div>To steer apps other than Neon, turn on <b>Neon Tokyo overlays</b> on the TV: Settings › System › Accessibility. <button id="ban-x">OK</button></div></div>`;
        $('#ban-x').addEventListener('click', () => { $('#banner').innerHTML = ''; });
      }

      // ---------- Who rings, and who is in (Neon Tokyo OS) ----------
      // Someone at the door is said on every phone of the house, whatever its page: a film on the
      // TV is never disturbed, and OK here lets them in as OK there does.
      let doorId = '';
      function atDoor(d) {
        const ring = d.ring, color = (c) => (/^#[0-9a-f]{6}$/.test(c || '') ? c : '#39c4ff');
        if (ring?.id !== doorId) {
          doorId = ring?.id || '';
          $('.ringing')?.classList.add('away');
          const old = $('.ringing'); if (old) setTimeout(() => old.remove(), 260);
          if (ring) {
            const el = document.createElement('div');
            el.className = 'ringing'; el.setAttribute('role', 'alertdialog'); el.setAttribute('aria-label', 'Someone at the door');
            el.style.setProperty('--her', color(ring.color));
            el.innerHTML = `<div class="porthole small"><i class="bell"></i><div class="pane">${/^[A-Za-z0-9+/=]{100,14000}$/.test(ring.pic || '') ? `<img alt="" src="data:image/jpeg;base64,${ring.pic}">` : SOMEONE}</div></div>
              <span class="words"><b>${esc(ring.name || 'Someone')}</b><small>is at the door</small></span>
              <button class="round no" aria-label="Not now">${svg('close')}</button><button class="pill yes">Let in</button>`;
            document.body.append(el);
            const say = async (yes) => {
              haptic(true); el.classList.add(yes ? 'in' : 'away');
              setTimeout(() => el.remove(), yes ? 620 : 260);
              const r = await api('door', { id: ring.id, yes }).catch(() => ({}));
              if (r.result !== 'ok') toast(`${ring.name || 'They'} had gone already`);
            };
            el.querySelector('.yes').addEventListener('click', () => say(true));
            el.querySelector('.no').addEventListener('click', () => say(false));
            haptic(true);
          }
        }
        const list = $('#guests');
        if (!list) return;
        list.hidden = !d.guests?.length;
        list.innerHTML = d.guests?.length ? `<div class="section">Here tonight</div>${d.guests.map((g) => `<div class="row info guest${g.awake ? ' awake' : ''}" style="--her:${color(g.color)}"><i class="lamp"></i><span>${esc(g.name || 'A guest')}</span><button class="pill quiet" data-bye="${esc(g.id)}">Say goodbye</button></div>`).join('')}` : '';
      }

      // ---------- Live state from the TV ----------
      let es = null, lostAt = 0, lostTimer = 0;
      const connect = () => {
        es?.close();
        es = new EventSource(`/api/events?k=${encodeURIComponent(key)}`);
        es.addEventListener('state', (e) => { try { show(JSON.parse(e.data)); } catch { /* skip */ } });
        es.addEventListener('door', (e) => { try { atDoor(JSON.parse(e.data)); } catch { /* skip */ } });
        es.onopen = () => { lostAt = 0; clearTimeout(lostTimer); $('#dot').className = 'dot on'; };
        es.onerror = () => {
          $('#dot').className = 'dot';
          $('#now').textContent = 'Reconnecting…';
          // (the 6 s count runs from the first loss: each retry of the stream restarted it, so
          // "Can't reach" never showed, fc5)
          if (lostAt) return;
          lostAt = Date.now();
          lostTimer = setTimeout(() => {
            if (!lostAt) return;
            $('#dot').className = 'dot off';
            $('#now').textContent = 'Can’t reach the TV · same Wi-Fi?';
            // (the box may be on a new address: by its name, where the phone knows it)
            seekName();
          }, 6000);
        };
      };
      connect();
      // Back from the lock screen or another app: a fresh line at once
      document.addEventListener('visibilitychange', () => {
        if (!document.hidden && (!es || es.readyState === 2 || lostAt)) { connect(); if (lostAt && Date.now() - lostAt > 6000) seekName(); }
      });

      let lastTyped = 0;
      // ---------- What plays (Neon Tokyo OS): its name, where it is, ±10 s ----------
      let np = null, npAt = 0, npTimer = 0;
      const fmt = (ms) => { const t = Math.max(0, Math.round(ms / 1000)); const h = Math.floor(t / 3600), m = Math.floor(t / 60) % 60, sec = t % 60; return `${h ? `${h}:${String(m).padStart(2, '0')}` : m}:${String(sec).padStart(2, '0')}`; };
      const npPos = () => (np ? Math.min(np.duration || Infinity, np.position + (Date.now() - npAt) * (np.speed || 0)) : 0);
      const npDraw = () => {
        if (!np) return;
        const pos = npPos();
        $('#np-at').style.width = np.duration > 0 ? `${Math.max(0, Math.min(100, (pos / np.duration) * 100))}%` : '0%';
        $('#np-sub').textContent = [np.artist || np.app, np.duration > 0 ? `${fmt(pos)} / ${fmt(np.duration)}` : ''].filter(Boolean).join(' · ');
      };
      function nowPlaying(p) {
        const box = $('#np');
        clearInterval(npTimer);
        if (!p || !p.title) { np = null; box.hidden = true; box.parentElement.classList.remove('with-np'); return; }
        np = p; npAt = p.got || Date.now();
        box.hidden = false;
        box.parentElement.classList.add('with-np');
        $('#np-title').textContent = p.title;
        box.classList.toggle('paused', !p.on);
        box.classList.toggle('noseek', !p.seek);
        npDraw();
        if (p.on && p.duration > 0) npTimer = setInterval(npDraw, 1000);
      }

      // ---------- The sound goes along (Neon Tokyo OS) ----------
      // What the box plays is heard here too: a plain sound stream, which goes on with the screen
      // locked as the radio does. Two lamps are where the sound is: a tap lights or puts out either.
      const along = { on: false, here: false, quiet: false, gone: 0, audio: null };
      const alongName = () => (told.playing?.here && told.playing.title) || 'What the TV plays';
      const alongUrl = () => `/api/sound?k=${encodeURIComponent(key)}&who=${who}&name=${encodeURIComponent(store.get('nt.name', ''))}&quiet=${along.quiet ? 1 : 0}&t=${Date.now()}`;
      const artUrl = (p) => (p?.art ? `/api/art?id=${p.art}&k=${encodeURIComponent(key)}` : '');
      function alongCard() {
        // (what the lock screen shows, and its buttons, which are the TV's: while the sound is here,
        // or while the card alone is, see lock below)
        const m = navigator.mediaSession, p = told.playing;
        if (!m || !(along.on || lock.on)) return;
        try {
          const title = along.on ? alongName() : p?.title || state.name || 'Neon Tokyo', said = `${title}|${p?.artist || ''}|${p?.art || ''}`;
          if (window.MediaMetadata && along.said !== said) {
            along.said = said;
            m.metadata = new MediaMetadata({ title, artist: p?.artist || p?.app || '', album: state.name || 'Neon Tokyo', ...(p?.art ? { artwork: [{ src: new URL(artUrl(p), location.href).href, sizes: '1280x720', type: 'image/jpeg' }] } : {}) });
          }
          m.playbackState = p && !p.on ? 'paused' : 'playing';
          // (where it is on the TV, not in the phone's own stream, which has no end or only silence)
          if (m.setPositionState) try { if (p?.duration > 0) m.setPositionState({ duration: p.duration / 1000, position: Math.max(0, Math.min(p.duration, p.position + (Date.now() - (p.got || Date.now())) * (p.speed || 0))) / 1000, playbackRate: p.speed || 1 }); else m.setPositionState(); } catch { /* an old browser */ }
          if (along.hands === !!p?.seek) return;
          along.hands = !!p?.seek;
          const on = (what, f) => { try { m.setActionHandler(what, f); } catch { /* not on this phone */ } };
          on('play', () => { if (along.on && along.audio?.paused) hearAlong(); if (lock.on) lock.audio?.play()?.catch(() => {}); if (told.playing && !told.playing.on) press('play'); });
          // (the phone may show Pause while the TV stands still: the press then means the other)
          on('pause', () => { if (told.playing?.on) press('pause'); else if (told.playing) press('play'); });
          // (ten seconds back and on where what plays can be moved; else the one before and after)
          on('seekbackward', along.hands ? () => press('back10') : null); on('seekforward', along.hands ? () => press('fwd10') : null);
          on('seekto', along.hands ? (e) => { if (e.seekTime >= 0) send('seek', { to: Math.round(e.seekTime * 1000) }); } : null);
          on('previoustrack', along.hands ? null : () => press('previous')); on('nexttrack', along.hands ? null : () => press('next'));
        } catch { /* not on this phone */ }
      }

      // ---------- On the phone's lock screen (Neon Tokyo OS) ----------
      // What the TV plays as a card there: its picture, its title, ten seconds back and on, pause.
      // In the Neon Remote app the app draws it (phone/). In a browser the phone's own player card
      // is borrowed: it stands while something sounds, so the page plays silence to itself.
      const lock = { on: false, audio: null, url: '', held: false };
      const canHold = !phoneApp && !!navigator.mediaSession && !!window.MediaMetadata;
      function silence() {
        // (30 s of nothing, 8 kHz: made here, over and over)
        if (lock.url) return lock.url;
        const n = 240_000, b = new Uint8Array(44 + n).fill(128), d = new DataView(b.buffer), w = (at, t) => [...t].forEach((c, i) => { b[at + i] = c.charCodeAt(0); });
        w(0, 'RIFF'); d.setUint32(4, 36 + n, true); w(8, 'WAVEfmt '); d.setUint32(16, 16, true); d.setUint16(20, 1, true); d.setUint16(22, 1, true); d.setUint32(24, 8000, true); d.setUint32(28, 8000, true); d.setUint16(32, 1, true); d.setUint16(34, 8, true); w(36, 'data'); d.setUint32(40, n, true);
        return (lock.url = URL.createObjectURL(new Blob([b], { type: 'audio/wav' })));
      }
      async function holdCard() {
        const a = lock.audio || (lock.audio = new Audio());
        a.loop = true; if (!a.src) a.src = silence();
        lock.on = true; lock.held = false; along.said = ''; along.hands = null;
        // (another app's music or a call took the phone's sound: the card is theirs, and back at the next tap here)
        a.onpause = () => { if (lock.on) { lock.on = false; lock.held = true; lockDraw(); } };
        try { await a.play(); } catch { lock.on = false; lock.held = true; }
        alongCard(); lockDraw();
        return lock.on;
      }
      function dropCard() {
        lock.on = lock.held = false; along.said = ''; along.hands = null;
        lock.audio?.pause();
        if (!along.on) try { navigator.mediaSession.playbackState = 'none'; navigator.mediaSession.metadata = null; } catch { /* not on this phone */ }
        lockDraw();
      }
      function lockDraw() {
        const box = $('#lock'); if (!box) return;
        const p = told.playing, art = artUrl(p), img = $('#lk-art');
        $('#lk-tv').textContent = state.name || 'TV';
        $('#lk-title').textContent = p?.title || 'The film or the video'; $('#lk-sub').textContent = p ? p.artist || p.app || '' : 'With its picture, as it plays';
        $('#lk-at').style.width = p?.duration > 0 ? `${Math.min(100, (npPos() / p.duration) * 100)}%` : '34%';
        if (img.dataset.at !== art) { img.dataset.at = art; img.classList.remove('in'); if (art) { img.onload = () => img.classList.add('in'); img.src = art; } else img.removeAttribute('src'); }
        const isOn = phoneApp ? !!phoneApp.card?.() : lock.on, ios = /iPhone|iPad/.test(navigator.userAgent);
        $('#lk-card').classList.toggle('on', isOn);
        const row = $('#lock-open');
        if (row) { row.classList.toggle('lit', isOn); row.querySelector('.sub').textContent = isOn ? 'On. It comes as the TV plays' : 'The film or the video, with its buttons'; }
        $('#lk-note').textContent = phoneApp ? (isOn ? (ios ? 'It stands there as long as the TV plays. It comes up when you open this app, or by itself as you get home, once you have set that up.' : 'It comes by itself on the home Wi-Fi, and the phone’s volume keys turn the TV up and down.') : 'It is off on this phone.')
          : lock.on ? 'Lock the phone: it is there. It goes when this page is closed or another app plays.'
          : ios ? 'This puts the iPhone’s own player card there. In the Neon Remote app the picture fills the whole card.'
          : hello.app ? 'The app is on the TV. With it the card comes by itself, filled with the picture.' : 'This puts the phone’s own player card there.';
        const key = (id, text, main) => `<button class="pill${main ? '' : ' quiet'}" id="${id}">${text}</button>`;
        $('#lk-go').innerHTML = phoneApp ? key('lk-app', isOn ? 'Turn off' : 'Turn on', !isOn) + (ios && isOn && phoneApp.auto ? key('lk-auto', 'By itself at home') : '')
          : !ios && hello.app ? key('lk-get', 'Get the app', true) + key('lk-into', 'I have it: open it') + (canHold ? key('lk-hold', lock.on ? 'Take it away' : 'Without the app') : '')
          : (canHold ? key('lk-hold', lock.on ? 'Take it away' : 'Put it there', !lock.on) : '') + (ios ? key('lk-into', 'Open in the app') : '');
      }
      const lockSheet = {
        show() { lockDraw(); $('#lock').classList.add('on'); $('#scrim').classList.add('on'); haptic(); },
        hide() { if (!$('#lock')?.classList.contains('on')) return; $('#lock').classList.remove('on'); $('#scrim').classList.remove('on'); },
      };
      if ($('#lock')) {
        $('#lk-close').addEventListener('click', () => lockSheet.hide());
        $('#lk-go').addEventListener('click', async (e) => {
          const b = e.target.closest('button'); if (!b) return;
          haptic(true);
          if (b.id === 'lk-app') { phoneApp.setCard(!phoneApp.card()); setTimeout(lockDraw, 60); }
          else if (b.id === 'lk-auto') phoneApp.auto();
          else if (b.id === 'lk-get') { location.href = `/${hello.app}`; toast('Open it when it is down. Android asks once if it may be installed', false, 7000); }
          else if (b.id === 'lk-into') {
            // (nothing happens where the app isn't: said after a moment, if the page still is in front)
            location.href = `neonremote://join?h=${encodeURIComponent(location.host)}&k=${encodeURIComponent(key)}`;
            setTimeout(() => { if (!document.hidden) toast('The Neon Remote app isn’t on this phone yet', true); }, 2200);
          } else if (b.id === 'lk-hold') {
            if (lock.on) { store.set('nt.lock', ''); dropCard(); }
            else { store.set('nt.lock', '1'); if (!await holdCard()) toast('The phone wouldn’t let it stand there', true); }
          }
        });
        // (wanted once, it is back with the next touch of the page: a phone starts no sound without one)
        document.addEventListener('pointerup', () => { if (canHold && !lock.on && !along.on && store.get('nt.lock', '') === '1' && told.playing?.title) holdCard(); });
      }
      function alongDraw() {
        if (!hello.sound) return;
        const can = told.sound === true, b = $('#np-along'), row = $('#along-open');
        b.hidden = !(along.on || (can && told.playing?.here));
        b.classList.toggle('on', along.on);
        b.parentElement.classList.toggle('has-along', !b.hidden);
        if (row) {
          row.classList.toggle('lit', along.on);
          row.classList.toggle('asleep', !along.on && !can);
          row.querySelector('.sub').textContent = along.on ? 'It is with you now' : can ? 'To the kitchen, or in your headphones'
            : told.sound === false ? 'Not this film: its sound goes straight to the soundbar' : 'When the TV plays a film, a channel or music';
        }
        const room = $('#al-room'), me = $('#al-me');
        room.classList.toggle('lit', !along.quiet || !along.on);
        room.querySelector('small').textContent = along.on && along.quiet ? 'Quiet' : 'On';
        room.setAttribute('aria-pressed', String(!(along.on && along.quiet)));
        me.classList.toggle('lit', along.on); me.classList.toggle('coming', along.on && !along.here);
        me.querySelector('small').textContent = !along.on ? 'Off' : along.here ? 'On' : 'Coming…';
        me.setAttribute('aria-pressed', String(along.on));
        $('#along').classList.toggle('flows', along.on && along.here && told.playing?.on !== false);
        $('#al-note').textContent = along.held ? 'Your phone stopped it. Tap This phone to hear it again.'
          : !along.on ? (can ? 'Tap This phone, and take it with you.' : 'Nothing on the TV to take along right now.')
          : along.quiet ? 'The TV is quiet until you are back. Lock the phone, it goes on.'
          : 'Lock the phone, it goes on. It is a moment behind the TV.';
        alongCard();
        if (!b.hidden && !along.on) alongTip();
      }
      // What the headphones are for, said the first three times they stand there, and never once they were used
      function alongTip() {
        const n = Number(store.get('nt.alongTip', 0)) || 0, b = $('#np-along');
        if (along.tipped || n > 2 || document.querySelector('.tab.on')?.dataset.page !== 'remote') return;
        along.tipped = true;
        setTimeout(() => alongTipUp(b, n), 900);
      }
      function alongTipUp(b, n) {
        // (measured once the card stands: as the page came up the headphones had no place yet)
        if (along.on || !b.offsetWidth || document.querySelector('.tab.on')?.dataset.page !== 'remote') { along.tipped = false; return; }
        store.set('nt.alongTip', n + 1);
        const tip = document.createElement('button');
        tip.className = 'np-tip'; tip.textContent = 'Take the sound with you';
        b.parentElement.append(tip);
        const at = b.getBoundingClientRect(), np = b.parentElement.getBoundingClientRect();
        tip.style.setProperty('--at', `${Math.round(np.right - at.left - at.width / 2)}px`);
        tip.style.top = `${Math.round(at.bottom - np.top + 8)}px`;
        tip.addEventListener('click', () => b.click());
        const off = () => { tip.classList.add('off'); setTimeout(() => tip.remove(), 400); };
        setTimeout(off, 6000); b.addEventListener('click', () => { store.set('nt.alongTip', 9); off(); }, { once: true });
      }
      function hearAlong() {
        const a = along.audio || (along.audio = new Audio());
        along.on = true; along.here = false; along.held = false; along.asked = Date.now();
        a.onplaying = () => { along.here = true; along.again = 0; alongDraw(); };
        a.onwaiting = () => { along.here = false; alongDraw(); };
        // (a call, or another app's sound: said here, and the TV has its own back)
        a.onpause = () => { if (along.on && !a.ended && a.getAttribute('src')) { dropAlong(); along.held = true; alongDraw(); } };
        a.onended = a.onerror = () => { if (!along.on || !a.getAttribute('src')) return; if (told.sound !== true) { dropAlong(); return; } if ((along.again = (along.again || 0) + 1) > 3) { dropAlong(); toast('The sound couldn’t come along', true); } else setTimeout(() => { if (along.on) hearAlong(); }, 600 * along.again); };
        a.src = alongUrl();
        a.play()?.catch((e) => { if (e.name === 'NotAllowedError') { dropAlong(); along.held = true; alongDraw(); } });
        alongDraw();
      }
      function dropAlong() {
        along.on = along.here = along.held = false; along.said = ''; along.again = 0;
        const a = along.audio;
        if (a) { a.removeAttribute('src'); a.load(); }
        along.hands = null;
        if (!lock.on) try { navigator.mediaSession.playbackState = 'none'; } catch { /* not on this phone */ }
        alongDraw();
      }
      const alongSheet = {
        show() { alongDraw(); $('#along').classList.add('on'); $('#scrim').classList.add('on'); haptic(); },
        hide() { if (!$('#along')?.classList.contains('on')) return; $('#along').classList.remove('on'); $('#scrim').classList.remove('on'); },
      };
      if (hello.sound) {
        $('#np-along').addEventListener('click', () => { if (!along.on) hearAlong(); alongSheet.show(); });
        $('#al-me').addEventListener('click', () => { haptic(true); if (along.on) dropAlong(); else if (told.sound === true) hearAlong(); else toast('Nothing on the TV to take along', true); });
        $('#al-room').addEventListener('click', async () => {
          haptic(true);
          if (!along.on) { toast('The TV can be quiet while the sound is with you'); return; }
          const was = along.quiet; along.quiet = !was; along.asked = Date.now(); alongDraw();
          const r = await api('quiet', { who, on: along.quiet }).catch(() => ({}));
          if (r.result !== 'ok') { along.quiet = was; alongDraw(); toast('The TV didn’t answer', true); }
        });
        $('#al-close').addEventListener('click', () => alongSheet.hide());
      }

      // The box's screen sharing as it is now, on the Share tab, with Stop while a phone shares
      const SHARE_SAYS = {
        off: ['Screen sharing is off', 'Share my screen turns it on'],
        ready: ['Ready to share', null],
        connecting: ['A phone is connecting', 'Its screen shows in a moment'],
        mirroring: ['Showing a phone’s screen', 'Stop ends it on the TV'],
        music: ['Playing from a phone', 'Stop ends it on the TV'],
        video: ['A video from a phone', 'Stop ends it on the TV'],
      };
      function shareNow(sh) {
        if (!shareTab || !sh) return;
        const [title, sub] = SHARE_SAYS[sh.state] || SHARE_SAYS.ready;
        const box = $('#share-now');
        box.dataset.state = sh.state;
        // (nobody shares: the card is Share my screen itself, where it stood empty over that row; critic round 68)
        const busy = ['mirroring', 'music', 'video', 'connecting'].includes(sh.state), open = $('#share');
        box.classList.toggle('idle', !busy && !!open);
        if (open && !open.dataset.said) open.querySelector('.sub').textContent = sh.state === 'off' ? 'Off on the TV' : `Phones nearby see it as ${state.name || 'the TV'}`;
        if (open && busy) delete open.dataset.said;
        $('#sn-title').textContent = title;
        $('#sn-sub').textContent = sh.what || sub || `Phones nearby list it as ${state.name || 'the TV'}`;
        $('#sn-stop').hidden = !busy;
      }

      // What the page shows of the TV: its name, what is on, the volume, the song, the sharing
      function paint(s) {
        shareNow(s.share);
        $('#tv-name').textContent = s.name || 'TV';
        $('#now').textContent = s.appLabel ? `On the TV: ${s.appLabel}` : 'Connected';
        const vol = $('#vol');
        if (s.volume && s.volume.max > 0) {
          vol.hidden = false;
          vol.classList.remove('blind');
          vol.classList.toggle('muted', !!s.volume.muted);
          vol.querySelector('i').style.width = `${Math.round((s.volume.muted ? 0 : s.volume.level / s.volume.max) * 100)}%`;
        }
        $$apps.mark(s.app);
        mine?.paint(s);
        nowPlaying(s.playing);
      }

      function show(s) {
        state = s;
        if (s.playing) s.playing.got = Date.now();
        s.timerAt = Date.now();
        told = s;
        // (somebody at the TV turned it up: it is quiet there no more)
        if (along.on && along.here && along.quiet && !s.quiet && Date.now() - along.asked > 2500) along.quiet = false;
        alongDraw();
        if (lock.on) { if (s.playing?.title) alongCard(); else dropCard(); }
        if ($('#lock')?.classList.contains('on')) lockDraw();
        if (hello.os) wears(s.look);
        settle(s);
        paint(seen());
        // (not where the box's bridge steers every app without the overlay service: an OS box)
        if (s.service === false && !s.dpad && !warnedService && sessionStorage.getItem('nt.svc') !== '1') {
          sessionStorage.setItem('nt.svc', '1');
          serviceHint();
        }
        // (a room open on the TV: this phone joins with one tap; it goes with the room)
        const roomNote = $('#room-note');
        if (roomNote) {
          roomNote.hidden = !(hello.watch && s.room);
          roomNote.parentElement.classList.toggle('with-room', !roomNote.hidden);
        }
        // A text field came up on the TV: the keyboard comes up here, like an Apple TV's
        const f = s.field;
        // (on an OS box a sheet closed by hand stays closed for that field: every state the TV
        // sends, a volume press or the next song, brought it back over the touch pad 1.5 s later,
        // function critic; the next field, or the same one once it has gone, opens it again)
        if (!f) kb.dismissed = null;
        const closedHere = isOs() && f && kb.dismissed === kb.keyOf(f);
        // (the 1.5 s after a close hold back only the field just closed: a sign-in's password
        // field, up 0.5 s after Go on the email, opens the sheet at once, fc4)
        const justClosed = f && Date.now() - kb.closedAt <= 1500 && kb.closedKey === kb.keyOf(f);
        if (f && !kb.open && !closedHere && !justClosed) kb.show(f, true);
        // (the field changed under an open sheet, email to password: the sheet becomes the new one)
        else if (f && kb.open && kb.shownKey !== kb.keyOf(f)) kb.show(f, kb.auto, true);
        else if (f && kb.open) kb.update(f, Date.now() - lastTyped > 1200);
        else if (!f && kb.open && kb.auto) kb.hide();
      }

      // ---------- From the lock screen's card and the app around the page ----------
      window.neonOpen = (what) => {
        if (what !== 'type' && what !== 'remote') return;
        alongSheet.hide(); lockSheet.hide();
        if (page !== 'remote') tabs.querySelector('.tab[data-page="remote"]').click();
        if (what === 'type') kb.show(state.field || null, false); else kb.hide();
      };
      window.neonKey = (k) => { if (['volup', 'voldown'].includes(k)) press(k); };
      window.neonBack = () => {
        const sheet = document.querySelector('.sheet.on');
        if (sheet) { kb.hide(); voice.stop(); alongSheet.hide(); lockSheet.hide(); $('#ms-close')?.click(); return true; }
        if (page !== 'remote') { tabs.querySelector('.tab[data-page="remote"]').click(); return true; }
        return false;
      };

      // ---------- Tabs ----------
      const tabs = $('#tabs'), mark = tabs.querySelector('.mark');
      const placeMark = () => {
        const on = tabs.querySelector('.tab.on');
        mark.style.transform = `translateX(${on.offsetLeft + on.offsetWidth / 2 - 22}px)`;
      };
      // (the card's remote or keyboard button opened the page: there at once, its field known by then)
      if (wanted) { const what = wanted; wanted = ''; setTimeout(() => window.neonOpen(what), 380); }
      tabs.addEventListener('click', (e) => {
        const b = e.target.closest('.tab');
        if (!b || b.dataset.page === page) return;
        haptic();
        page = b.dataset.page;
        tabs.querySelectorAll('.tab').forEach((t) => t.classList.toggle('on', t === b));
        document.querySelectorAll('.page').forEach((p) => p.classList.toggle('away', p.dataset.page !== page));
        placeMark();
        // (a toast belongs to the page it was said on: Search's reminder followed onto Share, round 57)
        $('.toast')?.classList.remove('on');
        if (page === 'apps') $$apps.load();
        if (page === 'share' && hello.invite) inviteCode(inviteFor).catch(() => {});
      });
      requestAnimationFrame(placeMark);
      // (the apps are there before their tab is first opened)
      if (isOs()) setTimeout(() => $$apps.load(), 1500);
      addEventListener('resize', placeMark);

      // ---------- Buttons ----------
      app.querySelectorAll('[data-key]').forEach((b) => {
        let repeat = 0;
        const stop = () => { clearInterval(repeat); clearTimeout(repeat); repeat = 0; b.classList.remove('pressed'); };
        b.addEventListener('pointerdown', (e) => {
          e.preventDefault();
          b.classList.add('pressed');
          haptic();
          press(b.dataset.key);
          if (b.hasAttribute('data-repeat')) {
            repeat = setTimeout(() => { repeat = setInterval(() => { haptic(); press(b.dataset.key); }, 140); }, 420);
          }
        });
        ['pointerup', 'pointercancel', 'pointerleave'].forEach((t) => b.addEventListener(t, stop));
        b.addEventListener('contextmenu', (e) => e.preventDefault());
      });

      // Power: tap, then tap again within 3 s
      const power = $('#power');
      let armed = 0;
      power.addEventListener('click', () => {
        haptic(true);
        if (armed) {
          clearTimeout(armed); armed = 0; power.classList.remove('armed');
          if (isOs()) toast('Good night');
          press('sleep').then((r) => { if (r?.result === 'ok') { if (!isOs()) toast('Good night'); } else if (isOs() && r?.result && r.result !== 'service') toast('The TV didn’t turn off', true); });
          return;
        }
        power.classList.add('armed');
        toast('Tap again to turn the TV off');
        armed = setTimeout(() => { armed = 0; power.classList.remove('armed'); }, 3000);
      });

      touchpad($('#pad'), press);

      // ---------- Keyboard sheet ----------
      const scrim = $('#scrim');
      const kb = {
        open: false, auto: false, closedAt: 0, closedKey: null, shownKey: null, fresh: false, target: 'field', timer: 0, dismissed: null,
        el: $('#kb'), input: $('#kb-in'),
        keyOf: (f) => `${f.target || 'field'}|${f.app || ''}|${f.hint || ''}|${f.password ? 'p' : ''}`,
        show(f, auto, again) {
          this.auto = !!auto;
          this.warned = false;
          this.target = f?.target || 'field';
          this.shownKey = f ? this.keyOf(f) : null;
          // (the first line from this opening starts a new one in an app's letter grid)
          this.fresh = true;
          const focused = document.activeElement === this.input;
          // (over another app's letter grid, no field: that app's name too, fc5)
          const over = !f && isOs() && state.own === false && state.appLabel ? state.appLabel : '';
          $('#kb-title').textContent = this.target === 'neon' ? 'Search Neon Tokyo' : f?.app ? `Type in ${f.app}` : over ? `Talk or type in ${over}` : 'Type on the TV';
          // (a sign-in on the TV: the phone's own password store offers the name and the password)
          const user = !f?.password && /mail|user|login|account|e-post|användar/i.test(f?.hint || '');
          this.input.type = f?.password ? 'password' : user && /mail|e-post/i.test(f?.hint || '') ? 'email' : 'text';
          this.input.autocomplete = !isOs() ? 'off' : f?.password ? 'current-password' : user ? 'username' : 'off';
          // (a sign-in on an OS box says where it is, names its button and lets the password be
          // seen on the phone: the TV itself only ever shows dots, round 56)
          const signIn = isOs() && (user || f?.password);
          if (user) this.userAt = { app: f?.app || '', at: Date.now() };
          const second = f?.password && this.userAt && this.userAt.app === (f?.app || '') && Date.now() - this.userAt.at < 10 * 60_000;
          const step = $('#kb-step');
          step.hidden = !signIn || !(user || second);
          step.textContent = user ? '1 of 2' : '2 of 2';
          const eye = $('#kb-eye');
          eye.hidden = !(isOs() && f?.password);
          eye.classList.remove('on'); eye.innerHTML = svg('eye'); eye.setAttribute('aria-label', 'Show the password');
          const go = $('#kb-go');
          go.classList.toggle('words', !!signIn);
          go.innerHTML = signIn ? (f?.password ? 'Sign in' : 'Next') : svg('send');
          go.setAttribute('aria-label', signIn ? go.textContent : 'Send');
          this.input.placeholder = f?.hint || (f ? '' : $('#kb-paste') ? 'Type or paste for the TV' : 'Type here to send it to the TV');
          this.input.value = f?.text || '';
          // (Neon Tokyo OS with the bridge up: an app with no text field, Netflix's letter grid,
          // takes the letters as from a keyboard on the box)
          const keysToo = isOs() && state.dpad;
          $('#kb-note').classList.remove('lit');
          $('#kb-note').textContent = f ? (this.target === 'neon' ? 'Results show on the TV as you type.' : f.password && isOs() ? 'The TV shows dots as you type. Your phone can fill it in.' : 'Letters appear on the TV as you type.') : keysToo ? 'Letters go to the app on the TV, as from a keyboard.' : 'Pick a text field on the TV first, or use Search.';
          this.el.classList.add('on'); scrim.classList.add('on');
          this.open = true;
          if (!again) haptic();
          // iOS only opens the keyboard from a tap; an auto-opened sheet waits for one (a sheet
          // that became the next field keeps the keyboard it had)
          if (!auto || (again && focused)) this.input.focus();
        },
        /** How to talk into the sheet, on its own line: a toast lay over the remote's keys behind it (round 60). */
        hint(text) {
          const note = $('#kb-note');
          note.innerHTML = `${svg('mic')}<span>${esc(text)}</span>`;
          note.classList.add('lit');
        },
        update(f, take) {
          if (take && document.activeElement !== this.input) this.input.value = f.text || '';
          else if (take && !this.input.value && f.text) this.input.value = f.text;
        },
        hide() {
          this.el.classList.remove('on'); scrim.classList.remove('on');
          this.open = false; this.closedAt = Date.now();
          this.dismissed = state?.field ? this.keyOf(state.field) : null;
          this.closedKey = this.dismissed;
          this.input.blur();
        },
      };
      const typeNow = (submit) => {
        clearTimeout(kb.timer);
        lastTyped = Date.now();
        const fresh = kb.fresh;
        kb.fresh = false;
        const text = kb.input.value;
        return send('text', { text, submit, fresh }).then((r) => {
          // (on an OS box it says so at the first letter nothing took, not only after Go)
          if (r?.result === 'none' && (submit || (isOs() && !kb.warned))) { kb.warned = true; toast('Nothing on the TV takes text right now', true); }
          // (an app's letter grid has no é or @: accents go plain, the rest is said once)
          else if (r?.result === 'keys' && !kb.warned) {
            const left = [...new Set([...text.normalize('NFD').replace(/\p{Mn}+/gu, '').replace(/[ßæøłđ]/gi, '')].filter((c) => !/[A-Za-z0-9 ]/.test(c)))];
            if (left.length) { kb.warned = true; toast(`The app’s keys have no ${left.slice(0, 3).join(' ')}: left out`, true); }
          }
          return outcome(r);
        });
      };
      kb.input.addEventListener('input', () => { lastTyped = Date.now(); clearTimeout(kb.timer); kb.timer = setTimeout(() => typeNow(false), 140); });
      kb.input.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); typeNow(true); haptic(true); if (kb.target !== 'neon') kb.hide(); else kb.input.blur(); } });
      $('#kb-go').addEventListener('click', () => { typeNow(true); haptic(true); kb.hide(); });
      $('#kb-close').addEventListener('click', () => kb.hide());
      // What was copied on the phone goes in where the cursor is, and to the TV at once
      $('#kb-paste')?.addEventListener('click', async () => {
        haptic(true);
        let text = '';
        try { text = String((phoneApp ? await phoneApp.paste() : await navigator.clipboard.readText()) || ''); } catch { /* said below */ }
        text = text.replace(/\s+/g, ' ').trim().slice(0, 500);
        if (!text) { toast('Nothing copied on the phone'); return; }
        const i = kb.input, a = i.selectionStart ?? i.value.length, b = i.selectionEnd ?? a;
        i.value = i.value.slice(0, a) + text + i.value.slice(b);
        typeNow(false);
      });
      $('#kb-eye').addEventListener('click', (e) => {
        const eye = e.currentTarget, shown = kb.input.type === 'password';
        kb.input.type = shown ? 'text' : 'password';
        eye.classList.toggle('on', shown); eye.innerHTML = svg(shown ? 'eyeoff' : 'eye');
        eye.setAttribute('aria-label', shown ? 'Hide the password' : 'Show the password');
        kb.input.focus();
      });
      scrim.addEventListener('click', () => { kb.hide(); voice.stop(); alongSheet.hide(); lockSheet.hide(); });
      $('#kbd').addEventListener('click', () => { haptic(); kb.show(state.field || null, false); });

      // ---------- Search ----------
      const q = $('#q');
      const whereSay = {
        smart: 'Say or type anything: <b>open YouTube</b>, <b>play lofi on Spotify</b>, or a film or series to find in Neon Tokyo.',
        neon: 'Films and series from your addons, in Neon Tokyo on the TV.',
        youtube: 'Opens YouTube on the TV with your search.',
        spotify: 'Opens Spotify on the TV with your search.',
        'youtube music': 'Opens YouTube Music on the TV with your search.',
        tv: 'Google TV’s own search, across every app.',
      };
      // (Neon Tokyo OS has no Google TV search: its own Anything is the box-wide one)
      if (isOs()) { $('#where .chip[data-where="tv"]')?.remove(); delete whereSay.tv; }
      const setWhere = (w) => {
        where = whereSay[w] ? w : 'smart';
        store.set(WHERE, where);
        $('#where').querySelectorAll('.chip').forEach((c) => c.classList.toggle('on', c.dataset.where === where));
        $('#where-say').innerHTML = whereSay[where];
      };
      $('#where').addEventListener('click', (e) => { const c = e.target.closest('.chip'); if (c) { haptic(); setWhere(c.dataset.where); } });
      setWhere(where);
      // A box that plays links (Neon Tokyo OS): paste one from YouTube, YouTube Music or Spotify
      if (hello.links) {
        q.placeholder = 'Search, or paste a link';
        const links = document.createElement('p');
        links.className = 'say';
        links.innerHTML = 'Paste any link: <b>YouTube</b>, <b>YouTube Music</b>, <b>Spotify</b> and video files play on the TV, an <b>IMDb</b> or <b>Stremio</b> link opens the film or series, and another site\u2019s page opens in its TV app (Netflix, SVT Play) or is looked up by its name.';
        $('#where-say').after(links);
        // Straight from the share menu: an iPhone Shortcut that sends what is shared to this
        // address, made once in the Shortcuts app (a page can't add one to the share menu itself)
        const address = `${location.origin}/api/send?k=${encodeURIComponent(key)}&url=`;
        const share = document.createElement('div');
        share.className = 'share-steps';
        // Android: a page on the box's http address can't be put in the share menu (that needs an
        // installed web app on https), so the steps are copy and paste; an iPhone makes a Shortcut
        const android = /android/i.test(navigator.userAgent);
        if (android) share.innerHTML = `
          <button class="row" id="share-open" aria-expanded="false">${svg('apps')}<span>Send from another app</span>${svg('send')}</button>
          <div class="steps" id="share-steps" hidden>
            <ol class="say">
              <li>In YouTube, Spotify, IMDb or Chrome, tap <b>Share › Copy link</b>.</li>
              <li>Come back here and paste it in <b>Search</b>${shareTab ? '' : ' above'}. It opens on the TV.</li>
            </ol>
            ${shareTab ? '' : `<p class="say">In YouTube you can also tap <b>Cast</b> and pick <b>${esc(state.name || 'the TV')}</b>: the phone then becomes the remote for that video.</p>`}
          </div>`;
        else share.innerHTML = `
          <button class="row" id="share-open" aria-expanded="false">${svg('apps')}<span>Send from another app</span>${svg('send')}</button>
          <div class="steps" id="share-steps" hidden>
            <p class="say">Once, on your iPhone, and then <b>Share › Send to TV</b> works from YouTube, Spotify, IMDb or Safari:</p>
            <ol class="say">
              <li>Open <b>Shortcuts</b>, tap <b>+</b>, and name it <b>Send to TV</b>.</li>
              <li>Tap the <b>ⓘ</b> and turn on <b>Show in Share Sheet</b>.</li>
              <li>Add the action <b>Get Contents of URL</b>.</li>
              <li>For its address, paste the address below, then add <b>Shortcut Input</b> right after it.</li>
            </ol>
            <div class="field"><input id="share-url" type="text" readonly value="${esc(address)}"><button class="go" id="share-copy" aria-label="Copy">${svg('copy')}</button></div>
            <p class="say">The first time, the iPhone asks to find devices on your network: allow it.</p>
          </div>`;
        if (shareTab) $('#share-rows').append(share); else links.after(share);
        $('#share-open').addEventListener('click', () => {
          haptic();
          const box = $('#share-steps');
          box.hidden = !box.hidden;
          $('#share-open').setAttribute('aria-expanded', String(!box.hidden));
        });
        $('#share-copy')?.addEventListener('click', async () => {
          haptic(true);
          const field = $('#share-url');
          let copied = false;
          try { await navigator.clipboard.writeText(field.value); copied = true; } catch { /* the page is http: copy the old way */ }
          if (!copied) {
            field.removeAttribute('readonly');
            field.focus();
            field.setSelectionRange(0, field.value.length);
            try { copied = document.execCommand('copy'); } catch { copied = false; }
            field.setAttribute('readonly', '');
            field.blur();
          }
          toast(copied ? 'Address copied' : 'Hold on the address to copy it', !copied);
        });
      }

      // Neon Tokyo OS: "What should we watch?": the TV opens the room, this phone goes in, and
      // the others scan the code on the TV
      if (hello.watch) {
        const watch = document.createElement('button');
        watch.className = 'row';
        watch.id = 'watch';
        watch.innerHTML = `${svg('popcorn')}<span>What should we watch?</span>${svg('send')}`;
        if (shareTab) $('#share-rows').append(watch); else $('#recent-h').before(watch);
        const joinRoom = async (open) => {
          haptic(true);
          if (open) toast('Opening the room on the TV');
          const r = await send('watch', {});
          // (the room's page offers the way back here once the film is on the TV)
          if (r?.url) location.href = `${r.url}#back=${encodeURIComponent(location.href.split('#')[0])}&n=${encodeURIComponent(store.get('nt.name', ''))}`;
          else toast('The TV couldn’t open it', true);
        };
        watch.addEventListener('click', () => joinRoom(!state.room));
        $('#room-note').addEventListener('click', () => joinRoom(false));
      }

      if (shareTab) {
        $('#sn-stop').addEventListener('click', async () => {
          haptic(true);
          const g = guess('share', { share: { ...(state.share || {}), state: 'ready', what: '' } }, (s) => !['mirroring', 'music', 'video', 'connecting'].includes(s.share?.state), 4000);
          const r = await send('share', { stop: true });
          if (r?.result !== 'ok') g?.no();
          if (r?.result === 'ok') toast(r.how || 'Stopped'); else toast('The TV didn’t stop it', true);
        });
        if (hello.sound) {
          const row = document.createElement('button');
          row.className = 'row'; row.id = 'along-open';
          row.innerHTML = `${svg('along')}<span class="two">Take the sound with you<em class="sub"></em></span>${svg('send')}`;
          $('#share-rows').append(row);
          row.addEventListener('click', () => { if (!along.on && told.sound === true) hearAlong(); alongSheet.show(); });
          alongDraw();
        }
        if ($('#lock')) {
          const row = document.createElement('button');
          row.className = 'row'; row.id = 'lock-open';
          row.innerHTML = `${svg('lock')}<span class="two">On your lock screen<em class="sub"></em></span>${svg('send')}`;
          $('#share-rows').append(row);
          row.addEventListener('click', () => lockSheet.show());
          lockDraw();
        }
        if (hello.photos) picture();
        // (the room, then sending from other apps; Share my screen goes on top as it is made)
        ['#watch', '.share-steps'].forEach((sel) => { const el = $(sel); if (el) $('#share-rows').append(el); });
        // YouTube's own Cast: the phone's YouTube app lists the box and becomes its remote
        const yt = document.createElement('div');
        yt.className = 'row info';
        yt.innerHTML = `${svg('tv')}<span class="two">YouTube from your phone<em class="sub">In the YouTube app tap Cast and pick ${esc(state.name || 'the TV')}. The phone becomes the remote.</em></span>`;
        $('#share-rows').append(yt);
        // "Another phone": this phone shows the TV's code, so the next one joins from here
        // without the TV (as any iPhone on the Wi-Fi finds an Apple TV)
        if (hello.invite) {
          const inv = document.createElement('div');
          inv.className = 'invite';
          inv.innerHTML = `
            <button class="row" id="invite-open" aria-expanded="false">${svg('phones')}<span class="two">Another phone<em class="sub">A guest for tonight, or one of your own</em></span>${svg('send')}</button>
            <div class="invite-box" id="invite-box" hidden>
              <div class="chips" id="invite-for"><button class="chip on" data-for="guest">A guest</button><button class="chip" data-for="own">One of ours</button></div>
              <div class="qr" id="invite-qr" role="img" aria-label="Code for another phone"></div>
              <p class="say" id="invite-say"></p>
            </div>
            <div class="list" id="guests" hidden></div>`;
          $('#share-rows').append(inv);
          const words = () => { $('#invite-say').textContent = inviteFor === 'guest'
            ? `They scan it and ring. You let them in on ${state.name || 'the TV'} or here, and their remote is good until the morning.`
            : `Point its camera at this code. Its remote opens, linked to ${state.name || 'the TV'} for good.`; };
          const draw = async () => {
            words();
            const mine = inviteFor;
            let r = null;
            try { r = await inviteCode(mine); } catch { r = null; }
            if (mine !== inviteFor) return;
            if (r?.qr) { $('#invite-qr').innerHTML = r.qr; $('#invite-qr').dataset.for = mine; $('#invite-box').scrollIntoView({ block: 'nearest', behavior: 'smooth' }); }
            else { $('#invite-box').hidden = true; $('#invite-open').setAttribute('aria-expanded', 'false'); toast('The TV couldn’t make a code', true); }
          };
          $('#invite-open').addEventListener('click', () => {
            haptic();
            const box = $('#invite-box');
            box.hidden = !box.hidden;
            $('#invite-open').setAttribute('aria-expanded', String(!box.hidden));
            if (!box.hidden) draw();
          });
          $('#invite-for').addEventListener('click', (e) => {
            const b = e.target.closest('.chip'); if (!b || b.dataset.for === inviteFor) return;
            haptic(); inviteFor = b.dataset.for;
            $('#invite-for').querySelectorAll('.chip').forEach((c) => c.classList.toggle('on', c === b));
            $('#invite-qr').textContent = ''; draw();
          });
          $('#guests').addEventListener('click', async (e) => {
            const b = e.target.closest('[data-bye]'); if (!b) return;
            haptic(true); b.closest('.guest').classList.add('gone');
            const r = await api('door', { bye: b.dataset.bye }).catch(() => ({}));
            if (r.result !== 'ok') { b.closest('.guest')?.classList.remove('gone'); toast('The TV didn’t answer', true); }
          });
        }
        // A guest's own way out
        if (guest) {
          const bye = document.createElement('button');
          bye.className = 'row'; bye.id = 'bye';
          bye.innerHTML = `${svg('close')}<span class="two">Say goodbye<em class="sub">Your light on the TV goes out. Otherwise it does in the morning.</em></span>`;
          $('#share-rows').append(bye);
          bye.addEventListener('click', async () => { haptic(true); es?.close(); await api('bye', {}).catch(() => ({})); over(state.name); });
        }
      }

      // ---------- A picture for the wall (Neon Tokyo OS) ----------
      // One picked here lies on the page as a paper print. Flicked off the phone's top, or by the
      // button, it goes up as its bytes leave, and comes up from the TV's lower edge to hang behind
      // Home. Several go into the album together. The files go as they are, never made smaller.
      function picture() {
        const box = document.createElement('div');
        box.className = 'pic';
        box.innerHTML = `
          <button class="row" id="pic-row">${svg('print')}<span class="two">Pictures for the TV<em class="sub">${guest ? 'One or several, for everyone to see' : 'One behind Home, or several for everyone to see'}</em></span>${svg('send')}</button>
          <input type="file" id="pic-in" accept="image/*" multiple hidden>
          <div class="pic-box" id="pic-box" hidden>
            <div class="pic-table" id="pic-table"></div>
            <p class="say" id="pic-say" aria-live="polite"></p>
            <input class="pic-name" id="pic-name" type="text" maxlength="18" autocomplete="given-name" autocapitalize="words" enterkeyhint="done" placeholder="Your name on them" aria-label="Your name, on the pictures you send" hidden>
            <div class="pic-acts"><button class="pill" id="pic-go"></button><button class="pill quiet" id="pic-alt"></button></div>
          </div>`;
        $('#share-rows').append(box);
        const table = $('#pic-table'), words = $('#pic-say'), go = $('#pic-go'), alt = $('#pic-alt'), called = $('#pic-name');
        // Who sends them, said once: on the paper's foot here and on the TV, in this phone's colour
        called.value = store.get('nt.name', '');
        const sign = () => document.querySelectorAll('.print').forEach((p) => { p.dataset.name = named ? called.value.trim() : ''; });
        called.addEventListener('input', () => { store.set('nt.name', called.value.trim()); sign(); });
        called.addEventListener('keydown', (e) => { if (e.key === 'Enter') called.blur(); });
        const tv = () => state.name || 'the TV';
        let files = [], urls = [], busy = false, step = '', turn = 0, named = false;
        // In the hand and on its way it lies over the whole page, not inside the tab's own edges
        let air = null, landing = 0;
        const lift = () => {
          clearTimeout(landing);
          if (air) return air;
          const card = table.lastElementChild, at = table.getBoundingClientRect(), over = document.createElement('div');
          over.className = 'pic-air';
          over.style.cssText = `left:${at.left}px;top:${at.top}px;width:${at.width}px;height:${at.height}px`;
          air = card.cloneNode(true); air.firstElementChild.decoding = 'sync';
          over.append(air); document.body.append(over);
          card.classList.add('up');
          air.getBoundingClientRect();
          return air;
        };
        const land = (soft) => {
          const a = air; if (!a) return;
          const over = a.parentElement, down = () => { over.remove(); if (air === a) { air = null; table.lastElementChild?.classList.remove('up'); } };
          if (!soft) { down(); return; }
          a.classList.remove('leaving', 'held'); a.style.setProperty('--y', '0px'); a.style.setProperty('--x', '0px');
          clearTimeout(landing); landing = setTimeout(down, 440);
        };
        const show = (st, text, a, b) => {
          step = st; words.textContent = text; go.textContent = a || ''; go.hidden = !a; alt.textContent = b || ''; alt.hidden = !b;
          $('#pic-box').dataset.step = st;
          // (a name only where there are others' to tell it from: on the TV's table)
          if (st !== 'going') { called.hidden = !(st === 'ask' && (files.length > 1 || (guest || state.table))); named = !called.hidden; sign(); } else called.hidden = true;
        };
        const clear = () => { land(false); urls.forEach((u) => URL.revokeObjectURL(u)); urls = []; files = []; table.textContent = ''; $('#pic-box').hidden = true; step = ''; };
        const lay = () => {
          table.textContent = '';
          // (the last picked on top, two more seen under it)
          const top = files.slice(0, 3);
          urls = top.map((f) => URL.createObjectURL(f));
          top.map((f, i) => [f, i]).reverse().forEach(([f, i]) => {
            const card = document.createElement('div');
            card.className = 'print'; card.style.setProperty('--i', i);
            const img = new Image(); img.alt = i ? '' : 'The picture you picked'; img.draggable = false; img.decoding = 'async'; img.src = urls[i];
            img.onerror = () => card.classList.add('blind');
            card.append(img); table.append(card);
          });
          sign();
          return table.lastElementChild;
        };
        const ask = () => {
          if (guest) { show('ask', files.length === 1 ? 'Flick it up to the TV.' : 'They land on the TV from your side, in your colour.', files.length === 1 ? 'Show it on the TV' : `Lay all ${files.length} on the TV`, 'Never mind'); return; }
          // (everyone's lie on the TV just now: one more goes there first)
          if (files.length === 1 && !(guest || state.table)) show('ask', 'Flick it up to the TV.', 'Put it on the wall', 'Only in the album');
          else show('ask', files.length === 1 ? 'Flick it up to the others on the TV.' : 'They land on the TV from your side, in your colour.', files.length === 1 ? 'Lay it with the others' : `Lay all ${files.length} on the TV`, 'Only in the album');
        };
        $('#pic-row').addEventListener('click', () => { haptic(); if (!busy) $('#pic-in').click(); });
        $('#pic-in').addEventListener('change', (e) => {
          const picked = [...(e.target.files || [])]; e.target.value = '';
          if (!picked.length) return;
          clear(); files = picked; turn++;
          const card = lay(); $('#pic-box').hidden = false; ask();
          flick(card);
          requestAnimationFrame(() => $('#pic-box').scrollIntoView({ block: 'nearest', behavior: 'smooth' }));
        });
        // One file, as it is. XHR, since fetch never tells how much has left
        const post = (f, on, table) => new Promise((ok) => {
          const x = new XMLHttpRequest();
          x.open('POST', '/api/photo');
          x.setRequestHeader('X-Neon-Key', key);
          x.setRequestHeader('X-Who', who);
          if (table) { x.setRequestHeader('X-Table', '1'); x.setRequestHeader('X-Owner', encodeURIComponent(called.value.trim().slice(0, 18))); }
          x.setRequestHeader('Content-Type', 'application/octet-stream');
          x.setRequestHeader('X-Name', encodeURIComponent(f.name || 'photo.jpg').slice(0, 300));
          let moved = Date.now();
          const watch = setInterval(() => { if (Date.now() - moved > 30000 && document.visibilityState === 'visible') x.abort(); }, 2000);
          x.upload.onprogress = (e) => { moved = Date.now(); if (e.lengthComputable) on(e.loaded / e.total); };
          const end = (r) => { clearInterval(watch); ok(r); };
          x.onload = () => { if (x.status === 401) { if (wasGuest()) over(); else pair(); end({}); return; } let r = {}; try { r = JSON.parse(x.responseText); } catch {} end(r); };
          x.onerror = x.onabort = () => end({});
          // (read whole first: an iPhone sending straight from its library can stop after the first bytes)
          f.arrayBuffer().then((b) => x.send(b), () => end({ why: 'This phone couldn’t read it' }));
        });
        const hang = async (from = 0) => {
          if (busy) return;
          busy = true; const mine = turn, card = lift();
          show('going', `On its way to ${tv()}`);
          card.style.setProperty('--y', `${from}px`);
          card.classList.add('leaving');
          const way = innerHeight * 0.4 + 260;
          // (it follows its bytes: half the way as they leave, off the edge once the TV has them)
          const r = await post(files[0], (k) => card.style.setProperty('--y', `${from - (way * 0.45) * k}px`));
          if (r.result === 'ok') { card.style.setProperty('--y', `${-way}px`); haptic(true); }
          const w = r.result === 'ok' ? await api('wall', { id: r.id, who, name: called.value.trim().slice(0, 18) }).catch(() => ({})) : {};
          busy = false;
          if (mine !== turn) return;
          if (w.result === 'ok') { haptic(true); show('hangs', `It hangs on ${tv()} now, and lies in its album.`, 'Another one', 'Take it down'); return; }
          land(true); ask();
          words.textContent = r.result === 'ok' ? 'It’s in the album, but the TV couldn’t hang it. Try again.' : `${r.why || 'The TV didn’t answer'}. Try again.`;
        };
        // On the TV's table, one after another: each leaves by the phone's top as its bytes do
        const sendAll = async (from = 0) => {
          if (busy) return;
          busy = true; const mine = turn; let sent = 0, laid = 0, why = '';
          const all = files.slice(), n = all.length;
          for (const f of all) {
            show('going', n > 1 ? `${sent + 1} of ${n} on its way` : `On its way to ${tv()}`);
            const card = lift(), way = innerHeight * 0.4 + 260;
            card.style.setProperty('--y', `${from}px`); card.classList.add('leaving');
            const r = await post(f, (k) => card.style.setProperty('--y', `${from - (way * 0.45) * k}px`), true);
            if (mine !== turn) { busy = false; return; }
            if (r.result === 'ok') { sent++; if (r.table) laid++; card.style.setProperty('--y', `${-way}px`); haptic(true); } else { why = r.why || 'The TV didn’t answer'; land(true); }
            if (r.result === 'ok' || n > 1) {
              // (the next one lies on top, once this one has gone)
              await new Promise((ok) => setTimeout(ok, 320));
              if (mine !== turn) { busy = false; return; }
              land(false); files.shift(); URL.revokeObjectURL(urls.shift());
              if (files.length) { urls.forEach((u) => URL.revokeObjectURL(u)); lay(); } else table.textContent = '';
            }
            from = 0;
          }
          busy = false;
          if (!sent) { if (files.length) { ask(); words.textContent = `${why}. Try again.`; } else show('kept', `${why}. None of them went.`, 'Try others', 'Done'); return; }
          haptic(true);
          const lost = sent < n ? ` ${n - sent} didn’t go: ${why}.` : '';
          show(laid ? 'laid' : 'kept', (laid ? (n === 1 ? 'It lies with the others on the TV.' : `${laid === n ? `All ${n}` : laid} lie on the TV. They find their places in a moment.`)
            : `The TV shows something else, so ${n === 1 ? 'it' : 'they'} went into the album.`) + lost, 'More pictures', 'Done');
        };
        const keep = async () => {
          if (busy) return;
          busy = true; const mine = turn; let sent = 0, why = '';
          const all = files.slice(), n = all.length;
          for (const f of all) {
            show('going', n > 1 ? `${sent + 1} of ${n} on its way` : `On its way to ${tv()}`);
            $('#pic-box').style.setProperty('--sent', '0');
            const r = await post(f, (k) => $('#pic-box').style.setProperty('--sent', k.toFixed(3)));
            if (r.result === 'ok') sent++; else why = r.why || 'The TV didn’t answer';
          }
          busy = false;
          if (mine !== turn) return;
          haptic(true);
          const got = n === 1 ? 'It’s in the album.' : sent === n ? `All ${n} are in the album.` : `${sent} of ${n} are in the album. ${why}.`;
          if (sent) show('kept', got, 'More pictures', 'Done'); else { ask(); words.textContent = `${why}. Try again.`; }
        };
        go.addEventListener('click', () => {
          haptic();
          if (step === 'ask') { if (files.length === 1 && !(guest || state.table)) hang(); else sendAll(); } else $('#pic-in').click();
        });
        alt.addEventListener('click', async () => {
          haptic();
          if (step === 'ask' && !guest) { keep(); return; }
          if (step !== 'hangs') { clear(); return; }
          // (back in the hand at once; the TV's word can still send it up again)
          const card = air;
          land(true); ask(); words.textContent = 'Down again. Home is as it was.';
          const r = await api('wall', { off: true }).catch(() => ({}));
          if (r.result !== 'ok' && step === 'ask' && card) { const c = lift(); c.classList.add('leaving'); c.style.setProperty('--y', `${-(innerHeight * 0.4 + 260)}px`); show('hangs', `${tv()} didn’t take it down.`, 'Another one', 'Take it down'); }
        });
        // The print in the hand: it follows the finger, and goes if it is flicked or carried up
        const flick = (card) => {
          let y0 = 0, x0 = 0, y = 0, at = 0, last = 0, v = 0, held = false;
          card.addEventListener('pointerdown', (e) => { if (busy || step !== 'ask') return; held = true; y0 = e.clientY; x0 = e.clientX; y = 0; v = 0; last = e.clientY; at = e.timeStamp; card.setPointerCapture(e.pointerId); land(false); lift().classList.add('held'); });
          card.addEventListener('pointermove', (e) => {
            if (!held) return;
            y = Math.min(24, e.clientY - y0);
            const dt = e.timeStamp - at; if (dt > 0) { v = 0.6 * v + 0.4 * ((e.clientY - last) / dt); last = e.clientY; at = e.timeStamp; }
            air?.style.setProperty('--y', `${y}px`); air?.style.setProperty('--x', `${(e.clientX - x0) * 0.35}px`);
          });
          const drop = (e) => {
            if (!held) return;
            held = false; air?.classList.remove('held'); air?.style.setProperty('--x', '0px');
            if (e.type === 'pointerup' && (y < -110 || (y < -24 && v < -0.45))) { haptic(true); if ((guest || state.table) || files.length > 1) sendAll(y); else hang(y); } else land(true);
          };
          card.addEventListener('pointerup', drop); card.addEventListener('pointercancel', drop);
        };
      }

      // (the code is there before it is asked for: fetched as the Share tab opens)
      // (a guest's first: it is the safer of the two to show somebody)
      let inviteFor = 'guest';
      const inviteAsked = {};
      function inviteCode(whom) { return inviteAsked[whom] || (inviteAsked[whom] = api(whom === 'guest' ? 'invite?guest=1' : 'invite').then((r) => { if (!r?.qr) inviteAsked[whom] = null; return r; }, (e) => { inviteAsked[whom] = null; throw e; })); }

      // Neon Tokyo OS: "Share my screen": the TV gets ready for this phone (an Android phone's
      // receiver opens on it, an iPhone's page comes up) and the phone says what to tap next
      if (hello.share) {
        const share = document.createElement('button');
        share.className = 'row';
        share.id = 'share';
        share.innerHTML = shareTab ? `${svg('cast')}<span class="two">Share my screen<em class="sub"></em></span>${svg('send')}` : `${svg('cast')}<span>Share my screen</span>${svg('send')}`;
        if (shareTab) { $('#share-now').append(share); shareNow(state.share || { state: 'ready' }); } else $('#recent-h').before(share);
        // Off on the TV: the row says so, and the next tap turns it on (turnOn)
        let turnOn = false;
        const shareSays = (sub) => {
          share.dataset.said = '1';
          share.innerHTML = `${svg('cast')}<span class="two">Share my screen<em class="sub">${esc(sub)}</em></span>${svg('send')}`;
          share.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
        };
        share.addEventListener('click', async () => {
          haptic(true);
          shareSays('Getting the TV ready…');
          const r = await send('share', { phone: /android/i.test(navigator.userAgent) ? 'android' : 'iphone', turnOn });
          // (what to tap next under the row itself: a toast over the rows hid them, round 54)
          if (r?.how && r.result === 'ok') { turnOn = false; shareSays(r.how); }
          else if (r?.how && r.result === 'off') { turnOn = true; shareSays(r.how); }
          else if (r?.how) shareSays(r.how);
          else { shareSays('Tap to try again'); toast('The TV couldn’t get ready for it', true); }
        });
      }

      const recent = () => {
        const list = store.get(RECENT, []);
        $('#recent-h').hidden = !list.length;
        $('#recent').innerHTML = list.map((r) => `<button class="row" data-q="${esc(r)}">${svg('clock')}<span>${esc(r)}</span>${svg('send')}</button>`).join('');
      };
      $('#recent').addEventListener('click', (e) => { const r = e.target.closest('.row'); if (r) { q.value = r.dataset.q; go(r.dataset.q); } });
      recent();

      async function go(text, how = where) {
        text = (text || '').trim();
        if (!text) return;
        haptic(true);
        store.set(RECENT, [text, ...store.get(RECENT, []).filter((r) => r.toLowerCase() !== text.toLowerCase())].slice(0, 8));
        recent();
        q.blur();
        // (the TV takes a second or two over a search: the phone says it went at once)
        if (isOs()) toast(`“${text.length > 34 ? `${text.slice(0, 33)}…` : text}” is on its way to the TV`, false, 6000);
        const r = outcome(await send('search', { q: text, where: how }));
        if (r?.result === 'ok') toast(r.did || 'Sent to the TV');
        else if (r?.result !== 'service') toast('The TV couldn’t search that', true);
      }
      q.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); go(q.value); } });

      // An OS box shows what it has as you type: its apps, films and series, YouTube; tap one
      // and the TV opens it (a link back through search, the way a pasted one goes)
      if (hello.find) {
        const found = $('#found'), page = found.closest('.page');
        let findTimer = 0, asked = '';
        const wants = (kind) => where === 'smart' || (where === 'neon' && (kind === 'titles' || kind === 'live')) || (where === 'youtube' && kind === 'videos');
        // (a programme's start in the TV's own 24-hour time: "19:00", or "Tomorrow 07:30"; the phone's
        // "08:54 AM" stood beside the TV's "08:54", round 57)
        const when = (p) => {
          const d = new Date(p.start), t = d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
          return d.toDateString() === new Date().toDateString() ? t : `Tomorrow ${t}`;
        };
        const fill = (r) => {
          const apps = wants('apps') ? r.apps || [] : [];
          // (the box's quick answer has no films or videos yet: what shows of them stays until the
          // full one comes)
          const keep = !!r.local;
          const titles = wants('titles') ? r.titles || [] : [];
          const videos = wants('videos') ? r.videos || [] : [];
          const games = wants('apps') ? r.games || [] : [];
          // (the household's live channels, with what is on now; the service's own logo over a
          // TV mark that shows when the logo can't load)
          const live = wants('live') ? r.channels || [] : [];
          $('#f-live-h').hidden = !live.length;
          $('#f-live').innerHTML = live.map((c) => `<button class="row f-live" data-live="${esc(c.id)}" data-label="${esc(c.name)}"><span class="logo">${svg('tv')}${c.logo ? `<img alt="" loading="lazy" decoding="async" src="${esc(c.logo)}">` : ''}</span><span class="two">${esc(c.name)}<em class="sub">${c.now ? `Now: ${esc(c.now)}` : 'Live channel'}</em></span>${svg('send')}</button>`).join('');
          $('#f-live').querySelectorAll('img').forEach((img) => img.addEventListener('error', () => img.remove(), { once: true }));
          // ("On TV": programmes on now or in the next hours whose name fits; one on now tunes in,
          // one to come sets a reminder on the TV)
          const shows = wants('live') ? r.shows || [] : [];
          $('#f-shows-h').hidden = !shows.length;
          $('#f-shows').innerHTML = shows.map((p) => `<button class="row f-show${p.reminded ? ' set' : ''}" data-live="${esc(p.id)}" data-start="${p.start}" data-on="${p.on ? 1 : ''}" data-label="${esc(p.title)}" data-when="${esc(when(p))}"><span class="logo">${svg(p.on ? 'tv' : 'bell')}</span><span class="two">${esc(p.title)}<em class="sub">${esc(p.channel)} · ${p.on ? 'On now' : esc(when(p))}</em></span>${p.on ? svg('send') : `<span class="bell-mark">${p.reminded ? 'Reminder set' : 'Remind me'}</span>`}</button>`).join('');
          $('#f-games-h').hidden = !games.length;
          $('#f-games').innerHTML = games.map((g) => `<button class="row f-game" data-game="${esc(g.key)}" data-label="${esc(g.title)}"><span class="logo">${svg('gamepad')}</span><span class="two">${esc(g.title)}<em class="sub">${esc(g.pc ? `On ${g.where}` : g.where)}</em></span>${svg('send')}</button>`).join('');
          $('#f-apps-h').hidden = !apps.length;
          $('#f-apps').innerHTML = apps.map((a) => `<button class="f-app" data-pkg="${esc(a.pkg)}" data-label="${esc(a.label)}"><span class="art"><img alt="" decoding="async" src="/api/icon?pkg=${encodeURIComponent(a.pkg)}&k=${encodeURIComponent(key)}"><b class="letter">${esc((a.label || '?').slice(0, 1))}</b></span><span class="name">${esc(a.label)}</span></button>`).join('');
          // (films come a moment after what the box has itself, and stand first: their row is there
          // from the start, so nothing under a finger moves as they land)
          if (keep && wants('titles') && !$('#f-titles').children.length) {
            $('#f-titles-h').hidden = false;
            $('#f-titles').innerHTML = '<span class="f-title ghost"><span class="poster"></span><span class="name">&nbsp;</span><span class="meta">&nbsp;</span></span>'.repeat(4);
          }
          if (!keep) $('#f-titles-h').hidden = !titles.length;
          if (!keep) $('#f-titles').innerHTML = titles.map((t) => `<button class="f-title" data-link="${esc(t.link)}" data-label="${esc(t.name)}"><span class="poster"><img alt="" loading="lazy" decoding="async" src="${esc(t.poster)}"><b>${esc(t.name)}</b></span><span class="name">${esc(t.name)}</span><span class="meta">${esc(t.year)}${t.type === 'series' ? ' · Series' : ''}</span></button>`).join('');
          if (!keep) $('#f-videos-h').hidden = !videos.length;
          if (!keep) $('#f-videos').innerHTML = videos.map((v) => `<button class="f-video" data-link="${esc(v.link)}" data-label="${esc(v.title)}"><span class="thumb"><img alt="" loading="lazy" decoding="async" src="${esc(v.thumb || '')}">${v.length ? `<i>${esc(v.length)}</i>` : ''}</span><span class="words"><span class="name">${esc(v.title)}</span><span class="meta">${esc(v.channel)}</span></span></button>`).join('');
          found.querySelectorAll('img').forEach((img) => { const done = () => img.classList.add('in'); if (img.complete && img.naturalWidth) done(); else img.addEventListener('load', done, { once: true }); });
          const any = apps.length || titles.length || videos.length || games.length || live.length || shows.length;
          if (keep && !any) return;
          $('#f-none').hidden = !!any;
          $('#f-none').textContent = any ? '' : `Nothing for “${r.q}” yet. Search sends it to the TV.`;
          found.hidden = false;
          page.classList.add('finding');
        };
        const clear = () => { found.hidden = true; page.classList.remove('finding'); asked = ''; };
        const ask = async () => {
          const text = q.value.trim();
          if (text.length < 2 || !['smart', 'neon', 'youtube'].includes(where) || /^https?:\/\//i.test(text)) { clear(); return; }
          if (text === asked) return;
          asked = text;
          let r;
          // (the box's apps, games and channels first, at once; then films and YouTube with them)
          const quick = api(`find?q=${encodeURIComponent(text)}&local=1`).then((l) => { if (q.value.trim() === text && !r) fill(l); }).catch(() => {});
          try { r = await api(`find?q=${encodeURIComponent(text)}`); } catch { $('#f-titles .ghost') && fill({ q: text, titles: [] }); return; }
          await quick;
          if (q.value.trim() === text) fill(r);
        };
        q.addEventListener('input', () => { clearTimeout(findTimer); findTimer = setTimeout(ask, 380); });
        $('#where').addEventListener('click', () => { asked = ''; setTimeout(ask, 0); });
        // A film or a video is handed over (Neon Tokyo OS): its picture leaves by the phone's top
        // at the press, and comes up on the TV with this phone's colour and its owner's name
        const hand = (b, label) => {
          const pic = b.querySelector('.poster, .thumb'), img = pic?.querySelector('img');
          let flew = false;
          if (pic && img?.naturalWidth && !matchMedia('(prefers-reduced-motion: reduce)').matches) {
            flew = true;
            const at = pic.getBoundingClientRect(), off = pic.cloneNode(true);
            off.className = 'handed';
            off.innerHTML = '';
            off.append(img.cloneNode());
            off.style.cssText = `left:${at.left}px;top:${at.top}px;width:${at.width}px;height:${at.height}px`;
            document.body.append(off);
            // (its place stands empty until it has gone)
            pic.animate([{ opacity: .12 }, { opacity: .12, offset: .6 }, { opacity: 1 }], { duration: 1100, easing: 'ease-out' });
            const over = (innerWidth / 2 - at.left - at.width / 2) * .7, gone = -at.bottom - at.height * .6;
            off.animate([
              { transform: 'none', easing: 'cubic-bezier(.3,0,.3,1)' },
              { transform: `translate(${over * .12}px, 6px) scale(1.12) rotate(-1.5deg)`, offset: .3, easing: 'cubic-bezier(.5,0,.9,.6)' },
              { transform: `translate(${over}px, ${gone}px) scale(1.12) rotate(3deg)` },
            ], { duration: 560, fill: 'forwards' }).finished.catch(() => {}).then(() => off.remove());
          }
          return { flew, says: { title: label, art: img?.getAttribute('src') || '', who, name: store.get('nt.name', '') } };
        };
        const pick = (b, how) => {
          haptic(true);
          const typed = q.value.trim();
          if (typed) { store.set(RECENT, [typed, ...store.get(RECENT, []).filter((r) => r.toLowerCase() !== typed.toLowerCase())].slice(0, 8)); recent(); }
          q.blur();
          const label = b.dataset.label;
          const says = how === 'live' ? `Tuning in ${label} on the TV` : `Opening ${label} on the TV`;
          b.classList.add('going');
          const over = how === 'link' && isOs() ? hand(b, label) : null;
          // (a picture seen to leave says it better than words over the rows)
          if (!over?.flew) toast(says, false, 4000);
          (how === 'open' ? send('open', { pkg: b.dataset.pkg }) : how === 'play' ? send('play', { key: b.dataset.game })
            : how === 'live' ? send('live', { id: b.dataset.live }) : send('search', { q: b.dataset.link, where: 'smart', ...over?.says })).then((r) => {
            r = outcome(r);
            b.classList.remove('going');
            if (r?.result === 'ok' || r === 'ok') return;
            if (r?.result !== 'service') toast('The TV couldn’t open it', true);
          });
        };
        found.addEventListener('click', (e) => {
          const app = e.target.closest('.f-app'); if (app) { pick(app, 'open'); return; }
          const game = e.target.closest('.f-game'); if (game) { pick(game, 'play'); return; }
          const ch = e.target.closest('.f-live'); if (ch) { pick(ch, 'live'); return; }
          const show = e.target.closest('.f-show');
          if (show && show.dataset.on) { pick(show, 'live'); return; }
          if (show) {
            haptic(true);
            const was = show.classList.contains('set');
            const bell = (on) => { show.classList.toggle('set', on); show.querySelector('.bell-mark').textContent = on ? 'Reminder set' : 'Remind me'; };
            // (the row itself says it and when on the box: a toast lay over the posters below, round 61)
            const says = (on) => { if (!isOs()) toast(on ? `The TV reminds you at ${show.dataset.when}` : 'Reminder off'); };
            bell(!was); says(!was);
            send('remind', { id: show.dataset.live, start: Number(show.dataset.start) }).then((r) => {
              r = outcome(r);
              const res = r?.result ?? r;
              if (res === 'on' || res === 'off') {
                const on = res === 'on';
                if (on !== !was) { bell(on); says(on); }
              } else { bell(was); toast('The guide no longer has it', true); }
            });
            return;
          }
          const b = e.target.closest('.f-title, .f-video'); if (b) pick(b, 'link');
        });
      }
      // Shared from the phone's share menu on its way here: an OS box opens it where it belongs
      if (sharedText) {
        if (hello.os) go(sharedText, 'smart');
        else toast('This TV opens shared links with Neon Tokyo OS', true, 3200);
      }

      // ---------- Voice ----------
      const voice = makeVoice({
        sheet: $('#voice'), heard: $('#heard'), orb: $('#orb'), note: $('#voice-note'), scrim,
        done: (text) => {
          // A text field on the TV takes what was said; anything else is a command or a search
          if (state.field) { kb.show(state.field, false); kb.input.value = text; typeNow(true); kb.hide(); toast(`Typed “${text}”`); }
          else if (isOs() && state.dpad && state.own === false) { kb.show(null, false); kb.input.value = text; typeNow(false); toast(`Typed “${text}”`); }
          else go(text, 'smart');
        },
        fallback: () => {
          // No speech in this browser: the keyboard's own dictation (the mic key) does it, in the
          // TV's field when one is up (the phone's Search would send it to another app, round fc3),
          // and in another app's letter grid through the box's keys (Netflix's search, fc4)
          const how = 'Tap the mic on your keyboard and talk';
          if (isOs() && state.field) { kb.dismissed = null; kb.show(state.field, false); kb.hint(how); }
          else if (isOs() && state.dpad && state.own === false) { kb.show(null, false); kb.hint(how); }
          else { switchTo('search'); q.focus(); toast('Tap the keyboard\'s mic and talk', false, 3200); }
        },
      });
      $('#mic').addEventListener('click', () => { haptic(true); voice.start(); });
      $('#qmic').addEventListener('click', () => { haptic(true); voice.start(); });
      function switchTo(p) { tabs.querySelector(`.tab[data-page="${p}"]`)?.click(); }

      // ---------- Apps ----------
      const $$apps = {
        loaded: false, now: null,
        async load() {
          if (this.loaded) return;
          this.loaded = true;
          const box = $('#apps');
          // (an OS box's apps as they were last time, at once; the TV's own list then takes over)
          const kept = isOs() ? store.get(APPS, []) : [];
          if (kept.length) this.draw(kept); else box.innerHTML = '<p class="say">Loading the TV’s apps…</p>';
          let list = [];
          try { list = (await api('apps')).apps || []; } catch { this.loaded = false; if (!kept.length) box.innerHTML = '<p class="say">Couldn’t load the apps.</p>'; return; }
          if (isOs()) store.set(APPS, list.map((a) => ({ pkg: a.pkg, label: a.label })));
          if (JSON.stringify(list.map((a) => [a.pkg, a.label])) !== JSON.stringify(kept.map((a) => [a.pkg, a.label]))) this.draw(list);
        },
        draw(list) {
          const box = $('#apps');
          box.innerHTML = list.map((a) => `<button class="app-tile" data-pkg="${esc(a.pkg)}"><span class="art"><img alt="" loading="lazy" decoding="async" src="/api/icon?pkg=${encodeURIComponent(a.pkg)}&k=${encodeURIComponent(key)}"><b class="letter">${esc((a.label || '?').slice(0, 1))}</b></span><span class="name">${esc(a.label)}</span></button>`).join('');
          box.querySelectorAll('img').forEach((img) => {
            const done = () => { if (img.naturalWidth && img.naturalWidth === img.naturalHeight) img.classList.add('icon'); img.classList.add('in'); };
            if (img.complete && img.naturalWidth) done(); else img.addEventListener('load', done, { once: true });
          });
          this.mark(this.now);
        },
        mark(pkg) {
          this.now = pkg;
          document.querySelectorAll('.app-tile').forEach((t) => t.classList.toggle('now', t.dataset.pkg === pkg));
        },
      };
      // (the remote is up with the app's name before the TV has drawn it)
      const openApp = async (pkg, name) => {
        const g = guess('app', { app: pkg, appLabel: name }, (s) => s.app === pkg, 6000);
        toast(`Opening ${name}`);
        const r = outcome(await send('open', { pkg }));
        if (r?.result !== 'ok') { g?.no(); if (r?.result && r.result !== 'service') toast(`The TV couldn’t open ${name}`, true); }
      };
      $('#apps').addEventListener('click', async (e) => {
        const t = e.target.closest('.app-tile');
        if (!t) return;
        haptic(true);
        if (isOs()) { switchTo('remote'); openApp(t.dataset.pkg, t.querySelector('.name').textContent); return; }
        const r = outcome(await send('open', { pkg: t.dataset.pkg }));
        if (r?.result === 'ok') { toast(`Opening ${t.querySelector('.name').textContent}`); switchTo('remote'); }
      });

      // ---------- Your buttons (Neon Tokyo OS) ----------
      // Up to five under the pad, this phone's own: apps, channels and games found in Search, and
      // the sleep timer. They start as the TV's first apps; hold one to change them, hold an app,
      // a channel or a game anywhere on the page to put it among them.
      const mine = hello.os ? makeMine() : null;
      function makeMine() {
        const MINE = 'nt.mine', MAX = 5, row = $('#mine'), sheet = $('#mine-sheet'), set = $('#mine-set'), all = $('#mine-all');
        const good = (b) => b && ['app', 'live', 'game', 'timer'].includes(b.t) && typeof b.label === 'string';
        let list = (store.get(MINE, null) || []).filter(good).slice(0, MAX), apps = store.get(APPS, []), own = store.get(MINE, null) !== null, last = {};
        const first = () => { if (!own) list = [...apps.slice(0, 3).map((a) => ({ t: 'app', id: a.pkg, label: a.label })), ...(hello.timer && !guest && apps.length ? [{ t: 'timer', id: 'timer', label: 'Sleep timer' }] : [])]; };
        const at = (b) => list.findIndex((x) => x.t === b.t && x.id === b.id);
        const left = () => (last.timer > 0 ? Math.max(0, Math.ceil((last.timer - (Date.now() - last.timerAt)) / 60_000)) : 0);
        const face = (b) => (b.t === 'timer' ? `${svg('moon')}<em></em>`
          : b.t === 'game' ? `<b class="name">${esc(b.label)}</b>`
          : `<b class="${b.t === 'app' ? 'letter' : 'name'}">${esc(b.t === 'app' ? (b.label || '?').slice(0, 1) : b.label)}</b>${b.t === 'app' || b.logo ? `<img alt="" decoding="async" draggable="false" src="${esc(b.t === 'app' ? `/api/icon?pkg=${encodeURIComponent(b.id)}&k=${encodeURIComponent(key)}` : b.logo)}">` : ''}`);
        const tile = (b, i) => `<button class="mb ${b.t}" data-i="${i}" aria-label="${esc(b.label)}">${face(b)}</button>`;
        const lit = (box) => box.querySelectorAll('img').forEach((img) => {
          const done = () => { if (!img.naturalWidth) return; if (img.naturalWidth / img.naturalHeight < 1.3) img.classList.add('icon'); img.classList.add('in'); };
          img.addEventListener('error', () => img.remove(), { once: true });
          if (img.complete && img.naturalWidth) done(); else img.addEventListener('load', done, { once: true });
        });
        const draw = () => {
          row.hidden = !list.length && !apps.length;
          row.innerHTML = list.map(tile).join('') + (list.length < MAX ? `<button class="mb more" aria-label="Add a button">${svg('plus')}</button>` : '');
          lit(row); paint(last);
          if (!sheet.classList.contains('on')) return;
          set.innerHTML = list.map((b, i) => `<div class="ms" data-i="${i}">${tile(b, i)}<i class="off">${svg('close')}</i></div>`).join('') + '<div class="ms free"></div>'.repeat(MAX - list.length);
          lit(set); marks();
        };
        const choices = () => [...(hello.timer && !guest ? [{ t: 'timer', id: 'timer', label: 'Sleep timer' }] : []), ...apps.map((a) => ({ t: 'app', id: a.pkg, label: a.label }))];
        const marks = () => { const c = choices(); all.querySelectorAll('.ma').forEach((el) => { const on = at(c[el.dataset.i] || {}) >= 0; el.classList.toggle('on', on); el.setAttribute('aria-pressed', String(on)); }); };
        const keep = () => { own = true; store.set(MINE, list); draw(); };
        const say = (t) => { $('#mine-say').textContent = t; };
        const HOW = 'Drag to change their order, tap to take one away. A channel or a game: hold it in Search.';
        // true when it lies there afterwards
        const add = (b) => {
          if (at(b) >= 0) return true;
          if (list.length >= MAX) return false;
          list.push(b); keep(); return true;
        };
        const paint = (s) => {
          last = s;
          row.querySelectorAll('.mb.app').forEach((b) => b.classList.toggle('now', !!s.app && list[b.dataset.i]?.id === s.app));
          const m = left();
          document.querySelectorAll('.mb.timer').forEach((b) => { b.classList.toggle('set', m > 0); b.querySelector('em').textContent = m > 0 ? `${m} min` : ''; b.setAttribute('aria-label', m > 0 ? `Sleep timer, ${m} minutes left` : 'Sleep timer'); });
        };
        setInterval(() => { if (last.timer > 0 && !document.hidden) paint(last); }, 15_000);
        // Held: [what] under the finger, and the tap that ends the hold does nothing more
        const held = (box, sel, what) => {
          let timer = 0, x = 0, y = 0, was = false;
          const stop = () => { clearTimeout(timer); };
          box.addEventListener('pointerdown', (e) => {
            const el = e.target.closest(sel); was = false; stop();
            if (!el) return;
            x = e.clientX; y = e.clientY;
            timer = setTimeout(() => { was = true; haptic(true); what(el); }, 480);
          });
          box.addEventListener('pointermove', (e) => { if (Math.hypot(e.clientX - x, e.clientY - y) > 9) stop(); });
          for (const k of ['pointerup', 'pointercancel', 'pointerleave', 'scroll']) box.addEventListener(k, stop);
          box.addEventListener('click', (e) => { if (!was) return; was = false; e.stopImmediatePropagation(); e.preventDefault(); }, true);
          box.addEventListener('contextmenu', (e) => { if (e.target.closest(sel)) e.preventDefault(); });
        };
        const put = (b) => {
          const there = at(b) >= 0;
          if (!add(b)) { toast('Your remote has five already. Hold one of them to change it', true, 3200); return; }
          toast(there ? `${b.label} is on your remote already` : `${b.label} is on your remote`);
          const t = tabs.querySelector('.tab[data-page="remote"]');
          if (!there) { t.classList.remove('got'); void t.offsetWidth; t.classList.add('got'); }
        };
        held($('#apps'), '.app-tile', (el) => put({ t: 'app', id: el.dataset.pkg, label: el.querySelector('.name').textContent }));
        held($('#found'), '.f-app, .f-live, .f-game', (el) => put(el.matches('.f-app') ? { t: 'app', id: el.dataset.pkg, label: el.dataset.label }
          : el.matches('.f-game') ? { t: 'game', id: el.dataset.game, label: el.dataset.label }
          : { t: 'live', id: el.dataset.live, label: el.dataset.label, logo: el.querySelector('.logo img')?.getAttribute('src') || '' }));
        held(row, '.mb', () => open());
        row.addEventListener('click', (e) => {
          const b = e.target.closest('.mb'); if (!b) return;
          haptic(true);
          if (b.matches('.more')) { open(); return; }
          const it = list[b.dataset.i]; if (!it) return;
          if (it.t === 'app') { openApp(it.id, it.label); return; }
          if (it.t === 'timer') {
            const m = left(), min = m <= 0 ? 30 : m <= 30 ? 60 : m <= 60 ? 90 : 0;
            const g = guess('timer', { timer: min * 60_000, timerAt: Date.now() }, (s) => (min ? Math.abs((s.timer || 0) - min * 60_000) < 90_000 : !s.timer), 4000);
            toast(min ? `The TV turns off in ${min} min` : 'The TV stays on');
            send('timer', { min }).then((r) => { if (outcome(r)?.result !== 'ok') { g?.no(); if (r?.result && r.result !== 'service') toast('The TV couldn’t set it', true); } });
            return;
          }
          b.classList.add('going'); toast(it.t === 'live' ? `Tuning in ${it.label}` : `Opening ${it.label}`);
          send(it.t === 'live' ? 'live' : 'play', it.t === 'live' ? { id: it.id } : { key: it.id }).then((r) => {
            b.classList.remove('going');
            if (outcome(r)?.result !== 'ok' && r?.result && r.result !== 'service') toast(`The TV couldn’t open ${it.label}`, true);
          });
        });
        function open() {
          sheet.classList.add('on'); scrim.classList.add('on'); say(HOW);
          const c = choices();
          all.innerHTML = c.map((b, i) => `<button class="ma" data-i="${i}"><span class="mb ${b.t}">${face(b)}</span><span class="name">${esc(b.label)}</span></button>`).join('');
          lit(all); draw();
        }
        const close = () => { if (!sheet.classList.contains('on')) return; sheet.classList.remove('on'); scrim.classList.remove('on'); };
        $('#ms-close').addEventListener('click', () => { haptic(); close(); });
        scrim.addEventListener('click', close);
        all.addEventListener('click', (e) => {
          const el = e.target.closest('.ma'); if (!el) return;
          const b = choices()[el.dataset.i], i = at(b);
          haptic(true);
          if (i >= 0) { list.splice(i, 1); keep(); say(HOW); } else say(add(b) ? HOW : 'Five is what fits. Take one away first.');
        });
        // Dragged along the row, the others make room; only tapped, it goes
        set.addEventListener('pointerdown', (e) => {
          const el = e.target.closest('.ms:not(.free)'); if (!el || list.length !== set.querySelectorAll('.ms:not(.free)').length) return;
          e.preventDefault();
          const from = Number(el.dataset.i), x = e.clientX, step = set.children[1].offsetLeft - set.children[0].offsetLeft;
          let to = from, moved = false;
          el.setPointerCapture(e.pointerId);
          const move = (m) => {
            const dx = m.clientX - x;
            if (!moved && Math.abs(dx) < 7) return;
            if (!moved) { moved = true; haptic(); el.classList.add('held'); }
            const was = to;
            to = Math.max(0, Math.min(list.length - 1, Math.round(from + dx / step)));
            if (to !== was) haptic();
            el.style.transform = `translateX(${dx}px) scale(1.08)`;
            [...set.children].forEach((o, i) => { if (o !== el) o.style.transform = i > from && i <= to ? `translateX(${-step}px)` : i < from && i >= to ? `translateX(${step}px)` : ''; });
          };
          const end = (u) => {
            el.removeEventListener('pointermove', move); el.removeEventListener('pointerup', end); el.removeEventListener('pointercancel', end);
            if (u.type === 'pointercancel') { draw(); return; }
            if (moved) { if (to !== from) { list.splice(to, 0, list.splice(from, 1)[0]); keep(); } else draw(); return; }
            haptic(true); list.splice(from, 1); keep();
          };
          el.addEventListener('pointermove', move); el.addEventListener('pointerup', end); el.addEventListener('pointercancel', end);
        });
        const know = (l) => { apps = l; first(); draw(); };
        if (apps.length) know(apps); else draw();
        // (what the TV has now: an app gone from it leaves the row's first choice, never one chosen here)
        api('apps').then((r) => { const l = (r.apps || []).map((a) => ({ pkg: a.pkg, label: a.label })); if (l.length) { store.set(APPS, l); know(l); } }).catch(() => {});
        return { paint, close };
      }
    }
  }

  // ---------- The touchpad ----------
  // A swipe moves one step every 52 px along its main direction, more for a quick flick; a short
  // tap that hardly moved is OK. The light follows the finger and the edge it moves toward glows.
  function touchpad(pad, press) {
    const light = pad.querySelector('.light'), chev = pad.querySelector('.chev');
    const STEP = 52;
    let id = null, sx = 0, sy = 0, ax = 0, ay = 0, t0 = 0, moved = false, axis = null, steps = 0, lastX = 0, lastY = 0, lastT = 0, vx = 0, vy = 0;
    // (OS: a finger that swiped to the pad's edge and rests there keeps stepping, as holding the
    // Siri Remote's edge does: long lists without swiping again and again, function critic)
    let lastDir = null, firedAt = 0, repeating = false, holdTimer = 0;
    // (OS: a finger held still on the pad is OK held, for what opens on a held OK: a game's options,
    // an episode's menu, the source picker; the phone had no way to hold OK, function critic)
    let okTimer = 0, okHeld = false;
    const rot = { up: '0deg', right: '90deg', down: '180deg', left: '270deg' };
    const atEdge = (dir) => {
      const w = pad.clientWidth, h = pad.clientHeight;
      return dir === 'right' ? lastX > w * 0.8 : dir === 'left' ? lastX < w * 0.2 : dir === 'down' ? lastY > h * 0.78 : lastY < h * 0.22;
    };
    const hold = () => {
      if (id === null || !moved || !lastDir) return;
      if (!atEdge(lastDir)) { repeating = false; return; }
      if (performance.now() - firedAt >= (repeating ? 130 : 420)) { repeating = true; fire(lastDir); }
    };
    const fire = (dir) => {
      steps++;
      lastDir = dir; firedAt = performance.now();
      press(dir);
      haptic();
      const edge = pad.querySelector(`.edge.${dir}`);
      edge.classList.add('lit');
      setTimeout(() => edge.classList.remove('lit'), 90);
      chev.style.setProperty('--r', rot[dir]);
      chev.classList.remove('go'); void chev.offsetWidth; chev.classList.add('go');
    };
    const at = (e) => { const r = pad.getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top]; };

    pad.addEventListener('pointerdown', (e) => {
      if (id !== null) return;
      id = e.pointerId;
      pad.setPointerCapture(id);
      [sx, sy] = at(e);
      ax = sx; ay = sy; lastX = sx; lastY = sy; lastT = t0 = performance.now(); vx = vy = 0;
      moved = false; axis = null; steps = 0; lastDir = null; repeating = false;
      clearInterval(holdTimer); clearTimeout(okTimer); okHeld = false;
      if (isOs()) {
        holdTimer = setInterval(hold, 60);
        okTimer = setTimeout(() => {
          if (id === null || moved) return;
          okHeld = true;
          const ring = document.createElement('i');
          ring.className = 'ring held';
          ring.style.left = `${sx}px`; ring.style.top = `${sy}px`;
          pad.append(ring);
          setTimeout(() => ring.remove(), 900);
          press('okhold');
          haptic(true);
        }, 550);
      }
      pad.classList.add('touching', 'used');
      light.style.transform = `translate(${sx}px, ${sy}px)`;
    });
    pad.addEventListener('pointermove', (e) => {
      if (e.pointerId !== id) return;
      const [x, y] = at(e);
      const now = performance.now(), dt = Math.max(1, now - lastT);
      vx = vx * 0.6 + ((x - lastX) / dt) * 0.4; vy = vy * 0.6 + ((y - lastY) / dt) * 0.4;
      lastX = x; lastY = y; lastT = now;
      light.style.transform = `translate(${x}px, ${y}px)`;
      const dx = x - ax, dy = y - ay;
      if (!moved && Math.hypot(x - sx, y - sy) > 10) moved = true;
      if (!moved) return;
      // The axis follows the finger, so an L-shaped swipe can turn a corner
      const nowAxis = Math.abs(dx) > Math.abs(dy) ? 'x' : 'y';
      if (axis && nowAxis !== axis && Math.max(Math.abs(dx), Math.abs(dy)) > STEP * 0.6) { axis = nowAxis; }
      if (!axis) axis = nowAxis;
      if (axis === 'x' && Math.abs(dx) >= STEP) { fire(dx > 0 ? 'right' : 'left'); ax += Math.sign(dx) * STEP; ay = y; }
      else if (axis === 'y' && Math.abs(dy) >= STEP) { fire(dy > 0 ? 'down' : 'up'); ay += Math.sign(dy) * STEP; ax = x; }
    });
    const end = (e) => {
      if (e.pointerId !== id) return;
      id = null;
      const wasHolding = repeating;
      clearInterval(holdTimer); repeating = false; clearTimeout(okTimer);
      if (okHeld) { okHeld = false; pad.classList.remove('touching'); return; }
      pad.classList.remove('touching');
      const dt = performance.now() - t0;
      if (!moved && dt < 450) {
        const [x, y] = at(e);
        const ring = document.createElement('i');
        ring.className = 'ring';
        ring.style.left = `${x}px`; ring.style.top = `${y}px`;
        pad.append(ring);
        setTimeout(() => ring.remove(), 520);
        press('ok');
        haptic(true);
        return;
      }
      // A flick glides on a little, like the Siri Remote: up to four more steps
      const v = axis === 'x' ? vx : vy;
      const speed = Math.abs(v);
      if (e.type === 'pointerup' && speed > 0.9 && moved && !wasHolding) {
        const extra = Math.min(4, Math.floor((speed - 0.6) * 2.2));
        const dir = axis === 'x' ? (v > 0 ? 'right' : 'left') : (v > 0 ? 'down' : 'up');
        for (let i = 0; i < extra; i++) setTimeout(() => fire(dir), 70 * (i + 1) + i * i * 12);
      }
    };
    pad.addEventListener('pointerup', end);
    pad.addEventListener('pointercancel', end);
    pad.addEventListener('contextmenu', (e) => e.preventDefault());
  }

  // ---------- Voice ----------
  // Safari's speech recognition where it is allowed; it needs a secure page, which the TV's
  // page (http) is not, so there the keyboard's dictation key takes over.
  function makeVoice({ sheet, heard, orb, note, scrim, done, fallback }) {
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    let rec = null, final = '', active = false;
    const lang = (navigator.language || 'sv-SE').toLowerCase().startsWith('sv') ? 'sv-SE' : (navigator.language || 'en-US');
    const close = () => { sheet.classList.remove('on'); scrim.classList.remove('on'); active = false; };
    return {
      start() {
        if (!SR || !window.isSecureContext) { fallback(); return; }
        try {
          rec = new SR();
          rec.lang = lang;
          rec.interimResults = true;
          rec.maxAlternatives = 1;
          rec.continuous = false;
        } catch { fallback(); return; }
        final = '';
        heard.textContent = 'Listening…'; heard.classList.add('dim');
        note.textContent = 'Try “open YouTube”, “play city pop on Spotify” or a film.';
        orb.classList.remove('quiet');
        sheet.classList.add('on'); scrim.classList.add('on');
        active = true;
        rec.onresult = (e) => {
          let text = '';
          for (let i = 0; i < e.results.length; i++) text += e.results[i][0].transcript;
          final = text.trim();
          heard.textContent = final || 'Listening…';
          heard.classList.toggle('dim', !final);
        };
        rec.onerror = (e) => {
          if (e.error === 'not-allowed' || e.error === 'service-not-allowed') { close(); fallback(); return; }
          orb.classList.add('quiet');
          note.textContent = e.error === 'no-speech' ? 'Didn’t hear anything. Tap the mic and try again.' : 'Couldn’t listen just now.';
          setTimeout(close, 1400);
        };
        rec.onend = () => {
          if (!active) return;
          orb.classList.add('quiet');
          if (final) { haptic(true); setTimeout(() => { close(); done(final); }, 350); }
          else setTimeout(close, 900);
        };
        try { rec.start(); } catch { close(); fallback(); }
      },
      stop() { if (active) { active = false; try { rec?.abort(); } catch { /* gone */ } close(); } },
    };
  }
})();
