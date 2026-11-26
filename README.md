# gMate-Bridge

gMate-Bridge is the paper/spigot server plugin made to work with the gMate client mod and companion app. without this plugin, the client mod cant read live server data or show proper per-smp stats.

> **Disclaimer:** **i am not a professional coder, and i have used a good amount of AI (Google Gemini) in my projects to help write and fix the code.** this is just a hobby project shared under the MIT license "as is" with no warranties, so **use it at your own risk.**
>
> unofficial minecraft plugin. not approved by or associated with Mojang or Microsoft.

## what this plugin does

- **per-smp stats and economy sync:** reads real player stats and economy balance from the server and syncs them per server ID. no dummy or hardcoded stats.
- **chest GUI lobby menus:** clean glass pane styled chest menus for lobby navigation and quick server actions.
- **session and bridge handling:** helps verify active player sessions and keeps client mod / companion app in sync with the server state.
- **minigames hub (work in progress):** planning to add built-in 1v1, 2v2, 4v4 and hide and seek matchmaking with reusable arena worlds.

## how it works

when a player joins your paper or spigot server, gMate-Bridge listens to join, quit, and gameplay events and collects their real server stats and balance. it tags that data with the server ID from `config.yml` and syncs it asynchronously so it doesnt lag the main server tick loop.

for menus, it opens custom inventory GUIs using clean glass pane borders and runs the linked server actions when players click items.

## setup

1. download the latest `.jar` from **Releases**.
2. put it inside your server's `plugins/` folder and restart the server once so `config.yml` generates.
3. edit `plugins/gMate-Bridge/config.yml` with your own server ID and backend settings, then restart again.

more setup notes and architecture info are in the **Wiki** tab.

## license

released under the MIT License, check [LICENSE](LICENSE) file.

## upcoming features (planned)

things we have planned for upcoming updates:
- **mini games hub:** built-in 1v1, 2v2, 4v4 and hide and seek modes with squad matchmaking.
- **partner server hosting:** option to run matches across partner servers cleanly.
- **world recycling system:** multiverse-style reusable arena worlds + `max-active-matches` config limit so server ram doesnt blow up.
- **bedrock companion fix:** auto-login on `/gmate link` (no double login needed for bedrock) and real working in-game voice/session controls.
