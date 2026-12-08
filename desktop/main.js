const { app, BrowserWindow, ipcMain, dialog, shell, net } = require('electron');
const path = require('path');
const fs = require('fs');
const crypto = require('crypto');
const yt = require('./yt');

/* Same as yt.js: route HTTPS through Chromium's stack (system proxy + Windows cert store). */
function nfetch(input, init) {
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
  try {
    if (net && typeof net.fetch === 'function') return net.fetch(url, opts);
  } catch (e) {}
  return fetch(input, init);
}

const AUDIO_EXTS = new Set(['.mp3', '.flac', '.wav', '.ogg', '.oga', '.m4a', '.aac', '.wma', '.opus', '.aiff', '.aif']);
let win = null;

function userDataFile(name) { return path.join(app.getPath('userData'), name); }

function scanDir(dir, out) {
  let entries;
  try { entries = fs.readdirSync(dir, { withFileTypes: true }); } catch (e) { return; }
  for (const e of entries) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) {
      if (!e.name.startsWith('.') && e.name !== 'node_modules') scanDir(p, out);
    } else if (AUDIO_EXTS.has(path.extname(e.name).toLowerCase())) {
      out.push(p);
    }
  }
}

async function parseTrack(filePath, coversDir) {
  const stat = fs.statSync(filePath);
  const base = path.basename(filePath, path.extname(filePath));
  let title = base, artist = 'Unknown Artist', album = 'Unknown Album', duration = 0, genre = '', coverPath = null, trackNo = 0;
  try {
    const mm = require('music-metadata');
    const meta = await mm.parseFile(filePath, { duration: true });
    if (meta.common.title) title = meta.common.title;
    if (meta.common.artist) artist = meta.common.artist;
    else if (meta.common.artists && meta.common.artists.length) artist = meta.common.artists.join(', ');
    if (meta.common.album) album = meta.common.album;
    if (meta.common.genre && meta.common.genre.length) genre = meta.common.genre[0];
    if (meta.common.track && meta.common.track.no) trackNo = meta.common.track.no;
    if (meta.format.duration) duration = meta.format.duration;
    const pic = meta.common.picture && meta.common.picture[0];
    if (pic) {
      const hash = crypto.createHash('md5').update(album + '|' + artist).digest('hex');
      const ext = pic.format === 'image/png' ? '.png' : '.jpg';
      const cp = path.join(coversDir, hash + ext);
      if (!fs.existsSync(cp)) fs.writeFileSync(cp, pic.data);
      coverPath = cp;
    }
  } catch (e) {
    const m = base.match(/^(.+?)\s*-\s*(.+)$/);
    if (m) { artist = m[1].trim(); title = m[2].trim(); }
  }
  const id = crypto.createHash('md5').update(filePath).digest('hex');
  return { id, path: filePath, title, artist, album, genre, duration, coverPath, trackNo, addedAt: stat.mtimeMs };
}

function createWindow() {
  win = new BrowserWindow({
    width: 1480, height: 920,
    minWidth: 1024, minHeight: 640,
    backgroundColor: '#000000',
    autoHideMenuBar: true,
    title: 'Beatify',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      webSecurity: true
    }
  });
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'));
}

function writeLog(msg) {
  try { fs.appendFileSync(userDataFile('beatify-log.txt'), new Date().toISOString() + ' ' + msg + '\n'); } catch (e) {}
}

function cleanTitle(s) {
  return String(s || '').replace(/\s*[\(\[][^\)\]]*(from|feat|ft\.|official|video|audio|lyric|remix|version|soundtrack)[^\)\]]*[\)\]]/ig, '').replace(/\s+/g, ' ').trim();
}
async function fetchLyrics(t) {
  const title = cleanTitle(t.title), artist = String(t.artist || '').split(',')[0].trim();
  if (!title) return null;
  const dur = Math.round(Number(t.duration) || 0);
  const key = crypto.createHash('md5').update(title + '|' + artist + '|' + dur).digest('hex');
  const dir = path.join(app.getPath('userData'), 'lyrics'); fs.mkdirSync(dir, { recursive: true });
  const cf = path.join(dir, key + '.json');
  try { return JSON.parse(fs.readFileSync(cf, 'utf8')); } catch (e) {}
  try {
    const w = await wordLyrics(title, artist, dur);
    if (w) { try { fs.writeFileSync(cf, JSON.stringify(w)); } catch (e) {} return w; }
  } catch (e) { writeLog('word lyrics error: ' + (e && e.message)); }
  const H = { 'User-Agent': 'Beatify-Windows/1.0 (https://github.com/unitymayank/Beatify)' };
  const pick = (d) => d && !d.instrumental && (d.syncedLyrics || d.plainLyrics) ? d : null;
  let hit = null;
  try {
    const u = 'https://lrclib.net/api/get?track_name=' + encodeURIComponent(title) + '&artist_name=' + encodeURIComponent(artist) + (dur ? '&duration=' + dur : '');
    const r = await nfetch(u, { headers: H });
    if (r.ok) hit = pick(await r.json());
  } catch (e) {}
  if (!hit || !hit.syncedLyrics) {
    try {
      const r = await nfetch('https://lrclib.net/api/search?q=' + encodeURIComponent(title + ' ' + artist), { headers: H });
      if (r.ok) {
        const list = (await r.json()).filter(d => d.syncedLyrics && (!dur || Math.abs((d.duration || 0) - dur) <= 10));
        if (list.length) hit = list[0];
        else if (!hit) { const l2 = (await Promise.resolve([])); }
      }
    } catch (e) {}
  }
  if (!hit) {
    const kg = await kugouLyrics(title, artist, dur);
    if (kg) { try { fs.writeFileSync(cf, JSON.stringify(kg)); } catch (e) {} return kg; }
    writeLog('no lyrics for ' + title + ' - ' + artist); return null;
  }
  if (hit.syncedLyrics) {
    const out = { kind: 'lrc', text: hit.syncedLyrics };
    try { fs.writeFileSync(cf, JSON.stringify(out)); } catch (e) {}
    return out;
  }
  const kg = await kugouLyrics(title, artist, dur);
  if (kg) return kg;
  return { kind: 'txt', text: hit.plainLyrics };
}

function ttmlTime(s) {
  s = String(s || '').trim();
  if (!s) return NaN;
  if (/s$/.test(s)) return parseFloat(s);
  const p = s.split(':').map(parseFloat);
  if (p.some(isNaN)) return NaN;
  return p.reduce((a, v) => a * 60 + v, 0);
}
function unent(s) {
  return s.replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&apos;|&#39;/g, "'").replace(/&#(\d+);/g, (x, n) => String.fromCharCode(+n));
}
function parseTtmlWords(xml) {
  const lines = [];
  const pre = /<p\b([^>]*)>([\s\S]*?)<\/p>/g;
  let pm;
  while ((pm = pre.exec(xml))) {
    const attrs = pm[1];
    const bm = /begin="([^"]+)"/.exec(attrs), em = /end="([^"]+)"/.exec(attrs);
    let inner = pm[2]
      .replace(/<span\b[^>]*ttm:role="x-(?:translation|roman)"[^>]*>[\s\S]*?<\/span>/g, '')
      .replace(/<span\b[^>]*ttm:role="x-bg"[^>]*>([\s\S]*?)<\/span>\s*<\/span>/g, (x, y) => y);
    const words = [];
    const sre = /<span\b([^>]*?)>([\s\S]*?)<\/span>|([^<]+)/g;
    let sm, pendingSpace = false;
    while ((sm = sre.exec(inner))) {
      if (sm[3] !== undefined) { if (/\s/.test(sm[3]) && words.length) words[words.length - 1].sp = true; continue; }
      const wb = /begin="([^"]+)"/.exec(sm[1]), we = /end="([^"]+)"/.exec(sm[1]);
      const txt = unent(sm[2].replace(/<[^>]+>/g, ''));
      if (!txt.trim()) { if (words.length) words[words.length - 1].sp = true; continue; }
      if (!wb || !we) continue;
      words.push({ t: ttmlTime(wb[1]), e: ttmlTime(we[1]), w: txt.trim(), sp: false });
    }
    if (!words.length || !bm) continue;
    // join sub-word pieces that were not separated by a space
    const t0 = ttmlTime(bm[1]);
    lines.push({ t: isNaN(t0) ? words[0].t : t0, e: em ? ttmlTime(em[1]) : words[words.length - 1].e, txt: words.map(x => x.w + (x.sp ? ' ' : '')).join('').trim(), words });
  }
  return lines;
}
function parseQrc(text) {
  const lines = [];
  for (const raw of text.split(/\r?\n/)) {
    const lm = /^\[(\d+),(\d+)\](.*)$/.exec(raw);
    if (!lm) continue;
    const words = [];
    const wre = /([^()]*?)\((\d+),(\d+)\)/g;
    let wm;
    while ((wm = wre.exec(lm[3]))) {
      const w = wm[1];
      const t = +wm[2] / 1000, e = (+wm[2] + +wm[3]) / 1000;
      if (!w.trim()) { if (words.length) words[words.length - 1].sp = true; continue; }
      words.push({ t, e, w: w.replace(/\s+$/, '').replace(/^\s+/, ''), sp: /\s$/.test(w) });
    }
    if (words.length) lines.push({ t: +lm[1] / 1000, e: (+lm[1] + +lm[2]) / 1000, txt: words.map(x => x.w + (x.sp ? ' ' : '')).join('').trim(), words });
  }
  return lines;
}
async function wordLyrics(title, artist, dur) {
  const q = 's=' + encodeURIComponent(title) + '&a=' + encodeURIComponent(artist) + (dur ? '&d=' + dur : '');
  const get = async (u) => { const c = new AbortController(); const tm = setTimeout(() => c.abort(), 9000); try { const r = await nfetch(u, { signal: c.signal, headers: { 'User-Agent': 'Beatify-Windows/1.0' } }); return r.ok ? await r.json() : null; } catch (e) { return null; } finally { clearTimeout(tm); } };
  const [a, b] = await Promise.all([get('https://lyrics-api.boidu.dev/getLyrics?' + q), get('https://lyrics-api.boidu.dev/qq/getLyrics?' + q)]);
  let best = null;
  try { if (a && a.ttml) { const l = parseTtmlWords(unent(a.ttml.includes('<tt') ? a.ttml : '')); if (l.length >= 3) best = l; } } catch (e) {}
  if (!best) {
    try {
      const x = b && (b.lyrics || '');
      const mm = /LyricContent="([\s\S]*?)"\/>/.exec(x) || null;
      const content = mm ? unent(mm[1]) : x;
      const l = parseQrc(content);
      if (l.length >= 3) best = l;
    } catch (e) {}
  }
  if (!best) return null;
  if (dur) { const last = best[best.length - 1].e || best[best.length - 1].t; if (last > dur + 20) return null; }
  return { kind: 'words', lines: best };
}

async function kugouLyrics(title, artist, dur) {
  try {
    const q = encodeURIComponent(title + ' ' + artist);
    const s = await (await nfetch('https://mobileservice.kugou.com/api/v3/search/song?format=json&page=1&pagesize=5&showtype=1&keyword=' + q)).json();
    const infos = (s && s.data && s.data.info) || [];
    const song = infos.find(i => !dur || Math.abs((i.duration || 0) - dur) <= 8);
    if (!song) return null;
    const l = await (await nfetch('https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=' + encodeURIComponent(title) + '&duration=' + (dur * 1000) + '&hash=' + song.hash)).json();
    const c = l && l.candidates && l.candidates[0];
    if (!c) return null;
    const d = await (await nfetch('https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8&id=' + c.id + '&accesskey=' + c.accesskey)).json();
    if (!d || !d.content) return null;
    const text = Buffer.from(d.content, 'base64').toString('utf8').replace(/^\uFEFF/, '');
    return /\[\d+:\d+/.test(text) ? { kind: 'lrc', text } : null;
  } catch (e) { return null; }
}

app.whenReady().then(() => {
  yt.init({ userData: app.getPath('userData'), execPath: process.execPath, log: writeLog });
  yt.warmup(); // pre-create the YouTube session in the background so the first search/play skips it
  const coversDir = path.join(app.getPath('userData'), 'covers');
  fs.mkdirSync(coversDir, { recursive: true });

  ipcMain.handle('pick-folder', async () => {
    const r = await dialog.showOpenDialog(win, { properties: ['openDirectory', 'multiSelections'] });
    if (r.canceled || !r.filePaths.length) return { canceled: true };
    const files = [];
    for (const dir of r.filePaths) scanDir(dir, files);
    const tracks = [];
    for (const f of files) {
      try { tracks.push(await parseTrack(f, coversDir)); } catch (e) { /* skip unreadable */ }
    }
    return { canceled: false, folders: r.filePaths, tracks };
  });

  ipcMain.handle('rescan', async (event, folders) => {
    const files = [];
    for (const dir of folders || []) scanDir(dir, files);
    const tracks = [];
    for (const f of files) {
      try { tracks.push(await parseTrack(f, coversDir)); } catch (e) {}
    }
    return { tracks };
  });

  ipcMain.handle('load-library', async () => {
    try { return JSON.parse(fs.readFileSync(userDataFile('library.json'), 'utf8')); } catch (e) { return null; }
  });

  ipcMain.handle('save-library', async (event, lib) => {
    try { fs.writeFileSync(userDataFile('library.json'), JSON.stringify(lib)); return true; } catch (e) { return false; }
  });

  ipcMain.handle('read-file-bytes', async (event, trackPath) => {
    try {
      const st = fs.statSync(trackPath);
      if (st.size > 64 * 1024 * 1024) return null;
      return fs.readFileSync(trackPath);
    } catch (e) { return null; }
  });

  ipcMain.handle('find-lyrics', async (event, trackPath) => {
    const dir = path.dirname(trackPath);
    const base = path.basename(trackPath, path.extname(trackPath));
    for (const ext of ['.lrc', '.txt']) {
      const p = path.join(dir, base + ext);
      try {
        const txt = fs.readFileSync(p, 'utf8');
        return { kind: ext === '.lrc' ? 'lrc' : 'txt', text: txt };
      } catch (e) {}
    }
    return null;
  });

  ipcMain.handle('open-external', async (event, url) => {
    if (typeof url === 'string' && url.startsWith('https://')) { shell.openExternal(url); return true; }
    return false;
  });

  ipcMain.handle('yt-search', async (event, q) => {
    try { return { ok: true, tracks: await yt.search(String(q || '').slice(0, 200)) }; }
    catch (e) { return { ok: false, error: String(e && e.message || e) }; }
  });
  ipcMain.handle('yt-home', async (event, seeds) => {
    try { return { ok: true, sections: await yt.home(Array.isArray(seeds) ? seeds : []) }; }
    catch (e) { return { ok: false, error: String(e && e.message || e) }; }
  });
  ipcMain.handle('log-line', async (event, msg) => { writeLog('renderer: ' + String(msg).slice(0, 400)); return true; });
  ipcMain.handle('yt-alt', async (event, title, artist, duration, exclude) => {
    try { return { ok: true, id: await yt.alt(String(title||''), String(artist||''), Number(duration)||0, String(exclude||'')) }; }
    catch (e) { return { ok: false, error: String(e && e.message || e) }; }
  });
  ipcMain.handle('online-lyrics', async (event, t) => {
    try { return await fetchLyrics(t || {}); } catch (e) { writeLog('lyrics error: ' + (e && e.message)); return null; }
  });
  ipcMain.handle('yt-url', async (event, id, attempt) => {
    try {
      await yt.resolve(String(id), Number(attempt) || 0);
      const port = await yt.startServer();
      return { ok: true, url: 'http://127.0.0.1:' + port + '/s/' + encodeURIComponent(id) };
    } catch (e) { return { ok: false, error: String(e && e.message || e) }; }
  });
  ipcMain.handle('open-log', async () => { shell.showItemInFolder(userDataFile('beatify-log.txt')); return true; });

  ipcMain.handle('app-version', async () => app.getVersion());

  ipcMain.handle('toggle-fullscreen', async () => {
    win.setFullScreen(!win.isFullScreen());
    return win.isFullScreen();
  });

  createWindow();
  app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});

app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });
