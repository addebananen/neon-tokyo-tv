// The phone remote's page (web/remote) in a phone's browser, an iPhone's and an Android phone's,
// as the Neon Tokyo OS box serves it and as the Google TV app does (web/test/remote-mock.py stands
// in for the box). It must draw with no script error: on 2026-12-23 an element missing on Android
// stopped the page before it drew, and the phone said "Can't reach the TV".
//
// Usage: node web/test/remote-page.test.cjs   (needs Playwright's Chromium: npm i playwright)
const { chromium, devices } = require('playwright');
const { spawn } = require('child_process');
const path = require('path');

const MOCK = path.join(__dirname, 'remote-mock.py');
const PHONES = ['iPhone 13', 'Pixel 7'];
const failures = [];
const fail = (what) => { failures.push(what); console.log('FAIL ' + what); };
const ok = (what) => console.log('ok   ' + what);

async function serve(port, kind, env = {}) {
  const p = spawn('python3', [MOCK, String(port), kind], { stdio: 'ignore', env: { ...process.env, ...env } });
  for (let i = 0; i < 50; i++) {
    try { const r = await fetch(`http://127.0.0.1:${port}/api/hello`); if (r.ok) return p; } catch {}
    await new Promise((r) => setTimeout(r, 100));
  }
  p.kill();
  throw new Error('the stand-in box did not start');
}

async function visit(browser, port, kind, phone) {
  const name = `${kind} box, ${phone}`;
  const context = await browser.newContext({ ...devices[phone] });
  const page = await context.newPage();
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  // (a picture the stand-in hasn't, an app's icon, is the page's fallback, not a script error)
  page.on('console', (m) => {
    if (m.text().startsWith('Failed to load resource')) return;
    if (m.type() === 'error' || (m.type() === 'warning' && m.text().startsWith('remote'))) errors.push(m.text());
  });
  // (/api/icon: an app with no banner; /missing-logo.png: the mock's channel logo that can't load,
  // on purpose, for the TV mark under it)
  page.on('response', (r) => { const at = new URL(r.url()).pathname; if (r.status() >= 400 && at !== '/api/icon' && at !== '/missing-logo.png') errors.push(`${r.status()} for ${at}`); });
  try {
    await page.goto(`http://127.0.0.1:${port}/#k=testkey`);
    const drew = await page.waitForSelector('#tabs', { timeout: 8000 }).then(() => true, () => false);
    if (!drew) {
      const said = (await page.textContent('body').catch(() => '')).replace(/\s+/g, ' ').trim().slice(0, 120);
      fail(`${name}: the remote did not draw (the page says: ${said})`);
      return;
    }
    ok(`${name}: the remote draws`);
    // (the mock's TV has a room open: an OS page offers to join it, the Google TV app's has none)
    const roomNote = await page.waitForSelector('#room-note:not([hidden])', { timeout: 4000 }).then(() => true, () => false);
    if (kind === 'os' && !roomNote) fail(`${name}: no "join the room" strip while a room is open`);
    else if (kind === 'os') ok(`${name}: a room on the TV is offered to join`);
    // (a room and what plays both up: what plays folds to one line and the pad keeps its room, round 56;
    // Playwright's iPhone 13 is 664 px tall, Safari's toolbars taken off: 80 px before the fold; 130 after it, 158 once the gaps closed up, round 57)
    if (kind === 'os' && roomNote) {
      const pad = await page.waitForFunction(() => document.querySelector('.page.with-room.with-np') && Math.round(document.querySelector('#pad').getBoundingClientRect().height), null, { timeout: 5000 })
        .then((h) => h.jsonValue(), () => 0);
      if (!pad) ok(`${name}: nothing plays on the stand-in, the pad is whole`);
      else if (pad < (name.includes('Pixel') ? 260 : 150)) fail(`${name}: with a room and what plays up the touchpad is ${pad} px`);
      else ok(`${name}: with a room and what plays up the touchpad keeps ${pad} px`);
    }
    else if (roomNote) fail(`${name}: a "join the room" strip on the Google TV app's page`);
    const shareTab = await page.$('.tab[data-page="share"]');
    if (kind === 'os') {
      if (!shareTab) fail(`${name}: no Share tab on the OS box`);
      else {
        await shareTab.click();
        const title = await page.waitForFunction(() => document.querySelector('#sn-title')?.textContent.trim(), null, { timeout: 5000 })
          .then((h) => h.jsonValue(), () => '');
        if (!title) fail(`${name}: the Share tab says nothing about what the TV shows`);
        else ok(`${name}: Share tab says "${title}"`);
        const rows = await page.$$eval('#share-rows .row', (r) => r.length);
        if (rows < 3) fail(`${name}: the Share tab has ${rows} rows (Share my screen, the room, sending)`); else ok(`${name}: ${rows} rows on the Share tab`);
        // "Add another phone": the TV's code on this phone, big enough for another camera
        const inv = await page.$('#invite-open');
        if (!inv) fail(`${name}: no "Add another phone" row`);
        else {
          await inv.click();
          const qr = await page.waitForSelector('#invite-qr svg', { timeout: 5000 }).then(() => true, () => false);
          // (the page scrolls it into view smoothly: on a slow runner that takes a moment)
          const seen = qr && await page.waitForFunction(() => {
            const r = document.querySelector('#invite-qr svg').getBoundingClientRect();
            return r.width >= 150 && r.bottom <= innerHeight && r.top >= 0 ? Math.round(r.width) : null;
          }, null, { timeout: 3000 }).then((h) => h.jsonValue(), () => null);
          if (!qr) fail(`${name}: "Add another phone" showed no code`);
          else if (!seen) fail(`${name}: the code is under 150 px or off the screen`);
          else ok(`${name}: another phone's code shows at ${seen} px`);
          await inv.click();
        }
      }
      await page.click('.tab[data-page="search"]');
      await page.fill('#q', 'dune');
      // (the box's own rows come at once, before the slow films and videos: the mock takes 1.6 s)
      const asked = Date.now();
      const games = await page.waitForSelector('#f-games-h:not([hidden])', { timeout: 6000 }).then(() => Date.now() - asked, () => 0);
      if (!games) fail(`${name}: the search found no games for "dune"`);
      else if (games > 1300) fail(`${name}: the games row waited ${games} ms for the slow sources`);
      else ok(`${name}: the search shows games in ${games} ms`);
      const films = await page.waitForSelector('#f-titles-h:not([hidden])', { timeout: 6000 }).then(() => true, () => false);
      if (!films) fail(`${name}: the films never joined the search`); else ok(`${name}: the films join after`);
      const live = await page.$$eval('#f-live .f-live', (r) => r.length).catch(() => 0);
      if (live < 1 || await page.$eval('#f-live-h', (h) => h.hidden)) fail(`${name}: no Live TV channels in the search`); else ok(`${name}: the search shows ${live} live channels`);
      // On TV: a programme on now tunes in, one to come sets a reminder on the TV
      const shows = await page.$$eval('#f-shows .f-show', (r) => r.map((b) => [b.dataset.on ? 'now' : 'later', b.querySelector('.sub')?.textContent || ''])).catch(() => []);
      if (shows.length !== 2 || shows[0][0] !== 'now' || !/On now/.test(shows[0][1]) || shows[1][0] !== 'later') fail(`${name}: On TV shows ${JSON.stringify(shows)}`);
      else {
        await page.click('#f-shows .f-show:not([data-on="1"])');
        const set = await page.waitForSelector('#f-shows .f-show.set', { timeout: 3000 }).then(() => true, () => false);
        const said = set && await page.$eval('.toast', (t) => t.textContent).catch(() => '');
        if (!set || !/reminds you at/.test(said)) fail(`${name}: Remind me on a programme to come gave ${set ? `"${said}"` : 'no reminder'}`);
        else ok(`${name}: On TV lists a programme on now and one to come, and Remind me sets it ("${said}")`);
      }
      // a search only a programme fits shows it, with no "Nothing for" under it
      await page.fill('#q', 'hockey');
      const hockey = await page.waitForSelector('#f-shows .f-show', { timeout: 3000 }).then(() => true, () => false);
      const none = await page.$eval('#f-none', (n) => !n.hidden).catch(() => true);
      if (!hockey || none) fail(`${name}: "hockey", only a programme, ${hockey ? 'also says Nothing for it' : 'shows no On TV row'}`);
      else ok(`${name}: "hockey" shows its programme alone`);
      await page.fill('#q', '');
    } else if (shareTab) fail(`${name}: a Share tab on the Google TV app's page`);
    else ok(`${name}: no Share tab (not an OS box)`);
    await page.click('.tab[data-page="apps"]');
    await page.waitForTimeout(400);
    await page.click('.tab[data-page="remote"]');
    await page.waitForTimeout(300);
    if (errors.length) fail(`${name}: script errors: ${errors.slice(0, 3).join(' | ')}`);
    else ok(`${name}: no script errors`);
  } finally {
    await context.close();
  }
}

// Typing journeys on an OS box (fc4): a sign-in's password field after Go on the email, and Talk
// over an app's letter grid (Netflix) with no speech in the browser
async function typing(browser, port, kind, phone) {
  const name = `${kind} box, ${phone}`;
  const context = await browser.newContext({ ...devices[phone] });
  // (no speech here, as on the box's plain http page: Talk falls back to the keyboard)
  await context.addInitScript(() => { delete window.SpeechRecognition; delete window.webkitSpeechRecognition; });
  const page = await context.newPage();
  try {
    await page.goto(`http://127.0.0.1:${port}/#k=test`);
    if (kind === 'signin') {
      const up = await page.waitForSelector('#kb.on', { timeout: 6000 }).then(() => true, () => false);
      if (!up) { fail(`${name}: the TV's email field opened no keyboard`); return; }
      await page.click('#kb-in');
      const email = await page.$eval('#kb-in', (i) => `${i.type} ${i.autocomplete}`);
      if (email !== 'email username') fail(`${name}: the email field is "${email}", not an email with the saved name`); else ok(`${name}: the email field offers the saved name`);
      await page.fill('#kb-in', 'adrian@example.se');
      await page.click('#kb-go');
      const pw = await page.waitForFunction(() => {
        const i = document.querySelector('#kb-in');
        return document.querySelector('#kb.on') && i.type === 'password' ? `${i.type} ${i.autocomplete} ${i.value.length}` : null;
      }, null, { timeout: 4000 }).then((h) => h.jsonValue(), () => null);
      if (!pw) fail(`${name}: after Go the password field opened no keyboard`);
      else if (pw !== 'password current-password 0') fail(`${name}: the password sheet is "${pw}"`);
      else ok(`${name}: the password field opens the keyboard with the saved password`);
      // (the sign-in says where it is, names its button, and the eye shows the password on the phone)
      const says = await page.evaluate(() => [document.querySelector('#kb-step')?.hidden ? '' : document.querySelector('#kb-step')?.textContent, document.querySelector('#kb-go')?.textContent.trim(), document.querySelector('#kb-note')?.textContent].join(' | '));
      if (!says.startsWith('2 of 2 | Sign in | The TV shows dots')) fail(`${name}: the password sheet says "${says}"`); else ok(`${name}: the password sheet says "${says}"`);
      await page.fill('#kb-in', 'hunter2');
      await page.click('#kb-eye');
      const seen = await page.$eval('#kb-in', (i) => i.type);
      await page.click('#kb-eye');
      const hid = await page.$eval('#kb-in', (i) => i.type);
      if (seen !== 'text' || hid !== 'password') fail(`${name}: the eye turned the password ${seen}, then ${hid}`); else ok(`${name}: the eye shows the password and hides it again`);
    } else {
      await page.waitForSelector('#mic');
      await page.waitForFunction(() => document.querySelector('#now')?.textContent.includes('Netflix'), null, { timeout: 6000 }).catch(() => {});
      await page.click('#mic');
      const kb = await page.waitForSelector('#kb.on', { timeout: 3000 }).then(() => true, () => false);
      const search = await page.$eval('.tab[data-page="search"]', (t) => t.classList.contains('on'));
      const title = kb && await page.$eval('#kb-title', (t) => t.textContent);
      if (!kb || search) fail(`${name}: Talk over Netflix's letters went to ${search ? "the phone's Search" : 'nothing'}`);
      else if (title !== 'Type in Netflix') fail(`${name}: the sheet over Netflix's letters says "${title}"`);
      else ok(`${name}: Talk over Netflix's letters opens the keyboard, "Type in Netflix"`);
      // its "Tap the mic on the keyboard" toast sits above the sheet, off the sheet's title
      await page.waitForTimeout(800);
      const gap = await page.evaluate(() => {
        const t = document.querySelector('.toast.on'), k = document.querySelector('#kb.on');
        return t && k ? Math.round(k.getBoundingClientRect().top - t.getBoundingClientRect().bottom) : null;
      });
      if (gap === null) fail(`${name}: no toast said how to talk into the keyboard`);
      else if (gap < 0) fail(`${name}: the toast covers the keyboard sheet by ${-gap} px`);
      else ok(`${name}: the toast sits ${gap} px above the keyboard sheet`);
    }
  } finally {
    await context.close();
  }
}

(async () => {
  const browser = await chromium.launch();
  let port = 18230;
  for (const kind of ['os', 'tv']) {
    const box = await serve(++port, kind);
    try {
      for (const phone of PHONES) await visit(browser, port, kind, phone);
    } finally {
      box.kill();
    }
  }
  // The page moves from the box's IP to its name once the phone reaches the name (a browser that
  // resolves neontokyo.local, as an iPhone does over Bonjour)
  {
    const named = await chromium.launch({ args: ['--host-resolver-rules=MAP neontokyo.local 127.0.0.1'] });
    const box = await serve(++port, 'os');
    try {
      const context = await named.newContext({ ...devices['iPhone 13'] });
      const page = await context.newPage();
      await page.goto(`http://127.0.0.1:${port}/#k=test`);
      const moved = await page.waitForURL((u) => u.host === `neontokyo.local:${port}`, { timeout: 8000 }).then(() => true, () => false);
      const draws = moved && await page.waitForSelector('#pad', { timeout: 6000 }).then(() => true, () => false);
      const kept = moved && (await page.evaluate(() => location.hash)).includes('k=');
      if (!moved) fail('os box, iPhone 13: the page stayed on the IP though neontokyo.local answers');
      else if (!draws || !kept) fail(`os box, iPhone 13: on neontokyo.local the remote ${draws ? 'lost its key' : "didn't draw"}`);
      else ok('os box, iPhone 13: the page moves to neontokyo.local and draws there');
      await context.close();
    } finally {
      box.kill();
      await named.close();
    }
  }
  // An open remote (saved to the Home Screen, so it never moved) whose box goes to a new address:
  // once the stream is lost 6 s it finds the box by its name
  {
    const named = await chromium.launch({ args: ['--host-resolver-rules=MAP neontokyo.local 127.0.0.1'] });
    const newPort = ++port, oldPort = ++port;
    const fresh = await serve(newPort, 'os');
    const old = await serve(oldPort, 'os', { NAME_PORT: String(newPort) });
    try {
      const context = await named.newContext({ ...devices['iPhone 13'] });
      await context.addInitScript(() => { Object.defineProperty(navigator, 'standalone', { get: () => true }); });
      const page = await context.newPage();
      await page.goto(`http://127.0.0.1:${oldPort}/#k=test`);
      await page.waitForSelector('#pad', { timeout: 6000 });
      // (a Home Screen remote at an address: it says how to make one by the name)
      const hint = await page.waitForSelector('.banner.name-hint', { timeout: 4000 }).then(() => true, () => false);
      if (!hint) fail('os box, iPhone 13: a Home Screen remote at an address never says to add it again by the name');
      else ok('os box, iPhone 13: a Home Screen remote at an address says to add it again by the name');
      await page.waitForTimeout(600);
      old.kill();
      const t0 = Date.now();
      const moved = await page.waitForURL((u) => u.host === `neontokyo.local:${newPort}`, { timeout: 16000 }).then(() => true, () => false);
      if (!moved) fail(`os box, iPhone 13: an open remote at an address the box left didn't find it by its name (${page.url()})`);
      else ok(`os box, iPhone 13: an open remote whose box moved finds it by its name in ${((Date.now() - t0) / 1000).toFixed(1)} s`);
      await context.close();
    } finally {
      old.kill(); fresh.kill();
      await named.close();
    }
  }
  // The TV is off as the page opens: it says so, and comes back by itself once the box answers
  {
    const box = await serve(++port, 'down');
    try {
      const context = await browser.newContext({ ...devices['iPhone 13'] });
      const page = await context.newPage();
      await page.goto(`http://127.0.0.1:${port}/#k=test`);
      const said = await page.waitForSelector('#again', { timeout: 5000 }).then(() => true, () => false);
      const back = said && await page.waitForSelector('#pad', { timeout: 9000 }).then(() => true, () => false);
      if (!said) fail("down box, iPhone 13: the page didn't say it can't reach the TV");
      else if (!back) fail("down box, iPhone 13: the remote didn't come back by itself once the box answered");
      else ok('down box, iPhone 13: "Can\'t reach the TV", then the remote comes back by itself');
      await context.close();
    } finally {
      box.kill();
    }
  }
  for (const kind of ['signin', 'grid']) {
    const box = await serve(++port, kind);
    try {
      for (const phone of PHONES) await typing(browser, port, kind, phone);
    } finally {
      box.kill();
    }
  }
  await browser.close();
  if (failures.length) {
    console.log(`\n${failures.length} problem(s) with the phone page`);
    process.exit(1);
  }
  console.log('\nThe phone page draws on both phones, for both boxes');
})().catch((e) => { console.error(e); process.exit(1); });
