# Online connectivity (introduced in v0.9.0)

For v0.10.0 manual WebRTC rooms, see [WEBRTC.md](WEBRTC.md). The existing TLS relay remains supported.

UGR remains offline-first. Native rooms and a game's web access are **independent**.

| Mode | Server | Game internet permission |
|---|---|---|
| Offline games | None | Off (default) |
| LAN room | Host Android device | Off is fine |
| Online room | Your trusted public TLS relay | Off is fine |
| Online web app | Its own HTTPS/WSS services | User must enable for that app |

## Enable internet for an imported game

In the library, tap a game's manage menu and choose **Enable internet access**.
Alternatively, open the game and select **Menu → Internet access: Off**.
Read the confirmation and choose Allow. Changing permission during play reloads
the game and closes the current native room. The permission is scoped to the
import UUID and exact package fingerprint; replacing the package requires a
fresh grant. An independent import has no grant by default. To revoke it use
the same menu. Built-in benchmarks remain offline.

With access on, Chromium handles standard HTTPS images, CSS, scripts, fonts,
fetch/XHR (including POST), WebSocket Secure (WSS), and other supported secure
web subresources. Browser TLS, CORS, third-party-cookie restrictions, mixed
content restrictions, and server authentication still apply. HTTPS API servers
may need to accept the generated local HTTPS origin, or provide appropriate
CORS responses. No CORS-bypassing native proxy or generic socket bridge exists.
Imported games cannot navigate the top-level WebView to external sites; the
runner is not a general-purpose browser. External iframe loads, form navigation,
cleartext HTTP/WS, service workers, camera/microphone access from the game,
and unrestricted filesystem access are not supported. Some browser features or
online-only sites may remain incompatible.

Only grant access to trusted apps: remote scripts execute as the game and may
read its data, use its existing native SDK, or upload files the user selects.
Do not embed permanent API secrets in game ZIPs. This is a per-app opt-in, not
an audited URL allowlist or complete network sandbox. HTTPS/WSS endpoints can
include services on a reachable local network. Redirects are handled by Chromium
subject to its security checks; WebView's interception callback does not inspect
every redirect or arbitrary browser transport. Use trusted games even offline.

## Online multiplayer: one-time relay setup

No external service is built in or deployed automatically. GitHub Pages is
static hosting and cannot run this TCP service. You need **one computer or
server with a public reachable TCP port**, Python 3.10+ and OpenSSL. The
protocol uses ordinary TLS over TCP, not HTTP, WebSockets or UDP. No paid
service is required by the code. A VPS or other hosting may cost money.

- **Local test:** use the server's private IPv4; both phones on the same Wi-Fi.
- **Remote:** use a public DNS name or IPv4 address reachable by both phones,
  e.g. a small VPS or home router forwarding TCP 8765 to your relay.
- Home networks behind carrier-grade NAT may not support inbound forwarding.
  In that case host on a publicly reachable server, or use a trusted TCP
  tunnel with TLS passthrough. Ordinary HTTP-only reverse proxies do not work.
- Never expose ADB, an admin panel, or other unrelated ports. Only open the
  chosen relay TCP port. Use a server you or your friends trust.

### Windows PowerShell (or Linux/macOS terminal)

From the UGR repository root, replace `YOUR_REACHABLE_HOST` below with the
public IP or DNS name. For local testing it can be your PC's private IPv4.
On Windows use Python from your PATH; the setup helper also looks for OpenSSL
in Git for Windows.

```powershell
$RelayHost = "YOUR_REACHABLE_HOST"
python relay/manage.py init --public-host $RelayHost
python relay/manage.py code --public-host $RelayHost
```

The `init` command generates a self-signed EC TLS identity and a random 128-bit
owner key in the ignored `relay/data/` directory. Copy the **private UGR9R
setup code** printed by `code`. Keep this code and that directory secret.
Only the person who creates rooms needs the setup code, not the guests.

Start the relay in a separate terminal and leave it running:

```powershell
$RelayHost = "YOUR_REACHABLE_HOST"
python relay/manage.py serve --public-host $RelayHost --bind 0.0.0.0 --port 8765
```

On Linux replace the PowerShell variable with your shell's equivalent
(e.g. export RELAY_HOST=... and use "$RELAY_HOST"). If your external forwarded
port differs, pass `--public-port` consistently to code and serve. TLS
certificate pinning removes the need to purchase a domain or public-CA cert,
but the address must resolve/reach the relay. No certificate verification
bypass is used. Clients reject the wrong or expired certificate. The generated
certificate lasts 365 days; rotate with a new private --data directory and
generate new host setup codes and guest invitations. Do not overwrite a live
identity or share the relay key. Rotate the identity if credentials leak.

For advanced deployment, `relay/server.py --help` exposes the direct server.
Set `UGR_RELAY_KEY` to 32 random lowercase hex characters using a private
environment variable or secret manager and supply `--cert` and `--key`.
The optional Dockerfile is for direct TCP publishing with a read-only mount
of your certificate files and the private environment key. Do not commit
certificates or keys, publish the setup code, or put any of them in a game ZIP.
The Python helper starts locally by default unless you explicitly set --bind.

## Host and join

1. Install v0.9 on both Android phones. Import exactly the same
   [Tic Tac Toe ZIP](../examples/lan-tic-tac-toe.zip). For other games, also
   install and enable identical packs on both phones.
2. On the host, open the game → **Rooms → Host online** (also available from
   the launcher's Multiplayer page). Paste the private UGR9R setup code.
3. Once connected, share the ordinary **UGR9 invitation** from the room panel,
   not the UGR9R setup code. An invitation includes the relay address, port,
   certificate pin, random room ID and random room credential. Copy/share it
   over a trusted messaging app. QR works for nearby players too.
4. Guest: open the same game → Rooms → Join room → Paste invitation (or scan
   QR). Confirm the relay address and join.
5. Play. Host is X and guest O in Tic Tac Toe. The guest can briefly disconnect
   and reconnect with its existing ID. The guest must request current game
   state again, as with LAN.
6. Leaving closes the guest connection. Ending the room, losing the host
   connection, or stopping the relay closes the room for everyone. There is
   no host migration, background service or saved server-side match state.

You can use different Wi-Fi networks or mobile data. The phones both make
outbound TLS connections to the relay, so no port forwarding on the phones
is needed. Wi-Fi speed and distance from the relay affect latency. Keep LAN
for same-network play. Native online joining does not grant internet access
to game JavaScript.

## Developer contract and security

Existing multiplayer ZIPs use the same `GameRunnerLan` and
`GameRunnerSDK.lan` contract. No new SDK methods or metadata fields are
required. A native state event may include `transport: "lan" | "online"`.
`capabilities().onlineMultiplayer` means the bridge supports remote rooms;
it does not say a server is configured. `internetAccess` describes the
per-game web permission. Both are optional when supporting older runners.

The relay validates the exact game/active-pack fingerprint, protocol,
owner key for hosting, room ID and invitation secret, message size and rate.
Room credentials and owner keys are kept in native code, never passed to
game scripts. Online TLS is encrypted from **each phone to the relay**,
with the invitation-pinned relay identity. It is **not end-to-end
encryption between phones**; a malicious relay operator could read or
modify gameplay data, and relay/network operators see connection metadata.
Use it only with a trusted relay and trusted games. No accounts or public
matchmaking are included. Anyone holding a valid guest invite may join;
share privately. The relay is in-memory, not an authoritative game engine.
The game's host must validate sender, actions, player count and rules.
Messages are echoed to sender; no guaranteed delivery or replay.

Initial limits: 32 rooms, 128 post-handshake connections, 8 seats per room,
16 KiB payload, about 120 frames/sec per peer (including heartbeats), bounded
128-frame send queues, 20 s guest retry and 30 s guest reservation after
disconnect detection. Host connection loss ends the room. These are safety
ceilings, not tested scalability targets. This personal-use relay is not a
production public service; TLS handshake abuse/DDoS, broader rate limiting,
monitoring and high availability would need separate infrastructure.
Do not expose it as an unrestricted public hosting service.

## Test plan

Import [Online Check](../examples/online-check.zip), run HTTPS while access
is off, then turn access on and test a CORS-enabled HTTPS endpoint. Revoke
permission and test again. A failed HTTPS test is not necessarily the runner:
check internet, service availability, certificate and CORS. Optionally test
a WSS echo endpoint you control. No default WSS service is used.

On two phones test first on a private network using the relay, then with
one phone on mobile data or a separate network. Confirm matching pack
validation, remote moves, rejection of altered invitation, guest reconnect,
guest leave and host closure. Finally disable game internet access and verify
native LAN, online rooms, offline gameplay, saves, file export and packs.
