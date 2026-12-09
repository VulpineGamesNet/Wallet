# Wallet Economy

**A server-side economy for Forge and NeoForge.** In game and in commands the mod is called
`wallet`. Players get a wallet, physical coins and chest
sign shops. Install it on the server only: players join with an unmodded client.

## Features

- **Wallets**: every player has a balance. Pay other players, check your history, and optionally
  show a top-10 leaderboard.
- **Physical coins**: withdraw money as coins worth $1, $10, $100, $1,000 or $10,000, trade them as
  items, and right-click to deposit them again. Coins are vanilla gold nuggets marked with
  custom model data, so no client mod is needed.
- **Sign shops**: put a chest behind a wall sign with `[BUY]` or `[SELL]` on the first line and a
  price on the last, then crouch and right-click the sign. Works with vanilla wall signs and
  FramedBlocks' framed wall sign.
- **Built-in shop protection**: only the owner (or an operator) can open a shop chest or break its
  sign, chest or support block. Explosions leave shop blocks standing and pistons cannot move them.
  No claim mod is needed.
- **Coin loot (optional)**: add coins to loot chests and to mobs killed by players, configured per
  loot table and per mob. Off by default. Works with Lootr's per-player loot.
- **Admin tools**: view and change balances, view any player's history, list shops, change a
  shop's owner, and turn shops into server or infinite shops.

## Zero configuration

Drop the jar into the server's `mods/` folder. Without a config file, Wallet keeps everything in
an SQLite database at `<world>/wallet.db`. To share one economy between several servers, set
`"backend": "mysql"` in `config/wallet.json`. The SQLite and MariaDB/MySQL drivers are bundled.

## Commands

| Command | What it does |
|---|---|
| `/wallet balance` | Your balance |
| `/wallet pay <player> <amount>` | Send money |
| `/wallet withdraw <amount> [coin]` | Take money out as coins |
| `/wallet deposit [amount]` | Put coins from your inventory back into your wallet |
| `/wallet history` | Your recent transactions |
| `/wallet top` | Richest players (off by default) |
| `/wallet shop help` | How to set up a shop |
| `/wallet admin ...` | Admin commands (operators only) |

## Addons

- **WalletAuction**: a player auction house (`/wallet ah`).
- **WalletPlots**: buy and sell named plots, with optional FTB Chunks or Open Parties and Claims
  integration.

## Coin textures

Each coin has its own texture, from the ready-made
[Wallet Economy Coins](https://www.curseforge.com/minecraft/texture-packs/wallet-economy-coins)
resource pack, which works on 1.20.1 and 1.21.1. Players can install it themselves, or the server
can send it to them when they join: the pack's page lists the `resource-pack` and
`resource-pack-sha1` lines to add to `server.properties`. Without the pack, coins look like gold
nuggets named "Coin", with their value in the tooltip.

## Links

- Source and issues: https://github.com/VulpineGamesNet/Wallet
- License: MIT
