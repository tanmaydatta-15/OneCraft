# Third-Party Notices

## Maglev (`Kaos599/Maglev`) — GNU General Public License v3.0 (GPL-3.0)

Portions of OneCraft's Download Manager and built-in Browser stream detector were adapted from **Maglev** (`https://github.com/Kaos599/Maglev`), which is licensed under the **GNU General Public License v3.0 (GPL-3.0)**:

- `data/maglev/MaglevFoundClassifier.kt`: URL normalization, media extension classification, HLS segment suppression, and per-page tracker adapted from `FoundClassifier.kt`.
- `data/maglev/MaglevHlsHelper.kt`: HLS playlist parsing, byte-range parsing, and AES-128-CBC decryption adapted from `maglev-core` (`stream/mod.rs`, `stream/fetch.rs`).
- `data/maglev/MaglevDownloadEngine.kt`: Resumable HTTP/HTTPS `Range`/`If-Range` transfer, retry/backoff status set, and hardened manual redirect validation adapted from `maglev-core` (`transfer.rs`, `redirect.rs`, `dispatch.rs`).
- `ui/maglev/MaglevThemeTokens.kt`, `ui/maglev/MaglevDownloadsScreen.kt`, `ui/maglev/MaglevBrowserScreen.kt`: Dark neon visual language (`#0A0B0E`, `#14161D`, `#00D4FF`, `#CCFF00`), clipboard quick-bar, download card layout, and WebView stream badge UX modeled after `DownloadCard.tsx`, `MessageBar.tsx`, and `browser.tsx`.

### GPL-3.0 Compliance Reminder

Because the adapted components are licensed under GPL-3.0, any redistribution of modified or combined builds incorporating those adapted files must preserve copyright notices, state significant changes, include a copy of the GPL-3.0 license, and make the corresponding source code available under GPL-3.0.
