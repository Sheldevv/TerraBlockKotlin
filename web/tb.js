/*
 * TerraBlock browser runtime: the canvas and input half of the raylib shim.
 *
 * The Kotlin side (com.raylib.Raylib) is a faithful implementation of the raylib
 * API the client uses; this file does the actual 2D drawing, key/mouse state and
 * texture/font preloading.
 */
var TB = (function () {
  "use strict";

  var WIDTH = 1280;
  var HEIGHT = 720;
  var canvas = document.getElementById("game");
  var ctx = canvas.getContext("2d", { alpha: false });
  canvas.width = WIDTH;
  canvas.height = HEIGHT;

  // ------------------------------------------------------------ stage fit --
  // The stage is sized in pixels from the *visual* viewport, not from 100vh:
  // on a phone 100vh includes the strip behind the URL bar, which pushed the
  // bottom of the game (the hotbar) off the screen.
  var stage = document.getElementById("stage");
  var lastViewH = 0;

  function fitStage() {
    if (!stage) return;
    var vv = window.visualViewport;
    var vw = vv ? vv.width : window.innerWidth;
    var vh = vv ? vv.height : window.innerHeight;
    if (!vw || !vh) return;
    // An open on-screen keyboard shrinks the visual viewport a lot. Keep the
    // game size then, so typing a command does not relayout the world.
    if (lastViewH > 0 && vh < lastViewH * 0.75) vh = lastViewH;
    lastViewH = vh;
    var k = Math.min(vw / 16, vh / 9);
    stage.style.width = Math.floor(k * 16) + "px";
    stage.style.height = Math.floor(k * 9) + "px";
  }

  fitStage();
  window.addEventListener("resize", fitStage);
  window.addEventListener("orientationchange", function () {
    setTimeout(fitStage, 220);
    setTimeout(fitStage, 600);
  });
  if (window.visualViewport) {
    window.visualViewport.addEventListener("resize", fitStage);
    window.visualViewport.addEventListener("scroll", fitStage);
  }

  var textures = [];
  var textureByPath = {};
  var scissorStack = [];
  var frames = 0;
  var fps = 0;
  var fpsMark = 0;
  var frameCount = 0;
  var startedAt = performance.now();
  var booted = false;
  var frameCallback = null;

  // ---------------------------------------------------------------- input --
  var keysDown = {};
  var keysPressed = {};
  var mouseX = 0;
  var mouseY = 0;
  var buttonsDown = [false, false, false];
  var buttonsPressed = [false, false, false];
  var buttonsReleased = [false, false, false];
  var wheelDelta = 0;
  var charQueue = [];

  // Function keys are often taken by the browser. Real F1..F12 work where the
  // browser allows it; holding F and pressing a digit (F then 5) is the fallback.
  function fKeyNumber(code) {
    return code >= 290 && code <= 301 ? code - 289 : 0;
  }

  function keyHeld(code) {
    var n = fKeyNumber(code);
    if (n) {
      if (keysDown[111 + n]) return true;
      if (n <= 10 && keysDown[70] && keysDown[48 + (n % 10)]) return true;
      return false;
    }
    return !!keysDown[domKey(code)];
  }

  function keyHit(code) {
    var n = fKeyNumber(code);
    if (n) {
      if (keysPressed[111 + n]) return true;
      if (n <= 10 && keysDown[70] && keysPressed[48 + (n % 10)]) return true;
      return false;
    }
    return !!keysPressed[domKey(code)];
  }

  // raylib key code -> DOM keyCode for the keys that differ.
  function domKey(code) {
    switch (code) {
      case 256: return 27; // ESCAPE
      case 257: return 13; // ENTER
      case 258: return 9;  // TAB
      case 259: return 8;  // BACKSPACE
      case 260: return 45; // INSERT
      case 261: return 46; // DELETE
      case 262: return 39; // RIGHT
      case 263: return 37; // LEFT
      case 264: return 40; // DOWN
      case 265: return 38; // UP
      case 266: return 33; // PAGE_UP
      case 267: return 34; // PAGE_DOWN
      case 268: return 36; // HOME
      case 269: return 35; // END
      case 280: return 20; // CAPS_LOCK
      case 281: return 145; // SCROLL_LOCK
      case 282: return 144; // NUM_LOCK
      case 283: return 44; // PRINT_SCREEN
      case 284: return 19; // PAUSE
      case 340: return 16; // LEFT_SHIFT
      case 344: return 16; // RIGHT_SHIFT
      case 341: return 17; // LEFT_CONTROL
      case 345: return 17; // RIGHT_CONTROL
      case 342: return 18; // LEFT_ALT
      case 346: return 18; // RIGHT_ALT
      case 343: return 91; // LEFT_SUPER
      case 347: return 92; // RIGHT_SUPER (91 in WebKit/Blink, 92 in Firefox)
      case 348: return 93; // KB_MENU (Context Menu)
      case 335: return 13; // KP_ENTER
      case 336: return 187; // KP_EQUAL (or 12 on some macOS layouts)

      // Punctuation: raylib uses ASCII, the DOM uses the key's own code.
      case 47: return 191; // SLASH
      case 46: return 190; // PERIOD
      case 44: return 188; // COMMA
      case 45: return 189; // MINUS
      case 61: return 187; // EQUAL
      case 59: return 186; // SEMICOLON
      case 39: return 222; // APOSTROPHE
      case 96: return 192; // GRAVE
      case 91: return 219; // LEFT_BRACKET
      case 93: return 221; // RIGHT_BRACKET
      case 92: return 220; // BACKSLASH

      default:
        if (code >= 290 && code <= 301) return 111 + (code - 289); // F1..F12
        if (code >= 320 && code <= 329) return 96 + (code - 320);  // KP_0..9
        if (code === 330) return 110; // KP_DECIMAL
        if (code === 331) return 111; // KP_DIVIDE
        if (code === 332) return 106; // KP_MULTIPLY
        if (code === 333) return 109; // KP_SUBTRACT
        if (code === 334) return 107; // KP_ADD
        return code; // Letters (65-90), Numbers (48-57), and Space (32) already match
    }
  }

  function toGameX(clientX) {
    var rect = canvas.getBoundingClientRect();
    return Math.round(((clientX - rect.left) / rect.width) * WIDTH);
  }

  function toGameY(clientY) {
    var rect = canvas.getBoundingClientRect();
    return Math.round(((clientY - rect.top) / rect.height) * HEIGHT);
  }

  canvas.addEventListener("keydown", function (event) {
    keysDown[event.keyCode] = true;
    keysPressed[event.keyCode] = true;
    noteKeyboard();
    // F1..F12 belong to the game (F5 saves a world), so stop the browser's own
    // reload, help and devtools shortcuts.
    if (event.keyCode >= 112 && event.keyCode <= 123) event.preventDefault();
  });
  canvas.addEventListener("keyup", function (event) {
    keysDown[event.keyCode] = false;
  });
  document.addEventListener("keydown", function (event) {
    if (!booted) return;
    keysDown[event.keyCode] = true;
    keysPressed[event.keyCode] = true;
    if ([32, 37, 38, 39, 40, 116].indexOf(event.keyCode) >= 0) event.preventDefault();
    if (event.keyCode >= 112 && event.keyCode <= 123) event.preventDefault();
    // The hidden mobile input reports text through its `input` event instead,
    // and typing on a phone keyboard must not hide the touch controls.
    if (event.target === keyInput) return;
    noteKeyboard();
    if (event.key && event.key.length === 1) charQueue.push(event.key);
  });
  document.addEventListener("keyup", function (event) {
    keysDown[event.keyCode] = false;
  });

  canvas.addEventListener("mousemove", function (event) {
    mouseX = toGameX(event.clientX);
    mouseY = toGameY(event.clientY);
    if (fromTouch(event)) noteTouch();
  });
  canvas.addEventListener("mousedown", function (event) {
    if (fromTouch(event)) noteTouch(); else noteKeyboard();
    if (event.button < 3) {
      buttonsDown[gameButton(event.button)] = true;
      buttonsPressed[gameButton(event.button)] = true;
    }
    mouseX = toGameX(event.clientX);
    mouseY = toGameY(event.clientY);
    event.preventDefault();
  });
  document.addEventListener("mouseup", function (event) {
    if (event.button < 3) {
      buttonsDown[gameButton(event.button)] = false;
      buttonsReleased[gameButton(event.button)] = true;
    }
  });
  canvas.addEventListener("contextmenu", function (event) { event.preventDefault(); });
  canvas.addEventListener("wheel", function (event) {
    wheelDelta += event.deltaY > 0 ? -1 : 1;
    event.preventDefault();
  }, { passive: false });

  // ----------------------------------------------------------- primitives --
  // DOM: 0 left, 1 middle, 2 right. raylib: 0 left, 1 right, 2 middle.
  function gameButton(domButton) {
    return domButton === 1 ? 2 : domButton === 2 ? 1 : 0;
  }

  function assetKey(path) {
    var key = String(path).replace(/\\/g, "/");
    key = key.replace(/^\.\//, "");
    while (key.charAt(0) === "/") key = key.substring(1);
    return key;
  }

  function rgba(r, g, b, a) {
    return "rgba(" + (r & 255) + "," + (g & 255) + "," + (b & 255) + "," + ((a & 255) / 255) + ")";
  }

  function path(x, y, w, h, radius) {
    if (radius <= 0) {
      ctx.beginPath();
      ctx.rect(x, y, w, h);
      return;
    }
    var r = Math.min(radius, Math.min(w, h) / 2);
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
  }

  function fontString(size, bold) {
    return (bold ? "bold " : "") + size + "px TBFont" + (bold ? "Bold" : "Regular");
  }

  var api = {
    fitStage: fitStage,
    width: function () { return WIDTH; },
    height: function () { return HEIGHT; },
    fps: function () { return fps; },
    now: function () { return performance.now(); },
    boot: function (message) {
      if (window.tbBoot) window.tbBoot(message);
    },

    cursor: function (visible) {
      canvas.style.cursor = visible ? "default" : "none";
    },
    fullscreen: function () { return !!document.fullscreenElement; },
    toggleFullscreen: function () {
      if (document.fullscreenElement) document.exitFullscreen();
      else if (canvas.requestFullscreen) canvas.requestFullscreen();
    },
    screenshot: function (name) {
      var link = document.createElement("a");
      link.download = (name || "terrablock.png").replace(/^.*[\\/]/, "");
      link.href = canvas.toDataURL("image/png");
      link.click();
    },
    close: function () {},

    clear: function (r, g, b, a) {
      ctx.fillStyle = rgba(r, g, b, a);
      ctx.fillRect(0, 0, WIDTH, HEIGHT);
    },
    rect: function (x, y, w, h, r, g, b, a) {
      if (w <= 0 || h <= 0) return;
      ctx.fillStyle = rgba(r, g, b, a);
      ctx.fillRect(x, y, w, h);
    },
    roundRect: function (x, y, w, h, roundness, r, g, b, a) {
      if (w <= 0 || h <= 0) return;
      ctx.fillStyle = rgba(r, g, b, a);
      path(x, y, w, h, roundness * Math.min(w, h) / 2);
      ctx.fill();
    },
    roundOutline: function (x, y, w, h, roundness, r, g, b, a) {
      if (w <= 0 || h <= 0) return;
      ctx.strokeStyle = rgba(r, g, b, a);
      ctx.lineWidth = 1;
      path(x + 0.5, y + 0.5, w - 1, h - 1, roundness * Math.min(w, h) / 2);
      ctx.stroke();
    },
    rectLines: function (x, y, w, h, thickness, r, g, b, a) {
      if (w <= 0 || h <= 0) return;
      ctx.strokeStyle = rgba(r, g, b, a);
      ctx.lineWidth = thickness;
      ctx.strokeRect(x + thickness / 2, y + thickness / 2, w - thickness, h - thickness);
    },
    circle: function (x, y, radius, r, g, b, a) {
      ctx.fillStyle = rgba(r, g, b, a);
      ctx.beginPath();
      ctx.arc(x, y, radius, 0, Math.PI * 2);
      ctx.fill();
    },
    circleRing: function (x, y, radius, r, g, b, a) {
      ctx.strokeStyle = rgba(r, g, b, a);
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.arc(x, y, radius, 0, Math.PI * 2);
      ctx.stroke();
    },
    line: function (x1, y1, x2, y2, thickness, r, g, b, a) {
      ctx.strokeStyle = rgba(r, g, b, a);
      ctx.lineWidth = thickness;
      ctx.beginPath();
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
      ctx.stroke();
    },
    triangle: function (x1, y1, x2, y2, x3, y3, r, g, b, a) {
      ctx.fillStyle = rgba(r, g, b, a);
      ctx.beginPath();
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
      ctx.lineTo(x3, y3);
      ctx.closePath();
      ctx.fill();
    },
    scissor: function (x, y, w, h) {
      scissorStack.push([x, y, w, h]);
      ctx.save();
      ctx.beginPath();
      ctx.rect(x, y, w, h);
      ctx.clip();
    },
    noScissor: function () {
      if (scissorStack.length === 0) return;
      scissorStack.pop();
      ctx.restore();
    },

    font: function () {},
    text: function (text, x, y, size, bold, r, g, b, a, spacing) {
      if (!text) return;
      ctx.font = fontString(size, bold);
      ctx.textBaseline = "top";
      ctx.fillStyle = rgba(r, g, b, a);
      if (spacing) {
        var cx = x;
        for (var i = 0; i < text.length; i++) {
          var ch = text[i];
          ctx.fillText(ch, cx, y);
          cx += ctx.measureText(ch).width + spacing;
        }
      } else {
        ctx.fillText(text, x, y);
      }
    },
    measure: function (text, size, bold) {
      if (!text) return 0;
      ctx.font = fontString(size, bold);
      return ctx.measureText(text).width;
    },

    loadTexture: function (path) {
      var key = assetKey(path);
      if (!(key in textureByPath)) {
        var img = assets.images[key];
        if (!img) {
          console.warn("missing texture asset: " + key);
          return -1;
        }
        var id = textures.length;
        textures.push({ img: img, w: img.naturalWidth, h: img.naturalHeight });
        textureByPath[key] = id;
      }
      return textureByPath[key];
    },
    texW: function (id) { return id >= 0 && textures[id] ? textures[id].w : 0; },
    texH: function (id) { return id >= 0 && textures[id] ? textures[id].h : 0; },
    texDraw: function (id, sx, sy, sw, sh, dx, dy, dw, dh, r, g, b, a) {
      var entry = textures[id];
      if (!entry) return;
      // raylib flips by giving a negative source width/height: the x/y is then
      // the *right/bottom* edge of the source rect, so move it to the far side.
      var flipX = sw < 0;
      var flipY = sh < 0;
      if (flipX) { sx += sw; sw = -sw; }
      if (flipY) { sy += sh; sh = -sh; }
      if (dw < 0) { dw = -dw; dx -= dw; }
      if (dh < 0) { dh = -dh; dy -= dh; }
      ctx.save();
      ctx.globalAlpha = (a & 255) / 255;
      if (flipX || flipY) {
        ctx.translate(dx + (flipX ? dw : 0), dy + (flipY ? dh : 0));
        ctx.scale(flipX ? -1 : 1, flipY ? -1 : 1);
        ctx.drawImage(entry.img, sx, sy, sw, sh, 0, 0, dw, dh);
      } else {
        ctx.drawImage(entry.img, sx, sy, sw, sh, dx, dy, dw, dh);
      }
      ctx.restore();
    },

    keyDown: function (key) { return keyHeld(key); },
    keyPressed: function (key) { return keyHit(key); },
    mouseDown: function (button) { return !!buttonsDown[button]; },
    mousePressed: function (button) { return !!buttonsPressed[button]; },
    mouseReleased: function (button) { return !!buttonsReleased[button]; },
    mouseX: function () { return mouseX; },
    mouseY: function () { return mouseY; },
    wheel: function () { return wheelDelta; },
    nextChar: function () { return charQueue.length ? charQueue.shift().charCodeAt(0) : 0; },

    endFrame: function () {
      keysPressed = {};
      buttonsPressed[0] = buttonsPressed[1] = buttonsPressed[2] = false;
      buttonsReleased[0] = buttonsReleased[1] = buttonsReleased[2] = false;
      wheelDelta = 0;
      charQueue.length = 0;
      // A finger that lifted this frame stays visible for exactly one frame,
      // so Kotlin can read its release position even after a fast tap.
      var live = [];
      for (var i = 0; i < pointers.length; i++) if (!pointers[i].up) live.push(pointers[i]);
      pointers = live;
      frameCount++;
      var now = performance.now();
      if (now - fpsMark >= 1000) {
        fps = Math.round((frameCount * 1000) / (now - fpsMark));
        frameCount = 0;
        fpsMark = now;
      }
    },

    start: function (callback) {
      frameCallback = callback;
      booted = true;
      fpsMark = performance.now();
      var last = performance.now();
      var timer = null;
      var frame = function () {
        last = performance.now();
        // A hidden tab must not keep the world running: the game would keep
        // stepping with throttled timers and the player could fall out.
        if (document.hidden) return;
        pollGamepad();
        try {
          callback();
        } catch (error) {
          console.error("frame error", error);
          bootFail(error && error.message ? error.message : String(error));
          frameCallback = null;
          if (timer) clearInterval(timer);
        }
      };
      var tick = function () {
        frame();
        if (frameCallback) requestAnimationFrame(tick);
      };
      requestAnimationFrame(tick);
      // Some embedded/headless browsers never fire animation frames; if none
      // arrive shortly, drive the loop from a timer instead.
      setInterval(function () {
        if (!frameCallback || timer) return;
        if (performance.now() - last < 100) return;
        timer = setInterval(frame, 1000 / 60);
      }, 250);
    },

    readText: function (url) {
      var request = new XMLHttpRequest();
      request.open("GET", url, false);
      request.send(null);
      return request.status === 200 ? request.responseText : "";
    }
  };

  // ------------------------------------------------------------- preload --
  var assets = { images: {}, fonts: [] };

  function loadImage(path) {
    return new Promise(function (resolve) {
      var img = new Image();
      img.onload = function () { assets.images[path] = img; resolve(); };
      img.onerror = function () { resolve(); };
      img.src = path;
    });
  }

  function loadFont(path, family) {
    return fetch(path)
      .then(function (response) { return response.arrayBuffer(); })
      .then(function (buffer) { return new FontFace(family, buffer).load(); })
      .then(function (face) { document.fonts.add(face); assets.fonts.push(family); })
      .catch(function () {});
  }

  api.preload = function () {
    var index = api.readText("assets/index.txt");
    if (!index) {
      bootFail("assets/index.txt is missing: build with web/build.sh");
      return Promise.reject(new Error("no asset index"));
    }
    var names = index.split("\n").map(function (line) { return line.trim(); })
      .filter(function (line) { return line.length > 0; });
    var work = [];
    names.forEach(function (name) {
      var path = "assets/" + name;
      // Sprites ship with mixed extensions (Iron.PNG, Wire.png).
      var lower = name.toLowerCase();
      if (lower.endsWith(".png")) work.push(loadImage(path));
      else if (lower.endsWith(".ttf")) {
        var family = name.indexOf("Bold") >= 0 ? "TBFontBold" : "TBFontRegular";
        work.push(loadFont(path, family));
      }
    });
    api.assetCount = names.length;
    return Promise.all(work);
  };

  // One frame, for hosts whose animation frames never fire (headless previews).
  api.step = function () {
    if (frameCallback) frameCallback();
  };

  function bootFail(message) {
    if (window.tbFail) window.tbFail(message);
  }

  // -------------------------------------------------------------- touch UI --
  // On a phone the game gets an on-screen pad: move, jump, and the three mouse
  // actions. The buttons send the same codes a keyboard and mouse would.
  // `?touch=1` forces the pad, which is handy on a laptop with a touch screen.
  // A touch screen *capable* machine is not a touch screen machine: a laptop
  // with a touch panel keeps its mouse and keyboard. The touch layer switches
  // on at the first real finger, and any key switches it off again.
  var touchCapable = /[?&]touch=1/.test(window.location.search) ||
    ("ontouchstart" in window) || (navigator.maxTouchPoints || 0) > 0;
  var touchMode = /[?&]touch=1/.test(window.location.search);
  var lastTouchAt = -1e9;
  var textFieldFocused = false;
  var keyInput = document.getElementById("tbkeys");

  // True while a menu, editor or overlay is open: a tap is then a left click.
  var uiMode = false;

  api.isTouch = function () { return touchCapable; };

  // ------------------------------------------------------------ input mode --
  // 0 keyboard, 1 touch, 2 gamepad. The game draws the controls of whichever
  // device moved last, and goes back to the keyboard on the first key press.
  var inputMode = 0;

  api.inputMode = function () { return inputMode; };

  /** A mouse event the browser made up from a tap on the screen. */
  function fromTouch(event) {
    return !!(event.sourceCapabilities && event.sourceCapabilities.firesTouchEvents);
  }

  function noteTouch() {
    lastTouchAt = performance.now();
    if (!touchMode) {
      touchMode = true;
      document.body.classList.add("touch");
    }
    inputMode = 1;
  }

  function noteKeyboard() {
    // A tap leaves a mouse click and a mousemove behind; they are not input.
    if (performance.now() - lastTouchAt < 700) return;
    if (inputMode !== 0) {
      inputMode = 0;
      // The pad gets the screen back only after it has rested: a stick that is
      // still held from before must not steal the keyboard away again.
      padNeedsRest = true;
    }
  }

  // --------------------------------------------------------------- gamepad --
  // A standard-mapping pad, translated to raylib's button numbers so the same
  // client code reads a browser pad and a desktop pad.
  var PAD_BUTTONS = [7, 6, 8, 5, 9, 11, 10, 12, 13, 15, 16, 17, 1, 3, 4, 2];
  var pad = { index: -1, axes: [0, 0, 0, 0, 0, 0], buttons: [] };
  var padNeedsRest = false;

  api.gamepadAvailable = function (index) { return index === 0 && pad.index >= 0; };
  api.gamepadDown = function (index, button) {
    return api.gamepadAvailable(index) && !!pad.buttons[button];
  };
  api.gamepadAxis = function (index, axis) {
    return api.gamepadAvailable(index) ? (pad.axes[axis] || 0) : 0;
  };

  function pollGamepad() {
    if (!navigator.getGamepads) return;
    var list = navigator.getGamepads();
    var found = -1;
    for (var i = 0; i < list.length; i++) {
      if (list[i] && list[i].connected) { found = i; break; }
    }
    pad.index = found;
    if (found < 0) {
      pad.buttons = [];
      pad.axes = [0, 0, 0, 0, 0, 0];
      return;
    }
    var source = list[found];
    var buttons = [];
    var moved = false;
    var held = false;
    for (var b = 0; b < source.buttons.length && b < PAD_BUTTONS.length; b++) {
      var pressed = !!source.buttons[b].pressed || source.buttons[b].value > 0.5;
      buttons[PAD_BUTTONS[b]] = pressed;
      if (pressed) held = true;
    }
    pad.buttons = buttons;
    var axes = [0, 0, 0, 0, 0, 0];
    for (var a = 0; a < 4; a++) axes[a] = source.axes[a] || 0;
    axes[4] = source.buttons[6] ? source.buttons[6].value : 0;
    axes[5] = source.buttons[7] ? source.buttons[7].value : 0;
    // Pads that are not "standard" often report the D-pad as a hat axis and the
    // triggers only as axes. Fill the gaps so any pad can play.
    var hatX = source.axes.length > 6 ? source.axes[6] : 0;
    var hatY = source.axes.length > 7 ? source.axes[7] : 0;
    if (!buttons[1] && hatY < -0.5) buttons[1] = true;
    if (!buttons[2] && hatX > 0.5) buttons[2] = true;
    if (!buttons[3] && hatY > 0.5) buttons[3] = true;
    if (!buttons[4] && hatX < -0.5) buttons[4] = true;
    if (!buttons[10] && axes[4] > 0.5) buttons[10] = true;
    if (!buttons[12] && axes[5] > 0.5) buttons[12] = true;

    pad.axes = axes;
    for (var k = 0; k < axes.length; k++) if (Math.abs(axes[k]) > 0.4) held = true;
    for (var m = 0; m < buttons.length; m++) if (buttons[m]) held = true;
    moved = held;
    if (padNeedsRest) {
      if (!held) padNeedsRest = false;
      return;
    }
    if (moved) inputMode = 2;
  }

  api.setUiMode = function (ui) {
    var next = !!ui;
    if (next === uiMode) return;
    uiMode = next;
    document.body.classList.toggle("ui", uiMode);
  };

  api.textFocus = function (focused) {
    textFieldFocused = !!focused;
    if (!touchMode || !keyInput) return;
    if (!focused && document.activeElement === keyInput) keyInput.blur();
  };

  function focusKeys() {
    if (!keyInput || document.activeElement === keyInput) return;
    try { keyInput.focus({ preventScroll: true }); } catch (e) { keyInput.focus(); }
  }

  if (keyInput) {
    keyInput.addEventListener("input", function () {
      var text = keyInput.value;
      keyInput.value = "";
      for (var i = 0; i < text.length; i++) charQueue.push(text[i]);
    });
  }

  // ----------------------------------------------------------- touch layer --
  // Every finger is reported to Kotlin as a pointer. Kotlin decides what it
  // means: the stick, a button, or an aim point. This file only translates
  // coordinates and keeps a virtual mouse for the screens that never learned
  // about touch.
  var pointers = [];          // { id, x, y, up } in game pixels
  var stick = { active: false, id: null, ox: 0, oy: 0, x: 0, y: 0 };

  /** The share of the screen that belongs to the stick in the world. */
  var STICK_ZONE = 0.38;
  var leftHanded = false;

  /** How far the thumb must push before the stick leaves its dead zone. */
  var STICK_RADIUS = 110;

  api.stickActive = function () { return stick.active; };
  api.stickDX = function () { return stick.x - stick.ox; };
  api.stickDY = function () { return stick.y - stick.oy; };
  api.stickOX = function () { return stick.ox; };
  api.stickOY = function () { return stick.oy; };

  api.touchCount = function () { return pointers.length; };
  api.touchId = function (i) { return pointers[i] ? pointers[i].id : -1; };
  api.touchX = function (i) { return pointers[i] ? pointers[i].x : 0; };
  api.touchY = function (i) { return pointers[i] ? pointers[i].y : 0; };
  api.touchUp = function (i) { return !!(pointers[i] && pointers[i].up); };

  function findPointer(id) {
    for (var i = 0; i < pointers.length; i++) if (pointers[i].id === id) return pointers[i];
    return null;
  }

  api.setLeftHanded = function (on) { leftHanded = !!on; };

  /**
   * The bottom strip belongs to the hotbar, so a finger there is always a tap
   * and never the stick. Without this the left three slots cannot be selected.
   */
  var HOTBAR_STRIP = 116;

  /** True when this finger belongs to the stick instead of the mouse. */
  function takesStick(point) {
    if (!touchMode || uiMode || stick.id !== null) return false;
    if (point.y > HEIGHT - HOTBAR_STRIP) return false;
    return leftHanded ? point.x > WIDTH * (1 - STICK_ZONE) : point.x < WIDTH * STICK_ZONE;
  }

  function onTouchStart(event) {
    event.preventDefault();
    noteTouch();
    var list = event.changedTouches || [];
    for (var i = 0; i < list.length; i++) {
      var p = {
        x: toGameX(list[i].clientX),
        y: toGameY(list[i].clientY),
        id: list[i].identifier
      };
      if (takesStick(p)) {
        stick.active = true;
        stick.id = p.id;
        stick.ox = stick.x = p.x;
        stick.oy = stick.y = p.y;
        continue;
      }
      pointers.push({ id: p.id, x: p.x, y: p.y, up: false });
      mouseX = p.x;
      mouseY = p.y;
      buttonsDown[0] = true;
      buttonsPressed[0] = true;
    }
    if (textFieldFocused) setTimeout(focusKeys, 60);
  }

  function onTouchMove(event) {
    event.preventDefault();
    noteTouch();
    var list = event.changedTouches || [];
    for (var i = 0; i < list.length; i++) {
      var x = toGameX(list[i].clientX);
      var y = toGameY(list[i].clientY);
      var id = list[i].identifier;
      if (id === stick.id) {
        // Keep the origin where the thumb landed; the offset is the vector.
        stick.x = x;
        stick.y = y;
        var dx = x - stick.ox;
        var dy = y - stick.oy;
        var len = Math.sqrt(dx * dx + dy * dy);
        if (len > STICK_RADIUS) {
          stick.ox = x - dx / len * STICK_RADIUS;
          stick.oy = y - dy / len * STICK_RADIUS;
        }
        continue;
      }
      var p = findPointer(id);
      if (!p) continue;
      p.x = x;
      p.y = y;
      mouseX = x;
      mouseY = y;
    }
  }

  function onTouchEnd(event) {
    event.preventDefault();
    var list = event.changedTouches || [];
    for (var i = 0; i < list.length; i++) {
      var id = list[i].identifier;
      if (id === stick.id) {
        stick.active = false;
        stick.id = null;
        continue;
      }
      var p = findPointer(id);
      if (!p) continue;
      p.x = toGameX(list[i].clientX);
      p.y = toGameY(list[i].clientY);
      p.up = true;
      mouseX = p.x;
      mouseY = p.y;
      buttonsDown[0] = false;
      buttonsReleased[0] = true;
    }
  }

  // Always listening: the first finger is what switches the touch layer on.
  if (touchMode) document.body.classList.add("touch");
  canvas.addEventListener("touchstart", onTouchStart, { passive: false });
  canvas.addEventListener("touchmove", onTouchMove, { passive: false });
  canvas.addEventListener("touchend", onTouchEnd, { passive: false });
  canvas.addEventListener("touchcancel", onTouchEnd, { passive: false });

  // The in-memory file system in Java mirrors every write here, so saves and
  // config.json outlive a reload. IndexedDB holds the bytes; localStorage is the
  // fallback when IndexedDB is blocked.
  var fsCache = {};
  var fsDb = null;
  var fsDirty = false;
  var fsTimer = null;
  var fsLocalKey = "terrablock:fs";

  function fsSchedule() {
    fsDirty = true;
    if (fsTimer) return;
    fsTimer = setTimeout(fsFlush, 50);
  }

  function fsFlush() {
    if (fsTimer) { clearTimeout(fsTimer); fsTimer = null; }
    if (!fsDirty) return;
    fsDirty = false;
    if (!fsDb) {
      try { window.localStorage.setItem(fsLocalKey, JSON.stringify(fsCache)); } catch (e) {}
      return;
    }
    try {
      var store = fsDb.transaction("files", "readwrite").objectStore("files");
      Object.keys(fsCache).forEach(function (k) { store.put(fsCache[k], k); });
    } catch (e) {
      console.warn("could not persist files", e);
    }
  }

  function fsReadLocal() {
    try {
      var raw = window.localStorage.getItem(fsLocalKey);
      if (raw) fsCache = JSON.parse(raw) || {};
    } catch (e) {
      fsCache = {};
    }
  }

  api.fsLoad = function () {
    return new Promise(function (resolve) {
      if (!window.indexedDB) { fsReadLocal(); resolve(fsCache); return; }
      var request;
      try { request = window.indexedDB.open("terrablock", 1); } catch (e) { fsReadLocal(); resolve(fsCache); return; }
      request.onupgradeneeded = function () {
        var db = request.result;
        if (!db.objectStoreNames.contains("files")) db.createObjectStore("files");
      };
      request.onerror = function () { fsReadLocal(); resolve(fsCache); };
      request.onsuccess = function () {
        fsDb = request.result;
        fsDb.onversionchange = function () { fsDb.close(); fsDb = null; };
        var keysRequest, valuesRequest;
        var finish = function () {
          var keys = keysRequest.result || [];
          var values = valuesRequest.result || [];
          for (var i = 0; i < keys.length; i++) fsCache[keys[i]] = values[i];
          resolve(fsCache);
        };
        try {
          var store = fsDb.transaction("files", "readonly").objectStore("files");
          keysRequest = store.getAllKeys();
          valuesRequest = store.getAll();
        } catch (e) { resolve(fsCache); return; }
        var pending = 2;
        var done = function () { if (--pending === 0) finish(); };
        keysRequest.onsuccess = done;
        valuesRequest.onsuccess = done;
        keysRequest.onerror = function () { pending--; resolve(fsCache); };
        valuesRequest.onerror = function () { pending--; resolve(fsCache); };
      };
    });
  };

  api.fsKeys = function () { return Object.keys(fsCache).join("\n"); };
  api.fsGet = function (path) {
    var entry = fsCache[path];
    return entry && typeof entry.d === "string" ? entry.d : null;
  };
  api.fsTime = function (path) {
    var entry = fsCache[path];
    return entry && typeof entry.t === "number" ? entry.t : 0;
  };
  api.fsPut = function (path, data, time) {
    fsCache[path] = { d: data, t: time };
    fsSchedule();
  };
  api.fsDelete = function (path) {
    var removed = false;
    var prefix = path + "/";
    Object.keys(fsCache).forEach(function (key) {
      if (key === path || key.indexOf(prefix) === 0) { delete fsCache[key]; removed = true; }
    });
    if (!removed) return;
    if (fsDb) {
      try {
        var store = fsDb.transaction("files", "readwrite").objectStore("files");
        store.delete(path);
      } catch (e) {}
    }
    fsSchedule();
  };
  api.fsFlush = fsFlush;

  window.addEventListener("pagehide", fsFlush);
  document.addEventListener("visibilitychange", function () {
    if (document.visibilityState === "hidden") fsFlush();
  });

  return api;
})();
