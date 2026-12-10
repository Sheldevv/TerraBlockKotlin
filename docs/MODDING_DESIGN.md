# TerraBlock Modding System — Design

Status: **phase 1 shipped** — jar loading, `CoreMod`/`ModRegistry` and `ClientMod` exist (see
`core/.../modapi/`, `client/.../modapi/`); phases 2–3 (Lua tier, resource-pack chooser, hot reload)
are still proposal. Kotlin port (`KotlinPort/`), desktop only.

What is in the code today, in the terms of this document:

* `CoreMod` (`onPreInit` / `onInit` / `onTick`) and `ClientMod` (`onInit` / `onDrawHud` / `onKey`),
  discovered with `ServiceLoader` from `mods/<name>.jar` on one shared `URLClassLoader`.
* `ModRegistry`: blocks, items, tools, recipes, smelting, tags, language, textures, block hooks,
  interactions, and `configure()`/`wireable()` to extend a block that already exists.
* Fixed order: mods `onPreInit` → data packs (by `priority`) → mods `onInit` → vanilla tags. A mod
  that throws is disabled and reported instead of taking the game down; a mod that throws 200 ticks
  is dropped. Loaded jars show in **Mods & packs → Installed**.
* Block behaviour hooks are consulted by `Chunks.place/destroy`, `Mining.unitUse` and the tick loop.
* The per-block fields `configure`, `wire`, `wireable` and `menu` are how a mod block gets the wrench,
  wire attachments and its own screen without core changes — `menu` names a client screen registered
  through `ClientHooks.menus`, which is the seam the design asked for on the client side.
* Not yet: separate `-api` Gradle modules (the API classes live in `core`/`client` today), the Lua
  tier, `load-order.txt`, `tools/mod-dev/`, and jar mods inside native executables (native builds run
  no mods by design).

Mods are **`.jar` files with full control of the game**, in three kinds that map onto the three modules
we already build (Minecraft's model, not a sandbox):

| Kind | Controls | Runs on | Java `uses` entry |
|---|---|---|---|
| **Core Mod** | the shared game — blocks, items, recipes, worldgen, saves, logic, ticks | everywhere | `terrablock.core.CoreMod` |
| **Server Mod** | the host — protocol, players, rules, netcode, per-tick authority | server only | `terrablock.server.ServerMod` |
| **Client Mod** | visuals, UI screens, widgets, HUD, keybinds | client only | `terrablock.client.ClientMod` |

A mod is one jar that may implement any combination (one, two or all three). It is written against a
**mod API jar**, dropped into `mods/`, and loaded by a `URLClassLoader` in a defined order. Nothing is
sandboxed: a mod runs with the game's full privileges, exactly like a Minecraft coremod.

Desktop only. The web/mobile story would be separate and is out of scope; the loader is a no-op when
there is no classloader (a future WASM build simply ships no mods).

## What exists today

`core/systems/Content.kt` loads two kinds of folder from the data directory:

```
mods/<name>/mod.json          + icon.png, textures/{blocks,items,tools,entities,ui}/*.png
data/<name>/pack.json         + same optional pieces, plus "priority"
```

Both are handed to the same `applyContent()`, which understands `lang`, `blocks`, `items`
(`consumable`), `tools`, `recipes`, `smelt`, `tags`; then `scanTextures()` maps a sprite file to a
logical id via `S.textureOverrides`, and manifest metadata goes to `Content.entries` for the Mods UI.
`Content.loadAll()` runs datapacks (sorted by `priority`) → mods (folder name order) →
`Registry.seedVanilla()`. Definitions merge into `Defs.blocks` / `Defs.tools` / `Defs.items`, which
`S.blockDefs` and friends alias, so the client and the headless server already share one content
pipeline.

The original Lua loader (`src/systems/mods.lua`) offered, per mod: `registerBlock`, `registerItem`,
`registerTool`, `registerRecipe`, `registerSmeltRecipe`, `registerInteraction`, `registerBehavior`,
`tagItem`, `setLang`, `onTick`, `onTickEvery`, `log`, `GRID`.

Gap list — reachable in Lua, not reachable in JSON today:

| Lua API | JSON today | Where it lands |
|---|---|---|
| `registerBlock/Item/Tool/Recipe/Smelt` | yes | `blocks`, `items`, `tools`, `recipes`, `smelt` |
| `tagItem`, `setLang` | yes | `tags`, `lang` |
| `registerInteraction` | only via built-in `interact` names | `BlockDef.interact` → `PlayerSystem.doInteract` |
| `registerBehavior {onTick,onPlace,onBreak,onUse}` | no | `Registry.behaviors` (exists, nothing registers) |
| `onTick` / `onTickEvery` | no | `Ticks.register` |
| worldgen additions | no | `TerrainGen` hardcodes `Log`, `Grass`, `Coal`, biomes |
| client callbacks | no | `ClientHooks` (4 hardwired lambdas) |
| server rules | no | string dispatch in `Host.handle()` |

Structural problems the jar system has to solve on the way in:

* **No reload.** Definitions seed once in `Defs.init`; developers rebuild the game to test a block.
* **No validation.** A malformed recipe is silently skipped (`continue`), a bad colour falls back to
  grey, and a pack with one bad key still half-applies.
* **No namespacing.** Ids are global strings across defs, saves, protocol and `textureOverrides`.

## Target layout

```
modules
├── core-api/     published, stable API: CoreMod, BlockDef, Registry, events, WorldHooks
├── client-api/   depends on core-api and Jaylib: ClientMod, Renderer, Screen, KeyBind
├── server-api/   depends on core-api: ServerMod, ServerPlayer, Packet
├── core/         implementation + coreapi.backend: internal
├── client/       implementation + clientapi.backend: internal
└── server/       implementation + serverapi.backend: internal

tools/mod-dev/    example mods, run configs, the API javadoc bundle
```

Why API modules rather than a hand-curated whitelist of the existing classes: a curated list drifts
the moment someone renames a field, and a mod compiled against `terrablock.core.S` would break on the
next internal refactor. The API surface is real classes that only shrink with a major version bump;
the implementation stays free to change. The rule for contributors becomes: **if a mod needs to touch
something that is not in the API modules, that is a missing API, not a missing permission.**

A mod jar is a plain Gradle `java-library` project:

```kotlin
dependencies { compileOnly("com.terrablock:core-api:1.0") }
```

and, because a core mod has full control, it can `implementation` any library it likes (bundled into its
shaded jar). The loader puts all mod jars on one classloader so mods can depend on each other.

## The mod entry points

```kotlin
package terrablock.core

/** Everything a core mod can register against. */
interface CoreMod {
    val id: String
    val name: String get() = id
    val version: String get() = "1.0"
    val api: Int get() = CoreApi.VERSION

    /** Runs before vanilla content exists: the place to override vanilla ids. */
    fun onPreInit(registry: CoreRegistry) {}

    /** Runs after vanilla + packs + lower-priority mods: add or replace content. */
    fun onInit(registry: CoreRegistry) {}

    /** Every fixed tick (20/s). */
    fun onTick(world: WorldAccess) {}

    /** Before and after a world load/save, for extra persisted state. */
    fun onWorldLoad(save: SaveData) {}
    fun onWorldSave(save: SaveData) {}
}
```

```kotlin
package terrablock.server

interface ServerMod {
    val id: String; val version: String get() = "1.0"

    fun onInit(server: ServerAccess) {}

    /** Return [PacketResult.Cancel] to swallow a packet before the vanilla handler sees it. */
    fun onPacket(player: ServerPlayer, packet: Packet): PacketResult = PacketResult.Pass

    /** Replace or extend the vanilla handler for an opcode ("EDIT", "CHAT", "JOIN", "ATTACK", …). */
    fun onRegisterHandlers(handlers: MutableMap<String, PacketHandler>) {}

    fun onJoin(player: ServerPlayer) {}
    fun onLeave(player: ServerPlayer) {}

    /** Before a world change reaches the host and every client. Cancel to veto. */
    fun onBlockChange(event: BlockChangeEvent): Boolean = true

    /** Send anything: a vanilla line or a custom opcode, to one player or all. */
    fun onTick(server: ServerAccess) {}
}
```

```kotlin
package terrablock.client

interface ClientMod {
    val id: String; val version: String get() = "1.0"

    fun onInit(client: ClientAccess) {}

    /** Draw over the world, over or under the HUD, or take the whole screen in "replace". */
    fun onDrawWorld(g: Renderer, view: View) {}
    fun onDrawHud(g: Renderer, view: View) {}
    fun onDrawScreen(g: Renderer, view: View) {}

    /** Input that reached no open screen; return true to claim the key/mouse event. */
    fun onKey(key: KeyEvent): Boolean = false
    fun onMouse(button: Int, x: Int, y: Int): Boolean = false

    /** React to the server: chat, state snapshots, custom opcodes. */
    fun onNetwork(event: NetEvent) {}

    fun onTick(client: ClientAccess) {}
}
```

### Reaching the game (the `*Access` objects)

Not hand-wrapped: the API exposes real state, like a modded Minecraft does.

```kotlin
interface CoreRegistry {
    fun block(def: BlockDef)                       // also: item, tool, recipe, smelt, tag, lang
    fun behavior(blockType: String, hooks: BlockHooks)
    fun interaction(blockType: String, handler: (Block) -> Boolean)
    fun oreRule(rule: OreRule)
    fun biome(biome: BiomeDef)
    fun texture(kind: String, id: String, sprite: ImageSource)
    fun addon(id: String, value: Any)              // typed bag for other mods to find
}

interface ServerAccess {
    val world: WorldAccess
    fun broadcast(packet: Packet)
    fun send(player: ServerPlayer, packet: Packet)
    fun registerOpcode(name: String)               // "MYMOD_STATE" becomes legal on the wire
    fun kick(player: ServerPlayer, reason: String)
}

interface ClientAccess {
    val world: WorldView
    val renderer: Renderer                         // the existing Draw helpers
    fun screen(screen: ModScreen)                  // stacked screen, draws with everything else
    fun bind(key: KeyBind, label: String, action: () -> Unit)
    fun send(packet: Packet)
    fun texture(path: String): Texture             // Icons-level cache, so mods share VRAM rules
}
```

`ClientHooks` — today four closed lambdas (`openBoardEditor`, `openProgramEditor`, `setStationTab`,
`requestQuitToMenu`) — becomes a registered slot list, so a client mod can open its own screen from a
block interaction, add its own top-level menu button, or stack a HUD widget without a core change.

## Loader

`Loader` in each module, run once at start-up, before world load and before `Game.init()`:

1. `mods/` scan: every `*.jar`. Also still reads today's `mod.json` folder packs (the declarations
   become an internal core mod), so existing content keeps working.
2. `META-INF/services/terrablock.core.CoreMod` (and `ServerMod`, `ClientMod`) — the Java
   [ServiceLoader](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/util/ServiceLoader.html)
   pattern. Each jar lists the class and the module it provides:

   ```
   # META-INF/services/terrablock.core.CoreMod
   com.example.ruby.RubyMod
   ```

   A jar with only `ClientMod` listed is silently ignored on the server, which is what makes a client
   mod server-optional for free: **the client never has to install a server mod, and a server never
   sees a client mod** unless it also ships a core/server entry.
3. Side mismatch is never an error. `clientOnly` jars on the server print one line at boot and drop out.
4. Order: `onPreInit` (all core mods) → vanilla content → packs → `onInit` (all core mods), then
   server mods `onInit`, then client mods `onInit`. An optional **load order** file, `mods/load-order.txt`
   (one folder name per line), settles conflicts; otherwise alphabetical by `id`.
5. Failures are isolated: a throwing `onInit` disables that mod (logged, listed in `ModsUi`) instead of
   killing the game, but a mod that throws every tick is dropped after N failures with a message.

Nothing here uses reflection beyond `ServiceLoader` and nothing needs GraalVM config: the native
client and server run no mods (they are self-contained, that is the point of the native build). The
desktop launch scripts and the jars get mods; the native executables stay vanilla. Stated loudly in
the docs so nobody debugs "mods not loading" in the binary.

## Overriding and adding

* **Adding** is the common case: new ids. Ids are validated (`^[A-Za-z][A-Za-z0-9_]{0,31}$`, no tabs or
  newlines, because they cross the wire) and conventionally `<modid>_<Name>`.
* **Overriding vanilla** is explicit: `registry.block(BlockDef(…))` with an existing id logs
  `[mod:ruby] replaced block Tnt` and wins. A mod overriding a block id it does not own in
  `onPreInit` is the intended way to change vanilla stats; in `onInit` the same call still wins, later mods
  win over earlier ones.
* **Ids stay flat.** Namespacing would rewrite the wire protocol and every save. The convention +
  loaded-mod list gives the same clarity without migration.

## What each kind can actually touch

This is the part that decides whether the design is real, so here is the concrete seam per module.

### Core mod seams

| Want to change | Today | Seam needed |
|---|---|---|
| block/item/tool/recipe stats | `Content.applyContent` JSON | `CoreRegistry` writes `Defs`/`Recipes`; `Defs`/`Recipes`/`Registry` gain `reset()` + `seedVanilla()` |
| block behaviour | `Registry.behaviors` (empty), `interact` string dispatch in `PlayerSystem.doInteract` | `BlockHooks` (onTick/onPlace/onBreak/onUse) consulted from `Chunks.place/destroy`, `Ticks`, `Mining.unitUse` |
| hardcoded special cases | `sel == "Wrench"`, `type == "Tnt"`, `type == "Platform"` inside `Mining.unitUse` | move behind `BlockDef` flags / hooks first, or mods cannot add a wrench-like tool |
| worldgen | `TerrainGen` arrays of ids | `CoreRegistry.oreRule/biome/decoration`, applied after vanilla placement so existing seeds are unchanged when no mod loads |
| fixed tick | `Ticks.register` handlers | ordered handler list with mod id; unregister on mod disable |
| saves | `SaveGame` private helpers, JSON body | a `"mods": { "ruby": { … } }` section in the document, written from `onWorldSave`; unknown ids already survive (flat ids, colour fallback) |
| logic | `Logic`, `LogicCell`, `Programmable` | mods may add logic types by id; anything deeper is a core change, not an API gap |

### Server mod seams

`Host.handle()` currently dispatches on a `when (fields[0])` over `JOIN`, `EDIT`, `ATTACK`, `CHAT`, … The
seam is that `when` becoming a `Map<String, PacketHandler>` that mods receive in `onRegisterHandlers` and
can replace or add to (`registerOpcode` makes a new opcode legal and documented). Everything that makes
a server a server — who may edit, mob spawning rules, chat filtering, teleports, custom game modes — is
expressible from there plus `onBlockChange` and `onTick`, without the client knowing anything happened,
because the wire format is still the plain tab-separated lines in `Protocol`.

Key consequence: **a server mod is invisible to vanilla clients.** It may only send opcodes a vanilla
client ignores (the client drops unknown lines already) or vanilla lines. Anything that needs client
cooperation ships a client mod too; the client mod's availability is advertised by the server mod in a
`HELLO`-style line the vanilla client ignores.

### Client mod seams

| Want to change | Seam |
|---|---|
| draw after the world (`WorldRenderer.draw`) / after HUD (`Hud.draw`) | `onDrawWorld`, `onDrawHud` callbacks slotted into `Game.drawPlaying` |
| own full screen (inventory-like) | `ClientAccess.screen(ModScreen)` + `onKey` returned `true` to swallow input |
| title/menu buttons | `Menus` button registration (`MenuUi.showMain` reads a list) |
| keybinds | `KeyBinds` is a plain object with fixed fields; becomes a registry (`bind(KeyBind, label, action)`), shown in the controls overlay |
| textures | `Icons.textureByPath` and `GameDirs` already accept any path; mods ship sprites in their jar and unpack them into `mods/<jar>/assets` |
| cursor, chat, tooltip | replaced by drawing over them; no need to fork `Draw` |

A client mod cannot change world rules — `S.blocks` edits made client-side are local-only and the server
owns the world. That is a correctness rule, not an API limit: the API does not expose an edit path that
looks authoritative.

## Saves and multiplayer

* Save ids stay flat; a world with mod blocks renders those blocks via colour fallback when the mod is
  absent, and keeps them when it returns. `META:` records the mod list (`"mods": ["ruby@1.0"]`) so the
  world list can warn.
* Server mods own authority; client mods never validate. A server mod may require a client mod through
  its own handshake opcode — the loader does not enforce it, because "full control" means the mod
  decides.
* `Content.loadAll()` stays for JSON packs and runs inside the internal core mod, so both worlds
  (declarative packs, jars) load in one ordered pass.

## Developer workflow

* **`tools/mod-dev/`** — two example mods: `ruby` (core mod: block, ore rule, recipe, sprite) and
  `hudclock` (client mod: HUD widget + F9 keybind). Both plain Gradle projects against the API jars.
* `./gradlew installDist` then copy `build/libs/*.jar` into `~/.terrablock/mods/`. A `:client:runMods`
  task symlinks `tools/mod-dev/*/build/libs` for a tight loop.
* **Hot reload** is a phase-3 convenience, not a requirement: restarting the client with a jar swap is
  the supported path.
* `ModsUi` grows an **Installed** tab listing loaded jars, their kind(s), entry classes and any errors.
* `docs/MODDING.md` — the API reference, generated from KDoc for the three API modules.

## Phases

0. **Seams** — `Defs`/`Recipes`/`Registry` `reset()` + `seedVanilla()`, `Registry`/`BlockDef` queries
   replace the hardcoded id checks, `Ticks` gains ordered/unregisterable handlers, `Host.handle`
   becomes a handler map, `KeyBinds` becomes a registry. No mods can load yet; no behaviour change.
1. **Loader + core mods** — `core-api` + `Loader` + `ServiceLoader`, `tools/mod-dev/ruby` proving a
   block, ore and recipe. `ModsUi` Installed tab.
2. **Client and server mods** — `client-api`/`server-api`, screens, keybinds, draw hooks, packet
   handlers; `hudclock` and a small server mod as examples; JSON packs migrated onto the internal core
   mod.
3. **Polish** — reload button, `load-order.txt`, `docs/MODDING.md`, native-build warning, `Content.validate`.

## Open decisions

1. **API shape: interfaces in separate `-api` modules (recommended) vs. a curated subset of existing
   classes.** The first costs a restructure now and stays stable; the second is free today and breaks
   mods on the next refactor.
2. **Does `Full control` mean the API exposes `S` itself?** Recommendation: expose the `*Access` objects
   plus `WorldAccess` that wrap `S` but keep the door open (`WorldAccess.state` returns `S`), so a mod
   that needs something not yet wrapped is not blocked, while the documented path stays narrow.
3. **Native builds.** Recommended: no mods in native executables (keeps them self-contained and
   single-file). Alternative: a `make release-mods` variant that skips `-H:+UnlockExperimentalVMOptions`
   juggling and simply documents that mods need the jar build.
4. **Hot reload.** Recommended: skip in phase 1, keep `reset()` cheap so it can be added later.

## Languages

A mod author picks the language; the loader treats all three the same way, as *a jar (or folder) that
provides entry points*, so the three kinds (Core/Server/Client) apply unchanged to every language.

| Language | Unit | Entry point | Full control |
|---|---|---|---|
| Kotlin / Java / any JVM language | `.jar` | class implementing `CoreMod`/`ServerMod`/`ClientMod` | yes — the API as designed |
| Lua | `.jar` (or folder) containing `*.lua` | `init.lua` returning a table, called once | no — scripted tier, see below |
| Data / resource pack | `.zip` or folder | `pack.json` + JSON + PNG | no — declarative only |

### Kotlin and Java

The primary path, unchanged from the rest of this document: compile against `core-api`/`client-api`/
`server-api` and list the implementing class under `META-INF/services`. Kotlin and Java are the only
languages that get the native types (screens, packets, world access), because they are the only ones
that can implement the interfaces safely and fast enough for a per-tick and per-frame callback.

### Lua

Two ways in, and the difference matters:

* **Compiled to bytecode offline (recommended for distribution).** `luac -o mod.luac init.lua` and put
  the `.luac` in the jar; LuaJ loads precompiled chunks directly, so start-up cost is a `load` call.
* **Source `.lua` in the jar.** Works too; the script is compiled by LuaJ on first load and cached in
  `<dataDir>/cache/scripts/<jar-sha>/` so a second launch does not re-parse.

Runtime: **LuaJ** ([luaj/luaj](https://github.com/luaj/luaj)), the same pure-Java-Lua family the original game
already used for LÖVE-side logic, so the syntax mods are written in is the same Lua 5.2-ish dialect the
Lua build used. It ships JSR-223 bindings, but the direct `Globals` API is used instead:

```kotlin
val globals = JsePlatform.sealedGlobals()        // no io, no os.execute, no luajava
val chunk = globals.load(source, "mod")
val api = LuaTable()
bindCoreApi(api, coreRegistry)                   // registerBlock, registerRecipe, tagItem, …
chunk.call(api)
```

* `sealedGlobals()` instead of `standardGlobals()` keeps `io`, `os.execute` and `luajava` out of reach.
  That is the deliberate difference from a Lua *plugin*: a Lua script cannot open sockets or load JVM
  classes, no matter what the file says.
* Everything reachable from Lua is a thin adapter over the same `CoreRegistry` the Kotlin API uses, so
  `registerBlock{...}` and `registry.block(...)` produce identical defs. The Lua surface mirrors the
  original API exactly (`registerBlock`, `registerItem`, `registerTool`, `registerRecipe`,
  `registerSmeltRecipe`, `registerInteraction`, `registerBehavior`, `tagItem`, `setLang`, `onTick`,
  `onTickEvery`, `log`), which means **existing Lua mods run with only the container changed**: the
  folder becomes a zip/jar.
* Callbacks Lua registers (`onTick`, interactions) are invoked from the same hooks as Kotlin ones, with
  a per-tick budget (a script that exceeds it is disabled with a message rather than freezing the game).
* Lua mods are **core-side only**. There is no Lua adapter for screens, custom packets or keybinds in
  v1: those need types, and the honest answer is "write it in Kotlin" (or ship a Kotlin client mod that
  loads the Lua for data). A future `lua-api` module could map `ClientMod` onto Lua tables, but it buys
  little over Kotlin and a lot of surface area.
* Lua in a jar with a Kotlin class is allowed: the class is the entry point and loads the scripts, which
  is how a Lua mod gets a client part.

Precedence: if a jar provides both a `META-INF/services` entry and `init.lua`, the class wins and the
script is loaded only if the class asks for it (`CoreRegistry.lua(path)`). No silent double-loading.

### Packs are just a zip (or a folder)

Data packs and resource/texture packs need no manifest class and no build step. The same folder layout
works as a directory or zipped as `.zip` (or the game's own `.tbpack` extension, which is a zip that
opens the same way):

```
mypack.zip
├── pack.json           # name, version, description, priority
├── blocks.json         # or everything inline in pack.json — both accepted
├── data/
│   ├── recipes.json
│   └── tags.json
├── textures/
│   ├── blocks/Ruby.PNG
│   ├── items/RubyGem.PNG
│   └── ui/
└── lang/en_us.json     # optional; inline "lang" in pack.json still works
```

Read with `FileSystems.newFileSystem(Path)` so the existing `Path`-based loader reads a zip exactly like
a folder — no second code path, and textures get the same override rules. Where a pack lives decides
what it is:

| Folder | Contents | Effect |
|---|---|---|
| `mods/*.zip` | JSON + PNG, no code | a data pack that also lives with the mods |
| `data/*.zip` | JSON + PNG | data pack, ordered by `priority` |
| `mods/*.jar` | code and/or `init.lua` and/or `pack.json` | a mod, which may carry content |
| `resourcepacks/*.zip` | `textures/**` only | sprite overrides, chosen in Settings, not a content pack |

A plain `.zip` of textures in `resourcepacks/` is what most people mean by "texture pack": it does not
add blocks, it replaces sprites, and the last one selected wins. `Content.textureOverrides` already does
this per logical id; the resource pack just gets a chooser and a precedence list (resource pack →
datapack → mod).

Zips are opened read-only and never extracted to the data directory: a 40 KB texture pack should not
leave 400 files on disk, and a read-only zip also means a broken pack cannot write into the game folder.

- **Caveat on the API jar.** A Lua mod needs nothing but `init.lua` and the runtime; a Kotlin mod needs
  the API classes at compile time and **must not bundle them** (`compileOnly`), because the game already
  provides them and a duplicated copy defeats the shared classloader. The dev tooling checks the jar and
  warns if `terrablock/core/CoreMod.class` is inside it.
- **Mixed-language jars** are one jar with a script and/or classes; the loader lists the language in
  `ModsUi` so a player can see why a mod is 2 KB or 2 MB.
- **The native executables stay mod-free** (decided earlier), so Lua needs no GraalVM guest-language
  setup either. Lua support is a jar-build feature, same as everything else in this document.
