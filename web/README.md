# Kotlin web build (TeaVM + WebAssembly)

**Status: the page and build exist, the renderer does not.** `web/build.sh` produces `build/web`
(720 KB) with `index.html` plus both a WebAssembly bundle (`web.wasm` + `web.wasm-runtime.js`) and a
JavaScript bundle (`terrablock-web.js`). Loading the page boots the real Kotlin core in the browser
and prints its state (`grid 32px, 70 block defs, program compiles with 0 warnings`) — that is the
Kotlin engine running, not a mock. What is missing is drawing: the raylib layer has no canvas
implementation yet, so the page reports progress instead of showing a world.

```sh
web/build.sh          # build/web
web/build.sh serve    # build, then http://127.0.0.1:8081
```

The target can be switched with `?target=js` (default is `?target=wasm`); both bundles are in
`build/web`, so the same folder hosts either.

Below is what the port still needs, in the order it should be done.

## Why this is a port and not a build target

The desktop client draws through **Jaylib**, which is JNI bindings onto a native raylib shared
library. There is no raylib build that a JVM-to-WASM compiler can call, so the client needs its own
`com.raylib` implementation for the browser. `core` also reaches into `java.nio.file`, `java.net`,
`java.util.zip` and `java.util.ServiceLoader`, none of which TeaVM provides in a browser.

## What already works

* `:web` is a Gradle module wired to TeaVM 0.9.2, which runs on this project's Gradle 7.6 / JDK 17
  and compiles Kotlin 1.9 bytecode:
  `./gradlew :web:generateWasm :web:generateJavaScript`
  → `web/build/generated/teavm/wasm/web.wasm` and `.../js/terrablock-web.js`.
* The plan is to shadow Jaylib: `:web` outputs its own `com.raylib.Raylib` and, because a project's
  own classes come before its dependency jars on TeaVM's classpath, the client sources resolve
  against the shim without being edited.

## What is left

1. **`com.raylib` shim** (`web/src/main/kotlin/com/raylib/`), canvas 2D behind a small JS runtime.
   The client uses 55 static functions and six struct types:

   * structs: `Color` (r/g/b/a), `Vector2` (x/y), `Rectangle` (x/y/width/height), `Texture`
     (width/height id), `Font` (baseSize + texture), `Image` (width/height/format/data);
   * window/loop: `InitWindow`, `SetConfigFlags`, `SetWindowMinSize`, `SetTargetFPS`, `SetExitKey`,
     `WindowShouldClose`, `BeginDrawing`, `EndDrawing`, `ClearBackground`, `GetScreenWidth/Height`,
     `ToggleFullscreen`, `IsWindowFullscreen`, `TakeScreenshot`, `CloseWindow`, `GetFPS`,
     `HideCursor`/`ShowCursor`;
   * drawing: `DrawRectangle(Rec)`, `DrawRectangleRounded(Lines)`, `DrawRectangleLinesEx`,
     `DrawCircle(Lines)`, `DrawLine(Ex)`, `DrawTriangle`, `DrawTexturePro`, `BeginScissorMode`/
     `EndScissorMode`;
   * text: `LoadFontEx`, `GetFontDefault`, `UnloadFont`, `DrawTextEx`, `MeasureTextEx`,
     `SetTextureFilter`;
   * textures: `LoadImage`, `UnloadImage`, `SetWindowIcon`, `LoadTexture`, `UnloadTexture`;
   * input: `GetCharPressed`, `IsKeyPressed`, `IsKeyDown`, `IsMouseButtonPressed`,
     `IsMouseButtonDown`, `GetMouseX/Y`, `GetMouseWheelMove`, plus the `KEY_*`, `FLAG_*` and
     `TEXTURE_FILTER_POINT` constants.

   Text is the one place where the look must be reproduced deliberately: the game loads
   `Silkscreen-*.ttf` through `LoadFontEx` and measures with `MeasureTextEx`. The shim loads the
   same TTFs with the browser `FontFace` API and uses `fillText`/`measureText`, so typography and
   layout stay the same.

   *Note on `java.nio.file`:* the tidy alternative to editing core would be to supply the missing JDK
   classes ourselves and let TeaVM link against them. Kotlin refuses to declare anything in `java.*`
   (the JDK always wins), but `javac --patch-module java.base=<src>` does produce usable
   `Path/Paths/Files` classes — that experiment works, though it still needs the whole method subset,
   so the seam below is the safer route.

2. **Core platform seam.** Six files touch the JVM that the browser does not have:

   | File | Uses | Web replacement |
   | --- | --- | --- |
   | `GameDirs.kt` | `Path`, `Files`, `JarFile`, `ProcessHandle` | asset manifest + no writable disk |
   | `Content.kt` | `Files`, `Path` for mods/data packs | fetch JSON from the package, or disable |
   | `SaveGame.kt` | `java.util.zip` + `Files` | `localStorage`/IndexedDB blobs, or `CompressionStream` |
   | `Cfg.kt` | `Files` for `config.json` | defaults, optionally `localStorage` |
   | `ModLoader.kt` | `URLClassLoader`, `ServiceLoader` | no-op (jar mods cannot load in a browser) |
   | `NetClient.kt` | `java.net.Socket` | no-op (multiplayer stays desktop) |

   These become an interface (`Platform`) with a JVM implementation used by the desktop, server and
   native builds, and a web implementation used here. Nothing about the desktop build changes.

3. **Boot order.** A browser cannot block on texture loads inside `Game.init()`, so the page first
   fetches `assets/index.txt`, decodes every PNG into an `Image`, then calls into Kotlin. The frame
   loop is a `requestAnimationFrame` callback that runs one update/draw step and returns, instead of
   the desktop `while` loop in `Main.kt`.

4. **Package upload.** `build/web` then holds `index.html` (the shell in `../web/index.html` is
   reusable), the TeaVM `.wasm`/`.js`, and the `assets/` tree; `site.json` at the repo root already
   deploys `build/web` to Sites.

## Desktop builds are unaffected

`:core`, `:client` and `:server` do not depend on `:web`. `make release`, `make jar` and the
AppImage keep building exactly as before.
