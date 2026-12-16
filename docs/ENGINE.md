# Browser engine architecture

The UI never touches a rendering engine directly. Engines implement one contract (`:engine:api`), and the app picks an implementation in a single place. Swapping System WebView for GeckoView (to get WebExtensions) or for a Chromium build is therefore a module swap, not a UI rewrite.

```
┌──────────────────────────── :app ────────────────────────────┐
│  ui/*  (Compose screens)                                      │
│     │ uses only com.vivianludrick.browse.engine.*             │
│     ▼                                                         │
│  browser/TabSessions     ─ maps Tab ↔ EngineSession, LRU,     │
│     │                     wires SessionDelegate → repository  │
│     ▼                                                         │
│  data/AppContainer  ── the ONLY place that names an engine ───┼──┐
└──────────────────────────────┬────────────────────────────────┘  │
                               │ depends on                        │
                     ┌─────────▼─────────┐                         │
                     │   :engine:api     │  interfaces + data only │
                     └─────────▲─────────┘                         │
              implements ┌─────┴──────┬──────────────┐             │
               ┌─────────┴───┐ ┌──────┴──────┐ ┌─────┴──────┐      │
               │:engine:     │ │:engine:gecko│ │:engine:    │◀─────┘
               │ webview     │ │ (future)    │ │ chromium   │
               └─────────────┘ └─────────────┘ └────────────┘
```

## The contract (`engine/api`)

| Type | Role |
|---|---|
| `BrowserEngine` | Entry point. Holds `info` (id, capabilities), live `settings`, `storage`, an optional `extensions` manager, and `createSession` / `createView`. |
| `EngineSession` | One page with its back/forward history: load, navigate, find, thumbnails, opaque `saveState`/`restoreState`, plus a `StateFlow<SessionState>` (url, title, progress, security, find results…). |
| `SessionDelegate` | Engine → app callbacks: page visited, favicon, new-window and close requests, downloads, external schemes, file picker, permissions, fullscreen, renderer crash. Every method has a safe default. |
| `EngineView` | Shows one session at a time. It hides the fact that WebView has one View per page while GeckoView swaps sessions into a single View. |
| `EngineStorage` + `StorageProfile` | Cookie/storage containers: `Default`, `Named(id)` for a browsing space such as Work, and `Private`. Also `cookieHeader()` for downloads and `delete()` to wipe a container. |
| `ExtensionManager` | WebExtensions: install from a URL, a file or a built-in asset; enable, uninstall and allow-in-private; per-session toolbar actions (`browser_action`/`page_action`); options pages. |
| `EngineCapability` | What an engine can actually do. Check `engine.supports(...)` before showing a feature. Unsupported calls are no-ops, never crashes. |

**Rules**
- Everything non-suspend runs on the main thread.
- Sessions know nothing about tabs, profiles or the UI. The app maps them:
  - tab id → `SessionConfig.id`
  - browsing space → `StorageProfile` (Personal → `Default`, other spaces → `Named(profileId)`, incognito → `Private`)
- Opaque `EngineSessionState` is tagged with `engineId`, so after an engine swap old state is rejected (`restoreState` returns false) and the app falls back to `loadUrl(tab.url)`.

### Session semantics (engines must follow them)

- **One visit per commit.** `SessionDelegate.onPageVisited` fires exactly once per committed main-frame navigation (new document, reload, back/forward, or a same-document URL change such as pushState or a fragment). It never fires on load finish or on title changes. Its `title` is whatever is known at commit time, often empty. Later titles only arrive through `SessionState.title`, and the app mirrors them onto the tab without touching history.
- **Page info in the state.** When a page finishes loading, the engine reads its description and theme colour in one go (WebView: one `evaluateJavascript` returning JSON) and publishes `SessionState.description` and `SessionState.themeColor`. `description` is reset when the URL changes. `pageDescription()` answers from the state when it can. Mode scripts (dark-CSS fallback, desktop viewport) run only while that mode is on.
- **Thumbnails.** `captureThumbnail` returns null unless the session is attached and fully on screen (not mid-transition, not covered by fullscreen). WebView copies the window's pixels with `PixelCopy` on a background thread (API 26+) and falls back to `View.draw` below that. `thumbnailKey()` is a cheap token (URL, scroll position, viewport size, load count): when it hasn't changed, the app skips the capture.
- **Cheap construction.** Creating a `BrowserEngine` must not load the engine's runtime. WebView computes feature checks, the provider version and `info` lazily. The app creates the engine on the first page render, so a new-tab page never loads WebView.
- **Memory.** `BrowserEngine.onTrimMemory` receives `ComponentCallbacks2` levels. Under pressure the app closes background sessions and keeps their `saveState()` result (an LRU of 20). It keeps 4 live sessions instead of 8 on low-RAM devices.

### Contract additions (additive, with defaults)

| Member | Default | Since |
|---|---|---|
| `SessionState.description: String?` | `null` | performance refactor (M5) |
| `EngineSession.thumbnailKey(): Any?` | `null` (always capture) | performance refactor (M5) |

## Boundary rules (enforced by `mise run check-engine`)

1. Outside `data/AppContainer.kt`, `:app` code must not import `android.webkit.*`, `androidx.webkit.*`, `org.mozilla.geckoview.*` or any `com.vivianludrick.browse.engine.<impl>` package.
2. `:engine:api` must not depend on any engine library or on Compose.
3. Engine modules must not depend on `:app` (Gradle enforces this, since it would be a cycle).

## Capability matrix

| Capability | System WebView (`:engine:webview`) | GeckoView (future) |
|---|---|---|
| STORAGE_PROFILES / PRIVATE_BROWSING | ✅ via androidx.webkit multi-profile (WebView ≥ ~123); ❌ on older WebView, where cookies are shared | ✅ `contextId` + private mode |
| EXTENSIONS | ❌ (`extensions == null`) | ✅ `WebExtensionController` |
| CONTENT_BLOCKING | ✅ host blocklist in `shouldInterceptRequest` | ✅ native Enhanced Tracking Protection |
| FORCE_DARK_CONTENT | ✅ algorithmic darkening (+ fallback) | ✅ via a built-in extension or preferred colour scheme |
| FIND_IN_PAGE, DESKTOP_MODE, THUMBNAILS, SESSION_STATE, FULLSCREEN | ✅ | ✅ |

## Adding GeckoView (for extensions)

1. Add Mozilla's Maven repo to `settings.gradle.kts`: `maven("https://maven.mozilla.org/maven2/")`. GeckoView is **not** on Google Maven or Maven Central.
2. Create `:engine:gecko` (copy `engine/webview/build.gradle.kts`) depending on `org.mozilla.geckoview:geckoview:<version>`. Expect about 50–90 MB per ABI. Use ABI splits or an App Bundle.
3. Implement the contract:
   - `GeckoEngine` holds one `GeckoRuntime`. `settings` maps to `GeckoRuntimeSettings`/`ContentBlocking.Settings`.
   - `GeckoEngineSession` wraps `GeckoSession`. `SessionConfig.storage` → `GeckoSessionSettings.contextId` / `usePrivateMode`.
   - The `GeckoSession` delegates (Navigation/Progress/Content/Prompt/Permission) translate into `SessionDelegate` calls.
   - `GeckoEngineView` wraps a single `GeckoView`; `render()` calls `setSession`.
   - `GeckoExtensionManager` wraps `runtime.webExtensionController` (`install`, `enable`/`disable`, `uninstall`, `setAllowedInPrivateBrowsing`, `ActionDelegate` → `ExtensionAction`).
4. In `data/AppContainer.kt`, change the one line that constructs the engine. To ship both, use product flavors (`webview`, `gecko`) so each APK only contains one engine.
5. Turn the menu sheet's **Extensions** chip into the extension manager UI when `engine.supports(EXTENSIONS)`.
