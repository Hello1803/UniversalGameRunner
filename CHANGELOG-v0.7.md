# v0.7.0 — Offline compatibility and diagnostics

## Import and runtime
- ZIP packages no longer require a literal root index if an unambiguous HTML
  page can be identified. Prioritize game.json explicit entry, root index,
  a single root page, unique nested index when no root page, then a single
  HTML page. If ambiguous, ask for an explicit game.json entry, not a guessed
  page. Existing installed files are not migrated.
- A sole wrapper directory may be unwrapped; siblings are preserved instead
  of being discarded if a ZIP includes separate shared asset directories.
  Common packaging junk is ignored when identifying a sole wrapper.
- Directory URLs with trailing slash can resolve to index.html/index.htm.
  Missing local assets return 404; blocked paths/origins return 403;
  unsupported local request methods return 405.
- Added media, font, XML, CSV, manifest and other resource MIME types. This
  improves serving recognized local formats; it cannot guarantee device codec,
  WebGL/WebGPU, engine or emerging browser feature support.

## Advisory scan
- After import, check reachable statically referenced HTML, CSS and JavaScript.
  Report literal missing assets, case mismatch, external dependencies,
  possible bare module imports, precompressed builds and some restricted APIs.
- Import still succeeds when scan finds warnings. A successful scan does not
  mean a game is guaranteed to work. Game menu > Check compatibility can be
  used for older imports and rescans. Camera, service worker network, external
  URLs, non-GET server requests remain restricted; no online mode is enabled.
- Bounded scan (up to 80 reachable source files, 4 MiB source total,
  384 KiB/file, 1800 references, 40 distinct findings). Partial scans are
  labeled; no source is executed or fetched. This is a conservative static
  heuristic, not a full HTML/CSS/JavaScript parser. Imports hidden in dynamic
  variables, runtime fetches, import maps, custom bases, and engine-generated
  assets may be missed or flagged incorrectly. No asset rewriting is done.
- Runtime Menu > Game diagnostics collects missing/blocked resource status,
  subresource errors and console warnings/errors. A bounded thread-safe recent
  list is copyable. Review the log before sharing; game console output may
  contain private data.
- Existing secure LAN protocol and SDK API retained. User confirmed v0.6.1
  working. No physical control mode, URLs, cloud accounts or online feature
  added. Same package ID and install-in-place signing; versionCode 9.

## Device acceptance tests
1. Build/install v0.7.0. Verify existing game library, favorites, localStorage
   and SDK saves remain; check existing HTML/ZIP/LAN/Tic Tac Toe.
2. Push and import examples/compat-clean.zip. A nested play/index.html with
   a sibling assets directory should be auto-detected and show no obvious
   dependency issues. Launch it, verify local image, styles, tap counter,
   and directory URL button.
3. Import examples/compat-warnings.zip. Its root game.html is selected and
   warnings include missing.png, incorrect filename case, example.invalid.
   Play remains allowed. The local tap button should work. Check runtime
   Menu > Game diagnostics for missing/blocked requests and copy/clear log.
4. Library game overflow menu > Check compatibility for older game and copy
   the report. Test ZIP with multiple HTML pages and no entry file: import
   rejected with an actionable message rather than guessing.
5. Verify QR join and reconnect on two phones, same ZIP. No network policy
   relaxation.

## Verification
Pure Java entry resolver and scanner tests passed, including nested resources,
case mismatch, external URL query redaction, CSS/module traversal and scan
limits. Existing Java importer and rollback tests plus mocked SDK JS tests
passed. Existing LAN transport is byte-identical to v0.6.1.
Android APK compilation and device UI/runtime still require local verification.

## Revised roadmap
v0.7 compatibility; v0.8 performance profiles and library management; v0.9
packaging and developer documentation; v1.0 release hardening. Offline and
secure LAN only, no online mode or physical controller work.
