# Browse: architecture and performance plan

Companion to `DESIGN.md` (how it looks) and `ENGINE.md` (the engine contract). This document covers how the app is structured, what limits smoothness and extensibility today, and the plan, in order: **macro** (structure) first, then **micro** (local hot spots).

---

## 1. Current map (as of 2026-12-16)

About 11.3k lines of Kotlin in three Gradle modules:

```
:app ─────────────────────────────────────────────────────────────────────────
  MainActivity ── TabSessions (activity-scoped) ── LocalTabSessions
       │               │  tab ↔ EngineSession map, LRU (8), saved states,
       │               │  thumbnails, AI companions, SessionDelegate → repo
  Navigation (Nav3) ── screens: browser · tabs · bookmarks · history ·
       │               downloads · settings · newtab(drawer, spaces)
  AppContainer (manual DI)
       ├─ BrowserRepository: ONE StateFlow<BrowserState> (profiles, tabs,
       │    groups, pins, recents, history ≤5000, folders, bookmarks,
       │    downloads, settings), persisted as ONE JSON file (debounced 400 ms)
       ├─ DownloadsController: DownloadManager bridge, polls every 500 ms → repo
       ├─ ThumbnailStore / FaviconStore: files
       └─ engine: BrowserEngine (only line naming an implementation)
:engine:api ── contract (sessions, views, storage profiles, extensions)
:engine:webview ── System WebView implementation
```

Data flow today: **every screen collects the whole `BrowserState`**, and every mutation emits a new one.

## 2. Findings

These come from an independent read-only audit plus my own review. Inferences are marked.

| # | Level | Problem | Effect for the user |
|---|---|---|---|
| M1 | macro | Every screen collects the whole state; page visits, thumbnail bumps, snippets and download ticks (every 500 ms) recompose every visible screen | Dropped frames during downloads and after page loads |
| M2 | macro | The whole state (about 1.5 MB with 5k history entries) is re-encoded on any change. During downloads the 400 ms debounce never merges the 500 ms ticks | GC churn that reaches the UI thread (inference: 30–100 ms of CPU per write) |
| M3 | macro | Startup reads and decodes the full JSON on Main and loads the WebView provider before the first frame | Slow cold start, even to a new-tab page |
| M4 | macro | One navigation produces 3 or more history writes (commit, finish, title), each mapping 5k entries | Work and writes after every load |
| M5 | macro | WebView: thumbnails are software-drawn on Main after every scroll stop; 4 separate JS calls per page finish; up to 11 live WebViews; unbounded in-memory saved states | Jank spikes and memory pressure |
| M6 | macro | No baseline profile, no Compose stability config, no compiler reports | JIT jank on the first run of each screen; no way to measure |
| L1 | micro | Search suggestions sort and filter all 5k history entries per keystroke, in composition | Laggy typing |
| L2 | micro | History screen rebuilds and formats everything per keystroke; a new `DateTimeFormatter` per row | Slow open, stuttery search |
| L3 | micro | Unstable action objects per recomposition (History rows, menus) | Every row recomposes |
| L4 | micro | Favicons: `File.exists()` on Main, Regex compiled per call, the 404 chain retried per row (failures not cached) | Scroll jank, network churn |
| L5 | micro | `StackedThumbnails` checks `File.exists()` on every recomposition | Scroll jank in Tabs and Bookmarks |
| L6 | micro | `BrowserPage` recomposes on every progress tick (bookmark scan, tab filter) | Jank while pages load |
| L7 | micro | No `contentType` in the grids | Less composition reuse |
| L8 | micro | A coroutine is created and cancelled per scroll event | Allocation churn while scrolling |

## 3. Target architecture (macro)

### 3.1 State: one source of truth, narrow reads

- **Keep** the immutable `BrowserState` and a single writer (it makes undo, tests and invariants simple).
- **Reads become slices.** Screens never collect the whole state. They use selectors (`repository.select { … }`) that are `map + distinctUntilChanged`, with heavy ones computed on `Dispatchers.Default`. A screen recomposes only when *its* slice changes.
- **Volatile data stays out of `BrowserState`.**
  - Download progress (bytes, speed) lives in a separate in-memory flow owned by `DownloadsController`. Only status changes reach the repository.
  - `thumbnailVersion` stays (it changes rarely once capture is idle-only, see 3.4).

### 3.2 Persistence: write what changed

- **Split storage by slice.** Each slice has its own file and its own debounce:
  - `core` (profiles, tabs, groups, pins, recents, settings: small and "hot");
  - `history`;
  - `bookmarks`;
  - `downloads`.
- **Change detection is a reference check.** Immutable copies keep untouched slices identical (`===`), so it costs nothing.
- **Fast startup.** `core` loads synchronously (a few KB); the rest loads on IO and merges in.
- **Migration:** the legacy `browser_state.json` is read once, split, then deleted.
- **Later (if history grows or needs full-text search):** history moves to Room with an FTS index; the slice API stays the same.

### 3.3 Startup

- **First frame first.** The engine is created lazily on the first page render; a new-tab page never loads WebView.
- **Private-storage wipe and other housekeeping** run in an idle handler after the first frame.

### 3.4 Engine

- **One commit per navigation:**
  - `onPageVisited` fires once per main-frame commit;
  - title changes flow through `SessionState.title`, and the app updates the tab's title without touching history.
- **One combined script per page finish** (description + theme colour); dark/desktop scripts only when enabled.
- **Thumbnails** are captured only when leaving a page while idle, or on `onTrimMemory`, using `PixelCopy` (a GPU readback, off the main thread) where available.
- **Memory:**
  - saved states are capped (LRU, spill to disk later);
  - fewer live sessions on low-RAM devices (`ActivityManager.isLowRamDevice`).

### 3.5 Extensibility seams (what new features plug into)

| Seam | Purpose |
|---|---|
| `BrowserEngine` (done) | Swap WebView ⇄ GeckoView ⇄ Chromium |
| Repository selectors | New screens read slices without touching other screens |
| `Features` flags | Ship code dark (AI is off today) |
| Settings schema (later) | Each feature contributes its own settings section instead of growing one screen |
| `AssistantProvider` (proposed, see §5) | AI backends without UI changes |

### 3.6 Performance infrastructure

- **Compose:** compiler reports plus a stability config (model classes are immutable data classes).
- **Baseline profiles:** a `:baselineprofile` module (Macrobenchmark) covering startup, opening Tabs, scrolling History and typing in search. This needs a device run to generate.
- **Debug-only guards:** `StrictMode` (disk/network on Main) and JankStats logging.
- **Judge smoothness only on the `profile` build** (`mise run run-profile`).

## 4. Execution order

1. **Macro A: state slices + volatile download progress.** Fixes M1 and part of M2.
2. **Macro B: split persistence + async load + migration.** Fixes M2 and M3 (data side).
3. **Macro C: engine.** One commit per navigation, a combined script, idle/PixelCopy capture, capped saved states, lazy engine creation. Fixes M3, M4 and M5.
4. **Micro: L1–L8.**
5. **Infrastructure: M6.** Stability config and reports now; baseline profile generation when a device session is available.

Each step keeps the unit tests green and adds tests for new logic (selectors, persistence split, migration).

## 4.1 Status (2026-12-16)

| Step | Status |
|---|---|
| Macro A: state slices (`data/StateSlices.kt`) | ✅ Every screen reads slices; no composable collects the whole state; heavy derivations run on `Default` |
| Macro A: volatile download progress | ✅ `DownloadsController.progress`; rows change only on status transitions |
| Macro B: split persistence | ✅ `filesDir/state/{core,history,bookmarks,downloads}.json`, written per changed slice; `core` loads synchronously, the rest async and merged; legacy file migrated; `flush()` on `onStop`; edits to not-yet-loaded rows are deferred until the merge |
| Macro C: engine | ✅ One `onPageVisited` per commit (titles via state; the history title fixed by `retitleLatestVisit`); one combined page-finish script; PixelCopy thumbnails with deadline scheduling; saved-state LRU (20); low-RAM caps; `onTrimMemory`; lazy engine; private wipe on idle |
| Micro L1–L8 | ✅ Off-Main suggestions and History, cached formatters, stable callbacks, per-host favicon cache (including failures), cached thumbnail checks, progress drawn without recomposition, `contentType` |
| Infrastructure | ✅ Stability config, `mise run compose-reports`, StrictMode (debug), `:baselineprofile` module, profile generated and merged into `src/main/generated/baselineProfiles` (ships with profile and release builds) |

### Measurements (moto g34 5G, Android 15, 90 Hz, `profile` build, same APK)

| Metric | JIT only | With baseline profile |
|---|---|---|
| Cold start, median of 5 | 646 ms | **548 ms** (−15 %) |
| Cold start, worst of 5 | 778 ms | **598 ms** |
| Janky frames (open Tabs + scroll, ×3) | 3.29 % | **2.55 %** |
| Frame time p50 / p90 / p99 | 15 / 19 / 40 ms | 15 / 18 / **26 ms** |

Still to do: p50 and p90 (15–18 ms) are above the 11.1 ms budget of a 90 Hz panel. The next step is a Perfetto trace of a Tabs scroll to find the per-frame cost (likely card composition, the thumbnail decode, the full-screen mesh gradient redraw), then target those.

## 5. AI assistant: better integration (feature is off: `Features.AI_ASSISTANT = false`)

The first version flipped a whole tab between the page and a ChatGPT session, and passed the page through `?q=` (capped at about 5k characters). Problems: it hides the page you're asking about, it's tied to one web UI, the URL size limits the context, and there's no consent model.

Proposed shape:

- **An `AssistantProvider` contract,** the same pattern as `BrowserEngine`: `ask(context, question): Flow<AnswerChunk>`, `capabilities` (streaming, follow-ups, page context size). Providers:
  - *Web chat* (today's approach: ChatGPT, Perplexity, via a companion session);
  - *API* (a cloud model with the user's own key);
  - *On-device* (Android AICore / Gemini Nano where available: private and offline).
- **UI: a bottom sheet over the page, not a page swap.** The page stays visible, and the sheet holds the conversation with context chips: **This page** (Markdown via `EngineSession.pageContent`), **Selection**, **No context**. It's opened from the menu sheet or a long-press on selected text. The conversation is stored per tab.
- **Privacy:**
  - never in incognito;
  - context is sent only after an explicit tap (the chip is visible before sending);
  - a per-site "never send this site" setting.
- **Search drawer:** ✨ returns as a mode chip *inside the drawer's suggestions* ("Ask about this page"), not as a permanent icon.
