// The phone remote's page (web/remote) in a phone's browser, an iPhone's and an Android phone's,
// as the Neon Tokyo OS box serves it and as the Google TV app does (web/test/remote-mock.py stands
// in for the box). It must draw with no script error: on 2026-12-23 an element missing on Android
// stopped the page before it drew, and the phone said "Can't reach the TV".
//
// Usage: node web/test/remote-page.test.cjs   (needs Playwright's Chromium: npm i playwright)
const PHOTO = require('path').join(__dirname, '../../.github/scripts/photo-fixture.jpg');
const { chromium, devices } = require('playwright');
const { spawn } = require('child_process');
const path = require('path');

const MOCK = path.join(__dirname, 'remote-mock.py');
const PHONES = ['iPhone 13', 'Pixel 7'];
const failures = [];
const fail = (what) => { failures.push(what); console.log('FAIL ' + what); };
const ok = (what) => console.log('ok   ' + what);

// An Android 11 phone as it came has Chromium 83: one newer sign anywhere stops the whole page there
{
  const js = require('fs').readFileSync(path.join(__dirname, '../remote/remote.js'), 'utf8');
  const at = js.split('\n').findIndex((l) => /(\?\?|\|\||&&)=[^=]|\.replaceAll\(|\.at\(-/.test(l));
  if (at >= 0) fail(`remote.js:${at + 1} uses what an older phone's browser can't read`); else ok('remote.js is readable by an older phone');
}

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
      else if (pad < (name.includes('Pixel') ? 260 : 145)) fail(`${name}: with a room and what plays up the touchpad is ${pad} px`);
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
        // A picture for the wall: it lies there as a print, hangs with a flick, comes down again
        await page.setInputFiles('#pic-in', PHOTO);
        const print = await page.waitForSelector('#pic-table .print', { timeout: 3000 }).catch(() => null);
        if (!print) fail(`${name}: a picked picture never lay on the page`);
        else {
          await page.waitForTimeout(700);
          const at = await print.boundingBox(), cx = at.x + at.width / 2, cy = at.y + at.height / 2;
          const step = (s) => page.waitForSelector(`#pic-box[data-step="${s}"]`, { timeout: 6000 }).then(() => true, () => false);
          await page.mouse.move(cx, cy); await page.mouse.down();
          for (let i = 1; i <= 8; i++) await page.mouse.move(cx, cy - i * 18);
          await page.mouse.up();
          if (!await step('hangs')) fail(`${name}: flicked up, the picture never hung on the TV`);
          else {
            await page.click('#pic-alt');
            const back = await step('ask') && await page.waitForFunction(() => !document.querySelector('.pic-air') && getComputedStyle(document.querySelector('#pic-table .print')).visibility === 'visible', null, { timeout: 3000 }).then(() => true, () => false);
            if (!back) fail(`${name}: taken down, the picture did not come back to the page`); else ok(`${name}: a picture flicked up hangs on the TV, and comes back when taken down`);
          }
          // Several at once: they leave one by one and lie on the TV's table; or only the album has them
          await page.setInputFiles('#pic-in', [PHOTO, PHOTO, PHOTO]);
          await page.fill('#pic-name', 'Adrian');
          const signed = await page.$eval('#pic-table .print:last-child', (p) => p.dataset.name);
          if (signed !== 'Adrian') fail(`${name}: the name is not on the print's foot ("${signed}")`);
          await page.click('#pic-go');
          if (!await step('laid') || !/All 3/.test(await page.textContent('#pic-say'))) fail(`${name}: three pictures for the TV's table: "${await page.textContent('#pic-say')}"`); else ok(`${name}: three pictures lie on the TV`);
          if (await page.$('.pic-air')) fail(`${name}: a picture laid on the TV still hangs over the page`);
          await page.setInputFiles('#pic-in', [PHOTO, PHOTO]);
          await page.click('#pic-alt');
          if (!await step('kept') || !/All 2/.test(await page.textContent('#pic-say'))) fail(`${name}: two pictures for the album: "${await page.textContent('#pic-say')}"`); else ok(`${name}: two pictures go into the album`);
          await page.click('#pic-alt');
        }
        // "Another phone": the TV's code on this phone, big enough for another camera
        const inv = await page.$('#invite-open');
        if (!inv) fail(`${name}: no "Another phone" row`);
        else {
          await inv.click();
          const qr = await page.waitForSelector('#invite-qr svg', { timeout: 5000 }).then(() => true, () => false);
          // (the page scrolls it into view smoothly: on a slow runner that takes a moment)
          const seen = qr && await page.waitForFunction(() => {
            const r = document.querySelector('#invite-qr svg').getBoundingClientRect();
            return r.width >= 150 && r.bottom <= innerHeight && r.top >= 0 ? Math.round(r.width) : null;
          }, null, { timeout: 3000 }).then((h) => h.jsonValue(), () => null);
          if (!qr) fail(`${name}: "Another phone" showed no code`);
          else if (!seen) fail(`${name}: the code is under 150 px or off the screen`);
          else ok(`${name}: another phone's code shows at ${seen} px`);
          await page.click('#invite-for [data-for="own"]');
          const own = await page.waitForSelector('#invite-qr[data-for="own"] svg', { timeout: 5000 }).then(() => true, () => false);
          if (!own || !/for good/.test(await page.textContent('#invite-say'))) fail(`${name}: no code for one of the house's own phones`); else ok(`${name}: a guest's code, and one for the house's own`);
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
      // (their places stand from the start: nothing under them moves as they land)
      const gameAt = () => page.$eval('#f-games', (g) => Math.round(g.getBoundingClientRect().top));
      const ghosts = await page.$$eval('#f-titles .ghost', (g) => g.length), wasAt = await gameAt();
      const films = await page.waitForSelector('#f-titles .f-title[data-link]', { timeout: 6000 }).then(() => true, () => false);
      if (!films) fail(`${name}: the films never joined the search`); else ok(`${name}: the films join after`);
      if (!ghosts) fail(`${name}: no places kept for the films to come`);
      else if (Math.abs(await gameAt() - wasAt) > 40) fail(`${name}: the games moved ${await gameAt() - wasAt} px as the films landed`);
      else ok(`${name}: the films land in ${ghosts} places kept for them, the games stay within ${Math.abs(await gameAt() - wasAt)} px`);
      // A film picked is handed over: its poster leaves by the phone's top at the press, and the box
      // is told what it is, its picture and whose phone sends it
      if (films) {
        await page.waitForFunction(() => document.querySelector('#f-titles .f-title img')?.naturalWidth > 0, null, { timeout: 4000 }).catch(() => {});
        await page.evaluate(() => localStorage.setItem('nt.name', JSON.stringify('Adrian')));
        const told = page.waitForRequest((r) => r.url().endsWith('/api/search') && r.method() === 'POST', { timeout: 4000 }).then((r) => r.postDataJSON(), () => null);
        await page.click('#f-titles .f-title[data-link]');
        const off = await page.waitForSelector('.handed img', { timeout: 1000, state: 'attached' }).then(() => true, () => false);
        const b = await told;
        const words = await page.$eval('.toast', (t) => /^Opening Dune/.test(t.textContent)).catch(() => false);
        await page.waitForTimeout(900);
        const left = await page.$$eval('.handed', (h) => h.length);
        if (!b || b.title !== 'Dune' || !b.art || !/^[a-z0-9]{16}$/.test(b.who || '') || b.name !== 'Adrian') fail(`${name}: the film handed over says ${JSON.stringify(b)}`);
        else if (!off || left) fail(`${name}: the poster ${off ? 'stayed on the page' : 'did not leave at the press'}`);
        else if (words) fail(`${name}: words lie over the rows although the poster was seen to leave`);
        else ok(`${name}: a film is handed over: the poster leaves at the press, with its name, its picture and whose it is`);
      }
      const live = await page.$$eval('#f-live .f-live', (r) => r.length).catch(() => 0);
      if (live < 1 || await page.$eval('#f-live-h', (h) => h.hidden)) fail(`${name}: no Live TV channels in the search`); else ok(`${name}: the search shows ${live} live channels`);
      // On TV: a programme on now tunes in, one to come sets a reminder on the TV
      const shows = await page.$$eval('#f-shows .f-show', (r) => r.map((b) => [b.dataset.on ? 'now' : 'later', b.querySelector('.sub')?.textContent || ''])).catch(() => []);
      if (shows.length !== 2 || shows[0][0] !== 'now' || !/On now/.test(shows[0][1]) || shows[1][0] !== 'later') fail(`${name}: On TV shows ${JSON.stringify(shows)}`);
      else {
        await page.click('#f-shows .f-show:not([data-on="1"])');
        const set = await page.waitForSelector('#f-shows .f-show.set', { timeout: 3000 }).then(() => true, () => false);
        const said = set && await page.$eval('#f-shows .f-show.set .bell-mark', (t) => t.textContent).catch(() => '');
        if (!set || said !== 'Reminder set') fail(`${name}: Remind me on a programme to come gave ${set ? `"${said}"` : 'no reminder'}`);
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

// Every press answers on the page at once, while the box still thinks (30 Dec 2026), and goes back
// when the box says no or never comes to it. Here the box takes 1.2 s over each ask.
async function answers(browser, port, phone) {
  const name = `os box, ${phone}`;
  const context = await browser.newContext({ ...devices[phone] });
  const page = await context.newPage();
  let says = 'ok';
  for (const path of ['key', 'open', 'share', 'remind']) {
    await page.route(`**/api/${path}*`, async (route) => {
      const body = JSON.stringify({ result: says === 'ok' && path === 'remind' ? 'on' : says });
      await new Promise((r) => setTimeout(r, 1200));
      await route.fulfill({ contentType: 'application/json', body }).catch(() => {});
    });
  }
  // What the page shows right after a press, and once the box has said its word
  const at = (js) => page.evaluate(js);
  const now = async (what, sel, look, want) => {
    const got = await page.evaluate(async ([sel, look]) => {
      const el = document.querySelector(sel), read = new Function(`return ${look}`);
      const was = read();
      el.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true }));
      el.dispatchEvent(new PointerEvent('pointerup', { bubbles: true }));
      el.click();
      await new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
      return [was, read()];
    }, [sel, look]);
    if (!want(...got)) fail(`${name}: ${what} showed ${JSON.stringify(got[1])} (was ${JSON.stringify(got[0])}) while the box was still thinking`);
    else ok(`${name}: ${what} answers at once (${JSON.stringify(got[0])} to ${JSON.stringify(got[1])})`);
    return got[0];
  };
  const goesBack = async (what, look, was) => {
    const back = await page.waitForFunction(([look, was]) => new Function(`return ${look}`)() === was, [look, was], { timeout: 4000 }).then(() => true, () => false);
    if (!back) fail(`${name}: ${what} never went back (${JSON.stringify(await at(`(() => ${look})()`))})`); else ok(`${name}: ${what} goes back when the box doesn't do it`);
  };
  try {
    await page.goto(`http://127.0.0.1:${port}/#k=test`);
    await page.waitForSelector('#np:not([hidden])', { timeout: 6000 });
    const VOL = "document.querySelector('#vol i').style.width", PLAY = "document.querySelector('#np').classList.contains('paused')";
    says = 'none';
    let was = await now('Volume up', '[data-key="volup"]', VOL, (a, b) => parseInt(b, 10) > parseInt(a, 10));
    await goesBack('the volume', VOL, was);
    was = await now('Pause', '#np-pp', PLAY, (a, b) => a === false && b === true);
    await goesBack('the pause', PLAY, was);
    was = await now('10 s forward', '[data-key="fwd10"]', "document.querySelector('#np-at').style.width", (a, b) => parseFloat(b) - parseFloat(a) > 2);
    // Stop on the Share tab
    await page.click('.tab[data-page="share"]');
    was = await now('Stop sharing', '#sn-stop', "document.querySelector('#sn-title').textContent", (a, b) => a !== b && b === 'Ready to share');
    await goesBack('the sharing', "document.querySelector('#sn-title').textContent", was);
    // An app: the remote is up with its name, and the old one again if the box can't open it
    await page.click('.tab[data-page="apps"]');
    await page.waitForSelector('.app-tile', { timeout: 5000 });
    was = await now('Opening Spotify', '.app-tile[data-pkg="com.spotify.tv.android"]', "document.querySelector('#now').textContent + '|' + document.querySelector('.tab.on').dataset.page",
      (a, b) => b === 'On the TV: Spotify|remote');
    await goesBack("the app's name", "document.querySelector('#now').textContent", was.split('|')[0]);
    // (the apps of last time are there before the box has said them again)
    await page.route('**/api/apps*', async (route) => { await new Promise((r) => setTimeout(r, 3000)); await route.continue().catch(() => {}); });
    await page.reload();
    await page.waitForSelector('#tabs', { timeout: 6000 });
    await page.click('.tab[data-page="apps"]');
    const kept = await page.waitForSelector('.app-tile', { timeout: 400 }).then(() => true, () => false);
    if (!kept) fail(`${name}: the Apps tab waited for the box though this phone knows its apps`); else ok(`${name}: the Apps tab shows last time's apps at once`);
    // A soundbar whose volume the box can't read back: after two guesses it never came to, no more
    await page.click('.tab[data-page="remote"]');
    says = 'ok';
    await page.waitForSelector('#np:not([hidden])', { timeout: 6000 });
    for (let i = 0; i < 2; i++) { was = await at(VOL); await page.click('[data-key="volup"]'); await page.waitForFunction(([l, w]) => new Function(`return ${l}`)() === w, [VOL, was], { timeout: 4000 }).catch(() => {}); await page.waitForTimeout(2000); }
    was = await at(VOL);
    await page.click('[data-key="volup"]');
    await page.waitForTimeout(60);
    if (await at(VOL) !== was) fail(`${name}: the volume bar still guesses where the TV's own never moves`); else ok(`${name}: the volume bar stops guessing where the TV's own never moves`);
  } catch (e) {
    fail(`${name}: the answers' test stopped: ${e.message.split('\n')[0]}`);
  } finally {
    await context.close();
  }
}

// Your buttons: the row under the pad, this phone's own (made, moved, held in from Search, the timer's minutes)
async function ownButtons(browser, port, phone) {
  const name = `os box, ${phone}`;
  const context = await browser.newContext({ ...devices[phone] });
  const page = await context.newPage();
  page.on('pageerror', (e) => fail(`${name}: your buttons: ${e.message}`));
  const kept = () => page.evaluate(() => (JSON.parse(localStorage.getItem('nt.mine') || 'null') || []).map((b) => b.label).join(','));
  try {
    await page.goto(`http://127.0.0.1:${port}/#k=test`);
    await page.waitForSelector('#mine .mb.timer', { timeout: 8000, state: 'attached' });
    await page.evaluate(() => { document.querySelector('#room-note').hidden = true; document.querySelector('#room-note').parentElement.classList.remove('with-room'); });
    const pad = await page.$eval('#pad', (e) => e.offsetHeight);
    if (pad < 180) fail(`${name}: the pad is ${pad} px tall under the song and over the buttons`); else ok(`${name}: three apps, the timer and a plus, and the pad keeps its room`);
    await page.click('#mine .mb.timer');
    if (await page.textContent('#mine .mb.timer em') !== '30 min') fail(`${name}: the sleep timer says "${await page.textContent('#mine .mb.timer em')}" on the press`); else ok(`${name}: the sleep timer counts from the press`);
    if (await kept()) fail(`${name}: the first buttons were kept before anyone chose them`);
    await page.click('#mine .mb.more');
    await page.waitForTimeout(500);
    const was = await page.$$eval('#mine-set .ms:not(.free) .mb', (l) => l.map((b) => b.getAttribute('aria-label')));
    const box = await (await page.$('#mine-set .ms')).boundingBox();
    await page.mouse.move(box.x + 20, box.y + 20); await page.mouse.down(); await page.mouse.move(box.x + 30 + box.width * 1.15, box.y + 20, { steps: 6 }); await page.mouse.up();
    const now = await kept();
    if (!now.startsWith(`${was[1]},${was[0]},`)) fail(`${name}: dragged past its neighbour the row is "${now}"`); else ok(`${name}: a button is moved along the row`);
    await page.click('#ms-close'); await page.waitForTimeout(450);
    await page.click('.tab[data-page="search"]'); await page.fill('#q', 'dune');
    await page.waitForSelector('#f-live .f-live', { timeout: 6000 }); await page.waitForTimeout(2600);
    // (the full answer has drawn the list again by now)
    const ch = await page.$('#f-live .f-live');
    await ch.scrollIntoViewIfNeeded(); const at = await ch.boundingBox();
    await page.mouse.move(at.x + 60, at.y + 18); await page.mouse.down(); await page.waitForTimeout(620); await page.mouse.up();
    if (!/,SVT1 HD$/.test(await kept()) || await page.$('.going')) fail(`${name}: a channel held in Search: "${await kept()}"`); else ok(`${name}: a channel held in Search lies on the remote, and isn't tuned in`);
    await page.click('.tab[data-page="remote"]'); await page.waitForTimeout(350);
    const cut = await page.$$eval('#mine .mb', (l) => l.length !== 5 || l.some((b) => b.getBoundingClientRect().right > innerWidth - 8));
    if (cut) fail(`${name}: the five buttons don't stand whole`);
  } catch (e) { fail(`${name}: your buttons: ${e.message.split('\n')[0]}`); } finally { await context.close(); }
}

// Typing journeys on an OS box (fc4): a sign-in's password field after Go on the email, and Talk
// over an app's letter grid (Netflix) with no speech in the browser
/** The TV's sound along on the phone: a tap and it plays, the living room quiet, and back again. */
async function goesAlong(browser, port, phone) {
  const name = `os box, ${phone}`;
  const context = await browser.newContext({ ...devices[phone] });
  const page = await context.newPage();
  try {
    await page.goto(`http://127.0.0.1:${port}/#k=test`);
    const asked = () => page.evaluate(() => fetch('/mock/sound').then((r) => r.json()));
    const shot = async (n) => { if (process.env.ALONG_SHOTS) { await page.waitForTimeout(900); await page.screenshot({ path: `${process.env.ALONG_SHOTS}/${n}-${phone.replace(/\W+/g, '').toLowerCase()}.png` }); } };
    const button = await page.waitForSelector('#np-along', { timeout: 8000 }).catch(() => null);
    if (!button) return fail(`${name}: what plays can't be taken along`);
    const room = await page.evaluate(() => { const b = document.querySelector('#np-along').getBoundingClientRect(); return [...document.querySelectorAll('.np-words, .np-keys .nk')].some((e) => { const r = e.getBoundingClientRect(); return r.width && r.left < b.right - 1 && r.right > b.left + 1 && r.top < b.bottom - 1 && r.bottom > b.top + 1 && !(e.matches('.np-words') && parseFloat(getComputedStyle(e).paddingRight) > 40); }); });
    if (room) fail(`${name}: the headphones lie over what stands beside them`);
    await shot('along-card');
    await button.click();
    const coming = await page.$eval('#al-me', (e) => e.classList.contains('lit'));
    const here = await page.waitForFunction(() => document.querySelector('#al-me small').textContent === 'On', null, { timeout: 9000 }).then(() => true, () => false);
    const url = (await asked()).filter((x) => x.startsWith('/api/sound')).pop() || '';
    if (!coming || !here || !/who=[a-z0-9]{16}/.test(url) || !/quiet=0/.test(url)) return fail(`${name}: the sound never came along (${coming}, ${here}, ${url})`);
    ok(`${name}: the sound comes along at a tap`);
    await shot('along-both');
    await page.click('#al-room');
    const still = await page.waitForFunction(() => fetch('/mock/sound').then((r) => r.json()).then((x) => x.at(-1) === 'quiet'), null, { timeout: 4000 }).then(() => true, () => false);
    if (!still || await page.textContent('#al-room small') !== 'Quiet') fail(`${name}: the living room isn't quiet (${await asked()})`); else ok(`${name}: the living room goes quiet`);
    await shot('along-quiet');
    await page.click('#al-me');
    const gone = await page.waitForFunction(() => fetch('/mock/sound').then((r) => r.json()).then((x) => x.at(-1) === 'gone'), null, { timeout: 9000 }).then(() => true, () => false);
    if (!gone || await page.textContent('#al-me small') !== 'Off') fail(`${name}: the sound never went back (${await asked()})`); else ok(`${name}: and back to the TV`);
    await page.click('#al-close');
    await page.click('.tab[data-page="share"]');
    await shot('along-row');
  } finally { await context.close(); }
}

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
      else if (title !== 'Talk or type in Netflix') fail(`${name}: the sheet over Netflix's letters says "${title}"`);
      else ok(`${name}: Talk over Netflix's letters opens the keyboard, "Talk or type in Netflix"`);
      // how to talk is said on the sheet's own line, nothing laid over the keys behind it (round 60)
      await page.waitForTimeout(800);
      const said = await page.evaluate(() => ({
        note: document.querySelector('#kb-note.lit')?.textContent || '', toast: document.querySelector('.toast.on')?.textContent || '',
      }));
      if (!/mic on your keyboard/.test(said.note)) fail(`${name}: the sheet doesn't say how to talk into the keyboard ("${said.note}")`);
      else if (said.toast) fail(`${name}: a toast lies over the page behind the sheet ("${said.toast}")`);
      else ok(`${name}: the sheet itself says how to talk`);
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
      if (kind === 'os') for (const phone of PHONES) { await answers(browser, port, phone); await goesAlong(browser, port, phone); await ownButtons(browser, port, phone); }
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
  // A guest scans tonight's code and rings; a phone of the house lets them in, and later shows them out
  {
    const box = await serve(++port, 'door');
    try {
      const at = `http://127.0.0.1:${port}`, SHOTS = process.env.DOOR_SHOTS;
      const host = await (await browser.newContext({ ...devices['iPhone 13'] })).newPage();
      const her = await (await browser.newContext({ ...devices['iPhone 13'] })).newPage();
      const shot = async (p, n, ms = 0) => { if (SHOTS) { await p.waitForTimeout(ms); await p.screenshot({ path: `${SHOTS}/${n}.png` }); } };
      const there = (p, sel, ms = 5000) => p.waitForSelector(sel, { timeout: ms }).then(() => true, () => false);
      await host.goto(`${at}/#k=test`);
      await host.waitForSelector('#pad');
      await her.goto(`${at}/#g=lastweek`);
      await her.click('#door-go');
      if (!await there(her, '.door[data-step="old"]')) fail('door box: an old code still rings'); else ok('door box: an old code says so');
      await shot(her, 'phone-door-old', 400);
      await her.goto('about:blank');
      await her.goto(`${at}/#g=tonight`);
      await her.fill('#door-name', 'Emma');
      await shot(her, 'phone-door-plain', 1200);
      await her.setInputFiles('#door-face', PHOTO);
      if (!await there(her, '.door .pane img')) fail('door box: a face taken at the door is not in the window');
      await shot(her, 'phone-door', 1200);
      await her.click('#door-go');
      const rang = await there(host, '.ringing') && /Emma/.test(await host.textContent('.ringing .words')) && await there(host, '.ringing .pane img');
      if (!rang || !await there(her, '.door[data-step="ring"]')) fail("door box: the ring didn't reach the house's phone"); else ok('door box: a guest rings, and the phone of the house says who');
      await shot(her, 'phone-door-ring', 500); await shot(host, 'phone-door-host', 300);
      await host.click('.ringing .no');
      if (!await there(her, '.door[data-step="name"]') || !/Not just now/.test(await her.textContent('#door-h'))) fail('door box: "Not now" never reached the guest'); else ok('door box: "Not now", and they may ring again');
      await her.click('#door-go');
      await there(host, '.ringing:not(.away)');
      await host.click('.ringing:not(.away) .yes');
      if (!await there(her, '#pad', 6000)) fail("door box: let in, the guest's remote never came");
      else if (!/k=g\.emma/.test(her.url())) fail(`door box: the guest's own key isn't kept (${her.url()})`); else ok('door box: let in, and the remote is theirs');
      await her.click('.tab[data-page="share"]');
      if (await her.$('#invite-open')) fail('door box: a guest can hand out codes');
      await her.setInputFiles('#pic-in', PHOTO);
      const words = await her.textContent('#pic-go');
      if (!/Show it on the TV/.test(words)) fail(`door box: a guest's picture is offered "${words}"`); else ok("door box: a guest's picture is for the table, not the wall");
      await shot(her, 'phone-door-guest', 400);
      await host.click('.tab[data-page="share"]');
      if (!await there(host, '.guest.awake')) fail('door box: who is in is not on the Share tab'); else ok('door box: who is in stands on the Share tab');
      await host.click('#invite-open'); await there(host, '#invite-qr svg');
      await host.evaluate(() => document.querySelector('#guests').scrollIntoView({ block: 'end' }));
      await shot(host, 'phone-door-invite', 500);
      await her.click('#bye');
      if (!await there(her, '.door[data-step="over"]')) fail('door box: goodbye left the remote up'); else ok('door box: a guest says goodbye');
      const empty = await host.waitForFunction(() => document.querySelector('#guests').hidden, null, { timeout: 4000 }).then(() => true, () => false);
      if (!empty) fail('door box: who left is still listed');
      await shot(her, 'phone-door-over', 300);
      await host.context().close(); await her.context().close();
    } finally {
      box.kill();
    }
  }
  // The Home on the TV lights the page; the page keeps it to its next opening, and a Deep Blue Home gives the page its own blue back
  {
    const box = await serve(++port, 'lit');
    try {
      const context = await browser.newContext({ ...devices['iPhone 13'] });
      const page = await context.newPage();
      const at = `http://127.0.0.1:${port}`;
      const wear = (look) => page.evaluate((l) => fetch('/mock/look', { method: 'POST', body: JSON.stringify(l) }), look);
      const lit = () => page.evaluate(() => [getComputedStyle(document.querySelector('.tab.on') || document.body).getPropertyValue('--lit').trim().replace(/ /g, ''), document.querySelector('meta[name=theme-color]').content.replace(/ /g, ''), document.querySelectorAll('.glow').length].join(' '));
      await page.goto(`${at}/#k=test`);
      await page.waitForSelector('#pad');
      const before = await lit();
      await wear({ lit: '250,157,46', other: '232,240,117', night: '22,14,6', deep: '48,32,16' });
      await page.waitForTimeout(400);
      const during = await lit();
      await page.waitForTimeout(1200);
      const after = await lit();
      if (before !== '57,196,255 rgb(5,10,26) 1' || during !== '250,157,46 rgb(22,14,6) 2' || after !== '250,157,46 rgb(22,14,6) 1') fail(`lit box: the page's light went ${before} > ${during} > ${after}`);
      else ok('lit box: another Home on the TV lights the page, the old light goes out over it');
      await wear({ lit: 'url(x)', other: '1,2,3', night: '1,2,3', deep: '1,2,3' });
      await page.waitForTimeout(1500);
      const odd = await lit();
      if (odd !== before) fail(`lit box: a light that is none left the page at ${odd}`); else ok('lit box: no light, or none it knows, is its own blue');
      await wear({ lit: '250,157,46', other: '232,240,117', night: '22,14,6', deep: '48,32,16' });
      await page.waitForTimeout(300);
      await page.route('**/api/events*', () => {});
      await page.reload();
      await page.waitForTimeout(300);
      const again = await lit();
      if (again !== '250,157,46 rgb(22,14,6) 1') fail(`lit box: opened again the page is ${again}`); else ok('lit box: the next opening is lit from the first frame');
      await context.close();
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
