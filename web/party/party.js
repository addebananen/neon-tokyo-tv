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
    fromTv: 'Från TV:n', linkTitle: 'Från Spotify eller YouTube', linkLede: 'Dela eller kopiera en låt i Spotify, YouTube eller YouTube Music, och lägg in den här. TV:n hittar låten.', linkLists: 'Dela eller kopiera en låt, ett album eller en spellista i Spotify, YouTube eller YouTube Music och lägg den här. TV:n hittar låtarna.',
    paste: 'Klistra in länk', addToQueue: 'Lägg i kön', how1: 'Spotify: <b>⋯</b> på låten → <b>Dela</b> → <b>Kopiera länk</b>', how2: 'YouTube: <b>Dela</b> → <b>Kopiera länk</b>',
    how3: 'Spara den här sidan på hemskärmen, så finns Neon Party i dela-menyn på Android.', tabSearch: 'Sök', tabLink: 'Länk', playNextBtn: 'Spela härnäst', cancel: 'Avbryt', turnsHint: 'Alla turas om: din låt spelas när det är din tur.',
    connecting: 'Ansluter…', codeSix: 'Koden har sex tecken, som KX7-42M', noCrypto: 'Den här webbläsaren saknar kryptering. Prova Safari eller Chrome.',
    tvAway: 'TV:N ÄR INTE ANSLUTEN', tvBack: (n) => (n === 1 ? 'TV:n är tillbaka, din låt är skickad' : `TV:n är tillbaka, ${n} låtar skickade`),
    moved: 'Det är en ny kod på TV:n. Skanna den, så är du med igen. Dina låtar ligger kvar.', overTitle: 'Tack för i kväll!', overLine: (n, m) => `${n === 1 ? '1 låt' : `${n} låtar`} spelades${m ? (m === n && n > 1 ? ', alla dina' : m === 1 ? ', en av dem din' : `, ${m} av dem dina`) : ''}. Tryck på en låt för att öppna den i YouTube Music.`,
    shareList: 'Dela listan', listCopied: 'Listan är kopierad', newRoom: 'Gå med i ett annat party', overHead: 'Låtarna från partyt',
    more: 'Mer', endsAbout: (c) => ` Slutar ungefär ${c}.`, clBanner: 'Inga fler låtar, kön spelas ut.', lastPlan: (c) => `Sista rundan klockan ${c}`, tvPicks: 'TV:n väljer · din låt går först',
    linkHere: 'Skicka länken till TV:n', noSongs: 'Ingen låt hittades.', searchAll: 'Sök album och videor också', shareFirst: 'Gå med i partyt, så skickas låten du delade.', yoursNext: (t) => `Din låt är näst på tur: ${t}`, longTurns: (n) => ` Den räknas som ${n} av dina turer.`,
    mTitle: 'Partyt', mPlan: 'Sista rundan', mNoPlan: 'Inte planerad', mPlanSub: 'Alla får en sista låt då, sen är partyt slut.', mNow: 'Nu', mClose: 'Inga fler låtar', mCloseSub: 'kön spelas ut', mSleep: 'Musiken stannar', mSleepSub: 'Den tonar ut och pausar.', mMin: (n) => `om ${n} min`, mOff: 'Av',
    mGuests: 'Gästerna', mNext: 'Spela härnäst', mOut: 'Ta bort ur kön', mKick: 'Ta bort från partyt', mKickAsk: (n) => `Ta bort ${n} från partyt? Låtarna som väntar går också.`, mSongs: (n) => (n === 1 ? '1 låt på tur' : n ? `${n} låtar på tur` : ''), mHost: 'styr partyt', mAlone: 'Ingen annan är med än.',
    pastTitle: 'Spelat i kväll', pastAll: (n, all) => (all > n ? `Visa de senaste ${n} av ${all}` : `Visa alla ${n}`), playedAt: (c) => `Spelades ${c}`, againAsk: (t, c) => `”${t}” spelades ${c}. Lägga till den igen?`, whichOne: 'Vilken menade du?', someMissing: (n, m) => `${n} låtar hittade, ${m} finns inte på YouTube Music`,
    heldToo: (t) => `${t} · musiken är pausad vid TV:n`, liveToo: (t) => `${t} · efter TV:ns livesändning`, queuedWhen: (p, t, c) => `Spelas ca ${c}, ${T.inQueue(p).toLowerCase()}: ${t}`, playsAt: (c) => `Spelas ca ${c}`,
    firstOf: (n, all) => `De första ${n} av ${all} låtar`, foundN: (n) => `${n} låtar hittade`, notThere: (n) => `${n} finns inte på YouTube Music`, tooLate: (n) => `${n} hann inte slås upp`, listWaits: 'TV:n är inte ansluten. Listan skickas när den är tillbaka', listLater: 'Ingen anslutning just nu. Listan skickas så fort den är tillbaka', allWaits: 'Väntar på TV:n', firstBare: (n) => `De första ${n} låtarna`,
    notSent: 'Kom inte fram till TV:n, försök igen', didLast: 'Sista rundan är på', didLastAt: (c) => `Sista rundan blir ${c}`, didNoPlan: 'Ingen sista runda planerad', didClose: 'Inga fler låtar, kön spelas ut', didOpen: 'Öppet för fler låtar', didPause: 'Nya låtar är pausade', didSleep: (c) => `Musiken stannar ${c}`, didSleepOff: 'Musiken spelar vidare', didOut: (n) => `${n} är borta från partyt`,
    leaveHead: 'Lämna partyt?', leaveSub: (n) => (n === 1 ? 'En av dina låtar väntar i kön.' : `${n} av dina låtar väntar i kön.`), leaveStay: (n) => (n === 1 ? 'Lämna, låt den spelas' : 'Lämna, låt dem spelas'), leaveTake: (n) => (n === 1 ? 'Lämna och ta med låten' : `Lämna och ta med alla ${n}`),
    openAll: 'Öppna som spellista', openPart: (a, b) => `Spellista, låt ${a}–${b}`,
    lastAsk: 'Kalla till sista rundan? Alla får en sista låt, sen är partyt slut.',
    noTake: (t) => `TV:n svarade inte: ${t}`, sendAgain: 'Skickar igen…', passBtn: 'Inget mer från mig', lastBanner: 'Sista rundan! En sista låt var, sen är det slut.', lastMine: 'Sista rundan! Din sista låt ligger i kön.',
    yours: 'Dina låtar', wholeQueue: 'Hela kön', takeAll: 'Ta tillbaka alla', sooner: 'Spela den före min förra', findOther: 'Hitta en annan version', close: 'Stäng',
    onTv: 'På TV:n', longAsk: (t, m) => `”${t}” är ${m} minuter lång. Lägga till den ändå?`, libPrivate: 'Värden delar inte TV:ns låtar i kväll. Sök efter något eget!',
    invite: 'Bjud in fler', inviteLede: 'Låt en kompis skanna koden, eller dela länken.', inviteCode: 'Låt en kompis skanna koden på TV:n.', share: 'Dela länken', linkCopied: 'Länken är kopierad', saveName: 'Byt namn', leaveBtn: 'Lämna partyt', nameSaved: (n) => `Du heter ${n} nu`,
    hostOn: 'Du styr partyt från mobilen nu', hostOff: 'Du styr inte partyt längre', louder: 'Högre', softer: 'Lägre', volIs: (v) => `Volym ${v} %`, volTv: 'Volymen ändras med TV:ns egen fjärr', mEndSong: 'När låten är slut', mEndAlbum: 'När albumet är slut', aOpen: 'Öppet', aLast: 'Sista rundan', aPause: 'Pausat', endBtn: 'Avsluta partyt', endAsk: 'Avsluta partyt för alla? Musiken tonar ut.',
    ended: 'Partyt är slut. Tack för låtarna!', removed: 'Värden tog bort dig från partyt.', scanOnly: 'Värden släpper bara in den som skannar QR-koden på TV:n i kväll.', waitingTv: 'Väntar på TV:n… stämmer koden?', noTv: 'Ingen TV svarade på koden. Kolla koden på TV:n och försök igen.', missed: 'Medan mobilen låg i fickan:', stopsAt: (c) => `Musiken stannar ${c}`, stopsSoon: 'Musiken stannar efter albumet.', timerDone: 'Värdens timer stoppade musiken', passOk: 'Okej, partyt väntar inte på dig', undo: 'Ångra', didDrop: (t) => `Tar bort ”${t}”`, didTake: (n) => `Tar tillbaka ${n} låtar`, theirs: (n, p) => `${n} · ${T.inQueue(p)}`,
    here: (n, names) => `${n} här: ${names}`, youAre: (n) => `Du heter ${n} här, någon annan har redan ditt namn`, meTag: (n) => `${n} (du)`, nowPlaying: 'SPELAS NU', paused: 'PAUSAD', pickedBy: (n) => `VALD AV ${n}`, nothing: 'Inget spelas just nu',
    addFirst: 'Lägg till den första låten!', toTv: 'Ansluter till TV:n…', skipAsk: (t) => `Hoppa över ”${t}”?`,
    add: 'Lägg till', songAway: 'TV:n är inte ansluten. Låten skickas när den är tillbaka', songLater: 'Ingen anslutning just nu. Låten skickas så fort den är tillbaka',
    plays: (t) => `Spelas härnäst: ${t}`, sent: (t) => `Skickad: ${t}`, queuedAt: (p, t) => `${T.inQueue(p)}: ${t}`, playingNow: (t) => `Spelas nu: ${t}`,
    searching: 'Söker…', stillAsking: 'Väntar fortfarande på TV:n…', noAnswer: 'TV:n svarade inte. Är den på?', ytNoAnswer: 'YouTube svarade inte.', listGone: 'Listan finns inte kvar på TV:n.', addAll: (n) => (n > 25 ? 'Lägg till de 25 första' : `Lägg till alla ${n}`), addMore: (n) => `Lägg till ${n} till`, addingAll: 'Lägger till…', allIn: 'Tillagda', tryAgain: 'Försök igen', noHits: 'Inga träffar', slowSearch: 'Lugn, lugn! Vänta en stund innan du söker igen.', emptyQueue: 'Kön är tom. Sök och lägg till något!', thenYt: 'Sen spelar YouTube', openYtm: 'YouTube Music ↗', openYtmLong: 'Öppna låten i YouTube Music',
    loading: 'Hämtar…', emptyList: 'Tom spellista', libHint: 'TV:ns gillade låtar och spellistor visas här när värden är inloggad.', liked: 'Gillade låtar', again: 'Spelat på TV:n', songs: (n) => `${n} låtar`,
    noLink: 'Ingen länk hittades', onlyLinks: 'Bara Spotify- och YouTube-länkar', linkAway: 'TV:n är inte ansluten. Länken skickas när den är tillbaka',
    linkLater: 'Skickas så fort anslutningen är tillbaka', linkSent: 'Skickad till TV:n…', pasteHere: 'Klistra in länken i rutan', lockBanner: 'Värden har pausat nya låtar en stund',
    notes: { slow: 'Lugn, lugn! Vänta en stund innan du lägger till fler.', paused: 'Värden har pausat nya låtar en stund', looking: 'Letar upp låten…',
      other: (m) => `${tidy(m.t)} gick inte att spela på TV:n, en annan version ligger på samma plats`, nottonight: (m) => (m.n === 1 ? 'Sista rundan: en av dina låtar hinns inte med' : `Sista rundan: ${m.n} av dina låtar hinns inte med`), backin: 'Partyt går vidare: dina låtar är tillbaka i kön', oldpage: 'Ladda om sidan, den är från tidigare',
      album: 'TV:n kunde inte läsa listan. Dela en låt, eller sök efter albumet här.', allin: (m) => (m.n === 1 ? '1 låt till i kön' : `${m.n} låtar till i kön`), allthere: 'Alla låtarna ligger redan i kön', listgone: 'Listan finns inte kvar på TV:n', ytaway: 'YouTube svarade inte, försök igen', missing: 'Hittade ingen låt i länken', live: 'Det är en livesändning. Dela en låt.', full: 'Det är fullt på partyt just nu', lastdone: 'Sista rundan: din låt ligger redan i kön', lastone: 'Sista rundan: en låt var', nothost: 'Det styr värden på TV:n', waitsnot: 'Låten väntar inte i kön längre', hosttoo: 'Den gästen är också värd nu',
      unqueuedall: (m) => (m.n === 1 ? 'Din låt är borttagen ur kön' : `Dina ${m.n} låtar är borttagna ur kön`), cantplay: (m) => `${tidy(m.t)} går inte att spela på TV:n`, takenout: (m) => `Värden tog bort ${tidy(m.t)} ur kön`, skippedhere: (m) => `TV:n hoppade över ${tidy(m.t)}`, skippedby: (m) => `${m.n} hoppade över ${tidy(m.t)}`,
      skipsdone: 'Du har hoppat över tre låtar. Låt några spela klart.', busylist: 'TV:n letar upp en annan lista just nu. Försök igen om en stund.',
      held: 'Musiken är pausad från TV:n', closing: 'Inga fler låtar: kön spelas ut, sen är partyt slut',
      tvonly: 'Bara TV:n hoppar över låtar på det här partyt', tvpause: 'Bara TV:n pausar musiken på det här partyt', slowpause: 'Vänta ett ögonblick', behind: 'TV:n visar något annat just nu',
      skipped: 'Någon hoppade precis över', unqueued: 'Borttagen ur kön', notyours: 'Bara den som lade till låten kan ta bort den',
      nothingnext: 'Inget i kön att hoppa till', ended: 'Den låten hade redan tagit slut', playing: 'Den spelas redan nu', already: (m) => m.pos ? `Den ligger redan där: ${T.inQueue(m.pos).toLowerCase()}` : 'Den ligger redan i kön' },
    albums: 'Album', album: 'Album', you: 'Du', yoursOn: 'Din låt spelas nu', takeBack: 'Ta bort ur kön', inQueue: (p) => (p <= 1 ? 'Näst på tur' : `${p}:${(p % 10 === 1 || p % 10 === 2) && p % 100 !== 11 && p % 100 !== 12 ? 'a' : 'e'} i kön`), onNow: 'Spelas', playsIn: (n) => (n <= 1 ? '~1 min' : `~${n} min`), playsInLine: (n) => (n <= 1 ? 'Spelas om cirka 1 min' : `Spelas om cirka ${n} min`),
  },
  en: {
    lede: 'Add songs to the TV from your phone. The code is on the TV.', lblCode: 'Room code', lblName: 'Your name', namePh: 'So others see who picked the song',
    joinBtn: 'Join', changeRoom: 'Change room', skip: 'Skip', pauseBtn: 'Pause', playBtn: 'Play', qPh: 'Search songs, artists or videos', search: 'Search', queue: 'Queue', back: '‹ Back',
    fromTv: 'From the TV', linkTitle: 'From Spotify or YouTube', linkLede: 'Share or copy a song in Spotify, YouTube or YouTube Music and drop it here. The TV finds the song.', linkLists: 'Share or copy a song, an album or a playlist in Spotify, YouTube or YouTube Music and drop it here. The TV finds the songs.',
    paste: 'Paste link', addToQueue: 'Add to queue', how1: 'Spotify: <b>⋯</b> on the song → <b>Share</b> → <b>Copy link</b>', how2: 'YouTube: <b>Share</b> → <b>Copy link</b>',
    how3: 'Add this page to your home screen and Neon Party shows up in Android’s share menu.', tabSearch: 'Search', tabLink: 'Link', playNextBtn: 'Play next', cancel: 'Cancel', turnsHint: 'Everyone takes turns: your song plays when your turn comes.',
    connecting: 'Connecting…', codeSix: 'The code has six characters, like KX7-42M', noCrypto: 'This browser can’t encrypt. Try Safari or Chrome.',
    tvAway: 'THE TV IS OFFLINE', tvBack: (n) => (n === 1 ? 'The TV is back, your song is sent' : `The TV is back, ${n} songs sent`),
    moved: 'There’s a new code on the TV. Scan it and you’re back in. Your songs are still in the queue.', overTitle: 'That was the party', overLine: (n, m) => `${n === 1 ? '1 song' : `${n} songs`} played${m ? (m === n && n > 1 ? ', all of them yours' : m === 1 ? ', one of them yours' : `, ${m} of them yours`) : ''}. Tap one to open it in YouTube Music.`,
    shareList: 'Share the list', listCopied: 'The list is copied', newRoom: 'Join another party', overHead: 'Songs from the party',
    pastTitle: 'Played tonight', pastAll: (n, all) => (all > n ? `Show the last ${n} of ${all}` : `Show all ${n}`), playedAt: (c) => `Played ${c}`, againAsk: (t, c) => `“${t}” played at ${c}. Add it again?`, whichOne: 'Which one did you mean?', someMissing: (n, m) => `${n} songs found, ${m} aren’t on YouTube Music`,
    heldToo: (t) => `${t} · the music is paused at the TV`, liveToo: (t) => `${t} · after the TV’s live stream`, queuedWhen: (p, t, c) => `Plays about ${c}, ${T.inQueue(p).toLowerCase()}: ${t}`, playsAt: (c) => `Plays about ${c}`,
    firstOf: (n, all) => `The first ${n} of ${all} songs`, foundN: (n) => `${n} songs found`, notThere: (n) => `${n} ${n === 1 ? 'isn’t' : 'aren’t'} on YouTube Music`, tooLate: (n) => `${n} couldn’t be looked up in time`, listWaits: 'The TV is offline. The list goes out when it’s back', listLater: 'No connection right now. The list goes out as soon as it’s back', allWaits: 'Waits for the TV', firstBare: (n) => `The first ${n} songs`,
    notSent: 'It didn’t reach the TV, try again', didLast: 'The last round is on', didLastAt: (c) => `Last round at ${c}`, didNoPlan: 'No last round planned', didClose: 'No more songs, the queue plays out', didOpen: 'Open for more songs', didPause: 'Adding songs is paused', didSleep: (c) => `The music stops at ${c}`, didSleepOff: 'The music plays on', didOut: (n) => `${n} is out of the party`,
    leaveHead: 'Leave the party?', leaveSub: (n) => (n === 1 ? 'One of your songs is in the queue.' : `${n} of your songs are in the queue.`), leaveStay: (n) => (n === 1 ? 'Leave, let it play' : 'Leave, let them play'), leaveTake: (n) => (n === 1 ? 'Leave and take it with me' : `Leave and take all ${n} with me`),
    openAll: 'Open as a playlist', openPart: (a, b) => `Playlist, songs ${a}–${b}`,
    lastAsk: 'Call the last round? Everyone gets one last song, then the party is over.',
    more: 'More', endsAbout: (c) => ` Ends about ${c}.`, clBanner: 'No more songs, the queue plays out.', lastPlan: (c) => `Last round at ${c}`, tvPicks: 'The TV picks · your song goes first',
    linkHere: 'Send the link to the TV', noSongs: 'No song found.', searchAll: 'Search albums and videos too', shareFirst: 'Join the party and the song you shared is sent.', yoursNext: (t) => `Your song is next: ${t}`, longTurns: (n) => ` It counts as ${n} of your turns.`,
    mTitle: 'The party', mPlan: 'Last round', mNoPlan: 'Not planned', mPlanSub: 'Everyone gets one last song then, and the party is over.', mNow: 'Now', mClose: 'No more songs', mCloseSub: 'the queue plays out', mSleep: 'The music stops', mSleepSub: 'It fades out and pauses.', mMin: (n) => `in ${n} min`, mOff: 'Off',
    mGuests: 'Guests', mNext: 'Play it next', mOut: 'Take it out', mKick: 'Take them out of the party', mKickAsk: (n) => `Take ${n} out of the party? Their waiting songs go too.`, mSongs: (n) => (n === 1 ? '1 song to come' : n ? `${n} songs to come` : ''), mHost: 'runs the party', mAlone: 'Nobody else is in yet.',
    noTake: (t) => `The TV didn’t answer: ${t}`, sendAgain: 'Sending again…', passBtn: 'Nothing more from me', lastBanner: 'Last round! One more song each, then it’s over.', lastMine: 'Last round! Your last song is in the queue.',
    yours: 'Your songs', wholeQueue: 'The whole queue', takeAll: 'Take them all back', sooner: 'Play it before my last one', findOther: 'Find another version', close: 'Close',
    onTv: 'On the TV', longAsk: (t, m) => `“${t}” is ${m} minutes long. Add it anyway?`, libPrivate: 'The host keeps the TV’s songs to themselves tonight. Search for something of your own!',
    invite: 'Invite more', inviteLede: 'Let a friend scan the code, or share the link.', inviteCode: 'Let a friend scan the code on the TV.', share: 'Share the link', linkCopied: 'The link is copied', saveName: 'Change name', leaveBtn: 'Leave the party', nameSaved: (n) => `You’re ${n} now`,
    hostOn: 'You run the party from your phone now', hostOff: 'You no longer run the party', louder: 'Louder', softer: 'Softer', volIs: (v) => `Volume ${v} %`, volTv: 'The TV’s own remote has the volume', mEndSong: 'After this song', mEndAlbum: 'After this album', aOpen: 'Open', aLast: 'Last round', aPause: 'Paused', endBtn: 'End the party', endAsk: 'End the party for everyone? The music fades out.',
    ended: 'The party is over. Thanks for the songs!', removed: 'The host removed you from the party.', scanOnly: 'Tonight the host lets in only phones that scan the QR code on the TV.', waitingTv: 'Waiting for the TV… is the code right?', noTv: 'No TV answered that code. Check the code on the TV and try again.', missed: 'While your phone was in your pocket:', stopsAt: (c) => `The music stops at ${c}`, stopsSoon: 'The music stops after this album.', timerDone: 'The host’s timer stopped the music', passOk: 'Fine, the party won’t wait for you', undo: 'Undo', didDrop: (t) => `Taking out “${t}”`, didTake: (n) => `Taking back ${n} songs`, theirs: (n, p) => `${n} · ${T.inQueue(p)}`,
    here: (n, names) => `${n} here: ${names}`, youAre: (n) => `You're ${n} here, someone else has your name`, meTag: (n) => `${n} (you)`, nowPlaying: 'NOW PLAYING', paused: 'PAUSED', pickedBy: (n) => `PICKED BY ${n}`, nothing: 'Nothing playing yet',
    addFirst: 'Add the first song!', toTv: 'Connecting to the TV…', skipAsk: (t) => `Skip “${t}”?`,
    add: 'Add', songAway: 'The TV is offline. The song goes out when it’s back', songLater: 'No connection right now. The song goes out as soon as it’s back',
    plays: (t) => `Plays next: ${t}`, sent: (t) => `Sent: ${t}`, queuedAt: (p, t) => `${T.inQueue(p)}: ${t}`, playingNow: (t) => `Playing now: ${t}`,
    searching: 'Searching…', stillAsking: 'Still asking the TV…', noAnswer: 'The TV didn’t answer. Is it on?', ytNoAnswer: 'YouTube didn’t answer.', listGone: 'That list isn’t on the TV any more.', addAll: (n) => (n > 25 ? 'Add the first 25' : `Add all ${n}`), addMore: (n) => `Add ${n} more`, addingAll: 'Adding…', allIn: 'Added', tryAgain: 'Try again', noHits: 'No results', slowSearch: 'Easy! Wait a moment before searching again.', emptyQueue: 'The queue is empty. Search and add something!', thenYt: 'Then YouTube plays', openYtm: 'YouTube Music ↗', openYtmLong: 'Open the song in YouTube Music',
    loading: 'Loading…', emptyList: 'Empty playlist', libHint: 'The TV’s liked songs and playlists show here when the host is signed in.', liked: 'Liked songs', again: 'Played on the TV', songs: (n) => `${n} songs`,
    noLink: 'No link found', onlyLinks: 'Only Spotify and YouTube links', linkAway: 'The TV is offline. The link goes out when it’s back',
    linkLater: 'Goes out as soon as the connection is back', linkSent: 'Sent to the TV…', pasteHere: 'Paste the link in the box', lockBanner: 'The host paused adding songs for now',
    notes: { other: (m) => `${tidy(m.t)} can’t play on this TV, another version is in its place`, nottonight: (m) => (m.n === 1 ? 'Last round: one of your songs won’t fit in' : `Last round: ${m.n} of your songs won’t fit in`), backin: 'The party goes on: your songs are back in the queue', oldpage: 'Reload the page, it’s an older one',
      slow: 'Easy! Wait a little before adding more.', paused: 'The host paused adding songs for now', looking: 'Finding the song…',
      album: 'The TV couldn’t read that list. Share a song, or search for the album here.', allin: (m) => (m.n === 1 ? '1 more song in the queue' : `${m.n} more songs in the queue`), allthere: 'All of its songs are already in the queue', listgone: 'That list isn’t on the TV any more', ytaway: 'YouTube didn’t answer, try again', missing: 'No song found in that link', live: 'That’s a live stream. Share a song.', full: 'The party is full right now', lastdone: 'Last round: your song is already in the queue', lastone: 'Last round: one song each', nothost: 'The host at the TV does that', waitsnot: 'That song isn’t waiting any more', hosttoo: 'That guest runs the party too now',
      unqueuedall: (m) => (m.n === 1 ? 'Your song is out of the queue' : `Your ${m.n} songs are out of the queue`), cantplay: (m) => `${tidy(m.t)} can’t play on this TV`, takenout: (m) => `The host took ${tidy(m.t)} out of the queue`, skippedhere: (m) => `The TV skipped ${tidy(m.t)}`, skippedby: (m) => `${m.n} skipped ${tidy(m.t)}`,
      skipsdone: 'You’ve skipped three songs. Let a few play.', busylist: 'The TV is looking up another list right now. Try again in a moment.',
      held: 'The music is paused at the TV', closing: 'No more songs: the queue plays out, then the party is over',
      tvonly: 'Only the TV skips songs at this party', tvpause: 'Only the TV pauses the music at this party', slowpause: 'Wait a moment', behind: 'The TV is showing something else right now',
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
    r.code = code; r.seen = new Set();
    r.key = await crypto.subtle.importKey('raw', await sha('neon-party|' + code), 'AES-GCM', false, ['encrypt', 'decrypt']);
    r.base = 'neontokyo/party/' + [...await sha('neon-topic|' + code)].map((x) => x.toString(16).padStart(2, '0')).join('').slice(0, 24);
    r.h = handlers;
    // What each broker last said of the TV (null: nothing yet). The TV is on both: one of them losing
    // it, or being slow to, is not the TV gone (party critic, 26 Dec)
    r.tv = BROKERS.map(() => null); r.wait = [];
    r.clients = BROKERS.map((u, i) => new Mqtt(u, (t, p, retained) => r.arrived(i, t, p, retained), () => r.changed(i)));
    for (const c of r.clients) for (const t of ['state', 'lib', 'past', 'tv', 'out/' + guestId]) c.subscribe(r.base + '/' + t);
    return r;
  }
  get online() { return this.clients.some((c) => c.up); }
  /** A connection of this phone's came or went: a broker that has said nothing of the TV in 5 s hasn't got it. */
  changed(i) {
    clearTimeout(this.wait[i]);
    this.tv[i] = null;
    if (this.clients?.[i]?.up) this.wait[i] = setTimeout(() => { if (this.tv[i] === null) this.heard(i, false); }, 5000);
    this.h.state(this.online);
    if (this.online) this.judge();
  }
  heard(i, on) { this.tv[i] = on; this.judge(); }
  /** On with either broker; gone only once every broker this phone reaches has said so. */
  judge() {
    if (!this.clients || this.closed) return;
    const up = this.tv.filter((_, i) => this.clients[i].up);
    const on = up.includes(true) ? true : up.length && up.every((x) => x === false) ? false : null;
    if (on === null || on === this.last) return;
    this.last = on; this.h.tv(on);
  }
  async arrived(i, topic, payload, retained) {
    const kind = topic.slice(this.base.length + 1);
    if (kind === 'tv') { this.heard(i, payload.length > 0); return; }
    // (words the broker didn't keep come from a TV that is there now)
    if (payload.length && !retained) this.heard(i, true);
    if (!payload.length) { if (kind === 'lib') this.h.lib(null); return; }
    try {
      const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: payload.slice(0, 12) }, this.key, payload.slice(12));
      const msg = JSON.parse(dec.decode(plain));
      // Every message comes from both brokers: the second copy is dropped
      if (msg.m) { if (this.seen.has(msg.m)) return; this.seen.add(msg.m); if (this.seen.size > 300) this.seen.delete(this.seen.values().next().value); }
      if (kind === 'state') this.h.roomState(msg, retained);
      else if (kind === 'lib') this.h.lib(msg);
      else if (kind === 'past') this.h.past(msg);
      else this.h.reply(msg);
    } catch { if (kind === 'state') this.h.wrong(); }
  }
  /**
   * Sends [op] to the TV on both brokers (it drops the copy). With the connection down it goes out
   * once it is back; songs added while the TV itself is away wait for the TV ([keep] ms).
   * Resolves to 'sent', 'later' (kept for when the connection is back) or 'tv-away'.
   */
  async send(op, extra = {}, keep = 120000) {
    const msg = { op, g: guestId, n: myName, m: msgId(), ...extra };
    if (tvOnline === false && (op === 'add' || op === 'link' || op === 'addall')) return 'tv-away';
    const bytes = await this.seal(await signed(msg));
    const now = this.clients.map((c) => c.publish(this.base + '/in', bytes, 1, keep)).some(Boolean);
    return now ? 'sent' : 'later';
  }
  async seal(msg) {
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const data = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, this.key, enc.encode(JSON.stringify(msg))));
    return concat(iv, data);
  }
  kick() { this.clients.forEach((c) => c.kick()); }
  renew() { this.clients.forEach((c) => c.renew()); }
  close() { this.closed = true; this.wait.forEach(clearTimeout); this.clients.forEach((c) => c.close()); }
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
// This phone's own signature. Every guest holds the room's key and can read what the others send, so
// what a phone asks is signed with a key pair only it has: the TV knows it by the public half, which
// goes with the hello, and nobody else can speak in its name (the host's phone runs the party). A
// browser that can't make one sends as before, and is known by its id alone.
const SIGNED = ['m', 'g', 'n', 'op', 'id', 'do', 'play', 'a']; // the same list as the TV's (PartySign)
const b64 = (b) => btoa(String.fromCharCode(...new Uint8Array(b)));
const signer = (async () => {
  const how = { name: 'ECDSA', namedCurve: 'P-256' };
  try {
    const kept = JSON.parse(store.get('np_key', 'null'));
    if (kept?.pub && kept.key) return { pub: kept.pub, key: await crypto.subtle.importKey('jwk', kept.key, how, false, ['sign']) };
  } catch { /* none kept, or one this browser won't read: a new one */ }
  try {
    const pair = await crypto.subtle.generateKey(how, true, ['sign', 'verify']);
    const pub = b64(await crypto.subtle.exportKey('spki', pair.publicKey));
    store.set('np_key', JSON.stringify({ pub, key: await crypto.subtle.exportKey('jwk', pair.privateKey) }));
    // (one that can't be kept would lock this phone out of its own name after a reload)
    return JSON.parse(store.get('np_key', 'null'))?.pub === pub ? { pub, key: pair.privateKey } : null;
  } catch { return null; }
})();
async function signed(msg) {
  const own = await signer;
  if (!own) return msg;
  try {
    const said = SIGNED.map((f) => String(msg[f] ?? '')).join('\n');
    const s = b64(await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, own.key, enc.encode(said)));
    return { ...msg, s, ...(msg.op === 'hello' ? { k: own.pub } : {}) };
  } catch { return msg; }
}
// Each message's own id, and in front when it was said: an OS TV hears no word twice, not one kept by
// somebody else and sent again either (the signature covers it). It never goes backwards.
let saidAt = 0;
const msgId = () => { saidAt = Math.max(saidAt + 1, (Number(store.get('np_said', 0)) || 0) + 1, Date.now()); store.set('np_said', String(saidAt)); return saidAt.toString(36) + '.' + Math.random().toString(36).slice(2, 10); };
let room = null;
let lobby = null;
let state = null;
let lib = null;
let tvOnline = null;
let past = [], pastN = 0;
const pending = new Map();
// (the songs this phone put in, kept for one room only: a song added in an earlier party read as
// yours in the next, with your × and your time on it; function critic round 10)
const mine = new Set();
let mineCode = '';
function loadMine(code) {
  if (code === mineCode) return;
  mine.clear(); mineCode = code;
  try { const kept = JSON.parse(store.get('np_mine', '{}')); if (kept && kept.c === code && Array.isArray(kept.ids)) kept.ids.forEach((id) => mine.add(id)); } catch (e) { /* none kept */ }
  // (and from the code before this one, when the host made a new one a moment ago)
  try { const c = JSON.parse(store.get('np_carry', 'null')); if (c && Date.now() - c.at < 20 * 60000) { c.ids.forEach((id) => mine.add(id)); saveMine(); store.del('np_carry'); } } catch (e) { /* none carried */ }
}
// (a song of yours that has played, put in again by someone else, is theirs: the name on it says so;
// party critic, 26 Dec)
const isMine = (s) => !!s && mine.has(s.id) && (!s.by || !shownAs || s.by === shownAs || s.by === myName);
// (what this TV knows: 2 = its host's phone has the guests, the queue, the timer and the last round's hour)
const knows = (n) => (state?.v2 || 0) >= n;
// (nothing goes in: paused, the queue playing out, or this phone's one song of the last round in it already)
const shut = () => !!(state?.lock || state?.cl || (knows(3) && state?.last && lastMine));
const clock = (ms) => new Date(ms).toLocaleTimeString(LANG === 'sv' ? 'sv-SE' : undefined, { hour: '2-digit', minute: '2-digit' });
// (to the nearest five minutes: the songs' lengths are partly a guess)
const about = (ms) => clock(Math.round(ms / 300000) * 300000);
// (the host's sleep timer: no time is promised past it)
const stops = () => (state?.sl > Date.now() ? state.sl : 0);
// (it stops after the album: nobody knows when, and no time is promised)
const stopsSometime = () => !!state?.sla && !!state?.np?.pl;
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

// ---- Done, and undone for four seconds ----
// (a question before each was in the way of the many times it was meant; party critic, 27 Dec). The
// songs it is about stand faded meanwhile; the page left, or another such press, and it is done at once.
let undoing = null;
const goingNow = new Set();
function fade(ids, on) {
  ids.forEach((id) => (on ? goingNow.add(id) : goingNow.delete(id)));
  document.querySelectorAll('#queue li.row').forEach((li) => { if (ids.includes(li.dataset.k?.split('|')[0])) li.classList.toggle('going', on); });
}
function undoable(words, ids, go) {
  undoing?.now();
  const over = () => { clearTimeout(e.timer); undoing = null; $('undo').hidden = true; };
  const e = { now() { over(); go(); ids.forEach((id) => goingNow.delete(id)); }, back() { over(); fade(ids, false); buzz(12); } };
  undoing = e;
  $('undoText').textContent = words; $('undo').hidden = false;
  fade(ids, true); buzz(15);
  e.timer = setTimeout(() => e.now(), 4000);
}
$('undoBtn').addEventListener('click', () => undoing?.back());
window.addEventListener('pagehide', () => undoing?.now());

// ---- What is pressed shows at the press ----
// Pause, Skip, a song taken back or moved, the host's switches: drawn as done, the TV told behind it.
// Refused, or no word of it in seven seconds, it is put back as it stood (critic round 72: the page
// said nothing until the TV's next state, and people pressed again).
const wishes = new Map();
function wish(key, more, back) {
  met(key);
  const w = { ...more, at: Date.now(), back };
  w.timer = setTimeout(() => { if (wishes.get(key) === w) { wishes.delete(key); back(); toast(T.notSent); } }, 7000);
  wishes.set(key, w);
}
function met(key) { const w = wishes.get(key); if (w) { clearTimeout(w.timer); wishes.delete(key); } return w; }
function refused(...ks) { ks.forEach((k) => met(k)?.back()); }
/** The room as the TV tells it, less what it hadn't heard of yet: a word sent as one pressed is of before the press. */
function withWishes(s) {
  const young = (w) => Date.now() - w.at < 2500;
  const p = wishes.get('pp');
  if (p) { if (s.np && s.np.id === p.id && !!s.np.pl !== p.play && young(p)) s.np = { ...s.np, pl: p.play }; else met('pp'); }
  const k = wishes.get('skip');
  if (k) { if (s.np && s.np.id === k.id && young(k)) { s.np = state.np; s.q = (s.q || []).filter((x, i) => i || x.id !== state.np.id); } else met('skip'); }
  const h = wishes.get('host');
  if (h && (hostNow(s) === h.what || !young(h))) met('host');
  // (a word sent before the TV had heard of it still has the old order)
  const w = wishes.get('swap');
  if (w) { if (young(w) && (s.q || []).map((x) => x.id).join() === w.was) s.q = w.now.map((id) => s.q.find((x) => x.id === id)); else met('swap'); }
  for (const key of [...wishes.keys()]) if (key.startsWith('un:') && !(s.q || []).some((x) => x.m && x.id === key.slice(3))) { met(key); goingNow.delete(key.slice(3)); }
  return s;
}
const hostNow = (s) => (s?.lock ? 'pause' : s?.last ? 'last' : 'open');

function showJoin(note = '') {
  $('party').classList.remove('typing');
  lobby?.close(); lobby = null;
  closeSheets();
  $('party').hidden = true; $('over').hidden = true; $('join').hidden = false;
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
  join(code).then(() => passOn());
});

let joins = 0, joining = false;
async function join(code) {
  if (!window.crypto?.subtle) { showJoin(T.noCrypto); return; }
  const turn = ++joins;
  room?.close(); room = null; lobby?.close(); lobby = null;
  state = null; lib = null; tvOnline = null; tvWasOn = false; shownAs = ''; past = []; pastN = 0; allPast = false; libLate = false; joining = true;
  store.set('np_code', code);
  // (a party gone into: the songs of the one before are let go, however one came in)
  store.del('np_over');
  loadMine(code);
  const secret = secretFor(code);
  if (location.hash !== roomHash(code)) history.replaceState(null, '', roomHash(code));
  $('join').hidden = true; $('over').hidden = true; $('party').hidden = false;
  $('roomCode').textContent = pretty(code);
  host = false; $('news').hidden = true;
  loadUnanswered(code);
  renderNow(); renderQueue(); renderLib(); renderHost();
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
    state: (on) => { $('dot').classList.toggle('on', on && tvOnline !== false); $('offline').hidden = on; if (on) { hello(); rearm(); } },
    tv: async (on) => {
      tvOnline = on; $('dot').classList.toggle('on', on && !!room?.online);
      renderNow();
      if (!state) { renderQueue(); if (!libOpen) renderLib(); }
      if (!on) { tvWasOn = false; lastNight(); return; }
      const sent = await flush();
      // (after what waited has gone: sent before it, the link went once more with it)
      if (toPass) passOn();
      if (sent) toast(T.tvBack(sent));
    },
    roomState: (s, retained) => {
      if (s.ended) {
        const played = new Set(mine);
        keepOver(s);
        store.del('np_code'); room?.close(); room = null; forgetUnanswered();
        history.replaceState(null, '', location.pathname);
        // (the same party under a new code: this phone's songs are still in the queue, and still its own)
        if (s.moved) { store.set('np_carry', JSON.stringify({ at: Date.now(), ids: [...played].slice(-200) })); showJoin(T.moved); }
        // (a song shared to a party that is over waits for the next one)
        else if (toPass) showJoin(T.shareFirst);
        else if (Array.isArray(s.songs) && s.songs.length) showOver(s.songs, s.n);
        else showJoin(T.ended);
        return;
      }
      // (each broker keeps its own last word of the room: the older of two is let go)
      if (retained && s.np && state?.np?.at > s.np.at) return;
      if (retained && state?.ts > s.ts) return;
      // (a song skipped from here is off the page already: what comes is still news)
      const drawn = state?.np?.id, before = wishes.get('skip')?.id || drawn;
      // Where the song stood, on this phone's clock: a fresh message is "now"; a kept (retained)
      // one may be up to 15 s old, which the TV's own clock tells, trusted only that far
      if (s.np) s.np.t0 = Date.now() - (retained ? Math.max(0, Math.min(16000, Date.now() - s.np.at)) : 0);
      const news1 = !state;
      state = withWishes(s); joining = false;
      if (news1) { const t = turn; setTimeout(() => { if (t === joins && !lib) { libLate = true; if (!libOpen) renderLib(); } }, 3000); }
      if (retained && lastNight()) return;
      if (wishes.has('skip')) { renderNow(); renderQueue(); return; }
      renderNow(drawn !== s.np?.id);
      renderQueue();
      refreshResults();
      // (your own song starting says so, with a buzz, wherever on the page you are; function critic round 9)
      if (before && s.np?.id && before !== s.np.id && isMine(s.np)) { toast(T.yoursOn); buzz(30); }
      if (before !== s.np?.id) nextSaid = '';
    },
    // (a guest inside one of the lists stays there as the TV's library comes again, on every song
    // heard: Played lately and Liked songs are redrawn in place, scroll kept; function critic round 26)
    // (what has played tonight, who picked it and when: at the queue's foot, and on a search's hits)
    past: (m) => { pastN = Number(m?.n) || 0; past = (Array.isArray(m?.songs) ? m.songs : []).filter((s) => /^[\w-]{11}$/.test(s?.id || '')).slice(-200); renderQueue(); refreshResults(); },
    lib: (l) => { lib = l; if (!libOpen) renderLib(); else if (libOpen.kind !== 'list') redrawLibOpen(); },
    reply: onReply,
    wrong: () => {},
  });
  // (a later join, the secret come from a knock, has taken over meanwhile: this one goes)
  if (turn !== joins) { opened.close(); return; }
  room = opened;
  // A code nobody uses: no TV answers within a while
  setTimeout(() => { if (room && !state && tvOnline !== true && room.online) $('npArtist').textContent = T.waitingTv; }, 6000);
  // (a TV that is there has said so by now)
  setTimeout(() => { if (room === opened && room.online) lastNight(true); }, 4000);
}

/** Yesterday's party, which nobody ended and whose TV is gone: its songs, or the way to another; it stood as "the TV is offline" for days (party critic, 26 Dec, round 3). */
function lastNight(waited = false) {
  if (!state?.ts || Date.now() - state.ts < 12 * 3600000 || tvOnline || (tvOnline === null && !waited)) return false;
  const songs = past;
  if (songs.length) keepOver({ songs });
  store.del('np_code'); room?.close(); room = null; forgetUnanswered();
  history.replaceState(null, '', location.pathname);
  if (songs.length) showOver(songs); else showJoin(T.ended);
  return true;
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
  if (document.visibilityState === 'hidden') { hiddenAt = Date.now(); undoing?.now(); return; }
  if (!room) return;
  // (left open overnight: the party is over, and nothing new comes to say so)
  if (tvOnline === false && lastNight()) return;
  if (hiddenAt && Date.now() - hiddenAt > 8000) room.renew(); else room.kick();
  hello();
});
window.addEventListener('online', () => room?.renew());
window.addEventListener('pageshow', (e) => { if (e.persisted) room?.renew(); });

$('roomPill').addEventListener('click', openInvite);
function leave() {
  // (songs of one's own still to come: theirs to leave behind or take along; they stood in the queue
  // under a name that had gone home; party critic, 26 Dec, round 4)
  const left = state?.v2 && room?.online ? (state.q || []).filter((s) => s.m && isMine(s)).length : 0;
  if (!left) { if (confirm(T.leaveHead)) goHome(false); return; }
  $('invite').hidden = true; menuAgain = null;
  openMenu(T.leaveHead, T.leaveSub(left), [{ t: T.leaveStay(left), go: () => goHome(false) }, { t: T.leaveTake(left), danger: true, go: () => goHome(true) }]);
  leaving = true;
}
async function goHome(taking) {
  undoing?.now();
  // (the goodbye goes out before the line is closed)
  const r = room; room = null;
  if (taking) await r?.send('unqueueall', {}, 20000);
  r?.send('bye').finally(() => setTimeout(() => r.close(), 400));
  forgetUnanswered();
  store.del('np_code'); history.replaceState(null, '', location.pathname);
  showJoin();
}

// ---- Now playing ----
let progressTimer;
// (the song told of as next, once)
let nextSaid = '';
function renderNow(changed = false) {
  clearInterval(progressTimer);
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
  // (a TV that is away plays nothing this phone knows of: the bar and the disc stand; party critic)
  const dead = tvOnline === false, plays = !!np?.pl && !dead;
  box.classList.toggle('empty', !np);
  box.classList.toggle('coming', comingIn());
  box.classList.toggle('playing', plays);
  if (changed && np) { box.classList.remove('bump'); void box.offsetWidth; box.classList.add('bump'); }
  if (!np) {
    $('npEyebrow').textContent = tvOnline === false ? T.tvAway : T.nowPlaying;
    // (not known yet is not "nothing": its place stands until the TV has said)
    $('npTitle').textContent = comingIn() ? '\u00A0' : T.nothing;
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
  $('npEyebrow').textContent = dead ? T.tvAway : np.pl ? T.nowPlaying : T.paused;
  $('npTitle').textContent = tidy(np.t);
  // (the artist gives way, never who picked it: looks and function critics round 18 found "♪ Sara" cut off)
  $('npArtist').innerHTML = `<span class="a">${esc(np.c || '')}</span>` + (np.by ? `<span class="k">${np.c ? '<span class="sep">·</span>' : ''}<span class="by">♪ ${esc(np.by)}</span></span>` : '');
  if ($('npCover').dataset.id !== np.id + (np.th || '')) { $('npCover').style.visibility = ''; $('npCover').dataset.alt = thumb(np.id); $('npCover').src = cover(np); $('npCover').dataset.id = np.id + (np.th || ''); }
  clearInterval(progressTimer);
  const tick = () => {
    const pos = np.p + (plays ? Date.now() - (np.t0 ?? np.at) : 0);
    $('npBar').style.width = np.dur > 0 ? Math.min(100, (pos / np.dur) * 100) + '%' : '0';
    // (time to come in from the balcony)
    const first = (state?.q || [])[0];
    if (plays && np.dur > 60000 && np.dur - pos < 40000 && np.dur - pos > 5000 && first?.m && isMine(first) && nextSaid !== first.id) { nextSaid = first.id; toast(T.yoursNext(tidy(first.t))); buzz(30); }
  };
  tick();
  if (plays) progressTimer = setInterval(tick, 1000);
}

$('skip').addEventListener('click', () => {
  if (!state?.np) return;
  if (!confirm(T.skipAsk(state.np.t))) return;
  // A skip that cannot go out within 10 s is dropped: it would land on a later song
  // (and names the song it is for: one that arrives after that song has ended skips nothing)
  room?.send('skip', { id: state.np.id }, 10000); buzz(20);
  const was = state, next = (state.q || [])[0];
  if (!next) return;
  state = { ...was, np: { id: next.id, t: next.t, c: next.c, th: next.th, by: next.by, p: 0, dur: (next.d || 0) * 1000, pl: true, at: Date.now(), t0: Date.now() }, q: was.q.slice(1) };
  const mine = state;
  wish('skip', { id: was.np.id }, () => { if (state === mine || state?.np === mine.np) { state = was; renderNow(true); renderQueue(); } });
  renderNow(true); renderQueue();
});

// Pause and play from the phone, when the host lets guests (function critic round 14); it says
// which way it wants, so two phones pressing at once don't undo each other
$('pp').addEventListener('click', () => {
  if (!state?.np) return;
  const np = state.np, play = !np.pl;
  room?.send('pause', { play, id: np.id }, 5000); buzz(15);
  // (the bar stands where the song did, and goes on from there)
  const set = (on) => { if (state?.np?.id !== np.id) return; const n = state.np, now = Date.now(); if (n.pl) n.p += now - (n.t0 ?? n.at ?? now); n.t0 = now; n.pl = on; renderNow(); renderQueue(); };
  set(play);
  wish('pp', { play, id: np.id }, () => set(!play));
});

// ---- Rows ----
// (one song by its name and artist, whichever upload it is: found by a search and by its video's link it
// stood as new beside itself; another take of it, live or remixed, is another song; party critic, 27 Dec)
const UPLOAD = /\s*[([][^)\]]*(official|video|audio|lyrics?|visuali[sz]er|\bmv\b|\bhd\b|4k|remaster(ed)?|explicit|clean)[^)\]]*[)\]]/gi;
// (a bracket that names another take stays: "Official Live Video" is not the song itself)
const TAKE = /\b(live|acoustic|akustisk|remix|mix|edit|instrumental|karaoke|cover|demo|unplugged|session|reprise|nightcore|slowed|sped)\b/i;
const bare = (t) => String(t || '').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, '');
const keys = new WeakMap();
function keyOf(s) {
  // (known only by what a phone called it: that names nothing)
  if (!s || s.u) return '';
  if (keys.has(s)) return keys.get(s);
  const by = bare(String(s.c || '').replace(/\s*(- topic|vevo|official)\s*$/i, '').split(/\s*[,&]\s*|\s+(?:x|feat\.?|ft\.?|and|och|med|with)\s+/i)[0]);
  const parts = String(s.t || '').replace(UPLOAD, (b) => (TAKE.test(b) ? b : '')).split(/\s+[-–—]\s+/);
  const song = bare(parts.length === 2 && bare(parts[0]).startsWith(by) ? parts[1] : parts.join(' '));
  const key = by && song ? `${song}|${by}` : '';
  keys.set(s, key);
  return key;
}
const same = (a, b) => !!a && !!b && (a.id === b.id || (!!keyOf(a) && keyOf(a) === keyOf(b)));
function markOf(s) {
  const line = (state?.q || []).filter((q) => q.m), at = line.findIndex((q) => same(q, s));
  // (and whose it is, before one presses: "Moa · 3rd in line")
  return same(state?.np, s) ? T.onNow : at < 0 ? '' : line[at].by && !isMine(line[at]) ? T.theirs(line[at].by, at + 1) : T.inQueue(at + 1);
}
/** When it played tonight, as a row's mark ('': it hasn't). */
function heardAt(s) { return String(past.find((p) => same(p, s))?.at || ''); }
function songRow(s, i, opts = {}) {
  const li = document.createElement('li');
  li.className = 'row' + (opts.mine ? ' mine' : '');
  // (a result already playing or waiting says so, in place of a + the TV would refuse; only the
  // queue's own songs count: YouTube's next picks after them can still be added, and the TV takes them)
  const there = opts.add ? markOf(s) : '';
  // (one that has played tonight says when: it can be put in again, once asked)
  const heard = opts.add && !there && Number(heardAt(s));
  if (opts.add) li.dataset.mark = there || heardAt(s);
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
    [opts.add && (there || heard) ? `<span class="inq">${esc(there || T.playedAt(clock(heard)))}</span>` : !opts.mine && s.d && fmt(s.d), opts.mine ? `<span class="by">♪ ${esc(T.you)}</span>` : s.by && `<span class="by">♪ ${esc(s.by)}</span>`].filter(Boolean).map((x, i) => `<span class="k">${s.c || i > 0 ? '<span class="sep">·</span>' : ''}${x}</span>`).join('');
  li.innerHTML = `<img loading="lazy" alt="" src="${esc(cover(s))}" data-alt="${esc(thumb(s.id))}" data-name="${esc(tidy(s.t))}" data-key="${esc(s.id || s.t)}"><div class="txt"><div class="t">${esc(tidy(s.t))}</div><div class="s">${sub}</div></div>` +
    (opts.add && !there ? `<button class="add" aria-label="${esc(T.add)}"${shut() ? ' disabled' : ''}>+</button>` : '') +
    (opts.remove ? `<button class="rm" aria-label="${esc(T.takeBack)}">×</button>` : '');
  if (opts.remove) {
    // One's own song not yet played: taken back from the queue (TVs that say they allow it)
    const rm = li.querySelector('.rm');
    rm.addEventListener('click', (e) => {
      e.stopPropagation();
      if (opts.mine) {
        rm.disabled = true; fade([s.id], true); room?.send('unqueue', { id: s.id }); buzz(15);
        // (lost on the way it stood there half faded with a dead ×)
        wish('un:' + s.id, {}, () => { fade([s.id], false); document.querySelectorAll('#queue li.row').forEach((r) => { if (r.dataset.k?.split('|')[0] === s.id) r.querySelector('.rm')?.removeAttribute('disabled'); }); });
        return;
      }
      // (pressed twice: it is on its way out)
      if (goingNow.has(s.id)) return;
      undoable(T.didDrop(tidy(s.t)), [s.id], () => room?.send('unqueue', { id: s.id }));
    });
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

/** [go] once the page is looked at: a question asked in a pocket is answered no by the phone itself. */
function inView(go) {
  if (document.visibilityState === 'visible') go(); else document.addEventListener('visibilitychange', () => go(), { once: true });
}
async function addSong(s, next, btn) {
  if (!room) return;
  // (an hour's mix is asked about once: the room waits it out)
  if (s.d > 600 && !confirm(T.longAsk(tidy(s.t), Math.round(s.d / 60)) + (state?.turns && knows(2) ? T.longTurns(Math.min(12, Math.ceil(s.d / 600))) : ''))) return;
  const heard = Number(heardAt(s));
  if (heard && !confirm(T.againAsk(tidy(s.t), clock(heard)))) return;
  // (found as one typed, the words are kept among the last searched once a song came of them)
  if (typedFor && $('pane-search').classList.contains('active')) remember(typedFor);
  // (the cover the phone shows goes along, so the TV's queue shows the same square)
  // (the button first, the sending after it)
  // (✓ at the press, pale until the TV has it: [settle] puts the + back if it says no)
  if (btn) { btn.textContent = '✓'; btn.classList.add('sending'); btn.disabled = true; waiting.set(s.id, btn); }
  const how = await ask4('add', s.id, tidy(s.t), { id: s.id, t: s.t, c: s.c || '', th: (s.th && /^https:\/\//.test(s.th)) ? s.th : '', d: s.d || 0, next });
  buzz();
  if (how === 'tv-away') toast(T.songAway);
  else if (how === 'later') { toast(T.songLater); room.kick(); }
  else toast(next ? T.plays(tidy(s.t)) : T.sent(tidy(s.t)));
}

// ---- What the TV has been asked to add and hasn't answered ----
// A song or a link stays here until the TV says what came of it: sent again by itself after 15 and
// 30 seconds, and once the TV is back when it was away; kept through a reload of the page, for half
// an hour. A song sent just as the TV's line broke was gone without a word (party critic, 26 Dec).
const unanswered = new Map();
let unansweredCode = '';
const ANSWER_MS = 15000, KEEP_MS = 30 * 60000;
function saveUnanswered() { store.set('np_out', JSON.stringify({ c: unansweredCode, items: [...unanswered.values()].map(({ op, key, t, extra, exp }) => ({ op, key, t, extra, exp })) })); }
function forgetUnanswered() {
  unanswered.forEach((e) => clearTimeout(e.timer)); unanswered.clear(); saveUnanswered();
  // (nor what the host's phone pressed: "it didn't reach the TV" stood over the goodbye of a party it had ended)
  told.forEach((d) => clearTimeout(d.timer)); told.clear();
}
function loadUnanswered(code) {
  if (code === unansweredCode) return;
  unanswered.forEach((e) => clearTimeout(e.timer)); unanswered.clear(); unansweredCode = code;
  try {
    const kept = JSON.parse(store.get('np_out', '{}'));
    if (kept?.c === code) for (const e of kept.items || []) if (e.exp > Date.now()) unanswered.set(e.key, { ...e, tries: 0, again: true });
  } catch { /* none kept */ }
}
async function ask4(op, key, t, extra) {
  // (what was just taken out goes first: "Take them all back" took this one along)
  undoing?.now();
  clearTimeout(unanswered.get(key)?.timer);
  // (an id of its own, the same each time it is sent: the TV takes it once, and says so again to one
  // that didn't hear; a song that had already played went in a second time; code critic round 57)
  const e = { op, key, t, extra: { ...extra, a: Math.random().toString(36).slice(2, 12) }, exp: Date.now() + KEEP_MS, tries: 0 };
  unanswered.set(key, e); saveUnanswered();
  // (said at once, not when it has gone out: pressed twice, a list was asked for twice)
  if (op === 'addall') dressAlls();
  return deliver(e);
}
async function deliver(e) {
  if (!room) return 'later';
  // (a fresh message each time: the TV drops copies of one it has seen)
  if (e.how === 'sent') e.again = true;
  e.how = await room.send(e.op, e.extra, KEEP_MS);
  clearTimeout(e.timer);
  if (e.how === 'sent') e.timer = setTimeout(() => silent(e), ANSWER_MS * (e.tries + 1));
  if (e.op === 'addall') dressAlls();
  return e.how;
}
function silent(e) {
  if (unanswered.get(e.key) !== e) return;
  // (asked half an hour ago, before this phone went into a pocket: not what the room wants now)
  if (e.exp < Date.now()) { answered(e.key, false); toast(T.noTake(e.t)); return; }
  // (in the queue on the TV's own list: taken, only its answer was lost)
  if (e.op === 'add' && (state?.np?.id === e.key || (state?.q || []).some((q) => q.m && q.id === e.key))) { mine.add(e.key); saveMine(); answered(e.key, true); renderQueue(); return; }
  if (tvOnline === false || !room?.online) { e.how = 'tv-away'; dressAlls(); return; }
  if (e.tries++ < 1) { deliver(e); return; }
  answered(e.key, false);
  toast(T.noTake(e.t));
}
/** The TV has said what came of it. */
function answered(key, taken) {
  const e = unanswered.get(key);
  if (e) { clearTimeout(e.timer); unanswered.delete(key); saveUnanswered(); }
  if (e?.op === 'addall' && !taken) allDone(false, 0, key.slice(4));
  settle(key, taken);
  return e;
}
/** The TV is back: what it never answered goes to it now. How many. */
async function flush() {
  const now = Date.now();
  let n = 0;
  for (const e of [...unanswered.values()]) {
    // (asked too long ago to be wanted now: said, not dropped without a word)
    if (e.exp < now) { answered(e.key, false); toast(T.noTake(e.t)); continue; }
    if (e.how === 'sent' && tvWasOn) continue;
    e.tries = 0; n++; await deliver(e);
  }
  tvWasOn = true;
  return n;
}
let tvWasOn = false;
/** This phone's line is back: what waited for it goes out now (Mqtt keeps it), and the TV's answer is waited for. */
function rearm() {
  for (const e of unanswered.values()) if (e.how === 'later' || (e.how === 'tv-away' && tvOnline === true)) {
    e.how = 'sent'; clearTimeout(e.timer); e.timer = setTimeout(() => silent(e), ANSWER_MS);
  }
  dressAlls();
}
/**
 * Which ask an answer is about: the TV sends its id back. One from before that says only the song's,
 * and of a link nothing at all: the link sent first is the one meant then.
 */
function askOf(m) {
  if (m.a) return [...unanswered.values()].find((e) => e.a === m.a || e.extra?.a === m.a) || null;
  return unanswered.get(m.id) || (state?.v2 ? null : [...unanswered.values()].find((e) => e.op === 'link')) || null;
}
function took(m, taken) {
  const e = askOf(m);
  if (e) answered(e.key, taken);
  if (m.id) settle(m.id, taken);
  return e;
}

const waiting = new Map();
function settle(id, taken) {
  const btn = waiting.get(id); if (!btn) return;
  waiting.delete(id); btn.classList.remove('sending');
  if (taken) { btn.textContent = '✓'; btn.classList.add('done'); btn.disabled = true; }
  else { btn.textContent = '+'; btn.disabled = shut(); }
}

/** What the TV's yes says: its place and about when it plays (party critic, 26 Dec, round 4: "3rd in line" of songs nobody had the lengths of), and what stands in its way. */
function whereWhen(m) {
  const t = tidy(m.t);
  if (!(m.pos > 0)) return T.playingNow(t);
  if (state?.live) return T.liveToo(T.queuedAt(m.pos, t));
  if (state?.hold) return T.heldToo(T.queuedAt(m.pos, t));
  const n = state?.np?.pl ? etaMin(state.q || [], m.pos - 1) : null;
  return n != null && n >= 4 ? T.queuedWhen(m.pos, t, clock(Date.now() + n * 60000)) : T.queuedAt(m.pos, t);
}
/** When one's own song plays, on its row: the minutes while they are few, the clock after that. */
const whenLine = (n) => (n >= 15 && state?.np?.pl ? T.playsAt(clock(Date.now() + n * 60000)) : T.playsInLine(n));

// The name the TV calls this phone by, numbered when another guest already had it
let shownAs = '';

// ---- What a phone in a pocket missed ----
// The TV keeps the last ten words on each guest's own songs and says them again to a page opened or come
// back to: skipped, taken out or unplayable while the phone was locked, a song was just gone (party
// critic, 27 Dec). Each is told once.
const toldOf = new Set((() => { try { return JSON.parse(store.get('np_told', '[]')) || []; } catch { return []; } })());
function firstTime(w) {
  if (toldOf.has(w)) return false;
  toldOf.add(w); store.set('np_told', JSON.stringify([...toldOf].slice(-60)));
  return true;
}
const sayOf = (m) => { const k = T.notes[m.k === 'skipped' && m.t ? 'skippedhere' : m.k]; return typeof k === 'function' ? k(m) : k || m.text; };
/** What [m] means for the songs that are this phone's: true when it is one to be read, not a passing word. */
function ofMine(m) {
  const ids = Array.isArray(m.ids) ? m.ids : null;
  let read = true;
  if (m.t && ['cantplay', 'takenout', 'skipped', 'skippedby'].includes(m.k)) { mine.delete(m.id); if (m.k === 'cantplay' || m.k === 'takenout') lastMine = false; }
  else if (m.k === 'other' && m.id && m.to) { mine.delete(m.id); mine.add(m.to); }
  else if (m.k === 'nottonight' && ids) ids.forEach((id) => mine.delete(id));
  else if (m.k === 'backin' && ids) { ids.forEach((id) => mine.add(id)); lastMine = false; read = false; }
  else return false;
  saveMine();
  return read;
}
function missed(list) {
  const fresh = list.filter((m) => m && typeof m === 'object' && m.w && firstTime(m.w));
  fresh.forEach(ofMine);
  // (set aside for the last round and back again: nothing to tell)
  const back = fresh.map((m) => m.k).lastIndexOf('backin');
  const tell = fresh.filter((m, i) => m.k !== 'backin' && !(m.k === 'nottonight' && i < back));
  if (!tell.length) return;
  if (tell.length === 1) news(sayOf(tell[0]), tell[0]);
  else news([T.missed, ...tell.slice(-4).map(sayOf)].join('\n'), tell.filter((m) => m.k === 'cantplay').pop() || tell[tell.length - 1]);
}

function onReply(m) {
  // (told once, in words, when the TV numbered this phone's name: function critic round 42)
  if (m.op === 'welcome') {
    if (typeof m.host === 'boolean' && m.host !== host) { host = m.host; renderHost(); }
    const n = typeof m.n === 'string' ? m.n.slice(0, 30) : '';
    if (n && n !== shownAs) { if (n.toLowerCase() !== myName.trim().replace(/\s+/g, ' ').toLowerCase()) toast(T.youAre(n)); shownAs = n; renderNow(); }
    if (Array.isArray(m.w)) missed(m.w);
    // (and which songs in the line are this phone's: another upload in the place of one, songs set aside and back)
    if (Array.isArray(m.own)) { m.own.forEach((id) => { if (/^[\w-]{11}$/.test(id)) mine.add(id); }); saveMine(); renderQueue(); renderRules(); }
    return;
  }
  // (the host at the TV made this phone one that runs the party, or took it back)
  if (m.op === 'host') { if (host !== !!m.on) { host = !!m.on; toast(host ? T.hostOn : T.hostOff); buzz(30); } renderHost(); renderRules(); renderQueue(); return; }
  // (the TV or the amplifier has the volume: which way it went is all there is to say)
  if (m.op === 'vol' && m.fixed) { toast(T.volTv); document.querySelector('.vol').hidden = true; return; }
  if (m.op === 'vol') { volume(typeof m.up === 'boolean' ? (m.up ? '▲' : '▼') : T.volIs(Number(m.v) || 0)); return; }
  if (m.op === 'did') { const d = told.get(m.a); if (d) { clearTimeout(d.timer); told.delete(m.a); if (d.words.trim()) toast(d.words); } return; }
  if (m.op === 'room') { people = Array.isArray(m.p) ? m.p : []; sleepAt = Number(m.sleep) || 0; menuAgain?.(); return; }
  // (noanswer: the TV asked YouTube and got nothing back in time, said as such, not as an empty list)
  // ('noanswer': the TV answered, YouTube didn't; null alone means the TV itself never did)
  // (the TV's albums for a search ride along on the songs: function critic round 23)
  if (m.op === 'results') { pending.get(m.r)?.(m.slow ? 'slow' : m.gone ? 'gone' : m.noanswer ? 'noanswer' : Object.assign(m.items || [], { albums: Array.isArray(m.albums) ? m.albums : [] })); pending.delete(m.r); }
  else if (m.op === 'added') {
    const e = took(m, true);
    // (told again to a phone that had heard it the first time)
    if (m.again && !e) return;
    // (pos -1: it has played already, while this phone was away)
    if (m.pos >= 0) { toast(whereWhen(m)); buzz(25); }
    if (state?.last) { lastMine = true; renderRules(); }
    // a song is this phone's once the TV has taken it (its × to take it back shows then)
    if (m.id && m.pos >= 0) { mine.add(m.id); saveMine(); renderQueue(); }
  }
  else if (m.op === 'note') {
    // (the phone is locked or in a pocket, its line still open: kept for when it is taken out, the TV says it
    // again then; one word took the place of the other, and only the last was read)
    if (m.w && document.hidden) { ofMine(m); if (m.a) took(m, false); renderQueue(); return; }
    if (m.w && !firstTime(m.w)) return;
    // (a word on one of the host's presses: it reached the TV, so nothing more is said of it)
    if (m.a && told.has(m.a)) { clearTimeout(told.get(m.a).timer); told.delete(m.a); }
    const asked = m.a ? askOf(m) : null, ofList = asked?.op === 'addall' ? asked.key.slice(4) : '';
    const words = sayOf(m);
    // (what became of a song of yours stays on the page until it is read, not for two seconds in a
    // pocket; one that can't play comes with a way to find another; party critic, 26 Dec)
    // (a link to an hour's mix: asked about as the same one found by a search is, then put in as that)
    if (m.k === 'long' && m.id) { took({ a: m.a }, true); inView(() => addSong({ id: m.id, t: String(m.t || ''), c: String(m.c || ''), d: Number(m.d) || 0 }, false, null)); return; }
    // (one that couldn't play had another version put in its place before its turn: still this phone's)
    // (the last round is one song each: those further down wait outside, and come back if it is called off)
    if (ofMine(m)) { news(words, m); renderRules(); renderQueue(); return; }
    if (m.k === 'backin') { renderQueue(); renderRules(); }
    if (['slowpause', 'tvpause', 'behind', 'ended'].includes(m.k)) refused('pp');
    if (['ended', 'nothingnext', 'tvonly', 'held', 'skipsdone'].includes(m.k) || (m.k === 'skipped' && !m.t)) refused('skip');
    if (m.k === 'nothost') refused('host');
    toast(words);
    // (already there: in, so ✓; held back by the host or the limit: the + comes back)
    if ((m.k === 'already' || m.k === 'playing') && m.id) {
      const e = took(m, true);
      // (sent twice, the first one taken without this phone hearing so: it is this phone's)
      if (e?.op === 'add' && e.again) { mine.add(m.id); saveMine(); renderQueue(); }
    }
    // (a whole list, and one the TV couldn't look up now: their asks end here too)
    if (m.a && (m.k === 'allin' || m.k === 'allthere')) took({ a: m.a }, true);
    if (m.a && ['lastone', 'listgone', 'ytaway', 'busylist'].includes(m.k)) took({ a: m.a }, false);
    if (['slow', 'paused', 'lastdone', 'closing', 'full'].includes(m.k)) {
      if (m.a || m.id) took(m, false);
      // (a TV from before the asks' ids: whatever waits is what it means)
      else if (!state?.v2) { [...waiting.keys()].forEach((id) => answered(id, false)); took(m, false); }
    }
    if (['missing', 'album', 'live'].includes(m.k)) took(m, true);
    if (m.k === 'looking') { const e = askOf(m); if (e) { clearTimeout(e.timer); e.tries = 1; e.timer = setTimeout(() => silent(e), knows(4) ? 60000 : 40000); } }
    if (m.k === 'lastdone') { lastMine = true; renderRules(); }
    if (m.k === 'unqueuedall' && Array.isArray(m.ids)) { m.ids.forEach((id) => mine.delete(id)); saveMine(); lastMine = false; renderRules(); }
    if (['allin', 'allthere', 'slow', 'paused', 'listgone', 'ytaway', 'lastdone', 'closing', 'lastone'].includes(m.k) && (ofList || !knows(4))) allDone(m.k === 'allin' || m.k === 'allthere', Number(m.left) || 0, ofList);
    // (each of them this phone's, with its × in the queue)
    if (m.k === 'allin' && Array.isArray(m.ids)) { m.ids.forEach((id) => mine.add(id)); saveMine(); renderQueue(); buzz(25); }
    if (m.k === 'unqueued' && m.id) { mine.delete(m.id); saveMine(); lastMine = false; renderRules(); }
    if (m.k === 'notyours') for (const k of [...wishes.keys()]) if (k.startsWith('un:')) refused(k);
    if (m.k === 'notyours') document.querySelectorAll('#queue li.going').forEach((li) => { li.classList.remove('going'); li.querySelector('.rm')?.removeAttribute('disabled'); });
  }
  // A link to a playlist or an album: open here as its songs (function critic round 46)
  else if (m.op === 'list') {
    // (`id` is the list's own here, no song's)
    took({ a: m.a }, true);
    if (!Array.isArray(m.items) || !m.items.length) return;
    const seq = ++searchSeq;
    tab('search');
    if (!albumBack) { history.pushState({ album: m.id }, '', location.href); backs.push('album'); }
    albumBack = () => { albumBack = null; if (seq === searchSeq) { shown = []; $('results').innerHTML = ''; } };
    drawList({ id: m.id, t: String(m.t || ''), pick: !!m.pick }, m.items, albumBack);
    // (a long list is looked up to its fortieth song, and one that got no answer isn't missing from
    // YouTube Music: 40 of 100 came as if they were all; party critic, 26 Dec, round 4)
    if (m.all > 40 || m.all < 0 || m.late > 0) toast([m.all < 0 ? T.firstBare(40) : m.all > 40 ? T.firstOf(40, m.all) : T.foundN(m.items.length), m.miss > 0 && T.notThere(m.miss), m.late > 0 && T.tooLate(m.late)].filter(Boolean).join(', '));
    else if (m.miss > 0) toast(T.someMissing(m.items.length, m.miss));
    buzz(25);
  }
  else if (m.op === 'removed') {
    // The host took this phone out of the party: back to the start, the code forgotten
    store.del('np_code'); room?.close(); room = null; history.replaceState(null, '', location.pathname); showJoin(T.removed);
  }
}

// ---- The code: a friend beside you scans it here; the link, one's name, the way out ----
const roomUrl = () => location.origin + location.pathname + roomHash(store.get('np_code', ''));
function openInvite() {
  if (!room) return;
  const code = store.get('np_code', '');
  $('inCode').textContent = pretty(code);
  $('inName').value = myName;
  // (QR only tonight: the TV's own code is the only way in, and this phone passes nothing on. A
  // phone that typed the code to a TV from before the secret has its code alone, which works)
  const closed = !!state?.so;
  const m = closed ? null : qrMatrix(roomUrl());
  $('inQr').hidden = !m; $('inShare').hidden = closed;
  if (m) $('inQr').innerHTML = qrSvg(m);
  $('inLede').textContent = m ? T.inviteLede : T.inviteCode;
  $('invite').hidden = false;
}
const closeSheets = () => { $('invite').hidden = true; $('sheet').hidden = true; closeMenu(); };
$('invite').addEventListener('click', (e) => { if (e.target === $('invite')) $('invite').hidden = true; });
$('inClose').addEventListener('click', () => { $('invite').hidden = true; });
$('inLeave').addEventListener('click', leave);
$('inShare').addEventListener('click', () => shareText('Neon Party', '', roomUrl(), T.linkCopied));
$('inForm').addEventListener('submit', (e) => {
  e.preventDefault();
  const n = $('inName').value.trim().slice(0, 24);
  if (!n || !room) return;
  // (the TV calls this phone by it from now on, its songs in the queue too, and says so if it is taken)
  if (n !== myName) { myName = n; store.set('np_name', n); shownAs = ''; helloAt = 0; hello(); toast(T.nameSaved(n)); }
  $('inName').blur(); $('invite').hidden = true;
});
async function shareText(title, text, url, copied) {
  buzz();
  if (navigator.share) { try { await navigator.share({ title, ...(text ? { text } : {}), ...(url ? { url } : {}) }); return; } catch (e) { if (e?.name === 'AbortError') return; } }
  try { await navigator.clipboard.writeText([text, url].filter(Boolean).join('\n')); toast(copied); } catch { /* nothing to copy with */ }
}

// ---- The party is over: its songs, who picked each, and the way to them in YouTube Music ----
// (kept on the phone for the night: a page let go in the pocket came back as an empty door, the songs
// gone with it; party critic, 26 Dec)
function keepOver(s) {
  if (s.moved || !Array.isArray(s.songs) || !s.songs.length) return;
  store.set('np_over', JSON.stringify({ at: Date.now(), n: s.n, songs: s.songs.slice(-200), ids: [...mine].slice(-200), as: shownAs || myName }));
}
function overBefore() {
  try {
    const o = JSON.parse(store.get('np_over', 'null'));
    if (!o || Date.now() - o.at > 18 * 3600000 || !Array.isArray(o.songs)) { store.del('np_over'); return false; }
    mine.clear(); (o.ids || []).forEach((id) => mine.add(id)); shownAs = o.as || '';
    showOver(o.songs, o.n); return true;
  } catch { return false; }
}
/** [heard]: how many played, when it was more than the TV sends the names of. */
function showOver(songs, heard = 0) {
  $('party').classList.remove('typing');
  lobby?.close(); lobby = null; closeSheets();
  $('party').hidden = true; $('join').hidden = true; $('over').hidden = false;
  const list = songs.filter((s) => /^[\w-]{11}$/.test(s?.id || ''));
  const own = list.filter((s) => mine.has(s.id) && (!s.by || !shownAs || s.by === shownAs || s.by === myName)).length;
  $('overLine').textContent = T.overLine(Math.max(list.length, Number(heard) || 0), own);
  // (the night as one list in YouTube, fifty songs to a link: it was one song at a time; party critic,
  // 26 Dec, round 4)
  const all = $('overAll'); all.innerHTML = '';
  if (list.length > 1) for (let at = 0; at < list.length; at += 50) {
    const part = list.slice(at, at + 50), a = document.createElement('a');
    a.href = `https://www.youtube.com/watch_videos?video_ids=${part.map((s) => s.id).join(',')}`; a.target = '_blank'; a.rel = 'noopener';
    a.textContent = list.length > 50 ? T.openPart(at + 1, at + part.length) : T.openAll;
    all.append(a);
  }
  const ul = $('overList'); ul.innerHTML = '';
  list.forEach((s, i) => {
    const li = songRow(s, i, {}), a = document.createElement('a');
    a.href = `https://music.youtube.com/watch?v=${encodeURIComponent(s.id)}`; a.target = '_blank'; a.rel = 'noopener'; a.className = 'overLink';
    a.setAttribute('aria-label', `${T.openYtmLong}: ${tidy(s.t)}`);
    a.append(...li.childNodes); li.append(a); ul.append(li);
  });
  $('overShare').onclick = () => shareText('Neon Party', `${T.overHead}\n` + list.map((s) => `${tidy(s.t)}${s.c ? ` · ${s.c}` : ''}\nhttps://music.youtube.com/watch?v=${s.id}`).join('\n'), '', T.listCopied);
  $('over').scrollTop = 0;
}
$('overNew').addEventListener('click', () => { store.del('np_over'); mine.clear(); mineCode = ''; showJoin(); });

// ---- A QR code of one's own, drawn here: version 5, error correction M (84 bytes, the link has 74) ----
function qrMatrix(text) {
  const bytes = enc.encode(text), N = 37, DATA = 86, EC = 24;
  if (bytes.length > DATA - 2) return null;
  // the words: byte mode, the length, the text, then the two fillers
  const bits = [];
  const put = (v, n) => { for (let i = n - 1; i >= 0; i--) bits.push((v >> i) & 1); };
  put(4, 4); put(bytes.length, 8); bytes.forEach((b) => put(b, 8)); put(0, Math.min(4, DATA * 8 - bits.length));
  while (bits.length % 8) bits.push(0);
  const data = [];
  for (let i = 0; i < bits.length; i += 8) data.push(parseInt(bits.slice(i, i + 8).join(''), 2));
  for (let f = 0; data.length < DATA; f ^= 1) data.push(f ? 0x11 : 0xec);
  // Reed-Solomon over GF(256), 24 words for each of the two blocks
  const EXP = new Uint8Array(512), LOG = new Uint8Array(256);
  for (let i = 0, x = 1; i < 255; i++) { EXP[i] = EXP[i + 255] = x; LOG[x] = i; x = (x << 1) ^ (x & 128 ? 0x11d : 0); }
  const mul = (a, b) => (a && b ? EXP[LOG[a] + LOG[b]] : 0);
  let gen = [1];
  for (let i = 0; i < EC; i++) { const g = new Array(gen.length + 1).fill(0); gen.forEach((c, j) => { g[j] ^= c; g[j + 1] ^= mul(c, EXP[i]); }); gen = g; }
  const ecOf = (block) => { const r = [...block, ...new Array(EC).fill(0)]; for (let i = 0; i < block.length; i++) { const c = r[i]; if (c) gen.forEach((g, j) => { r[i + j] ^= mul(g, c); }); } return r.slice(block.length); };
  const blocks = [data.slice(0, 43), data.slice(43)], ecs = blocks.map(ecOf), words = [];
  for (let i = 0; i < 43; i++) blocks.forEach((b) => words.push(b[i]));
  for (let i = 0; i < EC; i++) ecs.forEach((b) => words.push(b[i]));
  // the fixed marks
  const m = Array.from({ length: N }, () => new Array(N).fill(0)), fixed = Array.from({ length: N }, () => new Array(N).fill(false));
  const set = (r, c, v) => { if (r >= 0 && c >= 0 && r < N && c < N) { m[r][c] = v ? 1 : 0; fixed[r][c] = true; } };
  const finder = (r, c) => { for (let y = -1; y <= 7; y++) for (let x = -1; x <= 7; x++) { const d = Math.max(Math.abs(y - 3), Math.abs(x - 3)); set(r + y, c + x, d !== 2 && d <= 3); } };
  finder(0, 0); finder(0, N - 7); finder(N - 7, 0);
  for (let i = 8; i < N - 8; i++) { set(6, i, i % 2 === 0); set(i, 6, i % 2 === 0); }
  for (let y = -2; y <= 2; y++) for (let x = -2; x <= 2; x++) set(30 + y, 30 + x, Math.max(Math.abs(y), Math.abs(x)) !== 1);
  const format = (mask) => {
    let d = mask, r = d << 10; // (M is 00)
    for (let i = 14; i >= 10; i--) if ((r >> i) & 1) r ^= 0x537 << (i - 10);
    const f = ((d << 10) | r) ^ 0x5412, bit = (i) => (f >> i) & 1;
    for (let i = 0; i < 15; i++) {
      if (i < 6) set(i, 8, bit(i)); else if (i < 8) set(i + 1, 8, bit(i)); else if (i === 8) set(8, 7, bit(i)); else set(8, 14 - i, bit(i));
      if (i < 8) set(8, N - 1 - i, bit(i)); else set(N - 15 + i, 8, bit(i));
    }
    set(N - 8, 8, 1);
  };
  format(0);
  // the words, two columns at a time from the right, up and down
  const free = [];
  for (let c = N - 1, up = true; c > 0; c -= 2, up = !up) { if (c === 6) c--; for (let k = 0; k < N; k++) for (const x of [c, c - 1]) { const r = up ? N - 1 - k : k; if (!fixed[r][x]) free.push([r, x]); } }
  free.forEach(([r, c], i) => { m[r][c] = i < words.length * 8 ? (words[i >> 3] >> (7 - (i & 7))) & 1 : 0; });
  const MASKS = [(r, c) => (r + c) % 2, (r) => r % 2, (r, c) => c % 3, (r, c) => (r + c) % 3, (r, c) => ((r >> 1) + Math.floor(c / 3)) % 2, (r, c) => ((r * c) % 2) + ((r * c) % 3), (r, c) => (((r * c) % 2) + ((r * c) % 3)) % 2, (r, c) => (((r + c) % 2) + ((r * c) % 3)) % 2];
  const flip = (k) => free.forEach(([r, c]) => { if (!MASKS[k](r, c)) m[r][c] ^= 1; });
  const cost = () => {
    let n = 0, dark = 0;
    for (let a = 0; a < N; a++) for (const line of [m[a], m.map((row) => row[a])]) {
      for (let i = 1, run = 1; i <= N; i++) { if (i < N && line[i] === line[i - 1]) run++; else { if (run >= 5) n += run - 2; run = 1; } }
      const s = line.join(''); for (const pat of ['10111010000', '00001011101']) for (let i = s.indexOf(pat); i >= 0; i = s.indexOf(pat, i + 1)) n += 40;
    }
    for (let r = 0; r < N; r++) for (let c = 0; c < N; c++) { dark += m[r][c]; if (r && c && m[r][c] === m[r - 1][c] && m[r][c] === m[r][c - 1] && m[r][c] === m[r - 1][c - 1]) n += 3; }
    return n + Math.floor(Math.abs(dark * 20 / (N * N) - 10)) * 10;
  };
  let best = 0, least = Infinity;
  for (let k = 0; k < 8; k++) { format(k); flip(k); const c = cost(); if (c < least) { least = c; best = k; } flip(k); }
  format(best); flip(best);
  return m;
}
function qrSvg(m) {
  const n = m.length; let d = '';
  m.forEach((row, r) => { for (let c = 0; c < n; c++) if (row[c]) { let w = 1; while (row[c + w]) w++; d += `M${c + 4} ${r + 4}h${w}v1h-${w}z`; c += w; } });
  return `<svg viewBox="0 0 ${n + 8} ${n + 8}" shape-rendering="crispEdges" role="img" aria-label="QR"><path fill="#fff" d="M0 0h${n + 8}v${n + 8}H0z"/><path fill="#0b0620" d="${d}"/></svg>`;
}

// ---- News of one's own songs ----
let newsTimer;
function news(words, m) {
  $('newsText').textContent = words;
  const other = m.k === 'cantplay';
  $('newsFind').hidden = !other;
  $('newsFind').onclick = () => { $('news').hidden = true; const q = [m.c, tidy(m.t)].filter(Boolean).join(' '); tab('search'); $('q').value = q; search(q); };
  $('news').hidden = false; buzz(30);
  clearTimeout(newsTimer);
  // (read once the page is in front of someone, not while the phone sleeps)
  const go = () => { newsTimer = setTimeout(() => { if (document.visibilityState === 'visible') $('news').hidden = true; else go(); }, other ? 60000 : 12000); };
  go();
}
$('newsClose').addEventListener('click', () => { $('news').hidden = true; });

// ---- The host's phone: beside skip and pause for all, the volume, new songs open or not, the end ----
let host = false, lastMine = false, passedOn = false;
$('pass').addEventListener('click', () => { passedOn = true; room?.send('done', {}, 20000); toast(T.passOk); buzz(15); renderRules(); });
let people = [], sleepAt = 0, volTimer;
const volIcon = $('volNow').innerHTML;
function volume(words) { $('volNow').textContent = words; clearTimeout(volTimer); volTimer = setTimeout(() => { $('volNow').innerHTML = volIcon; }, 4000); }
function renderHost() {
  $('host').hidden = !host || tvOnline === false || !state;
  if (state) document.querySelector('.vol').hidden = !!state.vf;
  $('hostMore').hidden = !knows(2); $('hostEnd').hidden = knows(2);
  // (the host's own sheets, that is: a guest's "Leave the party?" closed by itself at the room's next word)
  if ($('host').hidden && !leaving) closeMenu();
  if ($('host').hidden) return;
  const now = wishes.get('host')?.what || hostNow(state);
  document.querySelectorAll('#hostAdd button').forEach((b) => { b.classList.toggle('active', b.dataset.do === now); b.setAttribute('aria-pressed', String(b.dataset.do === now)); });
}
// The host's phone, whole: the last round's hour, no more songs, the sleep timer, the guests and the end,
// each a line on one sheet (party critic, 26 Dec: volume and three words were all it had)
let menuAgain = null, leaving = false;
function closeMenu() { $('menu').hidden = true; menuAgain = null; leaving = false; }
function openMenu(title, sub, rows, tight = false) {
  leaving = false;
  $('menuTitle').textContent = title; $('menuSub').textContent = sub || ''; $('menuSub').hidden = !sub;
  const list = $('menuList'); list.innerHTML = ''; list.classList.toggle('tight', tight);
  for (const r of rows) {
    const b = document.createElement('button'); b.className = (r.on ? 'on' : '') + (r.danger ? ' danger' : '');
    b.textContent = r.t; if (r.note) { const n = document.createElement('span'); n.textContent = r.note; b.append(n); }
    b.disabled = !r.go; b.onclick = () => { buzz(12); r.go?.(); };
    list.append(b);
  }
  $('menu').hidden = false;
}
// (what became of it is said: a press that never reached the TV looked the same as one that did;
// party critic, 26 Dec, round 4. A TV from before the fourth says nothing back)
const told = new Map();
function run(what, id = '', words = '') {
  const a = Math.random().toString(36).slice(2, 12);
  if (words && knows(4)) told.set(a, { words, timer: setTimeout(() => { if (told.delete(a)) toast(T.notSent); }, 7000) });
  const how = room?.send('host', { do: what, id: String(id), ...(knows(4) ? { a } : {}) }, 5000);
  if (words && !knows(4)) how?.then((h) => { if (h !== 'sent') toast(T.notSent); });
  return how;
}
function partyMenu() {
  menuAgain = partyMenu;
  openMenu(T.mTitle, '', [
    { t: T.mPlan, note: state?.last && !state?.cl ? T.mNow : state?.lastAt ? clock(state.lastAt) : T.mNoPlan, on: !!(state?.last || state?.lastAt), go: planMenu },
    { t: T.mClose, note: T.mCloseSub, on: !!state?.cl, go: () => { run('close', '', T.didClose); closeMenu(); } },
    { t: T.mSleep, note: sleepAt > Date.now() ? clock(sleepAt) : sleepAt === -1 ? T.mEndSong : sleepAt === -2 ? T.mEndAlbum : T.mOff, on: sleepAt > Date.now() || sleepAt < 0, go: sleepMenu },
    { t: T.mGuests, note: String((state?.g || []).length || ''), go: guestMenu },
    { t: T.endBtn, danger: true, go: () => { if (confirm(T.endAsk)) { run('end', '', ' '); closeMenu(); } } },
  ]);
}
// (the next eight whole hours, the first at least twenty minutes off, as the TV's own sheet has them)
function planMenu() {
  menuAgain = null;
  const first = new Date(Date.now() + 20 * 60000);
  // (every half hour for the first three, on a TV that has them too)
  const half = knows(5) ? 6 : 0;
  if (half && first.getMinutes() < 30) first.setMinutes(30, 0, 0); else { first.setMinutes(0, 0, 0); first.setHours(first.getHours() + 1); }
  const hours = Array.from({ length: half }, (_, i) => first.getTime() + i * 1800000);
  if (half) { first.setTime(hours[half - 1]); first.setMinutes(0, 0, 0); first.setHours(first.getHours() + 1); }
  for (let i = 0; i < (half ? 5 : knows(3) ? 8 : 6); i++) hours.push(first.getTime() + i * 3600000);
  openMenu(T.mPlan, T.mPlanSub, [{ t: T.mNow, go: () => { run('last', '', T.didLast); closeMenu(); } },
    // (a TV from before says nothing to an hour more than eight ahead)
    ...hours.map((at) => ({ t: clock(at), on: state?.lastAt === at, go: () => { run('lastat', at, T.didLastAt(clock(at))); closeMenu(); } })),
    { t: T.mNoPlan, go: () => { run('lastat', 0, T.didNoPlan); closeMenu(); } }], true);
}
function sleepMenu() {
  menuAgain = null;
  openMenu(T.mSleep, T.mSleepSub, [...[15, 30, 60, 90].map((n) => ({ t: T.mMin(n), go: () => { run('sleep', n, T.didSleep(clock(Date.now() + n * 60000))); closeMenu(); } })), { t: T.mOff, go: () => { run('sleep', 0, T.didSleepOff); closeMenu(); } }]);
}
function guestMenu() {
  if (menuAgain !== guestMenu) run('room');
  menuAgain = guestMenu;
  const others = people.filter((g) => g.i !== guestId);
  openMenu(T.mGuests, others.length ? '' : T.mAlone, others.map((g) => ({ t: g.n, note: g.h ? T.mHost : T.mSongs(g.s || 0), on: !!g.h, go: g.h ? null : () => {
    menuAgain = null;
    openMenu(g.n, T.mSongs(g.s || 0), [{ t: T.mKick, danger: true, go: () => { if (confirm(T.mKickAsk(g.n))) { run('remove', g.i, T.didOut(g.n)); people = people.filter((x) => x.i !== g.i); guestMenu(); } } }]);
  } })));
}
$('hostMore').addEventListener('click', () => { run('room'); partyMenu(); buzz(12); });
$('menuClose').addEventListener('click', closeMenu);
$('menu').addEventListener('click', (e) => { if (e.target === $('menu')) closeMenu(); });
document.querySelectorAll('#host [data-do]').forEach((b) => b.addEventListener('click', () => {
  if (b.dataset.do === 'end' && !confirm(T.endAsk)) return;
  // (it is told to the whole room, one press under Skip)
  if (b.dataset.do === 'last' && !state?.last && !confirm(T.lastAsk)) return;
  // (an old press landing late would be worse than one lost)
  run(b.dataset.do, '', { open: T.didOpen, last: T.didLast, pause: T.didPause, end: ' ' }[b.dataset.do] || ''); buzz(12);
  // (run() has said it if the TV never answers)
  if (['open', 'last', 'pause'].includes(b.dataset.do)) { wish('host', { what: b.dataset.do }, renderHost); renderHost(); }
}));

// ---- The host's rules: who skips, a pause on new songs (TVs that send rules only) ----
function renderRules() {
  // (nothing queued: nothing to skip to, the TV refuses it anyway)
  // (nor on a TV that is away; and the host's phone does both whatever the guests may)
  const dead = tvOnline === false;
  // (one's own song may always be let go of)
  const own = knows(4) && isMine(state?.np);
  $('skip').hidden = dead || (state?.rule === 'tv' && !host && !own) || !(state?.q || []).length ||
    // (paused by the host: a guest's skip would start the music again)
    (!!state?.hold && !state?.gp && !host);
  const pp = $('pp');
  pp.hidden = dead || (!state?.gp && !host) || !state?.np;
  if (!pp.hidden) { const on = !!state.np.pl; pp.textContent = on ? '⏸' : '▶'; pp.setAttribute('aria-label', on ? T.pauseBtn : T.playBtn); }
  if (!state?.last) lastMine = false;
  // (an older TV gives everyone one more, whatever they have waiting)
  else if (knows(3) && (state.q || []).some((s) => s.m && isMine(s))) lastMine = true;
  const soon = state?.lastAt && state.lastAt - Date.now() < 3600000 ? state.lastAt : 0;
  const slept = !!state?.slo && !state?.np?.pl, rest = slept ? T.timerDone : stops() ? T.stopsAt(clock(stops())) : stopsSometime() ? T.stopsSoon : '';
  $('lock').hidden = !state?.lock && !state?.last && !soon && !rest;
  const main = !state?.lock && !state?.last && !soon ? '' : state?.last ? (state.cl ? T.clBanner : lastMine ? T.lastMine : T.lastBanner) + (state.ends ? T.endsAbout(about(state.ends)) : '') : state?.lock ? T.lockBanner : T.lastPlan(clock(soon || 0));
  $('lock').textContent = main && rest ? `${main.replace(/\.$/, '')} · ${rest}` : main || rest;
  // (the last round waits for those who haven't picked: one who won't says so)
  if (!state?.last) passedOn = false;
  $('pass').hidden = dead || !knows(5) || !state?.last || !!state?.cl || lastMine || passedOn || host;
  renderHost();
  // While the guests take turns, "Play next" would only wait its turn: the sheet doesn't offer it
  $('shNext').hidden = !!state?.turns;
  $('shTurns').hidden = !state?.turns;
  document.querySelector('[data-t="linkLede"]').textContent = knows(3) ? T.linkLists : T.linkLede;
  dressAlls();
  document.querySelectorAll('.add').forEach((b) => { if (!b.classList.contains('done') && !b.classList.contains('sending')) b.disabled = shut(); });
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
function remember(q) {
  recent.splice(0, recent.length, q, ...recent.filter((x) => x !== q).slice(0, 7));
  store.set('np_recent', JSON.stringify(recent)); renderRecent();
}
// ---- As one types ----
// First what the TV already has of its own (liked, played lately), at once; then YouTube Music's
// songs once the fingers rest half a second. The keyboard stays up; Search on it asks for all of it,
// albums and videos too (party critic, 26 Dec: a whole word, a button and seconds of nothing)
let typedFor = '', typeTimer, typedHits = [];
const plain = (s) => String(s || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
const has = (s, words) => { const t = plain(`${tidy(s.t)} ${s.c || ''}`); return words.every((w) => t.includes(w)); };
const wordsOf = (q) => plain(q).split(/\s+/).filter(Boolean);
function fromHere(q) {
  const words = wordsOf(q), seen = new Set();
  return [...(lib?.liked || []), ...(lib?.again || [])].filter((s) => {
    if (!s?.id || seen.has(s.id)) return false;
    if (!has(s, words)) return false;
    seen.add(s.id); return true;
  }).slice(0, 3);
}
const aLink = (q) => /^https?:\/\/\S+$/i.test(q);
// (the part of the page the keyboard leaves: an iPhone's lies over it and says so only here)
let tall = 0, under = false;
function seen() {
  const v = window.visualViewport; if (!v) return;
  // (Android's Back puts its keyboard away and leaves the caret: the page stayed cleared for typing)
  const high = v.height * (v.scale || 1); tall = Math.max(tall, high);
  if (document.activeElement !== $('q')) under = false;
  else if (high < tall * 0.8) under = true;
  else if (under && high > tall * 0.92) { under = false; $('q').blur(); }
  const s = $('party').style; s.setProperty('--seen', v.height + 'px'); s.setProperty('--seenTop', v.offsetTop + 'px');
}
window.addEventListener('orientationchange', () => { tall = 0; under = false; });
window.visualViewport?.addEventListener('resize', seen); window.visualViewport?.addEventListener('scroll', seen);
$('q').addEventListener('focus', () => { seen(); $('party').classList.add('typing'); });
$('q').addEventListener('blur', () => { setTimeout(() => { if (document.activeElement !== $('q')) $('party').classList.remove('typing'); }, 120); });
$('q').addEventListener('input', () => {
  clearTimeout(typeTimer);
  const q = $('q').value.trim();
  // (a link put in the search box, as most do: the TV was asked to find a song by that name)
  if (aLink(q)) {
    ++searchSeq; shown = []; typedFor = '';
    $('results').innerHTML = `<li class="emptyNote"><button class="go">${esc(T.linkHere)}</button></li>`;
    $('results').querySelector('.go').onclick = () => search(q);
    return;
  }
  // (a TV from before this answers a search asked for whole only)
  if (!state?.v2 || !room) return;
  const seq = ++searchSeq;
  if (q.length < 2) { typedFor = ''; typedHits = []; shown = []; $('results').innerHTML = ''; $('results').classList.remove('stale'); return; }
  typedFor = q;
  const own = fromHere(q);
  // (the hits of a letter ago stand, dimmed, until the new ones come: the list blinked to "Searching…"
  // at every letter; and two letters are a name, "U2"; party critic, 26 Dec, round 4)
  drawTyped(own, typedHits, true);
  if (tvOnline === false) { if (!shown.length) $('results').innerHTML = `<li class="emptyNote">${esc(T.noAnswer)}</li>`; return; }
  typeTimer = setTimeout(async () => {
    let got = await ask('search', { q, typed: true });
    // (too quick for the TV: once more in a moment)
    if (got === 'slow' && seq === searchSeq) { await new Promise((r) => setTimeout(r, 900)); if (seq === searchSeq) got = await ask('search', { q, typed: true }); }
    if (seq !== searchSeq) return;
    if (Array.isArray(got)) { typedHits = got; drawTyped(own, got, false); return; }
    // (no answer is not "no results": what is there and still fits the words stands; Search on the keyboard asks for it whole)
    typedHits = typedHits.filter((s) => has(s, wordsOf(q))); drawTyped(own, typedHits, !typedHits.length);
    if (!own.length && !typedHits.length) $('results').innerHTML = `<li class="emptyNote">${esc(got === 'slow' ? T.slowSearch : got === 'noanswer' ? T.ytNoAnswer : T.noAnswer)}</li>`;
  }, 320);
});
// (a song that stood there already stays as it is, its picture with it: the whole list rose in anew at every letter)
const rowsHere = () => new Map([...$('results').querySelectorAll('li.row')].filter((li) => li.dataset.k).map((li) => [li.dataset.k, li]));
function rowAgain(was, s, i) {
  const old = was.get(s.id);
  if (old && old.dataset.mark === String(markOf(s) || heardAt(s))) { was.delete(s.id); old.classList.add('still'); return old; }
  const li = songRow(s, i, { add: true }); li.dataset.k = s.id;
  if (old) li.classList.add('still');
  return li;
}
function drawTyped(own, found, more) {
  const rest = found.filter((s) => !own.some((o) => o.id === s.id));
  const was = rowsHere();
  $('results').innerHTML = '';
  $('results').classList.toggle('stale', more && !!rest.length);
  shown = [...own, ...rest];
  const head = (t) => { const d = document.createElement('li'); d.className = 'divider'; d.textContent = t; $('results').append(d); };
  if (own.length) head(T.onTv);
  own.forEach((s, i) => $('results').append(rowAgain(was, s, i)));
  if (rest.length && own.length) head('YouTube Music');
  rest.forEach((s, i) => $('results').append(rowAgain(was, s, own.length + i)));
  if (more && !shown.length) $('results').innerHTML = `<li class="emptyNote">${esc(T.searching)}</li>`;
  // (only songs are looked for as one types: the rest is a press away, not "no results")
  if (!more && !shown.length) {
    const q = typedFor;
    $('results').innerHTML = `<li class="emptyNote">${esc(T.noSongs)} <button class="again">${esc(T.searchAll)}</button></li>`;
    $('results').querySelector('.again').onclick = () => search(q);
  }
}
let searchSeq = 0;
async function search(q) {
  q = q.trim();
  if (!q || !room) return;
  if (aLink(q)) { $('q').value = ''; $('q').blur(); shown = []; $('results').innerHTML = ''; sendLink(q); return; }
  clearTimeout(typeTimer); typedFor = ''; typedHits = []; $('results').classList.remove('stale');
  remember(q);
  const seq = ++searchSeq;
  // (what was found while typing stands, dimmed, until the whole answer is here)
  const stands = !!$('results').querySelector('.row');
  if (stands) $('results').classList.add('stale');
  else { shown = []; $('results').innerHTML = `<li class="emptyNote">${esc(T.searching)}</li>`; }
  $('q').blur();
  // (a quiet TV is said after five seconds, not after twenty)
  const late = setTimeout(() => { const n = $('results').querySelector('.emptyNote'); if (seq === searchSeq && n && !$('results').querySelector('.row')) n.textContent = T.stillAsking; }, 5000);
  const items = await ask('search', { q });
  clearTimeout(late);
  if (seq !== searchSeq) return;
  shown = [];
  $('results').classList.remove('stale');
  if (Array.isArray(items) && items.length) { drawResults(items, seq, 0); return; }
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
  $('results').classList.remove('stale');
  const was = rowsHere();
  $('results').innerHTML = '';
  const albums = items.albums || [];
  // (albums alone, with no song matching, are still hits)
  if (!items.length && !albums.length) { $('results').innerHTML = `<li class="emptyNote">${esc(T.noHits)}</li>`; return; }
  shown = items;
  items.forEach((s, i) => $('results').append(rowAgain(was, s, i)));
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
    // (the page stays, the one opened lit, until its songs are here)
    if (li.isConnected) { $('results').classList.add('stale'); li.classList.add('opening'); }
    else $('results').innerHTML = `<li class="emptyNote">${esc(T.loading)}</li>`;
    const got = await ask('list', { id: a.id });
    if (seq !== searchSeq) return;
    // (gone back meanwhile: the hits stand there again)
    if (albumBack !== back) return;
    shown = [];
    drawList(a, got, back, open);
  });
  return li;
}
// (an album or a playlist open among the results: its name with the way back, then its songs)
function drawList(a, got, back, again) {
  $('results').classList.remove('stale');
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
  if (allBtn?.id !== a.id && !unanswered.has('all:' + a.id)) allHow.delete(a.id);
  // (the few songs a link may have meant are to pick from, no list to put in whole)
  if (a.pick) { const n = document.createElement('li'); n.className = 'divider'; n.textContent = T.whichOne; $('results').append(n); }
  else addAllBtn($('results'), a.id, got.length);
  shown = got;
  got.forEach((s, j) => $('results').append(songRow(s, j, { add: true })));
}
// ---- A whole list at once (TVs that say they take one) ----
// (the ask still out: its list and its timer; and what came of the last one for each list, so a list
// drawn again while it is open, as the TV hears another song, keeps what its button said)
let allBtn = null;
const allHow = new Map();
function dressAll(b) {
  // (each list its own ask, several at once: one's answer marked the one pressed after it as added)
  const id = b.dataset.list, how = allHow.get(id), out = unanswered.get('all:' + id), asking = allBtn?.id === id || !!out;
  b.textContent = asking ? (out?.how === 'tv-away' || out?.how === 'later' ? T.allWaits : T.addingAll) : how?.in ? T.allIn : how?.left ? T.addMore(Math.min(25, how.left)) : T.addAll(Number(b.dataset.n));
  b.disabled = asking || !!how?.in || shut();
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
    // (asked as a song is: again if nothing is heard, the TV taking it once; a press lost on the way
    // left "Add all" as it was; party critic, 26 Dec, round 4)
    if (knows(4)) {
      buzz();
      const how = await ask4('addall', 'all:' + id, T.addAll(n), { id });
      if (how === 'tv-away') toast(T.listWaits); else if (how === 'later') { toast(T.listLater); room?.kick(); }
      return;
    }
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
/** What came of a whole list: [of] the list the answer is about (a TV from before the asks' ids: the one that waits). */
function allDone(taken, left = 0, of = '') {
  if (of) { if (taken) allHow.set(of, left > 0 ? { left } : { in: true }); dressAlls(); return; }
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
    const there = markOf(s), now = there || heardAt(s);
    if ((li.dataset.mark || '') === now) return;
    // (a + pressed a moment ago keeps its tick until the TV's queue shows the song)
    if (!there && li.querySelector('.add.done, .add[disabled]')) return;
    const fresh = songRow(s, i, { add: true });
    fresh.classList.add('still');
    li.replaceWith(fresh);
  });
}
$('searchForm').addEventListener('submit', (e) => { e.preventDefault(); search($('q').value); });

// ---- Queue ----
/** In, and no word of the room yet: what stands there is still to come. */
const comingIn = () => joining && !state && tvOnline !== false;
const ghosts = (n) => Array.from({ length: n }, (_, i) => `<li class="row ghost still" style="--w:${[62, 48, 71, 55, 40][i % 5]}%"><i></i><div class="txt"><b></b><u></u></div></li>`).join('');
let lastCount = 0;
// (your own songs say about when they play: what is left of the song on now, then the songs before
// yours; nothing when a song before it has no length, rather than a wrong time)
function etaMin(q, i) {
  const np = state?.np;
  if (!np?.dur) return null;
  const pos = np.p + (np.pl ? Date.now() - (np.t0 ?? np.at ?? Date.now()) : 0);
  let ms = Math.max(0, np.dur - pos);
  // (behind more songs than the TV sends the names of, nobody knows when)
  for (let j = 0; j < i; j++) { if (!q[j]?.d) return null; ms += q[j].d * 1000; }
  if (stopsSometime() || (stops() && Date.now() + ms > stops())) return null;
  return Math.max(1, Math.round(ms / 60000));
}

function renderQueue() {
  const q = state?.q || [];
  // (more than the TV sends the names of: how many it says there are)
  const own = state?.qn || q.filter((s) => s.m).length;
  $('qCount').textContent = own || '';
  const tb = $('tabBadge');
  tb.hidden = !own; tb.textContent = own;
  if (own > lastCount) { tb.classList.remove('pop'); void tb.offsetWidth; tb.classList.add('pop'); }
  lastCount = own;
  const ul = $('queue');
  // The TV sends the room every 15 s: a queue that did not change is left alone, and rows that
  // stay keep their place without playing their entrance again; only new songs rise in
  const unq = !!state?.unq;
  const etas = q.map((s, i) => (s.m && isMine(s) ? etaMin(q, i) : null));
  const sig = JSON.stringify([comingIn(), past.map((s) => s.id), unq, host, shut(), !!state?.tv, !!state?.np?.pl, q.map((s) => [s.id, s.by, s.m, isMine(s)]), etas]);
  if (sig === ul.dataset.sig) return;
  ul.dataset.sig = sig;
  const old = new Map([...ul.querySelectorAll('li.row')].map((li) => [li.dataset.k, li]));
  ul.innerHTML = '';
  if (comingIn()) { ul.innerHTML = ghosts(4); return; }
  if (!q.length) { ul.innerHTML = `<li class="emptyNote">${esc(T.emptyQueue)}</li>`; pastRows(ul); return; }
  let divided = false, fresh = 0;
  // (nobody's song waits: whose hands it is in, and that a song put in now goes first)
  if (state?.tv && !shut()) { divided = !q[0].m; const d = document.createElement('li'); d.className = 'divider tv'; d.textContent = T.tvPicks; ul.append(d); }
  // (two or more of one's own: together at the top, when each plays, a way to put one before
  // another and to take them all back; party critic, 26 Dec)
  const yours = q.map((s, i) => ({ s, i })).filter(({ s }) => s.m && isMine(s));
  if (state?.v2 && yours.length > 1) {
    const head = document.createElement('li'); head.className = 'yoursHead';
    head.innerHTML = `<b>${esc(T.yours)}</b><button>${esc(T.takeAll)}</button>`;
    head.querySelector('button').onclick = () => undoable(T.didTake(yours.length), yours.map(({ s }) => s.id), () => room?.send('unqueueall', {}, 20000));
    ul.append(head);
    yours.forEach(({ s, i }, n) => {
      const li = document.createElement('li'); li.className = 'yoursRow';
      li.innerHTML = `<span class="n">${n + 1}</span><div class="txt"><div class="t">${esc(tidy(s.t))}</div><div class="eta when">${esc(etas[i] != null ? whenLine(etas[i]) : T.inQueue(i + 1))}</div></div>` + (n > 0 ? `<button class="up" aria-label="${esc(T.sooner)}">↑</button>` : '');
      const up = li.querySelector('.up');
      if (up) up.onclick = () => {
        room?.send('swap', { id: s.id }, 10000); buzz(12);
        // (the two change places at the press)
        const was = state.q, a = yours[n - 1].i, now = was.slice();
        [now[a], now[i]] = [now[i], now[a]];
        state.q = now;
        const ids = (l) => l.map((x) => x.id);
        wish('swap', new Set(ids(now)).size === now.length ? { was: ids(was).join(), now: ids(now) } : {}, () => { if (state?.q === now) { state.q = was; renderQueue(); } });
        renderQueue();
      };
      ul.append(li);
    });
    const d = document.createElement('li'); d.className = 'divider'; d.textContent = T.wholeQueue; ul.append(d);
  }
  q.forEach((s, i) => {
    // (what comes after the guests' songs is told even with none of them waiting: the list read as
    // the queue itself; party critic, 26 Dec)
    if (!s.m && !divided) { divided = true; const d = document.createElement('li'); d.className = 'divider'; d.textContent = T.thenYt; ul.append(d); }
    const own1 = !!(s.m && isMine(s)), out = !!s.m && unq && (own1 || host);
    // (one of the radio's that fits right now: a + puts it among the guests' own)
    const plus = !s.m && !!state?.v2;
    const k = `${s.id}|${s.by || ''}|${s.m ? 1 : 0}|${own1 ? 1 : 0}|${out ? 1 : 0}|${plus ? 1 : 0}`;
    let li = old.get(k);
    if (li) { old.delete(k); li.classList.add('still'); }
    else { li = songRow(s, fresh++, { mine: own1, remove: out, add: plus }); li.dataset.k = k; }
    if (goingNow.has(s.id)) li.classList.add('going');
    // (the host's phone moves any of them to the front)
    li.onclick = host && s.m && knows(2) && i > 0 ? () => { menuAgain = null; openMenu(tidy(s.t), [s.c, s.by && `♪ ${s.by}`].filter(Boolean).join(' · '), [{ t: T.mNext, go: () => { run('first', s.id, T.plays(tidy(s.t))); closeMenu(); } }, { t: T.mOut, danger: true, go: () => { undoable(T.didDrop(tidy(s.t)), [s.id], () => room?.send('unqueue', { id: s.id }, 20000)); closeMenu(); } }]); } : null;
    // (when your own song plays, as a pill at the row's end before its ×, as the search's "nr N"
    // stands: in the line under the name it ran into the artist; looks critic round 10)
    // (as a third line under the artist, "Plays in ~12 min": the pill beside the × cut the
    // artist to a few letters in English; looks critic round 39, p-party-en-queue)
    let eta = li.querySelector('.eta');
    if (etas[i] == null) eta?.remove();
    else {
      if (!eta) { eta = document.createElement('div'); eta.className = 'eta when'; li.querySelector('.txt').append(eta); }
      eta.textContent = whenLine(etas[i]);
    }
    ul.append(li);
  });
  pastRows(ul);
}

/** Under the queue: what has played tonight, the latest first, each opened in YouTube Music; the last three until asked for more. */
let allPast = false;
function pastRows(ul) {
  const songs = past.filter((s) => s.id !== state?.np?.id).reverse();
  if (!songs.length) return;
  const d = document.createElement('li'); d.className = 'divider'; d.textContent = T.pastTitle; ul.append(d);
  songs.slice(0, allPast ? songs.length : 3).forEach((s, i) => {
    const li = songRow({ ...s, d: 0 }, i, {}), a = document.createElement('a');
    li.classList.add('past', 'still');
    a.href = `https://music.youtube.com/watch?v=${encodeURIComponent(s.id)}`; a.target = '_blank'; a.rel = 'noopener'; a.className = 'overLink';
    a.setAttribute('aria-label', `${T.openYtmLong}: ${tidy(s.t)}`);
    a.append(...li.childNodes);
    if (s.at) { const t = document.createElement('span'); t.className = 'at'; t.textContent = clock(s.at); a.append(t); }
    li.append(a); ul.append(li);
  });
  if (!allPast && songs.length > 3) {
    const li = document.createElement('li'); li.className = 'allRow'; li.innerHTML = `<button class="more">${esc(T.pastAll(songs.length, pastN - (past.length - songs.length)))}</button>`;
    li.querySelector('button').onclick = () => { allPast = true; ul.dataset.sig = ''; renderQueue(); };
    ul.append(li);
  }
}

// ---- The host's library ----
// (the list open under From the TV, if one is: { kind: 'liked' | 'again' | 'list', title })
let libOpen = null;
// (a TV with nothing of its own sends no library: three seconds in the room and that is what it is)
let libLate = false;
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
  if (sub?.id && allBtn?.id !== sub.id && !unanswered.has('all:' + sub.id)) allHow.delete(sub.id);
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
    if (!sub.items) { list.innerHTML = ghosts(6); list.firstChild.setAttribute('aria-label', T.loading); return; }
    if (!sub.items.length) { list.innerHTML = `<li class="emptyNote">${esc(T.emptyList)}</li>`; return; }
    if (sub.id) addAllBtn(list, sub.id, sub.items.length);
    shownLib = sub.items;
    sub.items.forEach((s, i) => list.append(songRow(s, i, { add: true })));
    return;
  }
  $('libTitle').textContent = T.fromTv;
  if (!lib && !libLate && tvOnline !== false) { list.innerHTML = ghosts(3); return; }
  if (!lib || lib.hidden) { list.innerHTML = `<li class="emptyNote">${esc(lib?.hidden ? T.libPrivate : T.libHint)}</li>`; return; }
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
  if (!room) return;
  const how = await ask4('link', m[0], T.tabLink, { url: m[0], asks: true });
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
let toPass = shared, passes = 0;
// (a room of its own to go to: sent once the line is up)
function passOn() {
  if (!toPass || !room) return;
  const turn = ++passes;
  // (let go of only once a TV is there to take it: a code mistyped, or a party just over, lost the song)
  const go = (n) => {
    if (turn !== passes || !toPass) return;
    if (!room?.online || tvOnline !== true) { if (n) setTimeout(() => go(n - 1), 120); return; }
    const what = toPass; toPass = null;
    history.replaceState(null, '', location.pathname + roomHash(store.get('np_code', '')));
    tab('link'); sendLink(what);
  };
  go(260);
}
// The QR's link from an OS TV: #CODE.SECRET (the secret is kept for this code)
if (code.length === 6 && normal(linkHash) === code) keepSecret(code, linkHash.split('.')[1] || '');
$('boot').hidden = true;
if (location.hash.startsWith('#demo')) {
  demo(location.hash.slice(6));
} else if (code.length === 6 && myName) {
  join(code).then(passOn);
} else if (shared || code.length === 6 || !overBefore()) {
  // (shared to with no party kept: the song waits for the code; it was let go without a word)
  toPass = shared; showJoin(shared ? T.shareFirst : '');
}

// A look at the page without a TV, for screenshots: party/#demo (#demo-host, -last, -news, -over, -invite, -away)
function demo(what) {
  if (what === 'over') {
    showOver([['Q6ttKWKQx5o', 'Mayonaka no Door', 'Miki Matsubara', 'Erik'], ['eDdUMyG7tM0', 'Sparkle', 'Tatsuro Yamashita', 'Moa'], ['GHdj-vZQXl0', 'Fly-Day Chinatown', 'Yasuha', 'Sara'], ['jIyyPn3j3Bw', 'Midnight Pretenders', 'Tomoko Aran', ''], ['9Gj47G2e1Jc', 'Plastic Love', 'Mariya Takeuchi', 'Sara']].map(([id, t, c, by]) => ({ id, t, c, by })));
    return;
  }
  $('join').hidden = true; $('party').hidden = false;
  $('roomCode').textContent = 'KX7-42M'; $('dot').classList.add('on'); $('offline').hidden = true;
  const now = Date.now();
  state = { host: 'Adrian', g: ['Adrian', 'Sara', 'Erik', 'Moa'], rule: 'any', turns: true, gp: true, unq: 1, all: 2, v2: 2, last: what === 'last',
    np: { id: '9Gj47G2e1Jc', t: 'Plastic Love', c: 'Mariya Takeuchi', by: 'Sara', p: 92000, dur: 474000, pl: true, at: now },
    q: [{ id: 'Q6ttKWKQx5o', t: 'Mayonaka no Door', c: 'Miki Matsubara', by: 'Erik', m: 1, d: 334 }, { id: 'eDdUMyG7tM0', t: 'Sparkle', c: 'Tatsuro Yamashita', by: 'Moa', m: 1, d: 432 },
      { id: 'jIyyPn3j3Bw', t: 'Midnight Pretenders', c: 'Tomoko Aran', by: 'Moa', m: 1, d: 316 }, { id: 'JXu3Z4u0VPs', t: 'Stay With Me', c: 'Miki Matsubara', d: 300 }, { id: 'GHdj-vZQXl0', t: 'Fly-Day Chinatown', c: 'Yasuha', d: 240 }] };
  past = [['GHdj-vZQXl0', 'Fly-Day Chinatown', 'Yasuha', 'Sara', 62], ['JXu3Z4u0VPs', 'Stay With Me', 'Miki Matsubara', '', 41], ['Q6ttKWKQx5o', 'Mayonaka no Door', 'Miki Matsubara', 'Erik', 22], ['eDdUMyG7tM0', 'Sparkle', 'Tatsuro Yamashita', 'Moa', 9]].map(([id, t, c, by, ago]) => ({ id, t, c, by, at: now - ago * 60000 }));
  mine.add('eDdUMyG7tM0'); mine.add('jIyyPn3j3Bw'); myName = shownAs = 'Moa';
  host = what === 'host'; tvOnline = what !== 'away'; $('dot').classList.toggle('on', tvOnline);
  renderNow(true); renderQueue(); renderRules();
  $('q').value = 'city pop';
  [{ id: 'Q6ttKWKQx5o', t: 'Mayonaka no Door / Stay With Me', c: 'Miki Matsubara', d: 334 }, { id: 'eDdUMyG7tM0', t: 'Sparkle', c: 'Tatsuro Yamashita', d: 432 },
    { id: 'GHdj-vZQXl0', t: 'Fly-Day Chinatown', c: 'Yasuha', d: 240 }, { id: 'jIyyPn3j3Bw', t: 'Midnight Pretenders', c: 'Tomoko Aran', d: 316 }]
    .forEach((s, i) => $('results').append(songRow(s, i, { add: true })));
  lib = { again: [state.np, ...state.q.slice(2)], liked: state.q, lists: [{ id: 'a', t: LANG === 'sv' ? 'Fredagsmys' : 'Friday night', s: T.songs(48), th: thumb('eDdUMyG7tM0') }, { id: 'b', t: 'Synthwave', s: T.songs(112), th: thumb('GHdj-vZQXl0') }, { id: 'c', t: 'Gym', s: T.songs(35), th: thumb('JXu3Z4u0VPs') }] };
  renderLib();
  if (what === 'news') news(T.notes.cantplay({ t: 'Sparkle' }), { k: 'cantplay', t: 'Sparkle', c: 'Tatsuro Yamashita' });
  if (what === 'invite') { store.set('np_code', 'KX742M'); store.set('np_secret', 'KX742M.demoDEMOdemo1234'); room = { send: async () => 'sent', close() {} }; openInvite(); }
}
// The party page's own small worker (network first): guests always get the newest page, and it
// still opens on a bad connection. It does not install the whole Neon Tokyo web app on their phone.
if ('serviceWorker' in navigator && !location.hash.startsWith('#demo')) navigator.serviceWorker.register('./sw.js', { scope: './' }).catch(() => {});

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
