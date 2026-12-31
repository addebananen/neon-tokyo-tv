// Neon Party's own worker: the network first, so guests always get the newest page; the copy kept
// here opens it when the connection is poor. Scope: the party page only.
const CACHE = 'neon-party-v2';
const FILES = ['./', 'index.html', 'party.css', 'party.js', 'manifest.webmanifest'];
// A line that is there but stands still gave a guest who came back a blank page: after this long the
// kept copy opens, and the answer, when it comes, is kept for the next time (party critic, 27 Dec)
// (one second of a blank page is already long: critic round 73)
const PATIENCE = 1200;

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(FILES)).catch(() => {}).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil((async () => {
    for (const k of await caches.keys()) if (k.startsWith('neon-party-') && k !== CACHE) await caches.delete(k);
    await self.clients.claim();
  })());
});

// (the page opened from the copy: its own files come from there too for a moment, never an old page
// with a new script)
let fromCopy = 0;
// (and the other way round: the page came new, so its files are waited for longer before an older one is taken)
let fromNet = 0;
const PATIENT = 12000;

self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET' || new URL(req.url).origin !== location.origin) return;
  e.respondWith((async () => {
    const cache = await caches.open(CACHE);
    const page = req.mode === 'navigate';
    // (one copy of each, whatever was asked with it: a song shared to the page made a page of its own, and
    // the oldest of them, long out of date, was the one found)
    const key = page ? './' : new URL(req.url).pathname;
    const kept = () => cache.match(key);
    const net = fetch(req, { cache: 'no-cache' });
    // (kept on the side: a phone with no room for it still gets its answer)
    e.waitUntil(net.then((res) => (res.ok ? cache.put(key, res.clone()) : undefined)).catch(() => {}));
    if (!page && Date.now() - fromCopy < 15000) { const copy = await kept(); if (copy) return copy; }
    const late = Symbol('late');
    try {
      const wait = !page && Date.now() - fromNet < 30000 ? PATIENT : PATIENCE;
      const first = await Promise.race([net, new Promise((r) => setTimeout(() => r(late), wait))]);
      if (first !== late) { if (page) fromNet = Date.now(); return first; }
    } catch { /* no line at all: the copy */ }
    const copy = await kept();
    if (copy) { if (page) fromCopy = Date.now(); return copy; }
    try { return await net; } catch { return (await cache.match('./')) || Response.error(); }
  })());
});
