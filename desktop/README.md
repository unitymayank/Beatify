# Beatify for Windows

A Nothing-inspired desktop music player. Pixel and frosted glass: OLED-black
canvas, dot-matrix details, one signal-red accent. Plays the music files
already on your computer, plus YouTube search. No account, no tracking.

## Download

Grab the latest `Beatify-Setup-x.x.x.exe` (installer) or
`Beatify-Portable-x.x.x.exe` (no install) from the
[Releases](../../releases) page. Desktop releases are tagged `desktop-vX.Y.Z`.

## Features

- Local library: import folders of MP3, FLAC, WAV, OGG, M4A, AAC, OPUS, WMA.
  Metadata and embedded covers are read automatically; albums without covers
  get generated pixel-dot artwork.
- Home, Search, Library, Now Playing, Audio Tools and Settings screens in
  dark and light themes.
- Full-screen lyrics mode (F): huge synced lines over the softly blurred
  album cover, current word underlined in red, gentle focus fade toward the
  edges, ESC to exit. Add a `.lrc` or `.txt` file next to a track for real
  lyrics.
- 5-band dot equalizer (FLAT / BASS / VOCAL / TREBLE / CUSTOM), sleep timer,
  output device picker, queue and lyrics side panel, liked songs, playlists.
- Keyboard: Space play/pause, Ctrl+K search, Q queue, L lyrics, F full
  screen, arrows seek, Ctrl+arrows next/previous.
- Update check: Beatify quietly compares itself against the latest
  `desktop-v*` GitHub release and shows an in-app notice with a download
  button when a newer version is out.

## Build from source

```
npm install
npm start        # run
npm run dist     # build Windows installer + portable exe into dist/
```

Everything is free and offline after install. Fonts (Space Grotesk,
Instrument Sans, Space Mono, DotGothic16) are bundled.

## Online songs (v1.0.2)

Type in the search bar to also search YouTube and play songs from the
internet. This uses YouTube's unofficial web interface (youtubei.js), needs
no account or key, and can stop working whenever YouTube changes things;
update Beatify when that happens. If a song will not play, the app shows the reason and saves it in a log file (Settings > Show Log). Home also shows suggested songs (trending in India) and adapts to what you play and like.

Lyrics (v1.0.5): synced lyrics are fetched automatically for every song (LRCLIB first, then KuGou, the same sources the Android app uses) and highlighted line by line. Failed online songs retry with other methods, then try another version of the song.

Word-by-word lyrics (v1.0.6): when the BetterLyrics service has word timing for a song, the lyrics fill word by word like karaoke. Other songs fall back to line-synced lyrics (LRCLIB, KuGou).
