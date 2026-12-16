# 🚀 LiveVA | v26.0.5 (Fabric 26.2 & 26.3)

**LiveVA** is a lightweight, lag-free, client-side Fabric mod designed to elevate your multiplayer experience on Hypixel Skyblock. From 3D Cosmetics and animated gradient names to party automation, RNG auto-flexing, Custom Sound Alerts, and a sleek in-game Card GUI — LiveVA keeps everything fast, clean, and effortless.

*Note: This mod solely provides client-side visual/audio utilities and chat-command helpers. It strictly adheres to server rules and does NOT automate player movement, combat, or inventory management. Private backend endpoints and external web API requests are omitted from this public source repository.*

---

## 🌟 The Ultimate Feature List

### 🎛️ Modern In-Game Card GUI (`/va` or `Right Shift`) & Drag-and-Drop HUD Editor (`/va hud`)
Manage every setting without ever touching a config file!
* **Sleek Card Interface:** Ultra-smooth SDF anti-aliased rounded cards, **8 original LiveVA color themes** (Default: *Arctic Blue*, plus *LiveVA Aqua, Neon Mint, Amethyst, Sunset Amber, Rose Quartz, Obsidian, Solar Lime*), **5 selectable fonts** (Default: *Uniform*, plus *Inter, Montserrat, Rajdhani, Minecraft*), Bold UI Text toggle (Default: ON), per-tab scroll memory, right-click `Restore Default`, Live 3D Cosmetics Doll preview, and a built-in Visual Hub.
* **Drag-and-Drop HUD Editor (`/va hud`):** Visually drag, resize (scroll `60%–200%`), center-snap, and toggle modular on-screen widgets (*Downtime `!dt` Queue* & *Dungeon RNG & Profit Alert*).
* **Categorized Tabs:** *General, Party & Text, Sounds, Dungeons, Slayer & Brand, Cosmetics, Addons*.
* **Instant Auto-Save:** Every toggle and input is saved automatically to your local config.

### ✨ Free 3D Cosmetics & Zero-Lag Text Engine (NEW)
Customize your look with **0 FPS drop** (powered by single-pass Aho-Corasick matching + 40ms animation caching):
* **3D Visual Layers:** Toggleable **Halo** (presets + custom `#HEX` color), **Wings** (adjustable scale), and **Player Body Scale / Flip** (`0.30x` to `2.20x`).
* **Animated & Static Name Gradients:** Style your name with presets or custom flowing gradients like `anim:#00FFFF:#FFAA00:#00FFFF`, plus **Bold**, **Italic**, **Tab/NameTag Badges** (`&` color codes), and optional **Hypixel Rank Hiding**.
* **Self-Only Custom Alias:** Change how your own name appears across Chat, Tab List, and NameTags (`/va cosmetics text <&bName>`) — strictly visible only to you.
* **Local Player Nicknames (NEW):** Rename **any** player locally with `/va nick <player> <&bAlias>` (supports `&` color codes & tab-completion) — 100% client-side and visible only to you!

### 🧩 LiveVA Addon Auto-Detection (NEW)
* Built-in `LiveVaAddon` API plus automatic Fabric mod-ID detection so installed LiveVA addons appear right inside the **Addons** tab with instant toggle support.

### 🎲 RNG Auto-Flex Engine
Never miss a chance to flex your insane luck! LiveVA intelligently tracks your high-value drops without any extra effort on your part.
* **Smart Loot Scanner:** Scans Obsidian and Bedrock chests for high-value RNG drops (like Necron's Handle, Shadow Warp, or Master Stars), triggering an on-screen Title Alert and optional Party/Guild announcement.
* **Slayer & Boss Auto-Flex:** Detects `RARE DROP`, `CRAZY RARE DROP`, and `INSANE DROP` messages in chat and auto-flexes them for you.
* **VIP Chat Actions ("Click-to-Flex"):** Generates private clickable **`[ALL]`**, **`[PARTY]`**, and **`[GUILD]`** buttons whenever you drop something rare.

### 🖱️ 1-Click Ghost UI
Managing your lists right inside chat is faster than ever.
* Type `/va list` or `/va listsounds` to view your active whitelist or sound triggers.
* Every entry features a clickable red **`[✖]`** button to remove it instantly — no extra typing required.

### 🤝 Smart Party & Guild Utilities
* **Whitelist Auto-Accept:** Add trusted friends to your whitelist to automatically accept their party invites.
* **Smart `!p` Routing:** Automatically invite players who type `!p` in chat, with independent toggles for Public Lobbies, Guild Chat, and Private Messages.
* **AFK Auto-Reply:** Going AFK? Enable AFK mode to automatically reply to `!p` requests (includes a built-in anti-spam cooldown).

### 🤖 Dynamic Chat Bots & Party Finder `!dt` Alert
* **Party `!dt` / `!downtime` Tracker (NEW):** Automatically detects `!dt` requests in Party Chat and triggers a Title Alert, sound, HUD banner, and `Player ----> DOWNTIME REQUESTED!` party reminder at the end of the dungeon run.
* **Auto-Welcome:** Greets new players joining your party/dungeon automatically (`{player}` placeholder supported).
* **Dynamic Roast Bot (Auto-BOOM):** Roasts party members when they die in dungeons (safely ignores disconnects, ghosts, and your own deaths).
* **Upgraded In-Game Math Engine:** Supports `!math` with `x`/`×`/`÷`, SkyBlock suffixes (`k`, `m`, `b`, `t`, `s` stacks), `%` / `% of`, factorials (`!`), `sqrt`/`cbrt`/`log`/`ln`/`pi`/`e`, full degree trig (`sin`, `cos`, `tan`, `sec`, `cosec`, `cot` — even shorthand like `sin30` and exact `Undefined` handling), and clean comma/scientific formatting.
* **Full Hypixel Emblem Support:** Seamlessly handles Crimson Isle faction icons (`ቾ`, `⚒`), Ironman/Bingo icons (`♲`, `Ⓑ`), and Guild tags across all chat commands.
* **`!who` Auto-Reply:** Customizable quick reply triggered via `!who`.

### 🎵 Custom Audio Alerts (`.wav`, `.ogg`)
Never miss an important message or rare drop, even when tabbed out!
* Manage everything visually inside **`/va` ➔ Sounds**: clickable folder audio picker, 1-click **`OPEN`** folder button, 5 match conditions (*Contains, Exact Match, Prefix + Text, Text + Suffix, Prefix + Text + Suffix*), per-rule & master volume controls, and instant non-overlapping preview playback.
* Supports **`.wav`** and **`.ogg`** files inside `.minecraft/config/liveva_sounds/` (100% built-in, zero external dependencies).

---

## ⚙️ Commands Guide

Type **`/va help`** or **`/va cosmetics help`** in-game for the full formatted list!

**GUI & HUD Commands:**
* `/va` *(or `Right Shift`)* - Open the LiveVA Config GUI (8 Themes & 5 Fonts).
* `/va hud` - Open the Drag-and-Drop HUD Editor.
* `/va dt [clear|<reason>]` - Queue or clear a Party Downtime alert.
* `/va update` - Check version status.

**Cosmetics & Local Nickname Commands:**
* `/va cosmetics text <&bName|off>` - Set a self-only custom alias (visible only to you).
* `/va nick <player> <&bAlias|off>` - Set a client-side local nickname for **any** player (visible only to you).
* `/va nick list` | `/va nick remove <player>` | `/va nick clear` - Manage local player nicknames.
* `/va cosmetics namecolor <preset|anim:#HEX1:#HEX2|#HEX|off>` - Set static or animated gradient name color.
* `/va cosmetics anim [on|off]` - Toggle flowing gradient animation.
* `/va cosmetics bold [on|off]` | `italic [on|off]` - Toggle bold or italic name styling.
* `/va cosmetics hiderank [on|off]` | `hideallranks [on|off]` - Hide Hypixel rank tags.
* `/va cosmetics badge <&6VIP|off>` | `halo <color|#HEX|off>` | `wings <scale|off>` | `size <0.3-2.2|flip|reset>`

**Whitelist & Sound Commands:**
* `/va add <player_name>` - Add a player to your auto-accept whitelist.
* `/va list` - Display everyone on your whitelist (Click `[✖]` to remove).
* `/va addsound "<text_trigger>" <file.wav|ogg>` - Bind a `.wav` or `.ogg` sound to chat text.
* `/va listsounds` - View all active sound triggers (Click `[✖]` to remove).

**Custom Message Commands:**
* `/va setwelcome <custom_message>` - Set your party join message (`{player}` supported).
* `/va setboom <custom_message>` - Set your dungeon death roast message (`{player}` supported).
* `/va setwho <custom_message>` | `/va who` - Configure or toggle `!who` auto-reply.
* `/va setafk <custom_message>` - Set your AFK auto-reply message.
* `/va info` - View your currently active custom messages.

---

## 📥 Installation & Requirements

1. **Minecraft Version:** `26.2` or `26.3` (separate release JARs provided)
2. **Mod Loader:** [Fabric Loader](https://fabricmc.net/) (`0.19.5+`)
3. **Dependencies:** [Fabric API](https://modrinth.com/mod/fabric-api) (`0.161.0+26.2` for 26.2 / `0.163.0+26.3` for 26.3)
4. **Java:** Java 25
5. Download the latest `liveva-26.0.5.jar`.
6. Drop the `.jar` file into your `.minecraft/mods` folder and launch the game!

---
*Developed by LiveBhai (also searched as LiveVA, Liva, LiveBhai Mod, Hypixel SkyBlock QoL)*
