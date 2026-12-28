<div align="center">

<p align="center">
  <img src="docs/logo.png" width="112" alt="OneCraft logo" />
</p>

<h1>OneCraft</h1>

<p>
  <strong>100% Offline-First Android Media Player, PDF Studio &amp; Downloader</strong><br/>
  <em>Rust Core Engine (<code>crates/</code>) &bull; Kotlin &amp; Jetpack Compose Material 3 UI (<code>app/</code>)</em>
</p>

<p>
  <a href="https://github.com/tanmaydatta-15/OneCraft/releases/latest"><img src="https://img.shields.io/badge/release-v3.0.0-1A73E8?style=for-the-badge" alt="Version v3.0.0" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-111111?style=for-the-badge" alt="GPL-3.0" /></a>
  <img src="https://img.shields.io/badge/core-Rust%20%2B%20JNI-CE422B?style=for-the-badge&logo=rust&logoColor=white" alt="Rust Core" />
  <img src="https://img.shields.io/badge/ui-Kotlin%20%2B%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin Jetpack Compose" />
</p>

<p>
  <img src="https://img.shields.io/badge/offline--first-100%25-34C759?style=flat-square" alt="100% Offline-First" />
  <img src="https://img.shields.io/badge/accounts-ZERO-1C1C1E?style=flat-square" alt="Zero Accounts" />
  <img src="https://img.shields.io/badge/telemetry-ZERO-1C1C1E?style=flat-square" alt="Zero Telemetry" />
  <img src="https://img.shields.io/badge/android-arm64--v8a-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android arm64-v8a" />
</p>

<p align="center">
  <a href="https://github.com/tanmaydatta-15/OneCraft/releases/latest">
    <img src="public/assets/badge-github.svg" height="54" alt="Get it on GitHub Releases" />
  </a>
  &nbsp;&nbsp;
  <a href="https://github.com/tanmaydatta-15/OneCraft/releases/latest">
    <img src="public/assets/badge-obtainium.svg" height="54" alt="Get it on Obtainium" />
  </a>
</p>

</div>

---

<!-- Screenshots: add real device captures under docs/screenshots/ and uncomment below.
| Home | Player | PDF Studio | Tools |
| :---: | :---: | :---: | :---: |
| ![Home](docs/screenshots/home.png) | ![Player](docs/screenshots/player.png) | ![PDF Studio](docs/screenshots/pdf.png) | ![Tools](docs/screenshots/tools.png) |
-->

## Features

- **Media Player &amp; Live Synced Lyrics:** Media3 ExoPlayer using hardware Android `MediaCodec` decoders, floating frosted / Liquid Glass pill dock (`Home` · `Library` · `PDF` · `Downloader` · `Tools` + dock folder for `Local Library` + detached `Search` orb), vibrant cover-art blurred backgrounds, wavy &amp; waveform seek bars, 15-band Equalizer, Codec Radar, and live synced lyrics (`USLT`/`©lyr` → `.lrc` sidecar → Room cache → LRCLIB).
- **Non-Disruptive Auto-Tag &amp; Edit Tags:** Writes ID3v2.3 (`.mp3`), MP4 atoms (`.m4a`/`.mp4`), and Vorbis/Opus metadata safely via **Jaudiotagger**—queuing disk writes while a track is actively playing so playback never pauses or replays. Includes manual **Edit tags** from track overflow menus and Now Playing.
- **PDF Studio:** Offline MediaStore, Downloads, and SAF folder discovery, continuous vertical scrolling powered by `onecraft-pdf`, E-Ink mode, signing, merge/split, and PDF tools.
- **Universal Link Router &amp; Parallel Downloader:** Multi-stream chunked HTTP Range downloader (default 4 streams, configurable 1–8) with resumable `.part` downloads, 15s stall timeout, and Opus-first extraction powered by **NewPipeExtractor** and Android **Media3**—plus configurable Apple Music, YouTube Music, and Spotify API source integrations.
- **Play Store–Style Delta Updater:** GitHub Releases updater reading `update_manifest.json` with `patches[]`, SHA-256 verification of base APK / patch / reconstructed APK, RFC 3284 VCDIFF delta patching, animated progress ring, and `PackageInstaller.Session` installation.
- **Diagnostics:** Automatic crash capture to `filesDir/last_crash.txt` with copyable startup dialog and in-app viewer inside **About** and **Updates**.

## Architecture

- **`crates/`** — 9-crate Rust workspace compiled into `libonecraft_core.so` for PDF planning, DSP, VCDIFF patching, parsers, and storage engines, with bit-identical Kotlin fallback when JNI is unavailable.
- **`app/`** — Kotlin + Jetpack Compose Material 3 UI, Room, DataStore, Media3, NewPipeExtractor, Jaudiotagger, and PDFBox-Android.

## Building

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

## Acknowledgements &amp; License

Built by **Tanmay Datta** ([`tanmaydatta-15`](https://github.com/tanmaydatta-15/OneCraft)).

Special thanks to **OpenTune / NepTune** (GPL-3.0) for the Jetpack Compose Material 3 player UI, floating glass dock, spring sheet architecture, and cover-art color extraction concepts.

UI patterns for the landscape player settings side drawer, Compact/Classic download sheet modes, and storage breakdown dashboard were adapted from **Flow** ([`Flow-Tube/Flow`](https://github.com/Flow-Tube/Flow), commit `59398518a648a69a582bc29d236fc75fda755a65`), licensed under **GPL-3.0-only**.

Licensed under the **GNU General Public License v3.0 (`GPL-3.0`)**. See [`LICENSE`](LICENSE) for details.
