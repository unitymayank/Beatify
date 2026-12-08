/* Beatify Web - UI shell. Mirrors the Beatify desktop design language. */
(function () {
  const $ = s => document.querySelector(s);
  const $$ = s => [...document.querySelectorAll(s)];
  const esc = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  const fmt = s => { s = Math.max(0, Math.round(s || 0)); return String(Math.floor(s / 60)).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0'); };
  const clampN = (v, a, b) => Math.min(Math.max(v, a), b);

  const I = {
    home: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M3 11.5 12 4l9 7.5"/><path d="M5.5 10.5V20h13v-9.5"/></svg>',
    search: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.8-3.8"/></svg>',
    heart: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M12 20.5C7 16.5 3.5 13.4 3.5 9.6 3.5 7 5.6 5 8.1 5c1.6 0 3 .8 3.9 2C12.9 5.8 14.3 5 15.9 5c2.5 0 4.6 2 4.6 4.6 0 3.8-3.5 6.9-8.5 10.9Z"/></svg>',
    heartFill: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 20.5C7 16.5 3.5 13.4 3.5 9.6 3.5 7 5.6 5 8.1 5c1.6 0 3 .8 3.9 2C12.9 5.8 14.3 5 15.9 5c2.5 0 4.6 2 4.6 4.6 0 3.8-3.5 6.9-8.5 10.9Z"/></svg>',
    settings: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="12" cy="12" r="3"/><path d="M12 2.8v3M12 18.2v3M2.8 12h3M18.2 12h3M5.5 5.5l2.1 2.1M16.4 16.4l2.1 2.1M18.5 5.5l-2.1 2.1M7.6 16.4l-2.1 2.1"/></svg>',
    play: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5.5v13l11-6.5Z"/></svg>',
    pause: '<svg viewBox="0 0 24 24" fill="currentColor"><rect x="7" y="5" width="3.4" height="14" rx="1"/><rect x="13.6" y="5" width="3.4" height="14" rx="1"/></svg>',
    prev: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M6 5.5h2.4v13H6Z"/><path d="M19 5.5v13L9.5 12Z"/></svg>',
    next: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M15.6 5.5H18v13h-2.4Z"/><path d="M5 5.5v13l9.5-6.5Z"/></svg>',
    shuffle: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M3 6h4l10 12h4m0 0-2.5-2.5M21 18l-2.5 2.5M3 18h4l2.7-3.2M13.5 9.5 17 6h4m0 0-2.5-2.5M21 6l-2.5 2.5"/></svg>',
    repeat: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 8.5A3.5 3.5 0 0 1 7.5 5H19m0 0-2.5-2.5M19 5l-2.5 2.5M20 15.5a3.5 3.5 0 0 1-3.5 3.5H5m0 0 2.5 2.5M5 19l2.5-2.5"/></svg>',
    queue: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 6h16M4 11h16M4 16h9"/></svg>',
    lyrics: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M5 5h14v10H9l-4 3.5Z"/><path d="M8.5 8.5h7M8.5 11.5h4"/></svg>',
    vol: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 9.5v5h3.5L12 18.5v-13L7.5 9.5Z"/><path d="M15.5 9a4.3 4.3 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11"/></svg>',
    back: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M14.5 5.5 8 12l6.5 6.5"/></svg>',
    fwd: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9.5 5.5 16 12l-6.5 6.5"/></svg>',
    moon: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M20 13.5A8 8 0 1 1 10.5 4 6.5 6.5 0 0 0 20 13.5Z"/></svg>',
    globe: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="12" cy="12" r="8.5"/><path d="M3.5 12h17M12 3.5c2.5 2.4 3.8 5.3 3.8 8.5s-1.3 6.1-3.8 8.5c-2.5-2.4-3.8-5.3-3.8-8.5s1.3-6.1 3.8-8.5Z"/></svg>',
    mini: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M9 15 4 20m0 0v-4m0 4h4M15 9l5-5m0 0v4m0-4h-4"/></svg>',
    expand: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 9V4h5M20 15v5h-5M4 4l6 6M20 20l-6-6"/></svg>',
    full: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 9V5.5A1.5 1.5 0 0 1 5.5 4H9M15 4h3.5A1.5 1.5 0 0 1 20 5.5V9M20 15v3.5a1.5 1.5 0 0 1-1.5 1.5H15M9 20H5.5A1.5 1.5 0 0 1 4 18.5V15"/></svg>',
    mute: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 9.5v5h3.5L12 18.5v-13L7.5 9.5Z"/><path d="m16 9.5 5 5m0-5-5 5"/></svg>',
    up: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M5.5 14.5 12 8l6.5 6.5"/></svg>'
  };

  /* ---------- persistent state ---------- */
  const store = {
    get(k, d) { try { const v = localStorage.getItem(k); return v == null ? d : JSON.parse(v); } catch (e) { return d; } },
    set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) {} }
  };
  const S = {
    route: 'home',
    theme: store.get('bf_theme', 'dark'),
    rightPanel: null,
    searchQuery: '', ytState: 'idle', ytResults: [], ytError: '', ytVia: '',
    liked: new Map(store.get('bf_liked', [])),
    recentSearches: store.get('bf_recent_q', []),
    quick: [], quickState: 'idle',
    lyrics: null, lyricsKey: '',
    miniMode: false, npOpen: false, npTab: 'lyrics', krOpen: false,
    skipLog: [], lyrOffset: 0
  };

  function toast(msg) {
    const el = document.createElement('div');
    el.className = 'toast glass';
    el.textContent = msg;
    $('#toast-stack').appendChild(el);
    setTimeout(() => el.remove(), 3200);
  }
  window.BeatifyUI = { toast, _S: S, _Player: Player };

  function applyTheme() { document.body.dataset.theme = S.theme; }
  function persistLiked() { store.set('bf_liked', [...S.liked.entries()]); }

  function artTag(t, cls, size) {
    return `<img class="${cls}" width="${size}" height="${size}" loading="lazy" decoding="async" referrerpolicy="no-referrer" src="${esc(t.thumb || YTNet.thumb(t.id))}" alt="">`;
  }
  function trackFrom(id) {
    const t = S.ytResults.find(x => x.id === id) || S.quick.find(x => x.id === id) || S.liked.get(id) || (Player.S.track && Player.S.track.id === id ? Player.S.track : null);
    return t || null;
  }

  /* ---------- shell ---------- */
  function renderSidebar() {
    $('#sidebar').innerHTML = `
      <div class="brand"><span class="dotmark">${'<i></i>'.repeat(9)}</span><span>BEATIFY</span></div>
      <button class="nav-item ${S.route === 'home' ? 'active' : ''}" data-nav="home">${I.home}<span>Home</span></button>
      <button class="nav-item ${S.route === 'search' ? 'active' : ''}" data-nav="search">${I.search}<span>Search</span></button>
      <button class="nav-item ${S.route === 'liked' ? 'active' : ''}" data-nav="liked">${I.heart}<span>Liked Songs</span></button>
      <div class="side-section">Online</div>
      <div class="side-sub" style="cursor:default"><span style="font-size:11px;line-height:1.5;color:var(--text3)">Streaming from YouTube.<br>No install, no account.<br>Your likes stay in this browser.</span></div>
      <div class="spacer"></div>
      <button class="nav-item ${S.route === 'settings' ? 'active' : ''}" data-nav="settings">${I.settings}<span>Settings</span></button>
      <div class="profile-chip">
        <div class="avatar">W</div>
        <div class="pinfo"><div class="pname">Beatify Web</div><div class="psub">Browser Player</div></div>
      </div>`;
    $$('#sidebar [data-nav]').forEach(b => b.onclick = () => go(b.dataset.nav));
  }

  function renderToolbar() {
    const titles = { home: 'Home', search: 'Search', liked: 'Liked Songs', settings: 'Settings' };
    const keepQ = $('#gs-input') ? $('#gs-input').value : S.searchQuery;
    $('#toolbar').innerHTML = `
      <div class="nav-arrows"><button class="arrow-btn" id="nav-back" ${S.route === 'home' ? 'disabled' : ''}>${I.back}</button></div>
      <div id="page-title">${titles[S.route] || 'Home'}</div>
      <div style="flex:1;display:flex;justify-content:center">
        <div id="global-search" class="open">
          <div class="sek-skin">
            <svg class="sek-lens" viewBox="0 0 18 18" aria-hidden="true"><circle cx="7.6" cy="7.6" r="5.4"/><path d="M11.6 11.6 L15.4 15.4"/></svg>
            <input id="gs-input" placeholder="Search songs, artists" autocomplete="off" value="${esc(keepQ)}">
          </div>
        </div>
      </div>
      <div style="flex:1"></div>
      <div class="device-chip" title="Playing in this browser"><i></i><span>WEB PLAYER</span></div>
      <button class="icon-btn" id="tb-theme" title="Toggle dark / light">${I.moon}</button>`;
    const inp = $('#gs-input');
    inp.addEventListener('input', () => {
      S.searchQuery = inp.value;
      if (S.route !== 'search') { S.route = 'search'; renderSidebar(); renderMain(); const pt = $('#page-title'); if (pt) pt.textContent = 'Search'; } /* no toolbar rebuild: it would drop this input mid-typing */
      scheduleSearch();
    });
    inp.addEventListener('focus', () => { if (S.route !== 'search' && inp.value.trim()) go('search'); });
    inp.addEventListener('keydown', e => { if (e.key === 'Enter') scheduleSearch(true); });
    $('#nav-back').onclick = () => go('home');
    $('#tb-theme').onclick = () => { S.theme = S.theme === 'dark' ? 'light' : 'dark'; store.set('bf_theme', S.theme); applyTheme(); };
    /* search field gets a fixed open width in the web build */
    const skin = $('#global-search .sek-skin');
    if (skin) skin.style.width = 'min(520px, 42vw)';
  }

  function go(route) { S.route = route; renderAll(); if (route === 'home') loadQuick(); if (route === 'search') scheduleSearch(); }

  function renderAll() {
    applyTheme();
    /* if a stale cached index.html lacks an overlay container, never hide the app for it */
    if (S.miniMode && !$('#miniplayer')) S.miniMode = false;
    if (S.npOpen && !$('#nowplaying')) S.npOpen = false;
    if (S.krOpen && !$('#karaoke')) S.krOpen = false;
    renderSidebar(); renderToolbar(); renderMain(); renderRightPanel(); renderPlayerBar(); renderMini(); renderNP(); renderKaraoke();
    document.body.classList.toggle('mini-on', S.miniMode);
    document.body.classList.toggle('np-on', S.npOpen);
    document.body.classList.toggle('kr-on', S.krOpen);
  }

  function renderMain() {
    const m = $('#main');
    const keep = m.scrollTop;
    if (S.route === 'home') m.innerHTML = viewHome();
    else if (S.route === 'search') m.innerHTML = viewSearch();
    else if (S.route === 'liked') m.innerHTML = viewLiked();
    else if (S.route === 'settings') m.innerHTML = viewSettings();
    bindMain();
    if (S.route === renderMain._last) m.scrollTop = keep;
    renderMain._last = S.route;
  }

  /* ---------- home ---------- */
  /* single-song queries: "hits"-style searches return hour-long jukeboxes
     that the 100-540s filter wipes out; song titles return actual songs */
  const QUICK_QUERIES = ['saiyaara', 'kesariya', 'tum hi ho', 'die with a smile', 'sapphire ed sheeran', 'big dawgs hanumankind', 'apna bana le', 'espresso sabrina'];
  let quickTries = 0;
  /* quick picks are cached (12h) so Home revisits paint instantly; a stale or
     missing cache refreshes in the background and swaps in when ready */
  function loadQuick(force) {
    const hit = store.get('bf_quick', null);
    const fresh = hit && Date.now() - hit.ts < 12 * 3600e3;
    if (hit && hit.tracks && hit.tracks.length && S.quickState !== 'done') {
      S.quick = hit.tracks; S.quickState = 'done';
      if (S.route === 'home') renderMain();
      if (fresh && !force) return;
    }
    if (S.quickState === 'loading') return;
    if (!S.quick.length) { S.quickState = 'loading'; if (S.route === 'home') renderMain(); }
    const q = QUICK_QUERIES[Math.floor(Math.random() * QUICK_QUERIES.length)];
    YTNet.search(q).then(r => {
      const good = r.ok ? r.tracks.filter(t => t.duration >= 100 && t.duration <= 540).slice(0, 6) : [];
      if (good.length) {
        S.quick = good; S.quickState = 'done';
        store.set('bf_quick', { ts: Date.now(), tracks: S.quick });
        if (S.route === 'home') renderMain();
      } else if (++quickTries < 3) {
        /* that query yielded only odd-length videos: roll another one */
        S.quickState = 'idle'; loadQuick(true);
      } else if (!S.quick.length) {
        S.quickState = 'error';
        if (S.route === 'home') renderMain();
      }
    });
  }
  function viewHome() {
    const last = Player.S.track;
    const quick = S.quickState === 'done' && S.quick.length ? `
      <div class="section-head"><h2>Quick picks</h2><span class="microlabel">FROM YOUTUBE</span></div>
      <div class="quick-grid">${S.quick.map(t => qrow(t)).join('')}</div>` :
      S.quickState === 'loading' ? `<div class="section-head"><h2>Quick picks</h2><span class="microlabel">LOADING...</span></div><div class="quick-grid">${skelRows(6)}</div>` : '';
    return `
      <div style="margin:14px 2px 22px"><span class="micro-red">BEATIFY WEB</span></div>
      <div class="home-top">
        <div class="glass card-pad cont-card" ${last ? `data-play="${esc(last.id)}" style="cursor:pointer"` : ''}>
          ${last ? artTag(last, 'art', 132) : `<img src="${window.beatifyArt ? beatifyArt('beatify-web-home', 264) : ''}" width="132" height="132" style="width:132px;height:132px;border-radius:var(--r-md)" alt="">`}
          <div>
            <div class="microlabel" style="color:var(--red)">${last ? 'NOW PLAYING' : 'WELCOME'}</div>
            <div class="cont-title">${last ? esc(last.title) : 'Your music, no install'}</div>
            <div class="cont-sub">${last ? esc(last.artist) : 'Search any song and press play. Beatify Web streams it right here.'}</div>
            <div style="display:flex;gap:10px;margin-top:14px">
              ${last ? `<button class="pill-btn solid" id="home-resume">${I.play} Resume</button>` : `<button class="pill-btn solid" id="home-go-search">${I.search} Start searching</button>`}
            </div>
          </div>
        </div>
        <div class="glass card-pad daily-card" data-nav-liked style="cursor:pointer">
          <div class="daily-head"><div class="microlabel">YOUR COLLECTION</div></div>
          <div><div class="daily-title">Liked Songs</div><div class="daily-sub">${S.liked.size} track${S.liked.size === 1 ? '' : 's'} saved in this browser</div></div>
        </div>
      </div>
      ${quick}`;
  }
  function qrow(t) {
    const cur = Player.S.track;
    return `<div class="qrow" data-play="${esc(t.id)}">
      ${artTag(t, 'art', 44)}
      <div class="qinfo"><div class="qt">${esc(t.title)}</div><div class="qa">${esc(t.artist)}</div></div>
      <span class="qtime">${fmt(t.duration)}</span>
      <button class="icon-btn qheart ${S.liked.has(t.id) ? 'liked' : ''}" data-like="${esc(t.id)}">${S.liked.has(t.id) ? I.heartFill : I.heart}</button>
    </div>`;
  }

  function skelRows(n) {
    let h = '';
    for (let i = 0; i < n; i++) h += `<div class="sk-row"><div class="sk-art"></div><div class="sk-lines"><div class="sk-bar" style="width:${55 + (i * 13) % 30}%"></div><div class="sk-bar thin" style="width:${30 + (i * 17) % 25}%"></div></div></div>`;
    return h;
  }

  /* ---------- search ---------- */
  let searchTimer = null;
  function scheduleSearch(now) {
    clearTimeout(searchTimer);
    const q = S.searchQuery.trim();
    if (q.length < 2) { S.ytResults = []; S.ytState = 'idle'; if (S.route === 'search') renderMain(); return; }
    if (q === S._lastQ && S.ytState === 'done') return;
    searchTimer = setTimeout(async () => {
      S.ytState = 'loading'; if (S.route === 'search') renderMain();
      const r = await YTNet.search(q);
      if (q !== S.searchQuery.trim()) return;
      S._lastQ = q;
      if (r.ok) {
        const hid = r.tracks.filter(t => Player.S.blocked.has(t.id)).length;
        S.ytResults = r.tracks.filter(t => !Player.S.blocked.has(t.id));
        S.ytState = 'done'; S.ytVia = r.via;
        if (hid) toast('Hid ' + hid + ' video' + (hid === 1 ? '' : 's') + ' this browser cannot play');
        S.recentSearches = [q, ...S.recentSearches.filter(x => x !== q)].slice(0, 6);
        store.set('bf_recent_q', S.recentSearches);
      } else { S.ytResults = []; S.ytState = 'error'; S.ytError = r.error; }
      if (S.route === 'search') renderMain();
    }, now ? 0 : 450);
  }
  function viewSearch() {
    const q = S.searchQuery.trim();
    let body = '';
    if (!q) {
      body = `<div class="empty-state" style="padding-top:60px"><div class="edots">${'<i></i>'.repeat(15)}</div>
        <p>Type in the search bar above to find any song on YouTube.</p></div>`;
      if (S.recentSearches.length) body = `<div class="section-head"><h2>Recent searches</h2></div>
        <div style="display:flex;gap:8px;flex-wrap:wrap">${S.recentSearches.map(r => `<button class="pill-btn" data-req="${esc(r)}">${esc(r)}</button>`).join('')}</div>` + body;
    } else if (S.ytState === 'loading') {
      body = `<div class="section-head"><h2>From YouTube</h2><span class="microlabel">SEARCHING...</span></div>` + skelRows(8);
    } else if (S.ytState === 'error') {
      body = `<div class="section-head"><h2>From YouTube</h2><span class="microlabel">OFFLINE OR BLOCKED</span></div>
        <div class="empty-state" style="padding:24px">Could not reach YouTube.<br><span style="font-family:var(--font-mono);font-size:10.5px;color:var(--text3)">${esc(S.ytError || '')}</span></div>`;
    } else if (S.ytState === 'done') {
      body = `<div class="section-head"><h2>From YouTube</h2><span class="microlabel">${S.ytResults.length} SONGS // ONLINE</span></div>` +
        (S.ytResults.length ? `<div>${S.ytResults.map(t => songRow(t)).join('')}</div>
        <div style="margin-top:14px"><button class="pill-btn" id="play-all">${I.play} Play all</button></div>`
          : `<div class="empty-state" style="padding:24px">No results</div>`);
    }
    return body;
  }
  function songRow(t) {
    const cur = Player.S.track;
    return `<div class="song-row ${cur && cur.id === t.id ? 'playing' : ''}" data-play="${esc(t.id)}">
      ${artTag(t, 'art', 40)}
      <div class="sinfo"><div class="st">${esc(t.title)}</div><div class="sa">${esc(t.artist)}</div></div>
      <button class="icon-btn qheart ${S.liked.has(t.id) ? 'liked' : ''}" data-like="${esc(t.id)}">${S.liked.has(t.id) ? I.heartFill : I.heart}</button>
      <span class="stime">${fmt(t.duration)}</span>
    </div>`;
  }

  /* ---------- liked ---------- */
  function viewLiked() {
    const items = [...S.liked.values()];
    return `
      <div class="glass liked-banner">
        <div class="heart-box">${I.heartFill}</div>
        <div><h3>Liked Songs</h3><div class="lb-sub">${items.length} track${items.length === 1 ? '' : 's'} // saved in this browser</div></div>
        <div style="flex:1"></div>
        ${items.length ? `<button class="pill-btn solid" id="liked-play">${I.play} Play</button>` : ''}
      </div>
      ${items.length ? items.map(t => songRow(t)).join('') : `<div class="empty-state"><div class="edots">${'<i></i>'.repeat(15)}</div><p>Songs you heart will show up here.</p></div>`}`;
  }

  /* ---------- settings ---------- */
  function viewSettings() {
    const xf = Player.S.xfSecs;
    return `
      <div class="set-grid">
        <div class="glass set-card">
          <h3>Appearance</h3><div class="sub">Nothing-style dot grid, OLED dark or warm light.</div>
          <div class="set-row"><div class="sr-info"><div class="sr-name">Theme</div><div class="sr-desc">Dark is the Beatify default.</div></div>
            <div class="seg" id="set-theme">${['dark', 'light'].map(t => `<button class="${S.theme === t ? 'active' : ''}" data-theme-pick="${t}">${t.toUpperCase()}</button>`).join('')}</div></div>
        </div>
        <div class="glass set-card">
          <h3>Playback</h3><div class="sub">How songs flow into each other.</div>
          <div class="set-row"><div class="sr-info"><div class="sr-name">Crossfade</div><div class="sr-desc">Blend the next song in as this one ends.</div></div>
            <div class="seg" id="set-xf">${[0, 2, 4, 6, 8, 10, 12].map(s => `<button class="${xf === s ? 'active' : ''}" data-xf="${s}">${s ? s + 'S' : 'OFF'}</button>`).join('')}</div></div>
          <div class="set-row"><div class="sr-info"><div class="sr-name">Autoplay</div><div class="sr-desc">When your queue runs out, similar songs keep playing.</div></div>
            <div class="toggle ${Player.S.autoplay ? 'on' : ''}" id="set-autoplay" style="cursor:pointer"></div></div>
          <div class="set-row"><div class="sr-info"><div class="sr-name">Slow network mode</div><div class="sr-desc">Always on: Beatify Web waits out stalls and resumes dropped connections instead of skipping.</div></div>
            <div class="toggle on" style="pointer-events:none"></div></div>
        </div>
        <div class="glass set-card">
          <h3>Playback log</h3><div class="sub">Every skip this session, with its reason.</div>
          ${S.skipLog.length ? `<div class="log-list">${S.skipLog.slice(-12).reverse().map(x => `<div class="log-line">${esc(x)}</div>`).join('')}</div>` : '<div class="sr-desc">No skips yet this session.</div>'}
        </div>
        <div class="glass set-card">
          <h3>About</h3><div class="sub">Beatify Web v1.1.0</div>
          <div class="set-row"><div class="sr-info"><div class="sr-name">Made by Mayank Anuragi</div><div class="sr-desc">Free, no account, no tracking. Streams from YouTube; lyrics from LRCLIB. Likes and settings live in your browser only.</div></div></div>
          <div class="set-row"><div class="sr-info"><div class="sr-name">Desktop app</div><div class="sr-desc">Beatify for Windows adds local files, automix and offline downloads.</div></div>
            <a class="pill-btn" href="https://unitymayank.github.io/Beatify/" target="_blank" rel="noopener">Get the app</a></div>
        </div>
      </div>`;
  }

  /* ---------- right panel: queue + lyrics ---------- */
  function renderRightPanel() {
    const rp = $('#rightpanel');
    if (!S.rightPanel) { rp.classList.add('hidden'); return; }
    rp.classList.remove('hidden');
    const t = Player.S.track;
    const qRows = Player.S.queue.map((tr, i) => `
      <div class="rp-row ${i === Player.S.qIndex ? 'current' : ''}" data-qjump="${i}">
        <span class="idx">${String(i + 1).padStart(2, '0')}</span>
        <div class="info"><div class="t">${esc(tr.title)}</div><div class="a">${esc(tr.artist)}</div></div>
        <span class="dur">${fmt(tr.duration)}</span>
      </div>`).join('');
    rp.innerHTML = `
      <div class="rp-tabs"><div class="seg" style="width:100%">
        <button class="${S.rightPanel === 'queue' ? 'active' : ''}" data-rp="queue" style="flex:1">QUEUE</button>
        <button class="${S.rightPanel === 'lyrics' ? 'active' : ''}" data-rp="lyrics" style="flex:1">LYRICS</button>
      </div></div>
      ${S.rightPanel === 'queue' ? `
        <div class="microlabel" style="margin-bottom:8px">NOW PLAYING</div>
        ${t ? `<div class="rp-now">${artTag(t, 'art', 38)}<div style="min-width:0"><div class="t">${esc(t.title)}</div><div class="a">${esc(t.artist)}</div></div></div>` : '<div class="rp-now">Nothing playing</div>'}
        <div class="microlabel" style="margin:10px 2px 6px">NEXT UP // ${Math.max(Player.S.queue.length - Player.S.qIndex - 1, 0)}</div>
        <div class="rp-list">${qRows}</div>
        <button class="danger-link" id="clear-q" style="margin-top:8px;align-self:flex-start">Clear Queue</button>
      ` : loffCtl() + `<div class="rp-lyrics lrc-box" id="rp-lr-lines"></div>`}`;
    $$('#rightpanel [data-rp]').forEach(b => b.onclick = () => { S.rightPanel = b.dataset.rp; renderRightPanel(); renderLyrics(); });
    $$('#rightpanel [data-qjump]').forEach(b => b.onclick = () => Player.jump(+b.dataset.qjump));
    const cq = $('#clear-q'); if (cq) cq.onclick = () => { Player.S.queue = []; Player.S.qIndex = -1; Player.pauseAll(); Player.S.track = null; Player.S.playing = false; renderAll(); };
    bindLoff();
    renderLyrics();
  }

  /* lyrics sync nudge: some videos have intros/ads the LRC does not know
     about, so a fixed per-song offset shifts every lyric line. + delays the
     lyrics (they were running ahead), - brings them earlier. */
  function fmtOff() { const o = S.lyrOffset || 0; return o === 0 ? '0s' : (o > 0 ? '+' : '\u2212') + Math.abs(o) + 's'; }
  function nudgeLoff(d) {
    S.lyrOffset = Math.round(((S.lyrOffset || 0) + d) * 10) / 10;
    const t = Player.S.track;
    if (t) store.set('bf_loff_' + t.id, S.lyrOffset);
    $$('.loff-val').forEach(el => el.textContent = fmtOff());
    syncLyrics._last = -2; tickNP._last = -2; krLine = -2;
    toast('Lyrics ' + (S.lyrOffset === 0 ? 'back in sync' : (S.lyrOffset > 0 ? 'delayed ' : 'earlier ') + Math.abs(S.lyrOffset) + 's'));
  }
  function bindLoff() {
    $$('[data-loff]').forEach(b => b.onclick = (e) => { e.stopPropagation(); nudgeLoff(+b.dataset.loff); });
  }
  function loffCtl() {
    return `<div class="lyr-ctl" title="If lyrics run ahead or behind, nudge them"><span class="microlabel">SYNC</span>
      <button class="loff-btn" data-loff="-0.5">\u2212</button><span class="loff-val">${fmtOff()}</span><button class="loff-btn" data-loff="0.5">+</button></div>`;
  }

  let lyricsReq = 0;
  async function loadLyrics(t) {
    const key = t ? t.id : '';
    if (key === S.lyricsKey) return;
    S.lyricsKey = key; S.lyrics = null;
    S.lyrOffset = +(store.get('bf_loff_' + key, 0));
    if (!t) return;
    const req = ++lyricsReq;
    const r = await YTNet.lyrics(t.artist.replace(/\s*-\s*Topic$/, ''), t.title, t.duration).catch(() => null);
    if (req !== lyricsReq) return;
    S.lyrics = r;
    renderLyrics();
  }
  function renderLyrics() {
    const box = $('#rp-lr-lines');
    if (!box) return;
    const t = Player.S.track;
    if (!t) { box.innerHTML = '<div class="empty-state" style="padding:30px">Play a song for lyrics</div>'; return; }
    if (!S.lyrics) { box.innerHTML = '<div class="empty-state" style="padding:30px">Looking for lyrics...</div>'; return; }
    if (S.lyrics.synced && S.lyrics.synced.length) {
      box.innerHTML = S.lyrics.synced.map((l, i) => `<div class="lr-line" data-lt="${l.t}" data-li="${i}">${esc(l.text) || '\u00b7'}</div>`).join('');
    } else if (S.lyrics.plain) {
      box.innerHTML = S.lyrics.plain.split('\n').map(x => `<div class="lr-line" data-dist="2">${esc(x)}</div>`).join('');
    } else {
      box.innerHTML = '<div class="empty-state" style="padding:30px">No lyrics found for this one</div>';
    }
  }
  function syncLyrics(cur) {
    cur = cur - (S.lyrOffset || 0);
    const box = $('#rp-lr-lines');
    if (!box || !S.lyrics || !S.lyrics.synced) return;
    const lines = S.lyrics.synced;
    let ci = -1;
    for (let i = 0; i < lines.length; i++) { if (lines[i].t <= cur + 0.15) ci = i; else break; }
    if (ci === syncLyrics._last) return;
    syncLyrics._last = ci;
    $$('#rp-lr-lines .lr-line').forEach((el, i) => {
      const d = Math.abs(i - ci);
      el.dataset.dist = Math.min(d, 4);
      if (i === ci) el.scrollIntoView({ block: 'center', behavior: 'smooth' });
    });
  }

  /* ---------- player bar ---------- */
  function dotScrub(id) {
    return `<div class="dot-scrub" id="${id}">${'<i></i>'.repeat(72)}</div>`;
  }
  function wakeSlider(id, n) {
    const v = Math.round(Player.S.volume * 100);
    const lit = Math.round(Player.S.volume * (n - 1));
    let bars = '';
    for (let i = 0; i < n; i++) bars += `<span class="wks-bar" data-on="${v > 0 && i <= lit ? 1 : 0}"></span>`;
    return `<div class="wks" id="${id}"><div class="wks-track" role="slider" tabindex="0" aria-label="Volume" style="width:${n * 7}px">${bars}</div><span class="wks-value">${v}</span></div>`;
  }
  function renderPlayerBar() {
    const pb = $('#playerbar');
    const t = Player.S.track;
    const ps = Player.S;
    pb.innerHTML = `
      <div class="pb-left">
        ${t ? artTag(t, 'art', 46) : '<div class="art" style="width:46px;height:46px"></div>'}
        <div style="min-width:0;flex:1"><div class="t">${t ? esc(t.title) : 'Nothing playing'}</div>
          <div class="a">${t ? esc(t.artist) : 'Search a song to begin'}</div>
          <div class="pb-strip ${ps.buffering || ps.loading ? 'on' : ''}" id="pb-strip">${ps.loading ? 'STARTING STREAM...' : ps.buffering ? 'BUFFERING...' : ''}</div></div>
        ${t ? `<button class="icon-btn ${S.liked.has(t.id) ? 'on' : ''}" data-like="${esc(t.id)}" title="Like">${S.liked.has(t.id) ? I.heartFill : I.heart}</button>` : ''}
      </div>
      <div class="pb-center">
        <div class="pb-controls">
          <button class="ctl-btn ${ps.shuffle ? 'on' : ''}" data-ctl="shuffle" title="Shuffle">${I.shuffle}</button>
          <button class="ctl-btn" data-ctl="prev" title="Previous">${I.prev}</button>
          <button class="play-btn" id="pb-play" data-ctl="play">${ps.playing ? I.pause : I.play}</button>
          <button class="ctl-btn" data-ctl="next" title="Next">${I.next}</button>
          <button class="ctl-btn ${ps.repeat !== 'off' ? 'on' : ''}" data-ctl="repeat" title="Repeat (${ps.repeat})">${I.repeat}</button>
        </div>
        <div class="pb-scrub">
          <span class="tm" id="pb-elapsed">00:00</span>
          ${dotScrub('pb-scrub-d')}
          <span class="tm" id="pb-total">${t ? fmt(t.duration) : '00:00'}</span>
        </div>
      </div>
      <div class="pb-right">
        <button class="icon-btn" id="pb-mini" title="Mini player">${I.mini}</button>
        <button class="icon-btn ${S.npOpen ? 'on' : ''}" id="pb-np" title="Now Playing">${I.expand}</button>
        <button class="icon-btn ${S.rightPanel === 'queue' ? 'on' : ''}" id="pb-queue" title="Queue (Q)">${I.queue}</button>
        <button class="icon-btn ${S.rightPanel === 'lyrics' ? 'on' : ''}" id="pb-lyrics" title="Lyrics (L)">${I.lyrics}</button>
        <div class="vol-wrap"><button class="icon-btn" title="Volume">${I.vol}</button>${wakeSlider('pb-vol', 14)}</div>
      </div>`;
    $('#pb-mini').onclick = () => { if (!Player.S.track) { toast('Play a song first'); return; } S.miniMode = true; renderAll(); };
    $('#pb-np').onclick = () => { if (!Player.S.track) { toast('Play a song first'); return; } S.npOpen = true; renderAll(); };
    $('#pb-queue').onclick = () => { S.rightPanel = S.rightPanel === 'queue' ? null : 'queue'; renderRightPanel(); renderPlayerBar(); };
    $('#pb-lyrics').onclick = () => { S.rightPanel = S.rightPanel === 'lyrics' ? null : 'lyrics'; renderRightPanel(); renderPlayerBar(); };
    $$('#playerbar [data-ctl]').forEach(b => b.onclick = () => {
      const c = b.dataset.ctl;
      if (c === 'play') Player.toggle();
      else if (c === 'next') Player.next(false);
      else if (c === 'prev') Player.prev();
      else if (c === 'shuffle') Player.toggleShuffle();
      else if (c === 'repeat') Player.cycleRepeat();
    });
    const scrub = $('#pb-scrub-d');
    if (scrub) scrub.addEventListener('click', e => {
      const r = scrub.getBoundingClientRect();
      Player.seek(clampN((e.clientX - r.left) / r.width, 0, 1));
    });
    const vol = $('#pb-vol .wks-track');
    if (vol) vol.addEventListener('click', e => {
      const r = vol.getBoundingClientRect();
      Player.setVolume(clampN((e.clientX - r.left) / r.width, 0, 1));
      renderPlayerBar();
    });
    bindLikes(pb);
  }
  function renderPlayerBarTick() {
    const { cur, dur } = Player.pos();
    updateScrub(cur, dur);
  }
  function updateScrub(cur, dur) {
    const el = $('#pb-scrub-d');
    if (!el) return;
    const f = dur > 0 ? clampN(cur / dur, 0, 1) : 0;
    const n = el.children.length;
    const head = Math.round(f * (n - 1));
    [...el.children].forEach((d, i) => {
      d.classList.toggle('played', i < head);
      d.classList.toggle('head', i === head && f > 0);
    });
    const pe = $('#pb-elapsed'), pt = $('#pb-total');
    if (pe) pe.textContent = fmt(cur);
    if (pt && dur > 0 && isFinite(dur)) pt.textContent = fmt(dur);
  }

  /* ---------- shared bindings ---------- */
  function bindLikes(root) {
    $$( (root === document ? '' : '') + '[data-like]').forEach(b => b.onclick = (e) => {
      e.stopPropagation();
      const id = b.dataset.like;
      const t = trackFrom(id);
      if (!t) return;
      if (S.liked.has(id)) { S.liked.delete(id); toast('Removed from Liked Songs'); }
      else { S.liked.set(id, t); toast('Added to Liked Songs'); }
      persistLiked();
      renderMain(); renderRightPanel(); renderPlayerBar();
    });
  }
  function bindMain() {
    $$('#main [data-play]').forEach(row => row.addEventListener('click', (e) => {
      if (e.target.closest('[data-like]')) return;
      const id = row.dataset.play;
      const t = trackFrom(id);
      if (!t) return;
      /* clicking a result queues the visible list from that song onward */
      const list = S.route === 'search' && S.ytResults.some(x => x.id === id) ? S.ytResults :
        S.route === 'liked' ? [...S.liked.values()] :
        S.quick.some(x => x.id === id) ? S.quick : [t];
      Player.setQueue(list, Math.max(list.findIndex(x => x.id === id), 0));
    }));
    $$('#main [data-req]').forEach(b => b.onclick = () => {
      S.searchQuery = b.dataset.req; go('search');
    });
    const pa = $('#play-all');
    if (pa) pa.onclick = () => { if (S.ytResults.length) Player.setQueue(S.ytResults, 0); };
    const lp = $('#liked-play');
    if (lp) lp.onclick = () => { const items = [...S.liked.values()]; if (items.length) Player.setQueue(items, 0); };
    const dl = $('#main [data-nav-liked]');
    if (dl) dl.onclick = () => go('liked');
    const gs = $('#home-go-search');
    if (gs) gs.onclick = () => { go('search'); const i = $('#gs-input'); if (i) i.focus(); };
    const hr = $('#home-resume');
    if (hr) hr.onclick = (e) => { e.stopPropagation(); Player.toggle(); };
    $$('#main [data-theme-pick]').forEach(b => b.onclick = () => { S.theme = b.dataset.themePick; store.set('bf_theme', S.theme); applyTheme(); renderMain(); });
    $$('#main [data-xf]').forEach(b => b.onclick = () => { Player.setXf(+b.dataset.xf); renderMain(); });
    const sap = $('#set-autoplay');
    if (sap) sap.onclick = () => { Player.toggleAutoplay(); toast('Autoplay ' + (Player.S.autoplay ? 'on - similar songs will follow' : 'off')); renderMain(); };
    bindLikes(document);
  }

  /* ---------- mini player ---------- */
  function renderMini() {
    const mp = $('#miniplayer');
    if (!mp) return;
    const t = Player.S.track;
    if (!S.miniMode || !t) { mp.classList.add('hidden'); return; }
    mp.classList.remove('hidden');
    mp.innerHTML = `
      <div class="mpw-box glass">
        <div class="mpw-art" data-mini-expand style="background-image:url('${esc(t.thumb || YTNet.thumb(t.id))}')"></div>
        <div class="mpw-info" data-mini-expand>
          <div class="mpw-title">${esc(t.title)}</div>
          <div class="mpw-artist">${esc(t.artist)}</div>
          <div class="mpw-rail"><div class="mpw-run" id="mpw-run"></div></div>
        </div>
        <div class="mpw-ops">
          <button class="icon-btn" data-mctl="prev" title="Previous">${I.prev}</button>
          <button class="icon-btn mpw-play" data-mctl="play" title="Play / pause">${Player.S.playing ? I.pause : I.play}</button>
          <button class="icon-btn" data-mctl="next" title="Next">${I.next}</button>
        </div>
        <div class="mpw-side">
          <button class="icon-btn" data-mctl="expand" title="Now Playing screen">${I.expand}</button>
          <button class="icon-btn mpw-restore" data-mctl="close" title="Back to full player">${I.up}</button>
        </div>
      </div>`;
    $$('#miniplayer [data-mctl]').forEach(b => b.onclick = (e) => {
      e.stopPropagation();
      const c = b.dataset.mctl;
      if (c === 'play') Player.toggle();
      else if (c === 'next') Player.next(false);
      else if (c === 'prev') Player.prev();
      else if (c === 'expand') { S.miniMode = false; S.npOpen = true; renderAll(); }
      else if (c === 'close') { S.miniMode = false; renderAll(); }
    });
    $$('#miniplayer [data-mini-expand]').forEach(el => el.onclick = () => { S.miniMode = false; S.npOpen = true; renderAll(); });
    tickMini();
  }
  function tickMini() {
    if (!S.miniMode) return;
    const run = $('#mpw-run');
    if (!run) return;
    const { cur, dur } = Player.pos();
    run.style.width = (dur > 0 ? clampN(cur / dur, 0, 1) * 100 : 0) + '%';
  }

  /* ---------- Now Playing ---------- */
  function renderNP() {
    const np = $('#nowplaying');
    if (!np) return;
    const t = Player.S.track;
    if (!S.npOpen || !t) { np.classList.add('hidden'); return; }
    np.classList.remove('hidden');
    const ps = Player.S;
    const q = ps.queue, qi = ps.qIndex;
    const nextRows = q.map((tr, i) => ({ tr, i })).filter(x => x.i > qi).slice(0, 30).map(x => `
      <div class="rp-row" data-npq="${x.i}">
        <span class="idx">${String(x.i + 1).padStart(2, '0')}</span>
        <div class="info"><div class="t">${esc(x.tr.title)}</div><div class="a">${esc(x.tr.artist)}</div></div>
        <span class="dur">${fmt(x.tr.duration)}</span>
      </div>`).join('');
    np.innerHTML = `
      <button class="icon-btn np-close" id="np-close" title="Back">${I.back}</button>
      <div class="np-grid">
        <section class="np-left">
          <div class="rp-tabs"><div class="seg" style="width:100%">
            <button class="${S.npTab === 'lyrics' ? 'active' : ''}" data-nptab="lyrics" style="flex:1">LYRICS</button>
            <button class="${S.npTab === 'queue' ? 'active' : ''}" data-nptab="queue" style="flex:1">QUEUE</button>
          </div></div>
          ${S.npTab === 'queue' ? `
            <div class="np-toggles">
              <button class="pill-btn ${ps.shuffle ? 'solid' : ''}" data-npt="shuffle">${I.shuffle} SHUFFLE</button>
              <button class="pill-btn ${ps.repeat === 'one' ? 'solid' : ''}" data-npt="repeatone">${I.repeat} REPEAT ONE</button>
              <button class="pill-btn ${ps.autoplay ? 'solid' : ''}" data-npt="autoplay">AUTOPLAY</button>
            </div>
            <div class="microlabel" style="margin:10px 2px 6px">NOW: ${esc(t.title)}</div>
            <div class="microlabel" style="margin:4px 2px 6px">NEXT UP // ${Math.max(q.length - qi - 1, 0)}</div>
            <div class="rp-list np-list">${nextRows || '<div class="empty-state" style="padding:24px">Queue is empty - turn on Autoplay</div>'}</div>
          ` : loffCtl() + `<div class="np-lyrics" id="np-lr-lines"></div>`}
        </section>
        <section class="np-right">
          <div class="np-artwrap"><img class="np-art" src="${esc(t.thumb || YTNet.thumb(t.id))}" alt=""></div>
          <div class="np-title">${esc(t.title)}</div>
          <div class="np-artist">${esc(t.artist)}</div>
          <div class="np-prog"><span class="tm" id="np-elapsed">00:00</span><div class="np-rail"><div class="np-run" id="np-run"></div></div><span class="tm" id="np-total">${fmt(t.duration)}</span></div>
          <div class="np-controls">
            <button class="ctl-btn" data-npctl="prev" title="Previous">${I.prev}</button>
            <button class="play-btn" data-npctl="play" title="Play / pause">${ps.playing ? I.pause : I.play}</button>
            <button class="ctl-btn" data-npctl="next" title="Next">${I.next}</button>
            <button class="ctl-btn ${ps.muted ? 'on' : ''}" data-npctl="mute" title="Mute">${ps.muted ? I.mute : I.vol}</button>
          </div>
        </section>
      </div>
      <button class="pill-btn solid np-full" id="np-full">${I.full} FULL SCREEN</button>`;
    $('#np-close').onclick = () => { S.npOpen = false; renderAll(); };
    $('#np-full').onclick = () => openKaraoke();
    $$('#nowplaying [data-nptab]').forEach(b => b.onclick = () => { S.npTab = b.dataset.nptab; renderNP(); renderNPLyrics(); });
    $$('#nowplaying [data-npq]').forEach(b => b.onclick = () => Player.jump(+b.dataset.npq));
    $$('#nowplaying [data-npctl]').forEach(b => b.onclick = () => {
      const c = b.dataset.npctl;
      if (c === 'play') Player.toggle();
      else if (c === 'next') Player.next(false);
      else if (c === 'prev') Player.prev();
      else if (c === 'mute') Player.toggleMute();
    });
    $$('#nowplaying [data-npt]').forEach(b => b.onclick = () => {
      const c = b.dataset.npt;
      if (c === 'shuffle') { Player.toggleShuffle(); toast('Shuffle ' + (Player.S.shuffle ? 'on' : 'off')); }
      else if (c === 'repeatone') { Player.setRepeatOne(Player.S.repeat !== 'one'); toast(Player.S.repeat === 'one' ? 'Repeating this song' : 'Repeat off'); }
      else if (c === 'autoplay') { Player.toggleAutoplay(); toast('Autoplay ' + (Player.S.autoplay ? 'on - similar songs will follow' : 'off')); }
    });
    bindLoff();
    renderNPLyrics();
    tickNP();
  }
  function renderNPLyrics() {
    const box = $('#np-lr-lines');
    if (!box) return;
    const t = Player.S.track;
    if (!t) { box.innerHTML = '<div class="empty-state" style="padding:30px">Play a song for lyrics</div>'; return; }
    if (!S.lyrics) { box.innerHTML = '<div class="empty-state" style="padding:30px">Looking for lyrics...</div>'; return; }
    if (S.lyrics.synced && S.lyrics.synced.length) {
      box.innerHTML = S.lyrics.synced.map((l, i) => `<div class="lr-line" data-lt="${l.t}" data-li="${i}">${esc(l.text) || '\u00b7'}</div>`).join('');
    } else if (S.lyrics.plain) {
      box.innerHTML = S.lyrics.plain.split('\n').map(x => `<div class="lr-line" data-dist="2">${esc(x)}</div>`).join('');
    } else {
      box.innerHTML = '<div class="empty-state" style="padding:30px">No lyrics found for this one</div>';
    }
  }
  function tickNP(cur, dur) {
    if (!S.npOpen) return;
    if (cur == null) { const p = Player.pos(); cur = p.cur; dur = p.dur; }
    const lcur = cur - (S.lyrOffset || 0);
    const run = $('#np-run');
    if (run) run.style.width = (dur > 0 ? clampN(cur / dur, 0, 1) * 100 : 0) + '%';
    const pe = $('#np-elapsed'), pt = $('#np-total');
    if (pe) pe.textContent = fmt(cur);
    if (pt && dur > 0 && isFinite(dur)) pt.textContent = fmt(dur);
    const box = $('#np-lr-lines');
    if (box && S.lyrics && S.lyrics.synced) {
      const lines = S.lyrics.synced;
      let ci = -1;
      for (let i = 0; i < lines.length; i++) { if (lines[i].t <= lcur + 0.15) ci = i; else break; }
      if (ci !== tickNP._last) {
        tickNP._last = ci;
        $$('#np-lr-lines .lr-line').forEach((el, i) => {
          el.dataset.dist = Math.min(Math.abs(i - ci), 4);
          if (i === ci) el.scrollIntoView({ block: 'center', behavior: 'smooth' });
        });
      }
    }
  }

  /* ---------- karaoke full screen ---------- */
  /* krData: [{t, endT, text, words:[{t, endT, text}]}] built from LRCLIB word
     sync when available, else per-word interpolation inside each synced line
     (approx flag shown honestly in the corner). */
  let krData = null, krApprox = false, krKey = '';
  function buildKrData() {
    const t = Player.S.track;
    const key = t ? t.id + '|' + S.lyricsKey : '';
    if (key === krKey && krData) return;
    krKey = key; krData = null; krApprox = false;
    if (!t || !S.lyrics) return;
    if (S.lyrics.words && S.lyrics.words.length) {
      krData = S.lyrics.words.map(l => ({
        t: l.t, endT: l.endT, text: l.text,
        words: l.words.map((w, i) => ({ t: w.t, endT: (l.words[i + 1] ? l.words[i + 1].t : l.endT), text: w.text }))
      }));
      return;
    }
    if (S.lyrics.synced && S.lyrics.synced.length) {
      const ls = S.lyrics.synced;
      krApprox = true;
      krData = ls.map((l, i) => {
        const endT = ls[i + 1] ? ls[i + 1].t : l.t + 4;
        const ws = l.text.split(/\s+/).filter(Boolean);
        const span = Math.max(endT - l.t, 0.8) * 0.92;
        return { t: l.t, endT, text: l.text, words: ws.map((w, j) => ({ t: l.t + span * j / ws.length, endT: l.t + span * (j + 1) / ws.length, text: w + ' ' })) };
      }).filter(l => l.words.length);
    }
  }
  function openKaraoke() {
    if (!Player.S.track) { toast('Play a song first'); return; }
    S.krOpen = true; renderAll();
    const el = $('#karaoke');
    if (el && el.requestFullscreen) el.requestFullscreen().catch(() => {});
  }
  function closeKaraoke() {
    S.krOpen = false;
    if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
    renderAll();
  }
  function renderKaraoke() {
    const kr = $('#karaoke');
    if (!kr) return;
    const t = Player.S.track;
    if (!S.krOpen || !t) { kr.classList.add('hidden'); return; }
    kr.classList.remove('hidden');
    buildKrData();
    const artUrl = t.thumb || YTNet.thumb(t.id);
    kr.innerHTML = `
      <div class="kr-bg" style="background-image:url('${esc(artUrl)}')"></div>
      <div class="kr-shade"></div>
      <div class="kr-top">
        <img class="kr-art" src="${esc(artUrl)}" alt="">
        <div class="kr-meta"><div class="kr-title">${esc(t.title)}</div><div class="kr-artist">${esc(t.artist)}</div></div>
        <div style="flex:1"></div>
        ${krApprox ? '<div class="kr-note">word timing estimated</div>' : ''}
        <button class="icon-btn" id="kr-close" title="Exit full screen">&times;</button>
      </div>
      <div class="kr-stage" id="kr-stage">
        ${krData && krData.length ? `
          <div class="kr-line kr-cur" id="kr-cur"></div>
          <div class="kr-line kr-next" id="kr-next"></div>
        ` : `
          <div class="kr-nolyr">
            <img src="${esc(artUrl)}" alt="">
            <div>${S.lyrics && S.lyrics.plain ? 'Synced lyrics not available for this song' : (S.lyrics ? 'No lyrics found for this one' : 'Looking for lyrics...')}</div>
          </div>`}
      </div>
      <div class="kr-bottom">
        <span class="tm" id="kr-elapsed">00:00</span>
        <button class="ctl-btn" data-kctl="prev">${I.prev}</button>
        <button class="play-btn" data-kctl="play">${Player.S.playing ? I.pause : I.play}</button>
        <button class="ctl-btn" data-kctl="next">${I.next}</button>
        <span class="tm" id="kr-total">${fmt(t.duration)}</span>
      </div>`;
    $('#kr-close').onclick = () => closeKaraoke();
    $$('#karaoke [data-kctl]').forEach(b => b.onclick = () => {
      const c = b.dataset.kctl;
      if (c === 'play') Player.toggle();
      else if (c === 'next') Player.next(false);
      else if (c === 'prev') Player.prev();
    });
    tickKaraoke();
  }
  let krLine = -2;
  function tickKaraoke(cur, dur) {
    if (!S.krOpen) { krLine = -2; return; }
    if (cur == null) { const p = Player.pos(); cur = p.cur; dur = p.dur; }
    const lcur = cur - (S.lyrOffset || 0);
    const pe = $('#kr-elapsed'), pt = $('#kr-total');
    if (pe) pe.textContent = fmt(cur);
    if (pt && dur > 0 && isFinite(dur)) pt.textContent = fmt(dur);
    if (!krData || !krData.length) return;
    let ci = -1;
    for (let i = 0; i < krData.length; i++) { if (krData[i].t <= lcur + 0.1) ci = i; else break; }
    const curEl = $('#kr-cur'), nextEl = $('#kr-next');
    if (!curEl) return;
    if (ci !== krLine) {
      krLine = ci;
      if (ci < 0) {
        curEl.innerHTML = '<span class="kr-w">...</span>';
        nextEl.textContent = krData[0] ? krData[0].text : '';
      } else {
        curEl.innerHTML = krData[ci].words.map((w, j) => `<span class="kr-w" data-wt="${w.t}">${esc(w.text)}</span>`).join('');
        nextEl.textContent = krData[ci + 1] ? krData[ci + 1].text : '';
      }
    }
    if (ci >= 0) {
      const ws = curEl.children;
      for (let j = 0; j < ws.length; j++) {
        const wt = +ws[j].dataset.wt;
        const nt = j + 1 < ws.length ? +ws[j + 1].dataset.wt : krData[ci].endT;
        ws[j].classList.toggle('sung', lcur >= wt);
        ws[j].classList.toggle('now', lcur >= wt && lcur < nt);
      }
    }
  }
  document.addEventListener('fullscreenchange', () => {
    if (!document.fullscreenElement && S.krOpen) { S.krOpen = false; renderAll(); }
  });

  /* ---------- engine wiring ---------- */
  Player.on('state', () => { renderPlayerBar(); tickMini(); tickNP(); tickKaraoke(); });
  Player.on('track', (t) => { loadLyrics(t); renderMain(); renderRightPanel(); renderPlayerBar(); renderMini(); renderNP(); renderKaraoke(); });
  Player.on('queue', () => { renderRightPanel(); renderNP(); });
  Player.on('blocked', () => { renderMain(); renderRightPanel(); renderNP(); });
  Player.on('log', (m) => { S.skipLog.push(m); if (S.skipLog.length > 40) S.skipLog.shift(); if (S.route === 'settings') renderMain(); });
  Player.on('tick', (cur, dur) => { updateScrub(cur, dur); syncLyrics(cur); tickMini(); tickNP(cur, dur); tickKaraoke(cur, dur); });

  document.addEventListener('keydown', (e) => {
    if (e.target && (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA')) {
      if (e.key !== 'Escape') return;
      e.target.blur(); return;
    }
    if (e.key === 'Escape') {
      /* layered way back: karaoke -> Now Playing -> mini player -> full app */
      if (S.krOpen) closeKaraoke();
      else if (S.npOpen) { S.npOpen = false; renderAll(); }
      else if (S.miniMode) { S.miniMode = false; renderAll(); }
      return;
    }
    if (e.code === 'Space') { e.preventDefault(); Player.toggle(); }
    else if (e.key === 'ArrowRight' && e.shiftKey) Player.next(false);
    else if (e.key === 'ArrowLeft' && e.shiftKey) Player.prev();
    else if (e.key === 'q' || e.key === 'Q') { S.rightPanel = S.rightPanel === 'queue' ? null : 'queue'; renderRightPanel(); renderPlayerBar(); }
    else if (e.key === 'l' || e.key === 'L') { S.rightPanel = S.rightPanel === 'lyrics' ? null : 'lyrics'; renderRightPanel(); renderPlayerBar(); }
    else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); const i = $('#gs-input'); if (i) i.focus(); }
  });

  /* ---------- boot ---------- */
  applyTheme();
  renderAll();
  loadQuick();
  const mc = document.getElementById('yt-mini-close');
  if (mc) mc.onclick = () => { Player.hideMini(); toast('Video hidden - music keeps playing'); };
})();
