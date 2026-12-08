const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('beatify', {
  isElectron: true,
  pickFolder: () => ipcRenderer.invoke('pick-folder'),
  rescan: (folders) => ipcRenderer.invoke('rescan', folders),
  loadLibrary: () => ipcRenderer.invoke('load-library'),
  saveLibrary: (lib) => ipcRenderer.invoke('save-library', lib),
  findLyrics: (p) => ipcRenderer.invoke('find-lyrics', p),
  toggleFullscreen: () => ipcRenderer.invoke('toggle-fullscreen'),
  openExternal: (url) => ipcRenderer.invoke('open-external', url),
  ytSearch: (q) => ipcRenderer.invoke('yt-search', q),
  ytUrl: (id, attempt) => ipcRenderer.invoke('yt-url', id, attempt),
  ytAlt: (t, a, d, x) => ipcRenderer.invoke('yt-alt', t, a, d, x),
  onlineLyrics: (t) => ipcRenderer.invoke('online-lyrics', t),
  logLine: (m) => ipcRenderer.invoke('log-line', m),
  ytHome: (seeds) => ipcRenderer.invoke('yt-home', seeds),
  openLog: () => ipcRenderer.invoke('open-log'),
  appVersion: () => ipcRenderer.invoke('app-version'),
  readFileBytes: (p) => ipcRenderer.invoke('read-file-bytes', p)
});
