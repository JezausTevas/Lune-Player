# Lune Player

A YouTube Music player for Android TV and set-top boxes, controlled from any phone or computer on
the same network. The TV plays the music; a web page served by the TV is the remote.

Lune Player is an Android port of **[Limusic](https://github.com/SimoHypers/limusic)** by
SimoHypers: its YouTube Music client, stream resolution, lyrics, sound effects and interface are
ported from Limusic or modelled on it. See [Credits](#credits).

## Features

- **Browse and play YouTube Music**: home, moods, search, albums, artists, playlists, radio and
  autoplay, with or without signing in. Signed in: your library, likes and playlists.
- **Remote control from the browser**: the TV serves the UI on your LAN (scan the QR code on the
  TV). Several devices can control it at once, and other Lune players on the network are listed.
- **Lyrics**: word-timed and line-synced, from several providers (see below).
- **Sound**: tempo, pitch, reverb (six synthesised rooms), a 10-band equalizer, and stereo
  upmixed to 5.1 / 7.1 with its own volume control.
- **TV and sound-system control over HDMI-CEC**: power on/off and volume, via the device's own
  ADB connection or `su` on rooted devices.
- Full-screen now-playing view with visual effects, made for a TV screen and a remote.

## Building

Open the project in Android Studio (or run `./gradlew assembleDebug`). Requires JDK 17+ and the
Android SDK; the app runs on Android 7.0 (API 24) and later.

Release builds need your own signing key; keystores are kept out of the repository.

## Credits

Lune Player stands on the work of others; the full list, with what came from where, is in
[`NOTICE.md`](NOTICE.md). In short:

- **[Limusic](https://github.com/SimoHypers/limusic)** (GPL-3.0) — the project this is a port of.
- **[NewPipe](https://github.com/TeamNewPipe/NewPipe)** and
  **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** (GPL-3.0) — the
  PoToken generator, and last-resort stream resolution.
- **[yt-dlp](https://github.com/yt-dlp/yt-dlp)** (Unlicense) — the reference for YouTube client
  identities and request details.
- **[Metrolist](https://github.com/mostafaalagamy/Metrolist)** (GPL-3.0) and
  **[BgUtils](https://github.com/LuanRT/BgUtils)** (MIT).
- Lyrics from **Better Lyrics** (Boidu, Unison — ODbL), **LyricsPlus**, YouTube Music and
  **[LRCLIB](https://lrclib.net)**.
- Libraries: AndroidX Media3/ExoPlayer, OkHttp, NanoHTTPD, ZXing, kotlinx.coroutines,
  [dadb](https://github.com/mobile-dev-inc/dadb), Material Icons.

## License

[GNU General Public License v3.0 or later](LICENSE). Not affiliated with YouTube or Google.
