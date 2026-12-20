# Changelog

## 0.2.0-dc.1 (deceasedcraft branch)

DeceasedCraft-only branch, long-lived, never merged into main: rebase it onto each main
release and bump the `-dc.N` suffix.

- Item coins: a `"coins"` block in `config/wallet.json` makes any items the currency instead of
  the built-in gold-nugget coins, e.g. a modpack's own money:
  `[{"item": "apocalypsenow:money_block", "value": 9}, {"item": "apocalypsenow:money", "value": 1}]`.
  Deposit, withdraw (greedy, largest first) and coin loot all use them, matched by item id
  whatever the NBT. Item coins never block clicks on blocks, so a placeable money block stays
  placeable. A block that does not validate (unknown item, value below 1, duplicates) is logged
  and the built-in coins stay. Optional `"name"` per coin for chat; default is from the item id.
- `"coinRightClickDeposit": false` turns off deposit-by-right-click, for servers where the coin item
  is also spent elsewhere (NPC shops). `/wallet deposit` still works. Default stays on.

## 0.2.0

First public release, on CurseForge as "Wallet Economy".

- Coin loot on NeoForge 1.21.1 now uses the `coinLoot` block of `config/wallet.json`, the same as
  Forge 1.20.1, and is off unless enabled. The built-in data pack that always added coins to about
  60 chest loot tables is gone. Mob coins now also work on NeoForge.
- **ATM10: before deploying, add the `coinLoot` block from `docs/coin-loot-atm10.json` to the
  server's Wallet config, or chests stop paying coins.** It gives the same tables, chances and
  coins as the old data pack. The one difference: the mythic pool's extra roll for players with
  the Luck effect is gone.
- Coin texture resource pack `wallet-coins.zip` (1.20.1 and 1.21.1) attached to each GitHub
  release, for `resource-pack=` in `server.properties`.
- Server-side only: the mod no longer has any client entrypoint, and CurseForge lists it for
  servers only. Players still join with an unmodded client, as before.

## 0.1.0

First stable release.

- `/wallet shop recreate`: look at your own shop sign and the chest's current contents become the new
  bundle, keeping type and price. Use it when a shop was created with the wrong bundle. Server and
  infinite shops can only be changed by an admin.
- `/wallet admin shop set_owner <player>`: give the shop you look at to another player. Every shop
  on the same chest (both halves of a double chest) moves with it, since a chest serves one owner.
- `/wallet admin shop history [page]` lists the trades at the shop sign you look at, newest first,
  with time, customer, items, price and the owner at the time. `/wallet admin shop history at <x y z>
  [page]` does the same by sign position, so a broken or removed shop still shows its trades.
  Trades go to a new `wallet_shop_trades` table (schema migration 3), which is uncapped, unlike the
  50-row-per-player `wallet_history`. Recording starts with this version; older trades are not in it.
- Fix: on 1.21.1, shop keys used `ResourceKey[minecraft:dimension / minecraft:overworld]` instead of
  the raw dimension ID (`minecraft:overworld`) that the KubeJS scripts stored. The mod never saw any
  script-era shop. Those shops did nothing when clicked, were not protected, and were missed by the
  "chest already belongs to another player's shop" check. All versions now use the raw ID.
- Schema migration 2 rewrites ResourceKey-form `sign_key`/`chest_pos` values to the raw ID. Where a
  script-era shop already sits on that sign, the script-era row is kept and the newer row is dropped
  (each drop is logged at WARN). Rolling back to an older jar needs the pre-migration database backup.

## 0.1.0-alpha.3

- Coin loot, configured by a `coinLoot` block in `config/wallet.json` (off unless enabled):
  coins rolled into loot chests (loot table id regex, first match wins) and dropped by mobs a
  real player killed (entity type id). Fake players and kills with no recent player hit earn
  nothing; mob coins spawn straight into the world, so drop-clearing mods cannot eat them.
  Wired on Forge 1.20.1: chests through the `wallet:coin_chest` global loot modifier (works
  with Lootr's per-player rolls), mobs through the drops event. ATM10 keeps its datapack.
- `/wallet admin coinloot [days]`: coins minted per UTC day and per rule, kept in
  `<world>/wallet-coinloot.json`.
- DeceasedCraft rule set: `docs/coin-loot-deceasedcraft.json`.

## 0.1.0-alpha.1

- Initial port of the KubeJS wallet scripts to a standalone server-side mod.
- FramedBlocks' framed wall sign (`framedblocks:framed_wall_sign`) works as a shop sign.
