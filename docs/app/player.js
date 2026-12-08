/* Beatify Web - player engine v3.
   Playback uses the official YouTube IFrame Player API: two deck players in a
   floating mini video card, so a crossfade can ramp one song out while the
   next ramps in. Videos whose labels disable embedding (player error 101/150)
   and dead/private videos (100) are remembered and hidden from future lists.
   Every skip says why - toast + session log. Autoplay appends similar songs
   (search-based) when the queue runs out. */
const Player = (() => {
  const S = {
    track: null, queue: [], qIndex: -1,
    playing: false, volume: +(localStorage.getItem('bf_vol') ?? 0.8),
    muted: localStorage.getItem('bf_muted') === '1',
    xfSecs: +(localStorage.getItem('bf_xf') ?? 4),
    repeat: localStorage.getItem('bf_repeat') || 'off',
    shuffle: localStorage.getItem('bf_shuffle') === '1',
    autoplay: localStorage.getItem('bf_autoplay') !== '0',
    fading: false, buffering: false, loading: false,
    blocked: new Set(JSON.parse(localStorage.getItem('bf_blocked') || '[]')),
    history: new Set()
  };

  const listeners = {};
  function on(ev, fn) { (listeners[ev] = listeners[ev] || []).push(fn); }
  function emit(ev, a, b) { (listeners[ev] || []).forEach(f => f(a, b)); }
  function toast(m) { if (window.BeatifyUI && BeatifyUI.toast) BeatifyUI.toast(m); }
  function log(msg) { emit('log', msg); }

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

  const decks = { a: null, b: null };
  let activeKey = 'a';
  let playToken = 0, watchdog = 0, watchdog2 = 0, fadeRaf = 0, lastPos = 0, errCount = 0;
  let fadeNi = -1, refilling = false, autoStop = false;

  function makeDeck(key) {
    return new Promise(res => {
      const p = new YT.Player('yt-deck-' + key, {
        width: 304, height: 171,
        playerVars: { autoplay: 0, controls: 0, rel: 0, playsinline: 1, disablekb: 1, fs: 0 },
        events: {
          onReady: () => { p.setVolume(Math.round(S.volume * 100)); if (S.muted) p.mute(); res(p); },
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

  function errName(code) {
    if (code === 101 || code === 150) return 'blocked by the label for browser embeds';
    if (code === 100) return 'video unavailable or private';
    if (code === 5) return 'player error';
    return 'player error ' + code;
  }

  function blockSong(t, reason) {
    if (!t) return;
    S.blocked.add(t.id);
    try { localStorage.setItem('bf_blocked', JSON.stringify([...S.blocked].slice(-300))); } catch (e) {}
    toast('Skipped "' + shorten(t.title) + '": ' + reason);
    log('SKIP  ' + t.title + '  [' + reason + ']');
    emit('blocked');
  }
  function shorten(s) { s = String(s || ''); return s.length > 38 ? s.slice(0, 36) + '...' : s; }

  async function playTrack(t, startAt) {
    const tok = ++playToken;
    clearTimeout(watchdog); clearTimeout(watchdog2);
    cancelAnimationFrame(fadeRaf); S.fading = false;
    errCount = 0; lastPos = startAt || 0;
    S.track = t; S.loading = true; S.buffering = false;
    S.history.add(t.id); if (S.history.size > 600) S.history.delete(S.history.values().next().value);
    emit('track', t); emit('state');
    showMini(true);
    await ensureDecks();
    if (tok !== playToken) return;
    const stb = standby();
    try { stb.stopVideo(); } catch (e) {}
    const el = active();
    el.setVolume(Math.round(S.volume * 100));
    if (S.muted) el.mute(); else el.unMute();
    el.loadVideoById({ videoId: t.id, startSeconds: startAt || 0 });
    markMiniActive();
    /* patience: retry once at 20s, skip only if it never started by 45s */
    watchdog = setTimeout(() => {
      if (tok !== playToken || S.fading) return;
      try {
        if (el.getPlayerState() !== 1 && el.getCurrentTime() < 0.5) {
          log('RETRY  ' + t.title + '  [still loading after 20s]');
          toast('Still loading, retrying...');
          el.loadVideoById({ videoId: t.id, startSeconds: startAt || 0 });
          watchdog2 = setTimeout(() => {
            if (tok !== playToken || S.fading) return;
            try {
              if (el.getPlayerState() !== 1 && el.getCurrentTime() < 0.5) skipFor('stream never started (45s), maybe a bad video', false);
            } catch (e) {}
          }, 25000);
        }
      } catch (e) {}
    }, 20000);
    mediaSession(t);
  }

  function onPlayerError(key, code) {
    const reason = errName(code);
    /* error on the standby deck while a crossfade is loading into it: the
       upcoming song is bad - drop it and fade into the next candidate */
    if (key !== activeKey) {
      if (S.fading && fadeNi >= 0 && S.queue[fadeNi]) {
        const failed = S.queue[fadeNi];
        blockSong(failed, reason);
        cancelAnimationFrame(fadeRaf); S.fading = false;
        try { standby().stopVideo(); active().setVolume(Math.round(S.volume * 100)); } catch (e) {}
        const ni = nextIndex();
        if (ni >= 0) {
          const left = pos().dur - pos().cur;
          if (left > 0.5) startFadeTo(ni);
        }
      }
      return;
    }
    if (S.fading) return;
    if (code === 5 && errCount++ < 2) {
      log('RETRY  ' + (S.track && S.track.title) + '  [player error, retrying]');
      const t = S.track, p = lastPos;
      setTimeout(() => { if (t) playTrack(t, p); }, 1200);
      return;
    }
    skipFor(reason, true);
  }
  function skipFor(why, permanent) {
    const t = S.track;
    if (permanent && t) blockSong(t, why);
    else { toast('Skipped "' + shorten(t && t.title) + '": ' + why); log('SKIP  ' + (t && t.title) + '  [' + why + ']'); }
    next(true);
  }

  function playableAt(i) { const t = S.queue[i]; return t && !S.blocked.has(t.id); }
  function nextIndex() {
    if (!S.queue.length) return -1;
    if (S.shuffle) {
      const cand = S.queue.map((t, i) => i).filter(i => i !== S.qIndex && playableAt(i));
      if (!cand.length) return -1;
      return cand[Math.floor(Math.random() * cand.length)];
    }
    for (let i = S.qIndex + 1; i < S.queue.length; i++) if (playableAt(i)) return i;
    if (S.repeat === 'all') { for (let i = 0; i <= S.qIndex && i < S.queue.length; i++) if (playableAt(i)) return i; }
    return -1;
  }
  function next(auto) {
    const ni = nextIndex();
    if (ni < 0) {
      if (auto && S.autoplay && !autoStop && S.track) { autoplayRefill(true); return; }
      if (auto) { pauseAll(); S.playing = false; emit('state'); }
      return;
    }
    S.qIndex = ni;
    emit('queue');
    playTrack(S.queue[ni], 0);
  }
  function prev() {
    const el = active();
    try { if (el && el.getCurrentTime() > 4) { el.seekTo(0, true); return; } } catch (e) {}
    for (let i = S.qIndex - 1; i >= 0; i--) {
      if (playableAt(i)) { S.qIndex = i; emit('queue'); playTrack(S.queue[i], 0); return; }
    }
    if (el) el.seekTo(0, true);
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
    autoStop = false;
    emit('queue');
    if (index >= 0) playTrack(S.queue[index], 0);
  }
  function jump(i) { if (i >= 0 && i < S.queue.length) { autoStop = false; S.qIndex = i; emit('queue'); playTrack(S.queue[i], 0); } }
  function pauseAll() { ['a', 'b'].forEach(k => { try { decks[k] && decks[k].pauseVideo(); } catch (e) {} }); }

  /* ---- autoplay: keep the music going with similar songs ---- */
  async function autoplayRefill(playAfter) {
    if (refilling || !S.track) { if (playAfter) { pauseAll(); S.playing = false; emit('state'); } return; }
    refilling = true;
    log('AUTOPLAY  finding songs similar to ' + S.track.title);
    toast('Autoplay: finding similar songs...');
    try {
      const found = await YTNet.similar(S.track);
      const known = new Set(S.queue.map(t => t.id));
      const fresh = found.filter(t => !known.has(t.id) && !S.history.has(t.id) && !S.blocked.has(t.id) && t.duration >= 60 && t.duration <= 900);
      if (fresh.length) {
        const add = fresh.slice(0, 8);
        S.queue.push(...add);
        autoStop = false;
        emit('queue');
        toast('Autoplay added ' + add.length + ' similar song' + (add.length === 1 ? '' : 's'));
        log('AUTOPLAY  +' + add.length + ' similar songs');
        refilling = false;
        if (playAfter) next(true);
        return;
      }
      autoStop = true;
      toast('Autoplay: no new similar songs found');
      log('AUTOPLAY  nothing new found, pausing autoplay');
    } catch (e) {
      log('AUTOPLAY  failed: ' + (e && e.message));
    }
    refilling = false;
    if (playAfter) { pauseAll(); S.playing = false; emit('state'); }
  }
  function maybeAutoplay() {
    if (!S.autoplay || autoStop || refilling || !S.track) return;
    if (S.queue.length - S.qIndex <= 2) autoplayRefill(false);
  }

  /* ---- crossfade ---- */
  function startFadeTo(ni) {
    if (ni < 0 || S.fading) return;
    const nt = S.queue[ni];
    if (!nt || S.blocked.has(nt.id)) return;
    S.fading = true; fadeNi = ni;
    const out = active(), inn = standby();
    const dur = S.xfSecs * 1000, t0 = performance.now();
    try {
      inn.setVolume(0);
      if (S.muted) inn.mute(); else inn.unMute();
      inn.loadVideoById(nt.id);
    } catch (e) { S.fading = false; return; }
    const step = (now) => {
      const p = Math.min((now - t0) / dur, 1);
      try {
        const st = inn.getPlayerState();
        if (st !== 1 && p < 0.9) { fadeRaf = requestAnimationFrame(step); return; }
        inn.setVolume(Math.round(Math.sin(p * Math.PI / 2) * S.volume * 100));
        out.setVolume(Math.round(Math.cos(p * Math.PI / 2) * S.volume * 100));
      } catch (e) {}
      if (p < 1) { fadeRaf = requestAnimationFrame(step); return; }
      try { out.stopVideo(); out.setVolume(Math.round(S.volume * 100)); } catch (e) {}
      activeKey = activeKey === 'a' ? 'b' : 'a';
      S.qIndex = ni; S.track = nt; S.playing = true; S.fading = false; fadeNi = -1;
      errCount = 0; lastPos = 0;
      S.history.add(nt.id);
      markMiniActive();
      emit('queue'); emit('track', nt); emit('state');
      mediaSession(nt);
    };
    fadeRaf = requestAnimationFrame(step);
  }
  function startFade() { startFadeTo(nextIndex()); }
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
      if (left <= 15) maybeAutoplay();
      if (S.xfSecs > 0 && left <= S.xfSecs && left > 0.2 && nextIndex() >= 0) startFade();
      else if (S.xfSecs === 0 && left <= 1) maybeAutoplay();
    }
  }
  setInterval(tick, 250);

  function setVolume(f) {
    S.volume = Math.min(Math.max(f, 0), 1);
    try { const el = active(); if (el && !S.fading) el.setVolume(Math.round(S.volume * 100)); } catch (e) {}
    try { localStorage.setItem('bf_vol', S.volume); } catch (e) {}
    if (S.volume > 0 && S.muted) toggleMute();
    emit('state');
  }
  function toggleMute() {
    S.muted = !S.muted;
    try { localStorage.setItem('bf_muted', S.muted ? '1' : '0'); } catch (e) {}
    ['a', 'b'].forEach(k => { try { if (decks[k]) { if (S.muted) decks[k].mute(); else decks[k].unMute(); } } catch (e) {} });
    emit('state');
  }
  function setXf(s) { S.xfSecs = s; try { localStorage.setItem('bf_xf', s); } catch (e) {} }
  function cycleRepeat() { S.repeat = S.repeat === 'off' ? 'all' : S.repeat === 'all' ? 'one' : 'off'; try { localStorage.setItem('bf_repeat', S.repeat); } catch (e) {} emit('state'); }
  function setRepeatOne(v) { S.repeat = v ? 'one' : 'off'; try { localStorage.setItem('bf_repeat', S.repeat); } catch (e) {} emit('state'); }
  function toggleShuffle() { S.shuffle = !S.shuffle; try { localStorage.setItem('bf_shuffle', S.shuffle ? '1' : '0'); } catch (e) {} emit('state'); }
  function toggleAutoplay() {
    S.autoplay = !S.autoplay; autoStop = false;
    try { localStorage.setItem('bf_autoplay', S.autoplay ? '1' : '0'); } catch (e) {}
    emit('state');
    if (S.autoplay) maybeAutoplay();
  }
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

  return { S, on, current: () => S.track, playTrack, setQueue, next, prev, toggle, jump, pauseAll, setVolume, toggleMute, setXf, cycleRepeat, setRepeatOne, toggleShuffle, toggleAutoplay, seek, pos, hideMini: () => showMini(false), showMini: () => { if (S.track) showMini(true); } };
})();
