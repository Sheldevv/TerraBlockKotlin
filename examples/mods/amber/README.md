# Amber Workshop — example mod

A complete, small mod for the declarative content system: three blocks, a gem, an axe, four
workbench recipes, a furnace recipe, a language pass and a tag. Everything it adds is reachable
from vanilla content, so it is playable in survival without cheating.

```
amber/
├── mod.json                     the manifest — everything below is declared in here
├── icon.png                     shown in Mods & packs (32x32)
├── textures/
│   ├── blocks/AmberBrick.png    16x16 sprites, matched by file name
│   ├── blocks/AmberGlass.png
│   ├── blocks/AmberLamp.png
│   ├── items/AmberGem.png
│   └── tools/AmberAxe.png
└── README.md
```

## Try it

Copy the folder into the `mods/` directory of your data directory and restart the client:

```sh
# Linux
cp -r KotlinPort/examples/mods/amber ~/.terrablock/mods/
# macOS
cp -r KotlinPort/examples/mods/amber "$HOME/Library/Application Support/TerraBlock/mods/"
# Windows (PowerShell)
Copy-Item -Recurse KotlinPort\examples\mods\amber "$env:APPDATA\TerraBlock\mods\"
```

Overrides go on the command line if you keep your data somewhere else:

```sh
java -Dterrablock.dataDir=/tmp/tb -jar client/build/libs/TerraBlock-client-0.4.1.jar
```

The client prints `[mods] loaded Amber Workshop` at start-up, and **Mods & packs → Installed**
lists it with its icon, version and folder. In creative mode the ambers sit at the front of the
inventory (blocks sort before tools and items); in survival, smelt `Crystal` in a furnace to get
your first `AmberGem`, then craft the blocks at a Workbench.

## What each part exercises

| Part of `mod.json` | Proves |
| --- | --- |
| `name` / `version` / `description` | Mods & packs entry, version pill |
| `icon.png` | The list icon in the Mods screen |
| `lang` | Block, item and tool names in the HUD, inventory and tooltips |
| `blocks` + `color`/`hard`/`tool` | Definition fields, break speed and required tool |
| `blocks.alpha` (AmberGlass) | Translucent rendering |
| `blocks.light` (AmberLamp) | A block that counts as a light source at night, like Torch |
| `items` (AmberGem) | An item-only id with no block behind it |
| `tools` (`type: axe`, `power`, `speed`, `dmg`) | A working tool in the Tools recipe category |
| `recipes` (`cat`, `station`, `ingredients`, `result`) | Workbench crafting rows (`cat` must be `basic`, `tools`, `weapons`, `blocks`, `stations`, `logic` or `misc`) |
| `smelt` (`in`, `out`, `outN`, `fuel`) | Furnace conversions |
| `tags` | Item tags in `Registry` (metadata; vanilla tags such as `log`, `ore`, `fuel` drive behaviour) |
| `textures/**` | Sprite override by logical id, falling back to the flat `color` when missing |

## Things this system cannot do yet

Worth knowing before writing your own, because the design doc
(`docs/MODDING_DESIGN.md`) explains why they are missing:

* **No code.** A mod is JSON plus sprites; there is no per-tick script, block behaviour hook or
  custom interaction. `Registry.registerBehavior` exists in the engine but nothing loads a mod
  into it yet.
* **No worldgen.** Ores, biomes and decorations are still hardcoded, so a mod block is only
  obtainable by crafting, smelting or trading — never by mining.
* **No live reload.** Restart the client after editing `mod.json`; the Rescan button only
  re-reads the folders that exist at that moment.
* **No namespacing.** Ids are global. Prefix yours (`Amber…`) to avoid colliding with vanilla or
  another pack, and note that ids reappear in saves and on the wire.
* **Load order** is `data/<pack>` sorted by `priority`, then `mods/<name>` alphabetically, then
  vanilla tags. A later definition silently wins over an earlier one with the same id.

## Editing it

`mod.json` is read on start-up, so the loop is: edit, restart, look. Rescan (Mods & packs)
re-reads the folders if you added or removed one. If a value is malformed the pack keeps the
working parts: a bad colour falls back to grey, a recipe without ingredients is skipped, and a
manifest that is not valid JSON shows up under `errors` in the Mods screen and as a
`[mods] … failed` line in the terminal.
