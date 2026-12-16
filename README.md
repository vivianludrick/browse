# Browse

A calm, gesture-first web browser for Android, built with Jetpack Compose and Material 3.

Browse organises browsing into **spaces** (Personal, Work, Incognito…), each with its own tabs, pinned sites, history, bookmarks and cookies, and its own colour. One search drawer handles both "open something new" and "change this address". The rendering engine sits behind a contract, so System WebView can be swapped for GeckoView (with extensions) or another engine.

<p align="center">
  <img src="docs/screenshots/01-browser.jpg" width="240" alt="Browsing a page" />
  <img src="docs/screenshots/04-tabs.jpg" width="240" alt="Tabs overview" />
  <img src="docs/screenshots/06-new-tab.jpg" width="240" alt="New tab drawer" />
</p>

## Screenshots

| Browsing | Search drawer (URL bar) | Options menu |
|:---:|:---:|:---:|
| <img src="docs/screenshots/01-browser.jpg" width="240" alt="Web page with floating controls" /> | <img src="docs/screenshots/02b-drawer-open.jpg" width="240" alt="Search drawer over a page" /> | <img src="docs/screenshots/03-menu.jpg" width="240" alt="Options menu" /> |
| Floating back / address / tab-count controls that hide on scroll; the status bar takes the page's colour. | Tap the address: the same drawer as a new tab, pre-filled with the URL. It stops at 65 % of the screen. | Long-press the address: text size, desktop site, ad blocker, dark pages, bookmark, share, translate, find. |

| Tabs | Folders open in place | New tab |
|:---:|:---:|:---:|
| <img src="docs/screenshots/04-tabs.jpg" width="240" alt="Tabs overview" /> | <img src="docs/screenshots/05-folder.jpg" width="240" alt="Folder opened in place" /> | <img src="docs/screenshots/06-new-tab.jpg" width="240" alt="New tab drawer" /> |
| Swipe the space name to switch spaces. Tabs keep their order; drag a tab onto another to make a folder. | A folder expands in the same grid, can contain folders, and has drop zones to move tabs back out. | No empty tabs: a tab is created only when you open something. Tap the gradient to go back. |

| Spaces | Incognito | Typing |
|:---:|:---:|:---:|
| <img src="docs/screenshots/07-work-space.jpg" width="240" alt="Work space" /> | <img src="docs/screenshots/08-incognito.jpg" width="240" alt="Incognito space" /> | <img src="docs/screenshots/02-url-drawer.jpg" width="240" alt="Drawer with keyboard" /> |
| Each space has its own colour, tabs, pins, history, bookmarks and cookies. | Incognito is just another space (swipe right from the first one); nothing is saved and its storage is wiped. | The field is focused and the URL selected, so typing replaces it. The drawer doesn't move with the keyboard. |

| Bookmarks | History | Downloads |
|:---:|:---:|:---:|
| <img src="docs/screenshots/10-bookmarks.jpg" width="240" alt="Bookmarks" /> | <img src="docs/screenshots/11-history.jpg" width="240" alt="History" /> | <img src="docs/screenshots/12-downloads.jpg" width="240" alt="Downloads" /> |
| Favorites plus nested folders that open in place, like tab folders. | A per-space timeline, searchable, with "clear last hour / today / all". | System DownloadManager with live progress, file-type previews, open, share and retry. |

The screenshots come from a clean install of the debug build on a moto g34 (Android 15) and show the built-in sample content.

## Features

- **Spaces.** Personal, Work and any number of your own, each fully isolated (separate cookie and storage profiles through the androidx.webkit multi-profile API). Incognito is a space whose storage is deleted when its last tab closes.
- **One search drawer everywhere.**
  - Same height, motion and gestures whether you open a new tab or edit the current address.
  - Suggestions come from history, bookmarks and pinned sites.
  - Recent searches are remembered per space.
- **Tabs and folders.**
  - Tabs keep a stable order.
  - Folders nest and open in place.
  - Long-press and drag a tab onto another tab to make a folder.
  - Drop zones move tabs out of a folder or to the top level.
  - Closing a tab or folder can be undone.
- **Browsing.**
  - Floating controls that hide on scroll and work even on pages that don't scroll.
  - Find in page, desktop site, text size, a host-based ad blocker, and forced dark pages.
  - Share and translate.
  - File uploads and downloads, and fullscreen video.
- **Library.** Bookmarks (favorites plus nested folders), history (timeline) and downloads, all reachable from Settings.
- **Default-browser capable.** Handles `http`/`https` links from other apps.
- **Built in but switched off:** a per-tab AI assistant (`Features.AI_ASSISTANT`). See [ARCHITECTURE.md §5](docs/ARCHITECTURE.md) for the planned integration.

## Architecture

```
:app            Compose UI, navigation, state, persistence, downloads
:engine:api     Browser-engine contract (sessions, views, storage profiles, extensions)
:engine:webview Android System WebView implementation of the contract
:baselineprofile Macrobenchmark module that generates the app's baseline profile
```

- **State:** a single immutable `BrowserState` in `BrowserRepository`.
  - Screens read *slices* (`collectSlice { … }`), so a change only recomposes what depends on it.
  - State is persisted per slice to `core.json`, `history.json`, `bookmarks.json` and `downloads.json`, and a file is written only when its slice changed.
- **Engine boundary:**
  - Only `data/AppContainer.kt` names a concrete engine.
  - `mise run check-engine` fails the build if UI code imports WebView or GeckoView directly.
  - [ENGINE.md](docs/ENGINE.md) explains how to add GeckoView for WebExtensions.
- **Performance:**
  - Baseline profile, Compose stability configuration, StrictMode in debug.
  - Thumbnails captured off the main thread with PixelCopy.
  - The profile gradient is cached as a bitmap.
  - On a moto g34: about 550 ms cold start, and about 1.8 % janky frames while scrolling the tab grid (measured on the optimized build).

Further reading:

| Doc | What's in it |
|---|---|
| [docs/DESIGN.md](docs/DESIGN.md) | Design language: colour, type, spacing, shapes, motion, component specs |
| [docs/ENGINE.md](docs/ENGINE.md) | Engine contract, capability matrix, adding GeckoView |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Architecture, performance findings and measurements, AI assistant plan |

## Getting started

Requirements: JDK 17 (the repo pins Corretto 17 via [mise](https://mise.jdx.dev)), the Android SDK (compileSdk 37), and a physical device with USB or wireless debugging.

```sh
mise install          # JDK 17
mise run connect      # pair a phone over Wi-Fi (scan the QR code)
mise run run          # debug build: fast incremental installs
```

Common tasks (`mise tasks` lists them all):

| Task | What it does |
|---|---|
| `mise run run` | Build, install and launch the debug build |
| `mise run run-profile` | Optimized build (R8, non-debuggable). Use it to judge smoothness |
| `mise run test` | JVM unit tests |
| `mise run check-engine` | Enforce the engine boundary |
| `mise run baseline-profile` | Regenerate the baseline profile on the connected phone |
| `mise run compose-reports` | Compose compiler stability reports |
| `mise run screenshot` / `layout` | Capture the device screen / dump the UI tree |

To take README screenshots without touching your own data, use `./gradlew :app:installDemo`. It installs a separate app ID with sample content only, next to your real install.

## Status

This is an early-stage project. The core browsing, spaces, tabs and folders, library, and the engine abstraction are in place. Settings is a placeholder beyond the Library section, the AI assistant is switched off, and GeckoView support is designed but not yet implemented.
