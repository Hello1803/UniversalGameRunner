# Universal Game Runner SDK v1 (Runner v0.11.1)

## v0.10.0 WebRTC

Native WebRTC rooms use the same SDK `lan` message/state/echo API, independent
of web internet permission. State may include `transport: "webrtc"`.
`capabilities().peerToPeer` means the launcher offers this transport; real
network/WebView availability is not guaranteed. See [WebRTC setup](../docs/WEBRTC.md).
No SDK helper code changes are required.


See [file actions and pack API](../CHANGELOG.md) for the new SDK v1 extensions.

This SDK is an optional JavaScript helper for imported HTML/ZIP games. Ordinary
browser games continue running unchanged. Native features require the Android
runner. Native saves, files, LAN and haptics do not require the internet. Online relay rooms use an optional trusted relay; WebRTC rooms use direct paths or optional TURN.

## Add SDK to your game

Copy gamerunner-sdk.js into your ZIP game directory next to index.html.
Load it before your game script:

```html
<script src="gamerunner-sdk.js"></script>
<script src="game.js"></script>
```

In game.js:

```javascript
const sdk = window.GameRunnerSDK;
if (sdk.available) {
  const caps = await sdk.capabilities();
  const stored = await sdk.load("progress");
  if (stored.found) console.log(stored.value);
  await sdk.save("progress", { level: 3, points: 100 });
  await sdk.haptic("success");
}
```

Wrap await in an async function if not using a JavaScript module. Native
operations return Promises: handle failures with try/catch. Check
sdk.available before using them. Unsupported WebView or standalone browser
contexts will reject native calls rather than silently pretending to save.

## API reference

| Method | Returned Promise result |
|---|---|
| capabilities() | API and runner version, Android API level, screen dimensions in dp, LAN/native save/haptic availability, save limits |
| save(key, value) | true after atomic write |
| load(key) | {found: boolean, value: JSON value or null} |
| remove(key) | true if a save existed and was removed |
| keys() | Sorted array of stored keys |
| haptic(style) | true if Android accepted feedback; false if unavailable, inactive or rate limited |

Use tap, success or error for haptic styles. Feedback respects Android system
settings and is rate limited (one request per 250 ms); it is not an arbitrary
vibration generator. Capability haptics describes API availability, not a
guarantee that the device has a vibration motor enabled.

Native storage keys must match [A-Za-z0-9_.-]{1,64}. Values are JSON-compatible
(strings, numbers, booleans, null, objects, arrays); up to 16 KiB each including
the JSON envelope, 64 KiB combined, 32 keys per installed game. Values are
app-private, isolated by the import UUID, and atomically written. Same-ID
package updates preserve them; a duplicate import has an independent store.
Deleting a game removes its native save file. SDK saves are distinct from
WebView localStorage/IndexedDB. Existing localStorage backup/restore affects
only localStorage, not SDK saves. Exporting a game package does not export
native save data. Native SDK save export is not included in v0.6.

## LAN and online room SDK

The existing API is shared across both transports. See [online setup](../docs/ONLINE.md).
The state event can include transport: "lan" or "online"; native capabilities include
internetAccess (per-game grant) and onlineMultiplayer (bridge capability, not current connection).

Set multiplayer: true in your ZIP game.json. Host/join/scan/end is controlled
through the runner UI, not by game JavaScript.

```javascript
sdk.lan.subscribe(event => {
  if (event.type === "state") {
    // connected, reconnecting, disconnected
    // self, host, players
  } else if (event.type === "message") {
    console.log(event.sender, event.data);
  } else if (event.type === "error") {
    console.warn(event.message);
  }
});
if (sdk.lan.getState().state === "connected") {
  sdk.lan.send({ kind: "move", x: 2, y: 3 });
}
```

lan.available says whether the underlying native LAN bridge is exposed.
subscribe returns an unsubscribe callback. Its initial callback receives the
latest state; getState returns a copy. send accepts a JSON object or array
and returns true when passed to a connected bridge (not confirmation of
delivery); no replay after reconnect. Payload limit: 16 KiB. Messages are
relayed, not trusted game commands. Game developers must implement authority,
game rules, rate management and state resynchronization. Host ID is "host";
guest IDs remain stable during the reconnect grace period.

The helper consumes GameRunnerLan.onmessage; do not attach your own handler
to that low-level bridge in the same page if you use sdk.lan. Existing games
using GameRunnerLan directly do not need to change. The native QR invitation
and TLS certificate pin never enter game JavaScript.

## Sample and tests

Import examples/sdk-lab.zip to exercise APIs on a phone. Increment and save,
exit/open, load, delete, test haptics and send a LAN message with a second phone.
Install the same SDK Lab ZIP on both devices for LAN. Use
node tests/sdk-test.js to run the JavaScript mock-bridge contract test.

The native bridge is origin-bound and accepts top-level frames only; no
arbitrary file paths, permission grants, network endpoints, identifiers for
other games or camera API are exposed. An imported game is still untrusted
code and may write its own save data or send messages in an active room.
