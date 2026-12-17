# AlgoMC: geopolitics server (Milestone 2)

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
| `algomc-banished` (Banished) | Prison pearls, Player Essence, the Nether prison (Milestone 2) |
| `algomc-shops` | Chest shops (Milestone 2) |

GlobalNet also has snitches and plugs since Milestone 2.

### Order (groups)
- Nobody gets a group automatically: make one with `/group create <name>`. Until you pick a group with `/ba <group>`, your reinforcements belong to a
  hidden private group that is only you (shown as "YourName (private)").
  (`personalGroups` in `config/algomc/order.json` brings back an automatic group per player.)
- **Group colour:** `/group color <group> <colour>` (gold, red, aqua, ... or `reset`). Used for the group's chat tag, menus and shop signs.
- **Group banners:** in `/group`, click the group's banner at the top and pick any banner from your inventory (or `/group banner <group>` holding one).
- **`/group`** opens the menu: your groups, members, invites, permissions, sub-groups, alliances, rename, leave, delete.
- Ranks: **Owner > Admin > Mod > Member**. Each permission can be toggled per rank in the menu. Owners always have everything.
- **Hierarchy:** a group can sit inside another (towns in a nation). Mods and above of a parent group act in sub-groups
  (a parent's Owner counts as Admin); plain members of the parent get nothing there.
- **Alliances** are declared per side and are mutual once both declare. They grant no permissions.
- No public groups. Commands mirror the menu for typing names: `/group create|invite|accept|decline|leave|kick|rank|transfer|rename|delete|info|list|subgroup|ally|unally`.

### Reinforcement
- **Manual (needs `/bh` on):** hold a material and left-click an unreinforced block to reinforce it with one (not in combat). Sneak + left-click also repairs
  your own damaged block to full and restarts maturing. With `/bh` off, clicking with a material does nothing special.
- **`/build material <stone|copper|iron|diamond|netherite_scrap|...>`** picks the material (required first).
- **`/build`** toggles build mode: every block you place is reinforced.
- **`/build hand`** or **`/bh`** toggles hand mode: with an empty hand, left-click blocks to select them, then **`/build confirm`** or **`/bc`** reinforces them
  (already reinforced ones are skipped). `/build clear` empties the selection.
- **`/build area`** toggles area mode (turns hand mode on): with an empty hand, left-click one corner, then the opposite corner. The box must be at
  least 3x3. **`/build area up|down [blocks]`** stretches the box up or down (default 1). Then `/bc` or `/ba <group>`.
- **`/build assign [group]`** or **`/ba [group]`**: new reinforcements go to that group (no group = your private group). If you have a selection,
  its reinforced blocks move to the group too, but only if every one of them is in your private group; anything reinforced by another group,
  including a shared one, cancels the whole move. So you can't select over someone's base and take it.
- **Sneak + punch** with an empty hand (or anything that isn't a material) shows the block's reinforcement, or "Not reinforced".
- Hitting a reinforced block shows its health floating over it (only for players within 5 blocks) and "N hits left" on the action bar.
- `/build bypass` toggles breaking your own blocks instantly (on by default; the action bar says when it removes a reinforcement); `/build info` toggles right-click info; `/build status`.
- Tiers: Stone 50 hits / 30 min, Copper 150 / 2 h, Iron 300 / 4 h, Diamond 1,000 / 8 h, Netherite scrap 2,000 / 24 h.
  Nether only: Nether brick 50, Gold 500, Gilded blackstone 1,000.
- Reinforced chests, furnaces, barrels and other containers, and doors, trapdoors and fence gates, only open for permitted members.
  Double chests check both halves.
- Hoppers and hopper minecarts can't pull from a reinforced container unless the hopper is reinforced to the same group.
- Explosions take 4 points off each reinforced block they reach instead of breaking it. Pistons can't move reinforced blocks, fire can't burn them.
- **Inactivity decay:** when nobody in the group has been online for 60 days its blocks take 2x damage, +1x per further 30 days. Deleted groups' blocks take 4x.
- **Item return:** breaking your own block with bypass returns the material with a chance equal to its remaining health.

### Chat (GlobalNet)
- Messages start with **[L]** (yellow) for local, **[G]** (white) for global, or the group's name.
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
- Strength +1 damage per level, Weakness -1 per level (potion tooltips show these values). Fire Resistance stops burning; fire still hurts at 50%,
  and lava hurts half as often (full hits, every second instead of every half second).
  **Fire Resistance II** (glowstone in a brewing stand, also from enchanted golden apples and totems): lava hurts a quarter as often.
- **Mace:** against a player wearing a helmet, half the hit goes into the helmet's durability and half to the player. No helmet: full damage.
- **Horses:** wild horses have vanilla stats. A foal's speed, jump, health and stride are (parent A + parent B + the low end, middle or top of the range) / 3,
  one in three each, so careful breeding slowly improves a line. A ridden horse starts at 35% of its top speed and builds up over 4 s of holding forward.
  **Stride** is a hidden stat (0-20%): after 2 s at top speed, the horse speeds up by its stride over 3 more seconds while you keep going.
  **`/horse`** (riding or looking at one) shows speed, jump, health, stride and boosts left.
- **Sugar cane boost:** use sugar cane while riding: Speed I for 15 s and any Slowness removed. When it runs out the horse gets Slowness I for
  5 s + 2 s per boost used. 5 boosts, each comes back after 2 minutes; 2 s between uses. Boost charges reset on a restart.
- **Speedometer:** the action bar shows blocks/s on horses, minecarts and while gliding.
- **Elytra durability is 92** (vanilla 432).
- **Rail speed:** copper under a rail (directly, or one block further down) sets a minecart's top speed: copper 30 b/s, exposed 22, weathered 15,
  oxidized 10, anything else 8 (vanilla). Copper oxidizes on its own, and carts wear it too (a small chance per cart pass to age one stage,
  even when waxed), so fast lines need scraping with an axe. Above 8 b/s each powered rail adds only 0.3 b/s, so carts build speed gradually.
  Leaving copper slows a cart down over about a second.
  This uses the game's `minecart_improvements` experiment, which `server.properties` turns on for **new worlds only**
  (`initial-enabled-packs=vanilla,minecart_improvements`). An existing world keeps vanilla carts.
- Harming arrows: 3 (I) or 4 (II) damage, dealt instead of the shot from a fully charged bow; 60% chance to fail from an undercharged bow.
  Arrows ignore invulnerability frames; arrows with the same effect within 1 s apply it once.
- Golden apples, wind charges and fire charges stack to 16. End crystals and respawn anchors stack to 1, can't be placed on reinforced blocks, and share a 15 s placing cooldown.
  TNT minecarts have a 30 s cooldown, at most 8 per 16x16 area and never two in one block. At most 32 primed TNT per 16x16x16. Entity cramming 8.
- Explosion damage to players and mobs: end crystals 1/6, respawn anchors 1/5, TNT minecarts 1/3, TNT full (set difficulty to hard).
- Gliders can't be boosted with rockets or riptide, can't be used while in combat, and getting shot while gliding blinds for 1.5 s.
- Thrown eggs never hatch. Each player can trigger one raid per 48 h.
- No nether portals, the End is closed, no ender chests or shulker boxes (can't be crafted, placed or opened).
- First join (and respawning with no bed) puts you at a random surface spot within the map, at least a chunk away from any
  reinforced block and never on someone else's spawn point. The overworld is a circle of radius 30,000; the Nether 20,000.

## What's new in Milestone 2

### Banished (pearls)
- Killing a player while you carry an **ender pearl** banishes them. The pearl goes to the most recent attacker (last 30 s) who has one,
  and that ender pearl becomes **"Name's Pearl"** (an eye of ender with a glint that can't stack and does nothing when used).
  Falls, lava and the like within 30 s of a player hit count. Killing someone's logout copy counts too. Only the killer and prisoner are told.
- The prisoner wakes up at a random spot in the **Nether** with an empty inventory. Dying there respawns them in the Nether (respawn anchors work).
- **`/banished`** (prisoner): who banished you, time served, essence left, and exactly where the pearl is (held by whom and whether they're online, a chest, the ground, an item frame).
- **Essence clock:** a new pearl holds 2 days. It drains 2 essence a day, 3 from day 21, then +1 every 12 days. It holds at most 21 days' worth.
  Time only counts while the server runs. At zero the prisoner is free.
- **Player Essence:** you earn 1 every 8 hours (max 3 waiting). **`/essence`** shows it, **`/essence claim`** gives the items.
  Each one spoils 7 days after claiming and turns into experience. Banished players earn none.
  Essence + a glass bottle crafts **Bottled Essence**, which never spoils but can't be fed to pearls.
- **Feeding a pearl:** right-click an enchanting table and choose **Pearl**, put the pearl in the middle and 1 to 4 essence beside it, press the button.
  Essence past the cap stays in the slots. (Choose **Enchanting** for the normal table.)
- **Freedom:** when the essence runs out or the pearl is destroyed (fire, lava, cactus, the void, despawning, leaving the world border).
  Everyone hears a wither spawn and nobody is told who. The prisoner's Nether items drop where they stand, they wake up at a random overworld spot,
  and their old bed works again. They get one green message saying why. Freed while offline: it happens when they next log in. A dropped pearl keeps its chunk loaded.
- Ender pearls have a 30 s cooldown.
- Admin: `/banished list`, `/banished info <player>`, `/banished free <player>`, and `/banished self` to banish yourself for testing
  (you keep your own pearl).

### Snitches and plugs (GlobalNet)
- A **snitch** is a reinforced **note block**. It watches 11 blocks in every direction and logs non-members entering, logging in and out,
  breaking, placing, opening containers and killing villagers or animals. Entries, logins, logouts, breaks and kills alert online group members.
- A **plug** is a reinforced **jukebox** (it costs a diamond). It overhears chat said within 8 blocks by anyone outside its group,
  including group chat said nearby, and passes it on to online members.
- The group's own members are logged separately, without alerts: `/snitch safelog [page]`.
- `/snitch` (help), `/snitch list`, `/snitch log [page]` (look at it), `/snitch name <name>`, `/snitch clear`.
  New group permissions: Snitch alerts, Snitch logs, Plug listening (Members) and Manage snitches (Mods).
- The block types and ranges are in `config/algomc/snitches.json`.

### Chest shops
- **`/chestshop on sell <amount> <price> [d|db]`** (or `buy`; `d` = diamonds, the default, `db` = diamond blocks), then hold the item and **left-click your reinforced chest**.
  No sign needed: one appears on the chest's front showing owner, item, `amount - price <>` (`[]` = diamond blocks), and Selling/Buying.
  Shop messages start with `[Chestshop]`.
  The price line is green while the shop can trade and red when it's out of stock or diamonds.
- **Right-click the sign** to trade. Payment comes straight from your inventory; a full inventory or chest refuses the trade.
  **Sneak + left-click** the sign to see the exact item (hover it in chat).
- The sign shares the chest's reinforcement: hitting it damages the chest's reinforcement, and the shop ends only when that reinforcement is gone.
  Creative players can't break it either. If an explosion knocks it off, it comes back.
- Looking at a shop: `/chestshop remove` (owner) closes it, `/chestshop group <group>` shows a group's name in its colour instead of yours
  (`/chestshop group me` switches back). Ops: `/chestshop end` closes any shop.

### Other rules
- Mobs drop no experience.

### Left for later milestones or open in the design
Bastions, city bastions, Blazing Conduit, the Discord bot (snitch and plug alerts are in game only for now), villagers, livestock, armor rework, meteors.
TNT duplication fixes and endermen/wither block protection aren't in yet. Chat history isn't signed (vanilla chat reporting is off by design).

## Building from source

Needs Java 25. `build-mods.bat` (Windows) or `./gradlew build` builds everything and runs the unit tests;
the .bat also copies the jars into `server/mods`. `selftest/` is a development-only mod that runs in-game checks when the
server is started with `-Dalgomc.selftest=true`; it is never copied into `server/mods`.
