/* Beatify Web - player engine v2.
   Playback uses the official YouTube IFrame Player API: two hidden-ish deck
   players in a floating mini video card, so a crossfade can ramp one song out
   while the next ramps in. Works in any browser with no install and no CORS
   problems. Videos whose labels disable embedding (player error 101/150) are
   skipped with a clear note. */
const Player = (() => {
  const S = {
    track: null, queue: [], qIndex: -1,
    playing: false, volume: +(localStorage.getItem('bf_vol') ?? 0.8),
    xfSecs: +(localStorage.getItem('bf_xf') ?? 4),
    repeat: localStorage.getItem('bf_repeat') || 'off',
    shuffle: localStorage.getItem('bf_shuffle') === '1',
    fading: false, buffering: false, loading: false
  };

  const listeners = {};
  function on(ev, fn) { (listeners[ev] = listeners[ev] || []).push(fn); }
  function emit(ev, a, b) { (listeners[ev] || []).forEach(f => f(a, b)); }
  function toast(m) { if (window.BeatifyUI && BeatifyUI.toast) BeatifyUI.toast(m); }

  /* ---- YT API boot ---- */
  let apiReady = null;
  function loadApi() {
    if (apiReady) return apiReady;
    apiReady = new Promise(res => {
      const tag = document.createElement('script');
      tag.src = 'https://www.youtube.com/iframe_api';
      document.head.appendChild(tag);
      window.onYouTubeIframeAPIReady = () => res();
    });
    return apiReady;
  }

  const decks = { a: null, b: null };   /* YT.Player instances */
  let activeKey = 'a';
  let playToken = 0, watchdog = 0, fadeRaf = 0, lastPos = 0, errCount = 0;

  function makeDeck(key) {
    return new Promise(res => {
      const p = new YT.Player('yt-deck-' + key, {
        width: 304, height: 171,
        playerVars: { autoplay: 0, controls: 0, rel: 0, playsinline: 1, disablekb: 1, fs: 0 },
        events: {
          onReady: () => { p.setVolume(Math.round(S.volume * 100)); res(p); },
          onStateChange: e => onState(key, e.data),
          onError: e => onPlayerError(key, e.data)
        }
      });
    });
  }
  async function ensureDecks() {
    await loadApi();
    if (!decks.a) decks.a = await makeDeck('a');
    if (!decks.b) decks.b = await makeDeck('b');
  }
  const active = () => decks[activeKey];
  const standby = () => decks[activeKey === 'a' ? 'b' : 'a'];

  function onState(key, st) {
    if (key !== activeKey) return;
    /* -1 unstarted, 0 ended, 1 playing, 2 paused, 3 buffering, 5 cued */
    if (st === 1) { S.playing = true; S.buffering = false; S.loading = false; emit('state'); }
    else if (st === 3) { S.buffering = true; emit('state'); }
    else if (st === 2 && !S.fading) { S.playing = false; emit('state'); }
    else if (st === 0 && !S.fading) handleEnded();
  }

  async function playTrack(t, startAt) {
    const tok = ++playToken;
    clearTimeout(watchdog);
    cancelAnimationFrame(fadeRaf); S.fading = false;
    errCount = 0; lastPos = startAt || 0;
    S.track = t; S.loading = true; S.buffering = false;
    emit('track', t); emit('state');
    showMini(true);
    await ensureDecks();
    if (tok !== playToken) return;
    const stb = standby();
    try { stb.stopVideo(); } catch (e) {}
    const el = active();
    el.setVolume(Math.round(S.volume * 100));
    el.loadVideoById({ videoId: t.id, startSeconds: startAt || 0 });
    markMiniActive();
    /* watchdog: a song that never starts in 30s gets skipped; once playing it
       is never watchdog-skipped, stalls just buffer */
    watchdog = setTimeout(() => {
      if (tok !== playToken || S.fading) return;
      try {
        if (el.getPlayerState() !== 1 && el.getCurrentTime() < 0.5) skipFor('stream did not start in 30s');
      } catch (e) {}
    }, 30000);
    mediaSession(t);
  }

  function onPlayerError(key, code) {
    if (key !== activeKey || S.fading) return;
    /* 100 gone, 101/150 embedding disabled by the label, 5 player error */
    if (code === 101 || code === 150) {
      toast('This video is not playable in the browser, skipping');
      emit('log', 'embed-disabled ' + (S.track && S.track.id));
      next(true);
    } else if (code === 5 && errCount++ < 2) {
      const t = S.track, p = lastPos;
      setTimeout(() => { if (t) playTrack(t, p); }, 1200);
    } else {
      skipFor('player error ' + code);
    }
  }
  function skipFor(why) {
    emit('log', 'skip: ' + why);
    toast('Skipped: ' + (S.track ? S.track.title : ''));
    next(true);
  }

  function nextIndex() {
    if (!S.queue.length) return -1;
    if (S.shuffle) { if (S.queue.length < 2) return -1; let n; do { n = Math.floor(Math.random() * S.queue.length); } while (n === S.qIndex); return n; }
    if (S.qIndex + 1 < S.queue.length) return S.qIndex + 1;
    return S.repeat === 'all' ? 0 : -1;
  }
  function next(auto) {
    const ni = nextIndex();
    if (ni < 0) { if (auto) { pauseAll(); S.playing = false; emit('state'); } return; }
    S.qIndex = ni;
    emit('queue');
    playTrack(S.queue[ni], 0);
  }
  function prev() {
    const el = active();
    try { if (el && el.getCurrentTime() > 4) { el.seekTo(0, true); return; } } catch (e) {}
    if (S.qIndex > 0) { S.qIndex--; emit('queue'); playTrack(S.queue[S.qIndex], 0); }
    else if (el) el.seekTo(0, true);
  }
  function toggle() {
    const el = active();
    if (!S.track || !el) return;
    try {
      const st = el.getPlayerState();
      if (st === 1) { el.pauseVideo(); S.playing = false; }
      else { el.playVideo(); S.playing = true; }
    } catch (e) {}
    emit('state');
  }
  function setQueue(tracks, index) {
    S.queue = tracks.slice();
    S.qIndex = index;
    emit('queue');
    if (index >= 0) playTrack(S.queue[index], 0);
  }
  function jump(i) { if (i >= 0 && i < S.queue.length) { S.qIndex = i; emit('queue'); playTrack(S.queue[i], 0); } }
  function pauseAll() { ['a', 'b'].forEach(k => { try { decks[k] && decks[k].pauseVideo(); } catch (e) {} }); }

  /* ---- crossfade: volume ramps between the two decks ---- */
  function startFade() {
    const ni = nextIndex();
    if (ni < 0 || S.fading) return;
    const nt = S.queue[ni];
    S.fading = true;
    const out = active(), inn = standby();
    const dur = S.xfSecs * 1000, t0 = performance.now();
    try {
      inn.setVolume(0);
      inn.loadVideoById(nt.id);
    } catch (e) { S.fading = false; return; }
    const step = (now) => {
      const p = Math.min((now - t0) / dur, 1);
      /* wait for the incoming deck to actually play before fading in */
      try {
        const st = inn.getPlayerState();
        if (st !== 1 && p < 0.9) { fadeRaf = requestAnimationFrame(step); return; }
        inn.setVolume(Math.round(Math.sin(p * Math.PI / 2) * S.volume * 100));
        out.setVolume(Math.round(Math.cos(p * Math.PI / 2) * S.volume * 100));
      } catch (e) {}
      if (p < 1) { fadeRaf = requestAnimationFrame(step); return; }
      try { out.stopVideo(); out.setVolume(Math.round(S.volume * 100)); } catch (e) {}
      activeKey = activeKey === 'a' ? 'b' : 'a';
      S.qIndex = ni; S.track = nt; S.playing = true; S.fading = false;
      errCount = 0; lastPos = 0;
      markMiniActive();
      emit('queue'); emit('track', nt); emit('state');
      mediaSession(nt);
    };
    fadeRaf = requestAnimationFrame(step);
  }
  function handleEnded() {
    if (S.repeat === 'one') { try { active().seekTo(0, true); active().playVideo(); } catch (e) {} return; }
    next(true);
  }

  /* ---- position tracking + fade trigger ---- */
  function pos() {
    const el = active();
    if (!el || !S.track) return { cur: 0, dur: S.track ? S.track.duration : 0 };
    let cur = 0, dur = 0;
    try { cur = el.getCurrentTime() || 0; dur = el.getDuration() || 0; } catch (e) {}
    return { cur, dur: dur || S.track.duration || 0 };
  }
  function tick() {
    const { cur, dur } = pos();
    if (S.track && S.playing) lastPos = cur;
    emit('tick', cur, dur);
    if (S.track && !S.loading && !S.fading && dur > 0) {
      const left = dur - cur;
      if (S.xfSecs > 0 && left <= S.xfSecs && left > 0.2 && nextIndex() >= 0) startFade();
    }
  }
  setInterval(tick, 250);

  function setVolume(f) {
    S.volume = Math.min(Math.max(f, 0), 1);
    try { const el = active(); if (el && !S.fading) el.setVolume(Math.round(S.volume * 100)); } catch (e) {}
    try { localStorage.setItem('bf_vol', S.volume); } catch (e) {}
    emit('state');
  }
  function setXf(s) { S.xfSecs = s; try { localStorage.setItem('bf_xf', s); } catch (e) {} }
  function cycleRepeat() { S.repeat = S.repeat === 'off' ? 'all' : S.repeat === 'all' ? 'one' : 'off'; try { localStorage.setItem('bf_repeat', S.repeat); } catch (e) {} emit('state'); }
  function toggleShuffle() { S.shuffle = !S.shuffle; try { localStorage.setItem('bf_shuffle', S.shuffle ? '1' : '0'); } catch (e) {} emit('state'); }
  function seek(frac) { const el = active(); const { dur } = pos(); if (el && dur > 0) { try { el.seekTo(frac * dur, true); } catch (e) {} } }

  /* ---- mini video card ---- */
  function showMini(v) {
    const m = document.getElementById('yt-mini');
    if (m) m.classList.toggle('hidden', !v);
  }
  function markMiniActive() {
    const m = document.getElementById('yt-mini');
    if (!m) return;
    m.dataset.active = activeKey;
  }

  function mediaSession(t) {
    if (!('mediaSession' in navigator)) return;
    try {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: t.title, artist: t.artist, album: 'Beatify Web',
        artwork: [{ src: t.thumb, sizes: '480x360', type: 'image/jpeg' }]
      });
      navigator.mediaSession.setActionHandler('play', toggle);
      navigator.mediaSession.setActionHandler('pause', toggle);
      navigator.mediaSession.setActionHandler('nexttrack', () => next(false));
      navigator.mediaSession.setActionHandler('previoustrack', prev);
    } catch (e) {}
  }

  return { S, on, current: () => S.track, playTrack, setQueue, next, prev, toggle, jump, pauseAll, setVolume, setXf, cycleRepeat, toggleShuffle, seek, pos, hideMini: () => showMini(false), showMini: () => { if (S.track) showMini(true); } };
})();
