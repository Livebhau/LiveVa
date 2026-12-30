## 🚀LiveVA — v26.0.6 (Fabric 26.2 & 26.3)

A light client-side Hypixel SkyBlock mod for dungeon runs, party chat, drop alerts, sound alerts, and free 3D cosmetics. No movement, combat, or inventory automation.

## Features

**GUI & HUD**
- **`/va` (or `Right Shift`)** — New bento menu with side icons, sub-tabs, 2-column toggles, and **`Ctrl+K`** search. Use `/va old` for the old menu.
- **Presets & Looks** — 1-click presets (*Dungeon Grinder, Chill, Minimal*), 8 themes (hover to preview), 5 fonts, and click sounds.
- **`/va hud`** — Drag, scroll to resize, and right-click to toggle the *`!dt`*, *RNG/Profit*, and *Price Watch* boxes.

**Commands Tab**
- Flip every bot command per chat with `[ON] [P] [G] [Pub] [DM]` pills:
  `!cata`, `!pb`, `?power`, `!rtca`, `!nw`, `!price`, `!coins`, `!bank`, `!math`, `!who`, `!help`

**Free 3D Cosmetics**
- **3D Preview Dock** stays on the right while you scroll and edit.
- Halo, Wings, Body Scale/Flip (`0.30x–2.20x`), and Particle Auras.
- Share or load looks with `LV1-...` codes.
- Static/moving name & shadow colors, Bold, Italic, badges, and rank hiding.
- Local-only aliases: `/va cosmetics text <name>` and `/va nick <player> <alias>`.

**Dungeons, Party & Watchdog**
- **PF Join Card** — Cata, SPR, MP, and PB with `[PV]` `[KICK]` `[MSG]` buttons.
- **`!dt` Alert** — Reminds the party at run end so nobody requeues by mistake.
- **Whitelist Studio** — Auto-accept friends and let them run `!warp`, `!pt`, `!allinv`, `!f1-f7`, `!m1-m7`.
- **Price Watch (`/va watch`)** — Checks BZ/AH prices, alerts **once** on HUD + sound, then removes itself.
- **Drop Flex** — Chest profit/loss scan and rare drop `[ALL]` `[PARTY]` `[GUILD]` buttons.
- **Chat Bots** — Auto-welcome, death roast, `!who`, AFK reply, and `!math`.

**Sounds & Addons**
- Drop `.wav` or `.ogg` files in `config/liveva_sounds/` (use the `OPEN` button in Sounds).
- Supports `LiveVaAddon` addons and in-game bug reports (`Addons → Report`).

## Commands

- `/va` / `Right Shift` — Open GUI (`/va old` for classic)
- `/va hud` — Edit HUD layout
- `/va watch <item> <|> <price>` — Add a 1-time price alert
- `/va dt [clear|<reason>]` — Queue or clear `!dt`
- `/va web` / `/va cosmetics preview` — Open web page or 3D preview
- `/va add` / `remove` / `list` — Manage whitelist
- `/va nick <player> <alias|off>` — Local nickname
- `/va addsound` / `listsounds` — Manage sound alerts
- `/va setwelcome` / `setboom` / `setwho` / `setafk` / `info`
- `/va update` / `/va help`

## Install

- **MC:** `26.2` or `26.3` (pick the matching JAR)
- **Loader:** Fabric `0.19.5+`
- **Needs:** [Fabric API](https://modrinth.com/mod/fabric-api) & Java 25
- Drop the JAR into `.minecraft/mods`.

*Made by LiveBhai.*
