// Online source for Beatify for Windows: YouTube Music search + audio stream proxy.
const http = require('http');
const { Readable } = require('stream');

let ytPromise = null;
function getYt() {
  if (!ytPromise) {
    ytPromise = import('youtubei.js').then(m => { try { m.Log.setLevel(m.Log.Level.NONE); } catch (e) {} return m.Innertube.create({ retrieve_player: true, generate_session_locally: true }); })
      .catch(e => { ytPromise = null; throw e; });
  }
  return ytPromise;
}

function bigThumb(u) {
  if (!u) return null;
  return u.replace(/=w\d+-h\d+[^&]*$/, '=w400-h400-l90-rj').replace(/^\/\//, 'https://');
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

const CLIENTS = ['ANDROID', 'IOS', 'TV', 'WEB_EMBEDDED', 'MWEB', 'WEB'];
const cache = new Map(); // id -> {url, ua, at}

async function resolve(id) {
  const hit = cache.get(id);
  if (hit && Date.now() - hit.at < 4 * 60 * 1000) return hit;
  const yt = await getYt();
  let lastErr = null;
  for (const client of CLIENTS) {
    try {
      const info = await yt.getBasicInfo(id, { client });
      const fmt = info.chooseFormat({ type: 'audio', quality: 'best' });
      const url = await fmt.decipher(yt.session.player);
      if (!url) continue;
      const hdr = { Range: 'bytes=0-1' };
      const cua = (yt.session.context && yt.session.context.client && yt.session.context.client.userAgent) || undefined;
      if (cua) hdr['User-Agent'] = cua;
      const probe = await fetch(url, { headers: hdr });
      try { probe.body && probe.body.cancel(); } catch (e) {}
      if (probe.status >= 400) { lastErr = new Error('client ' + client + ' rejected: ' + probe.status); continue; }
      const ua = (yt.session.context && yt.session.context.client && yt.session.context.client.userAgent) || undefined;
      const r = { url, mime: (fmt.mime_type || 'audio/mp4').split(';')[0], ua, at: Date.now(), client, len: fmt.content_length ? Number(fmt.content_length) : null };
      cache.set(id, r);
      return r;
    } catch (e) { lastErr = e; }
  }
  throw lastErr || new Error('no playable stream');
}

let server = null;
function startServer() {
  return new Promise((resolveP) => {
    if (server) return resolveP(server.address().port);
    server = http.createServer(async (req, res) => {
      const m = (req.url || '').match(/^\/s\/([\w-]{6,20})/);
      if (!m) { res.writeHead(404); return res.end(); }
      try {
        const info = await resolve(m[1]);
        const headers = { Range: req.headers.range || 'bytes=0-' };
        if (info.ua) headers['User-Agent'] = info.ua;
        let up = await fetch(info.url, { headers });
        if (up.status >= 400) { cache.delete(m[1]); res.writeHead(502); return res.end(); }
        const h = { 'Content-Type': info.mime, 'Accept-Ranges': 'bytes' };
        for (const k of ['content-length', 'content-range']) { const v = up.headers.get(k); if (v) h[k] = v; }
        res.writeHead(up.status, h);
        Readable.fromWeb(up.body).on('error', () => res.destroy()).pipe(res);
        req.on('close', () => { try { up.body.cancel(); } catch (e) {} });
      } catch (e) {
        cache.delete(m[1]);
        res.writeHead(502, { 'Content-Type': 'text/plain' });
        res.end(String(e && e.message || e));
      }
    });
    server.listen(0, '127.0.0.1', () => resolveP(server.address().port));
  });
}

module.exports = { search, startServer, resolve };
