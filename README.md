# AlgoMC: geopolitics server (Milestone 1)

Server-side Fabric mods for an original, medieval geopolitics server inspired by the Civ genre.
Players join with a plain vanilla client. Design source: `design/design-doc.md` in the project files (v0.8).

**Platform:** Minecraft **26.4**, Fabric Loader 0.20.1, Fabric API 0.169.4, Polymer 0.19.0 (the newest
Minecraft version both Fabric and Polymer support as of December 2026). Java **25** is required.

## Run it (Windows)

1. Download this repository (green **Code** button > **Download ZIP**, then unzip) or clone it.
2. Open the `server` folder and double-click **`start.bat`**.
   - If Java 25 is missing it offers to install it with winget (or get *Eclipse Temurin 25 JDK* from adoptium.net).
   - It asks you to accept the Minecraft EULA once.
   - The first start downloads Minecraft itself (about a minute).
3. When the window says `Done`, join from this PC at `localhost`.
4. Type `op YourName` in the server window to make yourself an admin. Type `stop` to shut down safely.
5. To type commands from a separate, tidy window, double-click **`console.bat`** while the server runs
   (e.g. `whitelist add Name`, `whitelist off`, `op Name`, `list`, `algomc reload`). `exit` closes only the console.

### Joining from the laptop on the same network

- Double-click **`show-lan-address.bat`** on the server PC. It prints something like `192.168.1.20:25565`.
- On the laptop: Multiplayer > Add Server > that address.
- If the laptop can't connect, Windows Firewall is usually the cause: allow Java when Windows asks on the
  first start, or right-click **`allow-firewall.bat`** > *Run as administrator*.
- `online-mode=true` in `server.properties` means both players need their own Minecraft account. If the laptop
  uses the same account as the PC, only one of you can be online at a time.

### Changing settings

Every tunable number lives in `server/config/algomc/*.json` (created on the first start):
`order.json`, `reinforcement.json`, `chat.json`, `combat.json`, `worldrules.json`.
Edit a file and run **`/algomc reload`** in game (as op) or `algomc reload` in the server window. Stack sizes are
the one exception: they need a restart.

## What's in Milestone 1

Six mods, each with its rules as plain Java (`logic` packages, no Minecraft types) kept apart from the Fabric
hooks (`fabric` and `mixin` packages), so a later port to another platform only rewrites the hooks.

| Mod | What it does |
|---|---|
| `algomc-core` | Config files with live reload, data storage, `/algomc reload`, shared events |
| `algomc-order` (Order) | Groups, ranks, permissions, hierarchy, alliances, `/group` menu |
| `algomc-reinforcement` | Reinforcement, `/build`, locked containers, hopper rules, decay |
| `algomc-globalnet` (GlobalNet) | Chat channels and muting |
| `algomc-combat` | Combat tag, logout copies, `/logout` |
| `algomc-worldrules` | Vanilla rule changes, random spawn, round world border |

### Order (groups)
- Everyone gets a **personal group** named after them on first join. It's the default for reinforcing.
- **`/group`** opens the menu: your groups, members, invites, permissions, sub-groups, alliances, rename, leave, delete.
- Ranks: **Owner > Admin > Mod > Member**. Each permission can be toggled per rank in the menu. Owners always have everything.
- **Hierarchy:** a group can sit inside another (towns in a nation). Mods and above of a parent group act in sub-groups
  (a parent's Owner counts as Admin); plain members of the parent get nothing there.
- **Alliances** are declared per side and are mutual once both declare. They grant no permissions.
- No public groups. Commands mirror the menu for typing names: `/group create|invite|accept|decline|leave|kick|rank|transfer|rename|delete|info|list|subgroup|ally|unally`.

### Reinforcement
- **Manual:** hold a material, **sneak and punch** a block. Same material on a damaged block repairs it to full and restarts maturing.
- **`/build material <stone|copper|iron|diamond|netherite_scrap|...>`** picks the material (required first).
- **`/build`** (or `/build enable|disable`) toggles build mode: every block you place is reinforced.
- **`/build hand enable`** with an empty hand: click placed blocks to select them (capped by how much material you carry), then **`/build hand confirm`**.
- `/build group <group>` picks which group you reinforce to; `/build bypass` toggles breaking your own blocks instantly; `/build info` toggles right-click info; `/build status`.
- Tiers: Stone 50 hits / 30 min, Copper 150 / 2 h, Iron 300 / 4 h, Diamond 1,000 / 8 h, Netherite scrap 2,000 / 24 h.
  Nether only: Nether brick 50, Gold 500, Gilded blackstone 1,000.
- Reinforced chests, furnaces, barrels and other containers, and doors, trapdoors and fence gates, only open for permitted members.
  Double chests check both halves.
- Hoppers and hopper minecarts can't pull from a reinforced container unless the hopper is reinforced to the same group.
- Explosions take 4 points off each reinforced block they reach instead of breaking it. Pistons can't move reinforced blocks, fire can't burn them.
- **Inactivity decay:** when nobody in the group has been online for 60 days its blocks take 2x damage, +1x per further 30 days. Deleted groups' blocks take 4x.
- **Item return:** breaking your own block with bypass returns the material with a chance equal to its remaining health.

### Chat (GlobalNet)
- Channels: **Local** (128 blocks, default), **Global** (`/global` or `/g`), **group** (`/chat <group>` toggles), **Admin** (`/admin` or `/a`, ops), **Notices** (`/notice`, ops; can't be muted).
- One-off messages: `/g <msg>`, `/l <msg>`, `/chat <group> <msg>`.
- Anything said in Global or a group is also heard by everyone within 128 blocks as local chat, so group chat can be overheard.
- `/mute <global|local|admin|group>`, `/unmute ...`, `/mute` lists.

### Combat
- Any player-vs-player hit puts both players in combat for 30 s (shown on the action bar).
- Logging out in combat leaves a copy of your body for 3 minutes (30 s otherwise). Killing it drops your items and kills you when you return.
  Reconnecting while it's alive puts you back in its place with its health and potion effects.
- **`/logout`**: stand still for 10 s without being hurt to leave with no copy.

### World rules
- Enchants: Efficiency I-III (with vanilla III-V strength), Sharpness I-III, Protection types max II, Piercing and Impaling single level,
  **no Unbreaking or Mending** (they do nothing and can't be applied).
- Piercing crossbow arrows ignore 10% of armor; thrown Impaling tridents 10% (20% in water or rain); Impaling melee 10% in water or rain.
- Strength +1 damage per level, Weakness -1 per level. Fire Resistance stops burning; fire and lava still hurt at 50%.
- Harming arrows: 3 (I) or 4 (II) damage, dealt instead of the shot from a fully charged bow; 60% chance to fail from an undercharged bow.
  Arrows ignore invulnerability frames; arrows with the same effect within 1 s apply it once.
- Golden apples stack to 16. End crystals and respawn anchors stack to 1, can't be placed on reinforced blocks, and share a 15 s placing cooldown.
  TNT minecarts have a 30 s cooldown, at most 8 per 16x16 area and never two in one block. At most 32 primed TNT per 16x16x16. Entity cramming 8.
- Explosion damage to players and mobs: end crystals 1/6, respawn anchors 1/5, TNT minecarts 1/3, TNT full (set difficulty to hard).
- Gliders can't be boosted with rockets or riptide, can't be used while in combat, and getting shot while gliding blinds for 1.5 s.
- Thrown eggs never hatch. Each player can trigger one raid per 48 h.
- No nether portals, the End is closed, no ender chests or shulker boxes (can't be crafted, placed or opened).
- First join (and respawning with no bed) puts you at a random surface spot within the map, at least a chunk away from any
  reinforced block and never on someone else's spawn point. The overworld is a circle of radius 30,000; the Nether 20,000.

### Left for later milestones or open in the design
Bastions, city bastions, Blazing Conduit, snitches, plugs, the Discord bot, Banished/pearls, villagers, livestock, armor rework, chest shops, meteors.
TNT duplication fixes and endermen/wither block protection aren't in yet. Chat history isn't signed (vanilla chat reporting is off by design).

## Building from source

Needs Java 25. `build-mods.bat` (Windows) or `./gradlew build` builds everything and runs the unit tests;
the .bat also copies the jars into `server/mods`. `selftest/` is a development-only mod that runs in-game checks when the
server is started with `-Dalgomc.selftest=true`; it is never copied into `server/mods`.
