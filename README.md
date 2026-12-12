<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.webp" alt="Beatify logo" width="160" />
</p>

<h1 align="center">Beatify</h1>

<p align="center">A free, open source music player for Android with a glass look.</p>

## Features

- Stream and play music with a clean glass-style interface
- Original classic design available: Settings > Original design switch
- Queue, playlists, lyrics and background playback
- No account and no ads
- No tracking: the app does not talk to any private server

## Install

1. Get the latest APK from the Releases page of this repository.
2. Open the file on your phone and allow installs from this source if asked.
3. Open Beatify and enjoy.

## Build

Needs JDK 17 and the Android SDK.

    ./gradlew :app:assembleProdRelease

The APK is written to app/build/outputs/apk/prod/release/.

## Credits

- [unitymayank](https://github.com/unitymayank): this build.
- Based on BitChord by Kushagra Singh (https://github.com/kushagrasinghx/BitChord), GPL v3.
- TV app by Nithyanantha.

## License

Beatify is free software under the GNU GPL v3. See LICENSE and NOTICE.
It uses AndroidX Media3 (ExoPlayer), Apache License 2.0.
