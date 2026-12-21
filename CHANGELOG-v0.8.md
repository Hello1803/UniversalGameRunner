# Universal Game Runner v0.8.0 • Files and content packs

Source candidate, version code 10. Existing game IDs, SDK v1 operations and
Android application ID are retained. Use the same signing key to update.
This workspace did not build an APK or verify Android behavior.

## Try the samples

1. Import examples/photo-check.zip from the library. Open images, choose two
   local JPEGs, tap Next, save a grayscale PNG and check it in Files. Try
   Share PNG, cancellation, reopening and airplane mode. The sample scales
   the longest side to 1600 pixels after decoding. Start with small images.
2. Import examples/pathlight.zip from the library. Follow connected tiles to
   the star on Amber. Open the runner menu, then Mods & DLC, then Install
   pack ZIP. Choose examples/lagoon.zip. Enable it to reload and play Lagoon.
   Switch to Amber, restart the app, then disable and remove Lagoon. The base
   map should still play. The expansion goes into the in-game pack manager.
3. Check an existing game and its saved score after updating. Repeat the LAN
   tests on two phones. To test pack matching use a multiplayer game with a
   gameId, compare identical enabled archives, then disable one on one phone.
   Leave the room before changes. Sharing a base game excludes its packs.

## Files and SDK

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
const sdk = window.GameRunnerSDK;
if (sdk?.available && (await sdk.capabilities()).fileExport) {
  const png = await new Promise(resolve => canvas.toBlob(resolve, "image/png"));
  await sdk.files.save("edit.png", png);
  // For a separate Share button, call await sdk.files.share("edit.png", png).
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

## Data packs

Declare a stable gameId such as pathlight in the ZIP game's root game.json.
Each installation has a separate pack directory. A pack ZIP contains a root
mod.json and one or more data files. Use the following example with map.json.

```json
{"id":"lagoon","name":"Lagoon","version":"1.0","type":"dlc","targetGame":"pathlight","compatibleGameVersion":"1.0"}
```

IDs match [a-z0-9][a-z0-9_-]{0,47}. Use mod or dlc. The target and version
must match exactly. Pack names are 1–80 characters, versions 1–40. Manifest
limit is 16 KiB. Existing ZIP limits apply (100 MiB compressed, 250 MiB
expanded, 100 MiB per entry and 4096 entries). Up to 16 packs per installation.
Allowed extensions are json, txt, png, jpg, jpeg, webp, gif, ogg, wav, mp3,
glb, bin, mp4 and webm. Files are data only. Validate game-specific content,
dimensions and sizes. Never evaluate text or load scripts from packs.

```js
if (sdk?.available && (await sdk.capabilities()).contentPacks) {
  for (const pack of await sdk.packs.list()) {
    const level = await sdk.packs.json(pack.id, "map.json");
    // Validate the level before use. For binary files use
    // await sdk.packs.read(pack.id, "assets/tile.png") to get a Blob.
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
