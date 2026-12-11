# DungeonPlugin

Procedurally generated, party-based dungeons for Paper (Java 25, Maven). No MythicMobs, no other dependencies.

> **Build status - read this first.** The source was written without access to the Paper API, so it has **not been
> compiled against Paper or run on a server**. What *was* compiled and tested: the pure-Java generation core
> (`com.dungeonplugin.gen`) - 15,000 generated layouts across the five shipped dungeon profiles all passed validation.
> The Bukkit-facing code was only syntax/reference-checked. Expect to fix a few API mismatches on the first CI run
> (see "Likely first-build fixes" below). Push to GitHub, let the workflow build, and send me the log if anything fails.

## Build

```
mvn -B clean package        # needs JDK 25
```
The GitHub Actions workflow (`.github/workflows/build.yml`) does this on every push and uploads
`DungeonPlugin-1.0.0.jar` as an artifact. The Paper API version is the `paper.api.version` property in `pom.xml`
(default range `[26.1.2.build,)`); set it to the exact build for your server if the range does not resolve.
`plugin.yml` uses `api-version: '26.1'`.

## Features

- Dungeon ranks D-S (Forgotten Catacombs, Overgrown Temple, Frozen Depths, Nether Citadel, The Abyss), each with its own unique boss.
- `/dungeon` selector GUI: rank, theme, recommended armor/weapon/preparation, room range, boss, modifiers, remaining attempts.
- Layout generation on a 16x16-block cell grid. Doors always sit on the centre of a cell edge, so facing doors line up by construction.
  Generation = bounded backtracking main chain (start -> ... -> boss) + side rooms (treasure/puzzle), then an independent validator
  (no overlaps, symmetric aligned links, every room reachable, boss reachable through a contiguous main path, exact counts).
  Invalid layouts are discarded and regenerated. After building, every doorway is checked in the world (solid floor, 4x4 passable);
  on failure the whole dungeon is rebuilt (`instances.generation-retries`). Attempts are only consumed after all of this passed.
- Generation runs off the main thread; block placement is time-sliced (`build.ms-per-tick`).
- Each run lives in its own slot of a shared void world (`dungeon_instances`), isolated per party.
- Bosses are config-driven phase machines with 14 ability types (see `bosses.yml`), telegraphs, minions, shields.
- Random modifiers per run (health, damage, speed, healing, extra elites, hazards, rewards, boss health) - `modifiers.yml`.
- 3 attempts per rolling 24h, shared across all ranks, persisted in `attempts.yml` (atomic writes, flushed on every consume).
- Parties up to 5, join-order leader succession, party chat (default on for parties of 2+), saved origin locations persisted in `data.yml`.
- Scaling is fixed from the number of players who actually enter.
- Disconnect = forfeit (attempt not refunded, cannot rejoin, returned to origin on next login).
- No timer, PvP disabled, no block changes, no teleporting out, command whitelist, explosions don't break blocks, natural spawns blocked.
- Rewards are configurable (items, commands for currencies, XP, levels) and are claim-guarded per run.

## Commands

| Command | Description |
|---|---|
| `/dungeon` | Open the selector (click a dungeon to start - party leader only) |
| `/dungeon start <id>` / `/dungeon cancel` | Start by id / cancel a launch in preparation |
| `/dungeon party invite <player>` | Invite (leader). Expires after 60s |
| `/dungeon party accept` | Accept: your location is saved, you are teleported to the leader |
| `/dungeon party leave` / `kick <player>` / `disband` | Leave, kick (leader), disband (leader) - everyone is returned to their saved location |
| `/dungeon party chat` | Toggle party chat |
| `/dungeon party forfeit` | Leave the active dungeon; the run continues for the others; attempt is not refunded |
| `/dungeon party list` | Show members |
| `/dungeonadmin` (`/da`) | See below |

Admin (`dungeon.admin`):
`/da reload`, `/da attempts <player> show|reset|refund <n>|take <n>`, `/da instances`, `/da reset <id|player|all>`,
`/da run <dungeon>` (test run, uses no attempt), `/da dungeon list|create|remove|enable|disable`,
`/da room list|create|remove|door|capture`, `/da config <dungeons|rooms|themes|bosses|modifiers|config> list|get|set <path> <yaml>`,
`/da debug generate <dungeon> [seed]` (prints an ASCII map), `/da debug validate <dungeon> [count]`.

`/da config` can edit *anything* (rewards, boss abilities, scaling, ...), e.g.
`/da config dungeons set the_abyss.rooms.max 24` or
`/da config dungeons set forgotten_catacombs.rewards.rolls 2`.
Permissions: `dungeon.use` (default true), `dungeon.admin` (op), `dungeon.admin.bypass` (nobody by default; allows building/teleporting in the dungeon world).

## Room templates

`rooms.yml` entries: `type` (START, COMBAT, ELITE, TREASURE, PUZZLE, MINIBOSS, BOSS, CORRIDOR), `cells: [x, z]`
(size in 16-block cells), `height`, `weight`, `themes`, `decor`, `doors: ["cellX,cellZ,SIDE"]`.
Doors must be on the outer edge of the footprint. Rooms may be rotated by the generator.
Door openings are 4 wide x 4 tall at blocks 6-9 of the cell edge, starting one above the floor - the builder carves them,
so they always match whatever the neighbour does.

Captured rooms: stand on the floor-level north-west corner of your build and run
`/da room capture <id> <type> <cellsX> <cellsZ> [height]`. The region `16*cellsX x (height+1) x 16*cellsZ` is saved to
`plugins/DungeonPlugin/rooms/<id>.dgr` (walls, floor and ceiling included, floor row = local y 0). Then add doors with
`/da room door <id> add 0,0,N`. Captured rooms are rotated together with their doors.

## Persistence and restart behaviour

Persisted: attempt timestamps (`attempts.yml`), every saved origin location (`data.yml`), all configuration and room files.
Not persisted: parties and running dungeon instances. On shutdown/restart active players are sent home, the dungeon world
is wiped on the next start, and nobody gets an attempt back or a second reward. Anyone who was inside during a crash is
returned to their saved origin on their next login.

## Design decisions / limitations (please read)

- Ranks D-S are an enum in code (`Rank.java`: base mob count, hazard damage). Everything else per dungeon is config.
- A player who forfeits (command, leave, kick, disband, disconnect) is also removed from the party.
- Disbanding during a run forfeits everybody and ends the run.
- If inventory is full when rewards are granted, items drop at the player's feet in the dungeon; the completion delay
  (`run.completion-delay-seconds`) is there so they can pick them up.
- Chunks of a running instance are kept loaded with plugin tickets; keep `instances.max` modest.
- Currency rewards go through console commands (`COMMAND` reward) so any economy plugin works; there is no Vault dependency.

## Likely first-build fixes

These are the spots most likely to need a small adjustment on Paper 26.x because I could not compile against it:
`BlockData#rotate(StructureRotation)` (RoomBlocks), world creation in `WorldManager` (26.x changed world storage),
`Attribute.*` / `Particle.*` / `Sound.*` constant names, `Registry.ENCHANTMENT` / `Registry.POTION_EFFECT_TYPE`,
`BossBar`/`Title` usage, and `World#setSpawnFlags`.
