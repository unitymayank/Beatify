/* BEATIFY desktop player */
'use strict';

/* ---------------- bridge (Electron or browser demo) ---------------- */
const B = window.beatify || (() => {
  // Demo bridge for browser preview: fictional catalogue, no audio files.
  const demoAlbums = [
    ['Glass Telemetry','Klara Vance',10],['Night Telemetry','Soren Kael',9],
    ['Gridline 04','Mono Pulse',8],['Soft Voltage','Mira and The Static',11],
    ['Sub-Zero Echoes','Taro Nishimura',7],['Late Night Telemetry','Various',12]
  ];
  const tracks = [];
  demoAlbums.forEach(([al,ar,n],ai)=>{
    for(let i=1;i<=n;i++){
      tracks.push({id:'demo-'+ai+'-'+i, path:'', title:['Static Horizon','Concrete Echo','Prism Drift','Warm Bias','Alpine Drift','Berlin Midnight','Signal Fade','Redline','Slow Scan','Night Bus','Pixel Rain','Monochrome'][((ai*3+i)%12)]+(i>1?' '+('0'+i).slice(-2):'').replace(' 01',''),
        artist:ar, album:al, genre:['Electronic','Ambient','Synth'][ai%3], duration:180+((ai*37+i*53)%160), coverPath:null, trackNo:i, addedAt:Date.now()-ai*86400000});
    }
  });
  return {
    isElectron:false,
    pickFolder:async()=>({canceled:true}),
    rescan:async()=>({tracks:[]}),
    loadLibrary:async()=>({folders:[],tracks}),
    saveLibrary:async()=>true,
    findLyrics:async()=>null,
    toggleFullscreen:async()=>false,
    openExternal:async(u)=>{window.open(u,'_blank');return true;},
    appVersion:async()=>'1.0.22',
    ytSearch:async()=>({ok:false}),
    ytUrl:async()=>({ok:false,error:'not available'}),
    ytHome:async()=>({ok:false}),
    onlineLyrics:async()=>null,
    ytAlt:async()=>({ok:false}),
    logLine:()=>{}
  };
})();

/* ---------------- state ---------------- */
const S = {
  route:'home', libTab:'all', searchTab:'all', searchQuery:'',
  tracks:[], folders:[],
  queue:[], qIndex:-1,
  playing:false, shuffle:false, repeat:'off',
  volume:0.8, liked:new Set(), recent:[], lastTrackId:null,
  playlists:[], theme:'dark', gridOn:true, lyricFont:'auto', glassOn:false, dotsOn:true,
  eq:[0,0,0,0,0], eqPreset:'flat',
  crossfadeSec:0, automix:false, automixBars:8,
  sleepTimer:null, rightPanel:null, // 'queue' | 'lyrics'
  lyrics:null, lyricIdx:-1,
  scanning:false,
  updateInfo:null,
  appVersion:'1.0.22',
  homeSections:[], homeState:'idle', homeKey:'', homeError:'', online:{}, ytResults:[], ytQuery:'', ytState:'idle', ytError:''
};
function persist(){
  try{
    localStorage.setItem('beatify-state', JSON.stringify({
      liked:[...S.liked], online:Object.values(S.online).slice(-300), recent:S.recent.slice(0,30), volume:S.volume, theme:S.theme,
      gridOn:S.gridOn, dotsOn:S.dotsOn, eq:S.eq, eqPreset:S.eqPreset, playlists:S.playlists, lastTrackId:S.lastTrackId, lyricFont:S.lyricFont, glassOn:S.glassOn,
      crossfadeSec:S.crossfadeSec, automix:S.automix, automixBars:S.automixBars
    }));
  }catch(e){}
}
function restore(){
  try{
    const d = JSON.parse(localStorage.getItem('beatify-state')||'null');
    if(!d) return;
    S.liked = new Set(d.liked||[]); S.recent = d.recent||[]; S.volume = d.volume ?? 0.8;
    S.theme = d.theme||'dark'; S.gridOn = d.gridOn !== false; S.dotsOn = d.dotsOn !== false; S.eq = d.eq||[0,0,0,0,0];
    S.eqPreset = d.eqPreset||'flat'; (d.online||[]).forEach(t=>{ S.online[t.id]=t; }); S.playlists = d.playlists||[]; S.lastTrackId = d.lastTrackId||null; S.lyricFont = d.lyricFont||'auto'; S.glassOn = !!d.glassOn;
    S.crossfadeSec = d.crossfadeSec||0; S.automix = !!d.automix; S.automixBars = d.automixBars||8;
  }catch(e){}
}

/* ---------------- utils ---------------- */
const $ = (s,el)=> (el||document).querySelector(s);
const $$ = (s,el)=> [...(el||document).querySelectorAll(s)];
function esc(s){ return String(s??'').replace(/[&<>"']/g, c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }
function fmt(sec, signed){
  if(!isFinite(sec)||sec==null) sec = 0;
  const neg = sec<0; sec = Math.abs(sec);
  const m = Math.floor(sec/60), s = Math.floor(sec%60);
  return (signed? (neg?'-':'') : (neg?'-':'')) + String(m).padStart(2,'0')+':'+String(s).padStart(2,'0');
}
function fileUrl(p){
  if(!p) return null;
  return 'file:///' + p.replace(/\\/g,'/').replace(/^\//,'').split('/').map(encodeURIComponent).join('/');
}
function coverOf(t, size){
  if(t && t.thumb) return t.thumb;
  if(t && t.coverPath) return fileUrl(t.coverPath);
  return window.beatifyArt((t?t.album+'|'+t.artist:'beatify'), size||300);
}
/* album art fallback chain: rewritten thumb -> alternate size -> youtube hq/mq -> local cover -> generated art */
function artCandidates(t){
  const out = [];
  if(t && t.thumb){
    out.push(t.thumb);
    if(/=w\d+-h\d+/.test(t.thumb)) out.push(t.thumb.replace(/=w\d+-h\d+[^&]*$/,'=w240-h240-l90-rj'));
  }
  if(t && t.yt){
    out.push('https://i.ytimg.com/vi/'+t.yt+'/hqdefault.jpg');
    out.push('https://i.ytimg.com/vi/'+t.yt+'/mqdefault.jpg');
  }
  if(t && t.coverPath) out.push(fileUrl(t.coverPath));
  return out;
}
/* CSP blocks inline handlers, so art errors are caught in the capture phase */
document.addEventListener('error', (e)=>{ const img = e.target; if(img && img.tagName==='IMG' && img.dataset && img.dataset.cands) artFail(img); }, true);
/* YouTube serves a 120x90 grey placeholder for missing thumbnails - treat it as a failure too */
document.addEventListener('load', (e)=>{ const img = e.target; if(img && img.tagName==='IMG' && img.dataset && img.dataset.cands && img.naturalWidth===120 && img.naturalHeight===90) artFail(img); }, true);
window.artFail = function(img){
  try{
    const cands = JSON.parse(img.dataset.cands||'[]');
    const i = +(img.dataset.artIdx||0);
    if(img.dataset.retried!=='1'){ /* one retry of the same URL (transient 429/expiry) */
      img.dataset.retried='1';
      const s = cands[i];
      setTimeout(()=>{ img.src = s + (s.indexOf('?')>=0?'&':'?') + 'r=' + Date.now(); }, 500);
      return;
    }
    const n = i+1;
    if(n<cands.length){ img.dataset.artIdx=n; img.dataset.retried='0'; img.src=cands[n]; return; }
    img.onerror = null;
    img.src = window.beatifyArt(img.dataset.seed||'beatify', 300);
  }catch(e){ img.onerror = null; }
};
function byId(id){ return S.online[id] || S.tracks.find(t=>t.id===id); }
function current(){ return S.qIndex>=0 ? byId(S.queue[S.qIndex]) : null; }
function albumsOf(){
  const map = new Map();
  for(const t of S.tracks){
    const k = t.album+'|'+t.artist;
    if(!map.has(k)) map.set(k,{name:t.album,artist:t.artist,tracks:[],addedAt:0});
    const a = map.get(k); a.tracks.push(t); a.addedAt = Math.max(a.addedAt, t.addedAt||0);
  }
  for(const a of map.values()) a.tracks.sort((x,y)=>(x.trackNo||0)-(y.trackNo||0));
  return [...map.values()].sort((a,b)=>b.addedAt-a.addedAt);
}
function artistsOf(){
  const map = new Map();
  for(const t of S.tracks){
    if(!map.has(t.artist)) map.set(t.artist,{name:t.artist,tracks:[]});
    map.get(t.artist).tracks.push(t);
  }
  return [...map.values()].sort((a,b)=>a.name.localeCompare(b.name));
}
function toast(msg){
  const el = document.createElement('div');
  el.className = 'toast glass'; el.textContent = msg;
  $('#toast-stack').appendChild(el);
  setTimeout(()=>{ el.style.opacity='0'; el.style.transition='opacity 300ms'; setTimeout(()=>el.remove(),320); }, 2400);
}

/* ---------------- icons ---------------- */
const I = {
  home:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M3 11.5 12 4l9 7.5"/><path d="M5.5 10.5V20h13v-9.5"/></svg>',
  search:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.8-3.8"/></svg>',
  library:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 4v16M9 4v16M13 5l5 15"/></svg>',
  playlist:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 6h12M4 11h12M4 16h7"/><circle cx="18.5" cy="17.5" r="2.5"/><path d="M21 17.5V11"/></svg>',
  album:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="12" cy="12" r="8.5"/><circle cx="12" cy="12" r="2"/></svg>',
  artist:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="12" cy="8" r="4"/><path d="M4.5 20c1.5-3.5 4.2-5 7.5-5s6 1.5 7.5 5"/></svg>',
  heart:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M12 20.5C7 16.5 3.5 13.4 3.5 9.6 3.5 7 5.6 5 8.1 5c1.6 0 3 .8 3.9 2C12.9 5.8 14.3 5 15.9 5c2.5 0 4.6 2 4.6 4.6 0 3.8-3.5 6.9-8.5 10.9Z"/></svg>',
  heartFill:'<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 20.5C7 16.5 3.5 13.4 3.5 9.6 3.5 7 5.6 5 8.1 5c1.6 0 3 .8 3.9 2C12.9 5.8 14.3 5 15.9 5c2.5 0 4.6 2 4.6 4.6 0 3.8-3.5 6.9-8.5 10.9Z"/></svg>',
  download:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M12 4v11m0 0 4-4m-4 4-4-4"/><path d="M4.5 19.5h15"/></svg>',
  settings:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="12" cy="12" r="3"/><path d="M12 2.8v3M12 18.2v3M2.8 12h3M18.2 12h3M5.5 5.5l2.1 2.1M16.4 16.4l2.1 2.1M18.5 5.5l-2.1 2.1M7.6 16.4l-2.1 2.1"/></svg>',
  play:'<svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5.5v13l11-6.5Z"/></svg>',
  pause:'<svg viewBox="0 0 24 24" fill="currentColor"><rect x="7" y="5" width="3.4" height="14" rx="1"/><rect x="13.6" y="5" width="3.4" height="14" rx="1"/></svg>',
  prev:'<svg viewBox="0 0 24 24" fill="currentColor"><path d="M6 5.5h2.4v13H6Z"/><path d="M19 5.5v13L9.5 12Z"/></svg>',
  next:'<svg viewBox="0 0 24 24" fill="currentColor"><path d="M15.6 5.5H18v13h-2.4Z"/><path d="M5 5.5v13l9.5-6.5Z"/></svg>',
  shuffle:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M3 6h4l10 12h4m0 0-2.5-2.5M21 18l-2.5 2.5M3 18h4l2.7-3.2M13.5 9.5 17 6h4m0 0-2.5-2.5M21 6l-2.5 2.5"/></svg>',
  repeat:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 8.5A3.5 3.5 0 0 1 7.5 5H19m0 0-2.5-2.5M19 5l-2.5 2.5M20 15.5a3.5 3.5 0 0 1-3.5 3.5H5m0 0 2.5 2.5M5 19l2.5-2.5"/></svg>',
  queue:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 6h16M4 11h16M4 16h9"/></svg>',
  lyrics:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M5 5h14v10H9l-4 3.5Z"/><path d="M8.5 8.5h7M8.5 11.5h4"/></svg>',
  devices:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><rect x="3.5" y="5" width="13" height="10" rx="1.5"/><path d="M8 19h8M19.5 9v6"/></svg>',
  vol:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 9.5v5h3.5L12 18.5v-13L7.5 9.5Z"/><path d="M15.5 9a4.3 4.3 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11"/></svg>',
  expand:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M9 4H4v5M15 4h5v5M9 20H4v-5M15 20h5v-5"/></svg>',
  fullscreen:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><rect x="4" y="4" width="16" height="16" rx="2"/><path d="M8 12h8M12 8v8" opacity=".0"/><path d="M4 4l5 5M20 4l-5 5M4 20l5-5M20 20l-5-5" opacity="0"/></svg>',
  back:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M14.5 5.5 8 12l6.5 6.5"/></svg>',
  fwd:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9.5 5.5 16 12l-6.5 6.5"/></svg>',
  chevDown:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M5.5 9.5 12 16l6.5-6.5"/></svg>',
  moon:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M20 13.5A8 8 0 1 1 10.5 4 6.5 6.5 0 0 0 20 13.5Z"/></svg>',
  dots3:'<svg viewBox="0 0 24 24" fill="currentColor"><circle cx="5" cy="12" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="19" cy="12" r="1.8"/></svg>',
  x:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M6 6l12 12M18 6 6 18"/></svg>',
  plus:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M12 5v14M5 12h14"/></svg>',
  grid:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><rect x="4" y="4" width="7" height="7" rx="1.5"/><rect x="13" y="4" width="7" height="7" rx="1.5"/><rect x="4" y="13" width="7" height="7" rx="1.5"/><rect x="13" y="13" width="7" height="7" rx="1.5"/></svg>',
  list:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M8 6h12M8 12h12M8 18h12"/><circle cx="4.5" cy="6" r="1.2" fill="currentColor"/><circle cx="4.5" cy="12" r="1.2" fill="currentColor"/><circle cx="4.5" cy="18" r="1.2" fill="currentColor"/></svg>',
  folder:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M3.5 6.5a2 2 0 0 1 2-2h4l2 2.5h7a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2Z"/></svg>',
  speaker:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><rect x="6" y="3.5" width="12" height="17" rx="2"/><circle cx="12" cy="14.5" r="3.2"/><circle cx="12" cy="7.5" r="1"/></svg>',
  refresh:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M20 12a8 8 0 1 1-2.3-5.6M20 3.5V7h-3.5"/></svg>'
};

/* ---------------- shell ---------------- */
function renderSidebar(){
  const likedCount = S.liked.size;
  $('#sidebar').innerHTML = `
    <div class="brand"><span class="dotmark">${'<i></i>'.repeat(9)}</span><span>BEATIFY</span></div>
    <button class="nav-item ${S.route==='home'?'active':''}" data-nav="home">${I.home}<span>Home</span></button>
    <button class="nav-item ${S.route==='search'?'active':''}" data-nav="search">${I.search}<span>Search</span></button>
    <button class="nav-item ${S.route==='library'?'active':''}" data-nav="library">${I.library}<span>Library</span></button>
    <div class="side-section">Library</div>
    <button class="side-sub" data-lib="playlists">${I.playlist}<span>Playlists</span></button>
    <button class="side-sub" data-lib="albums">${I.album}<span>Albums</span></button>
    <button class="side-sub" data-lib="artists">${I.artist}<span>Artists</span></button>
    <button class="side-sub" data-lib="liked">${I.heart}<span>Liked Songs</span><span class="count">${likedCount||''}</span></button>
    <button class="side-sub" data-lib="downloads">${I.download}<span>Downloads</span></button>
    <div class="spacer"></div>
    <button class="nav-item ${S.route==='settings'?'active':''}" data-nav="settings">${I.settings}<span>Audio &amp; Settings</span></button>
    <div class="side-bottom">
      <div class="profile-chip">
        <div class="avatar">${esc((S.profileName||'Y').slice(0,1).toUpperCase())}</div>
        <div class="pinfo"><div class="pname">${esc(S.profileName||'You')}</div><div class="psub">Local Studio</div></div>
      </div>
      <button class="gear-btn ${S.route==='settings'?'active':''}" data-nav="settings" title="Settings">${I.settings}</button>
    </div>`;
  $$('#sidebar [data-nav]').forEach(b=>b.onclick=()=>go(b.dataset.nav));
  $$('#sidebar [data-lib]').forEach(b=>b.onclick=()=>{ S.libTab = b.dataset.lib; go('library'); });
}
function renderToolbar(){
  const titles = {home:'Home', search:'Search', library:'Library', nowplaying:'Now Playing', settings:'Audio Tools & Settings'};
  const oldSek = $('#global-search'); /* preserved across re-renders: focus, spring and typed text survive */
  $('#toolbar').innerHTML = `
    <div class="nav-arrows">
      <button class="arrow-btn" id="nav-back" ${S.route==='home'?'disabled':''}>${I.back}</button>
      <button class="arrow-btn" disabled>${I.fwd}</button>
    </div>
    <div id="page-title">${titles[S.route]||'Home'}</div>
    <div id="gs-slot"></div>
    <div style="flex:1"></div>
    <div class="device-chip" id="device-chip" title="Audio output"><i></i><span id="device-name">System Output</span></div>
    <button class="icon-btn" id="tb-theme" title="Toggle dark / light">${I.moon}</button>`;
  const slot = $('#gs-slot');
  if(oldSek) slot.replaceWith(oldSek);
  else { const el = sekBuild(); slot.replaceWith(el); sekBind(el); }
  $('#nav-back').onclick = ()=>go('home');
  $('#tb-theme').onclick = toggleTheme;
}
function go(route){
  S.route = route;
  if(route==='home') setTimeout(()=>loadHome(false),0);
  renderAll();
}
function toggleTheme(){
  S.theme = S.theme==='dark' ? 'light' : 'dark';
  applyTheme(); persist(); renderAll();
}
function applyTheme(){
  document.body.dataset.theme = S.theme;
  document.body.classList.toggle('no-grid', !S.gridOn);
  document.body.classList.toggle('no-dots', !S.dotsOn);
  document.body.dataset.lyricFont = S.lyricFont||'auto';
  document.body.dataset.glass = S.glassOn?'1':'0';
}
function renderAll(){
  applyTheme();
  renderSidebar();
  renderToolbar();
  renderMain();
  renderRightPanel();
  updatePlayerBar();
}

/* ---------------- main router ---------------- */
function renderMain(){
  const m = $('#main');
  const keep = m.scrollTop; /* settings toggles re-render in place; do not throw the user back to the top */
  if(S.route==='home') m.innerHTML = viewHome();
  else if(S.route==='search') m.innerHTML = viewSearch();
  else if(S.route==='library') m.innerHTML = viewLibrary();
  else if(S.route==='nowplaying') m.innerHTML = viewNowPlaying();
  else if(S.route==='settings') m.innerHTML = viewSettings();
  bindMain();
  if(S.route===renderMain._last) m.scrollTop = keep;
  renderMain._last = S.route;
}

/* ---------------- home ---------------- */
function homeSeeds(){
  const cnt={};
  const add=(id,w)=>{ const t=byId(id); if(!t||!t.artist||t.artist==='Unknown Artist') return; const a=t.artist.split(',')[0].trim(); cnt[a]=(cnt[a]||0)+w; };
  S.recent.slice(0,20).forEach(id=>add(id,1));
  [...S.liked].forEach(id=>add(id,2));
  return Object.entries(cnt).sort((a,b)=>b[1]-a[1]).slice(0,3).map(x=>x[0]);
}
async function loadHome(force){
  if(!B.isElectron) return;
  const seeds=homeSeeds(), key=seeds.join('|');
  if(!force && key===S.homeKey && S.homeSections.length) return;
  S.homeKey=key; S.homeState='loading';
  if(S.route==='home') renderMain();
  const r=await B.ytHome(seeds);
  if(r&&r.ok&&r.sections.length){
    S.homeSections=r.sections; S.homeState='done';
    r.sections.forEach(sec=>sec.tracks.forEach(t=>{ S.online[t.id]=t; }));
  } else { S.homeState = S.homeSections.length?'done':'error'; S.homeKey=''; S.homeError=(r&&r.error)||'no sections'; B.logLine('home load failed: '+S.homeError); }
  if(S.route==='home') renderMain();
}
function onlineHome(){
  if(!B.isElectron) return '';
  if(S.homeState==='loading' && !S.homeSections.length) return `<div class="section-head"><h2>Suggested for you</h2><span class="microlabel">LOADING FROM YOUTUBE...</span></div>`;
  if(S.homeState==='error' && !S.homeSections.length) return `<div class="section-head"><h2>Suggested for you</h2><button class="more" id="home-retry">Retry</button></div><div class="empty-state" style="padding:20px">Could not load suggestions.<br><span style="font-family:var(--font-mono);font-size:10.5px;color:var(--text3)">${esc(S.homeError||'Check your internet connection.')}</span></div>`;
  return S.homeSections.map((sec,i)=>`
  <div class="section-head"><h2>${esc(sec.title)}</h2><button class="more" data-homeplay="${i}">Play All</button></div>
  <div class="shelf" style="margin-bottom:10px">
    ${sec.tracks.slice(0,8).map(t=>`
    <div class="album-card" data-play="${t.id}" data-ctx="${i}">
      <div class="artwrap">${artTag(t,'')}<button class="play-fab">${I.play}</button></div>
      <div class="aname">${esc(t.title)}</div>
      <div class="aartist">${esc(t.artist)}</div>
    </div>`).join('')}
  </div>`).join('');
}
function viewHome(){
  if(!S.tracks.length) return emptyHome();
  const last = byId(S.lastTrackId) || S.tracks[0];
  const albums = albumsOf();
  const quick = [...S.tracks].sort(()=>0.5-Math.random()).slice(0,4);
  const hour = new Date().getHours();
  const greet = hour<12?'GOOD MORNING':hour<18?'GOOD AFTERNOON':'GOOD EVENING';
  return `
  <div style="margin:14px 2px 22px"><span class="micro-red">${greet}</span></div>
  <div class="home-top">
    <div class="glass card-pad cont-card">
      ${artTag(last,'art')}
      <div style="min-width:0">
        <div class="microlabel" style="color:var(--red)"><span style="display:inline-block;width:5px;height:5px;border-radius:50%;background:var(--red);margin-right:6px"></span>CONTINUE LISTENING</div>
        <div class="cont-title">${esc(last.title)}</div>
        <div class="cont-sub">${esc(last.artist)} · ${esc(last.album)}</div>
        <div style="display:flex;gap:10px;margin-top:14px">
          <button class="pill-btn solid red-dot" id="home-resume">${current()&&S.playing?'Playing':'Play'}</button>
          <button class="pill-btn" id="home-open-np">Open Now Playing</button>
        </div>
      </div>
    </div>
    <div class="glass card-pad daily-card" id="daily-card">
      <div class="daily-head">
        <div><div class="microlabel">CURATED // ${S.tracks.length} TRACKS</div>
        <div class="daily-title">Daily Mix 01</div>
        <div class="daily-sub">From your library · ${fmt(S.tracks.reduce((a,t)=>a+(t.duration||0),0)/60*60/60,'').slice(0,5)} hrs</div></div>
        ${artTag(S.tracks[0],'art',56)}
      </div>
      <div class="eq-dots">${[60,230,910,'3.6K','14K'].map((f,bi)=>{
        const lvl = 2+Math.abs(S.eq[bi]||0);
        return `<div class="eq-col">${Array.from({length:6},(_,i)=>`<i class="${i<lvl?(bi===2?'red':'on'):''}"></i>`).join('')}<span>${f}</span></div>`;
      }).join('')}</div>
    </div>
  </div>
  <div class="section-head"><h2>Quick Picks</h2><button class="more" id="qp-playall">Play All</button></div>
  <div class="quick-grid">
    ${quick.map(t=>`
      <div class="qrow" data-play="${t.id}">
        ${artTag(t,'art',44)}
        <div class="qinfo"><div class="qt">${esc(t.title)}</div><div class="qa">${esc(t.artist)} · ${esc(t.album)}</div></div>
        <span class="qtime">${fmt(t.duration)}</span>
      </div>`).join('')}
  </div>
  <div class="section-head"><h2>New Releases &amp; Made For You</h2><button class="more" id="nr-viewall">View All</button></div>
  <div class="shelf">
    ${albums.slice(0,8).map(a=>albumCard(a)).join('')}
  </div>
  ${onlineHome()}`;
}
function emptyHome(){
  const hour = new Date().getHours();
  const greet = hour<12?'GOOD MORNING':hour<18?'GOOD AFTERNOON':'GOOD EVENING';
  return `
  <div style="margin:14px 2px 22px;display:flex;align-items:center;justify-content:space-between"><span class="micro-red">${greet}</span>
    <button class="pill-btn" id="empty-import">${I.folder} Import Local Folder</button></div>
  ${onlineHome()}`;
}
function artTag(t, cls, size){
  const cands = artCandidates(t);
  const seed = (t?t.album+'|'+t.artist:'beatify');
  const src = cands.length ? cands[0] : window.beatifyArt(seed, 300);
  return `<img class="${cls}" src="${src}" data-cands="${esc(JSON.stringify(cands))}" data-art-idx="0" data-retried="0" data-seed="${esc(seed)}" ${size?`style="width:${size}px;height:${size}px"`:''} alt="">`;
}
function albumCard(a){
  const rep = a.tracks[0];
  return `
  <div class="album-card" data-album="${esc(a.name)}|${esc(a.artist)}">
    <div class="artwrap">${artTag(rep,'')}<button class="play-fab" data-playalbum="${esc(a.name)}|${esc(a.artist)}">${I.play}</button></div>
    <div class="aname">${esc(a.name)}</div>
    <div class="aartist">${esc(a.artist)} · ${a.tracks.length} tracks</div>
  </div>`;
}

/* ---------------- search ---------------- */
function viewSearch(){
  const q = S.searchQuery.trim().toLowerCase();
  const t0 = performance.now();
  let res = S.tracks.filter(t=>!q || (t.title+' '+t.artist+' '+t.album).toLowerCase().includes(q));
  const ms = ((performance.now()-t0)/1000).toFixed(2);
  const artists = artistsOf().filter(a=>!q||a.name.toLowerCase().includes(q));
  const albums = albumsOf().filter(a=>!q||(a.name+' '+a.artist).toLowerCase().includes(q));
  const topArtist = artists[0];
  const genres = [...new Set(S.tracks.map(t=>t.genre).filter(Boolean))];
  let body = '';
  const yres = onlineBlock(q);
  if(S.searchTab==='all'||S.searchTab==='artists'){
    if(topArtist) body += `
    <div class="search-cols" style="margin-bottom:8px">
      <div>
        <div class="microlabel" style="margin-bottom:10px">TOP MATCH</div>
        <div class="glass topmatch">
          <div class="tart">${esc(topArtist.name.slice(0,1))}</div>
          <div class="tname">${esc(topArtist.name)}</div>
          <div class="tsub">${topArtist.tracks.length} tracks in your library</div>
          <div style="display:flex;gap:10px;margin-top:8px"><button class="pill-btn solid" data-playartist="${esc(topArtist.name)}">▶ Play Artist</button></div>
        </div>
      </div>
      <div>
        <div style="display:flex;justify-content:space-between;margin-bottom:10px"><span class="microlabel" style="color:var(--text)">SONGS</span><button class="more microlabel" data-seetab="songs" style="cursor:pointer">SEE ALL ${res.length}</button></div>
        ${res.slice(0,4).map(t=>songRow(t)).join('')||'<div class="empty-state" style="padding:30px">No matches</div>'}
      </div>
    </div>`;
    else if(!q) body += '';
    else if(!yres) body += `<div class="empty-state"><div class="edots">${'<i></i>'.repeat(15)}</div><p>No results for "${esc(S.searchQuery)}"</p></div>`;
  }
  if(S.searchTab==='songs') body += (res.map(t=>songRow(t)).join('') || (yres?'':emptyNote())) + yres;
  if(S.searchTab==='artists') body += artists.map(a=>`
    <div class="artist-row" data-playartist="${esc(a.name)}">
      <div class="aavatar">${esc(a.name.slice(0,1))}</div>
      <div><div class="aname">${esc(a.name)}</div><div class="asub">${a.tracks.length} tracks</div></div>
    </div>`).join('') || emptyNote();
  if(S.searchTab==='albums') body += `<div class="shelf">${albums.map(a=>albumCard(a)).join('')}</div>` || emptyNote();
  if(S.searchTab==='playlists') body += playlistList();
  if(S.searchTab==='all') body += yres;
  if(S.searchTab==='all' && genres.length){
    body += `<div class="section-head"><h2>Browse Genres &amp; Moods</h2><span class="microlabel">FROM YOUR LIBRARY</span></div>
    <div class="genre-grid">${genres.slice(0,8).map((g,i)=>`
      <div class="glass genre-tile" data-genre="${esc(g)}"><div class="gnum">${String(i+1).padStart(2,'0')}</div><div class="gname">${esc(g)}</div></div>`).join('')}</div>`;
  }
  return `
  <div style="display:flex;align-items:center;gap:16px;margin:10px 0 18px">
    <div class="seg" id="search-seg">${['all','songs','artists','albums','playlists'].map(t=>`<button class="${S.searchTab===t?'active':''}" data-stab="${t}">${t.toUpperCase()}</button>`).join('')}</div>
    <div style="flex:1"></div>
    <div class="search-meta" style="margin:0">${res.length} MATCHES // ${ms}S</div>
  </div>
  ${body || `<div class="empty-state" style="padding-top:90px"><div class="edots">${'<i></i>'.repeat(15)}</div><p>Type in the search bar above to scan your library.</p></div>`}`;
}
function onlineBlock(q){
  if(!B.isElectron || !q) return '';
  const head = (r)=>`<div class="section-head" style="margin-top:22px"><h2>From YouTube</h2><span class="microlabel">${r}</span></div>`;
  if(S.ytState==='loading') return head('SEARCHING...');
  if(S.ytState==='error') return head('OFFLINE OR BLOCKED')+'<div class="empty-state" style="padding:24px">Could not reach YouTube.<br><span style="font-family:var(--font-mono);font-size:10.5px;color:var(--text3)">'+esc(S.ytError||'Check your internet connection.')+'</span></div>';
  if(!S.ytResults.length) return S.ytState==='done'?head('NO RESULTS'):'';
  return head(S.ytResults.length+' SONGS // ONLINE')+S.ytResults.map(t=>songRow(t)).join('');
}
let ytTimer=null;
function scheduleYtSearch(){
  clearTimeout(ytTimer);
  const q=S.searchQuery.trim();
  if(!B.isElectron || q.length<2){ S.ytResults=[]; S.ytState='idle'; S.ytQuery=''; if(S.route==='search') renderMain(); return; }
  if(q===S.ytQuery) return;
  ytTimer=setTimeout(async()=>{
    S.ytState='loading'; if(S.route==='search') renderMain();
    const r=await B.ytSearch(q);
    if(q!==S.searchQuery.trim()) return;
    S.ytQuery=q;
    if(r&&r.ok){ S.ytResults=r.tracks; r.tracks.forEach(t=>{ S.online[t.id]=t; }); S.ytState='done'; }
    else { S.ytResults=[]; S.ytState='error'; S.ytError=(r&&r.error)||'unknown error'; B.logLine('yt search failed: '+S.ytError); }
    if(S.route==='search') renderMain();
  },450);
}
function emptyNote(){ return '<div class="empty-state" style="padding:36px">Nothing here yet</div>'; }
function songRow(t){
  const cur = current();
  return `
  <div class="song-row ${cur&&cur.id===t.id?'playing':''}" data-play="${t.id}">
    ${artTag(t,'art',40)}
    <div class="sinfo"><div class="st">${esc(t.title)}</div><div class="sa">${esc(t.artist)} · ${esc(t.album)}</div></div>
    <button class="icon-btn ${S.liked.has(t.id)?'on':''}" data-like="${t.id}" title="Like">${S.liked.has(t.id)?I.heartFill:I.heart}</button>
    <span class="stime">${fmt(t.duration)}</span>
  </div>`;
}

/* ---------------- library ---------------- */
function viewLibrary(){
  const tab = S.libTab;
  const albums = albumsOf();
  const artists = artistsOf();
  const likedTracks = S.tracks.concat(Object.values(S.online)).filter(t=>S.liked.has(t.id));
  let body = '';
  if(tab==='all'||tab==='liked'){
    body += `
    <div class="glass liked-banner">
      <div class="heart-box">${I.heartFill}</div>
      <div style="flex:1"><div class="microlabel">COLLECTION // ${likedTracks.length} TRACKS</div>
      <h3>Liked Songs</h3><div class="lb-sub">Stored locally · ${fmt(likedTracks.reduce((a,t)=>a+(t.duration||0),0))} total</div></div>
      <button class="pill-btn solid" id="play-liked" ${likedTracks.length?'':'disabled style="opacity:.4"'}>▶ Play Liked</button>
    </div>`;
  }
  if(tab==='all'||tab==='albums'){
    body += `<div class="section-head"><h2>Saved Albums &amp; Playlists</h2></div>
    <div class="shelf">${albums.map(a=>albumCard(a)).join('') || emptyNote()}</div>`;
  }
  if(tab==='artists'){
    body += artists.map(a=>`
    <div class="artist-row" data-playartist="${esc(a.name)}">
      <div class="aavatar">${esc(a.name.slice(0,1))}</div>
      <div style="flex:1"><div class="aname">${esc(a.name)}</div><div class="asub">${a.tracks.length} tracks · ${[...new Set(a.tracks.map(t=>t.album))].length} albums</div></div>
      <button class="pill-btn">Play</button>
    </div>`).join('') || emptyNote();
  }
  if(tab==='playlists'){ body += playlistList(); }
  if(tab==='downloads'){
    body += `<div class="empty-state" style="padding-top:80px"><div class="edots">${'<i></i>'.repeat(15)}</div>
      <p>Downloads are not part of this build. Beatify plays the music files already on this computer.</p></div>`;
  }
  if(tab==='liked'){ body += likedTracks.map(t=>songRow(t)).join('') || '<div class="empty-state" style="padding:30px">Tap the heart on any track to build this list.</div>'; }
  return `
  <div class="lib-toolbar" style="margin-top:10px">
    <div class="seg" id="lib-seg">${['all','playlists','albums','artists','liked','downloads'].map(t=>`<button class="${tab===t?'active':''}" data-libtab="${t}">${t==='liked'?'LIKED SONGS':t.toUpperCase()}</button>`).join('')}</div>
    <div class="spacer"></div>
    <button class="sort-chip" id="lib-import">${I.plus} Add Folder</button>
    <button class="pill-btn" id="lib-newpl">${I.plus} New Playlist</button>
  </div>
  ${body}`;
}
function playlistList(){
  if(!S.playlists.length) return `<div class="empty-state" style="padding:44px"><div class="edots">${'<i></i>'.repeat(15)}</div><p>No playlists yet. Queue up tracks and use “Save as Playlist” in the queue panel, or make one here.</p></div>`;
  return S.playlists.map((p,i)=>`
    <div class="artist-row" data-playlist="${i}">
      <div class="aavatar">${I.playlist}</div>
      <div style="flex:1"><div class="aname">${esc(p.name)}</div><div class="asub">Playlist · ${p.tracks.length} tracks</div></div>
      <button class="pill-btn">Play</button>
      <button class="icon-btn" data-delpl="${i}" title="Delete">${I.x}</button>
    </div>`).join('');
}

/* ---------------- now playing ---------------- */
const DOTS = 48;
function viewNowPlaying(){
  const t = current() || byId(S.lastTrackId);
  if(!t) return emptyNote();
  const upNext = S.queue[S.qIndex+1] ? byId(S.queue[S.qIndex+1]) : null;
  return `
  <div class="np-wrap">
    <div class="np-head">
      <button class="icon-btn" id="np-close" title="Back">${I.chevDown}</button>
      <div class="np-title-block"><span class="microlabel">NOW PLAYING // ALBUM</span><span style="font-weight:600;font-size:13px">${esc(t.album)}</span></div>
      <div class="spacer"></div>
      <div class="device-chip"><i></i>System Output</div>
      <button class="icon-btn" id="np-fs" title="Full screen lyrics (F)">${I.expand}</button>
    </div>
    <div class="np-body">
      <div class="np-art-wrap">
        ${artTag(t,'')}
        <div class="np-chip"><i></i>LOCAL FILE</div>
        <div class="np-meter"><span class="bpm">${esc(t.genre||'AUDIO').toUpperCase()}</span>
          <div class="bars">${Array.from({length:24},(_,i)=>`<i class="${i<10?'red':''}" style="height:${4+((i*7)%12)}px"></i>`).join('')}</div>
          <span class="trk">TRACK ${String((t.trackNo||1)).padStart(2,'0')} / ${String(S.tracks.filter(x=>x.album===t.album&&x.artist===t.artist).length||1).padStart(2,'0')}</span>
        </div>
      </div>
      <div class="np-info">
        <div style="display:flex;align-items:flex-start;gap:16px">
          <div style="min-width:0;flex:1">
            <div class="np-song">${esc(t.title).toUpperCase()}</div>
            <div class="np-artist">${esc(t.artist)} · ${esc(t.album)}</div>
          </div>
          <button class="icon-btn ${S.liked.has(t.id)?'on':''}" data-like="${t.id}" style="width:40px;height:40px">${S.liked.has(t.id)?I.heartFill:I.heart}</button>
        </div>
        <div class="np-scrub">${dotScrub('np')}</div>
        <div class="scrub-times"><span id="np-elapsed">00:00</span><span class="remain" id="np-remain">-${fmt(t.duration)}</span></div>
        <div class="np-controls">
          <button class="ctl-btn ${S.shuffle?'on':''}" data-ctl="shuffle" title="Shuffle">${I.shuffle}</button>
          <button class="ctl-btn" data-ctl="prev" title="Previous">${I.prev}</button>
          <button class="play-btn" data-ctl="play" title="Play / Pause">${S.playing?I.pause:I.play}</button>
          <button class="ctl-btn" data-ctl="next" title="Next">${I.next}</button>
          <button class="ctl-btn ${S.repeat!=='off'?'on':''}" data-ctl="repeat" title="Repeat">${I.repeat}</button>
          <div class="np-actions">
            <button class="pill-btn" id="np-lyrics-btn">Lyrics</button>
            <button class="pill-btn" id="np-queue-btn">Queue</button>
            <button class="pill-btn" id="np-eq-btn">EQ</button>
          </div>
        </div>
        <div class="glass np-lyrics" id="np-lyrics-panel">
          <div class="lr-head"><span class="microlabel">LYRICS${S.lyrics&&S.lyrics.synced?' // SYNCED':''}</span><span class="microlabel" id="lr-kicker">${S.lyrics?'':'NO LYRICS FILE FOUND'}</span></div>
          <div id="np-lr-lines" class="lrc-box"></div>
        </div>
      </div>
    </div>
    <div class="np-foot"><span>SPACE: PLAY/PAUSE · L: LYRICS · Q: QUEUE · F: FULL SCREEN</span><span>${upNext?('NEXT: '+esc(upNext.title)+' — '+esc(upNext.artist)).toUpperCase():''}</span></div>
  </div>`;
}
function dotScrub(id){
  return `<div class="dot-scrub" id="${id}-scrub">${Array.from({length:DOTS},()=>'<i></i>').join('')}</div>`;
}
function updateScrub(){
  const a = audio; if(!a) return;
  const dur = a.duration || (current()?current().duration:0) || 0;
  const pos = a.currentTime || 0;
  const frac = dur ? pos/dur : 0;
  ['np-scrub','pb-scrub-d'].forEach(sid=>{
    const el = document.getElementById(sid); if(!el) return;
    const dots = el.children;
    const head = Math.floor(frac*DOTS);
    for(let i=0;i<dots.length;i++){
      dots[i].className = i<head?'played':(i===head?'head':'');
    }
  });
  const e1 = $('#np-elapsed'); if(e1) e1.textContent = fmt(pos);
  const e2 = $('#np-remain'); if(e2) e2.textContent = '-'+fmt(Math.max(dur-pos,0));
  const p1 = $('#pb-elapsed'); if(p1) p1.textContent = fmt(pos);
  const p2 = $('#pb-total'); if(p2) p2.textContent = fmt(dur);
  updateLyricHighlight(pos);
}

/* ---------------- settings ---------------- */
const EQ_FREQS = ['60HZ','230HZ','910HZ','3.6KHZ','14KHZ'];
const EQ_PRESETS = {flat:[0,0,0,0,0], bass:[5,3,0,-1,0], vocal:[-2,0,2,4,1], treble:[-2,-1,0,3,5]};
function viewSettings(){
  const sizeMB = 0;
  return `
  <div class="set-grid" style="margin-top:14px">
    <div class="glass set-card">
      <div class="microlabel">AUDIO ENGINE // DSP</div>
      <h3 style="margin-top:6px">5-Band Dot Equalizer</h3>
      <div class="seg" style="margin:12px 0 6px" id="eq-presets">
        ${['flat','bass','vocal','treble','custom'].map(p=>`<button class="${S.eqPreset===p?'active':''}" data-preset="${p}">${p.toUpperCase()}</button>`).join('')}
      </div>
      <div class="eq-wrap">
        ${S.eq.map((g,bi)=>`
        <div class="eq-band">
          <div class="gain">${g>0?'+':''}${g}dB</div>
          <div class="eq-stack" data-band="${bi}" title="Click a dot to set gain">
            ${Array.from({length:13},(_,i)=>{
              const v = i-6; // -6..+6
              return `<i data-v="${v}" class="${Math.abs(g)>=Math.abs(v)&&v!==0&&Math.sign(g)===Math.sign(v)?'lvl':''} ${v===g?'cur':''} ${v===0?'zero':''}"></i>`;
            }).join('')}
          </div>
          <div class="freq">${EQ_FREQS[bi]}</div>
        </div>`).join('')}
      </div>
      <div style="display:flex;justify-content:space-between;margin-top:10px"><span class="microlabel">PREAMP 0.0 dB</span><button class="danger-link" id="eq-reset">Reset to Flat</button></div>
    </div>
    <div>
      <div class="glass set-card" style="margin-bottom:20px">
        <div style="display:flex;justify-content:space-between"><h3>Audio Output</h3><span class="microlabel" id="out-count"></span></div>
        <div id="out-list" style="margin-top:10px"><div class="out-row active"><div class="oname">System Default</div><div class="ostat micro-red">ACTIVE</div></div></div>
      </div>
      <div class="glass set-card">
        <div class="microlabel">SLEEP TIMER</div>
        <div class="sleep-val" id="sleep-val">${S.sleepTimer?fmt(Math.max(0,(S.sleepTimer.at-Date.now())/1000)):'OFF'}</div>
        <div class="seg" id="sleep-seg">${[0,15,30,60].map(m=>`<button data-sleep="${m}" class="${S.sleepTimer&&S.sleepTimer.min===m?'active':''}">${m===0?'OFF':m+'M'}</button>`).join('')}</div>
      </div>
    </div>
    <div class="glass set-card">
      <h3>Playback &amp; Appearance</h3>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Dark Theme</div><div class="sr-desc">OLED black canvas. Turn off for the light studio theme.</div></div><button class="toggle ${S.theme==='dark'?'on':''}" id="set-theme"></button></div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Subtle Dot-Matrix Grid</div><div class="sr-desc">Show 4px background grid across the workspace.</div></div><button class="toggle ${S.gridOn?'on':''}" id="set-grid"></button></div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Interactive Dot Field</div><div class="sr-desc">A shape of dots behind the app that reacts to your cursor and changes shape when you click.</div></div><button class="toggle ${S.dotsOn?'on':''}" id="set-dots"></button></div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Liquid Glass UI</div><div class="sr-desc">Panels turn into translucent liquid glass with deep blur, refraction highlights and an ambient glow.</div></div><button class="toggle ${S.glassOn?'on':''}" id="set-glass"></button></div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Volume</div><div class="sr-desc">Master output level. Drag across the bars; quick drags leave a wake.</div></div>${wakeSlider('set-vol',36)}</div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Crossfade</div><div class="sr-desc">Songs blend into each other at the boundary. Off keeps hard cuts. Also the fallback blend when Automix is unsure.</div></div>
        <div class="seg" id="set-cf" style="flex:none">${[0,2,4,6,8,10,12].map(s=>`<button class="${S.crossfadeSec===s?'active':''}" data-cf="${s}">${s===0?'OFF':s+'S'}</button>`).join('')}</div></div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Automix</div><div class="sr-desc">Smart auto-transitions: trims silence and times the blend to the song's beat. Falls back to a plain fade when the beat is unclear.</div></div><button class="toggle ${S.automix?'on':''}" id="set-automix"></button></div>
      <div class="set-row" id="am-bars-row" style="display:${S.automix?'flex':'none'}"><div class="sr-info"><div class="sr-name">Automix Blend</div><div class="sr-desc">Length of the smart transition, in bars at the outgoing song's tempo.</div></div>
        <div class="seg" id="set-am-bars" style="flex:none">${[4,8,16,32].map(b=>`<button class="${S.automixBars===b?'active':''}" data-ab="${b}">${b}</button>`).join('')}</div></div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Lyrics Font</div><div class="sr-desc">Font for the lyrics panel and full screen lyrics. Auto matches the Android app: pixel font on the current line.</div></div>
        <div class="seg" id="lr-font" style="flex:none">
          <button class="${S.lyricFont==='auto'?'active':''}" data-lf="auto">AUTO</button>
          <button class="${S.lyricFont==='dot'?'active':''}" data-lf="dot">PIXEL</button>
          <button class="${S.lyricFont==='display'?'active':''}" data-lf="display">REGULAR</button>
          <button class="${S.lyricFont==='mono'?'active':''}" data-lf="mono">MONO</button>
        </div></div>
    </div>
    <div class="glass set-card">
      <h3>Keyboard Shortcuts &amp; Storage</h3>
      <div class="set-row" style="margin-top:12px"><div class="sr-info"><div class="sr-name">Import Local Folder</div><div class="sr-desc">Add music files from a folder on this computer to the library.</div></div><button class="pill-btn" id="set-import">Choose Folder</button></div>
      <div class="key-grid" style="margin-top:10px">
        <div class="key-row"><span>Play / Pause</span><kbd>SPACE</kbd></div>
        <div class="key-row"><span>Global Search</span><kbd>CTRL+K</kbd></div>
        <div class="key-row"><span>Toggle Queue</span><kbd>Q</kbd></div>
        <div class="key-row"><span>Toggle Lyrics</span><kbd>L</kbd></div>
        <div class="key-row"><span>Full Screen Lyrics</span><kbd>F</kbd></div>
        <div class="key-row"><span>Next / Previous</span><kbd>CTRL+→/←</kbd></div>
      </div>
      <div class="set-row" style="margin-top:8px"><div class="sr-info"><div class="sr-name">Library</div><div class="sr-desc">${S.tracks.length} tracks from ${S.folders.length} folder${S.folders.length===1?'':'s'}</div></div><button class="danger-link" id="clear-lib">Clear Library</button></div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">About</div><div class="sr-desc">Beatify for Windows · v${esc(S.appVersion)} · Local files plus YouTube search · Made by Mayank Anuragi.</div></div><button class="danger-link" id="check-update" style="color:var(--text2)">Check for Updates</button></div>
      <div class="set-row"><div class="sr-info"><div class="sr-name">Streaming log</div><div class="sr-desc">If a YouTube song will not play, the reason is saved in a log file.</div></div><button class="danger-link" id="open-log" style="color:var(--text2)">Show Log</button></div>
      <div class="set-row" id="update-row" style="display:${S.updateInfo?'flex':'none'}"><div class="sr-info"><div class="sr-name" style="color:var(--red)">Update available${S.updateInfo?': v'+esc(S.updateInfo.version):''}</div><div class="sr-desc">Download the latest Beatify for Windows from GitHub.</div></div><button class="pill-btn solid" id="set-update-btn">Download</button></div>
    </div>
  </div>`;
}
function wakeSlider(id, n){
  const w = n*(3+4)-4;
  const v = Math.round(S.volume*100);
  const lit = Math.round(S.volume*(n-1));
  let bars='';
  for(let i=0;i<n;i++) bars+=`<span class="wks-bar" data-on="${v>0&&i<=lit?1:0}"></span>`;
  return `<div class="wks" id="${id}"><div class="wks-track" role="slider" tabindex="0" aria-label="Volume" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${v}" style="width:${w}px">${bars}</div><span class="wks-value">${v}</span></div>`;
}

/* ---------------- right panel ---------------- */
function renderRightPanel(){
  const rp = $('#rightpanel');
  if(!S.rightPanel){ rp.classList.add('hidden'); renderMiniP(); return; }
  rp.classList.remove('hidden');
  const t = current();
  const qRows = S.queue.map((id,i)=>{
    const tr = byId(id); if(!tr) return '';
    return `<div class="rp-row ${i===S.qIndex?'current':''}" data-qjump="${i}">
      <span class="idx">${String(i+1).padStart(2,'0')}</span>
      <div class="info"><div class="t">${esc(tr.title)}</div><div class="a">${esc(tr.artist)}</div></div>
      <span class="dur">${fmt(tr.duration)}</span>
    </div>`;
  }).join('');
  rp.innerHTML = `
    <div class="rp-tabs"><div class="seg" style="width:100%">
      <button class="${S.rightPanel==='queue'?'active':''}" data-rp="queue" style="flex:1">QUEUE</button>
      <button class="${S.rightPanel==='lyrics'?'active':''}" data-rp="lyrics" style="flex:1">LYRICS</button>
    </div></div>
    ${S.rightPanel==='queue' ? `
      <div class="microlabel" style="margin-bottom:8px">NOW PLAYING</div>
      ${t?`<div class="rp-now">${artTag(t,'art',38)}<div style="min-width:0"><div class="t">${esc(t.title)}</div><div class="a">${esc(t.artist)}</div></div></div>`:'<div class="rp-now">Nothing playing</div>'}
      <div style="display:flex;justify-content:space-between;align-items:center;margin:10px 2px 6px"><span class="microlabel">NEXT UP // ${Math.max(S.queue.length-S.qIndex-1,0)}</span><button class="microlabel" id="save-pl" style="cursor:pointer;color:var(--text2)">SAVE AS PLAYLIST</button></div>
      <div class="rp-list">${qRows}</div>
      <button class="danger-link" id="clear-q" style="margin-top:8px;align-self:flex-start">Clear Queue</button>
    ` : `
      <div class="rp-lyrics lrc-box" id="rp-lr-lines"></div>
    `}`;
  $$('#rightpanel [data-rp]').forEach(b=>b.onclick=()=>{ S.rightPanel=b.dataset.rp; renderRightPanel(); renderLyricsPanels(); });
  $$('#rightpanel [data-qjump]').forEach(b=>b.onclick=()=>playIndex(+b.dataset.qjump));
  const sp = $('#save-pl'); if(sp) sp.onclick = saveQueueAsPlaylist;
  const cq = $('#clear-q'); if(cq) cq.onclick = ()=>{ S.queue=[]; S.qIndex=-1; audio.pause(); renderRightPanel(); updatePlayerBar(); };
  renderMiniP();
  renderLyricsPanels();
}

/* ---------------- player engine ---------------- */
/* Two decks, so a crossfade can play the next track under the current one.
   `audio` stays a facade over whichever deck is in front, so the rest of the
   player (scrubber, lyrics, shortcuts) never needs to know a fade is running. */
const deckA = new Audio(); deckA.preload = 'auto';
const deckB = new Audio(); deckB.preload = 'auto';
let activeDeck = deckA;
const inactiveDeck = () => activeDeck === deckA ? deckB : deckA;
const audio = new Proxy(deckA, {
  get:(t,k)=>{ const v = activeDeck[k]; return typeof v === 'function' ? v.bind(activeDeck) : v; },
  set:(t,k,v)=>{ activeDeck[k] = v; return true; },
  has:(t,k)=>k in activeDeck
});
let actx = null, eqNodes = [], eqIn = null;
const wiredDecks = new Set();
function wireDeck(el){
  if(!actx || wiredDecks.has(el)) return;
  try { const src = actx.createMediaElementSource(el); src.connect(eqIn); wiredDecks.add(el); } catch(e){}
}
function ensureEq(){
  if(!actx){
    try{
      actx = new (window.AudioContext||window.webkitAudioContext)();
      eqIn = actx.createGain();
      const freqs = [60,230,910,3600,14000];
      eqNodes = freqs.map(f=>{ const bi = actx.createBiquadFilter(); bi.type='peaking'; bi.frequency.value=f; bi.Q.value=1.1; bi.gain.value=0; return bi; });
      let node = eqIn;
      for(const bi of eqNodes){ node.connect(bi); node = bi; }
      node.connect(actx.destination);
      applyEq();
    }catch(e){ actx = null; return; }
  }
  wireDeck(deckA); wireDeck(deckB);
}
function applyEq(){ if(eqNodes.length) eqNodes.forEach((n,i)=>{ n.gain.value = S.eq[i]||0; }); }
deckA.volume = S.volume; deckB.volume = S.volume;

/* ---------------- crossfade + automix engine ---------------- */
const xf = { state:'idle', prep:null, plan:null, raf:0 };
function nextInfo(){
  if(!S.queue.length) return null;
  let i;
  if(S.shuffle){ i = Math.floor(Math.random()*S.queue.length); }
  else { i = S.qIndex+1; if(i>=S.queue.length){ if(S.repeat==='all') i=0; else return null; } }
  const t = byId(S.queue[i]); return t ? { i, t } : null;
}
function fadePlan(){
  if(S.automix){
    if(xf.plan) return { trig: xf.plan.startRem, dur: xf.plan.dur };
    const d = S.crossfadeSec||6; return { trig: d, dur: d };
  }
  return { trig: S.crossfadeSec, dur: S.crossfadeSec };
}
async function prepDeck(ni){
  const el = inactiveDeck();
  try{
    if(ni.t.yt){
      const r = await B.ytUrl(ni.t.yt, 0);
      if(xf.prep!==ni || !r || !r.ok) return false;
      el.crossOrigin='anonymous'; el.src=r.url;
    } else {
      el.removeAttribute('crossorigin'); el.src = fileUrl(ni.t.path);
    }
    el.load();
    return true;
  }catch(e){ return false; }
}
function xfTick(){
  if(!B.isElectron || S.repeat==='one') return;
  if(!S.automix && !S.crossfadeSec) return;
  const el = activeDeck, d = el.duration;
  if(!isFinite(d) || d<=0 || el.paused) return;
  const rem = d - el.currentTime;
  if(xf.state==='idle'){
    if(rem > (S.crossfadeSec||6) + 14) return;
    const ni = nextInfo(); if(!ni || ni.t.id===current()?.id) return;
    xf.state='prepping'; xf.prep=ni; xf.plan=null;
    if(S.automix) analyzePair(current(), ni.t).then(p=>{ if(xf.prep===ni) xf.plan=p; }).catch(()=>{});
    prepDeck(ni).then(ok=>{ if(xf.state==='prepping' && xf.prep===ni) xf.state = ok ? 'armed' : 'idle'; });
    return;
  }
  if(xf.state!=='armed' || !xf.prep) return;
  const fp = fadePlan();
  if(rem <= fp.trig) beginTransition(fp.dur);
}
function beginTransition(dur){
  const ni = xf.prep; if(!ni){ xf.state='idle'; return; }
  const inEl = inactiveDeck(), outEl = activeDeck;
  dur = Math.max(0.8, Math.min(dur, Math.max(0.8, (outEl.duration||dur) - outEl.currentTime - 0.15)));
  xf.state='fading';
  if(xf.plan && xf.plan.inStart){ try{ inEl.currentTime = xf.plan.inStart; }catch(e){} }
  activeDeck = inEl;
  S.qIndex = ni.i; S.lastTrackId = ni.t.id;
  S.recent = [ni.t.id, ...S.recent.filter(x=>x!==ni.t.id)].slice(0,30);
  loadLyricsFor(ni.t); persist();
  if(S.route==='nowplaying') renderMain();
  renderRightPanel(); updatePlayerBar();
  S.playing = true; reflectPlayState();
  inEl.volume = 0;
  if(actx && actx.state==='suspended') actx.resume();
  inEl.play().catch(()=>{});
  const t0 = performance.now();
  const step = ()=>{
    const k = Math.min(1, (performance.now()-t0)/(dur*1000));
    outEl.volume = S.volume * Math.cos(k*Math.PI/2);   // equal-power fade
    inEl.volume = S.volume * Math.sin(k*Math.PI/2);
    if(k<1){ xf.raf = requestAnimationFrame(step); return; }
    outEl.pause();
    try{ outEl.removeAttribute('src'); outEl.load(); }catch(e){}
    outEl.volume = S.volume; inEl.volume = S.volume;
    xf.state='idle'; xf.prep=null; xf.plan=null;
  };
  step();
}
function cancelFade(){
  cancelAnimationFrame(xf.raf);
  const ina = inactiveDeck();
  try{ ina.pause(); ina.removeAttribute('src'); ina.load(); }catch(e){}
  ina.volume = S.volume; activeDeck.volume = S.volume;
  xf.state='idle'; xf.prep=null; xf.plan=null;
}
/* Automix analysis: decode each track once, find the last loud moment and a
   rough tempo from onset autocorrelation. Low confidence degrades to a plain
   fade, matching the Android transition policy tiers. */
const featCache = new Map();
async function decodeTrack(t){
  try{
    let ab = null;
    if(t.yt){
      const r = await B.ytUrl(t.yt, 0); if(!r || !r.ok) return null;
      const resp = await fetch(r.url); if(!resp.ok) return null;
      ab = await resp.arrayBuffer();
    } else {
      if(!B.readFileBytes) return null;
      const u8 = await B.readFileBytes(t.path); if(!u8 || !u8.length) return null;
      ab = u8.buffer.slice(u8.byteOffset, u8.byteOffset + u8.byteLength);
    }
    const AC = window.OfflineAudioContext || window.webkitOfflineAudioContext;
    if(!AC) return null;
    return await new AC(1, 1, 44100).decodeAudioData(ab);
  }catch(e){ return null; }
}
function computeFeat(buf){
  const sr = buf.sampleRate, ch = buf.getChannelData(0);
  const hop = 512, win = 1024;
  const n = Math.floor((ch.length - win)/hop);
  if(n < 400) return null;
  const e = new Float32Array(n);
  for(let i=0;i<n;i++){ let s=0; const o=i*hop; for(let j=0;j<win;j+=4){ const v=ch[o+j]; s+=v*v; } e[i]=s; }
  let peak = 0; for(let i=0;i<n;i++) if(e[i]>peak) peak=e[i];
  if(peak<=0) return null;
  const thr = peak*0.02;
  let head = 0; while(head<n && e[head]<thr) head++;
  let tail = n-1; while(tail>0 && e[tail]<thr) tail--;
  const fps = sr/hop;
  const on = new Float32Array(n);
  for(let i=1;i<n;i++){ const d2 = e[i]-e[i-1]; on[i] = d2>0 ? d2 : 0; }
  const minLag = Math.round(fps*60/220), maxLag = Math.min(n>>1, Math.round(fps*60/40));
  let bestLag = 0, best = 0, base = 0;
  for(let i=0;i<n;i++) base += on[i]*on[i];
  base /= n;
  for(let lag=minLag; lag<=maxLag; lag++){
    let s=0, c=0;
    for(let i=lag;i<n;i+=4){ s += on[i]*on[i-lag]; c++; }
    s /= c;
    if(s>best){ best=s; bestLag=lag; }
  }
  const conf = base>0 ? Math.max(0, Math.min(1, (best/base - 1)/3)) : 0;
  const bpm = bestLag ? 60*fps/bestLag : 0;
  return { bpm, conf, headSec: head/fps, tailSec: tail/fps, dur: buf.duration };
}
async function getFeat(t){
  if(!featCache.has(t.id)) featCache.set(t.id, decodeTrack(t).then(b=>b?computeFeat(b):null).catch(()=>null));
  return featCache.get(t.id);
}
async function analyzePair(outT, inT){
  const a = await getFeat(outT);
  if(!a) return null;
  const b = await getFeat(inT);
  const outPoint = Math.min(a.dur, a.tailSec + 0.4);
  const inStart = b ? Math.max(0, b.headSec - 0.15) : 0;
  const conf = Math.min(a.conf, b ? b.conf : 0);
  if(!a.bpm || conf < 0.35){
    const dur = Math.max(3, S.crossfadeSec||6);
    return { dur, startRem: a.dur - outPoint + dur, inStart, smart:false };
  }
  let dur = (S.automixBars||8) * 4 * 60 / a.bpm;
  dur = Math.max(2, Math.min(20, dur));
  return { dur, startRem: a.dur - outPoint + dur, inStart, smart:true, bpm: a.bpm };
}
[deckA, deckB].forEach(el=>{
  el.addEventListener('timeupdate', ()=>{ if(el!==activeDeck) return; updateScrub(); mpTick(); xfTick(); });
  el.addEventListener('ended', ()=>{
    if(el!==activeDeck || xf.state==='fading') return;
    if(S.repeat==='one'){ el.currentTime=0; el.play(); } else next(true);
  });
  el.addEventListener('play', ()=>{ if(el!==activeDeck) return; S.playing=true; reflectPlayState(); });
  el.addEventListener('pause', ()=>{ if(el!==activeDeck || xf.state==='fading') return; S.playing=false; reflectPlayState(); });
  el.addEventListener('error', ()=>{
    if(el!==activeDeck) return;
    const c=current(); if(!c) return;
    if(!c.yt){ toast('Could not play this file'); return; }
    const e=el.error; const detail='media error '+(e?e.code:'?')+(e&&e.message?' ('+e.message+')':'');
    const resume = el.currentTime>2 ? el.currentTime : 0;
    failOnline(c, detail, resume);
  });
});

function setQueue(ids, startAt){
  S.queue = ids.slice(); S.qIndex = startAt ?? 0;
  playIndex(S.qIndex);
}
function playIndex(i){
  const t = byId(S.queue[i]); if(!t) return;
  cancelFade();
  S.qIndex = i; S.lastTrackId = t.id;
  S.recent = [t.id, ...S.recent.filter(x=>x!==t.id)].slice(0,30);
  if(t.yt){ t.altTried=false; playOnline(t,0); return; }
  audio.removeAttribute('crossorigin');
  const url = fileUrl(t.path);
  if(url){ audio.src = url; ensureEq(); if(actx&&actx.state==='suspended') actx.resume(); audio.play().catch(()=>{}); }
  else { S.playing = true; } // demo mode: no real file
  loadLyricsFor(t);
  persist();
  if(S.route==='nowplaying') renderMain();
  renderRightPanel();
  updatePlayerBar();
}
async function playOnline(t,attempt,resumeAt){
  const mine=t.id;
  attempt = attempt||0;
  S.ytAttempt = attempt; S.ytAttemptId = mine;
  audio.pause();
  S.playing=true; reflectPlayState();
  if(!resumeAt){
    loadLyricsFor(t);
    persist();
    if(S.route==='nowplaying') renderMain();
    renderRightPanel();
    updatePlayerBar();
    toast(attempt?'Retrying...':'Loading song...');
  }
  const r = await B.ytUrl(t.yt, attempt);
  if(!current()||current().id!==mine) return;
  const url = r && r.ok ? r.url : null;
  if(!url){ failOnline(t, String((r&&r.error)||'unknown error'), resumeAt); return; }
  audio.crossOrigin='anonymous'; audio.src=url;
  armStallWatch(t);
  if(resumeAt){ audio.addEventListener('loadedmetadata', ()=>{ try{ audio.currentTime=resumeAt; }catch(e){} }, {once:true}); }
  ensureEq(); if(actx&&actx.state==='suspended') actx.resume(); audio.play().catch(()=>{});
  S.prefetched=null;
}
/* If a YouTube stream yields no audio data within 30s of starting, treat it as a
   playback failure (retry -> alternate version -> skip) instead of sitting at 0:00.
   Slow networks get time to buffer: this only fires before the first byte plays. */
let stallTimer = 0;
function armStallWatch(t){
  clearTimeout(stallTimer);
  if(!t || !t.yt) return;
  stallTimer = setTimeout(()=>{
    const el = activeDeck;
    if(xf.state==='fading') return;
    if(current() && current().id===t.id && !el.paused && el.currentTime<0.5 && el.readyState<2){
      if(B.logLine) B.logLine('stream stalled at 0:00 for '+t.yt+' (readyState '+el.readyState+')');
      failOnline(t, 'stream did not start (no audio data after 30s)', 0);
    }
  }, 30000);
}
async function failOnline(t, detail, resumeAt){
  if(!current()||current().id!==t.id) return;
  if(B.logLine) B.logLine('play failed '+t.yt+' attempt '+S.ytAttempt+': '+detail);
  if(S.ytAttempt<2){ playOnline(t, S.ytAttempt+1, resumeAt); return; }
  if(!t.altTried){
    t.altTried=true;
    toast('Trying another version of this song...');
    const r = await (B.ytAlt?B.ytAlt(t.title,t.artist,t.duration||0,t.yt):null);
    if(!current()||current().id!==t.id) return;
    if(r&&r.ok&&r.id){ t.yt=r.id; playOnline(t,0,resumeAt); return; }
  }
  S.playing=false; reflectPlayState();
  toast('Cannot play this song: '+detail.slice(0,200)+'. Skipping to next.');
  if(S.queue.length>1) setTimeout(()=>{ if(current()&&current().id===t.id) next(true); }, 2500);
}
function prefetchNext(){
  const c=current(); if(!c||!c.yt||!S.queue.length) return;
  const n=byId(S.queue[(S.qIndex+1)%S.queue.length]);
  if(!n||!n.yt||S.prefetched===n.id) return;
  S.prefetched=n.id;
  B.ytUrl(n.yt,0).catch(()=>{});
}
[deckA, deckB].forEach(el=>el.addEventListener('timeupdate', ()=>{ if(el===activeDeck && isFinite(el.duration) && el.duration-el.currentTime<40) prefetchNext(); }));
function playContext(tracks, startId){
  setQueue(tracks.map(t=>t.id), Math.max(0, tracks.findIndex(t=>t.id===startId)));
}
function togglePlay(){
  const t = current();
  if(!t){
    if(S.tracks.length){ playContext(S.tracks, S.lastTrackId||S.tracks[0].id); }
    return;
  }
  if(!B.isElectron){ S.playing = !S.playing; reflectPlayState(); return; }
  if(audio.paused){ ensureEq(); if(actx&&actx.state==='suspended') actx.resume(); audio.play().catch(()=>{}); } else audio.pause();
}
function next(auto){
  if(!S.queue.length) return;
  let i = S.qIndex;
  if(S.shuffle){ i = Math.floor(Math.random()*S.queue.length); }
  else {
    i++;
    if(i>=S.queue.length){ if(S.repeat==='all'||!auto) i=0; else { S.playing=false; reflectPlayState(); return; } }
  }
  playIndex(i);
}
function prev(){
  if(audio.currentTime>4){ audio.currentTime=0; return; }
  if(S.qIndex>0) playIndex(S.qIndex-1);
}
function reflectPlayState(){
  $$('[data-ctl="play"]').forEach(b=>b.innerHTML = S.playing?I.pause:I.play);
  $('#pb-play') && ($('#pb-play').innerHTML = S.playing?I.pause:I.play);
  updatePlayerBar();
  mpMark();
}

/* ---------------- player bar ---------------- */
function renderPlayerBar(){
  const pb = $('#playerbar');
  const t = current() || byId(S.lastTrackId);
  pb.innerHTML = `
    <div class="pb-left" id="pb-open-np" style="cursor:pointer">
      ${t?artTag(t,'art',46):'<div class="art" style="width:46px;height:46px"></div>'}
      <div style="min-width:0;flex:1"><div class="t">${t?esc(t.title):'Nothing playing'}</div><div class="a">${t?esc(t.artist):'Search a song to begin'}</div><div class="pb-strip" id="pb-strip"></div></div>
      ${t?`<button class="icon-btn ${S.liked.has(t.id)?'on':''}" data-like="${t.id}" title="Like">${S.liked.has(t.id)?I.heartFill:I.heart}</button>`:''}
    </div>
    <div class="pb-center">
      <div class="pb-controls">
        <button class="ctl-btn ${S.shuffle?'on':''}" data-ctl="shuffle" title="Shuffle">${I.shuffle}</button>
        <button class="ctl-btn" data-ctl="prev" title="Previous">${I.prev}</button>
        <button class="play-btn" id="pb-play" data-ctl="play">${S.playing?I.pause:I.play}</button>
        <button class="ctl-btn" data-ctl="next" title="Next">${I.next}</button>
        <button class="ctl-btn ${S.repeat!=='off'?'on':''}" data-ctl="repeat" title="Repeat">${I.repeat}</button>
      </div>
      <div class="pb-scrub">
        <span class="tm" id="pb-elapsed">00:00</span>
        ${dotScrub('pb-scrub-d').replace('id="pb-scrub-d-scrub"','id="pb-scrub-d"')}
        <span class="tm" id="pb-total">${t?fmt(t.duration):'00:00'}</span>
      </div>
    </div>
    <div class="pb-right">
      <button class="icon-btn ${S.rightPanel==='queue'?'on':''}" id="pb-queue" title="Queue (Q)">${I.queue}</button>
      <button class="icon-btn ${S.rightPanel==='lyrics'?'on':''}" id="pb-lyrics" title="Lyrics (L)">${I.lyrics}</button>
      <div class="vol-wrap"><button class="icon-btn" title="Volume">${I.vol}</button>${wakeSlider('pb-vol',14)}</div>
      <button class="icon-btn" id="pb-expand" title="Now Playing">${I.expand}</button>
    </div>`;
  $('#pb-open-np').onclick = (e)=>{ if(e.target.closest('[data-like]'))return; go('nowplaying'); };
  $('#pb-queue').onclick = ()=>{ S.rightPanel = S.rightPanel==='queue'?null:'queue'; renderRightPanel(); updatePlayerBar(); };
  $('#pb-lyrics').onclick = ()=>{ S.rightPanel = S.rightPanel==='lyrics'?null:'lyrics'; renderRightPanel(); updatePlayerBar(); };
  $('#pb-expand').onclick = ()=>go('nowplaying');
  bindScrub($('#pb-scrub-d'));
  bindWake($('#pb-vol'));
  bindCommon(pb);
}
function updatePlayerBar(){ renderPlayerBar(); updateScrub(); }

/* ---------------- shared bindings ---------------- */
function bindScrub(el){
  if(!el) return;
  el.addEventListener('click', (e)=>{
    const r = el.getBoundingClientRect();
    const frac = Math.min(Math.max((e.clientX-r.left)/r.width,0),1);
    if(B.isElectron && isFinite(audio.duration)) audio.currentTime = frac*audio.duration;
    updateScrub();
  });
}
function bindWake(el){
  if(!el) return;
  const track = el.querySelector('.wks-track');
  const valEl = el.querySelector('.wks-value');
  const bars = [...track.children];
  const n = bars.length;
  const st = { energy:new Float32Array(n), down:false, lastX:0, lastT:0, speed:0, raf:0, at:S.volume };
  function loop(){
    if(st.raf) return;
    let prev = performance.now();
    const run = (now)=>{
      const dt = Math.min(0.05,(now-prev)/1000); prev=now;
      let live=false;
      const fall = Math.exp(-dt*6.5);
      for(let i=0;i<n;i++){
        st.energy[i]*=fall;
        if(st.energy[i]<0.002) st.energy[i]=0; else live=true;
        bars[i].style.transform = `scaleY(${(1+st.energy[i]*1.6).toFixed(3)})`;
      }
      st.raf = live||st.down ? requestAnimationFrame(run) : 0;
    };
    st.raf = requestAnimationFrame(run);
  }
  function to(f, speed){
    f=clampN(f,0,1);
    const from=st.at; st.at=f;
    const a=Math.round(from*(n-1)), b=Math.round(f*(n-1));
    const push=(1-Math.exp(-speed/900));
    const lo=Math.min(a,b), hi=Math.max(a,b);
    for(let i=lo;i<=hi;i++) st.energy[i]=Math.max(st.energy[i],push);
    const v=Math.round(f*100);
    S.volume=f; deckA.volume=f; deckB.volume=f;
    track.setAttribute('aria-valuenow', v);
    valEl.textContent=v;
    const lit=Math.round(f*(n-1));
    for(let i=0;i<n;i++) bars[i].dataset.on = (v>0&&i<=lit)?'1':'0';
    loop();
  }
  track.addEventListener('pointerdown',(e)=>{
    try{ track.setPointerCapture(e.pointerId); }catch(err){}
    st.down=true; st.lastX=e.clientX; st.lastT=performance.now(); st.speed=0;
    const r=track.getBoundingClientRect();
    to((e.clientX-r.left)/r.width, 0);
    e.preventDefault();
  });
  track.addEventListener('pointermove',(e)=>{
    if(!st.down) return;
    const now=performance.now();
    const dt=Math.max(0.008,(now-st.lastT)/1000);
    const v=Math.abs(e.clientX-st.lastX)/dt;
    st.speed=st.speed*0.5+v*0.5;
    st.lastX=e.clientX; st.lastT=now;
    const r=track.getBoundingClientRect();
    to((e.clientX-r.left)/r.width, st.speed);
  });
  track.addEventListener('pointerup',()=>{ if(!st.down) return; st.down=false; persist(); renderPlayerBar(); if(S.route==='settings') renderMain(); });
  track.addEventListener('pointercancel',()=>{ if(!st.down) return; st.down=false; persist(); });
  track.addEventListener('keydown',(e)=>{
    const step=e.shiftKey?10:1;
    let next=null;
    if(e.key==='ArrowRight'||e.key==='ArrowUp') next=Math.round(S.volume*100)+step;
    if(e.key==='ArrowLeft'||e.key==='ArrowDown') next=Math.round(S.volume*100)-step;
    if(e.key==='Home') next=0;
    if(e.key==='End') next=100;
    if(next===null) return;
    e.preventDefault();
    to(clampN(next,0,100)/100, 600);
    persist();
  });
}
function bindCommon(root){
  $$('[data-ctl]',root).forEach(b=>b.onclick=()=>{
    const c = b.dataset.ctl;
    if(c==='play') togglePlay();
    if(c==='next') next(false);
    if(c==='prev') prev();
    if(c==='shuffle'){ S.shuffle=!S.shuffle; persist(); renderAll(); }
    if(c==='repeat'){ S.repeat = S.repeat==='off'?'all':(S.repeat==='all'?'one':'off'); persist(); renderAll(); }
  });
  $$('[data-like]',root).forEach(b=>b.onclick=(e)=>{
    e.stopPropagation();
    const id = b.dataset.like;
    const was = S.liked.has(id);
    was?S.liked.delete(id):S.liked.add(id);
    if(!was) likeBurstAt(b); /* bloom + confetti, only on the like, never the unlike */
    persist(); renderAll();
    if(!was) $$(`[data-like="${id}"]`).forEach(nb=>nb.classList.add('lk-pop'));
  });
}
function bindMain(){
  const m = $('#main');
  bindCommon(m);
  $$('[data-play]',m).forEach(el=>el.addEventListener('click',(e)=>{
    if(e.target.closest('[data-like]')) return;
    const id = el.dataset.play;
    const context = el.dataset.ctx!==undefined ? S.homeSections[+el.dataset.ctx].tracks : id.startsWith('yt:') ? S.ytResults : S.tracks;
    playContext(context, id);
  }));
  $$('[data-homeplay]',m).forEach(b=>b.onclick=()=>{ const sec=S.homeSections[+b.dataset.homeplay]; if(sec&&sec.tracks.length) playContext(sec.tracks, sec.tracks[0].id); });
  const hr=$('#home-retry'); if(hr) hr.onclick=()=>loadHome(true);
  $$('[data-playalbum]',m).forEach(b=>b.onclick=(e)=>{
    e.stopPropagation();
    const [name,artist] = b.dataset.playalbum.split('|');
    const a = albumsOf().find(x=>x.name===name&&x.artist===artist);
    if(a) playContext(a.tracks, a.tracks[0].id);
  });
  $$('[data-playartist]',m).forEach(b=>b.onclick=()=>{
    const a = artistsOf().find(x=>x.name===b.dataset.playartist);
    if(a) playContext(a.tracks, a.tracks[0].id);
  });
  $$('[data-playlist]',m).forEach(b=>b.onclick=(e)=>{
    if(e.target.closest('[data-delpl]')) return;
    const p = S.playlists[+b.dataset.playlist];
    const tr = p.tracks.map(byId).filter(Boolean);
    if(tr.length) playContext(tr, tr[0].id);
  });
  $$('[data-delpl]',m).forEach(b=>b.onclick=()=>{ S.playlists.splice(+b.dataset.delpl,1); persist(); renderMain(); });
  $$('[data-genre]',m).forEach(el=>el.onclick=()=>{
    const g = el.dataset.genre;
    const tr = S.tracks.filter(t=>t.genre===g);
    if(tr.length) playContext(tr, tr[0].id);
  });
  $$('[data-stab]',m).forEach(b=>b.onclick=()=>{ S.searchTab=b.dataset.stab; renderMain(); });
  $$('[data-seetab]',m).forEach(b=>b.onclick=()=>{ S.searchTab=b.dataset.seetab; renderMain(); });
  $$('[data-libtab]',m).forEach(b=>b.onclick=()=>{ S.libTab=b.dataset.libtab; renderMain(); });
  const qi = $('#gs-input'); if(qi && S.route==='search'){ /* keep focus */ }
  const homeResume = $('#home-resume'); if(homeResume) homeResume.onclick=()=>{ const last=byId(S.lastTrackId)||S.tracks[0]; if(current()&&current().id===last.id) togglePlay(); else playContext(S.tracks,last.id); };
  const homeOpen = $('#home-open-np'); if(homeOpen) homeOpen.onclick=()=>go('nowplaying');
  const daily = $('#daily-card'); if(daily) daily.onclick=()=>{ if(S.tracks.length) playContext([...S.tracks].sort(()=>0.5-Math.random()), null); };
  const qpAll = $('#qp-playall'); if(qpAll) qpAll.onclick=()=>{ if(S.tracks.length) playContext(S.tracks, S.tracks[0].id); };
  const nrAll = $('#nr-viewall'); if(nrAll) nrAll.onclick=()=>{ S.libTab='albums'; go('library'); };
  const ei = $('#empty-import'); if(ei) ei.onclick=importFolder;
  const pl = $('#play-liked'); if(pl) pl.onclick=()=>{ const tr=S.tracks.filter(t=>S.liked.has(t.id)); if(tr.length) playContext(tr,tr[0].id); };
  const li = $('#lib-import'); if(li) li.onclick=importFolder;
  const lnp = $('#lib-newpl'); if(lnp) lnp.onclick=()=>{ const name = prompt('Playlist name','My Playlist'); if(name){ S.playlists.push({name, tracks:S.queue.slice()}); persist(); renderMain(); toast('Playlist saved'); } };
  const npc = $('#np-close'); if(npc) npc.onclick=()=>go('home');
  const npfs = $('#np-fs'); if(npfs) npfs.onclick=enterFullscreenLyrics;
  const npl = $('#np-lyrics-btn'); if(npl) npl.onclick=()=>{ S.rightPanel=S.rightPanel==='lyrics'?null:'lyrics'; renderRightPanel(); };
  const npq = $('#np-queue-btn'); if(npq) npq.onclick=()=>{ S.rightPanel=S.rightPanel==='queue'?null:'queue'; renderRightPanel(); };
  const npe = $('#np-eq-btn'); if(npe) npe.onclick=()=>go('settings');
  bindScrub($('#np-scrub'));
  // settings bindings
  $$('#eq-presets [data-preset]',m).forEach(b=>b.onclick=()=>{
    const p = b.dataset.preset;
    if(p!=='custom'){ S.eq = EQ_PRESETS[p].slice(); applyEq(); }
    S.eqPreset = p; persist(); renderMain();
  });
  $$('.eq-stack',m).forEach(st=>st.addEventListener('click',(e)=>{
    const dot = e.target.closest('[data-v]'); if(!dot) return;
    const bi = +st.dataset.band; S.eq[bi] = +dot.dataset.v; S.eqPreset='custom';
    applyEq(); persist(); renderMain();
  }));
  const eqr = $('#eq-reset'); if(eqr) eqr.onclick=()=>{ S.eq=[0,0,0,0,0]; S.eqPreset='flat'; applyEq(); persist(); renderMain(); };
  const st = $('#set-theme'); if(st) st.onclick=()=>{ toggleTheme(); };
  $$('#lr-font button').forEach(b=>b.onclick=()=>{ S.lyricFont=b.dataset.lf; persist(); applyTheme(); renderMain(); });
  const sg = $('#set-grid'); if(sg) sg.onclick=()=>{ S.gridOn=!S.gridOn; persist(); applyTheme(); renderMain(); };
  const sd = $('#set-dots'); if(sd) sd.onclick=()=>{ S.dotsOn=!S.dotsOn; persist(); applyTheme(); ptcDraw(); renderMain(); };
  const sgl = $('#set-glass'); if(sgl) sgl.onclick=()=>{ S.glassOn=!S.glassOn; persist(); applyTheme(); renderMain(); };
  bindWake($('#set-vol'));
  $$('#set-cf [data-cf]',m).forEach(b=>b.onclick=()=>{ S.crossfadeSec=+b.dataset.cf; persist(); renderMain(); });
  const sam = $('#set-automix'); if(sam) sam.onclick=()=>{ S.automix=!S.automix; persist(); renderMain(); };
  $$('#set-am-bars [data-ab]',m).forEach(b=>b.onclick=()=>{ S.automixBars=+b.dataset.ab; persist(); renderMain(); });
  $$('#sleep-seg [data-sleep]',m).forEach(b=>b.onclick=()=>setSleep(+b.dataset.sleep));
  const cl = $('#clear-lib'); if(cl) cl.onclick=async()=>{ if(confirm('Clear the library? Files on disk are not touched.')){ S.tracks=[]; S.folders=[]; S.queue=[]; S.qIndex=-1; await B.saveLibrary({folders:[],tracks:[]}); renderAll(); } };
  const ol = $('#open-log'); if(ol) ol.onclick=()=>{ if(B.openLog) B.openLog(); };
  const cu = $('#check-update'); if(cu) cu.onclick=()=>{ checkUpdates(true); };
  const sub = $('#set-update-btn'); if(sub) sub.onclick=()=>{ if(S.updateInfo) B.openExternal(S.updateInfo.url); };
  enumerateOutputs();
  renderLyricsPanels();
  updateScrub();
}

/* ---------------- outputs ---------------- */
async function enumerateOutputs(){
  const list = $('#out-list'); if(!list) return;
  try{
    const devs = await navigator.mediaDevices.enumerateDevices();
    const outs = devs.filter(d=>d.kind==='audiooutput');
    const oc = $('#out-count'); if(oc) oc.textContent = outs.length+' DEVICE'+(outs.length===1?'':'S');
    list.innerHTML = outs.map((d,i)=>`
      <div class="out-row ${i===0?'active':''}" data-sink="${esc(d.deviceId)}">
        ${I.speaker}<div><div class="oname">${esc(d.label||'Output '+(i+1))}</div><div class="osub">Audio output</div></div>
        ${i===0?'<div class="ostat micro-red">ACTIVE</div>':''}
      </div>`).join('') || '<div class="out-row active"><div class="oname">System Default</div></div>';
    $$('#out-list [data-sink]').forEach(r=>r.onclick=async()=>{
      try{ if(audio.setSinkId) await audio.setSinkId(r.dataset.sink); toast('Output switched'); }catch(e){ toast('Output switch not supported here'); }
    });
    const dn = $('#device-name'); if(dn && outs[0]) dn.textContent = outs[0].label || 'System Output';
  }catch(e){}
}

/* ---------------- sleep timer ---------------- */
let sleepInt = null;
function setSleep(min){
  if(S.sleepTimer){ clearTimeout(S.sleepTimer.t); clearInterval(sleepInt); S.sleepTimer=null; }
  if(min>0){
    const at = Date.now()+min*60000;
    S.sleepTimer = { min, at, t:setTimeout(()=>{ audio.pause(); S.sleepTimer=null; toast('Sleep timer ended'); if(S.route==='settings') renderMain(); }, min*60000) };
    sleepInt = setInterval(()=>{ const el=$('#sleep-val'); if(el&&S.sleepTimer) el.textContent = fmt(Math.max(0,(S.sleepTimer.at-Date.now())/1000)); },1000);
    toast('Sleeping in '+min+' min');
  }
  if(S.route==='settings') renderMain();
}

/* ---------------- lyrics ---------------- */
const FALLBACK_LINES = [
  'Counting echoes in the wire',
  'Signal fades across the glass',
  'Tracing lines along the static horizon',
  'Every pulse a quiet measure in the dark',
  'Hold the frequency until the morning breaks',
  'Dots align like distant stations',
  'Red line running through the monochrome'
];
function parseLrc(text){
  const lines = [];
  const re = /\[(\d+):(\d+(?:\.\d+)?)\]/g;
  for(const raw of text.split(/\r?\n/)){
    let m, last=0, times=[];
    re.lastIndex=0;
    while((m=re.exec(raw))){ times.push(+m[1]*60 + +m[2]); last = re.lastIndex; }
    const txt = raw.slice(last).trim();
    if(times.length && txt) times.forEach(t=>lines.push({t, txt}));
  }
  lines.sort((a,b)=>a.t-b.t);
  return lines.length?lines:null;
}
async function loadLyricsFor(t){
  S.lyrics = null; S.lyricIdx = -1; S.leadIdx = -1;
  const res = await B.findLyrics(t.path||'');
  const dur = t.duration || 180;
  if(res && res.kind==='lrc'){
    const parsed = parseLrc(res.text);
    if(parsed){ S.lyrics = {synced:true, lines:parsed}; }
  }
  if(!S.lyrics && res && res.kind==='txt'){
    const raw = res.text.split(/\r?\n/).map(s=>s.trim()).filter(Boolean);
    if(raw.length) S.lyrics = {synced:false, lines: raw.map((txt,i)=>({t: i*(dur/raw.length), txt}))};
  }
  if(!S.lyrics && B.onlineLyrics){
    S.lyrics = {synced:false, loading:true, lines:[{t:0,txt:'Finding lyrics...'}]};
    renderLyricsPanels();
    const mine=t.id;
    let on=null; try{ on = await B.onlineLyrics({title:t.title, artist:t.artist, duration:t.duration||0}); }catch(e){}
    if(!current()||current().id!==mine) return;
    if(on && on.kind==='words' && on.lines && on.lines.length){ S.lyrics={synced:true, words:true, lines:on.lines}; }
    if(S.lyrics.loading && on && on.kind==='lrc'){ const parsed=parseLrc(on.text); if(parsed&&parsed.length){ S.lyrics={synced:true, lines:parsed}; } }
    if(!S.lyrics.synced && on && on.kind==='txt'){
      const raw=on.text.split(/\r?\n/).map(x=>x.trim()).filter(Boolean);
      if(raw.length) S.lyrics={synced:false, lines: raw.map((txt,i)=>({t:i*(dur/raw.length), txt}))};
    }
    if(S.lyrics.loading) S.lyrics=null;
  }
  if(!S.lyrics){
    S.lyrics = {synced:false, placeholder:true, lines: FALLBACK_LINES.map((txt,i)=>({t: i*(dur/FALLBACK_LINES.length), txt}))};
  }
  renderLyricsPanels();
}
function lyricIndexAt(pos){
  if(!S.lyrics) return -1;
  let idx = 0;
  for(let i=0;i<S.lyrics.lines.length;i++){ if(S.lyrics.lines[i].t<=pos) idx=i; else break; }
  return idx;
}
/* Android-style lyric motion: one easing, distance falloff, lead scroll, staggered rows, gap dots */
function cbz(p1x,p1y,p2x,p2y){
  const cx=3*p1x,bx=3*(p2x-p1x)-cx,ax=1-cx-bx,cy=3*p1y,by=3*(p2y-p1y)-cy,ay=1-cy-by;
  const sx=t=>((ax*t+bx)*t+cx)*t, sy=t=>((ay*t+by)*t+cy)*t, sd=t=>(3*ax*t+2*bx*t+cx);
  return x=>{ let t=x; for(let i=0;i<5;i++){ const e=sx(t)-x; if(Math.abs(e)<1e-4) return sy(t); const d=sd(t); if(Math.abs(d)<1e-4) break; t-=e/d; } return sy(t); };
}
const LYRIC_EASE_FN = cbz(0.41,0,0.12,0.99);
const lyricScrolls = new WeakMap();
function lyricScrollTo(box,target,dur,instant){
  let st = lyricScrolls.get(box); if(!st){ st={raf:0}; lyricScrolls.set(box,st); }
  if(st.raf) cancelAnimationFrame(st.raf);
  if(instant || dur<=0){ box.scrollTop = target; st.raf=0; return; }
  const from = box.scrollTop, t0 = performance.now();
  const step = now=>{
    const k = Math.min(1,(now-t0)/dur);
    box.scrollTop = from + (target-from)*LYRIC_EASE_FN(k);
    st.raf = k<1 ? requestAnimationFrame(step) : 0;
  };
  st.raf = requestAnimationFrame(step);
}
function lyricLineTarget(box,i){
  const el = box.querySelector(`[data-i="${i}"]`);
  if(!el) return 0;
  const anchor = box.classList.contains('fs-lines') ? 0.18 : 0.5;
  return el.offsetTop - box.clientHeight*anchor + el.offsetHeight/2;
}
function lrcBoxes(){
  const out = [];
  const np = $('#np-lr-lines'), rp = $('#rp-lr-lines'), fs = $('#fullscreen-lyrics .fs-lines');
  if(np) out.push(np); if(rp) out.push(rp);
  if(fs && !$('#fullscreen-lyrics').classList.contains('hidden')) out.push(fs);
  return out;
}
function paintLyricLines(box,idx){
  box.querySelectorAll('[data-i]').forEach(el=>{
    const i = +el.dataset.i, d = Math.abs(i-idx);
    el.dataset.dist = Math.min(d,4);
    el.classList.toggle('cur', d===0);
    el.style.transitionDelay = (Math.min(d,3)*24)+'ms';
    if(d===0 && S.lyrics.lines[i] && S.lyrics.lines[i].words){
      if(!el.dataset.worded){ el.innerHTML = lineWordsHtml(S.lyrics.lines[i]); el.dataset.worded = '1'; }
    } else if(el.dataset.worded){ el.textContent = S.lyrics.lines[i] ? S.lyrics.lines[i].txt : ''; delete el.dataset.worded; }
  });
}
function paintAllLyrics(idx,instant){
  for(const box of lrcBoxes()){
    paintLyricLines(box,idx);
    if(!S.lyricHold || performance.now()>S.lyricHold) lyricScrollTo(box, lyricLineTarget(box,idx), 400, instant);
  }
  const strip = $('#pb-strip');
  if(strip){ strip._i = -1; }
  karaokeTick();
}
function updateLyricHighlight(pos){
  const idx = lyricIndexAt(pos);
  if(idx===S.lyricIdx) return;
  S.lyricIdx = idx;
  paintAllLyrics(idx);
}
function lineWordsHtml(l){
  if(!l.words) return esc(l.txt);
  return l.words.map(w=>`<span class="kw" data-ws="${w.t}" data-we="${w.e}">${esc(w.w)}</span>${w.sp?' ':''}`).join('');
}
function karaokeTick(){
  if(!S.lyrics) return;
  const pos = audio.currentTime||0;
  updateLyricHighlight(pos);
  if(S.lyrics.words){
    document.querySelectorAll('[data-dist="0"] .kw, #pb-strip .kw').forEach(el=>{
      const a=+el.dataset.ws, b=+el.dataset.we;
      const p = pos>=b?1:(pos<=a?0:(pos-a)/Math.max(0.05,(b-a)));
      el.style.setProperty('--p',(p*100).toFixed(1)+'%');
      el.classList.toggle('kw-on', p>0 && p<1);
    });
  }
  /* lead scroll: run up to the next line 350-500ms before it starts */
  const lines = S.lyrics.lines, idx = S.lyricIdx;
  if(S.lyrics.synced && idx>=0 && idx+1<lines.length){
    const gap = lines[idx+1].t - pos;
    if(gap>0 && gap<=0.5 && S.leadIdx!==idx+1){
      S.leadIdx = idx+1;
      if(!S.lyricHold || performance.now()>S.lyricHold){
        const dur = Math.min(500, Math.max(350, gap*1000));
        for(const box of lrcBoxes()) lyricScrollTo(box, lyricLineTarget(box,idx+1), dur);
      }
    }
  }
  /* gap dots: count out instrumental breaks */
  document.querySelectorAll('.lr-gap').forEach(g=>{
    const from=+g.dataset.from, to=+g.dataset.to, span=to-from;
    const on = span>0 && pos>from ? Math.min(3, Math.floor((pos-from)/span*3)+1) : 0;
    const dots = g.children;
    for(let k=0;k<dots.length;k++) dots[k].classList.toggle('on', k<on && pos<to);
  });
  /* player bar strip follows the active line even across player bar rebuilds */
  const strip = $('#pb-strip');
  if(strip && strip._i !== S.lyricIdx){
    strip._i = S.lyricIdx;
    const l = S.lyrics.lines[S.lyricIdx];
    strip.innerHTML = l ? lineWordsHtml(l) : '';
    strip.classList.toggle('on', !!l);
  }
}
let kraf=null;
function karaokeLoop(){ karaokeTick(); kraf = (!audio.paused && S.lyrics && S.lyrics.synced) ? requestAnimationFrame(karaokeLoop) : null; }
[deckA, deckB].forEach(el=>{
  el.addEventListener('play', ()=>{ if(el===activeDeck && !kraf) karaokeLoop(); });
  el.addEventListener('seeked', ()=>{ if(el!==activeDeck) return; S.leadIdx=-1; karaokeTick(); for(const box of lrcBoxes()) lyricScrollTo(box, lyricLineTarget(box, Math.max(S.lyricIdx,0)), 400); });
  el.addEventListener('pause', ()=>{ if(el===activeDeck) karaokeTick(); });
});
document.addEventListener('wheel', e=>{ const b=e.target.closest('.lrc-box'); if(b){ S.lyricHold = performance.now()+3000; b.classList.add('lrc-hold'); clearTimeout(b._holdT); b._holdT=setTimeout(()=>b.classList.remove('lrc-hold'),3000); } }, {passive:true});
function lyricLinesHtml(){
  const lines = S.lyrics.lines;
  let html = '<div class="lrc-spacer"></div>';
  for(let i=0;i<lines.length;i++){
    html += `<div class="lr-line" data-i="${i}" data-dist="0" data-lt="${lines[i].t}">${esc(lines[i].txt)}</div>`;
    const end = lines[i].e ?? lines[i].t;
    if(i+1<lines.length && lines[i+1].t-end>5) html += `<div class="lr-gap" data-from="${end}" data-to="${lines[i+1].t}"><i></i><i></i><i></i></div>`;
  }
  return html + '<div class="lrc-spacer"></div>';
}
function renderLyricsPanels(){
  if(!S.lyrics) return;
  for(const box of lrcBoxes()){
    if(box._builtFor!==S.lyrics){ box.innerHTML = lyricLinesHtml(); box._builtFor = S.lyrics; }
  }
  const kick = $('#lr-kicker'); if(kick) kick.textContent = S.lyrics.placeholder?'SAMPLE LINES — ADD A .LRC FILE NEXT TO THE TRACK':(S.lyrics.words?'WORD SYNC':S.lyrics.synced?'SYNCED':'PLAIN');
  const idx = S.lyricIdx<0?lyricIndexAt(audio.currentTime||0):S.lyricIdx;
  paintAllLyrics(idx, true);
  if(S.lyrics.synced && !audio.paused && !kraf) karaokeLoop();
}

/* ---------------- fullscreen lyrics ---------------- */
function enterFullscreenLyrics(){
  if(!current()) return;
  const fs = $('#fullscreen-lyrics');
  fs.classList.remove('hidden');
  fs.classList.toggle('light', S.theme==='light');
  const t = current();
  const bgCands = artCandidates(t);
  const bg = bgCands[0] || coverOf(t, 600);
  fs.innerHTML = `
    <div class="fs-bg ${S.theme==='light'?'light-wash':'dark-wash'}" style="background-image:url('${bg}')"></div>
    <div class="fs-esc">ESC TO EXIT</div>
    <div class="fs-lines lrc-box"></div>`;
  /* probe the backdrop image; walk the same fallback chain if it fails */
  (function probeBg(i){
    if(i>=bgCands.length) return;
    const im = new Image();
    im.onerror = ()=>{ const n=i+1; if(n<bgCands.length){ const el=$('.fs-bg'); if(el) el.style.backgroundImage=`url('${bgCands[n]}')`; probeBg(n); } };
    im.src = bgCands[i];
  })(0);
  buildFsLines();
  if(!S.lyrics){
    const lines = fs.querySelector('.fs-lines');
    if(lines) lines.innerHTML = '<div class="lr-line" style="justify-content:center;text-align:center">No lyrics found for this song</div>';
  }
  if(B.isElectron) B.toggleFullscreen();
  fs.onclick = exitFullscreenLyrics;
}
function buildFsLines(){
  if(!S.lyrics) return;
  renderLyricsPanels();
}
function exitFullscreenLyrics(){
  const fs = $('#fullscreen-lyrics');
  if(fs.classList.contains('hidden')) return;
  fs.classList.add('hidden');
  fs.innerHTML = '';
  if(B.isElectron) B.toggleFullscreen();
}

/* ---------------- queue save ---------------- */
function saveQueueAsPlaylist(){
  if(!S.queue.length) return;
  const name = prompt('Playlist name','My Playlist');
  if(!name) return;
  S.playlists.push({name, tracks:S.queue.slice()});
  persist(); toast('Playlist saved'); renderSidebar();
}

/* ---------------- import ---------------- */
async function importFolder(){
  if(S.scanning) return;
  S.scanning = true; toast('Scanning folder...');
  try{
    const r = await B.pickFolder();
    if(!r.canceled && r.tracks && r.tracks.length){
      const known = new Set(S.tracks.map(t=>t.id));
      const fresh = r.tracks.filter(t=>!known.has(t.id));
      S.tracks = S.tracks.concat(fresh);
      S.folders = [...new Set([...S.folders, ...(r.folders||[])])];
      await B.saveLibrary({folders:S.folders, tracks:S.tracks});
      toast(fresh.length+' tracks added');
      $('#firstrun').classList.add('hidden');
      if(!S.queue.length && S.tracks.length){ S.lastTrackId = S.tracks[0].id; }
    } else if(!r.canceled){ toast('No audio files found there'); }
  } finally { S.scanning = false; renderAll(); }
}

/* ---------------- first run ---------------- */
function showFirstRun(){
  const fr = $('#firstrun');
  fr.classList.remove('hidden');
  fr.innerHTML = `
    <div class="fr-brand brand"><span class="dotmark">${'<i></i>'.repeat(9)}</span><span>BEATIFY</span></div>
    <div class="fr-sys"><span class="micro-red">SYS // V${esc(S.appVersion)}</span><button class="microlabel" id="fr-skip" style="cursor:pointer;color:var(--text2)">SKIP SETUP</button></div>
    <div class="glass fr-card">
      <div class="fr-visual"><canvas id="fr-canvas" width="400" height="400"></canvas><span class="bit">● LOCAL</span></div>
      <div>
        <div class="microlabel">STEP 01 OF 01 // LIBRARY SOURCE</div>
        <div class="fr-headline">ENGINEERED FOR<br>PURE LISTENING.</div>
        <div class="fr-desc">Search any song from YouTube in the Search bar, or point Beatify at a folder of music on this computer.</div>
        <div class="fr-actions">
          <button class="pill-btn" id="fr-import">${I.folder}&nbsp;Import Local Folder</button>
          <button class="pill-btn solid" id="fr-launch">Launch Player →</button>
        </div>
        <div class="fr-steps"><i class="on"></i><i class="red"></i><i></i><i></i><i></i></div>
      </div>
    </div>
    <div class="fr-foot"><span class="microlabel">LOCAL FILES + YOUTUBE</span><span class="microlabel">OLED CANVAS // 4PX DOT GRID</span></div>`;
  const cv = $('#fr-canvas');
  const img = new Image();
  img.onload = ()=>cv.getContext('2d').drawImage(img,0,0,400,400);
  img.src = window.beatifyArt('beatify-first-run', 400);
  $('#fr-import').onclick = importFolder;
  $('#fr-skip').onclick = ()=>{ fr.classList.add('hidden'); };
  $('#fr-launch').onclick = ()=>{ fr.classList.add('hidden'); };
}

/* ---------------- updates (GitHub releases) ---------------- */
function semverOf(tag){
  const m = String(tag||'').match(/(\d+)\.(\d+)\.(\d+)/);
  return m ? [+m[1],+m[2],+m[3]] : null;
}
function newerThan(a,b){ return a[0]>b[0] || (a[0]===b[0]&&(a[1]>b[1]||(a[1]===b[1]&&a[2]>b[2]))); }
async function checkUpdates(manual){
  try{
    const res = await fetch('https://api.github.com/repos/unitymayank/Beatify/releases?per_page=30', {headers:{'Accept':'application/vnd.github+json'}});
    if(!res.ok) throw new Error('http '+res.status);
    const rels = await res.json();
    const desk = rels.filter(r=>/^desktop-v/i.test(r.tag_name||'')).sort((a,b)=>new Date(b.published_at)-new Date(a.published_at));
    if(!desk.length){ if(manual) toast('No desktop releases found'); return; }
    const latest = desk[0];
    const lv = semverOf(latest.tag_name), cv = semverOf(S.appVersion);
    if(lv && cv && newerThan(lv,cv)){
      S.updateInfo = {version:lv.join('.'), url:latest.html_url, name:latest.name||latest.tag_name};
      showUpdateToast();
      if(S.route==='settings') renderMain();
    } else if(manual){ toast('Beatify is up to date'); }
  }catch(e){ if(manual) toast('Update check failed - offline?'); }
}
function showUpdateToast(){
  const ut = $('#update-toast');
  ut.classList.remove('hidden');
  ut.className = 'glass';
  ut.innerHTML = `
    <span class="micro-red" style="font-size:11px">UPDATE</span>
    <div class="ut-info"><div class="ut-title">Beatify v${esc(S.updateInfo.version)} is available</div>
    <div class="ut-sub">${esc(S.updateInfo.name)}</div></div>
    <button class="pill-btn solid" id="ut-dl">Download</button>
    <button class="icon-btn" id="ut-x">${I.x}</button>`;
  $('#ut-dl').onclick = ()=>B.openExternal(S.updateInfo.url);
  $('#ut-x').onclick = ()=>{ ut.classList.add('hidden'); ut.classList.remove('glass'); };
}

/* ---------------- keyboard ---------------- */
document.addEventListener('keydown',(e)=>{
  const typing = /INPUT|TEXTAREA/.test(document.activeElement&&document.activeElement.tagName||'');
  if(e.key==='Escape'){
    if(!$('#fullscreen-lyrics').classList.contains('hidden')){ exitFullscreenLyrics(); return; }
    if(!$('#firstrun').classList.contains('hidden')){ $('#firstrun').classList.add('hidden'); return; }
    if(S.rightPanel){ S.rightPanel=null; renderRightPanel(); updatePlayerBar(); return; }
    if(S.route==='nowplaying'){ go('home'); return; }
  }
  if((e.ctrlKey||e.metaKey) && e.key.toLowerCase()==='k'){ e.preventDefault(); sekOpen(); return; }
  if(typing) return;
  if(e.key===' '){ e.preventDefault(); togglePlay(); }
  else if(e.key.toLowerCase()==='l'){ S.rightPanel=S.rightPanel==='lyrics'?null:'lyrics'; renderRightPanel(); updatePlayerBar(); }
  else if(e.key.toLowerCase()==='q'){ S.rightPanel=S.rightPanel==='queue'?null:'queue'; renderRightPanel(); updatePlayerBar(); }
  else if(e.key.toLowerCase()==='f'){ if(!$('#fullscreen-lyrics').classList.contains('hidden')) exitFullscreenLyrics(); else enterFullscreenLyrics(); }
  else if(e.key==='ArrowRight'&&(e.ctrlKey||e.metaKey)){ next(false); }
  else if(e.key==='ArrowLeft'&&(e.ctrlKey||e.metaKey)){ prev(); }
  else if(e.key==='ArrowRight'){ if(isFinite(audio.duration)) audio.currentTime = Math.min(audio.duration, audio.currentTime+5); }
  else if(e.key==='ArrowLeft'){ audio.currentTime = Math.max(0, audio.currentTime-5); }
});

/* ---------------- init ---------------- */
(async function init(){
  restore();
  applyTheme();
  try{ S.appVersion = await B.appVersion(); }catch(e){}
  const lib = await B.loadLibrary();
  if(lib && lib.tracks){ S.tracks = lib.tracks; S.folders = lib.folders||[]; }
  const h = location.hash.slice(1);
  if(h && ['home','search','library','nowplaying','settings'].includes(h)) S.route = h;
  if((h==='nowplaying'||h==='fs') && S.tracks.length && S.qIndex<0){
    S.queue = S.tracks.map(t=>t.id); S.qIndex = 0; S.lastTrackId = S.tracks[0].id;
    loadLyricsFor(S.tracks[0]);
  }
  if(h==='search'){ S.searchQuery = S.searchQuery || 'Static'; }
  renderAll();
  if(h==='fs') setTimeout(enterFullscreenLyrics, 300);
  if(S.lastTrackId && byId(S.lastTrackId)){
    const t = byId(S.lastTrackId);
    S.queue = t&&t.yt ? [t.id] : S.tracks.map(x=>x.id);
    S.qIndex = S.queue.indexOf(S.lastTrackId);
    if(t && t.yt){ loadLyricsFor(t); }
    else if(t && B.isElectron && t.path){ audio.src = fileUrl(t.path); loadLyricsFor(t); }
    else if(t) loadLyricsFor(t);
    updatePlayerBar();
  }
  loadHome(true);
  checkUpdates(false);
  setInterval(()=>checkUpdates(false), 30*60*1000);
})();

/* ================================================================
   Motion components, ported from the user's React "lab" pieces:
   Seek (search circle -> field), Sound (mini player pill -> card),
   Like (bloom + confetti burst, no count), Particles (dot field).
   Vanilla JS/CSS, no React, no framer-motion. Same tuning numbers.
   ================================================================ */
const QUARTM = t=>1-Math.pow(1-t,4);
const SWINGM = t=>t<0.5?4*t*t*t:1-Math.pow(-2*t+2,3)/2;
const mixN = (a,b,t)=>a+(b-a)*t;
const clampN = (v,a,b)=>Math.min(b,Math.max(a,v));
const stillMotion = ()=>{ try{ return !!window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches; }catch(e){ return false; } };

/* ---------------- Seek: search circle -> field ---------------- */
const SEK = {open:false, w:44, vel:0, raf:0, press:false, lean:{x:0,y:0}};
const SEK_SHUT = 44, SEK_OPEN = 320, SEK_TUNE = 20; /* spring tune 0..100, 20 = control with a small settle, no wobble */
function sekBuild(){
  const el = document.createElement('div');
  el.id = 'global-search';
  el.innerHTML = `<div class="sek-skin">
    <svg class="sek-lens" viewBox="0 0 18 18" aria-hidden="true"><circle cx="7.6" cy="7.6" r="5.4"/><path d="M11.6 11.6 L15.4 15.4"/></svg>
    <input id="gs-input" placeholder="Search songs, artists, YouTube" autocomplete="off" tabindex="-1">
    <kbd>CTRL+K</kbd>
    <button class="sek-hit" aria-label="Search"></button>
  </div>`;
  return el;
}
function sekApply(el){
  el = el || $('#global-search'); if(!el) return;
  const skin = el.querySelector('.sek-skin'); if(!skin) return;
  skin.style.width = SEK.w.toFixed(2)+'px';
  const p = clampN((SEK.w-SEK_SHUT)/(SEK_OPEN-SEK_SHUT), 0, 1);
  const say = clampN((p-0.55)/0.45, 0, 1); /* placeholder, caret and kbd arrive in the last third */
  skin.style.setProperty('--say', say.toFixed(3));
  skin.style.transform = `translate(${SEK.lean.x.toFixed(2)}px, ${SEK.lean.y.toFixed(2)}px) scale(${SEK.press?0.9:1})`;
  el.classList.toggle('open', p>0.5);
}
function sekDrive(){
  cancelAnimationFrame(SEK.raf);
  const k = 0.08 + (SEK_TUNE/100)*0.16, d = 0.62 + (SEK_TUNE/100)*0.2;
  const target = SEK.open ? SEK_OPEN : SEK_SHUT;
  let prev = 0;
  const tick = (t)=>{
    const dt = prev ? clampN((t-prev)/16.67, 0, 2.5) : 1; prev = t;
    SEK.vel += (target-SEK.w)*k*dt;
    SEK.vel *= Math.pow(d, dt);
    SEK.w += SEK.vel*dt;
    if(Math.abs(target-SEK.w)<0.02 && Math.abs(SEK.vel)<0.02){ SEK.w = target; SEK.vel = 0; sekApply(); SEK.raf = 0; return; }
    sekApply();
    SEK.raf = requestAnimationFrame(tick);
  };
  SEK.raf = requestAnimationFrame(tick);
}
function sekOpen(){
  const el = $('#global-search'); if(!el) return;
  if(SEK.open){ const i=$('#gs-input'); if(i) i.focus(); return; }
  const hit = el.querySelector('.sek-hit'); if(hit) hit.click();
}
function sekBind(el){
  const inp = el.querySelector('#gs-input'), hit = el.querySelector('.sek-hit');
  if(S.searchQuery){ SEK.open = true; inp.value = S.searchQuery; }
  SEK.w = SEK.open ? SEK_OPEN : SEK_SHUT; SEK.vel = 0;
  sekApply(el);
  hit.onclick = ()=>{
    if(SEK.open) return;
    SEK.press = true; sekApply(el);           /* the press is a real beat: yield, then expand */
    setTimeout(()=>{ SEK.press = false; SEK.open = true; inp.tabIndex = 0; sekDrive(); inp.focus(); }, stillMotion()?0:90);
  };
  inp.addEventListener('input', ()=>{
    S.searchQuery = inp.value; scheduleYtSearch(); if(S.route!=='search') go('search');
    const skin = el.querySelector('.sek-skin'); skin.classList.add('busy');
    clearTimeout(inp._bt); inp._bt = setTimeout(()=>skin.classList.remove('busy'), 340); /* one mark per burst of typing */
  });
  inp.addEventListener('focus', ()=>{ if(S.route!=='search' && inp.value) go('search'); });
  inp.addEventListener('blur', ()=>{ if(!inp.value.trim()){ SEK.open = false; inp.tabIndex = -1; sekDrive(); } }); /* a typed value is a reason to stay open */
  inp.addEventListener('keydown', (e)=>{
    if(e.key!=='Escape') return;
    e.preventDefault(); inp.value=''; S.searchQuery=''; SEK.open=false; inp.tabIndex=-1; inp.blur(); sekDrive();
  });
}
/* the magnet: a few pixels toward the cursor, measured off the still toolbar slot, off once open */
document.addEventListener('pointermove', (e)=>{
  const el = $('#global-search'); if(!el || SEK.open || stillMotion()) { if(SEK.lean.x||SEK.lean.y){ SEK.lean={x:0,y:0}; sekApply(); } return; }
  const r = el.getBoundingClientRect();
  const dx = e.clientX-(r.left+r.width/2), dy = e.clientY-(r.top+r.height/2);
  const dist = Math.hypot(dx,dy), R = 110;
  let nx = 0, ny = 0;
  if(dist < R){ const pull = Math.pow(1-dist/R, 1.4)*4.5; nx = dx/(dist||1)*pull; ny = dy/(dist||1)*pull; }
  if(Math.abs(nx-SEK.lean.x)>0.05 || Math.abs(ny-SEK.lean.y)>0.05){ SEK.lean = {x:nx,y:ny}; if(!SEK.raf) sekApply(); }
}, {passive:true});

/* ---------------- Sound: mini player pill -> card ---------------- */
const MP_W = 300, MP_SHUT = 92, MP_PAD = 12, MP_A0 = 48, MP_A1 = 72, MP_CR = 16;
const MP_RAIL_H = 3, MP_RAIL_GAP = 22, MP_CLOCK_GAP = 8, MP_CLOCK_H = 12, MP_OPS_GAP = 16, MP_LEAD = 52, MP_LIKE = 34;
const MP_RAIL_Y = MP_PAD+MP_A1+MP_RAIL_GAP;
const MP_OPS_Y = MP_RAIL_Y+MP_RAIL_H+MP_CLOCK_GAP+MP_CLOCK_H+MP_OPS_GAP+MP_LEAD/2;
const MP_OPEN = Math.round(MP_OPS_Y+MP_LEAD/2+MP_PAD);
const MP_ROW = 28+6+36+6+28;
const MP_AR0 = MP_CR*MP_A0/MP_A1, MP_BOX0 = MP_AR0+MP_PAD, MP_BOX1 = MP_CR+MP_PAD; /* concentric corners: box = sleeve + margin */
const MP = {open:false, p:0, u:0, raf:0, mark:{t:1, raf:0}, built:false};
function mpBuild(){
  const el = $('#minip');
  el.innerHTML = `<div class="mp-box">
    <span class="mp-art"></span>
    <span class="mp-say"><span class="mp-title"></span><span class="mp-by"></span></span>
    <span class="mp-bar"><span class="mp-rail"><span class="mp-run"></span></span><span class="mp-clock"><span class="mp-el"></span><span class="mp-rr"></span></span></span>
    <button class="mp-tap" aria-label="Open or collapse the mini player"></button>
    <button class="mp-like" aria-label="Like"></button>
    <span class="mp-ops">
      <button class="mp-op" data-mp="prev" aria-label="Previous">${I.prev}</button>
      <button class="mp-op lead" data-mp="play" aria-label="Play or pause"><svg class="mp-mark" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"><path class="mk-l" d=""/><path class="mk-r" d=""/></svg></button>
      <button class="mp-op" data-mp="next" aria-label="Next">${I.next}</button>
      ${wakeSlider('mp-vol',10)}
    </span>
  </div>`;
  el.querySelector('.mp-tap').onclick = ()=>mpFlip();
  el.querySelector('.mp-like').onclick = (e)=>{
    e.stopPropagation();
    const t = current(); if(!t) return;
    const was = S.liked.has(t.id);
    was?S.liked.delete(t.id):S.liked.add(t.id);
    if(!was) likeBurstAt(e.currentTarget);
    persist(); renderAll();
    if(!was) $$('.mp-like').forEach(b=>b.classList.add('lk-pop'));
  };
  $$('.mp-op', el).forEach(b=>b.onclick=(e)=>{
    e.stopPropagation();
    const c = b.dataset.mp;
    if(c==='play') togglePlay();
    if(c==='next') next(false);
    if(c==='prev') prev();
  });
  bindWake(el.querySelector('#mp-vol'));
  el.querySelector('.mp-bar').onclick = (e)=>{
    const dur = audio.duration || (current()?current().duration:0) || 0; if(!dur) return;
    const r = el.querySelector('.mp-rail').getBoundingClientRect();
    audio.currentTime = clampN((e.clientX-r.left)/r.width, 0, 1)*dur;
  };
  MP.built = true;
}
/* one number is the state: p drives every position, size, radius and type size; u is the swell's own linear clock */
function mpFlip(){
  MP.open = !MP.open;
  cancelAnimationFrame(MP.raf);
  const fromP = MP.p, toP = MP.open?1:0, fromU = MP.u, dur = 460, t0 = performance.now();
  const still = stillMotion();
  const step = (now)=>{
    const t = still?1:Math.min(1,(now-t0)/dur);
    MP.p = fromP+(toP-fromP)*QUARTM(t);
    MP.u = fromU+(toP-fromU)*t;
    mpApply();
    MP.raf = t<1 ? requestAnimationFrame(step) : 0;
  };
  MP.raf = requestAnimationFrame(step);
  document.removeEventListener('pointerdown', mpAway, true);
  if(MP.open) setTimeout(()=>document.addEventListener('pointerdown', mpAway, true), 0);
}
function mpAway(e){ const el = $('#minip'); if(MP.open && el && !el.contains(e.target)) mpFlip(); }
function mpApply(){
  const el = $('#minip'); if(!el || !MP.built) return;
  const p = MP.p, box = el.firstElementChild;
  const late = clampN((p-0.6)/0.4, 0, 1); /* card-only things arrive in the deep half of the morph */
  const swell = Math.sin(Math.PI*Math.pow(clampN(MP.u,0,1),1.5));
  const zoom = MP.open ? 1 : 1-0.035*swell; /* the gather is on the close only */
  box.style.height = mixN(MP_SHUT, MP_OPEN, p)+'px';
  box.style.borderRadius = mixN(MP_BOX0, MP_BOX1, p)+'px';
  box.style.transform = `scale(${zoom.toFixed(4)})`;
  const as = mixN(MP_A0, MP_A1, p);
  const art = box.querySelector('.mp-art');
  art.style.width = art.style.height = as.toFixed(2)+'px';
  art.style.borderRadius = mixN(MP_AR0, MP_CR, p).toFixed(2)+'px';
  const say = box.querySelector('.mp-say');
  say.style.left = mixN(MP_PAD+MP_A0+12, MP_PAD+MP_A1+12, p).toFixed(2)+'px';
  say.style.height = as.toFixed(2)+'px';
  say.style.width = mixN(MP_W-MP_PAD-MP_ROW-8-(MP_PAD+MP_A0+12), MP_W-MP_PAD-(MP_PAD+MP_A1+12)-(MP_LIKE+10), p).toFixed(2)+'px';
  say.querySelector('.mp-title').style.fontSize = mixN(15,17,p).toFixed(2)+'px';
  say.querySelector('.mp-by').style.fontSize = mixN(13,14,p).toFixed(2)+'px';
  box.querySelector('.mp-bar').style.top = mixN(MP_SHUT-MP_PAD-MP_RAIL_H, MP_RAIL_Y, p).toFixed(2)+'px';
  box.querySelector('.mp-clock').style.opacity = late;
  const ops = box.querySelector('.mp-ops');
  ops.style.left = mixN(MP_W-MP_PAD-MP_ROW/2, MP_W/2, p).toFixed(2)+'px';
  ops.style.top = mixN(MP_PAD+MP_A0/2, MP_OPS_Y, p).toFixed(2)+'px';
  ops.style.gap = mixN(6,16,p).toFixed(2)+'px';
  const side = mixN(28,38,p).toFixed(2)+'px', lead = mixN(36,MP_LEAD,p).toFixed(2)+'px';
  const opB = ops.querySelectorAll('.mp-op');
  opB[0].style.width = opB[0].style.height = side;
  opB[2].style.width = opB[2].style.height = side;
  opB[1].style.width = opB[1].style.height = lead;
  const like = box.querySelector('.mp-like');
  like.style.opacity = late;
  like.style.pointerEvents = late>0.9 ? 'auto':'none';
  const vol = box.querySelector('#mp-vol');
  if(vol){ vol.style.width = (late*66).toFixed(1)+'px'; vol.style.opacity = late; vol.style.pointerEvents = late>0.9 ? 'auto':'none'; }
  const tap = box.querySelector('.mp-tap');
  tap.style.left = tap.style.top = mixN(0,MP_PAD,p).toFixed(2)+'px';
  tap.style.width = mixN(MP_W, MP_W-MP_PAD*2, p).toFixed(2)+'px';
  tap.style.height = mixN(MP_SHUT, MP_A1, p).toFixed(2)+'px';
  tap.style.borderRadius = mixN(MP_BOX0, MP_CR, p).toFixed(2)+'px';
}
/* the play mark is drawn, not swapped: pause bars pull to a point and become a triangle, with the goo squash and tip */
const PAUSE_L=[6,4,10,4,10,20,6,20], PLAY_L=[6.5,4,13.25,8,13.25,16,6.5,20], PAUSE_R=[14,4,18,4,18,20,14,20], PLAY_R=[13.25,8,20,12,20,12,13.25,16];
function quadD(a,b,t){ let d=''; for(let i=0;i<8;i+=2) d += (i?'L':'M')+mixN(a[i],b[i],t).toFixed(2)+' '+mixN(a[i+1],b[i+1],t).toFixed(2); return d+'Z'; }
function mpMark(){
  cancelAnimationFrame(MP.mark.raf);
  const to = S.playing?0:1, from = MP.mark.t, t0 = performance.now(), still = stillMotion();
  const step = (now)=>{
    const t = still?1:Math.min(1,(now-t0)/300);
    MP.mark.t = from+(to-from)*SWINGM(t);
    mpMarkApply();
    MP.mark.raf = t<1 ? requestAnimationFrame(step) : 0;
  };
  MP.mark.raf = requestAnimationFrame(step);
}
function mpMarkApply(){
  const svg = document.querySelector('#minip .mp-mark'); if(!svg) return;
  const t = MP.mark.t, goo = Math.sin(clampN(t,0,1)*Math.PI);
  const pull = 1.6*goo, tip = (S.playing?-9:9)*goo;
  const l = svg.querySelector('.mk-l'), r = svg.querySelector('.mk-r');
  l.setAttribute('d', quadD(PAUSE_L,PLAY_L,t)); l.setAttribute('transform', `translate(${pull.toFixed(2)} 0)`);
  r.setAttribute('d', quadD(PAUSE_R,PLAY_R,t)); r.setAttribute('transform', `translate(${(-pull).toFixed(2)} 0)`);
  svg.style.transform = `rotate(${tip.toFixed(2)}deg) scale(${(1-0.13*goo).toFixed(3)}, ${(1+0.11*goo).toFixed(3)})`;
}
function renderMiniP(){
  const el = $('#minip'); if(!el) return;
  if(!MP.built){ mpBuild(); MP.mark.t = S.playing?0:1; mpMarkApply(); }
  const t = current();
  const show = !!t && S.route!=='nowplaying';
  el.classList.toggle('hidden', !show);
  if(!show){ document.removeEventListener('pointerdown', mpAway, true); return; }
  const box = el.firstElementChild;
  const art = box.querySelector('.mp-art');
  const bg = `url('${coverOf(t)}')`;
  if(art._bg!==bg){ art._bg = bg; art.style.backgroundImage = bg; }
  if(box._tid!==t.id){
    box._tid = t.id;
    box.querySelector('.mp-title').textContent = t.title;
    box.querySelector('.mp-by').textContent = t.artist;
  }
  const like = box.querySelector('.mp-like');
  const liked = S.liked.has(t.id);
  if(like._on!==liked){ like._on = liked; like.innerHTML = liked?I.heartFill:I.heart; like.classList.toggle('on', liked); }
  mpApply();
}
function mpTick(){
  const el = $('#minip'); if(!el || !MP.built || el.classList.contains('hidden')) return;
  const dur = audio.duration || (current()?current().duration:0) || 0, pos = audio.currentTime || 0;
  el.querySelector('.mp-run').style.width = (dur?pos/dur*100:0)+'%';
  el.querySelector('.mp-el').textContent = fmt(pos);
  el.querySelector('.mp-rr').textContent = '-'+fmt(Math.max(dur-pos,0));
}

/* ---------------- Like: bloom + confetti burst (no count) ---------------- */
const LK_COLORS = ['#f48ea7','#cc8ef5','#8ce8c3','#91d2fa','#f5a524','#e5484d','#9fc7fa'];
function likeBurstAt(btn){
  if(!btn || stillMotion()) return;
  const r = btn.getBoundingClientRect();
  const fx = document.createElement('span');
  fx.className = 'lkfx';
  fx.style.left = (r.left+r.width/2)+'px';
  fx.style.top = (r.top+r.height/2)+'px';
  let h = '<i class="lk-disc"></i><i class="lk-ring"></i>';
  for(let k=0;k<7;k++){
    h += `<i class="lk-sp" style="transform:rotate(${k*(360/7)-90}deg)"><i class="lk-d" style="--c:${LK_COLORS[k%7]};animation-delay:${(k%3)*40}ms"></i><i class="lk-d d2" style="--c:${LK_COLORS[(k+3)%7]};animation-delay:${60+(k%3)*40}ms"></i></i>`;
  }
  fx.innerHTML = h;
  document.body.appendChild(fx);
  setTimeout(()=>fx.remove(), 1100);
}

/* ---------------- Particles: interactive dot field background ---------------- */
const PTC = {dots:[], shape:0, hand:null, raf:0, N:260, r:1.9};
const PTC_SHAPES = ['circle','square','flower'];
function ptcOutline(ctx, s, W, H){
  const cx = W/2, cy = H/2, R = Math.min(Math.min(W,H)*0.3, 260), sc = R/150;
  const p = new Path2D();
  if(s==='circle') p.arc(cx, cy, R, 0, Math.PI*2);
  else if(s==='square'){ const a = 140*sc; p.roundRect(cx-a, cy-a, a*2, a*2, 36*sc); }
  else {
    for(let i=0;i<5;i++){
      const a = -Math.PI/2+(i*Math.PI*2)/5;
      const x = cx+Math.cos(a)*104*sc, y = cy+8*sc+Math.sin(a)*104*sc;
      p.moveTo(x+60*sc, y); p.arc(x, y, 60*sc, 0, Math.PI*2);
    }
    p.moveTo(cx+58*sc, cy+8*sc); p.arc(cx, cy+8*sc, 58*sc, 0, Math.PI*2);
  }
  return {path:p, cx, cy};
}
function ptcHomes(s, W, H){
  const c = document.createElement('canvas'); c.width = W; c.height = H;
  const g = c.getContext('2d');
  const {path} = ptcOutline(g, s, W, H);
  let area = 0;
  for(let y=1;y<H;y+=3) for(let x=1;x<W;x+=3) if(g.isPointInPath(path,x,y)) area += 9;
  const sp = Math.sqrt((area/PTC.N)*(2/Math.sqrt(3)));
  const rowH = sp*Math.sqrt(3)/2;
  const pts = [];
  for(let y=rowH/2, row=0; y<H; y+=rowH, row++)
    for(let x=sp/2+(row%2)*(sp/2); x<W; x+=sp)
      if(g.isPointInPath(path,x,y)) pts.push([x,y]);
  const out = [];
  for(let i=0;i<PTC.N;i++) out.push(pts[Math.floor(i*pts.length/PTC.N)] || [W/2,H/2]);
  return out;
}
function ptcBecome(s){
  PTC.shape = s;
  const W = innerWidth, H = innerHeight;
  const next = ptcHomes(PTC_SHAPES[s], W, H);
  const ds = PTC.dots;
  if(!ds.length){ PTC.dots = next.map(([x,y])=>({hx:x,hy:y,x,y,vx:0,vy:0})); return; }
  const cx = W/2, cy = H/2, ang = (x,y)=>Math.atan2(y-cy,x-cx);
  const a = ds.map((d,i)=>[ang(d.x,d.y),i]).sort((p,q)=>p[0]-q[0]);
  const b = next.map((h,i)=>[ang(h[0],h[1]),i]).sort((p,q)=>p[0]-q[0]);
  a.forEach(([,di],k)=>{ const h = next[b[k][1]]; ds[di].hx = h[0]; ds[di].hy = h[1]; if(stillMotion()){ ds[di].x = h[0]; ds[di].y = h[1]; } });
}
function ptcDraw(){
  const c = $('#ptc'); if(!c) return;
  const x = c.getContext('2d');
  const k = c.width/Math.max(1,innerWidth);
  x.setTransform(k,0,0,k,0,0);
  x.clearRect(0,0,innerWidth,innerHeight);
  x.fillStyle = getComputedStyle(c).color;
  const r = PTC.r;
  x.beginPath();
  for(const d of PTC.dots){
    const sp = Math.hypot(d.vx,d.vy);
    if(sp<0.3){ x.moveTo(d.x+r,d.y); x.arc(d.x,d.y,r,0,Math.PI*2); }
    else { /* stretched by speed: long along the path, thin across it */
      const s = Math.min(2.6, 1+sp*0.12), rot = Math.atan2(d.vy,d.vx);
      x.moveTo(d.x+Math.cos(rot)*r*s, d.y+Math.sin(rot)*r*s);
      x.ellipse(d.x,d.y,r*s,r/Math.sqrt(s),rot,0,Math.PI*2);
    }
  }
  x.fill();
}
function ptcRun(){
  if(PTC.raf) return;
  let prev = 0;
  const tick = (t)=>{
    const dt = prev ? clampN((t-prev)/16.67,0,2.5) : 1; prev = t;
    const h = PTC.hand, R = 80, S = 0.6*11;
    let busy = !!h;
    for(const d of PTC.dots){
      if(h){
        const dx = d.x-h.x, dy = d.y-h.y, dd = Math.hypot(dx,dy);
        if(dd<R && dd>0.01){ const f = Math.pow(1-dd/R,2)*S; d.vx += dx/dd*f*dt; d.vy += dy/dd*f*dt; }
      }
      d.vx = (d.vx+(d.hx-d.x)*0.05*dt)*Math.pow(0.84,dt);
      d.vy = (d.vy+(d.hy-d.y)*0.05*dt)*Math.pow(0.84,dt);
      d.x += d.vx*dt; d.y += d.vy*dt;
      if(Math.abs(d.hx-d.x)<0.05 && Math.abs(d.hy-d.y)<0.05 && Math.abs(d.vx)<0.02 && Math.abs(d.vy)<0.02){ d.x=d.hx; d.y=d.hy; d.vx=0; d.vy=0; }
      else busy = true;
    }
    ptcDraw();
    PTC.raf = busy ? requestAnimationFrame(tick) : 0; /* parks itself once settled */
  };
  PTC.raf = requestAnimationFrame(tick);
}
function ptcInit(){
  const c = $('#ptc'); if(!c) return;
  const size = ()=>{ const dpr = Math.min(2, window.devicePixelRatio||1); c.width = Math.round(innerWidth*dpr); c.height = Math.round(innerHeight*dpr); };
  size();
  ptcBecome(0); ptcDraw(); ptcRun();
  addEventListener('resize', ()=>{ size(); ptcBecome(PTC.shape); ptcDraw(); ptcRun(); });
  document.addEventListener('pointermove', (e)=>{ if(!S.dotsOn || stillMotion()) return; PTC.hand = {x:e.clientX, y:e.clientY}; ptcRun(); }, {passive:true});
  document.addEventListener('pointerleave', ()=>{ PTC.hand = null; ptcRun(); });
  document.addEventListener('pointerdown', (e)=>{
    if(!S.dotsOn) return;
    if(!stillMotion()){
      for(const d of PTC.dots){
        const dx = d.x-e.clientX, dy = d.y-e.clientY, dd = Math.hypot(dx,dy);
        if(dd>200 || dd<0.01) continue;
        const f = (1-dd/200)*30*1.0;
        d.vx += dx/dd*f; d.vy += dy/dd*f;
      }
    }
    ptcBecome((PTC.shape+1)%PTC_SHAPES.length);
    ptcDraw(); ptcRun();
  });
  new MutationObserver(()=>ptcDraw()).observe(document.body, {attributes:true, attributeFilter:['data-theme']});
}
ptcInit();
