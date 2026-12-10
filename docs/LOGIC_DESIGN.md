# TerraBlock Logic / Circuit System — Polish Design

Status: **implemented**, except server authority and chunk-scoped ticking. Covers the wire/gate
network (`Logic`, `NetSim`), circuit boards (`CircuitBoard`, `BoardEditor`) and programmable
circuits (`ProgramExpr`, `Programmable`, `ProgramEditor`).

### What shipped

* **One engine for both nets.** `NetSim.Engine` runs the world net and every board with the same
  worklist: it settles until nothing changes (no more `repeat(3)`), keeps running on a budget, and
  flags a cell that keeps changing as `unstable` instead of hanging. A connected run of wires is
  evaluated once as one component, so a wire loop holds no phantom state.
* **Forgiving widths.** Signals always flow; the value is masked to the narrowest side and the
  receiving cell records `masked 4->1` (`logic.strictWidths` restores the strict rule).
* **Facing and delay.** Gates output on a facing pair (default `E+S`), sources and readouts cycle
  through four facings and back to omnidirectional; every component has a 0–10 tick `delay`, which
  is how clocks are built now.
* **The language grew up.** Statements, `let`, `if`/`else`, comparisons, `&&`/`||`/`!`, ternary,
  `tick`/`width`, all four output sides, 16 persistent `mem.` slots, `clamp`/`sign`/`nand`/`nor`/
  `xnor`, compile-once caching, a statement/operation budget, and friendly errors with line numbers.
* **Both editors rebuilt.** The program editor has a real caret, selection, clipboard, undo/redo,
  auto-indent, syntax colouring, live diagnostics, a grammar tab, seven examples and live
  input/output/memory state. The board editor has stamp/line/rect/erase/pick tools, undo/redo,
  `Ctrl`+drag selection with copy/cut/paste, keyboard placement, rotation, per-cell delay, a value
  overlay and pause/step.
* **Presentation.** Displays render their number in the world, programmable circuits show an error
  dot or compute pulse, and `F3` prints every logic value on the tile.

Still open from the plan below: server-owned logic state and delta snapshots (step 2), and
chunk-scoped ticking plus the `LogicBench` benchmark (step 5).

## What exists today

Four layers, ~1,000 lines:

| Layer | File | What it does |
|---|---|---|
| world network | `Logic.kt` (311) | wires, levers, buttons, gates, lamps, displays; propagation and a global tick |
| board | `CircuitBoard.kt` (209) | a 16/32/64 board simulated as a sub-network inside one block |
| program | `ProgramExpr.kt` (275) + `Programmable.kt` (49) | a tiny expression language, evaluated per tick |
| UI | `BoardEditor.kt` (418), `ProgramEditor.kt` (97) | a palette+grid editor and a 4-line text field |

The design is sound in outline: multi-bit values, fixed bit widths, gates taking two inputs and
emitting to E/S, boards as hierarchical nets. The polish pass is about **correctness, scale, feedback
and authoring** — the four things that decide whether players build circuits after the first attempt.

## Audit: what is actually wrong

These are read from the code, not impressions. Several are bugs, not polish.

### Correctness

1. **Bit width is part of the connection rule.** In `propagateFrom` and `floodWire` a value only flows
   when `nb.bitWidth == bits` (`Logic.kt`), and gates read inputs only `if (west.bitWidth == bits)`.
   Connecting a `Wire` to a `Wire4` silently does nothing, with no explanation. Real bug: players will
   build a 4-bit path into a 1-bit gate and see a dead circuit.
2. **Fixed iteration count.** Gates are evaluated `repeat(3)` (`Logic.kt`, `CircuitBoard.kt`). A chain
   deeper than three gates settles late (or never, inside a board, where the whole net is re-evaluated
   from scratch each tick). Deep circuits are physically possible but electrically unreliable.
3. **Latency is invisible.** A wire is a zero-delay net within a tick; a gate costs a full tick (or
   three). Nothing in the game tells the player this, and nothing shows *why* a signal took 60 ms.
4. **Buttons rest at zero.** `pressButton` sets `value = mask(bits)` for 20 ticks; a lever toggles
   between `0` and `mask`. Both are correct, but `isLever`/`isButton` in `cellDefault` never consult
   `Side`, so a source drives its own input side too (`propagateFrom` uses `Side.values()` for
   non-gates) — a lever next to a lamp lights it, and a lever next to a gate's input is also read.
5. **Display reads any neighbour.** `Display` stores "the strongest neighbouring value" with no sides,
   so its meaning is whatever happens to be adjacent, in any direction.
6. **`AnalogLamp` exists in `Logic` and `CircuitBoard` but not in `Defs.blocks`.** Nothing can place
   it; the code path is dead.
7. **Board pin cells double as components.** `CircuitBoard` reads pin values from the *cell at the pin
   coordinate* and ORs its neighbours. Place a gate on the pin cell and the board's output is now that
   gate; nothing forbids it.
8. **Programs are recompiled every tick.** `Programmable.tickProgrammable` calls
   `ProgramExpr.compile(cell.code)` 20 times a second, per circuit. It works; it is unnecessary work
   and it makes "show me the parse tree" impossible later.
9. **Programs have no state.** `E = input.W` can only react within a tick. There is no latch, counter,
   or oscillator that does not need a board full of gates — in a system that charges 6 iron, 8 redstone
   and a crystal for one programmable block.
10. **Programs clamp to 8 bits** (`evaluate` returns `0..255`), while wires go to 32 and boards to
     plug-in pin widths. A programmable circuit cannot drive a `Wire16` — the width rules above silently
    eat it.

### Client/server divergence

11. `Logic.tick()` and `CircuitBoard.tickBoard()` run wherever `S.player != null` — both sides — and
    `acceptEdit` in `Host.kt` only validates coordinates and reach. **Block edits are broadcast, logic
    state is not.** Two clients can therefore disagree about gate outputs, and a joining client starts
    with `value = 0` for every cell until the next tick recomputes it. `SaveGame` persists `v` per cell,
    which is a cache being treated as truth.
12. **Levers and buttons on a server edit only the local `S.logic`.** `PlayerSystem` calls
    `Logic.toggleLever` directly; there is no packet, so on a hosted world a lever does nothing for
    anyone else.

### Scale

13. **Every tick allocates a snapshot of the whole registry.** `tick()` does `S.logic.values.toList()`
    five times plus `S.logic.entries.toList()`, and inside the repeat(3) loops twice per pass — around
    20 list copies per tick over every logic cell in the world, loaded or not.
14. **`S.logic` is never scoped to loaded chunks.** Logic updates for every circuit in the save,
    including a 200-tile contraption across the map. Cost grows with the world, not the view.
15. **`floodWire` uses `S.key(x, y)` with `(k shr 32)` / `k.toInt()`**, while `PosKey.xOf/yOf` exists.
    Correct only because the encodings agree; two encodings for one concept.

### Authoring (the reason circuits are not fun to build)

16. **The board editor is mouse-and-palette only.** No copy/paste, no undo, no multi-place, no rotate
    (gates are fixed W+N in, E+S out), no fill, no wiring tool. A 64×64 board is 4,096 single clicks.
17. **No simulation readout while editing.** The pins panel shows live values; individual cells show
    only "lit or dark". You cannot see *which wire* is carrying what, so debugging is by eye.
18. **The program editor is a single text field.** Backspace only at the end, no arrow keys, no
    selection, no mouse positioning, no line numbers beyond two digits pasted on, no syntax feedback
    until the next tick sets `cell.error`. The instruction line names E/S but nothing validates it.
19. **`ProgramExpr` grammar is undiscoverable.** Operators, the `band/bor/bxor/bnot/mask/shl/shr/
    min/max/abs/floor` functions and `input.SIDE` are only in comments. No help, no examples, no
    completion.
20. **Rendering is procedural-only.** `Icons.drawProcedural` handles `Wire`/`Lamp` with rectangles; there
    are no sprites for gates, boards, or the display, so a circuit looks like a grid of coloured
    squares — indistinguishable from a background wall at a glance.

## Design

### 1. One model, two nets, three layers

Keep the hierarchy, make it explicit:

```
world net    wires · gates · levers/buttons · lamps/displays · boards · programmable
             ↓ pin I/O (width per side)
board net    same primitives on a 16/32/64 grid, one tick of its own
             ↓ program I/O
program      pure function + optional persistent state per circuit
```

Shared primitives, one implementation: a `NetCell` interface (`bitWidth`, `read(side)`, `write(side)`)
that `LogicCell` and `BoardCell` both satisfy, so gates, propagation, lamps and displays are written
once and run in either net. This removes the current duplication between `Logic.kt` and
`CircuitBoard.kt` (the gate maths is literally written twice).

### 2. Width rules replaced with a coach

* **Widen on connect, never silently drop.** A 1-bit signal into a 4-bit wire is zero-extended; a
  4-bit into a 1-bit input is masked to its low bit *and* the connection is flagged. `mask()` already
  exists; the rule is "signal flows, width is the narrowest endpoint".
* A connection that loses bits is reported once per cell in the debug overlay (alt: hover the wire) as
  `masked 4→1` — visible, not silent.
* Optionally per-config: `"logic": { "strictWidths": false }` for the purists; default is the forgiving
  rule above.

### 3. Propagation that converges, with a tick budget

* Replace `repeat(3)` with a **worklist**: cells are enqueued when an input changes and de-duplicated;
  evaluation continues until the queue drains or a per-tick budget (`~200k cell visits`) is hit. Deep
  chains then work at any depth.
* **Ring detection**: if the worklist revisits a cell more than `N` times per tick with a changing
  value, mark the net `unstable` and stop evaluating it that tick (with a one-line message and a red
  tint on the offending wire in the debug overlay). Today an oscillator would spin inside the budget
  forever; this makes feedback loops behave like a clock instead of a hang.
* **Delay is a first-class property**: wires carry `0` delay, gates `1` tick, boards `1` tick for their
  whole interior. Expose a `Delay` component (or a per-cell right-click "delay +1 / -1", 0–10 ticks) so
  clocks are built on purpose rather than emerging from the three-pass count. Persisted with the cell.

### 4. Sources, sinks and directionality

* **Sources have a facing.** `Side` stored on the `LogicCell` for levers/buttons, default S; right-click
  with an empty hand rotates (there is already a wrench cycle for platforms to copy). Only the facing
  side and the two sides adjacent to it feed the net; the input side reads nothing.
* **Gates get rotation too** (`LogicCell.facing`), so `E+S` out becomes any pair. The board editor and
  the world use the same "R to rotate" key.
* **Display** becomes a proper multi-bit readout: it takes its value from the side it faces, shows the
  number in decimal (and hex on right-click), with a width (4/8/16/32, set in the same editor as pins).
  The "strongest neighbour" rule dies.
* **`AnalogLamp`** either gets a block def (a 4-bit bar lamp) or is deleted. Recommendation: keep it, it
  has a real place next to the 1-bit lamp.

### 5. Programming

The programmable circuit is the reason most players will touch logic at all, so it gets the most work.

#### Language: keep it small, make it complete

`ProgramExpr` grows from an expression evaluator into a **statement list with per-circuit state**,
still sandboxed and still ~300 lines:

```
-- comments
let t = input.W + input.N          -- let: local variable
E = (t * 3) & mask(8)              -- assignment to an output side
S = t > 128 ? 255 : 0              -- comparisons + ternary
-- memory (persisted per circuit, max 16 slots)
mem.count = mem.count + 1
if mem.count % input.W == 0 { E = 255 } else { E = 0 }
```

* **Statements**: `let`, assignment, `if … { … } else { … }`, comments. No loops in v1 — a bounded
  `repeat(n) { … }` with `n ≤ 16` literal cap can come later; loops plus a 20 Hz tick is how you hang a
  game.
* **Memory**: `mem.<name>` slots (up to 16, values 0..2^32-1), saved with the cell, cleared by a
  "Reset memory" button. This is what makes counters, latches and timers possible without a 64×64 board.
* **Comparisons** `== != < <= > >=`, `&&`, `||`, `!`, ternary, so conditions are readable.
* **Width**: outputs honour the circuit's configured width (1/4/8/16/32) instead of a hard 8, defaulting
  to 8. `mask(n)` stays.
* **Functions**: the current set plus `clamp(x, lo, hi)` and `sign(x)`. Named `band/bor/…` as now, and
  the operator forms (`&`, `|`, `^`, `~`, `<<`, `>>`) documented side by side.
* **Compile once**: `compile()` moves to placement/edit time (`cell.compiled`), recompiled when `code`
  changes or on load. The per-tick path only evaluates.
* **Bounded evaluation**: a cost counter per evaluation (e.g. 10k ops) with a clear error, so a
  pathological program cannot stall a tick.

#### Editor: a real text editor

`ProgramEditor` grows to ~250 lines, enough to not fight the player:

* Caret with left/right/up/down, Home/End, word-jump, mouse click to position, drag-select, Shift+arrows.
* Backspace/Delete anywhere (today: end only), Ctrl-A, Ctrl-C/V/X, undo/redo (Ctrl-Z/Y) via a small
  line-buffer history.
* Auto-indent on `{`/newline, Tab inserts two spaces, bracket matching highlight.
* **Live diagnostics**: compile on every keystroke (debounced), underline the first syntax error with
  the parser's message inline; E/S conflict warnings ("S assigned twice").
* **Sidebar**: input preview (live values of N/W/E/S from the world), a list of memory slots with
  current values, and the runtime error from the last tick.
* **Examples menu**: a few working programs — *bridge*, *blink* (needs delay), *counter* (needs memory),
  *mask*, *compare* — inserted into the buffer, so the language is learned by reading.
* **Help panel** (F1): the whole grammar on one screen, generated from the same table the parser uses,
  so it cannot drift.

#### Board editor: authoring tools

Keep the board concept, add what a 64×64 grid demands:

* **Tools**: stamp (current), line, rect fill, wire run (click-drag, straight or orthogonal), eraser,
  picker (middle-click), rotate (R).
* **Selection** rectangle with copy/cut/paste/delete, plus undo/redo (Ctrl-Z/Y) over the whole edit
  history.
* **Keyboard**: arrows move a cursor, Space stamps, R rotates, Delete erases, +/- changes bit width.
* **Live debug overlay** (toggle F3): every cell draws its current value as a small number when
  width ≤ 16, lit wires glow with intensity by value, the hovered cell shows `type · width · value ·
  in/out` in a corner inspector.
* **Pin editing** stays in the right rail but becomes: direction segmented control, width select, and a
  **"pin cell" marker** showing where the pin actually connects — plus a rule that a pin cell cannot
  hold a component (see bug 7), enforced with a red cell and a tooltip.
* **Resizable board**: 16/32/64 chips that resize the grid, keeping top-left anchored cells and warning
  when content would be clipped.
* **Simulation in the editor**: the board already simulates live; add a **"pause simulation"** toggle
  with a step button, the single most useful debugging feature for a clock.

### 6. Client/server: the server owns the state

This is a bug, not polish, but it is in scope because a polish pass that leaves it in is a lie.

* **Sources are authoritative on the server.** Add `LOGIC` packets (`toggle`, `press`, `set width`,
  `set program`, `board edit`) handled by `Host`; the client applies optimistically and reconciles on
  the reply. Levers currently doing nothing on a server is the first thing a multiplayer player hits.
* **The tick runs only on the server in multiplayer**, and the client mirrors values from a
  **delta snapshot**: one `LOGIC_SNAP` line per tick with only changed cells (`x,y,v`), chunked, and a
  full snapshot on join/chunk load. This also removes the current "new joiner sees zeros".
* **Offline/singleplayer**: unchanged — the local tick is authoritative.
* Save files keep `v` only for board `BoardCell`s (fine, they are cache) and **drop `code`'s compiled
  state**; logic cell `v` becomes derived, recomputed on load from the next tick.

### 7. Scale

* **Chunk-scoped ticking**: cells are indexed by chunk; `tick()` iterates only chunks with a player or
  a board whose output leaves the chunk, plus any chunk marked "active" by a recent change.
* **No per-tick allocation**: iterate the registry directly with a worklist and dirty set; the current
  `toList()` snapshots exist to dodge mutation during iteration, which the worklist solves.
* **Wire nets cached**: a wire component (a connected same-width wire region) is computed once when the
  layout changes and reused until a block changes, so a long wire costs one visit, not one per cell.
* **Measurable target**: 5,000 logic cells in loaded chunks staying under 1 ms per tick on the native
  server. This should be a benchmark in `core` (`LogicBench`) so the claim is checkable, not vibes.

### 8. Presentation

* **Sprites** for gates, boards (16/32/64), programmable circuit, display and lamp on/off, with the
  numeric bit width drawn on wire and lever sprites (today `Wire4` looks identical to `Wire`). Procedural
  fallbacks stay, so mods and missing assets still work.
* **State feedback in the world**: wire brightness by value, lamp glow radius at night (the darkness
  pass already exists in `WorldRenderer`), display panel showing digits, a subtle pulse on the
  programmable circuit while it computes.
* **A `Logic` help entry in the F1 overlay**: what a gate does, how widths connect, one diagram.
* **Camera-independent zoom for boards**: the world view already snaps to tiles; a board opened in the
  editor is its own screen, so no change needed.

## Migration plan

0. **Shared net core** — extract `NetCell` + one gate/propagation implementation; `Logic` and
   `CircuitBoard` call it. Pure refactor, no behaviour change; the current bugs stay listed above.
1. **Correctness** — width coach, worklist propagation with ring detection, source facing, display
   rewrite, pin-cell rule, dead `AnalogLamp` decision, lever/button packets to the server.
2. **Server authority** — `LOGIC` packets, delta snapshots, join sync; tick gated to the server in
   multiplayer.
3. **Programming** — statements + memory + compile-once, the text editor rebuild, examples and help.
4. **Authoring** — board tools, selection, undo, live debug overlay, pause/step.
5. **Scale** — chunk scoping, net caching, the benchmark.
6. **Art** — sprites and state feedback.

Steps 1 and 2 are bug fixes and go first; steps 3–4 are the actual "polish" players feel; step 5 is
cheap once step 0 exists, which is why step 0 is first.

## Open decisions

1. **Width behaviour.** Forgiving (widen/mask, flag in the inspector) vs. strict (current rule, with a
   clear error). Recommendation: forgiving by default, `strictWidths` config for those who want it.
2. **Delay as a component** (explicit Ticks/Repeater block) vs. a per-cell property. Recommendation: a
   property first — it needs no new block sprites and works inside boards.
3. **Program memory**. Recommended: yes, 16 slots from day one; without it the programmer is a lookup
   table and boards do all the real work.
4. **Boards vs. programmes.** Is a board meant to be the "advanced" option and the program the "simple"
   one? If so the program should stay statement-light and boards get the tools. Recommendation: both
   get tools, because board authoring at 64×64 is the bottleneck.
