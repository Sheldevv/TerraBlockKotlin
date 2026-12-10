# TerraBlock MobileUI — Design

Status: **implemented** (`v0.4.1`), with the notes in section 11. Sections 1-9 describe the design as built.
Reference: Terraria mobile. Sizes are in *game pixels* (the canvas is always 1280×720, whatever the phone
is). A thumb needs about 44 CSS px; on a 844×390 phone that is ~67 game px. So a main action is 72 game
px and a secondary one is 56. `Theme.uiScale` is `large` (1.3) on touch.

## 1. What is wrong today

Every symptom the player reports has the same root cause: the mobile layer is nine HTML `<button>`s that
fake mouse and keyboard events, plus a single-pointer touch handler. It cannot look at game state, so it
cannot be a real control surface.

| Symptom | Cause in the code |
|---|---|
| Menus have no `X` to close | Panels have no close control at all. Desktop closes with Esc. A phone has no Esc, so the only exit is often a small "Back" button or reopening the same overlay key. |
| Hotbar cannot be tapped | `Hud.hotbarSlotAt` works, but a world tap is claimed as *break* by `tb.js` before `Game.mousePressed` sees it, and the hotbar sits under `#touch` buttons. |
| Moving items in the inventory is bad | Placement is click-click with a "held stack" that only draws at the cursor. There is no drag, no release handler, no drop target highlight. On a phone a click is a tap, so the second tap usually lands on the wrong slot. |
| No way to go down, chat, craft | `#touch` has 6 buttons: left, right, jump, break, place, pick, plus bag/pause/save. Climb down, chat, station, eat, layer, drop-through and hotbar select are keyboard-only. |
| Little customization | Button positions are hardcoded CSS percentages. No size, opacity, mirror or layout choice. |
| Movement buttons feel bad | Four discrete buttons, one pointer, no analog input; you cannot move and break a block at the same time. |

## 2. What Terraria mobile does that we should copy

1. **Analog stick** in the lower-left, where the thumb rests, not a D-pad.
2. **Multi-touch that is actually multi**: left thumb moves while the right thumb aims and acts.
3. **Hotbar is the mode switch**: tap a slot to select it, tap the world to use the selected item.
4. **Big, few, round buttons** on the right: use, pick, jump, and an open circle for utility icons.
5. **Drag-to-move items**: press a stack, it sticks to the finger, release it on the target. Long-press for
   the stack menu (split, drop, quick-move).

## 3. Pillars

1. **One owner.** `tb.js` reports raw touches. All decisions (stick, hit-tests, gestures, layout) happen in
   Kotlin, so the UI knows whether an inventory is open.
2. **Two thumbs, two jobs.** Left third of the screen moves, right two thirds aim and act. Never both.
3. **Nothing is keyboard-only.** Every action that has a key gets a touch route.
4. **Big targets, no precision taps.** 72 px actions, 56 px secondary, 8 px gaps.
5. **The world stays visible.** Panels are bottom sheets or a dimmed overlay, never a full opaque page,
   except the inventory and the station, which are pages on a phone.
6. **Customizable by the player.** Size, opacity, mirror, and which utility buttons show; saved to
   `config.json`.

## 4. Screen anatomy

### 4.1 Playing (landscape)

```
+---------------------------------------------------------------------------+
| hearts/food    [goal?]        clock            [bag][craft][chat][pause]  |  top bar, 64px strip
|                                                                           |
|                          crosshair  (aim point)                           |
|                                                                           |
|                (world)                                                    |
|                                                                           |
|     (o)              [1][2][3][4][5][6][7][8][9][0]        ( USE )        |
|   stick                                                        (o)        |
|                                             (pick)     (jump)             |
+---------------------------------------------------------------------------+
```

- **Stick** (left, ~150 px ring, knob 64). Appears under the thumb: touch anywhere in the left 38 % of the
  screen and the ring centres there; it stays put for the rest of the gesture.
- **Hotbar** (bottom centre, always visible, 10 slots × 56 px). Tap a slot → select, and the item name
  flashes above it. Tap-and-hold a slot → stack menu (Drop / Split / Quick-move). The hotbar never breaks
  a block, so selecting is always safe.
- **USE** (right, 96 px ring) = the held item's primary action, i.e. "place / attack", and it keeps going
  while held. This is what a thumb does most, so it gets the biggest target.
- **Mine** (right, 72 px ring, sits left of USE) = break block. Holding it keeps breaking.
- **Pick** (56 px) = pick block into the hotbar.
- **Jump / Climb** (72 px, right of the stick, above the hotbar) = jump when on ground, climb when on a
  ladder. In the stick, push up to jump too. Push *down* to descend a ladder; hold down on a platform for
  0.2 s to drop through it.
- **Top bar**: bag (inventory), station/craft, chat (only when online), pause. 56 px squares, right side.
- Hidden on touch: the F1 "help" line, the key hint on interactive prompts, keycaps in buttons.

### 4.2 Playing (portrait)

The stage is 16:9, so portrait gives a short stage with black bars. Keep the same layout but:
- stick and USE only; mine moves into a 2×2 cluster above USE;
- the hotbar becomes 10 slots of 48 px, and a `≋` button opens a full-height "bag page" that has the same
  content as the landscape inventory.

### 4.3 Inventory page

```
+---------------------------------------------------------------+
| INVENTORY                                              [  X  ]|
|  [H] [C] [L] [B]      Armor 25        [Sort] [Stash]          |
|  +------------------------------------ +--------------------+  |
|  | grid, 8 x 6, 72 px slots            | detail / actions   |  |
|  |                                     | name, count        |  |
|  |                                     | [Drop] [Split]     |  |
|  +------------------------------------ +--------------------+  |
|  [1][2][3][4][5][6][7][8][9][0]   hotbar row, gold ring      |
+---------------------------------------------------------------+
```

- `X` at the top-right of every page and every sheet (56 px, `Theme.surfaceHi`, ✕ icon).
- **Drag to move.** Press a slot: the stack lifts and follows the finger with a 1.15× scale and a shadow.
  Move over a slot: that slot glows if the item fits, and shows a red tint if it does not. Release: drop.
  Release outside any slot: cancel and put the stack back.
- **Tap** a slot with an empty hand: still works the old way (pick up), so nothing is lost. A tap on a
  lifted stack puts it back.
- **Long-press** (0.4 s) a slot: a small action sheet near the finger — Quick-move, Split half, Drop 1,
  Drop all.
- **Sort** and **Stash** (stash = chest when a station is open, otherwise "move all to the top").
- Slots scale with the page (`SlotUi.autoScale` already does this); on a phone we allow 6 rows and 8
  columns instead of 10, so a slot is ≥ 72 px and the grid never scrolls horizontally.

### 4.4 Station, crafting, chest

Same page style as the inventory, with a segmented control at the top instead of the desktop left rail:
`Craft | Smelt | Chest`. The rails do not fit a phone.

### 4.5 Pause

Bottom sheet, 60 % height: big rows Resume, Save, Settings, Quit. Each 72 px. `X` in the corner. Tap the
dimmed world to resume.

## 5. Input model

### 5.1 `tb.js` (thin)

Add a real pointer map. Replace the current `changedTouches[0]` handling:

```
touches: Map<pointerId, {x, y, startX, startY, startT, phase}>
phase: down | move | up | cancel        // drained by the game each frame
```

Expose to Kotlin: `TB.touchCount()`, `TB.touchId(i)`, `TB.touchX(i)`, `TB.touchY(i)`, `TB.touchPhase(i)`.
Keep one *virtual mouse* fed by the touch that is not the stick, so every existing screen keeps working
unchanged. Keep `?touch=1` to force touch mode.

### 5.2 `Touch.kt` (new, client)

- Owns the stick: the first touch in the movement zone becomes the stick; it writes `Controls.left/right`
  and a new `Controls.climb` (-1 up, +1 down) directly, and `Controls.jump` on the up zone. No key
  synthesis, so the stick is analog and does not fight the keyboard.
- Owns hit-testing of the touch HUD: `MobileHud` registers its buttons each frame, like `SlotUi` does.
- Owns gestures: tap, hold (auto-repeat), long-press, drag (press → move → release with a target slot).
- Feeds the virtual mouse for the rest of the game: `Game.mouseMoved/mousePressed/mouseReleased`.

`Game` gets one new entry point, `mouseReleased(x, y, button)`, and `Main.kt` polls
`Raylib.IsMouseButtonReleased` so desktop drag works too. The web shim gains `TB.mouseReleased(button)`.

### 5.3 Gesture table

| Gesture | Where | Effect |
|---|---|---|
| Push stick left/right | world | walk, analog |
| Push stick up | world | jump or climb up |
| Push stick down | world | climb down; hold 0.2 s on a platform to drop through |
| Tap | world | use the held item at the crosshair |
| Drag from a point | world | move the crosshair (aim), no action |
| Hold USE | world | repeat place / attack every 120 ms |
| Hold MINE | world | repeat break every 45 ms |
| Tap hotbar | HUD | select slot |
| Long-press hotbar | HUD | stack menu |
| Drag slot → slot | inventory | move / merge / swap |
| Tap slot | inventory | pick up (old behaviour) |
| Tap `X` / tap outside | panel | close |
| Swipe down on a sheet | panel | close |

### 5.4 Crosshair

On touch the aim point is not the cursor tip: draw a 32 px crosshair ring with a 4 px dot at the touch
point, and a faint line from the player. A drag offsets it, so a finger does not cover what it aims at.

## 6. New and changed files

| File | Change |
|---|---|
| `web/tb.js` | pointer map, touch API, virtual mouse, remove the HTML buttons |
| `web/index.html` | delete `#touch` markup and its CSS; keep `#stage`, `#rotate`, `#tbkeys` |
| `web/src/.../Tb.java`, `JS.kt`, `Raylib.kt` | touch getters, `mouseReleased` |
| `client/input/Touch.kt` | **new**: stick, gestures, drag state, hit-test registry |
| `client/render/MobileHud.kt` | **new**: stick, crosshair, round action buttons, top bar, touch hotbar |
| `client/ui/CloseButton.kt` or `Widgets.closeButton()` | `X` for every panel |
| `client/ui/InventoryUi.kt` | page layout, drag and drop, long-press sheet, Sort / Stash |
| `client/ui/SlotUi.kt` | drag mode, drop-target highlight, `moveStack(from, to)` |
| `client/ui/StationUi.kt` | segmented tabs on touch, page size |
| `client/ui/MenuUi.kt`, `WorldSelectUi`, `ModsUi`, `SettingsUi` | touch scale: rows 72 px, `X`, no keycaps |
| `client/ui/SettingsUi.kt` | new **Touch** tab |
| `client/Prefs.kt`, `core/Cfg.kt` | persist `ui.touch` |
| `client/Game.kt` | route touch first, add `mouseReleased`, hide keyboard hints on touch |
| `client/render/Hud.kt` | skip the F1 hint and keycaps on touch; hotbar geometry from `MobileHud` |

## 7. Customization

A **Touch** tab in Settings, saved in `config.json` under `ui.touch`:

```
ui.touch = {
  enabled: true,          // force the touch HUD on or off
  stick: "left",          // or "right" (left-handed: mirror every button)
  stickSize: 1.0,         // 0.8 .. 1.3
  opacity: 0.55,          // 0.3 .. 0.9
  showMine: true,
  showPick: true,
  showChat: true,
  aimFollows: "drag",     // or "tap"
  bigHotbar: true
}
```

Plus a **Layout editor**: long-press the top bar for 1 s → every button gets a dashed outline, drag it
anywhere in its half of the screen, release. Positions persist as fractions of the stage, so a layout
survives a rotation. Reset button in the tab.

## 8. Order of work

1. **Input floor** — `tb.js` pointer map, touch API, `mouseReleased`, `Touch.kt` skeleton, stick drives
   `Controls`. World taps still break (no regression).
2. **Touch HUD** — replace the HTML buttons with `MobileHud`: stick, crosshair, USE / MINE / PICK / JUMP
   rings, top bar. Hotbar tap selects.
3. **Closing things** — `X` on every panel, tap-outside, swipe-down, 72 px rows on touch.
4. **Inventory** — page layout, drag and drop, long-press sheet, Sort / Stash.
5. **Station** — segmented tabs, page size, drag.
6. **Chat and go-down** — chat sheet with the system keyboard, climb/drop-through gestures.
7. **Customization** — Touch tab, layout editor, persistence.

Each step ends with `./gradlew build --offline` green and a browser check at 390×844 and 844×390.

## 9. Risks and non-goals

- **Keyboard opening** on the web needs a real user gesture per focus. The chat sheet must focus its
  hidden input inside the same tap; if the keyboard still refuses, we fall back to a one-line field at
  the bottom that the player taps again.
- **Multi-touch** in the Teavm build crosses the mouse single-pointer bridge. The pointer map lives in JS
  and only the stick is read directly, so the risk is contained to `Touch.kt`.
- **Not doing**: gamepad support, drag-to-scroll in the hotbar, gestures like pinch-zoom, a redesigned
  board editor on touch (it stays mouse-first, with the same `X`).

## 10. Choices taken

1. **Stick + tap-to-aim**, not a free camera. The camera still follows the player, so a drag only moves the
   crosshair; nothing else in the renderer had to change.
2. **Two rings**, USE and MINE, because mining and building are separate acts here (mining has a timer).
3. **A fixed layout with a size, opacity and mirror setting** (`Settings -> Touch`). Dragging the buttons
   around (the layout editor) is not built; see section 11.

## 11. Implementation notes

What shipped:

- One HUD at a time, chosen by [InputMode]: the keyboard keeps the mouse cursor and the usual hints,
a finger brings the touch rings, a pad brings its own hints.

- `web/tb.js` reports every finger with its id and release position, and keeps a virtual mouse for the
  screens that never learned about touch. `?touch=1` still forces the touch layer.
- `core/TouchSource.kt` + `web/WebTouch.kt` carry the fingers to Kotlin; `client/input/Touch.kt` decides
  what each one means (stick, button, aim). The desktop build passes no source and stays mouse-only.
- `client/render/MobileHud.kt` draws the stick, the crosshair, USE / MINE / PICK / JUMP and the top bar
  (Bag, Craft, Chat, Pause). A tap on a control never reaches the world.
- The stick is analog: left/right walk, up jumps or climbs, down descends. On the ground, down drops
  through a platform (this is the engine's existing `dropThrough`), so there is a way down everywhere.
- The hotbar is drawn bigger on touch and a tap selects the slot. The bottom strip of the screen never
  starts the stick, so the left three slots stay reachable.
- Inventory and station: press picks a stack up and the release drops it, so moving an item is one
  gesture. `Sort` merges and tidies the bag. Cells are 8 per row on a phone, sized for a finger.
- Every panel gets a ✕ in its header on touch (`Layout.panel`), plus a tap on the dimmed area to close.
  The tap that opened a panel is ignored for one frame, so a panel cannot close itself.
- `Settings -> Touch` stores mirror, control size, opacity and which buttons show, in `config.json`.

### Which controls are on screen

The game shows one set of controls: the one for the device that moved last.

- **Keyboard and mouse** are the default, on every machine, including a laptop with a touch screen.
- **Touch controls** appear at the first real finger. A touch *screen* that reports zero fingers is
  not touch input, so `ontouchstart` and `maxTouchPoints` no longer switch anything on.
- **Controller hints** appear when the pad moves, and a key press takes the screen back. After a key, the
  pad has to rest once before it can take over again, so a stick held while typing cannot fight back.
- `?touch=1` still forces the touch layer, which is useful for testing.
- A browser can tell a real key from the click that a tap leaves behind (`sourceCapabilities`), so it
  reports the mode itself. A desktop host cannot, so the client reads jaylib's gamepad calls and treats
  any key or mouse event as the keyboard.

### Carrying a stack

A press picks a stack up and the next press puts it down, on a mouse and on a finger alike. Inside a
panel it moves the stack; a tap outside the panel throws it on the ground and leaves the panel open
(the tap is spent, so it cannot also close). A keyboard player uses **Q**, which drops the carried stack,
or the selected hotbar slot when the hand is empty. **G** eats the held food, so Q could become the
drop key Minecraft players expect.

### Stations

The station screen is the desktop screen on every device: a rail on the left, the pane on the right,
the player inventory pinned under it. It used to grow a full-width segmented control on touch that
covered the inventory; that version is gone.

Gamepad map: left stick or D-pad walks, right stick moves the crosshair, RT or X uses, LT or Y mines,
B picks, LB / RB step the hotbar, Back opens the bag, Start pauses, and in a panel the D-pad walks the
focus with A as Enter and B as Escape. The button list is shown for the first nine seconds and then
folds into a small `PAD` badge, so it teaches without covering the world.

Not built (deliberately, so the change stays reviewable):

- **Layout editor** (drag buttons to their own places). The mirror, size and opacity settings cover most
  of the need; an editor is the next step if players ask for it.
- **Long-press stack menu** (split / drop / quick-move). A long press on a stack still splits it, as the
  right-click twin; there is no pop-up menu.
- **A controller that does not report a standard mapping.** The browser pads are read as standard, with a
  fallback for hat D-pads and trigger axes; `Settings -> Touch -> Test controller` shows which buttons and
  sticks actually reach the game.
- **Chat sheet**: the chat button opens the existing chat panel. On the web the system keyboard needs a
  gesture in the same tap, which is what `TB.textFocus` does, but it is not a native sheet.

Known limits:

- A creative bag holds 120 slots. On a portrait phone that is more rows than the screen has, so the grid
  shrinks to fit instead of scrolling.
- The board and program editors stay mouse-first. They open on touch and can be read, but are not fun to
  draw in with a thumb.
