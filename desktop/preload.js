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
  appVersion: () => ipcRenderer.invoke('app-version')
});
