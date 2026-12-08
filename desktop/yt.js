// Online source for Beatify for Windows: YouTube Music search + audio stream proxy.
const http = require('http');
const { Readable } = require('stream');
const fs = require('fs');
const path = require('path');
const { spawn } = require('child_process');
const { net } = require('electron');

/* All HTTPS goes through Chromium's network stack: it honors the system proxy and the
   Windows certificate store, so it behaves exactly like the user's browser. Node's own
   fetch ignores the Windows root store and breaks under antivirus TLS scanning. */
function nfetch(input, init, timeoutMs) {
  const req = input && typeof input === 'object' ? input : null;
  const url = typeof input === 'string' ? input : (req && req.url) || String(input);
  const opts = Object.assign({}, init);
  if (req) {
    if (!opts.method && req.method) opts.method = req.method;
    if (!opts.headers && req.headers) opts.headers = req.headers;
  }
  if (opts.headers && typeof opts.headers.forEach === 'function' && !Array.isArray(opts.headers)) {
    const h = {}; opts.headers.forEach((v, k) => { h[k] = v; }); opts.headers = h;
  }
  const m = String(opts.method || 'GET').toUpperCase();
  if (m === 'GET' || m === 'HEAD') { delete opts.body; delete opts.duplex; }
  if (opts.body === undefined || opts.body === null) { delete opts.body; delete opts.duplex; }
  /* Bounded wait: a hung connection must fail, not sit at 0:00 forever.
     The timer clears once response headers arrive, so streaming bodies are unaffected. */
  const c = new AbortController();
  const tm = setTimeout(() => c.abort(), timeoutMs || 15000);
  if (!opts.signal) opts.signal = c.signal;
  const done = (p) => p.finally(() => clearTimeout(tm));
  try {
    if (net && typeof net.fetch === 'function') return done(net.fetch(url, opts));
  } catch (e) {}
  return done(fetch(input, opts));
}

let ctx = { userData: null, execPath: process.execPath, log: () => {} };
function init(c) { ctx = Object.assign(ctx, c); loadCache(); }
function log(msg) { try { ctx.log(msg); } catch (e) {} }

function ytdlpPath() {
  if (process.platform !== 'win32') return 'yt-dlp';
  return path.join(ctx.userData, 'yt-dlp.exe');
}
async function ensureYtdlp(force) {
  const p = ytdlpPath();
  if (process.platform !== 'win32') return p;
  if (!force && fs.existsSync(p) && fs.statSync(p).size > 5e6) return p;
  log('downloading yt-dlp.exe');
  const r = await nfetch('https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe', { redirect: 'follow' });
  if (!r.ok) throw new Error('yt-dlp download http ' + r.status);
  const buf = Buffer.from(await r.arrayBuffer());
  fs.writeFileSync(p + '.tmp', buf);
  fs.renameSync(p + '.tmp', p);
  return p;
}
function runYtdlp(exe, args, timeoutMs) {
  return new Promise((resolveP, reject) => {
    const env = Object.assign({}, process.env, { ELECTRON_RUN_AS_NODE: '1', PYTHONIOENCODING: 'utf-8' });
    const child = spawn(exe, args, { env, windowsHide: true });
    let out = '', err = '';
    const t = setTimeout(() => { try { child.kill(); } catch (e) {} reject(new Error('yt-dlp timed out')); }, timeoutMs || 60000);
    child.stdout.on('data', d => { out += d; });
    child.stderr.on('data', d => { err += d; });
    child.on('error', e => { clearTimeout(t); reject(e); });
    child.on('close', code => { clearTimeout(t); code === 0 ? resolveP(out) : reject(new Error(lastLine(err) || ('yt-dlp exit ' + code))); });
  });
}
function lastLine(s) {
  const lines = String(s || '').split(/\r?\n/).filter(l => /ERROR/.test(l));
  return (lines.pop() || String(s || '').trim().split(/\r?\n/).pop() || '').slice(0, 220);
}
let ytdlpUpdated = false;
async function viaYtdlp(id, variant) {
  let exe = await ensureYtdlp(false);
  const args = ['-j', '--no-playlist', '--no-warnings', '--no-update', '-f', 'bestaudio[ext=m4a]/bestaudio/best',
    '--js-runtimes', 'node:' + ctx.execPath, 'https://www.youtube.com/watch?v=' + id];
  const EA = ['youtube:player_client=default,-web,-web_safari', null, 'youtube:player_client=tv,android_vr,ios'][variant || 0];
  if (EA) args.splice(args.length - 1, 0, '--extractor-args', EA);
  const env_run = async (e) => runYtdlp(e, args, 70000);
  let out;
  try { out = await env_run(exe); }
  catch (e1) {
    if (process.platform === 'win32' && !ytdlpUpdated) {
      ytdlpUpdated = true;
      try { exe = await ensureYtdlp(true); out = await env_run(exe); } catch (e2) { throw e2; }
    } else throw e1;
  }
  const j = JSON.parse(out.split('\n').filter(Boolean).pop());
  const headers = Object.assign({}, j.http_headers || {});
  const ext = j.audio_ext || j.ext || 'm4a';
  const mime = ext === 'webm' || ext === 'opus' ? 'audio/webm' : 'audio/mp4';
  return { url: j.url, mime, headers, at: Date.now(), client: 'yt-dlp' };
}
async function probeUrl(url, headers) {
  const h = Object.assign({}, headers, { Range: 'bytes=0-1' });
  const r = await nfetch(url, { headers: h });
  const ct = (r.headers.get('content-type') || '').split(';')[0].toLowerCase();
  try { r.body && r.body.cancel(); } catch (e) {}
  return { status: r.status, mime: ct };
}
/* The element can only play what Chromium decodes: AAC in mp4 first, then opus
   in webm. Anything else (or a 200 that is secretly an HTML error page) is out. */
function decodable(m) {
  m = String(m || '').split(';')[0].toLowerCase();
  return m === 'audio/mp4' || m === 'audio/x-m4a' || m === 'audio/webm' || m === 'video/mp4' || m === 'video/webm' || m === 'application/octet-stream';
}
function fmtRank(f) {
  const m = String(f.mime_type || '').toLowerCase();
  const base = m.includes('mp4') ? 0 : m.includes('webm') ? 1 : 2;
  return base * 1e9 - (f.bitrate || 0);
}

let ytPromise = null;
function getYt() {
  if (!ytPromise) {
    ytPromise = import('youtubei.js').then(m => { try { m.Log.setLevel(m.Log.Level.NONE); } catch (e) {} return m.Innertube.create({ retrieve_player: true, generate_session_locally: true, fetch: (input, init) => nfetch(input, init) }); })
      .catch(e => { ytPromise = null; throw e; });
  }
  return ytPromise;
}

function bigThumb(u) {
  if (!u) return null;
  u = u.replace(/^\/\//, 'https://');
  /* only rewrite google-hosted thumbs that carry a size suffix; anything else is kept as-is */
  if (!/(googleusercontent|ggpht)\.com/.test(u)) return u;
  return u.replace(/=w\d+-h\d+[^&]*$/, '=w400-h400-l90-rj');
}

async function search(query) {
  const yt = await getYt();
  const res = await yt.music.search(query, { type: 'song' });
  const shelf = (res.contents || []).find(s => s.contents && s.contents.length) || { contents: [] };
  const out = [];
  for (const it of shelf.contents) {
    if (!it.id) continue;
    const thumbs = it.thumbnails || (it.thumbnail && it.thumbnail.contents) || [];
    out.push({
      id: 'yt:' + it.id,
      yt: it.id,
      title: it.title || 'Unknown',
      artist: (it.artists && it.artists.map(a => a.name).join(', ')) || (it.author && it.author.name) || 'Unknown Artist',
      album: (it.album && it.album.name) || 'YouTube Music',
      duration: (it.duration && it.duration.seconds) || 0,
      thumb: bigThumb(thumbs.length ? thumbs[thumbs.length - 1].url : null),
      genre: '', trackNo: 0, addedAt: 0
    });
  }
  return out;
}

async function searchSafe(q, n) {
  try { return (await search(q)).slice(0, n); } catch (e) { log('home search failed ' + q + ': ' + (e && e.message)); return []; }
}
let homeCache = new Map();
async function home(seeds) {
  seeds = (seeds || []).filter(Boolean).slice(0, 3).map(String);
  const key = seeds.join('|');
  const hit = homeCache.get(key);
  if (hit && Date.now() - hit.at < 10 * 60 * 1000) return hit.sections;
  const defs = [
    { title: 'Trending in India', q: 'trending hindi songs this week' },
    { title: 'Bollywood Hits', q: 'top bollywood songs' },
    { title: 'Punjabi Popular', q: 'top punjabi songs' },
    { title: 'Chill Hindi', q: 'chill hindi songs lofi' }
  ];
  const jobs = [];
  seeds.forEach(a => jobs.push({ title: 'Because you listen to ' + a, q: a + ' best songs', skip: a }));
  defs.forEach(d => jobs.push(d));
  const results = await Promise.all(jobs.map(j => searchSafe(j.q, 12)));
  const sections = jobs.map((j, i) => ({ title: j.title, tracks: results[i] })).filter(s => s.tracks.length);
  if (sections.length) homeCache.set(key, { at: Date.now(), sections });
  return sections;
}

const CLIENTS = ['ANDROID', 'IOS', 'TV', 'WEB_EMBEDDED', 'MWEB', 'WEB'];

/* Ported from the Android app's PlayerClient.kt: googlevideo bakes the minting
   client into the URL as c=/cver= and compares it against the headers of the
   media request. A mismatch means throttling, a 403, or a 200 error body that
   the audio element then reports as a format error. Dress each fetch as the
   client that minted the URL. */
const WEB_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36';
const PLAYER_CLIENTS = {
  IOS: { userAgent: 'com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)' },
  ANDROID: { userAgent: 'com.google.android.youtube/21.26.364 (Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002; Cronet/132.0.6834.79) gzip' },
  ANDROID_MUSIC: { userAgent: 'com.google.android.apps.youtube.music/8.39.42 (Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002) gzip' },
  ANDROID_VR: { userAgent: 'com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip' },
  TVHTML5: { userAgent: 'Mozilla/5.0(SMART-TV; Linux; Tizen 4.0.0.2) AppleWebkit/605.1.15 (KHTML, like Gecko) SamsungBrowser/9.2 TV Safari/605.1.15', origin: 'https://www.youtube.com' },
  WEB_REMIX: { userAgent: WEB_UA, origin: 'https://music.youtube.com' },
  WEB: { userAgent: WEB_UA, origin: 'https://www.youtube.com' },
};
function clientForStreamUrl(url) {
  try {
    const u = new URL(url);
    const name = (u.searchParams.get('c') || '').toUpperCase();
    if (!name) return PLAYER_CLIENTS.IOS;
    if (name.startsWith('IOS')) return PLAYER_CLIENTS.IOS;
    if (name === 'ANDROID_MUSIC') return PLAYER_CLIENTS.ANDROID_MUSIC;
    if (name === 'ANDROID_VR' || name.startsWith('ANDROID_VR')) return PLAYER_CLIENTS.ANDROID_VR;
    if (name.startsWith('ANDROID')) return PLAYER_CLIENTS.ANDROID;
    if (name.startsWith('TVHTML5')) return PLAYER_CLIENTS.TVHTML5;
    if (name === 'WEB_REMIX') return PLAYER_CLIENTS.WEB_REMIX;
    if (name.startsWith('WEB') || name === 'MWEB') return PLAYER_CLIENTS.WEB;
    return PLAYER_CLIENTS.IOS;
  } catch (e) { return PLAYER_CLIENTS.IOS; }
}
function mediaHeaders(url) {
  const c = clientForStreamUrl(url);
  const h = { 'User-Agent': c.userAgent };
  if (c.origin) { h['Origin'] = c.origin; h['Referer'] = c.origin + '/'; }
  return h;
}
const cache = new Map(); // id -> {url, mime, headers, at, exp, client}

/* stream URLs stay valid for hours (YouTube's expire param) - cache them that long and keep them across restarts */
function streamTtl(url) {
  try {
    const ex = Number(new URL(url).searchParams.get('expire'));
    if (ex) return Math.max(5 * 60 * 1000, Math.min(5 * 3600 * 1000, ex * 1000 - Date.now() - 10 * 60 * 1000));
  } catch (e) {}
  return 30 * 60 * 1000;
}
function cacheFile() { return ctx.userData ? path.join(ctx.userData, 'stream-cache.json') : null; }
function loadCache() {
  try {
    const f = cacheFile(); if (!f) return;
    const rows = JSON.parse(fs.readFileSync(f, 'utf8'));
    const now = Date.now();
    for (const [id, r] of rows) if (r && r.url && r.exp > now) cache.set(id, r);
    log('stream cache restored: ' + cache.size + ' entries');
  } catch (e) {}
}
let saveTimer = null;
function saveCache() {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => {
    try {
      const f = cacheFile(); if (!f) return;
      const now = Date.now();
      const rows = [...cache.entries()].filter(([, r]) => r.exp > now).slice(-200);
      fs.writeFileSync(f + '.tmp', JSON.stringify(rows));
      fs.renameSync(f + '.tmp', f);
    } catch (e) {}
  }, 400);
}
function cachePut(id, r) { r.exp = Date.now() + streamTtl(r.url); cache.set(id, r); saveCache(); }
function cacheHit(id) { const h = cache.get(id); return h && Date.now() < h.exp ? h : null; }

async function resolve(id, attempt) {
  attempt = attempt || 0;
  if (attempt > 0) cache.delete(id);
  const hit = cacheHit(id);
  if (hit) return hit;
  const errs = [];
  if (attempt !== 1) try {
    const r = await viaInnertube(id, attempt);
    cachePut(id, r); log('stream ok ' + id + ' via ' + r.client + ' ' + r.mime + ' attempt ' + attempt); return r;
  } catch (e) { errs.push('innertube: ' + String(e && e.message || e).slice(0, 160)); }
  try {
    const r = await viaYtdlp(id, attempt);
    const st = await probeUrl(r.url, r.headers);
    if (st >= 400) throw new Error('stream http ' + st);
    cachePut(id, r); log('stream ok ' + id + ' via yt-dlp attempt ' + attempt); return r;
  } catch (e) { errs.push('yt-dlp: ' + String(e && e.message || e).slice(0, 220)); }
  const msg = errs.join(' | ');
  log('stream FAILED ' + id + ' attempt ' + attempt + ' :: ' + msg);
  throw new Error(msg);
}

async function alt(title, artist, duration, excludeId) {
  const q = (title + ' ' + artist).slice(0, 120);
  const yt = await getYt();
  const cands = [];
  for (const type of ['song', 'video']) {
    try {
      const res = await yt.music.search(q, { type });
      for (const sh of res.contents || []) for (const it of sh.contents || []) {
        if (it.id && it.id !== excludeId) cands.push({ id: it.id, dur: (it.duration && it.duration.seconds) || 0 });
      }
    } catch (e) { log('alt search ' + type + ' failed: ' + (e && e.message)); }
  }
  const ok = cands.find(c => !duration || !c.dur || Math.abs(c.dur - duration) <= 15) || cands[0];
  log('alt for ' + excludeId + ' -> ' + (ok ? ok.id : 'none'));
  return ok ? ok.id : null;
}

async function viaInnertube(id, attempt) {
  const yt = await getYt();
  const order = (attempt || 0) >= 2 ? CLIENTS.slice().reverse() : CLIENTS;
  const one = async (client) => {
    const info = await yt.getBasicInfo(id, { client });
    const cua = (yt.session.context && yt.session.context.client && yt.session.context.client.userAgent) || undefined;
    const headers = cua ? { 'User-Agent': cua } : {};
    const sd = info.streaming_data || {};
    const all = (sd.adaptive_formats || []).concat(sd.formats || []);
    const audio = all.filter(f => String(f.mime_type || '').startsWith('audio'))
      .sort((a, b) => fmtRank(a) - fmtRank(b)).slice(0, 5);
    /* Per-video some formats 403 or throttle (signatureCipher / n-param): try each
       candidate and log the exact itag + status that failed. */
    if (!audio.length) throw new Error(client + ' no audio formats');
    const errs = [];
    for (const fmt of audio) {
      try {
        const url = await fmt.decipher(yt.session.player);
        if (!url) { errs.push('itag ' + fmt.itag + ' no url'); continue; }
        const pr = await probeUrl(url, headers);
        if (pr.status >= 400) { errs.push('itag ' + fmt.itag + ' http ' + pr.status); continue; }
        if (!decodable(pr.mime)) { errs.push('itag ' + fmt.itag + ' bad mime ' + (pr.mime || 'none')); continue; }
        return { url, mime: (fmt.mime_type || 'audio/mp4').split(';')[0], headers, at: Date.now(), client };
      } catch (e) { errs.push('itag ' + (fmt && fmt.itag) + ' ' + String(e && e.message || e).slice(0, 80)); }
    }
    throw new Error(client + ': ' + errs.join(', '));
  };
  /* race the first 3 clients in parallel - a slow or dead client no longer stalls playback start */
  let lastErr = null;
  try { return await Promise.any(order.slice(0, 3).map(c => one(c))); }
  catch (e) { lastErr = (e && e.errors && e.errors.length) ? new Error(e.errors.map(x => String(x && x.message || x).slice(0, 120)).join(' | ')) : e; }
  for (const client of order.slice(3)) {
    try { return await one(client); } catch (e) { lastErr = e; }
  }
  throw lastErr || new Error('no playable stream');
}
function warmup() { getYt().catch(() => {}); }

let server = null;
function startServer() {
  return new Promise((resolveP) => {
    if (server) return resolveP(server.address().port);
    server = http.createServer(async (req, res) => {
      const m = (req.url || '').match(/^\/s\/([\w-]{6,20})/);
      if (!m) { res.writeHead(404); return res.end(); }
      try {
        const info = await resolve(m[1]);
        const CH = 1024 * 1024;
        const rm = /bytes=(\d*)-(\d*)/.exec(req.headers.range || '');
        let start = rm && rm[1] ? Number(rm[1]) : 0;
        let reqEnd = rm && rm[2] ? Number(rm[2]) : null;
        const base = Object.assign({}, info.headers);
        delete base['Accept-Encoding'];
        const get = (s, e) => nfetch(info.url, { headers: Object.assign({}, base, { Range: 'bytes=' + s + '-' + e }) }, 30000);
        let up = await get(start, start + CH - 1);
        if (up.status >= 400) { cache.delete(m[1]); log('proxy upstream error ' + up.status); res.writeHead(502, { 'Access-Control-Allow-Origin': '*' }); return res.end(); }
        /* Never relay an error/consent page as if it were audio: re-resolve once, then fail loud. */
        if (!decodable(up.headers.get('content-type'))) {
          log('proxy upstream bad mime ' + (up.headers.get('content-type') || 'none') + ' for ' + m[1] + ', re-resolving');
          cache.delete(m[1]);
          try {
            const ni = await resolve(m[1], 1);
            Object.assign(info, ni);
            Object.keys(base).forEach(k => delete base[k]); Object.assign(base, ni.headers); delete base['Accept-Encoding'];
            up = await get(start, start + CH - 1);
          } catch (e2) { log('proxy re-resolve failed: ' + e2.message); }
          if (up.status >= 400 || !decodable(up.headers.get('content-type'))) {
            log('proxy still bad mime/status for ' + m[1]);
            res.writeHead(502, { 'Access-Control-Allow-Origin': '*' }); return res.end();
          }
        }
        const cr = /bytes (\d+)-(\d+)\/(\d+|\*)/.exec(up.headers.get('content-range') || '');
        const total = cr && cr[3] !== '*' ? Number(cr[3]) : (up.status === 200 ? Number(up.headers.get('content-length')) : null);
        if (reqEnd === null || (total && reqEnd >= total)) reqEnd = total ? total - 1 : null;
        const ctype = (up.headers.get('content-type') || info.mime).split(';')[0];
        log('proxy ' + m[1] + ' range=' + (req.headers.range || '-') + ' upstream=' + up.status + ' type=' + ctype + ' total=' + total);
        const h = { 'Content-Type': ctype, 'Accept-Ranges': 'bytes', 'Access-Control-Allow-Origin': '*', 'Access-Control-Expose-Headers': 'Content-Length, Content-Range' };
        if (total && reqEnd !== null) {
          h['Content-Length'] = String(reqEnd - start + 1);
          if (rm) h['Content-Range'] = 'bytes ' + start + '-' + reqEnd + '/' + total;
        }
        res.writeHead(rm ? 206 : 200, h);
        let closed = false;
        req.on('close', () => { closed = true; });
        let pos = start;
        async function* withStall(stream, ms){
          const r = stream.getReader();
          try{
            for(;;){
              const { value, done } = await Promise.race([
                r.read(),
                new Promise((_, rej)=>setTimeout(()=>rej(new Error('upstream read stalled')), ms||60000))
              ]);
              if(done) break;
              yield value;
            }
          } finally { try{ r.cancel().catch(()=>{}); }catch(e){} }
        }
        /* Slow-network patience: an interruption never kills the song. The loop
           resumes from the current byte with a fresh range request, re-resolving
           the URL when the old one has gone stale, and only gives up after six
           consecutive failures. */
        let fails = 0;
        const resume = async (why) => {
          log('stream interrupted at ' + pos + ' (' + String(why).slice(0, 120) + '), resuming');
          await new Promise(r => setTimeout(r, 800));
          up = await get(pos, pos + CH - 1);
          if (up.status >= 400) {
            log('resume got ' + up.status + ', re-resolving');
            cache.delete(m[1]);
            const ni = await resolve(m[1], 1);
            Object.assign(info, ni);
            Object.keys(base).forEach(k => delete base[k]); Object.assign(base, ni.headers); delete base['Accept-Encoding'];
            up = await get(pos, pos + CH - 1);
            if (up.status >= 400) throw new Error('resume failed: http ' + up.status);
          }
        };
        while (!closed) {
          try {
            if (up.status === 200 && !cr) {
              for await (const chunk of withStall(up.body)) { if (closed) break; res.write(chunk); }
              break;
            }
            let got = 0;
            for await (const chunk of withStall(up.body)) {
              if (closed) break;
              let buf = Buffer.from(chunk);
              if (reqEnd !== null && pos + buf.length - 1 > reqEnd) buf = buf.subarray(0, reqEnd - pos + 1);
              if (buf.length) res.write(buf);
              pos += buf.length; got += buf.length;
            }
            fails = 0;
            if (closed || (reqEnd !== null && pos > reqEnd) || (total && pos >= total)) break;
            up = await get(pos, pos + CH - 1);
            if (up.status >= 400) { await resume('http ' + up.status); }
          } catch (e) {
            if (closed) break;
            if (up.status === 200 && !cr && pos > start) { log('upstream ignored Range, cannot resume mid-stream at ' + pos); break; }
            if (++fails > 6) { log('stream gave up at ' + pos + ' after ' + fails + ' failures: ' + String(e && e.message || e).slice(0, 120)); break; }
            try { await resume(e && e.message || e); } catch (e2) { if (++fails > 6) { log('stream gave up at ' + pos + ': ' + String(e2 && e2.message || e2).slice(0, 120)); break; } }
          }
        }
        res.end();
      } catch (e) {
        log('proxy exception: ' + String(e && e.message || e).slice(0, 200));
        cache.delete(m[1]);
        if (!res.headersSent) { res.writeHead(502, { 'Content-Type': 'text/plain', 'Access-Control-Allow-Origin': '*' }); res.end(String(e && e.message || e)); } else { res.destroy(); }
      }
    });
    server.listen(0, '127.0.0.1', () => resolveP(server.address().port));
  });
}

module.exports = { _cache: cache, alt, init, home, search, startServer, resolve, warmup };

