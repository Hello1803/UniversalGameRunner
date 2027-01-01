# Deploy Trusted Friends on Cloudflare

One person deploys once. Use a Cloudflare account and Node.js 22+ (tested locally with 24). The direct WebRTC path needs no laptop after deployment. No Python service is required for this option.

## Windows PowerShell

Start inside the extracted project beside gradlew.bat.

```powershell
Set-Location .\cloudflare
npm.cmd ci
npx.cmd wrangler login
npx.cmd wrangler deploy
Set-Location ..
```

Approve the browser login and complete any Cloudflare account or workers.dev subdomain setup. If you already have a Worker named ugr-friends, choose another name in wrangler.toml before deploying to avoid replacing it. Use the production HTTPS URL printed by deploy. Opening its root in a browser returns 404 by design. Keep Cloudflare tokens and login information out of the project.

To preset the service for new pairings, run these commands from the project root. Paste just the HTTPS origin when prompted.

```powershell
. .\setup-env.ps1
$SignalOrigin = Read-Host "Worker HTTPS origin"
.\gradlew.bat assembleDebug "-PugrSignalUrl=$SignalOrigin"
```

For a permanent build default add a line such as `ugrSignalUrl=https://ugr-friends.YOUR-SUBDOMAIN.workers.dev` to your personal Gradle user settings at `%USERPROFILE%\.gradle\gradle.properties`, replacing the example. The service URL is visible in the APK. Never include a secret there. Without a preset, paste the URL when creating the first pairing. A previously saved origin takes priority and is editable. Existing pairings remain bound to their old URL. Create a new pairing once if moving to a different service.

## Play

Install the same updated APK on both phones using your previous signing key. Open identical multiplayer ZIPs with matching packs. In Rooms → Trusted friends, one person creates a pairing, saves it and sends the token privately once. The other imports it. Verify the displayed verification ID with each other over an independent trusted channel. See [pairing instructions](../signal/README.md) for details. Both select their friend and tap Connect each time. The creator is the host. Only one friend per automatic session is supported. Manual WebRTC with TURN remains available for restrictive networks.

## Operation and limitations

The Worker uses one SQLite-backed Durable Object. PUT and GET use the v0.11 mailbox protocol. It accepts opaque 28–40,000 byte packets, caps live slots at 512, and disables response caching. Each write refreshes expiry. GET stops returning data after 90 seconds. An alarm removes expired rows asynchronously. This is a logical expiry, with no promise of immediate physical deletion from provider backups or recovery systems.

Pairing secrets never belong in Cloudflare or GitHub. The service receives encrypted connection descriptions and sees metadata including IP addresses, mailbox identifiers, packet sizes and timing. Anyone who obtains a pairing token can impersonate a peer. Protect both devices. No anonymity or independent security audit is claimed.

The endpoint has no account login or server-side write authentication. Random mailbox names limit discovery, but arbitrary clients could exhaust quota, fill slots or disrupt service. Keep usage small, monitor requests and configure appropriate rate limits before wider distribution. The Workers Free plan has quotas. No paid plan is required by this code. Gameplay is sent via WebRTC. This service cannot provide TURN or replace the v0.9 gameplay relay.

## Local testing

From cloudflare run `npm.cmd ci`, then `npx.cmd wrangler dev --local --port 8788`. In a second terminal in the same directory run `node test.mjs --expiry`. The test uses synthetic packets and takes about 92 seconds. Use a separate local instance for testing. The Android client requires HTTPS. Test actual devices across networks after deployment.
