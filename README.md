# 🚀 LiveVA | v26.0.6 (Fabric 26.2 & 26.3)

**LiveVA** is a lightweight, lag-free, client-side Fabric mod designed to elevate your multiplayer experience on Hypixel SkyBlock. Featuring a brand-new Next-Gen Bento Studio GUI (`/va`), `Ctrl+K` Spotlight search, free 3D Cosmetics with particle auras & animated gradient/shadow text, smart Party Finder tools, a one-shot Price-Alert Watchdog, Custom Sound Alerts, and a drag-and-drop HUD Editor.

*Note: This mod solely provides client-side visual/audio utilities and chat-command helpers. It strictly adheres to server rules and does NOT automate player movement, combat, or inventory management. Private backend endpoints and external web API requests are omitted from this public source repository.*

---

## 🌟 Feature List

### 🎛️ Next-Gen Studio GUI (`/va` or `Right Shift`) & Drag-and-Drop HUD Editor (`/va hud`)
Manage every setting from a fast, modern, glassmorphic Bento dashboard — no config file editing required!
* **3-Level Bento Layout:** Collapsible animated icon-rail sidebar (`«` / `»`) with live category count badges, horizontal sub-tab filter chips, and **2-column Bento mini-tiles** for ~65% less scrolling. Classic card layout remains available via `/va old` or `/va card`.
* **`Ctrl+K` Spotlight Command Palette:** Fuzzy-search any setting, `!command`, cosmetic, or preset — press `Enter` to jump & neon-pulse highlight its card, or click `ON`/`OFF` to toggle in place.
* **Sticky Live 3D Cosmetics Dock:** The Cosmetics tab keeps a mouse-following 3D player doll, orbiting aura preview, and live animated Name/Shadow/Badge preview pinned on the right while you scroll and tweak (`FLIP`, `1.0x`, `COPY LV1`, `IMPORT`, `SYNC`).
* **1-Click Preset Profiles:** Switch instantly between **Dungeon Grinder**, **Chill SkyBlock**, and **Minimal Clean** setups.
* **Visual Theme & Typography Hub (`⚙`):** **8 LiveVA color themes** with **live hover preview** (*LiveVA Aqua, Neon Mint, Amethyst, Sunset Amber, Rose Quartz, Arctic Blue, Obsidian, Solar Lime*), **5 selectable fonts** (*Inter, Montserrat, Rajdhani, Minecraft, Uniform*), Bold UI Text, glass opacity, UI scale, spring-overshoot toggles, subtle UI click sounds, pulsing `NEW` badges, chat sample tooltips, and a 3-step first-open tour.
* **Drag-and-Drop HUD Editor (`/va hud`):** Visually drag, resize (scroll `60%–200%`), center-snap, and toggle modular on-screen widgets:
  * *Downtime (`!dt`) Queue*
  * *Dungeon RNG & Profit Alert*
  * *Price Watchdog Alert* (one-shot alert overlay)

### ⌨️ Dedicated Commands Matrix (`Commands` Tab)
Toggle bot command channels in a single click using compact **`[ON] [P] [G] [Pub] [DM]`** pill rows (plus a Master 1-click row for all commands):
* **SkyBlock & Dungeon Stats:** `!cata`, `!pb` (`F7`/`M5`/`M6`/`M7` S+ PBs), `?power` / `!power`, `!rtca` / `!maxclass`.
* **Economy & Utility:** `!nw` / `!networth`, `!price` / `!bz`, `!coins` / `!purse`, `!bank`, `!math`, `!who`, `!help`.

### ✨ Free 3D Cosmetics, Particle Auras & Zero-Lag Text Engine
Customize your look with **0 FPS drop** (powered by single-pass Aho-Corasick matching + 40ms animation caching):
* **3D Visual Layers:** Toggleable **Halo** (presets + custom `#HEX`), **Dragon Wings** (adjustable scale), **3D Particle Auras** (`Orbit Ring`, `Flame Halo`, `Enchant Crown`, `Hearts`, `Dragon Portal`, `Cherry Petals`, `Snowfall`), and **Player Body Scale / Flip** (`0.30x` to `2.20x`).
* **1-Click `LV1-...` Share / Import Codes:** Copy your exact cosmetic preset to clipboard or import a friend's style instantly.
* **Animated Name & Shadow Gradients:** Presets or custom multi-stop gradients (e.g. `anim:#00FFFF:#FFAA00:#00FFFF`) and independent custom **Text Shadow Colors** (or `No Shadow` / `Auto`), **Bold**, **Italic**, **Tab/NameTag Badges**, and optional **Hypixel Rank Hiding**.
* **Self-Only Custom Alias & Local Player Nicknames:** Change your own alias (`/va cosmetics text <&bName>`) or rename **any** player locally (`/va nick <player> <&bAlias>`) — 100% client-side and visible only to you.

### 🔔 One-Shot Price-Alert Watchdog (`/va watch` & Visual Builder)
* Watch Bazaar or AH items with shorthand coin amounts (`250m`, `8.2m`, `1.2b`) directly inside **Slayer & Brand ➔ Price Watch** or via `/va watch <item> < <price>`.
* Fires **once** on the movable **`/va hud` Price Watch Alert** overlay with chime + chat confirmation, then **auto-removes** the watch rule so it never spams.

### 🤝 Smart Party Finder, Whitelist Studio & `!dt` Tracker
* **Smart PF Join Card:** Clickable **`[PV]`**, **`[KICK]`**, and **`[MSG]`** buttons plus Cata/SPR/MP/PB stats when players join Party Finder.
* **Visual Whitelist Studio (`Party & Text ➔ Whitelist`):** Add/remove trusted friends with 1 click for Auto-Accept Party and **Trusted Friend Party Commands** (`!warp`, `!pt`, `!allinv`, `!f1-f7`, `!m1-m7`).
* **Party `!dt` / `!downtime` Tracker:** Detects `!dt` requests in Party Chat and alerts at run end with Title, sound, HUD banner, and Party reminder.
* **Smart `!p` Routing & AFK Auto-Reply:** Independent Party/Guild/Public/DM controls with built-in anti-spam cooldowns.

### 🎲 RNG Auto-Flex & Chest Profit Scanner
* **Dungeon Chest Scanner:** Scans Obsidian & Bedrock chests for high-value RNG drops (Necron's Handle, Scrolls, Master Stars, etc.), displaying clean local profit/loss breakdowns and optional Party/Guild/Public flex alerts.
* **Slayer & Boss Auto-Flex:** Detects `RARE DROP`, `CRAZY RARE DROP`, and `INSANE DROP` with clickable `[ALL]`, `[PARTY]`, and `[GUILD]` buttons.

### 🎵 Custom Audio Alerts (`.wav`, `.ogg`)
* Manage everything visually in **`/va` ➔ Sounds** with pixel-centered vector controls (`Play`, `−`, `+`, `✕`, `Refresh`, `<`, `>`), folder audio picker, 1-click **`OPEN`** button, 5 match conditions (*Contains, Exact Match, Prefix + Text, Text + Suffix, Prefix + Text + Suffix*), per-rule & master volume controls, and instant preview playback.
* Place `.wav` or `.ogg` files inside `.minecraft/config/liveva_sounds/` (100% built-in, zero external dependencies).

### 🧩 Addons & Feedback Studio
* Built-in `LiveVaAddon` API with automatic Fabric entrypoint discovery inside the **Addons** tab.
* Includes an in-game **Report / Addon Request** UI (`Addons ➔ Report`) — remote submission is omitted from this public source build.

---

## ⚙️ Commands Guide

**GUI & HUD:**
* `/va` *(or `Right Shift` / `/va new`)* — Open the Next-Gen Bento Studio GUI.
* `/va old` *(or `/va card`)* — Open the classic single-pane Card GUI.
* `/va hud` — Open the Drag-and-Drop HUD Editor (*Downtime, RNG & Profit, Price Watch Alert*).
* `/va watch <item> <|> <price>` — Manage one-shot Price Watchdog alerts.
* `/va dt [clear|<reason>]` — Queue or clear a Party Downtime alert.
* `/va help` — View all commands in-game.

**Cosmetics & Local Nicknames:**
* `/va cosmetics text <&bName|off>` — Self-only custom alias.
* `/va nick <player> <&bAlias|off>` | `list` | `remove <player>` | `clear` — Client-side player nicknames.
* `/va cosmetics namecolor <preset|anim:#HEX1:#HEX2|#HEX|off>` — Static or animated gradient name color.
* `/va cosmetics shadow <preset|none|auto|#HEX|anim:#HEX1:#HEX2>` — Custom drop-shadow color/gradient.
* `/va cosmetics badge <&6VIP|off>` | `halo <color|#HEX|off>` | `wings <scale|off>` | `aura <type|off>` | `size <0.3-2.2|flip|reset>`
* `/va cosmetics bold [on|off]` | `italic [on|off]` | `hiderank [on|off]` | `hideallranks [on|off]`

**Whitelist, Sounds & Templates:**
* `/va add <player>` | `/va remove <player>` | `/va list` — Manage trusted friends (click `[✖]` to remove).
* `/va addsound "<trigger>" <file.wav|ogg>` | `/va listsounds` — Manage custom audio alerts.
* `/va setwelcome <msg>` | `/va setboom <msg>` | `/va setwho <msg>` | `/va who` | `/va setafk <msg>` | `/va info`

---

## 📥 Installation & Requirements

1. **Minecraft Version:** `26.2` or `26.3` (separate release JARs provided)
2. **Mod Loader:** [Fabric Loader](https://fabricmc.net/) (`0.19.5+`)
3. **Dependencies:** [Fabric API](https://modrinth.com/mod/fabric-api) (`0.161.0+26.2` for 26.2 / `0.163.0+26.3` for 26.3)
4. **Java:** Java 25
5. Download the matching `liveva-26.0.6-mc26.3.jar` or `liveva-26.0.6-mc26.2.jar` and drop it into `.minecraft/mods`.

---
*Also searched as: LiveVA, Liva, LiveVA Mod, Hypixel SkyBlock QoL.*
