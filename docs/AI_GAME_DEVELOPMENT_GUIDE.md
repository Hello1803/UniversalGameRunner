# Universal Game Runner — AI Game Development Guide

**Target:** Universal Game Runner **v0.10.0** (Android)
**Game SDK:** JavaScript API v1  
**Purpose:** Give this document to a coding AI before asking it to generate a game for the runner. It describes the existing implementation, not a proposed future platform.  
**Platform scope:** Offline single-player, private LAN, online relay and WebRTC rooms, and user-approved HTTPS/WSS access for imported games/apps. Online relay rooms require a trusted, reachable TLS relay. WebRTC peer-to-peer rooms use manual offer/answer signaling with optional STUN/TURN. No permanent UGR server is needed for direct paths. No accounts, public matchmaking, cloud saves or native controller integration.

> **For an AI generating a game:** Treat the compatibility rules and API contracts below as requirements. Produce a complete, playable, mobile-friendly, self-contained HTML or ZIP package. Do not invent native methods, assume internet access, or claim device testing that was not performed. A game does not require the SDK unless it needs the runner's native saves, haptics, device capabilities, file export, content packs or native multiplayer messaging.

## Quick start for a coding AI

1. Build a touch-first, offline game. Use Canvas 2D for 2D games and WebGL 2 as the starting point for 3D. Keep WebGPU optional.
2. Package the playable files with a root `index.html` and `game.json` (§3). Bundle dependencies, models, workers and licenses locally.
3. For native features, copy **Appendix A** into `gamerunner-sdk.js` and load it first (§5). Both old and updated helpers report version 1. Check the actual methods and capabilities.
4. For LAN or online rooms, read §6 before designing game state. Everyone needs the identical base ZIP and identical enabled pack ZIPs.
5. Use §7 for testing, §7.1 for files and packs, and §8 for a ready-to-copy prompt.

## 1. What the runner is

Universal Game Runner (UGR) is an Android application that imports and runs standalone HTML/HTM files and packaged web games. The runtime uses Android WebView and serves each imported game from its own virtual HTTPS origin. It is **not** a Unity player, a general-purpose browser, an APK emulator, a Node.js server, or a cloud gaming service.

The user can import, launch, update, share and delete games, assign cover art, favorite games, and inspect compatibility/runtime diagnostics. A package update retains the installed game's ID, which normally preserves its per-origin browser storage and native SDK saves. A new import has a separate ID and isolated storage.

A normal HTML5 game does not have to know it is running in UGR. Use standard web technologies by default. Native API use is optional and must be feature-detected.

### Verified baseline

The project includes original 2D and 3D demonstration games, WebGL benchmarks, a ZIP resource smoke test, a LAN Tic Tac Toe sample, an SDK lab, and compatibility test fixtures. The maintainer has tested v0.7.0 on Android, secure LAN multiplayer on two phones, external 2048 (DOM-based) and Floating-Thumb Dungeon (Canvas/ES modules), offline gameplay, touch controls and a 10–15 minute Canvas gameplay session.

These observations establish a useful baseline, **not** guaranteed compatibility with every engine, device, WebView release or game.

## 2. Choose a suitable technology

| Technology or feature | Status / recommendation |
| --- | --- |
| HTML, CSS, vanilla JavaScript and DOM | Supported; ideal for puzzles, cards, board and menu-driven games |
| HTML5 Canvas 2D | Supported; ideal for platformers, top-down games, sprites, action games |
| WebGL / Three.js | Supported on compatible devices; bundle local libraries and assets |
| ES modules | Supported; use actual relative module paths or a correctly configured local import map |
| Local JSON, SVG, sprites, textures, models, fonts and audio | Supported when the files are included in the package; actual codec support varies |
| Local fetch of bundled assets | Use same-origin GET requests to a relative or ZIP-root-relative path |
| WebAssembly (WASM) | Available in compatible WebViews; local WASM smoke test included; do not assume threads/SIMD or every engine export works |
| Dedicated Web Workers | Available for bundled worker scripts on compatible WebViews; do not confuse with service workers |
| Service workers / PWA caching | Do not depend on them; service worker networking is blocked |
| localStorage / IndexedDB | Per-origin browser storage; generally suitable for local progress, subject to WebView support and storage behavior |
| Native SDK storage and haptics | Optional SDK v1; explicit bounds and methods in §5 |
| LAN, online relay and WebRTC multiplayer | Available only to a ZIP declaring `multiplayer: true` and implementing the native message API; relay mode requires a reachable relay and WebRTC may need TURN |
| HTTPS APIs, CDN assets, WSS | Optional, only after explicit per-game user approval; normal browser CORS/TLS rules apply |
| Public matchmaking, cloud saves, generic native networking | No built-in service or native API |
| WebGPU | Optional. Tested on one Android device. Probe the adapter and device, then keep a working fallback (§4.4). |
| Shared memory and threaded WASM | Cross-origin isolation was off on the tested phone. Provide a single-threaded path. |
| User-selected files | Standard HTML file input, single or multiple. Use the updated SDK for saving and sharing Blobs. |
| Mods and DLC | Data-only ZIPs for games with a stable `gameId`. The game reads enabled content through the SDK (§7.1). |
| Unrestricted filesystem access, camera/microphone, geolocation, WebRTC | Outside the supported contract for imported games. |
| Desktop-only keyboard/mouse, pointer lock, external controllers | Do not require; design complete touchscreen controls |
| Unity/Godot/other engine exports | Conditional: only self-contained compatible web export, no backend, unsupported threads or precompressed-server assumptions |

Prefer Canvas or a small DOM game when 3D is not essential. Do not choose a heavy engine solely to make the code sound advanced.

## 3. Package format — mandatory compatibility requirements

### 3.1 Standalone HTML

A single `.html` or `.htm` file can contain HTML, inline CSS, inline scripts and embedded/data-URI assets. Keep it self-contained. The importer copies only the selected file, not neighboring files on the phone. A relative link to a separate `game.js`, stylesheet, model or image will be missing unless the game is packaged as ZIP.

Use this format for small offline games. A standalone HTML import cannot opt into native multiplayer because the multiplayer manifest is part of ZIP packaging. If using the optional native SDK in a single-file game, the exact helper must be included inline; ZIP is cleaner.

### 3.2 ZIP — recommended for most games

Create a normal, unencrypted ZIP containing the **built, playable web files**, not an npm project that must be installed or built on Android.

```text
my-game.zip
├── game.json
├── index.html
├── style.css
├── game.js
├── gamerunner-sdk.js      # Optional; required when using the SDK helper
└── assets/
    ├── sprites.png
    ├── music.ogg
    ├── character.glb
    └── level.json
```

A single wrapper directory is accepted. Put the files directly at the ZIP root where possible, with an explicit manifest to avoid ambiguity. Paths inside the archive are case-sensitive on Android. Use forward slashes, safe filenames, and exact capitalization. Do not include absolute paths, traversal segments such as `..` in archive entry names, symlinks, duplicate ZIP paths, or an APK inside the package. Relative links such as `../assets/image.png` between valid files inside the package are allowed when they resolve within the game.

The importer introduced in v0.8 tries the explicit manifest entry, then a root `index.html` or `index.htm`, then an unambiguous root HTML page or nested index/page. If several candidate pages are ambiguous, the import is rejected rather than guessing. A nested entry is supported; relative resource paths must still resolve correctly. Sibling asset directories are preserved. Use a root `game.json` with explicit entry to make behavior deterministic.

### 3.3 Exact manifest schema

`game.json` is optional for an ordinary single-player ZIP, but strongly recommended for generated games.

```json
{
  "name": "My Original Game",
  "version": "1.0.0",
  "entry": "index.html",
  "orientation": "auto",
  "multiplayer": false,
  "thumbnail": "assets/cover.png"
}
```

| Field | Contract |
| --- | --- |
| `gameId` | Optional stable ID for data pack support, see section 7.1 |
| `name` | Display name; importer trims and limits to 100 characters; fallback is the file name |
| `version` | Game version string, maximum stored length 40 characters; not the runner version |
| `entry` | Relative HTML/HTM file path inside the ZIP; use `index.html` normally |
| `orientation` | Exactly `auto`, `portrait`, or `landscape`; default `auto` |
| `multiplayer` | Boolean; default false; enable only when the game implements native multiplayer behavior |
| `thumbnail` | Optional bundled PNG, JPEG or WebP path, no more than 8 MiB; omit if the file does not exist |

Do not add fictional fields such as `permissions`, `internet`, `memoryLimit`, `networkMode`, `playerLimit` or `sdkVersion` and expect the runtime to act on them. Additional game settings belong in the game's own JSON or JavaScript; enforce that game's player limit in game logic.

### 3.4 Hard package limits

| Limit | Maximum |
| --- | ---: |
| Single HTML import | 20 MiB |
| Compressed ZIP | 100 MiB |
| Total extracted ZIP content | 250 MiB |
| Individual ZIP entry | 100 MiB |
| ZIP entries (including directory entries) | 4,096 |
| Manifest | 64 KiB |
| Thumbnail | 8 MiB |

These are importer ceilings rather than recommended game sizes. Prefer significantly smaller packages suitable for phones. Do not bundle development caches, `node_modules`, screenshots, redundant source maps, build artifacts that aren't used, or unnecessarily large textures/audio.

### 3.5 Offline assets, optional internet and modules

Use local files:

```html
<link rel="stylesheet" href="./style.css">
<script type="module" src="./game.js"></script>
<img src="./assets/cover.png" alt="Game cover">
```

```js
import { loadLevel } from "./scripts/level.js";
const data = await fetch("./assets/level.json").then(response => {
  if (!response.ok) throw new Error("Level asset is missing");
  return response.json();
});
```

Use top-level `await` only in modules or an async function. If using Three.js or another library, bundle a legitimate local copy of the needed distribution; also fix all addon and transitive import paths. For offline games, do not reference CDNs, Google Fonts or remote media. Do not use bare package imports that require a build tool in either mode. A prefix such as `https://game-....invalid` is assigned per installed game; never hardcode it.

Offline games must bundle all needed assets. Starting in v0.9, users may enable internet for a particular imported game/app in the library or gameplay menu. New imports default to off; the grant is scoped to exact package bytes and not set by manifest. The game can check `(await sdk.capabilities()).internetAccess === true` if it includes the SDK. Grant changes reload gameplay and close rooms. An internet-enabled app can use ordinary HTTPS subresource requests, fetch/XHR, and WSS with standard browser CORS and TLS checks. The generated local HTTPS origin varies per install; a remote API must allow the origin appropriately. Never hardcode API secrets or request broad CORS just for convenience. Handle denied permission, no network, API errors, and outdated WebViews gracefully. Cleartext HTTP/WS, external top-level navigation, external frames, service workers, and native CORS-bypass proxies are not supported. See [ONLINE.md](ONLINE.md).

Examples of approaches unsupported **offline** (the first two can work online with permission and compatible endpoints; Node.js APIs remain unsupported):

```js
// DON'T: these require network access or a non-browser environment
import * as THREE from "https://cdn.example.com/three.module.js";
fetch("https://api.example.com/scores", { method: "POST" });
const fs = require("fs");
```

For a ZIP, absolute package-root paths such as `/assets/sprites.png` can work, but relative paths are preferable for portability. A local directory URL ending in `/` can resolve to its `index.html` or `index.htm`. When using a nested entry, account for the entry's directory. Do not set a remote HTML `<base>` element. Regular local assets are served by the runner using MIME types including JavaScript, JSON, WebAssembly, images, audio, video and fonts. Use ordinary uncompressed playable asset files rather than `.br`, `.gz` or engine-specific compressed web exports that assume special server headers; a decompression-fallback export must be tested separately.

An AI that cannot download/create a required asset must not silently fabricate a CDN path or empty placeholder. Choose procedural geometry, original SVG/Canvas art, synthesized Web Audio effects triggered by the player, or another self-contained design; clearly list any missing assets. Use original assets or assets with permission/licenses, and include license notices for bundled third-party code and art.

## 4. Game UX and performance

### 4.1 Mobile-first

- Include a responsive viewport meta tag: `<meta name="viewport" content="width=device-width, initial-scale=1">`.
- Make every essential action usable with touch: start, move, aim, select, pause, reset and confirm. Keyboard shortcuts can be optional extras, not requirements.
- Choose portrait for board/puzzle games and landscape for twin-stick/first-person games when appropriate; use `orientation` in the manifest.
- Size the canvas to its actual DOM container, not a fixed desktop resolution. Recalculate on resize and orientation changes. The native game toolbar can reduce the available game area.
- Use Pointer Events, `touch-action: none` on the gameplay surface or relevant controls, and track independent pointer IDs for joystick + aim/action. Handle `pointercancel`/`pointerup` and clear held input on pause, blur and visibility changes.
- Avoid long-press-only controls, tiny targets, interactions requiring a mouse hover, stuck input after interruptions and page scrolling during active touch gameplay.
- Start audio after an explicit user gesture. Do not assume autoplay or request camera, microphone or system permissions.
- Provide an in-game settings/pause/restart UI when needed; the runner supplies native navigation, reload, exit and the native room screen. Do not try to recreate or replace native room dialogs in JavaScript.

### 4.2 Performance guidelines (not platform guarantees)

- Run rendering using `requestAnimationFrame`. Use a delta-time or fixed simulation step; clamp large time jumps after resuming to prevent physics explosions.
- Prefer a 30–60 FPS target on ordinary phones. Cap render DPR or pixel scale (start around 1–1.5 for demanding 3D); resize the render target as needed. A user can lower quality if performance is poor.
- In 3D, minimize draw calls using shared materials, batching, instancing or merged static geometry. Avoid thousands of distinct mesh objects rendered separately. Cull offscreen objects, limit shadows, use simple lighting and smaller textures, and avoid unnecessary full-screen postprocessing.
- In 2D, cache reusable sprites, pool frequently created entities and avoid per-frame DOM rebuilding, excessive allocations or expensive pixel readbacks.
- Pause or reduce work when the page is not visible. Save important progress at meaningful milestones; do not write to storage or send multiplayer messages for every render frame.
- Test memory, thermal behavior and gameplay on real phones; no particular FPS is guaranteed. The user's earlier tests obtained stable 60 FPS for 1,000 instanced cubes and approximately 50 FPS at 50,000 moving instanced cubes on one device (DPR 1, simple benchmark), but real scenes with physics, lighting and assets cost more. These are measurements of one benchmark, not a target object count for every game.

### 4.3 Lifecycle and saves

Games can be minimized, paused, reloaded or exited by Android. The runtime does not guarantee a JavaScript callback on process death. Save at checkpoints and periodically after meaningful changes, and resume from validated save data rather than assuming globals survive. On a visibility change, pause simulation and audio; clamp elapsed time when returning. In multiplayer, rely on room state transitions and a host snapshot instead of continuing a match while disconnected.

### 4.4 Choosing WebGL, WebGPU and WASM

**Practical default for this project.** Start with WebGL 2 for 3D graphics. Offer WebGPU as an optional renderer when it has a measured benefit. For local inference, retain a working WASM path. A single fast compute shader does not predict whole-game or AI performance.

The runner exposes no SDK switch for enabling WebGPU. Check the runtime directly. This example is for code that owns the GPU device. If an engine creates its own device, check its actual backend after initialization instead of allocating a second device.

```js
async function tryGpu(onLost) {
  if (!globalThis.isSecureContext || !navigator.gpu) return null;
  try {
    const adapter = await navigator.gpu.requestAdapter();
    if (!adapter) return null;
    const fp16 = adapter.features.has("shader-f16");
    const device = await adapter.requestDevice({
      requiredFeatures: fp16 ? ["shader-f16"] : []
    });
    device.lost.then(info => {
      if (info.reason !== "destroyed") onLost(info);
    });
    return { device, fp16 };
  } catch (error) {
    console.warn("GPU initialization failed", error);
    return null;
  }
}
```

- On a null result, device loss, failed shader or invalid frame, switch to a tested fallback. Preserve game state and replace the canvas if its previous context prevents switching. Release unused GPU resources.
- Use an FP32 shader path when FP16 is unavailable. For mesh colors stored as three normalized bytes, use an aligned vertex layout such as four bytes or three float32 values. The original House of Suspects RGB stride of three bytes failed WebGPU validation.
- A working WebGL game does not automatically use WebGPU. Bundle the matching renderer, modules and shaders. Confirm that the engine did not silently switch back to WebGL.
- For ONNX applications, bundle a WebGPU-capable runtime and its matching local modules and WASM binaries. Keep a tested CPU session path. Validate output dimensions, finite values and the displayed result before preferring a faster backend. Package models with the base app. The pack extension list excludes `.onnx` and `.wasm`.

#### Measurements from one phone

Runner 0.8.0, Chromium 159.0.8154.58, Adreno 610. The device reported a secure context, WebGL 2, a non-fallback WebGPU adapter, WASM SIMD and no cross-origin isolation. It did not expose `shader-f16`. The 512 MiB storage binding limit describes one binding, not available GPU memory.

| Test | Baseline | WebGPU | Interpretation |
| --- | ---: | ---: | --- |
| 128 × 128 FP32 matrix multiply | JS 14.60 ms | 9.00 ms | All 16,384 output values matched. GPU timing included transfers. |
| Relight INT8 depth, 224 × 224 | WASM 2,784.7 ms | 4,794.5 ms | Mean absolute difference of normalized maps was 0.33130. |
| Relight INT8 depth, 392 × 392 | WASM 10,356.6 ms | 15,248.2 ms | Mean absolute difference was 0.44937. |
| House of Suspects | WebGL 2 | WebGPU | Both reached 60 FPS at low settings. The user reported WebGPU slower under heavier settings. No detailed high-quality timings were supplied. |

Relight timings are medians of three warm runs. CPU used ONNX Runtime 1.17.3 and WebGPU used 1.23.2. The runtime versions, execution paths and independently normalized outputs prevent attributing the difference to hardware alone. The map differences are not accuracy percentages. Keep CPU as the reference until a matched-version test validates the output.

#### Performance test protocol

Use identical assets, input, resolution, effects, camera path and engine version. Warm up each backend, alternate their order and report frame time, FPS and p95 frame time (95% of frames took this long or less). Check the rendered images. At a 60 FPS ceiling, increase the workload equally or measure completed batches with a GPU completion wait. Label stress tests separately. Batch timing includes submission and synchronization. It does not measure pure shader time. For a resolution sweep, change only the render size. Record any missing readings instead of inferring a universal CPU or GPU bottleneck.

## 5. Native JavaScript SDK v1

Use the exact `sdk/gamerunner-sdk.js` file from the project, or reconstruct it verbatim from Appendix A in this guide. Copy that file into your game package (e.g. next to `index.html`). It is not implicitly fetched from the runner or internet.

```html
<script src="./gamerunner-sdk.js"></script>
<script type="module" src="./game.js"></script>
```

UGR exposes a low-level native bridge for imported games on compatible WebViews. The helper publishes **`window.GameRunnerSDK`**, not `GameRunner`, `GameRunnerDevice`, or `GameRunnerSDK.storage`. Do not invent APIs. Outside UGR, the helper still exists, but `available` is false and native calls reject; `lan.available` may also be false. Use feature detection so single-player games can still be tested in an ordinary browser.

### 5.1 Properties and methods

| Contract | Result |
| --- | --- |
| `sdk.version` | Number, currently 1 (SDK API version) |
| `sdk.available` | Boolean; whether native SDK request bridge is available |
| `sdk.capabilities()` | Promise of capability object |
| `sdk.save(key, value)` | Promise of true after successful native atomic write |
| `sdk.load(key)` | Promise of `{found: boolean, value: JSONValueOrNull}` |
| `sdk.remove(key)` | Promise of boolean; true if a save existed and was removed |
| `sdk.keys()` | Promise of sorted array of stored save keys |
| `sdk.haptic(style)` | Promise of boolean; true if Android accepted feedback, false if unavailable, throttled or not foregrounded |
| `sdk.files.save(name, blob)` | Resolves to true after Android writes the selected document. Catch cancellation and errors. |
| `sdk.files.share(name, blob)` | Resolves when the Android chooser opens. Delivery is unconfirmed. |
| `sdk.packs.list()` | Returns a Promise for enabled, compatible packs sorted by ID. |
| `sdk.packs.read(id, path)` | Returns a Promise for a Blob of the specified pack asset. |
| `sdk.packs.json(id, path)` | Returns a Promise for parsed JSON. Validate the game-specific schema. |
| `sdk.lan.available` | Boolean; whether the native LAN bridge is exposed |
| `sdk.lan.getState()` | Synchronous copy of latest room state |
| `sdk.lan.subscribe(callback)` | Synchronous unsubscribe function; callback immediately receives current room state and then future events |
| `sdk.lan.send(data)` | Synchronous boolean; whether a connected bridge was handed a valid message, **not** a delivery acknowledgement |

Native methods are asynchronous except the properties and the LAN methods noted above. Handle rejected promises. Ordinary SDK requests time out after 6 seconds, may be rejected above 40 requests per second, and the helper limits pending requests to 16 and request size to 32,768 UTF-8 bytes. File transfer exceptions are described in §7.1. Treat these as ceilings, not a throughput target.

The actual capability fields in v0.10.0 are:

```json
{
  "apiVersion": 1,
  "runnerVersion": "0.10.0",
  "platform": "android",
  "androidApi": 33,
  "screenWidthDp": 360,
  "screenHeightDp": 780,
  "lan": false,
  "onlineMultiplayer": false,
  "peerToPeer": false,
  "internetAccess": false,
  "fileExport": true,
  "contentPacks": true,
  "nativeSaves": true,
  "haptics": true,
  "saveLimits": {
    "totalBytes": 65536,
    "valueBytes": 16384,
    "keys": 32
  }
}
```

The example API level, dimensions and capability flags above are illustrative. `lan` and `onlineMultiplayer` indicate the availability of native messaging for the current game, not relay reachability. `peerToPeer` means the runner offers WebRTC rooms, not actual direct connectivity. `internetAccess` is the game’s web permission; it is independent of native rooms. Older versions may omit the new fields. Actual values are device/game dependent. The dimensions are Android dp, not actual render pixels; use the DOM element's measured size for rendering. `haptics: true` means the API exists, not that the hardware or the user's feedback setting will produce vibration. No FPS, memory, battery, CPU/GPU model or camera information is exposed by this SDK.

### 5.2 Persistent progress

Use localStorage for small data when portability is important. UGR gives each imported game its own browser origin. IndexedDB can be useful for larger browser-managed data but its quotas/support vary; do not assume it is backed up by the runner.

Native saves are optional and app-private, independent of the WebView's localStorage and IndexedDB. They survive reopening and same-ID package updates. A separate import gets independent saves. A game deletion removes its native SDK saves; deleting/uninstalling the app can lose app data. Exporting a game ZIP does **not** include its saves. The runner's localStorage backup/restore does not back up native SDK storage or every other browser storage type. There is no cloud save or native-SDK-save export.

Native keys must match `[A-Za-z0-9_.-]{1,64}`. JSON-compatible values only: string, number, boolean, object, array or null. Do not store functions, circular values, binary buffers or class instances without converting them to JSON. Limits: 32 keys, 16 KiB per value including JSON envelope, 64 KiB total serialized storage. Save at checkpoints, not per frame.

Example: use bounded native saves inside UGR, with browser fallback **only when native SDK is unavailable**. Avoid silently switching to a second save store on a temporary native error:

```js
const sdk = window.GameRunnerSDK;
const KEY = "progress.v1";
const fresh = () => ({ schema: 1, level: 1, score: 0 });

function validate(value) {
  return value &&
    value.schema === 1 &&
    Number.isInteger(value.level) && value.level >= 1 &&
    Number.isFinite(value.score) && value.score >= 0
      ? { schema: 1, level: value.level, score: value.score }
      : fresh();
}

async function restoreProgress() {
  if (sdk?.available) {
    const stored = await sdk.load(KEY);
    return stored.found ? validate(stored.value) : fresh();
  }
  const raw = localStorage.getItem(KEY);
  return raw ? validate(JSON.parse(raw)) : fresh();
}

async function saveProgress(progress) {
  const safe = validate(progress);
  if (sdk?.available) {
    await sdk.save(KEY, safe);
  } else {
    localStorage.setItem(KEY, JSON.stringify(safe));
  }
}

// During initialization/checkpoint: handle failures in game UI.
(async () => {
  try {
    const progress = await restoreProgress();
    console.log("Loaded progress", progress);
    // Save when progress actually changes, not every frame.
  } catch (error) {
    console.warn("Save unavailable", error);
  }
})();
```

### 5.3 Haptic feedback

```js
if (window.GameRunnerSDK?.available) {
  window.GameRunnerSDK.haptic("tap").catch(() => {});
}
```

Valid styles: `"tap"`, `"success"`, `"error"`. The argument defaults to `"tap"`. Haptic feedback is rate-limited to one request per 250 ms and requires a foreground game; Android user settings can disable it. A false return is normal. It is not a custom vibration-pattern API and must not be required for gameplay.

## 6. Native LAN and online multiplayer — crucial implementation rules

### 6.1 What the runner provides

- The existing encrypted local-network relay and native discovery, QR invitation, host/join and leave UI.
- Online rooms using the same native API over a trusted, publicly reachable TLS relay. Friends can use different networks. No separate web-internet grant is required.
- LAN pins the host certificate; online pins the relay certificate. Both use a private high-entropy invitation credential. Online traffic is encrypted to the relay, not end-to-end between players; the relay operator can read or alter game messages.
- Up to **one host and seven guests** (eight total relay seats). The game decides its actual player count. A two-player board game should not pretend all relay clients are active players.
- Host identity string `"host"`; guests receive opaque UUID-like identifiers. These are session identifiers, not user accounts.
- A short reconnect window and reserved guest seat, retaining a guest ID when resumed successfully.
- A per-game package fingerprint check: both phones must import the **exact same ZIP bytes**. Same filenames and source content are not sufficient if the ZIP was repacked differently. Distribute one built ZIP to everyone, and update every phone with that same archive after changing a game.

The runner supplies transport, not gameplay. It has **no** automatic multiplayer logic, turn validation, player names, team assignment, game lobbies inside JavaScript, synchronized clocks, host election, public matchmaking, cloud state, RPC methods, unicast routing API or custom network endpoint API.

### 6.2 Required packaging and joining

Set `"multiplayer": true` in the ZIP's root `game.json` and include/use the SDK helper.

**Before joining**, enable the same compatible packs on each phone. The runner includes each enabled ZIP fingerprint in ID order. Sharing the base game excludes packs. Leave the room before changing packs.

For LAN, devices import the exact same ZIP and connect to the same Wi-Fi or hotspot with reachable private IPv4 addresses. Open the game → Rooms → Host LAN; guest → Rooms → Join room → Scan QR or paste the invitation. Nearby discovery still requires the private invitation.

For online TLS relay rooms, both devices need v0.9.0 or compatible newer versions. The host sets up a trusted reachable relay as described in [ONLINE.md](ONLINE.md), then chooses Rooms → Host online and enters the private UGR9R setup code. The guest joins using the ordinary UGR9 invitation, via paste or QR. Do not share the owner setup code with guests or game scripts. The host losing connection ends an online room. Guest reconnection works while the same room exists.

**WebRTC:** Host chooses Rooms → Host peer-to-peer and shares a UGR10O offer.
Guest pastes it in Join room, shares a UGR10A answer, and the host pastes it
into the pending invitation. The native transport uses the same SDK; do not
implement signaling yourself for native rooms. Each invite is for one guest.
Direct connectivity is not guaranteed; TURN may be needed. The host phone
must stay online. See [WEBRTC.md](WEBRTC.md). Guest IDs are opaque, not
necessarily UUID-shaped. No automatic reconnect after terminal failure.
Peer-to-peer requires v0.10.0; v0.9.0 already supports native TLS relay.

**Games must not try to create or scan native QR invitations, enter IPs, or implement another native host/join layer.** The credentials stay outside game JS. In-game text such as "Open the runner's Rooms menu to host or join" is enough. Native rooms support both LAN and online without changing the SDK helper. Direct WSS connections to a game's own server are a separate, optional web feature.

### 6.3 Exact room events

`sdk.lan.getState()` and the initial state event expose:

```js
{
  type: "state",
  state: "connected",   // "connected", "reconnecting", or "disconnected"
  self: "host",         // "host" or opaque guest ID; empty when idle
  host: true,           // Boolean: this device is host
  players: 2,           // Relay seat count, including host
  transport: "webrtc"  // Optional: "lan", "online", or "webrtc" (v0.10+)
}
```

Do not require the optional transport property for older versions. Initial/default inactive state is disconnected, self empty, host false, players 0. A connected host alone can have players 1. Players is a seat count, not an identity roster and not evidence that all seats are currently responsive; a disconnected guest can temporarily retain a reserved seat.

Relayed game message event:

```js
{
  type: "message",
  sender: "host",       // Transport-assigned host or guest identifier
  data: { kind: "snapshot", revision: 12, state: { score: 8 } }
}
```

Native error event:

```js
{ type: "error", message: "Human-readable native error" }
```

Do not assume event types not listed above. No distinct native `playerJoined`, `onConnect`, `onDisconnect`, `roomId` or `ping` callback exists.

### 6.4 Sending and receiving

```js
const sdk = window.GameRunnerSDK;
if (!sdk?.lan.available) {
  // Display native multiplayer unavailable, offer offline play if the game supports that.
} else {
  const unsubscribe = sdk.lan.subscribe(event => {
    if (event.type === "state") {
      showConnectionStatus(event.state, event.players);
    } else if (event.type === "message") {
      handleMessage(event.sender, event.data);
    } else if (event.type === "error") {
      console.warn(event.message);
    }
  });

  function requestMove(x, y) {
    if (sdk.lan.getState().state !== "connected") return false;
    return sdk.lan.send({ kind: "move", x, y });
  }

  // Call unsubscribe() when replacing/destroying the game-side listener.
}
```

`showConnectionStatus` and `handleMessage` are game-specific functions you must implement. The code above illustrates the API, not a complete game.

- Send only JSON objects or arrays, maximum **16 KiB UTF-8 serialized payload**. The native bridge limits sends to roughly 120 messages/sec per client; the transport also limits rates/queues. Aim far below this.
- A message is broadcast through the relay to players **including its sender**. Do not apply a local movement twice: once on button press and once on the echo. Separate input intent from confirmed state or de-duplicate by action ID.
- `send()` true means the JS bridge was handed a message; not delivery, game acceptance or confirmation. False when inactive/reconnecting, invalid or too large. No automatic replay after reconnect.
- For turn-based games, send only on an action, join/resync, or needed state change. For real-time games, send compact inputs/snapshots at controlled rates (for example, 10–20 Hz initially) rather than broadcasting every rendered frame. Interpolate remote players and adjust with real device/network testing.
- Prefer the SDK helper used here. It consumes `GameRunnerLan.onmessage`; **do not** attach another raw handler in the same page. The legacy raw bridge contract is described in §6.7.

### 6.5 Host-authoritative game design

Design your games as if a guest's message can be wrong or malicious. TLS protects room traffic and transport-assigned sender identities, but does not validate the game's rules.

1. Host owns the canonical board/simulation, scores, turn order, winner and round state.
2. Guest sends a small input/intent (move, aim, attack, select card), not a self-asserted score or position to be trusted.
3. Host verifies the transport `sender`, membership/seat, action type, numeric bounds, turn/ownership, collision rules or cooldown, round identifier and duplicates as appropriate.
4. Host applies the accepted action exactly once, increments a revision, then broadcasts a state snapshot or delta.
5. Guests accept authoritative state messages only when `event.sender === "host"`. Validate data shape, size and revision before applying. Never trust a guest's claimed `sender` or fake host message.
6. Assign active player roles yourself on hello/ready. Restrict players to the game's declared maximum in your logic (extra relay guests may be spectators). Handle role changes and disconnects.
7. Make reset/start/rematch host-controlled. Maintain a round identifier and action IDs to reject stale requests/duplicates. Do not send private information, credentials or access tokens in game messages.

Illustrative host-side pseudocode:

```js
function handleMessage(sender, data) {
  if (!data || typeof data !== "object") return;
  const room = sdk.lan.getState();
  if (room.state !== "connected") return;

  if (room.host) {
    if (data.kind === "hello") {
      assignOrRestoreSeat(sender);
      publishSnapshot();
    } else if (data.kind === "move" && validateMove(sender, data)) {
      applyMoveOnce(sender, data);
      publishSnapshot();
    }
    // Don't process your own "snapshot" broadcast as another action.
  } else if (sender === "host" && data.kind === "snapshot") {
    if (validateSnapshot(data)) renderAuthoritativeState(data);
  }
}
```

Implement all game-rule functions; this is a behavior pattern, not plug-and-play code. For a host's own action, choose **one** application path (route through the echoed intent or apply locally and publish; never both).

### 6.6 Reconnection and interruption

- On `reconnecting`, pause or disable guest input, show "Reconnecting…", retain only local display/cached state. Do not send actions expecting replay.
- On the next `connected` event, guest should send a `hello`/resync request. Host responds with a fresh authoritative snapshot and current roles/revision; do not restart an existing match merely because a connection event/count event fired.
- The guest retries for approximately 20 seconds after transport loss. The host reserves a lost guest seat for approximately 30 seconds after detecting the disconnect; successful resume can preserve the guest ID. These are grace periods, not delivery guarantees.
- When an invitation is invalid, host changes IP, room expires, activity/process is killed or host leaves, the session may end. The user may need to create and join a new room. No host migration; no persistent room in the background.
- A graceful leave may reduce player count immediately; transport loss can retain the seat briefly. Use game-level presence/hello/timeouts as appropriate and handle spectator/seat reassignment.
- For a true `disconnected` state, show a waiting or offline state and clear/retire ended room-specific game state. Keep unrelated local progression if needed. On exiting gameplay, the native activity closes the room.

### 6.7 Legacy LAN bridge (alternative only)

Existing games may use the low-level native object `window.GameRunnerLan` directly:

```js
const bridge = window.GameRunnerLan;
if (bridge) {
  bridge.onmessage = event => {
    try {
      const message = JSON.parse(event.data);
      // Handle the same state, message, and error event objects.
      console.log(message);
    } catch (_) {}
  };
  bridge.postMessage(JSON.stringify({ op: "ready" }));
  // Only when the game has received connected state:
  // bridge.postMessage(JSON.stringify({ op: "send", data: { kind: "move" } }));
}
```

Use exactly one approach. The native game bridge is limited to the current game's top-level frame and exact origin. Do not invent arbitrary Android JS interface methods. For new games prefer the SDK.

## 7. Compatibility diagnostics and acceptance tests

After importing a ZIP, the runner scans reachable HTML, CSS and JavaScript for obvious dependency issues. It reports potential missing resources, filename-case errors, external dependencies, bare imports, compressed web exports and some unsupported API use. It is deliberately a bounded **advisory static heuristic**, not a complete parser or full runtime emulator. The scan may miss dynamic assets or report a false positive for an unused feature. Keep resource paths straightforward. Warnings need not prevent playing.

If a game fails:

1. Library → the game's overflow menu → Check compatibility.
2. Verify entry page, actual filenames, relative/module imports, asset files and package structure.
3. Launch the game → native Menu → Game diagnostics. Check script errors, resource 404 for missing local files, 403 for blocked paths/network, 405 for unsupported local methods, and other warnings.
4. Fix the source/game ZIP, then use package update under the same installed game to preserve existing progress when applicable. Distribute the exact updated ZIP to all multiplayer players.
5. Review logs before copying or sharing; game console output could contain private game data. Never include invitation credentials.

### AI output checklist (check before delivering a game)

- [ ] Game is original or based on user-owned/licensed content, with required notices.
- [ ] Complete playable files; no missing assets, TODO placeholders, remote imports, or build step on the phone.
- [ ] ZIP contains a valid root game.json/end-to-end resource paths, or standalone HTML is genuinely self-contained.
- [ ] Any game.json fields are within the actual supported schema; thumbnail exists if declared.
- [ ] Asset capitalization matches exactly and modules are browser-ready.
- [ ] Orientation is suitable and touchscreen controls cover all essential actions.
- [ ] Resize, pause, resume and gesture/audio behavior are handled.
- [ ] Gameplay uses bounded CPU/GPU/memory; no thousands of unnecessary draw calls or per-frame storage writes.
- [ ] If using SDK: exact helper, optional feature checks, safe Promise handling, save quota/JSON compliance.
- [ ] For optional WebGPU, test device creation, output correctness, fallback and recovery. Report the backend actually used.
- [ ] Test picker cancellation, saving, sharing and reopening an exported file when relevant.
- [ ] Test pack enable, disable, removal, mismatched versions and native rooms with mismatched packs when relevant.
- [ ] If multiplayer is enabled, check native LAN and online join/host UI, host-authoritative messages, game-enforced seat count, valid packet bounds, echo handling, reconnect/resync and disconnect behavior.
- [ ] No unsupported online features, service worker dependence, camera/microphone request, custom native APIs, invented permissions, or required physical input.
- [ ] Include simple installation/control instructions and note any unverified feature (especially 3D/WebAssembly/WebView/device variance).
- [ ] If AI can run local tests, validate expected files and ZIP contents; report precisely what was tested rather than claiming Android testing.

### Phone acceptance tests

Import the new package and test it with the runner, not just in a desktop browser. Game launch, touch controls (including simultaneous touches), responsive layout, local media, persistence across reopening, Wi-Fi-off/airplane-mode single-player, pause/resume/restart, and 10–15 minutes of uninterrupted play are good baseline tests. For LAN, test on two phones with the *same* ZIP, verify authoritative moves, reset/rematch, joining and leaving, temporarily lose guest Wi-Fi, reconnect and confirm the existing match is restored. LAN needs local Wi-Fi even when internet is unavailable. For online rooms, repeat on distinct networks with the trusted relay; also verify host disconnect ends the room. Test any internet-dependent game with access off, on, then revoked, and handle network/CORS errors.

For reference, the project's shipped examples include:
- `examples/zip-smoke.zip` — asset loading, WASM/dedicated worker, localStorage and offline behavior.
- `examples/lan-tic-tac-toe.zip` — existing game-defined host-authoritative board logic via the raw LAN bridge.
- `examples/online-check.zip` — opt-in HTTPS/WSS diagnostics.
- `examples/sdk-lab.zip` — native SDK capability, save, haptic and LAN testing.
- `examples/compat-clean.zip` and `examples/compat-warnings.zip` — known good nested import and intentional compatibility errors.

## 7.1 Files and content packs in v0.8

### Files and SDK

Use `sdk.save()` for small JSON progress. Use `sdk.files.save()` for a document the user can open outside the runner. A standard HTML file input needs no SDK helper.

An imported page can use a standard user-triggered HTML file input.
The system document picker supports up to 32 files. MIME types are hints.
Read the selected File objects with browser APIs. Cancellation returns no
selection. No camera capture, directory grants or unrestricted storage.
Selected files are shared with the currently running web app. Use trusted
apps and select only files you intend them to read.

```html
<input type="file" accept="image/*" multiple>
```

For export, include the updated sdk/gamerunner-sdk.js. Use a button handler.
Ordinary download links and showSaveFilePicker are not redirected.
The new methods keep SDK version 1. Check capabilities on older runners.

```js
// Call from a Save or Share button. Pass the rendered canvas and a status element.
async function exportPng(canvas, status, share = false) {
  const sdk = window.GameRunnerSDK;
  const action = share ? "share" : "save";
  try {
    if (!sdk?.available || typeof sdk.files?.[action] !== "function" ||
        !(await sdk.capabilities()).fileExport) {
      throw new Error("This export needs the v0.8 runner and updated helper.");
    }
    const png = await new Promise(resolve => canvas.toBlob(resolve, "image/png"));
    if (!png) throw new Error("Could not encode this image.");
    if (png.size > 32 * 1024 * 1024) throw new Error("Reduce image size and retry.");
    await sdk.files[action]("edit.png", png);
    status.textContent = share ? "Share menu opened" : "Image saved";
  } catch (error) {
    status.textContent = error.message || "Export cancelled or unavailable";
  }
}
```

Handle rejected promises including cancellation. Save resolves after writing
to the chosen document. Share resolves when Android launches the chooser.
Shared copies use temporary cache storage. Export one Blob at a time up to
32 MiB. Names start with an ASCII letter or digit and may include dots,
underscores, spaces and hyphens up to 100 characters. MIME comes from the
extension. Only fileChunk has a larger request limit (180000 UTF-8 bytes).
The SDK transfers 128 KiB at a time. The final picker timeout is five minutes.
Keep the app open. Large files may take seconds.

### Data packs

Import the base game from the library. Open its menu → **Mods & DLC → Install pack ZIP**. Packs install disabled. Save progress before enabling or disabling a pack because this reloads the game. Try `examples/pathlight.zip` as the base and `examples/lagoon.zip` as its expansion. Use `examples/photo-check.zip` to test image selection and export.

A minimal base manifest for that expansion is

```json
{"name":"Pathlight","gameId":"pathlight","version":"1.0","entry":"index.html","multiplayer":false}
```

Declare a stable gameId such as pathlight in the ZIP game's root game.json.
Each installation has a separate pack directory. A pack ZIP contains a root
mod.json and one or more data files. Use the following example with map.json.

```json
{"id":"lagoon","name":"Lagoon","version":"1.0","type":"dlc","targetGame":"pathlight","compatibleGameVersion":"1.0"}
```

IDs match `^[a-z0-9][a-z0-9_-]{0,47}$`. Use mod or dlc. The target and version
must match exactly. Pack names are 1–80 characters, versions 1–40. Manifest
limit is 16 KiB. Existing ZIP limits apply (100 MiB compressed, 250 MiB
expanded, 100 MiB per entry and 4096 entries). Up to 16 packs per installation.
Allowed extensions are json, txt, png, jpg, jpeg, webp, gif, ogg, wav, mp3,
glb, bin, mp4 and webm. Files are data only. Validate game-specific content,
dimensions and sizes. Never evaluate text or load scripts from packs.

```js
async function loadLevels(validateLevel, addLevel) {
  const sdk = window.GameRunnerSDK;
  if (!sdk?.available || !sdk.packs?.list || !sdk.packs?.json) return;
  try {
    if (!(await sdk.capabilities()).contentPacks) return;
    for (const pack of await sdk.packs.list()) {
      try {
        const level = await sdk.packs.json(pack.id, "map.json");
        if (validateLevel(level)) addLevel(pack.id, level);
      } catch (error) {
        console.warn("Skipped pack", pack.id, error);
      }
    }
  } catch (error) {
    console.warn("Using base levels", error);
  }
}
```

Only enabled compatible packs appear, sorted by ID. List entries include
id, name, version and type. Read sequentially to stay within rate limits.
The game defines its data format and behavior. No automatic asset replacement,
executable scripts, dependency resolution or network transfers. Remove the
old pack before installing a replacement. A game update retains its packs,
but incompatible packs become inactive. Removing a game deletes its packs.
LAN matching includes the exact ZIP bytes of each active pack in ID order.

## 8. Copy-paste prompt for a game-generating AI

Attach this Markdown guide and, if available, the repository's `sdk/gamerunner-sdk.js`. Use this prompt (fill in brackets):

```text
Create an ORIGINAL mobile-first HTML5 game for my Android application,
Universal Game Runner v0.10.0. Follow AI_GAME_DEVELOPMENT_GUIDE.md exactly.

Game: [describe gameplay, controls, theme, visual style, win/loss conditions].
Mode: [offline single-player / native LAN, online relay and WebRTC multiplayer / both].
Web internet: [none by default / optional HTTPS or WSS for specified services].
Orientation: [portrait / landscape / auto].
Technology: [Canvas 2D / DOM / WebGL 2 / optional WebGPU with fallback].
Files: [none / choose files / export / share].
Content packs: [none / supported formats, target gameId and exact version].

Unless web internet is explicitly requested, the game must run fully offline
on Android WebView. Bundle assets and libraries using local relative paths.
If internet is requested, handle the user denying permission and normal
HTTPS/WSS, CORS and connectivity failures; do not require native proxies.
Do not require a service worker or desktop keyboard/mouse. Use original
or appropriately licensed art and code. Provide responsive touch controls.

Deliver a complete ready-to-import ZIP rooted at game.json and index.html
(or an explicitly declared HTML entry). Include valid manifest fields,
all scripts/styles/assets, and a local cover image only if the file exists.
Use the exact GameRunnerSDK helper in the guide/repo only when file export, content packs, native saves,
haptics, capabilities or native rooms are required. Do not invent native APIs.

If native multiplayer is requested, set multiplayer:true, let the native runner host/join,
and implement host-authoritative game logic, bounded JSON messaging, sender
validation, game-specific player limits, reconnect/resync and cleanup. Both
devices will receive the exact same final ZIP. If native multiplayer is not requested, set multiplayer:false.
Support LAN, online relay and WebRTC native rooms with the same API; the relay or ICE setup is
configured by the user, not by the game.

Distribute identical enabled packs to all multiplayer players. If packs are requested,
include a sample data-only expansion and validate its data before use.
For file input use standard HTML controls. For document export or sharing
use the updated SDK files API and handle cancellation and the 32 MiB limit.
For WebGPU, detect actual support and retain a working fallback. Never assume
FP16, shared memory, multithreading or improved speed on a particular phone.

For performance, avoid expensive per-frame DOM changes, unnecessary objects,
draw calls and network traffic. Include pause/resume and persistence where
appropriate; handle unavailable capabilities and save errors gracefully.

Return:
1. The completed ZIP or complete source file tree and packaging instructions.
2. Controls and how to play.
3. A short compatibility/testing checklist and honest limitations.
Do not claim actual Android testing if you cannot perform it.
```

## Appendix A — SDK helper v1 for v0.10.0 (unchanged)

Copy the full block into `gamerunner-sdk.js`.

```javascript
/* Universal Game Runner SDK v1 — copy this file into an imported game package. */
(() => {
  'use strict';
  const native = window.GameRunnerNative;
  const relay = window.GameRunnerLan;
  const available = !!native && typeof native.postMessage === 'function';
  const lanAvailable = !!relay && typeof relay.postMessage === 'function';
  const pending = new Map();
  let nextId = 0;
  let room = Object.freeze({type:'state',state:'disconnected',self:'',host:false,players:0});
  const subscribers = new Set();
  const parse = event => { try { return JSON.parse(event.data); } catch (_) { return null; } };

  if (available) native.onmessage = event => {
    const answer = parse(event);
    if (!answer || !pending.has(answer.id)) return;
    const request = pending.get(answer.id);
    pending.delete(answer.id);
    clearTimeout(request.timer);
    if (answer.ok === true) request.resolve(answer.result);
    else request.reject(new Error(String(answer.error || 'Native SDK request failed')));
  };
  function request(op, args = {}) {
    if (!available) return Promise.reject(new Error('Native SDK unavailable: open this game in Game Runner v0.6+'));
    if (pending.size >= 16) return Promise.reject(new Error('Too many pending SDK requests'));
    return new Promise((resolve,reject) => {
      const id = 'r' + (++nextId).toString(36);
      let raw;
      try {
        raw = JSON.stringify({id,op,...args});
        if (new TextEncoder().encode(raw).length > (op==='fileChunk'?180000:32768)) throw new Error('SDK request is too large');
      } catch (error) { reject(error); return; }
      const timer = setTimeout(() => {
        pending.delete(id);
        reject(new Error('Native SDK request timed out'));
      }, op==='fileFinish'?300000:6000);
      pending.set(id,{resolve,reject,timer});
      try { native.postMessage(raw); } catch(error) {
        clearTimeout(timer); pending.delete(id); reject(error);
      }
    });
  }

  if (lanAvailable) {
    relay.onmessage = event => {
      const data = parse(event);
      if (!data || !['state','message','error'].includes(data.type)) return;
      if (data.type === 'state') room = Object.freeze({type:'state',state:'disconnected',self:'',host:false,players:0,...data});
      for (const listener of [...subscribers]) {
        try { listener(data); } catch (error) { console.error('LAN subscriber error',error); }
      }
    };
    relay.postMessage(JSON.stringify({op:'ready'}));
  }
  const lan = Object.freeze({
    available:lanAvailable,
    getState:() => ({...room}),
    subscribe(listener) {
      if (typeof listener !== 'function') throw new TypeError('Expected a listener');
      subscribers.add(listener);
      try { listener({...room}); } catch(error) { console.error('LAN subscriber error',error); }
      return () => subscribers.delete(listener);
    },
    send(data) {
      // Use JSON objects/arrays: server authoritatively supplies sender IDs.
      if (!lanAvailable || room.state !== 'connected') return false;
      if (data === null || typeof data !== 'object') return false;
      try {
        if (new TextEncoder().encode(JSON.stringify(data)).length > 16384) return false;
        relay.postMessage(JSON.stringify({op:'send',data}));
        return true;
      } catch (_) { return false; }
    }
  });
  const pause = () => new Promise(resolve => setTimeout(resolve, 32));
  let exporting = false;
  async function write(name,blob,share) {
    if(exporting) throw new Error('Export in progress');
    if(!(blob instanceof Blob) || blob.size>33554432) throw new Error('Expected Blob up to 32 MiB');
    exporting=true;
    try {
      await request('fileBegin',{name,size:blob.size});
      for(let offset=0;;offset+=131072) {
        const bytes=new Uint8Array(await blob.slice(offset,offset+131072).arrayBuffer());
        let raw='';
        for(let i=0;i<bytes.length;i+=8192) raw+=String.fromCharCode(...bytes.subarray(i,i+8192));
        await request('fileChunk',{offset,data:btoa(raw)});
        if(offset+bytes.length>=blob.size) break;
        await pause();
      }
      return await request('fileFinish',{share});
    } finally { exporting=false; }
  }
  async function read(pack,path) {
    let offset=0;
    const parts=[];
    for(;;) {
      const chunk=await request('packRead',{pack,path,offset});
      const bytes=Uint8Array.from(atob(chunk.data),c=>c.charCodeAt(0));
      parts.push(bytes);
      offset+=bytes.length;
      if(offset===chunk.size) return new Blob(parts);
      if(!bytes.length || offset>chunk.size) throw new Error('Invalid pack chunk');
      await pause();
    }
  }
  window.GameRunnerSDK = Object.freeze({
    files:Object.freeze({save:(name,blob)=>write(name,blob,false),share:(name,blob)=>write(name,blob,true)}),
    packs:Object.freeze({list:()=>request('packList'),read,json:async (id,path)=>JSON.parse(await (await read(id,path)).text())}),
    version:1, available,
    capabilities:() => request('capabilities'),
    save:(key,value) => request('save',{key,value}),
    load:key => request('load',{key}),
    remove:key => request('remove',{key}),
    keys:() => request('keys'),
    haptic:(style='tap') => request('haptic',{style}),
    lan
  });
})();

```
