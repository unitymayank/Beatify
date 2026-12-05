const { app, BrowserWindow, ipcMain, dialog, shell } = require('electron');
const path = require('path');
const fs = require('fs');
const crypto = require('crypto');
const yt = require('./yt');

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

app.whenReady().then(() => {
  yt.init({ userData: app.getPath('userData'), execPath: process.execPath, log: writeLog });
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
