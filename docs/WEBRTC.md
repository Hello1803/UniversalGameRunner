# WebRTC peer-to-peer rooms (v0.10.0)

Use native **Rooms → Host peer-to-peer** if you want to play across networks
without running the UGR relay on a laptop or VPS. Both phones must run v0.10.0
or newer and import the exact same multiplayer ZIP and enabled content packs.

## How it differs from the other modes

| Mode | How players connect | Permanent server |
|---|---|---|
| LAN | Local Wi-Fi, existing encrypted socket protocol | No |
| Online relay | Existing trusted TLS relay | Yes, while playing |
| Peer-to-peer | WebRTC data channels to the host phone | No UGR server; STUN and possibly TURN |

WebRTC signaling exchanges connection descriptions (SDP and ICE candidates).
UGR implements **manual signaling** instead of requiring an always-on
signaling server. Copy/share the offer and answer using a trusted messaging
app. The codes are longer than a room PIN, specific to one guest, and expire
after five minutes. There is no automatic matchmaking, clickable app link,
short code or public lobby list in this version.

## Host, join, play

1. Host opens a multiplayer game and taps Rooms → Host peer-to-peer.
2. Keep the default STUN server, or set custom ICE servers as described below.
   Tap Create peer-to-peer room.
3. Tap Create invite for friend. Wait up to 20 seconds for candidate gathering; share the
   resulting **UGR10O** offer. Do not publish it.
4. Friend opens the exact same game and taps Rooms → Join room → Paste
   invitation. Paste the complete UGR10O code. Confirm their ICE settings and
   tap Generate answer.
5. Friend shares the **UGR10A** answer back to the host. Host taps Paste
   friend's answer and pastes the complete answer. Both phones wait for the
   data channel to connect.
6. Continue playing. For another guest, create a fresh offer and repeat.
   Up to one host and seven guests are supported; the game decides actual
   player count. The host phone broadcasts messages to the other phones.
7. Leaving closes a guest connection. Ending the host room ends all
   connections. No host migration, room persistence or automatic re-pairing.

The app permits up to three minutes away from the foreground for sharing codes.
Return promptly. The host must remain online with UGR running; your laptop
can be completely off. The Android system may suspend background apps.

## ICE settings and networks

The default STUN endpoint is `stun:stun.l.google.com:19302` (a commonly used
public example endpoint, not a UGR-operated service or uptime guarantee).
STUN lets a phone discover its externally visible address. It does not relay
game messages. For local testing without internet, clear the STUN field
and leave TURN blank; on the same network the existing LAN mode is simpler.

A direct path is not guaranteed, particularly with restrictive firewalls,
carrier-grade NAT, or some mobile-to-mobile combinations. In those cases
configure a trusted TURN service on **both phones** using its URL, username,
and password. TURN can relay the encrypted WebRTC traffic if no direct path
is available. TURN hosting may cost money. No TURN credentials or paid
service are bundled. If TURN is unavailable, use the v0.9 online TLS relay
or LAN. UGR does not automatically fall back to the TLS relay.

Examples of URL formats (substitute your own endpoints):
- `stun:example.org:3478`
- `turn:example.org:3478?transport=udp`
- `turns:example.org:5349?transport=tcp`

ICE credentials are session-only and not in the offer or answer. The user
selects the ICE servers on each device. The codes do contain SDP/ICE
credentials, addresses and DTLS certificate fingerprints; only exchange them
privately with the intended friend, preferably over an authenticated messaging
channel. Do not paste unknown codes. Peers and ICE providers may learn your IP
address. WebRTC DTLS encrypts game data between the guest and host even when
TURN is used; the game host still receives everyone's messages. Signaling code
substitution can undermine peer identity, so verify your messaging contact.

## Developer contract

The same `GameRunnerLan` and `GameRunnerSDK.lan` API works without changes to
existing multiplayer game ZIPS. `transport: "webrtc"` may appear in state
events. `capabilities().peerToPeer` indicates the runner supports initiating
a WebRTC room (actual WebRTC and network support are checked on launch).
Native rooms remain independent of per-game internet approval. The transport
runs in a separate bundled WebView, no external HTML or remote script and
no camera/microphone permissions. Games cannot read native ICE configuration
or signaling codes. No additional third-party Android dependencies.

Transport is reliable ordered SCTP data channels. The host assigns each guest
an opaque random ID and broadcasts host-approved sender labels. The host
game must still validate rules, state and player count. The 16 KiB JSON
payload limit, sender echo, and host-authoritative contract remain. A guest
has a 15-second grace period for transient ICE disconnection; if it fails,
pair again. No guaranteed delivery/replay or seamless reconnect after
connection loss. Native room state is reset on game exit. Reloading the gameplay WebView reattaches its bridge to the current room; changing internet permission recreates the activity and closes the room.

## Testing

Use the original `examples/lan-tic-tac-toe.zip` on both phones. First
test on the same network using no ICE servers. Then use separate networks
and the default STUN server; if direct ICE fails, test your TURN server.
Confirm offers/answers, invalid or mismatched code rejection, messages both
ways, multiple players with a game that supports them, guest leave, host
closure, and returning from the messaging app. Test the other modes and
offline/online imported-game behavior too.

The automated protocol simulation is part of `python tests/run-tests.py`.
Real Chromium integration test, optional: install Node.js, Playwright and
Chromium, then run `node tests/webrtc-browser-test.js`. When using a local
Chromium binary set `CHROMIUM_PATH` to its path. Browser tests use loopback
only, no public STUN/TURN; Android WebView and WAN validation are separate.

WebRTC background: https://webrtc.org/getting-started/peer-connections
