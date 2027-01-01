## Cloudflare signaling · v0.11.1 preview

[Deploy the included Worker](../cloudflare/README.md) once for encrypted Trusted Friends signaling. The Python server remains optional. Set the Android build property `ugrSignalUrl` to prefill your HTTPS origin. No hosted endpoint or credentials are bundled.

# Trusted friends · v0.11.0 preview

Pair once per friend. Both people need v0.11.0, the identical multiplayer ZIP
and matching enabled packs. The pairing works across your compatible games.
Each game gets a fresh WebRTC session with consent on both phones. Only one
friend per session is supported here. Manual WebRTC, LAN and TLS rooms remain
separate options. The creator of the pairing hosts the game.

## One-time service setup

Run one instance on an always-available machine with a public DNS name,
Python 3.10+ and an HTTPS reverse proxy. No service has been deployed for you.
Your laptop can stay off if another machine runs the service. The v0.9 TCP
game relay does not provide this endpoint.

From the project root run `python signal/server.py`. It listens only on
127.0.0.1 port 8787. Keep it running using your usual service supervisor.
For example, a Caddy site on the same machine can use this configuration
after replacing the domain with your own and configuring DNS and HTTPS.

    friends.example.org {
        reverse_proxy 127.0.0.1:8787
    }

Expose HTTPS only. Use a publicly trusted certificate. Do not enable caching
or request logging. Preserve Content-Length on GET responses. Limit rates and
concurrent requests at the proxy. This minimalist personal-use service has
no accounts, no write authentication and no protection against a determined
denial of service. Keep its origin private where possible. No public deployment
or third-party hosting was authorized or performed. Run
`python signal/test_server.py` to test local mailbox behavior.

## Pair and play

1. On the first phone open a multiplayer game → Rooms → Trusted friends →
   Create pairing. Enter a local nickname and the HTTPS origin, for example
   https://friends.example.org with no path. Save the displayed verification
   ID for comparison. Save friend and share the UGRF1 token once through a
   verified encrypted channel. The token cannot be redisplayed after closing.
2. On the second phone open Rooms → Trusted friends → Import pairing. Enter
   a nickname, paste the token and check the server and verification ID with
   the sender over an independent trusted channel before saving. Use one
   token per friend. Never publish or reuse a token. Delete shared copies.
3. Each time, both open the same game → Rooms → Trusted friends → select the
   friend → Connect. Stay in the game. Allow up to 150 seconds for signaling.
   No game internet grant is needed. No background invitations or persistent
   sockets. After disconnection both select Connect again.
4. To remove trust select the name and Forget. Remove on both phones and
   generate a fresh token after compromise, reinstall or device replacement.
   Removing a pairing cannot erase a copy of the token held elsewhere.

## Privacy and limits

A pairing token contains a random 256-bit shared secret. The app imports it
into Android Keystore. Both peers know the same secret. This authenticates
possession of the token, not a unique device identity. A stolen token allows
impersonation and decryption of previously recorded signaling. No forward
secrecy for the signaling envelopes. Names and service URLs are local settings.

The client uses AES-GCM with provider-generated IVs, binding the server, pair,
game/pack fingerprint and signaling slot as authenticated data. A fresh guest
challenge selects the offer slot and a fresh host ticket selects the answer
slot. WebRTC handles encryption between the two peers. The service stores
opaque messages in memory for 90 seconds after each write, with periodic
cleanup. The operator can observe IPs, stable mailbox identifiers, timing and
sizes, block or replay traffic, or keep records. Direct peers and the default
Google STUN service may see IPs. The imported app receives its own game
messages and may transmit data if granted internet access. Use trusted apps.

The automatic path uses default STUN only. Some networks require TURN.
Use manual WebRTC with your TURN settings in that case. There is no automatic
downgrade to the separate TLS game relay. This design has not had a security
audit or two-phone validation. Test on two devices with the sample Tic Tac
Toe ZIP, close and reopen, repeat in another game, try different packages,
forget and re-pair, and test a service outage before relying on it.
