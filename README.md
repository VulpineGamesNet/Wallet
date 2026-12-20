# Wallet

Server-side economy mod for the VulpineGames servers: wallets, physical coin
items, sign shops, purchasable plots and transaction history, backed by MySQL.
A Java port of the `kubeshop.js` KubeJS scripts that run on ATM10 and
DeceasedCraft - one codebase instead of two diverged scripts.

**Server-side only.** Clients never need the mod installed. Coin textures come
from either side: the jar embeds them (a mod jar is also a resource pack, its
`assets/minecraft` model overrides apply), so a client that installs the mod
needs no resource pack - and clients without the mod keep using the optional
server resource pack, unchanged (same CustomModelData values, same file paths,
so running both causes no conflict).

## Targets

| Jar | MC | Loader | Server |
|---|---|---|---|
| `wallet-*-forge+1.20.1` | 1.20.1 | Forge 47.x | DeceasedCraft |
| `wallet-*-neoforge+1.21.1` | 1.21.1 | NeoForge 21.1.x | ATM10 |
| `wallet-*-fabric+1.20.1 / +1.21.1` | 1.20.1 / 1.21.1 | Fabric | build-only, not published |

Built with [Stonecutter](https://stonecutter.kikugie.dev/) (version axis) and
per-loader source scopes in one tree. HikariCP, the MariaDB JDBC driver and
sqlite-jdbc ship jar-in-jar.

## Publishing

`publishMods` uploads the loaders listed in `publish.loaders`
(`stonecutter.properties.toml`) to each platform whose project ID is set
(`PUB_CURSEFORGE_PROJECT_ID`, `PUB_MODRINTH_PROJECT_ID`). The upload notes are
the first `## ` section of `CHANGELOG.md`; the release workflow refuses a tag
that is not that section's heading. The CurseForge page text lives in
`docs/curseforge-description.md`. The release workflow also builds the coin
texture resource pack (`./gradlew coinResourcePack`, one zip for 1.20.1 and
1.21.1) and attaches it to the GitHub release, so
`releases/latest/download/wallet-coins.zip` is a permanent link to the newest
pack. On CurseForge the pack is its own project, "Wallet Economy Coins"
(`PUB_CURSEFORGE_PACK_PROJECT_ID`), because CurseForge pages may not link
downloads hosted elsewhere: run the `coin pack` workflow by hand when the
textures change, and it uploads the zip and prints the `server.properties`
lines for that file. The page text lives in `docs/curseforge-coins-description.md`.
The CurseForge project is "Wallet Economy"
(slug `wallet-economy`, since `wallet` is another mod); addons declare it as
their required CurseForge dependency.

## Building

```sh
./gradlew ':1.21.1-neoforge:build' ':1.20.1-forge:build'   # or all four
```

Jars land in `versions/<target>/build/libs/`. Before committing, run
`./gradlew "Reset active project"`.

## Config

**Zero config needed.** Without a config file the mod stores everything in an
SQLite database at `<world>/wallet.db` - drop the jar in `mods/` and the
economy works. MySQL is the opt-in for networks that want an external or
shared database:

`config/wallet.json` (falls back to the legacy `kubejs/config/kubeshop.json`
so the scripts' config keeps working):

```json
{
  "backend": "mysql",
  "host": "localhost",
  "port": 3306,
  "database": "minecraft",
  "user": "root",
  "password": "",
  "strictItemMatch": true,
  "walletTop": false,
  "itemChatLinks": false
}
```

`backend`: `"sqlite"` (default) or `"mysql"`. A legacy config with MySQL
fields but no `backend` key is treated as `"mysql"`, so the two prod servers
keep hitting their existing databases untouched. `"sqliteFile"` overrides the
SQLite location (relative paths resolve against the server directory).

`strictItemMatch`: component/NBT-exact stack matching for shops (ATM10
behavior). DeceasedCraft sets `false` - its shops always matched by item id
and its DB templates were written under that rule.

`coins`: optional list of item coins that replace the built-in gold-nugget
coins, e.g. `[{"item": "apocalypsenow:money_block", "value": 9, "name": "Money Block"},
{"item": "apocalypsenow:money", "value": 1, "name": "Money"}]`. Matched by item
id (any NBT), used by deposit, withdraw and coin loot (`coin` values in the
loot pools must be one of these values). Include a value-1 coin. A bad block
is logged and the built-in coins stay.

`coinRightClickDeposit`: right-click a coin in the air to deposit it (default
`true`). DeceasedCraft sets `false`: its money is also spent at NPC shops.

`walletTop`: enables `/wallet top` (top-10 balance leaderboard, server wallet
excluded). Off by default; the command is hidden while disabled. Flipping it
takes a `/reload` (or restart) to show up in tab completion.

`itemChatLinks`: item names in chat as client-mod link tokens (ATM10's pack
ships that client mod - set `true` there). Default off = vanilla hover text,
correct for DeceasedCraft and everyone else.

Per-server deploy configs, explicitly:
- ATM10: `{"backend": "mysql", ..., "itemChatLinks": true}`
- DeceasedCraft: `{"backend": "mysql", ..., "strictItemMatch": false}` - without
  the key its id-only shops silently flip to exact matching and stop trading.

`/wallet admin reload` also revives a database that was down at server start
(the admin subtree stays visible to OPs while the economy is offline).

Tables: `wallet_balances`, `wallet_shops`, `wallet_history` (+
`wallet_schema` for migrations). Migrating a script-era database
(`kubeshop_*` prefix) is a ONE-OFF operational step for the two prod servers,
deliberately not mod logic: run `scripts/migrate-kubeshop-to-wallet.sql`
against the DB **before the mod's first boot there** (boot-first creates
empty `wallet_*` tables and the renames then refuse to clobber them). The
same file carries the rollback statements - rolling back to the KubeJS
scripts means renaming the tables back first. **ATM10's `archive_event.js` writes the wallet table directly -
update it to `wallet_balances` in the same restart that deploys the mod.**
`/wallet admin reload` re-reads config and caches after a hand-edited DB row.

## Schema migrations

Versioned and automatic: `wallet_schema` records applied versions, pending
steps run once, in order, in a transaction, on both backends. A failed step
leaves the version unstamped (retried next boot, economy offline until it
succeeds - loud, never half-applied and silent), and a database newer than
the mod is refused instead of downgraded. Legacy script DBs have no version
table and read as version 0; migration 1 is the idempotent bootstrap, so
adopting them is the same path as a fresh database.

Adding a future change = write `migration2(conn)`, bump `SCHEMA_VERSION`,
add one `if (v < 2)` line in `Database.migrate()`. MySQL auto-commits DDL, so
write DDL steps re-runnable (`IF NOT EXISTS` / guarded ALTER); data-only steps
get real transactions on both backends.

## Features / commands

Same `/wallet` tree as the scripts: balance, pay, withdraw/deposit (commands
and coin right-click), history, sign shops (`[BUY]`/`[SELL]` + price, crouch
right-click to create; vanilla wall signs and FramedBlocks' framed wall sign
(`framedblocks:framed_wall_sign`) both qualify), server/infinite shop
conversion, admin tools.
See the servers' READMEs for the player-facing docs.

**Plots are not in this mod.** They live in the
[WalletPlots](https://github.com/VulpineGamesNet/WalletPlots) addon, which
grafts `/wallet plot` and `/wallet admin plot` onto this mod's command tree
and owns its own table. The claim-mod integrations (FTB Chunks / OPAC) live
there, so this mod needs no claim mod for anything: shops are fully
self-protected. The auction house is the
[WalletAuction](https://github.com/VulpineGamesNet/WalletAuction) addon.

## Coin loot (config-driven)

Optional `coinLoot` block in `config/wallet.json`; without it (or with
`"enabled": false`) nothing changes. Same on Forge 1.20.1 and NeoForge 1.21.1.
Two rule lists:

- `chests`: `match` = regexes against the loot table id, **first matching rule
  wins**, so list the rarest class first. Wired through one global loot
  modifier (`wallet:coin_chest`, listed in `data/forge/...` on Forge and
  `data/neoforge/...` on NeoForge); it skips block and entity loot whatever
  the regex says. Lootr fills each player's copy through the loot table, so
  every player gets their own roll per container.
- `mobs`: `entities` = exact entity type ids. Wired on Forge and NeoForge; pays only
  when a real player (not a FakePlayer) killed the mob or hit it within the
  vanilla 5 s window, and only with `doMobLoot` on. Coins spawn into the world
  directly, so InControl `removeall` or corpse mods cannot remove them.

Each rule: `name`, `chance` (0..1 per container / kill), `pool` = weighted
entries `{ "weight", "coin" (1/10/100/1000/10000), "min", "max" }`. One roll
per rule. An invalid block logs an error and leaves coin loot off - the
economy itself is unaffected. `/wallet admin reload` applies changes.

`/wallet admin coinloot [days]` shows what was minted per UTC day and per rule
(`<world>/wallet-coinloot.json`) - coins are items, so this is the only record
until they are deposited. DeceasedCraft's rule set, tuned to about $500 per
3 h of play: `docs/coin-loot-deceasedcraft.json`. ATM10's rule set,
converted from the data pack that 0.1.0 and earlier shipped on NeoForge (same
tables, chances and coins): `docs/coin-loot-atm10.json` - it must be in ATM10's
config before 0.2.0 is deployed there.

## Improvements over the scripts

- Shop clicks are consumed at highest event priority, so claim mods never veto
  them - the FTB protection-bypass tick hack is gone entirely.
- No DB polling: shop keys load once and mutate in memory.
- Hikari pool with 3 s timeouts instead of a raw connection per query.
- Breaking the block a shop sign hangs on is now covered by shop protection.
- Shops are fully self-protected, no claim mod needed: only the owner (or an
  OP) can open a shop chest or break the sign/chest/support block, explosions
  leave shop blocks standing, and a piston that would move or destroy a shop
  sign, chest or support block is refused (server shops: staff only). Double
  chests are protected as one unit (both halves), a shop cannot be created on a
  container that already carries someone else's shop, and while the economy is
  offline a known shop chest stays LOCKED rather than falling open.
  Known gap, deliberate for now: automation theft (hoppers, pipes) - claim
  mods still cover that where installed. Explosion/piston hooks are
  Forge/NeoForge-only (Fabric API has no such events; Fabric is build-only).
- `/reload` re-registers commands (the KubeJS command-tree trap is gone), and
  `/wallet admin reload` refreshes config/caches without a restart.

## Before first deploy (P5 gate)

- Dump `SELECT DISTINCT sign_key FROM kubeshop_shops LIMIT 5` (pre-adoption
  name; and plot_key)
  from BOTH prod DBs and verify `Positions.blockKey`/`playerPlot` reproduce
  the format byte-for-byte.
- Run each server's jar against a **copy** of its prod DB; walk the smoke
  checklist in `atm10/docs/kubeshop-mod-plan.md`.
- Deploy = drop jar in `mods/`, delete `kubeshop.js` (+ `coin_loot.js` and
  `kubejs/data/kubeshop` + `data/neoforge/loot_modifiers` on ATM10 - same
  restart, or coin loot double-injects), restart. DC restarts stay natural.

TODO: no automated tests yet - the P5 staging pass against prod-DB copies is
the acceptance gate for now.
