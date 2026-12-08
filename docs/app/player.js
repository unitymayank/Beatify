/* Beatify Web - player engine. Two audio decks so a crossfade can play the
   next track under the current one. Slow-network patient: stalls wait, drops
   retry from the last position, and a song that has already played is never
   skipped unless recovery truly fails. */
const Player = (() => {
  const deckA = new Audio(); deckA.preload = 'auto';
  const deckB = new Audio(); deckB.preload = 'auto';
  let active = deckA, standby = deckB;

  const S = {
    track: null, queue: [], qIndex: -1,
    playing: false, volume: +(localStorage.getItem('bf_vol') ?? 0.8),
    xfSecs: +(localStorage.getItem('bf_xf') ?? 4),
    repeat: localStorage.getItem('bf_repeat') || 'off',
    shuffle: localStorage.getItem('bf_shuffle') === '1',
    fading: false, buffering: false, loading: false
  };
  deckA.volume = deckB.volume = S.volume;

  const listeners = {};
  function on(ev, fn) { (listeners[ev] = listeners[ev] || []).push(fn); }
  function emit(ev, a, b) { (listeners[ev] || []).forEach(f => f(a, b)); }

  const streamCache = new Map(); /* id -> {url, mime, at} */
  let playToken = 0, watchdog = 0, fadeRaf = 0, lastPos = 0, errCount = 0, prefetched = null;

  function current() { return S.track; }
  function swap() { const t = active; active = standby; standby = t; }

  async function getStream(t, attempt) {
    const hit = streamCache.get(t.id);
    if (hit && !attempt && Date.now() - hit.at < 5 * 3600e3) return hit;
    const r = await YT.resolve(t.id, attempt);
    if (r.error) return r;
    const rec = { url: r.url, mime: r.mime, via: r.via, at: Date.now() };
    streamCache.set(t.id, rec);
    return rec;
  }

  async function playTrack(t, startAt, attempt) {
    const tok = ++playToken;
    clearTimeout(watchdog);
    cancelAnimationFrame(fadeRaf); S.fading = false;
    if (!attempt) { errCount = 0; lastPos = startAt || 0; }
    S.track = t; S.loading = true; S.buffering = false;
    emit('track', t); emit('state');
    const s = await getStream(t, attempt);
    if (tok !== playToken) return;
    if (s.error) return fail(t, s.error, startAt || 0);
    const el = active;
    standby.pause(); standby.removeAttribute('src'); standby.load();
    el.volume = S.volume;
    el.src = s.url;
    el.currentTime = 0;
    const begin = startAt || 0;
    const onMeta = () => {
      if (begin > 0 && isFinite(el.duration)) { try { el.currentTime = Math.min(begin, el.duration - 1); } catch (e) {} }
    };
    el.addEventListener('loadedmetadata', onMeta, { once: true });
    try { await el.play(); } catch (e) {
      if (tok !== playToken) return;
      return fail(t, String(e && e.message || e), begin);
    }
    if (tok !== playToken) return;
    S.loading = false; S.playing = true;
    emit('state');
    /* Watchdog: only fires if audio never started; a song that played once is
       never watchdog-skipped. */
    watchdog = setTimeout(() => {
      if (tok !== playToken || S.fading) return;
      if (el.currentTime < 0.5 && el.readyState < 2 && !el.paused) fail(t, 'stream did not start (no audio after 30s)', 0);
    }, 30000);
    mediaSession(t);
    prefetchNext();
  }

  function fail(t, why, resumeAt) {
    errCount++;
    emit('log', 'play failed: ' + why + ' (err ' + errCount + ')');
    if (errCount <= 2) {
      toast('Retrying...');
      /* Re-resolve from the other source path and resume where we left off. */
      streamCache.delete(t.id);
      setTimeout(() => playTrack(t, Math.max(resumeAt, lastPos), errCount), 1200);
    } else {
      toast('Skipped: ' + t.title);
      emit('log', 'giving up on ' + t.id + ': ' + why);
      next(true);
    }
  }

  function onError() {
    const t = S.track;
    if (!t || S.loading) return;
    if (active.error && active.error.code === 2 && lastPos > 4) {
      /* network drop mid-song: resume from the last heard position */
      streamCache.delete(t.id);
      toast('Connection dropped, resuming...');
      playTrack(t, lastPos, 1);
      return;
    }
    fail(t, 'media error ' + (active.error && active.error.code || '?'), lastPos);
  }
  deckA.addEventListener('error', onError);
  deckB.addEventListener('error', () => { if (!S.fading) onError(); });

  function onWaiting() { S.buffering = true; emit('state'); }
  function onPlaying() { S.buffering = false; S.loading = false; S.playing = true; emit('state'); }
  function onPause() { if (!S.fading) { S.playing = false; emit('state'); } }
  [deckA, deckB].forEach(d => {
    d.addEventListener('waiting', () => { if (d === active) onWaiting(); });
    d.addEventListener('playing', () => { if (d === active) onPlaying(); });
    d.addEventListener('pause', () => { if (d === active) onPause(); });
  });

  /* Queue */
  function setQueue(tracks, index) {
    S.queue = tracks.slice();
    S.qIndex = index;
    emit('queue');
    if (index >= 0) playTrack(S.queue[index], 0, 0);
  }
  function next(auto) {
    if (!S.queue.length) return;
    let ni;
    if (S.shuffle) ni = Math.floor(Math.random() * S.queue.length);
    else ni = S.qIndex + 1;
    if (ni >= S.queue.length) {
      if (S.repeat === 'all') ni = 0;
      else if (auto) { S.playing = false; active.pause(); emit('state'); return; }
      else ni = 0;
    }
    S.qIndex = ni;
    emit('queue');
    playTrack(S.queue[ni], 0, 0);
  }
  function prev() {
    if (active.currentTime > 4) { active.currentTime = 0; return; }
    if (S.qIndex > 0) { S.qIndex--; emit('queue'); playTrack(S.queue[S.qIndex], 0, 0); }
    else active.currentTime = 0;
  }
  function toggle() {
    if (!S.track) return;
    if (active.paused) { active.play().catch(() => {}); S.playing = true; }
    else { active.pause(); S.playing = false; }
    emit('state');
  }
  function jump(i) { if (i >= 0 && i < S.queue.length) { S.qIndex = i; emit('queue'); playTrack(S.queue[i], 0, 0); } }

  /* Crossfade: equal-power volume ramps between decks. */
  function startFade() {
    const nxt = nextIndex();
    if (nxt < 0 || S.fading) return;
    const nt = S.queue[nxt];
    S.fading = true;
    (async () => {
      const s = await getStream(nt, 0);
      if (s.error) { S.fading = false; return; }
      const dur = S.xfSecs * 1000, t0 = performance.now();
      const out = active, inn = standby;
      inn.volume = 0; inn.src = s.url; inn.currentTime = 0;
      try { await inn.play(); } catch (e) { S.fading = false; return; }
      const step = (now) => {
        const p = Math.min((now - t0) / dur, 1);
        out.volume = Math.cos(p * Math.PI / 2) * S.volume;
        inn.volume = Math.sin(p * Math.PI / 2) * S.volume;
        if (p < 1) { fadeRaf = requestAnimationFrame(step); return; }
        out.pause(); out.removeAttribute('src'); out.load();
        swap();
        S.qIndex = nxt; S.track = nt; S.playing = true; S.fading = false;
        errCount = 0; lastPos = 0;
        emit('queue'); emit('track', nt); emit('state');
        mediaSession(nt);
        prefetchNext();
      };
      fadeRaf = requestAnimationFrame(step);
    })();
  }
  function nextIndex() {
    if (!S.queue.length) return -1;
    if (S.shuffle) { if (S.queue.length < 2) return -1; let n; do { n = Math.floor(Math.random() * S.queue.length); } while (n === S.qIndex); return n; }
    if (S.qIndex + 1 < S.queue.length) return S.qIndex + 1;
    return S.repeat === 'all' ? 0 : -1;
  }
  async function prefetchNext() {
    const ni = nextIndex();
    if (ni < 0) return;
    const nt = S.queue[ni];
    if (prefetched === nt.id) return;
    prefetched = nt.id;
    getStream(nt, 0).catch(() => {});
  }

  function tick() {
    const el = active;
    if (S.track && !el.paused) lastPos = el.currentTime;
    emit('tick', el.currentTime, isFinite(el.duration) ? el.duration : (S.track ? S.track.duration : 0));
    /* crossfade trigger / natural advance */
    if (S.track && !S.loading && !S.fading && isFinite(el.duration) && el.duration > 0) {
      const left = el.duration - el.currentTime;
      if (S.xfSecs > 0 && left <= S.xfSecs && left > 0.2 && nextIndex() >= 0) startFade();
    }
  }
  setInterval(tick, 250);

  deckA.addEventListener('ended', () => { if (!S.fading) handleEnded(); });
  deckB.addEventListener('ended', () => { if (!S.fading) handleEnded(); });
  function handleEnded() {
    if (S.repeat === 'one') { active.currentTime = 0; active.play().catch(() => {}); return; }
    next(true);
  }

  function setVolume(f) {
    S.volume = Math.min(Math.max(f, 0), 1);
    deckA.volume = deckB.volume = S.volume;
    try { localStorage.setItem('bf_vol', S.volume); } catch (e) {}
    emit('state');
  }
  function setXf(s) { S.xfSecs = s; try { localStorage.setItem('bf_xf', s); } catch (e) {} }
  function cycleRepeat() { S.repeat = S.repeat === 'off' ? 'all' : S.repeat === 'all' ? 'one' : 'off'; try { localStorage.setItem('bf_repeat', S.repeat); } catch (e) {} emit('state'); }
  function toggleShuffle() { S.shuffle = !S.shuffle; try { localStorage.setItem('bf_shuffle', S.shuffle ? '1' : '0'); } catch (e) {} emit('state'); }
  function seek(frac) { const el = active; if (isFinite(el.duration)) el.currentTime = frac * el.duration; }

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

  /* tiny toast shim so the engine can talk before the UI module loads */
  function toast(m) { if (window.BeatifyUI && BeatifyUI.toast) BeatifyUI.toast(m); }

  return { S, on, current, playTrack, setQueue, next, prev, toggle, jump, setVolume, setXf, cycleRepeat, toggleShuffle, seek, activeEl: () => active };
})();
