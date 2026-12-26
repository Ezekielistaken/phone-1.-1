# Phone Mod (Fabric, Minecraft 1.21.11)

**Status: Stage 1 builds. Stages 2-3 are new; the server passes `npm test`, the mod side is not yet built or tested.**

## Build and install
Push to GitHub and download the jar from the Actions tab (the workflow uses Java 25),
then put it and Fabric API in `mods`.

## Server
Local test (Node 18+): `cd server && npm install`, then `DEV_AUTH=1 npm start`
(PowerShell: `$env:DEV_AUTH=1; npm start`). Dev login trusts any name and listens on this PC only.
The default address in the mod is `ws://localhost:8765`.

For friends: run `npm start` (no DEV_AUTH) on an always-on host, behind HTTPS (for example
the Caddy reverse proxy), and have everyone enter `wss://your-domain` in Settings.
Keep `data.json` on persistent storage. Messages to offline players are stored there unencrypted.

## Planned architecture (Stages 2-6)
- Client mod <-> own backend over TLS WebSocket; no Minecraft server packets.
- Login: the client joins a one-time server ID through Mojang's session service and the
  backend verifies it with `hasJoined`, so accounts are keyed by UUID. The access token
  never goes to our backend.
- Backend: one server process plus a database (SQLite for testing, PostgreSQL in production).
- Voice: Opus audio. WebRTC needs a native library per OS plus a TURN server (coturn).
- Character video: send pose, skin and equipment data and render it live on the receiver.
  Much lighter than video, but the surroundings are not shown.

## Limitations
- Webcam needs native libraries. The OS or launcher may block camera/microphone access.
- Cross-server features need the backend hosted somewhere public.
- While the phone is open the game keeps running, but the mouse and keys control the phone.

## Done
Phone, animations, settings, contacts, friend requests, online/busy status, direct and group
chats, typing indicator, unread counts, local history, pop-up notifications, blocking, reconnection.

## Remaining
3D phone in hand, first-person view, skins as profile pictures, clickable notifications,
per-type notification toggles, voice calls and recent calls, webcam and character video.
