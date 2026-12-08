/* Beatify Web - YouTube network layer.
   Primary path: InnerTube (youtubei.googleapis.com) straight from the browser.
   Fallback path: public Piped API instances (CORS-enabled) when direct calls
   are blocked. Everything is free; no accounts, no keys of our own. */
const YTNet = (() => {
  const KEY = 'AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8';
  const WEB_VER = '2.20260623.01.00';
  const AND_VER = '21.26.364';
  /* live-checked Dec 8: kavin.rocks (521) and adminforge (410) are dead, so
     they are out - dead instances cost real seconds on a slow connection */
  const PIPED = [
    'https://api.piped.private.coffee',
    'https://pipedapi.reallyaweso.me',
    'https://pipedapi.leptons.xyz',
    'https://pipedapi.r4fo.com'
  ];

  /* Visitor data: base64 protobuf {1: random 11-char id, 5: unix seconds}. */
  function genVisitor() {
    const abc = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
    let s = '';
    for (let i = 0; i < 11; i++) s += abc[Math.floor(Math.random() * 64)];
    let t = Math.floor(Date.now() / 1000);
    const vb = [];
    do { let b = t & 0x7f; t >>>= 7; if (t) b |= 0x80; vb.push(b); } while (t);
    const raw = [0x0a, 0x0b, ...[...s].map(c => c.charCodeAt(0)), 0x28, ...vb];
    return btoa(String.fromCharCode(...raw));
  }
  let VID = localStorage.getItem('bf_vid');
  if (!VID) { VID = genVisitor(); try { localStorage.setItem('bf_vid', VID); } catch (e) {} }

  function timeoutSignal(ms) {
    const c = new AbortController();
    setTimeout(() => c.abort(), ms);
    return c.signal;
  }

  async function innertube(endpoint, ctx, extra) {
    const body = JSON.stringify(Object.assign({ context: ctx }, extra || {}));
    const r = await fetch('https://youtubei.googleapis.com/youtubei/v1/' + endpoint + '?prettyPrint=false&alt=json&key=' + KEY, {
      method: 'POST',
      signal: timeoutSignal(12000),
      headers: {
        'Content-Type': 'application/json',
        'X-Goog-Visitor-Id': VID,
        'X-Youtube-Client-Name': String(ctx.client.clientName === 'ANDROID' ? 3 : 1),
        'X-Youtube-Client-Version': ctx.client.clientVersion
      },
      body
    });
    if (!r.ok) throw new Error('innertube ' + r.status);
    return r.json();
  }

  const webCtx = () => ({ client: { clientName: 'WEB', clientVersion: WEB_VER, hl: 'en', visitorData: VID } });
  const androidCtx = () => ({ client: { clientName: 'ANDROID', clientVersion: AND_VER, androidSdkVersion: 35, hl: 'en', visitorData: VID } });

  function durToSec(s) {
    if (!s) return 0;
    const p = s.split(':').map(Number);
    return p.reduce((a, b) => a * 60 + b, 0);
  }
  function thumb(id) { return 'https://i.ytimg.com/vi/' + id + '/hqdefault.jpg'; }

  function parseSearch(j) {
    const out = [];
    const walk = (node) => {
      if (!node || typeof node !== 'object') return;
      const v = node.videoRenderer;
      if (v && v.videoId) {
        out.push({
          id: v.videoId,
          title: (v.title && (v.title.runs ? v.title.runs.map(r => r.text).join('') : v.title.simpleText)) || 'Unknown',
          artist: (v.ownerText && v.ownerText.runs && v.ownerText.runs[0] && v.ownerText.runs[0].text) ||
                  (v.longBylineText && v.longBylineText.runs && v.longBylineText.runs[0] && v.longBylineText.runs[0].text) || 'Unknown Artist',
          duration: durToSec(v.lengthText && v.lengthText.simpleText),
          thumb: thumb(v.videoId)
        });
        return;
      }
      for (const k in node) { const c = node[k]; if (Array.isArray(c)) c.forEach(walk); else if (c && typeof c === 'object') walk(c); }
    };
    walk(j.contents);
    const seen = new Set();
    return out.filter(t => !seen.has(t.id) && seen.add(t.id)).slice(0, 20);
  }

  /* Instance racing: query every alive Piped instance in parallel and take
     the first good response (slow-internet win vs fixed-order retries), then
     prefer that instance for the rest of the session. */
  let pipedBest = null;
  function pipedRace(path, timeoutMs) {
    const order = pipedBest ? [pipedBest, ...PIPED.filter(b => b !== pipedBest)] : PIPED;
    return new Promise((resolve, reject) => {
      let pending = order.length, done = false;
      order.forEach(base => {
        fetch(base + path, { signal: timeoutSignal(timeoutMs) }).then(r => {
          if (!r.ok) throw new Error('piped ' + r.status);
          return r.json();
        }).then(j => {
          if (done) return;
          done = true; pipedBest = base;
          resolve(j);
        }).catch(() => { if (--pending === 0 && !done) reject(new Error('all piped instances failed')); });
      });
    });
  }

  async function pipedSearch(q) {
    const arr = await pipedRace('/search?q=' + encodeURIComponent(q) + '&filter=videos', 10000);
    const items = (Array.isArray(arr) ? arr : (arr.items || [])).filter(i => i.url && /[?&]v=/.test(i.url));
    if (!items.length) throw new Error('piped empty');
    return items.slice(0, 20).map(i => ({
      id: /[?&]v=([^&]+)/.exec(i.url)[1],
      title: i.title || 'Unknown',
      artist: i.uploaderName || 'Unknown Artist',
      duration: i.duration > 0 ? i.duration : 0,
      thumb: thumb(/[?&]v=([^&]+)/.exec(i.url)[1])
    }));
  }

  /* Result cache: repeat searches are instant (6h TTL in localStorage). */
  function cacheGet(k) { try { return JSON.parse(localStorage.getItem(k)); } catch (e) { return null; } }
  function cacheSet(k, v) { try {
    /* keep the cache bounded: drop oldest search entries past 60 */
    const keys = Object.keys(localStorage).filter(x => x.startsWith('bf_sq_'));
    if (keys.length > 60) keys.slice(0, keys.length - 60).forEach(x => localStorage.removeItem(x));
    localStorage.setItem(k, JSON.stringify(v));
  } catch (e) {} }

  async function search(q) {
    const ck = 'bf_sq_' + q.toLowerCase().trim();
    const hit = cacheGet(ck);
    if (hit && hit.tracks && hit.tracks.length && Date.now() - hit.ts < 6 * 3600e3) {
      return { ok: true, tracks: hit.tracks, via: 'cache' };
    }
    try {
      const j = await innertube('search', webCtx(), { query: q, params: 'EgIQAQ%3D%3D' });
      const t = parseSearch(j);
      if (t.length) { cacheSet(ck, { ts: Date.now(), tracks: t }); return { ok: true, tracks: t, via: 'innertube' }; }
      throw new Error('innertube empty');
    } catch (e) {
      try {
        const t = await pipedSearch(q);
        cacheSet(ck, { ts: Date.now(), tracks: t });
        return { ok: true, tracks: t, via: 'piped' };
      } catch (e2) {
        /* stale cache beats no results on a dead network */
        if (hit && hit.tracks && hit.tracks.length) return { ok: true, tracks: hit.tracks, via: 'cache' };
        return { ok: false, error: String(e2 && e2.message || e2) };
      }
    }
  }

  function pickAudio(j) {
    const fmts = (j.streamingData && j.streamingData.adaptiveFormats) || [];
    const aud = fmts.filter(f => f.mimeType && f.mimeType.startsWith('audio') && f.url);
    if (!aud.length) return null;
    aud.sort((a, b) => {
      const amp4 = a.mimeType.includes('mp4') ? 0 : 1, bmp4 = b.mimeType.includes('mp4') ? 0 : 1;
      return amp4 - bmp4 || (b.bitrate || 0) - (a.bitrate || 0);
    });
    return { url: aud[0].url, mime: aud[0].mimeType.split(';')[0], via: 'innertube' };
  }

  async function pipedStream(id) {
    let lastErr = null;
    for (const base of PIPED) {
      try {
        const r = await fetch(base + '/streams/' + id, { signal: timeoutSignal(9000) });
        if (!r.ok) throw new Error('piped ' + r.status);
        const j = await r.json();
        const au = (j.audioStreams || []).filter(a => a.url).sort((a, b) => (b.bitrate || 0) - (a.bitrate || 0));
        if (!au.length) throw new Error('no audio streams');
        const mp4 = au.find(a => (a.mimeType || '').includes('mp4')) || au[0];
        return { url: mp4.url, mime: mp4.mimeType || 'audio/webm', via: 'piped' };
      } catch (e) { lastErr = e; }
    }
    throw lastErr || new Error('all piped instances failed');
  }

  async function resolve(id, attempt) {
    if (!attempt) {
      try {
        const j = await innertube('player', androidCtx(), { videoId: id, contentCheckOk: true, racyCheckOk: true });
        const st = j.playabilityStatus && j.playabilityStatus.status;
        if (st !== 'OK') throw new Error('playability ' + (st || '?') + ' ' + ((j.playabilityStatus || {}).reason || ''));
        const a = pickAudio(j);
        if (a) return a;
        throw new Error('no audio formats');
      } catch (e) {
        try { return await pipedStream(id); }
        catch (e2) { return { error: String(e && e.message || e) + ' | ' + String(e2 && e2.message || e2) }; }
      }
    }
    try { return await pipedStream(id); }
    catch (e) { return { error: String(e && e.message || e) }; }
  }

  /* Synced lyrics (LRCLIB is free and CORS-enabled). Uses the fuzzy search
     endpoint because YouTube titles/channels are noisy. */
  /* Synced lyrics (LRCLIB is free and CORS-enabled). Uses the fuzzy search
     endpoint because YouTube titles/channels are noisy. When LRCLIB has a
     word-synced record, its lyricsfile field carries per-word start times
     (YAML subset) - that powers the karaoke view. */
  async function lyrics(artist, title, dur) {
    const cleanT = title.split('|')[0].replace(/\[.*?\]|\(.*?\)/g, '').trim();
    const cleanA = artist.replace(/\s*-\s*Topic$/, '').trim();
    const variants = [cleanT, cleanT.split(' - ')[0].trim()].filter((v, i, a) => v && a.indexOf(v) === i);
    const tryQ = async (a, t) => {
      const u = 'https://lrclib.net/api/search?track_name=' + encodeURIComponent(t) + (a ? '&artist_name=' + encodeURIComponent(a) : '');
      const r = await fetch(u, { signal: timeoutSignal(8000) });
      if (!r.ok) return null;
      const arr = await r.json();
      if (!Array.isArray(arr) || !arr.length) return null;
      const wordBest = arr.find(x => x.hasWordSync && x.lyricsfile);
      if (wordBest) {
        const words = parseWordSync(wordBest.lyricsfile);
        if (words.length) return { synced: words.map(w => ({ t: w.t, text: w.text })), words, approx: false };
      }
      const best = arr.find(x => x.syncedLyrics) || arr[0];
      if (best.syncedLyrics) return { synced: parseLrc(best.syncedLyrics), words: null, approx: true };
      if (best.plainLyrics) return { plain: best.plainLyrics };
      return null;
    };
    for (const v of variants) {
      const r = (await tryQ(cleanA, v).catch(() => null)) || (await tryQ('', v).catch(() => null));
      if (r) return r;
    }
    return null;
  }

  function parseLrc(lrc) {
    const out = [];
    for (const line of lrc.split('\n')) {
      const m = /\[(\d+):(\d+(?:\.\d+)?)\](.*)/.exec(line);
      if (m) out.push({ t: +m[1] * 60 + +m[2], text: m[3].trim() });
    }
    return out;
  }

  /* LRCLIB lyricsfile is a fixed-shape YAML subset:
     lines: [- text, start_ms, end_ms, words: [- text, start_ms]...]... */
  function parseWordSync(y) {
    const lines = [];
    let cur = null, curWord = null, inWords = false;
    const unq = s => {
      s = s.trim();
      if (s.length >= 2 && s[0] === "'" && s[s.length - 1] === "'") return s.slice(1, -1).replace(/''/g, "'");
      if (s.length >= 2 && s[0] === '"' && s[s.length - 1] === '"') return s.slice(1, -1);
      return s;
    };
    for (const raw of y.split('\n')) {
      const line = raw.replace(/\s+$/, '');
      let m;
      if ((m = /^- text: (.*)$/.exec(line))) {
        cur = { text: unq(m[1]), t: 0, endT: 0, words: [] };
        lines.push(cur); inWords = false; curWord = null;
      } else if (cur && !inWords && (m = /^  start_ms: (\d+)$/.exec(line))) cur.t = +m[1] / 1000;
      else if (cur && !inWords && (m = /^  end_ms: (\d+)$/.exec(line))) cur.endT = +m[1] / 1000;
      else if (cur && /^  words:/.test(line)) inWords = true;
      else if (cur && inWords && (m = /^  - text: (.*)$/.exec(line))) { curWord = { text: unq(m[1]), t: 0 }; cur.words.push(curWord); }
      else if (cur && inWords && curWord && (m = /^    start_ms: (\d+)$/.exec(line))) curWord.t = +m[1] / 1000;
    }
    return lines.filter(l => l.words && l.words.length && l.t > 0);
  }

  /* Autoplay similarity. YouTube's real related-videos feed has no
     CORS-enabled free endpoint (InnerTube /next is CORS-blocked, Piped
     /streams is broken ecosystem-wide), so this builds similarity from
     search: same artist + the song's own context, deduped. */
  async function similar(track) {
    const cleanT = (track.title || '').split('|')[0].replace(/\[.*?\]|\(.*?\)/g, '').trim();
    const cleanA = (track.artist || '').replace(/\s*-\s*Topic$/, '').trim();
    const queries = [];
    if (cleanA && cleanT) queries.push(cleanA + ' ' + cleanT.split(' - ')[0]);
    if (cleanA) queries.push(cleanA + ' songs');
    if (cleanT) queries.push(cleanT);
    const out = []; const seen = new Set();
    for (const q of queries) {
      try {
        const r = await search(q);
        if (!r.ok) continue;
        for (const t of r.tracks) {
          if (seen.has(t.id)) continue;
          seen.add(t.id); out.push(t);
        }
      } catch (e) {}
      if (out.length >= 12) break;
    }
    return out;
  }

  return { search, resolve, lyrics, similar, thumb };
})();
