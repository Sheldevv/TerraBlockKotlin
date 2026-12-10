# TerraBlock — Kotlin/Jaylib port

A faithful port of the original Lua + LÖVE2D sandbox to **Kotlin + Jaylib (Raylib for Java)**.

The client and the server are separate programs with separate jars, so the server can run
headless on a VPS/container and the client can be shipped to Windows, macOS or Linux with the
same build.

```
KotlinPort/
├── core/     shared game logic (no graphics, no sockets of its own)
├── client/   Jaylib window, rendering, UI, input
└── server/   headless authoritative host + console
```

This repository holds the Kotlin port only. The original Lua sources stay with the TerraBlock
project, and every Kotlin file names the Lua file it came from.

**Download:** [Releases](https://github.com/Sheldevv/TerraBlockKotlin/releases) carry the jars and
the Android app. GitHub Actions builds the native executables for Linux, Windows and macOS, and the
web build ships at <https://terrablock.sheldi.online>.

## What is here

| Folder | Contents |
| --- | --- |
| `core/` | shared game logic |
| `client/` | Jaylib window, rendering, UI, input |
| `server/` | headless authoritative host |
| `web/` | TeaVM browser build (`tb.js` bridge + canvas) |
| `android/` | WebView wrapper that packages the web build as an APK |
| `docs/` | design documents and screenshots |
| `.github/workflows/` | CI: jars on every push, native executables on every `v*` tag |

---

## Requirements

* **JDK 17 or newer** (built and tested with GraalVM JDK 17).
* No other installed tooling: the Gradle wrapper and all libraries come from Maven Central on
  the first build.

## Build

```bash
cd KotlinPort
./gradlew build              # compiles all modules and produces both fat jars
```

Output:

| File | Contents |
| --- | --- |
| `client/build/libs/TerraBlock-client-0.4.1.jar` | client + Kotlin runtime + Jaylib natives |
| `server/build/libs/TerraBlock-server-0.4.1.jar` | server + Kotlin runtime (no graphics) |

Both jars are self-contained: `java -jar <jar>` works with nothing else on the machine.

### Make targets

`make` wraps the Gradle build for both applications:

| Target | Effect |
| --- | --- |
| `make run` / `make run-server` | run the client / the headless server |
| `make jar` | both single-file jars |
| `make windows` | `dist/TerraBlock.exe` — the client jar wrapped for Windows (needs Launch4j) |
| `make install` | both `installDist` trees |
| `make agent-config` | GraalVM metadata for the **client** (opens the game window; close it when it starts) |
| `make agent-config-server` | same for the server, non-interactive — it feeds `stop` to itself |
| `make release` / `make server-release` | native executables in `build/native/` |
| `make debug`, `make report`, `make tiny-release` | native client variants (each needs `make agent-config` first) |
| `make clean` | Gradle output, native output and generated agent configs |

The distributions live at `client/build/install/client/bin/client` and
`server/build/install/server/bin/server`, and `release` writes `build/native/TerraBlock`
(`TerraBlock-server` for the server). The jars and distributions are the supported
cross-platform path; the GraalVM native image is an optional extra whose agent metadata must
be collected on a machine with a display.

## Run

```bash
# Client
java -jar client/build/libs/TerraBlock-client-0.4.1.jar

# Server: seed and port are optional
java -jar server/build/libs/TerraBlock-server-0.4.1.jar 424242 22120

# During development
./gradlew :client:run
./gradlew :server:run --args="424242 22120"
```

The client uses a fixed 32 px grid, so the window can be resized but the world scale stays
1:1. Panels auto-scale down to 800×500.

### Server console

The server prints a status line every five seconds and accepts commands on stdin:

| Command | Effect |
| --- | --- |
| `status` | player count, mob count, connected names |
| `players` | list connected player names |
| `say <text>` | broadcast a chat message as "Server" |
| `stop` | save nothing (worlds are in memory) and shut down |

`Ctrl+C` also stops the server cleanly. The server owns the world: it streams chunks per
player, keeps the edit list, simulates mobs and broadcasts snapshots at 10 Hz.

## Controls

Defaults; every one of them can be rebound in `config.json` (see below).

| Action | Key |
| --- | --- |
| Move | `A` / `D` (arrow keys also work) |
| Jump / climb up | `W`, `Space` |
| Down / drop through platform | `S` |
| Hotbar slots | `1`–`9`, `0` (slot 10) or mouse wheel |
| Inventory | `E` or `Tab` |
| Workstation (craft / furnace / chest) | `C` |
| Interact (doors, beds, levers, circuit boards, …) | `F` |
| Drop the held or selected item | `Q` |
| Eat held food | `G` |
| Toggle foreground / background layer | `B` |
| Save / load | `F5` / `F9` |
| Pause | `P` or `Esc` |
| New world (single player) | `R` |
| Debug overlay / ghost mode | `F3` (`F3`+`F4` toggles ghost) |
| Command console | `/` |
| Server chat | `T` |
| Leave to menu (while paused) | `M` |

Mouse: left click uses the held item / attacks / places blocks, right click mines, middle click
picks the block under the cursor. Hold left or right to keep using/mine.

## Logic and circuits

Wires, gates, levers, buttons, lamps, displays, circuit boards and programmable circuits share one
simulation (`core/.../systems/NetSim.kt`), which settles each net until nothing changes instead of
evaluating a fixed number of passes. Logic runs at 10 Hz, every other game tick.

* **One wire, one lever, one button.** There is a single `Wire`, `Lever` and `Button` block; the
  bit width is a property of the placed tile, set with a **Wrench**: left click cycles 1 → 4 → 8 →
  16 → 32 bits. Hold **Alt** and drag with the wrench to configure a whole box at once (the
  selection shows how many blocks in it can take the change). The old `Wire16`-style ids still load
  from saves, hidden from the inventory.
* **Wires connect to wireable components**, not only to each other: a definition sets
  `wireable = true` and the wire run grows an arm into it, so a bus visibly ends on its gate, lamp or
  board. A connection never fails silently either: the signal is masked to the narrowest side and
  the receiving cell reports `masked 4->1` in the inspector. Set
  `"logic": { "strictWidths": true }` in `config.json` to refuse those connections instead.
* **Gates** (AND, OR, XOR, NOT, NAND, NOR) read the two sides opposite their output pair and can be
  rotated: the sprite follows the facing (`ANDGateN.png`, `ANDGateW.png`, …) instead of always
  pointing the same way, and platforms do the same for their top/middle/bottom height. `F` on a
  lever or button toggles it. Each component also has a **delay** of 0–10 ticks, so clocks are
  built on purpose.
* **Feedback** that keeps changing is detected after a bounded number of visits and stops for that
  tick, marked `oscillating` in the board editor, instead of hanging the game.
* **Circuit boards** open with `F` on the block. The editor has stamp, line, rect, erase and pick
  tools (`1`–`5`), undo/redo (`Ctrl+Z`/`Ctrl+Y`), `Ctrl`+drag selection with copy/cut/paste,
  arrow-key cursor movement, `Space` to place, `R` to rotate, `[` `]` for delay, `F3` for the value
  overlay, `P`/`.` to freeze and step, and pin direction/width controls (pins accept wires, never
  parts).
* **Programmable circuits** open with `F` on the block:

```
-- SR latch
if input.W != 0 { mem.q = 1 }
if input.N != 0 { mem.q = 0 }
E = mem.q * 255
```

  Outputs are `E`, `S`, `W`, `N`; inputs are `input.N/E/S/W`; `mem.<name>` is one of 16 slots saved
  with the world. The language also has `let`, `if`/`else`, comparisons, `&&`/`||`/`!`, ternary,
  `tick`, `width`, and the bitwise operators and helpers (`band bor bxor bnot nand nor xnor mask shl
  shr ushr min max abs clamp sign`). Programs compile once per edit, run under an operation budget
  and clamp to the circuit's configured width (1/4/8/16/32). The editor gives you a caret,
  selection, clipboard, undo/redo, live diagnostics with the failing line marked, syntax colouring,
  a grammar tab, seven examples and live input/output/memory readout.

`./gradlew :core:test` runs the logic suite: width forgiveness, a 60-gate chain, delay queues,
ring detection, board pins, every bundled example, and the program language's statements, memory and
line-numbered errors.

## Configuration

`config.json` is read from the working directory first, then from the user data directory
(see below). A starter file is written to the data directory if none exists. Unknown keys are
ignored, so old configs keep working.

```jsonc
{
  "windowTitle": "TerraBlock",
  "window":  { "width": 1280, "height": 720, "fps": 60 },
  "world": {
    "dayLengthSeconds": 520,
    "dropLifeSeconds": 100,
    "maxDrops": 140,
    "maxEnemies": 14,
    "torchRadiusPixels": 224,
    "monsterSpawnRadius": 380,
    "monsterSpawnSpread": 320
  },
  "gameplay": { "ticksPerSecond": 20, "mineReachPixels": 150, "interactReachPixels": 160 },
  "inventory": { "creativeSlots": 120, "survivalSlots": 50 },
  "logic": { "strictWidths": false },
  "tnt": {
    "fuse": 1.4, "playerDamage": 70, "enemyDamage": 100,
    "blockRadius": 3, "entityRadius": 5, "blastPower": 3, "knockback": 320
  },
  "network": { "port": 22120, "seed": 424242, "maxClients": 16 },

  "keys": {
    "left": "a", "right": "d", "up": "w", "down": "s", "jump": "space",
    "inventory": "e", "station": "c", "interact": "f", "eat": "q",
    "layer": "b", "save": "f5", "load": "f9", "pause": "p",
    "debug": "f3", "ghost": "f4", "commands": "slash", "chat": "t",
    "resetWorld": "r", "quitToMenu": "m"
  }
}
```

Key names: single letters `a`–`z`, digits `0`–`9`, `space`, `escape`, `enter`, `tab`,
`backspace`, `slash`, `shift`, `ctrl`, `left`/`right` (arrow keys), `arrowup`/`arrowdown`,
`f1`–`f12`.

`inventory.creativeSlots` / `inventory.survivalSlots` size the bag: ten of those slots are the
hotbar, the rest form the grid behind it (clamped to 10–600). The inventory panel picks more
columns on a wide window and smaller slots only when the height budget runs out, so a bigger bag
stays on one screen. Creative defaults to 120 slots — room for mod content — and survival to 50.

All gameplay tuning lives in one place in code as well: `core/.../Cfg.kt`.

## User data directory

| OS | Location |
| --- | --- |
| Linux | `~/.terrablock` |
| Windows | `%APPDATA%/TerraBlock` |
| macOS | `~/Library/Application Support/TerraBlock` |

Override it with `-Dterrablock.dataDir=/some/path` (handy for a second profile or tests).

```
~/.terrablock/
├── config.json
├── assets/      extracted from the client jar on first run
├── saves/<seed>/
├── mods/<name>/mod.json
└── data/<name>/pack.json
```

Sprites are resolved in this order: `./assets` (or `../assets`) so a source checkout picks up
edited art, the folder next to the executable (`build/native/assets` after `make release`), then
a one-time extraction into `<dataDir>/assets`.

Extraction reads `assets/index.txt`, a manifest generated at build time, because a GraalVM
executable has no jar to walk and cannot list its classpath. `make release` embeds the sprites
with `-H:IncludeResources=assets/.*`, so a native binary carries its art with it. At start-up
the client prints which asset directory it chose and how many sprites it indexed — the first
thing to check if textures ever fall back to flat colours:

```
[assets] /home/you/.terrablock/assets
[assets] 64 sprites indexed from /home/you/.terrablock/assets
```

Block definitions name the sprite they use, so a whole family of blocks shares one file, and logic
parts additionally carry their state in the sprite name:

* `Lever.png` / `LeverOn.png` and `Button.png` / `ButtonOn.png` — one lever block reads the same two
  sprites whatever width the wrench has set; there is no `Lever16.png`. The client draws the `…On`
  variant whenever the part is live, so a flipped lever and a pushed button need no new block ids.
* `ANDGate.png` plus `ANDGateE/S/W/N.png` — the block's configuration is appended to the sprite
  name, so rotating a gate with the wrench changes its look. Any block can use this: add the extra
  PNGs and the renderer uses them (`PlatformTop/Middle/Bottom` does the same for height).
* Wires are **connected textures**. The sprite is picked from the sides that reach another wire,
  named with those sides in N, E, S, W order: `Wire.png` (isolated), `WireN.png`, `WireES.png`,
  `WireNSW.png`, `WireNESW.png` and the ten other combinations. A missing combination falls back to
  `Wire.png`.
* `Wire*.png` should be greyscale. The client tints wires itself — dull dark red at zero, bright red
  at full power — so the tint follows the analog value on a wire instead of the sprite baking a
  colour, and one file serves all 1, 4, 8, 16 and 32 bit runs.

Native builds also need raylib's struct types registered: javaCPP allocates the `Texture` that
`LoadTexture` returns by value through `Unsafe`, which a native image refuses for unregistered
types — every sprite then throws and quietly falls back to drawn shapes. `make release` generates
`native-image/reflect-config.json` from the jaylib jar (54 types) and passes that directory to
`native-image`, so nothing has to be maintained by hand.

## Saves

Worlds are stored per seed in `saves/<seed>/world.sav`:

* one UTF-8 header line `META:{…json…}` (seed, mode, hostiles, modified time) so the world list
  can be shown without decompressing;
* a zlib-compressed JSON body holding the player, inventory, block edits, block entities,
  logic cells and chest contents.

The format is deliberately readable and version-tolerant. Old **Lua** saves are detected and
rejected with a clear message instead of being half-loaded — start a new world or use the Lua
build to migrate.

## Mods and data packs

Content is declarative JSON. Nothing is executed, so a pack cannot run arbitrary code and
works identically on every platform.

**Data pack** — `data/<name>/pack.json`, loaded before mods, ordered by `priority`:

```json
{
  "name": "Example Pack",
  "version": "1.0",
  "description": "Adds a crystal block and a recipe for it.",
  "priority": 0,
  "lang": { "CrystalBrick": "Crystal Brick" },
  "blocks": {
    "CrystalBrick": {
      "color": [0.55, 0.85, 0.95],
      "hard": 1.4,
      "tool": "pickaxe",
      "solid": true,
      "cat": "blocks",
      "drop": "CrystalBrick"
    }
  },
  "items": {
    "Amulet": { "name": "Amulet", "color": [0.8, 0.6, 1.0], "consumable": { "hp": 10, "hunger": 2 } }
  },
  "tools": {
    "IronWrench": { "name": "Iron Wrench", "power": 1.4, "speed": 1.2, "type": "wrench", "dmg": 3 }
  },
  "recipes": [
    {
      "cat": "blocks", "station": "workbench", "name": "Crystal Brick",
      "ingredients": [["Crystal", 2], ["Stone", 1]],
      "result": ["CrystalBrick", 4]
    }
  ],
  "smelt": [ { "in": "Sand", "out": "Glass", "outN": 1, "fuel": 1 } ],
  "tags": { "Wood": ["Planks", "PinePlanks", "BirchPlanks"] }
}
```

**Mod** — `mods/<name>/mod.json` uses exactly the same schema; the `mod`/`datapack` distinction
only affects the Mods screen label and load order.

Sprites are optional. Drop PNGs into `textures/<blocks|items|tools|entities|ui>/` inside the
pack folder and they replace the built-in art by file name:

```
mods/MyMod/
├── mod.json
├── icon.png
└── textures/blocks/CrystalBrick.png
```

A block def may name a `texture`, a `shape`, and the tools it responds to. Several blocks can point
at one PNG, and a block with no art at all can borrow a drawn placeholder:

```json
"blocks": {
  "RubyLever": {
    "color": [0.9, 0.2, 0.3], "hard": 0.5, "interact": "logic",
    "texture": "Lever", "shape": "lever"
  }
}
```

`texture` is the sprite key under `assets/blocks/` (it defaults to the block id), so `"texture":
"Lever"` reuses the lever art — `LeverOn` included — instead of shipping a second pair of PNGs.
`shape` is the raylib-drawn placeholder used when that sprite is missing: `box`, `wire`, `lever`,
`button`, `gate` or `lamp`. Levers, buttons, wires, gates and lamps ship with both, which is why the
vanilla art set is smaller than the block list. Anything with neither still falls back to its
`color`, exactly like the original.

Three more fields turn a block into a logic part without any code:

| Field | Effect |
| --- | --- |
| `"wire": true` | a conductor: runs of it join into one net |
| `"wireable": true` | wires visibly attach to it (gates, lamps, sources, boards) |
| `"configure": "bits"` / `"rotate"` / `"platform"` / `"menu"` | what a wrench click does; `"menu"` also needs `"menu": "board"` |

`"configure"` is why new blocks need no wrench code: a mod that adds a gate gets bit widths, facing
rotation, or its own screen for free, and `ModRegistry.configure()` can give an existing block one
too.

A block with `"light": true` counts as a light source at night, the same way a Torch does — that
is the one block field a pack can use to affect the world rather than just the block's own look.

### Worked example

`examples/mods/amber/` is a complete mod to copy and poke at: three blocks (an opaque brick, a
translucent glass, a lamp that counts as a light source), a gem, an axe, four workbench recipes,
a furnace recipe, language strings, a tag and five sprites — all made from vanilla ingredients.

```sh
cp -r examples/mods/amber ~/.terrablock/mods/   # then start the client
```

It shows up under **Mods & packs → Installed** and in creative mode's inventory (`Amber…` sorts to
the front). `examples/mods/amber/README.md` maps each part of the manifest onto what it proves,
and lists what this format still cannot do (code, worldgen, live reload).

### Jar mods (code)

Folder packs are declarations. A **jar mod** is code with full control of the game: drop
`mymod.jar` into `mods/` and it is discovered with Java's `ServiceLoader`, so the jar only needs its
classes plus `META-INF/services/terrablock.core.modapi.CoreMod` listing the entry class.

```kotlin
class RubyMod : CoreMod {
    override val id = "ruby"

    override fun onInit(registry: ModRegistry) {
        registry.block(BlockDef("RubyOre", Rgb(0.85f, 0.18f, 0.32f), 2.4, tool = "pickaxe", solid = true))
        registry.recipe("Ruby from ore", listOf("RubyOre" to 1), "Crystal", 1)
        registry.lang("RubyOre", "Ruby Ore")
        registry.texture("RubyOre", "/path/to/RubyOre.png")
        registry.behavior("RubyOre", BlockHooks(onBreak = { println("broke") }))
        registry.configure("Display", "rotate")          // extend a vanilla block too
        registry.wireable("RubyOre", wire = false)       // wires attach to it
    }
}
```

* Order is fixed and documented: every mod's `onPreInit` → data packs (by `priority`) → every mod's
  `onInit` → vanilla tags. Packs and mods write the same tables, so either can override the other;
  registering an existing id logs `replaced block TNT` and wins.
* `ModRegistry` mirrors what packs can do and adds what only code can: block behaviours
  (`onPlace`/`onBreak`/`onUse`/`onTick`, called from `Chunks`, `Mining` and the tick loop), scripted
  interactions, and changing a vanilla block's wrench mode or wire flags.
* A jar may also list a `terrablock.client.modapi.ClientMod` for HUD drawing and key handling; the
  same jar can ship both, and the client never trusts client-side world edits.
* A mod that throws during init is disabled with a message instead of killing the game, and one that
  throws on every tick is dropped after 200 failures. Loaded jars are listed under
  **Mods & packs → Installed**.
* Native builds (`build/native/TerraBlock`) run no jar mods: they are self-contained single files.

**Amber Workshop as a jar.** `examples/mods/amber-core/` is the same amber content written against
`CoreMod` instead of `mod.json` — three blocks, the gem, the axe, four recipes, a smelt recipe, a tag,
language keys, and its five sprites packed inside the jar (unpacked into `mods/amber/` at start-up and
wired to the blocks through `registry.texture`). It is what `examples/mods/amber.jar` is built from:

```sh
./gradlew :example-amber:jar          # -> examples/mods/amber.jar
cp examples/mods/amber.jar ~/.terrablock/mods/
```

The client prints `[mods] amber 1.0.0 (amber.jar)` and `[mod:amber] registered 3 blocks, 1 item, 1
tool, 4 recipes` at start-up; the ambers then appear in creative mode and under **Mods & packs →
Installed**.
  Use the jar build (`make jar`) while developing a mod.

## Architecture

```
core/src/main/kotlin/terrablock/core/
├── Cfg.kt                 tunables + config.json loader
├── GameDirs.kt            data dirs, config lookup, asset extraction
├── GameState.kt           `object S`: the shared mutable world/UI state
├── ClientHooks.kt         callbacks the client installs (editors, station tabs)
├── model/                 PosKey, Block, Chunk, ItemStack, Inventory, Player, Enemy, Drop
├── data/                  block/tool/item definitions and recipes
├── world/                 Perlin noise, terrain generation, chunks and streaming
├── entities/              block entities, mobs, drops, player physics, creative inventory
├── systems/               ticks, mining, water, TNT, logic, save, commands, content packs
└── network/               wire Protocol + NetClient
```

| Kotlin | Original |
| --- | --- |
| `client/.../Main.kt`, `Game.kt` | `main.lua` |
| `core/.../GameState.kt` | `src/state.lua` |
| `core/.../world/*` | `src/world/*` |
| `core/.../entities/*` | `src/entities/*` |
| `core/.../systems/*` | `src/systems/*` |
| `core/.../network/NetClient.kt` | `src/network/client.lua` |
| `server/.../Host.kt`, `ServerWorld.kt` | `server/host.lua`, `server/world.lua` |
| `client/.../render/Icons.kt` | `src/ui/icons.lua` |
| `client/.../render/Hud.kt` | `src/ui/hud.lua` |
| `client/.../ui/Widgets.kt` | `src/ui/widgets.lua` |
| `client/.../ui/SlotUi.kt`, `InventoryUi.kt` | `src/ui/slot.lua`, `slot/*`, `inventory.lua` |
| `client/.../ui/StationUi.kt` | `src/ui/station.lua`, `crafting.lua`, `furnace.lua`, `chest.lua` |
| `client/.../ui/BoardEditor.kt` | `src/ui/board_editor.lua` |
| `client/.../ui/ProgramEditor.kt` | `src/ui/program_editor.lua` |
| `client/.../ui/MenuUi.kt`, `WorldSelectUi.kt`, `WorldCreateUi.kt`, `ModsUi.kt` | `src/systems/menu.lua`, `src/ui/world_select.lua`, `world_create.lua`, `mods_menu.lua` |

Design rules worth keeping:

* **`core` must stay graphics-free and headless-safe.** It may touch `java.nio`, `java.net` and
  `java.util.zip`, never Raylib. The server runs entirely on it.
* **Client-only concerns go through `ClientHooks`.** Opening the circuit editor, switching a
  station tab and quitting to the menu are callbacks the client installs at start-up.
* **World edits flow through `Chunks`.** `Chunks.editListener` forwards edits to the server
  when connected; the server replays its edit list to every joining player.
* **Inventories are 1-based**, mirroring Lua so the UI code reads the same as the original.
* Raylib structs (`Color`, `Vector2`, `Rectangle`) allocate native memory: build them through
  `render/Draw.kt`, which reuses one instance per call instead of allocating in the loop.
* **Screens are built from the design system, not from pixels.** `render/Theme.kt` holds the palette,
  spacing, radii and UI scale; `render/Fonts.kt` the type roles; `ui/Layout.kt` and `ui/Widgets.kt` the
  chrome and controls. A screen picks tokens and composes boxes — no raw colours or magic offsets.
  `docs/UI_DESIGN.md` is the reference.

## Multiplayer protocol

Line based UTF-8 over TCP, tab separated. Numeric fields are validated on both ends, strings
are length-limited, and players must `JOIN` before anything else is accepted.

Client → server: `JOIN <name>`, `POS <x> <y> <facing>`, `EDIT <x> <y> <bg> <block|-1>`,
`ATTACK <mobId> <damage>`, `BLAST <x> <y>`, `CHAT <text>`.

Server → client: `WELCOME <id> <seed> <mode> <hostiles>`, `READY`, `EDIT`, `PLAYER`, `POS`,
`LEFT <id>`, `PSTATE`, `MOBS_BEGIN` / `MOB …` / `MOBS_END`, `CHAT`, `CHAT_HISTORY`, `ERROR`.

The server refuses edits that are off-grid, out of range (256 px from the player), of an
unknown block type let through as an id, or beyond the 50 000-edit ceiling.

## Differences from the Lua build

These are deliberate, and are the only places behaviour is not a 1:1 port:

| Area | Lua | Kotlin |
| --- | --- | --- |
| Rendering | LÖVE2D | Jaylib/Raylib — same visuals, procedural art for missing sprites |
| Server window | LÖVE window with a dashboard | terminal: status line, chat log, console commands |
| Saves | Lua table dumps | JSON + zlib with a `META:` header (old Lua saves rejected) |
| Mods / data packs | executed Lua | declarative JSON (safer, portable, no runtime) |
| Programmable circuits | Lua sandbox | statements, conditionals and 16 memory slots per circuit |
| Networking | LuaSocket | blocking sockets on two threads; non-blocking NIO selector on the server |

Everything else — terrain, mobs, combat, mining, water, TNT, logic gates, crafting, stations,
the circuit board and programmable circuits — is a direct port.

## Troubleshooting

* **`java: command not found` / wrong version** — install JDK 17+; `./gradlew -version` shows
  the JVM Gradle will use.
* **Client opens a black window** — the display driver could not create an OpenGL context;
  update GPU drivers or run on a machine with a desktop session.
* **`Could not bind port`** — another server instance is running, or pick a different port as
  the second argument.
* **Old save won't load** — it is a Lua save; the port refuses it on purpose. Create a new
  world, or load it in the Lua build and rebuild your world there.
* **Mods don't show up** — check the Mods screen: parse errors are listed there and printed to
  the terminal, and the folder must contain `mod.json` / `pack.json`.

## Contributing

* Keep the module boundary: gameplay in `core`, presentation in `client`.
* Comment the *why*, and name the original Lua file when a block is a port.
* Add new tunables to `Cfg.kt` (with a `config.json` key where it makes sense) rather than
  hardcoding numbers in systems.
* New content should be possible as a data pack — if a feature needs a code change, consider
  whether the JSON schema could carry it instead.

## Credits

* Game design and the original Lua implementation: the TerraBlock project.
* UI typeface: [Silkscreen](https://github.com/googlefonts/silkscreen) by Jason Kottke and the
  Silkscreen Project Authors, licensed under the SIL Open Font License 1.1
  (`assets/ui/font/OFL.txt`, also shipped in the client jar).
* Engine bindings: [Jaylib](https://github.com/electronstudio/jaylib) over raylib.
