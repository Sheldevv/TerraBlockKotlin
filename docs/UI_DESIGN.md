# TerraBlock UI — Design

Status: **implemented**; this document is now the reference for what was built and what was left out
(see *Implementation notes* at the end). Pixel sizes assume a 1280×720 window unless stated.

## Why it needs a redesign

Not a taste complaint — a parts inventory. Every screen was ported one-for-one from the LÖVE build, so
each one re-invented its own layout, colours and font sizes. The concrete list:

| Problem | Where | Evidence in the code |
|---|---|---|
| Default raylib font, no scaling | all text | `Draw.text` calls `Raylib.DrawText`, which uses the built-in 10px bitmap font; anything above ~20 is a blurred upscale |
| 8 font sizes, no scale | everywhere | 16, 18, 20, 24, 32, 36, 40, plus raw ints in `Icons`, `Hud`, `BoardEditor` |
| Panels are one flat fill | every screen | `Icons.panel()` is a single rounded rect with a 1px outline; no depth, no elevation, no header band |
| Colours typed per call site | ~40 places | `Rgb(0.55f, 0.65f, 0.78f)` muting appears in `WorldSelectUi`, `ModsUi`, `Widgets` with slightly different values |
| Buttons have no size/role system | `Widgets.button` | default 40px high, text left-padded by an arbitrary 14px, no icon slot, no primary/secondary/danger distinction beyond two ad-hoc `Style`s |
| Layouts are hardcoded pixel offsets | `MenuUi`, `WorldSelectUi`, `ModsUi`, `StationUi` | `by + (bh + gap) * 3`, `px + 540f`, `py + 274f` |
| Tab bars are buttons in a row | `StationUi` | seven category buttons each `catW - 4` wide, no indicator, no overflow for more categories |
| Lists have no scroll affordance | `WorldSelectUi`, `ModsUi`, craft list | truncate silently at `maxRows`; craft list says "scroll: wheel" in 12px grey |
| Tooltips are ad-hoc | `SlotUi`, `Hud` | a rounded rect at `mouse + 12`, clipped at screen edges, one line only |
| Two different modal backgrounds | menus | `Icons.panel` for screens, `Menus.panelAt` for modals, `Draw.rect(0,0,sw,sh, 0.72)` for overlays — three shades of the same thing |
| Destructive actions are a button | world select | "Del" deletes a world on a single click |
| No focus or keyboard navigation | all | tabs/Escape only; arrows, Enter and Tab do nothing in menus |
| Help text is a debug line | `Hud.draw` | the controls line at 0.35 alpha, 16px, bottom-left |
| Board editor is a separate visual language | `BoardEditor` | its own palette colours (`Rgb(0.20f, 0.42f, 0.62f)` selection), its own hit-testing, 418 lines |

The redesign is one design system applied everywhere, not fourteen screens restyled one at a time.
The two logic editors were rebuilt on the same tokens as the rest of the UI (see `LOGIC_DESIGN.md`),
so the row above is now history rather than a description of the current code.

## Design pillars

1. **One palette, one type scale, one spacing unit.** A screen is composed of tokens, never literals.
2. **The world stays visible.** Menus and overlays are translucent chrome over the game, not opaque
   full-screen fills, except where a decision needs focus (world create, mods).
3. **Hit targets and text scale with the window.** A 4K monitor and a 1280×720 laptop get the same
   composition, not the same pixels.
4. **Every action is reachable with the mouse and the keyboard.** Menus are focusable; lists scroll
   with the wheel and the arrow keys.
5. **Destructive things ask first.** Deleting a world is a confirm modal with the world's name.
6. **Mods draw with the same system.** `client-api` exposes the same `Theme`, `Widgets` and `Draw` the
   game uses, so a modded screen cannot look foreign.

## Tokens

```kotlin
object Theme {
    // Colour: one ramp, named by role, not by hex.
    val bg        = Rgb(0.055f, 0.070f, 0.098f)   // app background
    val surface   = Rgb(0.090f, 0.110f, 0.145f)   // panels
    val surfaceHi = Rgb(0.130f, 0.160f, 0.205f)   // hovered rows, raised cards
    val surfaceLo = Rgb(0.030f, 0.040f, 0.058f)   // wells (slot backgrounds, code areas)
    val border    = Rgb(0.220f, 0.270f, 0.340f)
    val borderHi  = Rgb(0.380f, 0.470f, 0.580f)

    val text      = Rgb(0.930f, 0.950f, 0.980f)
    val textMuted = Rgb(0.600f, 0.660f, 0.750f)   // one muted value, replacing ~40 variants
    val textDim   = Rgb(0.420f, 0.470f, 0.550f)

    val accent    = Rgb(0.380f, 0.780f, 0.560f)   // the existing "TerraBlock green", kept
    val accentInk = Rgb(0.030f, 0.090f, 0.050f)   // text on accent
    val gold      = Rgb(0.980f, 0.800f, 0.290f)   // selection, hotbar highlight
    val info      = Rgb(0.450f, 0.820f, 0.960f)   // station header, headings in panels
    val danger    = Rgb(0.880f, 0.280f, 0.300f)
    val dangerBg  = Rgb(0.230f, 0.080f, 0.100f)

    // Type: five roles. Sizes are logical; Renderer scales by uiScale.
    val display   = 40   // title screen only
    val heading   = 26   // screen titles
    val body      = 18   // default
    val label     = 15   // field labels, table headers, button text
    val caption   = 13   // hints, counts, breadcrumbs

    // Spacing: a 4px base grid.
    const val xs  = 4;  const val sm = 8;  const val md = 12
    const val lg  = 16; const val xl = 24; const val xxl = 32

    val radius    = 6f    // panels
    val radiusSm  = 3f    // slots, buttons
    val rowHeight = 36f
    val controlH  = 40f
}
```

The palette keeps the current identity (dark blue-grey, green accent, gold selection) and fixes only
the parts that are inconsistent. Nothing becomes a new brand.

## Type

**Use one real font, atlased at the sizes the game needs.** raylib's default is a 10px bitmap font
scaled up; that is why every heading looks soft. The plan:

* Ship an open, blocky font with the game — *Silkscreen* or *PixelOperator* (both OFL) — loaded once
  as a texture atlas at three pixel sizes: 1× (13–20px text), 2× (26–40px headings), 3× (title).
  `SetTextureFilter(POINT)` keeps it crisp; no runtime vector rasterisation, so start-up cost is one
  image load.
* `Renderer.text(text, x, y, role, colour)` takes a role, not a size. `Draw.text` stays as the low-level
  primitive but no UI file calls it directly after the migration.
* A font atlas also means true kerning, measured line heights and a real text wrap that accounts for
  the blocky glyph widths.
* Fallback: if the font file is missing, fall back to the current default so the game still boots.

## Layout system

Three primitives replace hardcoded offsets:

* **`Box`** — a rect plus padding, with `inset(x)` / `splitVertical(gap)` / `grid(cols, rows, gap)`
  helpers. Every screen computes its regions once per frame from the window size:
  `val root = Box(0,0,sw,sh).centered(maxW = 720f, maxH = sh - 160f)`.
* **`Stack` / `columns`** — vertical and horizontal flow with a fixed gap, so `by + (bh + gap) * 3`
  becomes `buttons.column(gap = Theme.md)`.
* **`uiScale`** — `min(sw / 1280, sh / 720)` clamped to `0.75..2.0`, applied to radii, spacing and font
  sizes (not to logical layout units). `SlotUi.autoScale` already proves the idea; it becomes global
  and consistent instead of inventory-only.

## Components

Rebuilt in `ui/Widgets.kt` (and promoted into `client-api` for mods):

| Component | Behaviour |
|---|---|
| `Panel` | surface fill, 1px border, optional header band with title + right-side hint; `elevated` variant adds a soft shadow (a 3px dark rect offset, cheap) |
| `Button` | variants `primary` (accent fill), `secondary` (surface fill), `ghost` (border only), `danger`; sizes `sm`/`md`; optional leading icon (block/item sprite) and trailing key hint chip |
| `IconButton` | square, tooltip on hover |
| `Tabs` | underline indicator sliding to the active tab; equal-width, with overflow scroll when tabs exceed width |
| `List` | rows with hover highlight, selection, optional icon column; wheel + arrow keys; a real scrollbar rail drawn when content overflows |
| `TextField` | surface-lo fill, label above, focus ring in accent, caret blink, selection highlight |
| `Checkbox` / `Slider` / `Select` | needed for Settings and world creation |
| `Tooltip` | multi-line, flips to the left/up at screen edges, with title + muted body |
| `Modal` | dims to 0.55, centred card with header, content, footer buttons right-aligned; Escape cancels, Enter confirms the default |
| `Toast` / `StatusLine` | bottom-centre, stack up to 3, fade out |
| `Confirm` | `Confirm("Delete world 424242?", danger = true)` — used by delete and quit-to-menu |
| `KeyHint` | small rounded chip `F5` / `Esc`; used in footers and the help overlay |

Focus model: each screen owns an ordered focus list; Tab/Shift-Tab move, arrows move within a list, Enter
activates, Escape goes back one level. Hovering a focusable element does not steal focus, so the two
input methods never fight.

## Screens

### Title (`MenuUi`)

The current version is a heading, a subtitle, four stacked 260px buttons and a version string. New:

```
┌──────────────────────────────────────────────────────────────┐
│                                                              │
│              T E R R A B L O C K                             │  display font, accent
│              a sandbox that keeps growing                    │  caption, muted
│                                                              │
│              ┌────────────────────────┐                      │
│              │  ▶  Single Player     │  primary             │
│              ├────────────────────────┤                      │
│              │     Multiplayer        │  secondary           │
│              ├────────────────────────┤                      │
│              │     Mods & Packs       │  secondary  [3]      │  badge = loaded mods
│              ├────────────────────────┤                      │
│              │     Settings           │  secondary           │  NEW (keybinds, video, audio)
│              ├────────────────────────┤                      │
│              │     Touch Grass        │  ghost, muted        │
│              └────────────────────────┘                      │
│                                                              │
│  v1.0 · 64 sprites · 3 mods              [gear]  [gate]      │  bottom bar: icon buttons
└──────────────────────────────────────────────────────────────┘
```

Background is a **slow parallax of the real world renderer** (a fixed seed, scrolling sky with generic
blocks at 0.3× camera speed), not a flat rect with two hairlines. It costs one extra world draw and
makes the first screen look like the game instead of a form.

Multiplayer input moves from a second screen anyway (it already lives in `NetClient`), so it becomes a
proper modal with connect/disconnect state, a recent-servers list (`~/.terrablock/servers.json`) and an
inline error area — no more status string at a fixed `py + 274f`.

Touch Grass stays, but as a quiet ghost button at the bottom rather than a fourth equal-sized choice.

### World Select

A card list instead of a bare table, with a confirmed delete:

```
┌─ Worlds ─────────────────────────────────────────── New World ┐
│ ┌──────────────────────────────────────────────────────────┐  │
│ │ 424242            Survival · hostiles     12/03 14:22    │  │  hover: surfaceHi
│ │ seed · creative/survival pill · relative date · mods pill│  │
│ │                                        [Play ▶]  [⋯]    │  │
│ └──────────────────────────────────────────────────────────┘  │
│ ┌──────────────────────────────────────────────────────────┐  │
│ │ 777               Creative                11/30 09:10    │  │
│ └──────────────────────────────────────────────────────────┘  │
│                                              ▐ scroll rail ▌  │
├───────────────────────────────────────────────────────────────┤
│ [Back]                                     [Refresh]          │
└───────────────────────────────────────────────────────────────┘
```

* Each row is a card: seed in heading type, a mode pill, an "unmodified for 3 days" caption, and mod
  badges when `META` names packs.
* `Del` moves into a `⋯` overflow menu → **Delete world…** → confirm modal naming the seed. This is a
  behaviour change, and the right one.
* Double-click or Enter on a focused row plays it.
* Empty state gets a real illustration (a generic block sprite grid) plus one primary button.

### World Create

Currently a form with widget calls inline. New: a two-column layout — left the form (seed with a
**Randomise** button and a live "this seed is a desert" hint from a cheap preview), right a live
preview thumbnail rendered off a few chunks at 1/8 scale. Game mode is a segmented control, hostiles a
switch. Primary "Create World" bottom-right.

### In-game HUD

The HUD is the screen the player stares at most, and it is currently a set of rounded rects pinned to
fixed coordinates.

```
┌──────────────────────────────────────────────────────────────┐
│  ♥ ♥  ♡      ▰▰▰▰▰▰▱▱  Food     Day 3 · 06:12   ☾  │  icons + pips, not bars
│                                                              │
│                                                              │
│                     ... world ...                            │
│                                                              │
│                   ┌──────────────┐                           │
│  [E] Open chest   │ Ruby         │                           │  context prompt, muted chip
│                   └──────────────┘                           │
│            ┌──┬──┬──┬──┬──┬──┬──┬──┬──┬──┐                   │
│            │ 1│ 2│ 3│ 4│ 5│ 6│ 7│ 8│ 9│ 0│                   │  hotbar, gold ring on active
│            └──┴──┴──┴──┴──┴──┴──┴──┴──┴──┘                   │
│                    Wood Pickaxe          F1 help · Tab inv   │  item name on change only
└──────────────────────────────────────────────────────────────┘
```

* Health and hunger become **icon rows** (hearts, drumsticks) with half-pip granularity — sprite-based,
  like the block art already is, so they belong to the same visual world. Fall back to a bar if the
  icons are missing (`Icons` already has a procedural path).
* The day/night indicator becomes a small **clock arc** with the phase name, top-right, replacing the
  bare word "Dusk".
* The controls line at 0.35 alpha disappears from the HUD and becomes a **F1 help overlay**: a
  two-column keybind sheet using `KeyHint` chips. Keep a one-line "F1 help" hint in the corner.
* Item-name-on-change only shows for ~1.5s after switching slots instead of always.
* Mining progress moves from a bar floating over the tile to a **crack overlay on the block sprite**
  (3 generated crack stages drawn as dark triangle segments at 1/3, 2/3, full progress).

### Inventory & Station

Both are the same panel family, so they share one layout:

```
┌─ Inventory ────────────────────────────────────── E / Esc ─┐
│  search: [________________]              sort: [Type ▾]    │  NEW: search + sort
│  ┌────┬────┬────┬────┬────┬────┬────┬────┬────┬────┐       │
│  │    │    │    │    │    │    │    │    │    │    │       │  slots: surfaceLo,
│  ├────┼────┼────┼────┼────┼────┼────┼────┼────┼────┤       │  radiusSm, border
│  ...                                                       │
│  ┌──────────────────────────── separator ──────────┐       │
│  │ 1  │ 2  │ 3  │ 4  │ 5  │ 6  │ 7  │ 8  │ 9  │ 0  │       │  hotbar row
│  └────┴────┴────┴────┴────┴────┴────┴────┴────┴────┘       │
│  Wood Pickaxe · Pickaxe · Speed 1.0 · Power 1.0            │  item detail strip when hovering
└────────────────────────────────────────────────────────────┘
```

* Slots get a consistent 44px cell, `radiusSm`, and a **selection/hover ring** instead of a second
  nested rounded rect.
* The hover detail strip replaces the floating one-line tooltip inside panels: name, category and the
  relevant stat. The floating `Tooltip` stays for the world and the hotbar.
* Station's seven category buttons become a **left rail** (icon + label, one per category) with the
  recipe list to the right — far more scannable than 7 equal buttons, and it matches how the station
  panel already spans `pw = max(contentW, 480)`. Crafting rows get: result icon, name, ingredient row
  with have/need counts, and a "Craft" affordance that is only primary-coloured when craftable.
* Furnace: a real burn gauge with a flame icon, progress arrow that fills, and labels that stay put
  when slot sizes change with `uiScale`.
* Chest: a 9-wide grid at a fixed row capacity with a title showing the block position, instead of a
  hardcoded 20 slots in 10 columns.

### Chat

Full-screen overlay becomes a bottom-left panel (like the world, not a separate app): header with the
server name and player count, scissored history, a real scroll rail, input at the bottom with a send
chip. Toasts get a left accent stripe per type (join = green, system = info, chat = none) and stack
with a max of four, fading after 6s.

### Mods & Packs

The current screen is a 4-column table with a "Details" button per row. New:

```
┌─ Mods & Packs ──────────────────────────────────────────────┐
│ [Installed]  [Data Packs]  [Resource Packs]      [⟳ Rescan] │  tabs
│ ┌───────────────────────────────────────────────────────┐   │
│ │ ▣ Ruby Ore Mod            Core + Client   v1.0.0  ✓  │   │  kind badges
│ │   Adds ruby ore, tools and a HUD clock     40 KB      │   │
│ │ ───────────────────────────────────────────────────── │   │
│ │ ▣ Example Data Pack       Data pack       v1.0  ⚠ 2 │   │  ⚠ = load errors
│ └───────────────────────────────────────────────────────┘   │
│ [Open Folder]                                  [Close]      │
└─────────────────────────────────────────────────────────────┘
```

Kind shows as badges (Core / Server / Client), errors as a warning pill that opens a detail modal
listing `Content.errors`, and the resource-pack tab gets an "enabled" toggle per pack (precedence list
as designed in `MODDING_DESIGN.md`).

### Circuit board editor

Keeps its own full-screen mode (it is a tool, not a menu) but adopts the tokens: palette as a left
rail with the same row style as the station categories, the grid on `surfaceLo`, pins panel as a
regular panel, and selected palette items using `accent` instead of the current one-off blue.

### Pause

Currently a "PAUSED" word plus two lists of hint strings. New: a centred card with **Resume**,
**Settings**, **Quit to Title** (confirm), and the world's stats as captions. The dimmed world stays
visible behind it.

### Settings (new screen)

Reachable from the title and the pause menu:

* **Controls** — a real keybind table (action, current key chip, click to rebind, reset to defaults).
  `KeyBinds` already stores every action in a map; this screen is the UI it was missing.
* **Video** — UI scale (Auto / small / normal / large), fullscreen toggle, FPS target.
* **Audio** — master/music/SFX sliders (needs an audio system; currently none, so this tab is a
  placeholder until sound exists).
* **Accessibility** — reduced flashing, colour-blind-safe selection (uses a shape, not only colour),
  larger text preset.

## How it lands in code

1. **`render/Theme.kt`** — the tokens above. Every `Rgb(...)` in `ui/` and `render/` is replaced by a
   token; nothing else changes. Mechanical and reviewable.
2. **`render/Text.kt`** — `FontRole`, one atlased font, `Renderer.text(text, role)` and measured
   wrapping. `Draw.text(value, …, size)` stays for internal/legacy use, then callers migrate.
3. **`render/Renderer.kt`** — the thin wrapper mods get from `client-api`: fills, strokes, text,
   sprites, scissor, with `uiScale` already applied. Internally it is the current `Draw`.
4. **`ui/Layout.kt`** — `Box`, `stack`, `column`, `grid`, plus `Pill` and `KeyHint`.
5. **`ui/Widgets.kt`** — the component table above, with a focus system in `beginFrame/endFrame`.
6. **Screens, in this order:** Title → World Select/Create → Inventory/Station → HUD → Mods → Pause →
   Settings → Board editor. Each is one PR-sized change; the old screen keeps working until its
   replacement is done.
7. **Assets** — `assets/ui/font/` (atlas + json), `assets/ui/icons/` (hearts, drumsticks, clock, gear,
   scroll arrows). Missing icons fall back to the current procedural shapes.

## Risks and non-goals

* **Font atlas in a native build.** The atlas is a PNG + metadata JSON, both already in `assets/`, so
  the existing `-H:IncludeResources=assets/.*` and `GameDirs` extraction cover it. No new machinery.
* **A design system can become a second game to maintain.** The rule: components stay *thin* wrappers
  over `Draw`; if a widget needs more than ~40 lines it becomes a screen-local helper, not a component.
* **Not doing:** a runtime theme editor, animations beyond 120ms hover fades, resolution-independent
  vector UI, controller support, or reworking the world renderer's art style. The world art is the
  game's identity; the UI should get out of its way.

## Open decisions

1. **Font choice.** Silkscreen (wider, very legible at 13px) vs. PixelOperator (narrower, more content
   per line). Recommendation: Silkscreen for headings, PixelOperator for body — one of each, both OFL.
2. **How much translucency.** Fully translucent menus over the world look great and hurt readability
   over bright snow; recommendation: menus are opaque `bg`, in-game overlays are `surface` at 0.92.
3. **Search/sort in the inventory.** Nice, but it is a feature, not a restyle. Recommendation: ship it in
   the inventory redesign rather than as a follow-up, because the panel is being rebuilt anyway.
4. **Settings screen scope.** Keybinds + video + accessibility are real work; audio has nothing behind
   it yet. Recommendation: ship Controls and Video, stub the rest behind "coming soon".

## Implementation notes

Decisions taken while building it (superseding the open questions above):

* **Font** — one family, two weights: *Silkscreen* Regular + Bold (OFL, `assets/ui/font/`). The TTF is
  rasterised by raylib at the exact pixel sizes the scale needs (16 / 24 / 34 × `uiScale`), cached per
  size, drawn with `TEXTURE_FILTER_POINT`. No pre-baked atlas or JSON: the font travels in the jar and is
  extracted by `GameDirs` like every other asset. Silkscreen is a small-caps face, so lowercase text
  reads as capitals — the copy is written with that in mind.
* **Code layout** — `render/Theme.kt` (palette, spacing XS…XXL, radii, `uiScale` with
  `auto/small/normal/large`), `render/Fonts.kt` (faces, `TextRole`, measuring, wrapping, ellipsis,
  ASCII sanitising of core messages), `render/Draw.kt` (fills, strokes, gradients, text, pixel-rounded
  rects), `ui/Layout.kt` (`Box`, `panel`, `modal`, `pill`, `keycap`, `divider`, `scrollRail`,
  `paragraph`, `speckle`), `ui/Widgets.kt` (button kinds, tabs, rail items, segmented, toggle, slider,
  list rows, fields, focus system). Screens contain no raw colours or magic offsets: they read tokens,
  build boxes, and call widgets. `render/Renderer.kt` from the plan was not needed; `Draw` *is* the
  renderer the mod API will wrap.
* **Translucency** — menus are a translucent `surface` over the shared backdrop (starfield, parallax
  skyline, floor, wireframe cubes); in-game overlays (inventory, station, pause, chat) are darker glass
  over the live world, so you keep your bearings.
* **Keyboard focus** — `Widgets` records every interactive rect; Tab / Shift-Tab / arrows move focus,
  Enter activates by synthesising a click at the focused rect's centre, and the focused control draws a
  bright outline. Mouse and keyboard share one code path.
* **Destructive actions** — deleting a world and quitting without saving open a modal confirm instead
  of acting on the first click.
* **New screen** — `GameState.SETTINGS` with *Controls* (rebindable key list, click a binding then press
  a key, `Reset defaults`) and *Display* (UI scale: small / normal / large, render distance, fullscreen).
  No audio tab, because there is no audio system to control.

Deliberately **not** done (each is a feature, not a restyle): inventory search/sort, a runtime theme
editor, hover animations beyond instant state changes, mod-provided UI themes, and any change to the
world renderer's art.

### Verifying the look

`Main.kt` understands `-Dterrablock.shot=<file.png>` and `-Dterrablock.shotFrame=<n>`: the client renders
`n` frames, writes the framebuffer to the PNG and exits. Combined with
`SDL_VIDEODRIVER=offscreen LIBGL_ALWAYS_SOFTWARE=1` it captures every screen on a headless box (CI,
containers), which is how the screens in this document were reviewed.

### Known rough edges

* The 24 px and 34 px Silkscreen faces render some headline copy with very blocky numerals; that is the
  typeface, not clipping (checked at 4× zoom).
* World art behind the screens is untouched: background blocks with no wall texture still draw as a
  staircase of dark squares, which can read as a UI element behind the hotbar.
