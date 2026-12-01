# Lune Player — notices and credits

Lune Player is free software, licensed under the **GNU General Public License v3.0 or later**
(see [`LICENSE`](LICENSE)). Anyone you give the app to is entitled to its source code under the
same license. It is built on the work of the projects below: thank you to all of them.

## Derived from

- **Limusic** by SimoHypers — https://github.com/SimoHypers/limusic (GPL-3.0).
  Lune Player is a port of Limusic to Android TV. Ported to Kotlin: the InnerTube client
  identities and transport (`crates/innertube`), the response parsers (`models/metadata.rs`,
  `models/browse.rs`), audio format selection (`models/player.rs`), the stream resolution order
  and tail-range validation (`src-tauri/src/orchestrator.rs`), the bounded-range download idea
  (`src-tauri/src/audioproxy.rs`), the player.js cipher runtime, queue and autoplay behaviour,
  and the lyrics provider chain (`src-tauri/src/lyrics.rs`).
  The sound effects follow Limusic's tempo, pitch and reverb (`crates/player`): the reverb's six
  rooms are synthesised by a port of its impulse-response generator (`assets/generate_reverb.py`),
  with its controls, ranges and presets (`ui/src/lib/effect-presets.ts`).
  The web UI's layout, palette and behaviour are modelled on Limusic's SvelteKit interface.
- **NewPipe** by Team NewPipe — https://github.com/TeamNewPipe/NewPipe (GPL-3.0).
  The WebView BotGuard PoToken generator and provider are ported from its
  `util/potoken` (`PoTokenWebView.kt`, `PoTokenProviderImpl.kt`, `JavaScriptUtil.kt`), and
  `assets/po_token.html` is NewPipe's, used unchanged apart from a comment.
- **BgUtils** by LuanRT — https://github.com/LuanRT/BgUtils (MIT). NewPipe's `po_token.html`
  is based on it.
- **Metrolist** — https://github.com/mostafaalagamy/Metrolist (GPL-3.0). Limusic builds on its
  playback engine, and Lune Player reads the player-config registry Metrolist maintains
  (https://github.com/MetrolistGroup/faraday) alongside Limusic's.

## Reference

- **yt-dlp** — https://github.com/yt-dlp/yt-dlp (Unlicense). Its YouTube extractor was the
  reference for client identities (e.g. the iOS YouTube Studio client), how player requests are
  formed (`html5Preference`, the signature timestamp), and the two-PoToken model. No yt-dlp
  code is included.
- **rustypipe** — https://codeberg.org/ThetaDev/rustypipe (GPL-3.0). Limusic's last-resort stream
  resolver; NewPipeExtractor plays that role here.

## Lyrics services

Lyrics are fetched on the TV from (provider order and parsing ported from Limusic):

- **Boidu** (lyrics-api.boidu.dev, the Better Lyrics API) — word-timed TTML.
- **Unison** (unison.betterlyrics.org, Better Lyrics' crowdsourced lyrics) — data under the
  Open Database License (ODbL); the lyrics view credits it whenever it supplies a song's lyrics.
- **LyricsPlus** (lyricsplus.binimum.org, YouLyPlus' backend) — word-timed KPOE JSON.
- **YouTube Music** — line-synced and plain lyrics.
- **LRCLIB** (https://lrclib.net) — synced and plain LRC.

## Skip segments

- **SponsorBlock** by Ajay Ramachandran and contributors — https://sponsor.ajay.app/. The
  segments skipped (non-music parts, sponsors, self-promotion, interaction reminders) come from
  its database, made by its users and licensed under CC BY-NC-SA 4.0. Asked with the private,
  hash-prefix lookup.

## Libraries

- NewPipeExtractor (GPL-3.0) — https://github.com/TeamNewPipe/NewPipeExtractor — last-ditch
  stream resolution.
- AndroidX Media3 / ExoPlayer (incl. Sonic for tempo and pitch), AndroidX, Material Components
  (Apache-2.0).
- OkHttp (Apache-2.0), NanoHTTPD (BSD-3-Clause), ZXing (Apache-2.0), kotlinx.coroutines
  (Apache-2.0).
- dadb by mobile.dev (Apache-2.0) — https://github.com/mobile-dev-inc/dadb — the ADB client
  behind HDMI-CEC control.
- Google Play services base (Google's terms) — the Google account picker for sign-in.
- desugar_jdk_libs (GPL-2.0 with the Classpath Exception).
- Web UI icons: Material Icons (Apache-2.0).

Lune Player is not affiliated with or endorsed by YouTube or Google.
