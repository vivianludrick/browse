# Browse: design language

This document is the source of truth for how Browse looks. It comes from `mobile_browser_concept.png`. Per-screen crops are in `docs/design/screens/`.

**How these values were derived.** Colours were sampled from the mockup pixels (5×5 averages, with the darkest pixel used for text). Sizes were measured at about 1.42 px per dp, assuming a 412 dp wide phone, then snapped to a **4 dp grid**. The mockup is a rendered concept, not a pixel-perfect spec. When this doc and the image disagree by a few dp, follow this doc.

All tokens live in code under `com.vivianludrick.browse.ui.theme`:
- `Color.kt`: raw palette and M3 colour schemes.
- `Type.kt`: type scale.
- `Tokens.kt`: spacing, sizes, shapes, elevation and gradients, as `BrowseTokens`.

**Never hard-code a dp, sp or colour in a screen.** If a token you need is missing, add it to `Tokens.kt`.

---

## 1. Principles

1. **Calm and light.** Cool off-white background, white cards, low-saturation slate-blue accent. Colour is reserved for favicons, thumbnails and the profile gradient.
2. **Soft geometry.** Everything is rounded. Controls are pills or circles, cards are 16–20 dp squircles, and sheets have 28 dp top corners.
3. **Content first, chrome floats.** While browsing, the page fills the screen and the controls float as separate pills at the bottom, within thumb reach.
4. **Cards on a tinted canvas.** Lists are made of individual white cards with a whisper-soft shadow, never divider lines. The only dividers are the inset rules in the Recent Searches list.
5. **Profiles are spaces.** Personal and Work have their own tabs, pins, history and bookmarks. The profile name is the largest type on screen, and the gradient carries the profile's identity.

---

## 2. Colour

### 2.1 Light palette (sampled)

| Token | Hex | Sampled from | M3 role |
|---|---|---|---|
| `canvas` | `#F3F2F7` | Tabs, Downloads and History background | `background`, `surface` |
| `card` | `#FFFFFF` | Tab cards, pinned tiles, list cards | `surfaceContainerLowest` |
| `sheet` | `#FFFFFF` | Menu sheet | `surfaceContainerLow` *(see note)* |
| `field` | `#EAEDF1` | URL field in sheet, off chips, round buttons, Downloads/History pills | `surfaceContainerHigh` |
| `fieldSubtle` | `#F3F5F9` | Floating URL pill on the browsing screen | `surfaceContainer` |
| `iconTile` | `#F4F3F8` | Favicon/file-icon backing tile inside list cards | `surfaceContainer` |
| `accent` | `#5A7C9A` | Download progress ring, active timeline dot | `primary` |
| `onAccent` | `#FFFFFF` | — | `onPrimary` |
| `accentContainer` | `#B8C9D0` | Settings button in menu | `primaryContainer` |
| `onAccentContainer` | `#12212A` | — | `onPrimaryContainer` |
| `sliderActive` | `#AABCC8` | Text-size slider fill and thumb | `secondary` |
| `sliderTrack` | `#D9E2E5` | Text-size slider track | `secondaryContainer` *(slider only)* |
| `mint` | `#C6E2D3` | Toggle chip **on** (Extensions, Ad Blocker) | `tertiaryContainer` |
| `onMint` | `#0B2A1F` | Text on mint chip | `onTertiaryContainer` |
| `mintIcon` | `#447063` | Icon on mint chip | `tertiary` |
| `link` | `#3658A9` | Inline links in page content | — (web content only) |
| `textPrimary` | `#12121A` | Titles, card titles, body | `onBackground`, `onSurface` |
| `textSecondary` | `#454550` | Meta lines (`wikipedia.org • 10:42 AM`) | `onSurfaceVariant` |
| `textTertiary` | `#6E6F76` | Inactive profile name, caps section labels, count badges | `outline` |
| `hairline` | `#E1E4EA` | Timeline rail, Recent Searches dividers | `outlineVariant` |
| `scrim` | `#000000` @ 14 % | Page dimmed behind the menu sheet (white → `#DBDBDB`) | `scrim` |

> Note: the new-tab sheet is a translucent white (`#F4F3F3` sampled) over the gradient. Use `card` at 88 % alpha.

### 2.2 Profile gradients

The new-tab page header is a soft multi-stop mesh gradient. It is rendered as **three overlapping radial gradients** on a linear base, so it reads as "aurora" rather than stripes.

| Profile | Base (linear, top → bottom) | Radial blobs |
|---|---|---|
| **Personal** (sampled) | `#DDC1E7` → `#F5CBBA` | pink `#F9BCBB` (left, 35 % down), lavender `#D1C8F2` (top-right), sky `#C9E5F7` (right, 60 % down) |
| **Work** *(proposed, not in mockup)* | `#C9DCEB` → `#D6EADF` | teal `#BFE3E0` (left), periwinkle `#C8D0F2` (top-right), mint `#D3ECCB` (right) |
| **Incognito** *(proposed)* | `#2B2C33` → `#1C1D22` | slate `#3A3F4F` (left), plum `#3B3346` (right) |

Each new profile picks the next preset from `BrowseTokens.profileGradients`.

### 2.3 Dark palette (proposed; the mockup is light only)

| Token | Hex |
|---|---|
| `canvas` | `#121317` |
| `card` | `#1E1F24` |
| `field` | `#2B2E34` |
| `fieldSubtle` | `#24262B` |
| `iconTile` | `#2A2B31` |
| `accent` | `#9DB8CF` |
| `accentContainer` | `#34495A` |
| `sliderActive` / `sliderTrack` | `#8EA5B5` / `#2F393F` |
| `mint` / `onMint` / `mintIcon` | `#244236` / `#CBEBDA` / `#8FC4AE` |
| `textPrimary` / `textSecondary` / `textTertiary` | `#E6E6EC` / `#B4B5BE` / `#8A8B93` |
| `hairline` | `#33363D` |

Dynamic colour (Material You) is **off**. The slate/mint identity is the brand.

---

## 3. Typography

**Family:** the system sans (Roboto / Google Sans on Pixel), via `FontFamily.Default`. No bundled fonts.

| Style (M3 slot) | Size / line height | Weight | Tracking | Used for |
|---|---|---|---|---|
| `displaySmall` | 32 / 40 sp | Normal (400) | 0 | Active profile name ("Personal") |
| `headlineSmall` | 24 / 32 sp | Normal | 0 | Inactive profile name peeking ("Work"), in `textTertiary` at 20 sp (`titleLarge`) |
| `titleLarge` | 22 / 28 sp | Medium (500) | 0 | Screen titles: Downloads, History, Bookmarks |
| `titleMedium` | 16 / 24 sp | Medium | 0.1 | Section headers: Active, Today, Favorites, All Bookmarks; menu chip labels; card titles in Downloads |
| `titleSmall` | 14 / 20 sp | Medium | 0.1 | Card titles in History, Bookmarks and tab cards |
| `bodyLarge` | 16 / 24 sp | Normal | 0.15 | Search input, URL text, Recent Search rows |
| `bodyMedium` | 14 / 20 sp | Normal | 0.1 | Download meta, button labels |
| `bodySmall` | 12 / 16 sp | Normal | 0.2 | Card meta (domain • time), tab snippet text |
| `labelMedium` | 12 / 16 sp | Medium | 0.4 | Tile labels under icons (Wikipedia, Bookmark, Share) |
| `labelSmall` | 11 / 16 sp | Medium | **1.0, UPPERCASE** | Caps section labels: PINNED TABS, RECENT SEARCHES |

Rules:
- Titles never wrap past 2 lines. Meta lines are always 1 line with ellipsis.
- The meta separator is ` • ` (space, U+2022, space).
- Inactive or secondary text uses colour (`textSecondary` / `textTertiary`), never alpha.

---

## 4. Spacing and layout

Base unit is **4 dp**. Spacing tokens are in `BrowseTokens.Space`:

| Token | dp | Use |
|---|---|---|
| `xxs` | 2 | Title ↔ meta line inside a card |
| `xs` | 4 | Icon ↔ label in tiles |
| `sm` | 8 | Gap between favicon and title in tab cards |
| `md` | 12 | **Grid gutter** (tiles, cards, chips); vertical gap between list cards; card inner padding (compact) |
| `lg` | 16 | Card inner padding (standard); gap section header → content |
| `xl` | 20 | **Screen horizontal margin** |
| `xxl` | 24 | Gap between sections |
| `xxxl` | 32 | Large breathing room (above a profile title) |

Layout rules:
- **Screen margin:** 20 dp left and right on every full screen and sheet.
- **Grids:** pinned / favourite tiles are a **4-column** grid. Tab cards and bookmark cards are a **2-column** grid. All gutters are 12 dp.
- **Top app bar** (Downloads, History, Bookmarks): 64 dp tall, back arrow at 20 dp margin, 16 dp between arrow and title. The search bar sits 8 dp below the app bar, and the first section header 24 dp below that.
- **Edge to edge:** content draws behind the system bars. Apply `WindowInsets.safeDrawing` padding to content, not to backgrounds or gradients.

---

## 5. Shape

All shapes are `RoundedCornerShape`. Pills use `CircleShape` / 50 %.

| Token | Radius | Applied to |
|---|---|---|
| `shapeXs` | 8 dp | Count badges inside thumbnails ("4 tabs") are **pills**. Use `xs` for small image thumbnails inside cards |
| `shapeSm` | 12 dp | Favicon/file icon backing tile (40–48 dp), in-card thumbnails |
| `shapeMd` | 16 dp | Pinned / favourite tiles, list cards (Downloads, History) |
| `shapeLg` | 20 dp | Tab cards, bookmark cards, folder cards |
| `shapeXl` | 28 dp | Bottom-sheet top corners (menu sheet, new-tab sheet) |
| `pill` | 50 % | Search bars, URL field, toggle chips, action pills, Settings button, floating URL pill, count badges |
| `circle` | 50 % | Floating back / tab-count / + / settings buttons, round action buttons, incognito button |

---

## 6. Elevation and depth

There are no hard borders. Depth comes from the canvas/card contrast plus a very diffuse shadow:

| Token | Spec | Use |
|---|---|---|
| `elevationCard` | `shadow(elevation = 2.dp, ambient = black 4 %, spot = black 6 %)` | Tiles, cards, search bars on canvas |
| `elevationFloating` | `shadow(elevation = 6.dp, ambient = black 6 %, spot = black 10 %)` | Floating bottom controls over web content |
| `elevationSheet` | Tonal only, with the scrim behind | Bottom sheets |

The `Modifier.browseCard(shape)` helper in `ui/components` applies the shadow, clip and background together.

---

## 7. Iconography

- **Material Symbols Rounded**, filled where the mockup shows filled glyphs (star, gear, puzzle, moon) and outlined elsewhere (search, history, folder, download). Use `Icons.Rounded.*` / `Icons.Outlined.*` from `material-icons-extended`.
- Sizes:
  - 24 dp default.
  - 20 dp inside chips, pills and the search field.
  - 18 dp for in-card meta icons (folder glyph before "Research").
- Icon colour defaults to `textPrimary`. Use `mintIcon` on mint chips and `textSecondary` for leading icons in fields.
- **Favicons:** 20 dp glyph in tab-card and bookmark-card headers. In list rows they are 28 dp, centred in a 40 dp `iconTile` with `shapeSm`. Pinned tiles show a 32 dp icon above a 12 sp label.
  - Fallback: the first letter of the site name, in `titleMedium`, on a tint derived from the host hash.

---

## 8. Motion

These follow Material 3 motion. Use the ready-made specs in `ui/theme/BrowseMotion.kt`; never write raw `tween`s in screens.

| Token | Value | Use |
|---|---|---|
| `short` | 150 ms, standard curve | Colour/state changes (chip toggles), small fades |
| `medium` | 300 ms, standard `(0.2, 0, 0, 1)` | In-place changes: shared-axis moves, header resize |
| `long` | 400 ms, emphasized **decelerate** `(0.05, 0.7, 0.1, 1)` | Things **arriving**: screens, controls appearing |
| `exit` | 200 ms, emphasized **accelerate** `(0.3, 0, 0.8, 0.15)` | Things **leaving**: always quicker than enter |

| Transition | Spec |
|---|---|
| Browser ⇄ Tabs | **Zoom.** The page scales to 0.92 and fades out; the grid settles in from 1.06. Reversed on back, including predictive back. |
| Push/pop sub-screens (History, Downloads, Bookmarks, folders, Settings) and folder levels in Tabs | **Shared axis X.** A slide of about 10 % of the width plus a fade-through (the old content fades out in 90 ms, then the new content fades in). Pops mirror pushes. |
| Sheets (menu, search drawer over a page, Spaces) | M3 `ModalBottomSheet`: drag or fling to dismiss, scrim, predictive back. All sheets behave identically. |
| Floating controls | Slide plus fade, enter `long`/exit `exit`. They hide after about 32 dp of continuous scroll down and show after about 32 dp of scroll up; a reversal resets the count, so jitter doesn't flicker them. |
| Profile switch | Horizontal pager. The gradient cross-fades with pager progress, and switching to or from incognito fades over `long`. |
| List item add/remove | `animateItem()` |

---|---|---|
| `durationShort` | 150 ms | Chip toggle colour, pressed state |
| `durationMedium` | 250 ms | Sheet expand, profile pager settle, card enter/exit |
| `durationLong` | 400 ms | Gradient cross-fade between profiles |
| Easing | M3 emphasized (`FastOutSlowIn`) | All of the above |

- The profile switch is a horizontal pager. The gradient cross-fades with pager progress, and the title row slides (the next profile's name peeks at the right in `textTertiary`).
- Closing a tab card: fade + shrink (`animateItem()`).

---

## 9. Component specs

### 9.1 Floating bottom controls (browsing screen, screen 1)
- The row floats 12 dp above the navigation bar inset, with a 20 dp horizontal margin.
- **Back:** 52 dp `circle`, `card` colour, `elevationFloating`, `chevron_left` 24 dp.
- **URL pill:** fills the remaining width with 12 dp gaps. 52 dp tall, `pill`, `fieldSubtle` with `elevationFloating`. Content is centred: lock 16 dp in `textSecondary`, then the **host only** in `bodyLarge`.
  - Tap opens the menu sheet.
  - Swipe up also opens it.
  - Long-press copies the URL.
- **Tab count:** 52 dp `circle`. Inside is a 22 dp rounded square outline (1.5 dp stroke, 6 dp radius) with the count in `labelMedium`.
  - Tap opens the Tabs overview.

### 9.2 Menu sheet (screen 2)
- Modal bottom sheet. `sheet` colour, `shapeXl` top, drag handle 32×4 dp in `hairline`. Padding is 20 dp horizontal, 8 dp top, 24 dp bottom (plus the navigation inset).
- The vertical rhythm between blocks is 20 dp. Blocks in order:
  1. **URL field:** 48 dp `pill` in `field`, lock 16 dp, full URL without the scheme in `bodyLarge`, single line, ellipsised in the middle. Tap → edit/search.
  2. **Text Size (NN%):** `titleSmall` label, then a slider. The custom track is 32 dp tall, `pill`: `sliderTrack` with an `sliderActive` fill. The thumb is a 28 dp circle in `sliderActive` with a 3 dp white ring. Range 50–200 %, step 10.
  3. **Toggle chips:** a 2×2 grid with 12 dp gutter. Each chip is 56 dp tall, `pill`, with a 20 dp icon, 12 dp gap and a `titleMedium` label, left-aligned with 20 dp start padding.
     - **On:** `mint` with `mintIcon` and `onMint` text.
     - **Off:** `field` with `textPrimary`.
     - Chips: Extensions, Desktop site, Ad Blocker, Dark Theme.
  4. **Round actions:** 4 equal columns, each a 52 dp `circle` in `field` with a 24 dp icon, then `xs` and a `labelMedium` label. Actions: Bookmark (star; filled when the page is bookmarked), Share, Translate, Find in Page.
  5. **Action pills:** 2 columns, 48 dp, `pill`, `field`, icon 20 dp + `bodyLarge` label, centred. Pills: Downloads, History.
  6. **Settings:** full width, 52 dp, `pill`, `accentContainer`, gear icon + label, centred.

### 9.3 New-tab page (screen 3)
- Full-bleed profile gradient behind the status bar, filling the top ≈40 %.
- **Profile title row:** 32 dp below the status bar inset. The active name is centred in `displaySmall`. The next profile's name peeks at the right edge in `titleLarge` / `textTertiary` (the previous profile's name likewise at the left). Swipe horizontally or tap a name to switch.
- **Sheet:** starts at about 40 % of the height. Translucent `card` (88 %), `shapeXl` top, drag handle. Content padding is 20 dp.
  - **Search field:** 52 dp `pill`, `card`, `elevationCard`.
    - Leading search icon 20 dp in `textSecondary`.
    - Placeholder "Search or ask anything..." in `bodyLarge` / `textSecondary`.
    - Trailing icons: ✨ sparkle (AI ask, placeholder) and 👓 incognito glasses, 20 dp each with 16 dp between them.
  - **PINNED TABS:** `labelSmall` caps in `textTertiary`, 24 dp above, 12 dp below.
    - The grid is 4 columns × N rows of tiles, 12 dp gutter.
    - **Tile:** about 72 dp tall (aspect ≈ 1.1 : 1), `shapeMd`, `card`, `elevationCard`. Icon 32 dp, then `xs`, then the label in `labelMedium`, single line.
  - **RECENT SEARCHES:** caps label as above. Rows are 48 dp: history-clock icon 20 dp, 16 dp gap, text in `bodyLarge`. A `hairline` divider is inset to start under the text (not under the icon), and there's no divider after the last row.
- **Footer:** a pencil (edit pins) icon and page-indicator dots for the profiles. The active dot is a 16×6 dp pill in `textTertiary`; inactive dots are 6 dp circles in `hairline`.

### 9.4 Tabs overview (screen 5): profiles live here
- `canvas` background.
- **Header row:** 64 dp tall.
  - **Incognito button:** 44 dp `circle`, `field` colour, glasses + hat glyph, at the left. Toggles the incognito space.
  - **Profile title:** centred, `displaySmall`.
  - **Next profile name:** peeks at the right edge (`titleLarge`, `textTertiary`). Same pager behaviour as 9.3.
- **Pinned grid:** same tiles as 9.3, with a 20 dp margin.
- **Tab grid:** 2 columns, 12 dp gutter, cards about 108 dp tall, `shapeLg`, `card`, `elevationCard`, padding 12 dp.
  - **Tab card:** header row with a 16 dp favicon, 8 dp gap, site name in `titleSmall`, and a ✕ (18 dp, `textSecondary`) at the end. Below it:
    - Page title in `titleSmall`, 1–2 lines.
    - Snippet in `bodySmall` / `textSecondary`, up to 3 lines.
    - An optional 48×64 dp thumbnail at the bottom-right with `shapeSm`, when a capture exists.
  - **Group card:** header with a folder outline icon and the group name. The body is 2–3 stacked, slightly rotated or offset thumbnails filling the card bottom, with a **count badge** ("4 tabs") over the top-left: a `pill` in `card` at 92 %, `labelMedium` / `textTertiary`, padding 10×4 dp.
  - The current tab's card has a 2 dp `accent` outline.
- **Floating bottom bar:** three 56 dp circles in `card` with `elevationFloating`, laid out SpaceBetween with a 20 dp margin: back (return to the page), + (new tab), gear (settings).

### 9.5 Downloads (screen 6)
- Top app bar (4 Layout rules), then a **search bar**: 52 dp `pill`, `card`, `elevationCard`, with a leading search icon, placeholder "Search downloads...", and a trailing tune (filter) icon.
- **Sections:** "Active", "Today", "Yesterday", then a weekday or date. Each header is `titleMedium`, 24 dp above and 12 dp below.
- **Row card:** 76 dp tall, `shapeMd`, `card`, `elevationCard`, padding 12 dp, 12 dp vertical gap between cards.
  - **Leading:** a 52 dp square, `shapeSm`. For images and video it shows the thumbnail, with a play glyph on video. Other files get an `iconTile` with a file-type icon (code `<>`, pdf, archive, generic).
  - **Text:** title in `titleMedium`, single line, ellipsised in the middle. Meta in `bodyMedium` / `textSecondary`: `12.4 MB • figma.com • Completed`.
  - **Active rows:** meta is `482 MB / 1.1 GB • 18 MB/s`, and a 40 dp **circular progress** (3 dp stroke, `accent` on `hairline`) shows the percentage inside in `labelSmall`.
  - **Trailing:** a ⋮ overflow menu (Open, Share, Copy link, Delete; Pause/Cancel when active).

### 9.6 History (screen 7)
- Top app bar and search bar as in Downloads ("Search history...").
- **Timeline:** a 2 dp `hairline` rail runs down the left at x = 20 dp + 6 dp. Each day header has a 12 dp ring node on the rail: filled `accent` with a white centre for Today, and an outline ring for the other days. The header text is `titleMedium`, 12 dp right of the node.
- **Cards** are indented 28 dp from the rail. Each is 60 dp tall, `shapeMd`, `card`, `elevationCard`, with a 10 dp vertical gap.
  - Leading 40 dp `iconTile` with the favicon.
  - Title in `titleSmall`, max 2 lines.
  - Meta `youtube.com • 9:15 AM` in `bodySmall` / `textSecondary`.
  - ⋮ menu: Open in new tab, Copy link, Delete.

### 9.7 Bookmarks (screen 8)
- Top app bar, then a search bar. The search bar here is `field`-coloured instead of `card`, and that variant is fine everywhere.
- **Favorites:** `titleMedium` header, then a 4-column tile grid identical to the pinned tiles. Favourites are the profile's pinned sites.
- **All Bookmarks:** `titleMedium` header, then a 2-column grid, 12 dp gutter, cards about 112 dp tall, `shapeLg`.
  - **Folder card:** folder glyph + name in `titleSmall` + ⋮. The body has stacked thumbnails and a "6 bookmarks" count badge, styled as in 9.4.
  - **Bookmark card:** favicon 18 dp + ⋮, then the title in `titleSmall` (max 2 lines), then `wikipedia.org • Saved` in `bodySmall` / `textSecondary`.

### 9.8 Shared states
- **Empty states:** a centred 48 dp outlined icon in `textTertiary`, a `titleMedium` line, and a `bodyMedium` hint in `textSecondary`.
- **Pressed:** default M3 ripple, clipped to the component shape.
- **Touch targets:** at least 48 dp, even when the glyph is smaller (✕ on cards, ⋮).

---

## 10. Accessibility
- Text contrast: `textPrimary` on `canvas` ≈ 17 : 1 and `textSecondary` on `card` ≈ 9 : 1, both passing AA. `textTertiary` on `canvas` ≈ 4.7 : 1, so it is AA only for text of 14 sp or larger and for labels.
- Every icon-only control has a `contentDescription`. Toggle chips expose `Role.Switch` with their state.
- Respect the system font scale: never use fixed-height text containers. Cards grow with their content (heights above are minimums).
