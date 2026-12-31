# Changelog

## 1.1.0 (2026-12-31)

- Minecraft 26.4 and 26.4.1 share one jar. Fixed command registration at startup.

Made for builds with hundreds of thousands of blocks, and for people who have
never used the mod.

- **A menu**: `/ml` on its own opens it (also a key of its own, unbound by
  default). How much is gathered and built, where to leave things, and a
  button for each thing you may want to do. Without the mod, `/ml` answers
  with the same thing as clickable chat. The old report is `/ml status`.
- **Shares**: several people can split one material. `/ml take 5sb stone`
  takes five shulkers of it and leaves the rest free; `/ml claim` takes what
  is left. Everybody reports and drops their own part. The Claim button of the
  checklist still takes it all in one click; the "…" next to it takes a part.
- **Raw materials** (`/ml raw`): what is left as the things you actually
  farm, logs instead of stairs, sand instead of glass. Tooltips say when a
  block needs Silk Touch, shears, wax or time to oxidize.
- **Build progress** (`/ml progress`): for lists made from a schematic shared
  through Syncmatica, how many of its blocks are already standing, by zone
  (the names of its subregions). Only loaded chunks are read, a few per tick,
  and what was seen is remembered. `buildScanSeconds: 0` turns it off.
- **Stocking areas per list**: `/ml stockarea add <from> <to> [list]` and
  `/ml stockarea remove <number>`. Chests are remembered while their chunks
  are not loaded, and with several lists active the same shulker no longer
  counts in all of them.
- **Imports run in the background**: a big schematic no longer freezes the
  server.
- The HUD says how to open the menu until you do it once.
- 1.0 clients keep working against a 1.1 server and the other way around.

## 1.0.2 (unreleased)

These changes were first numbered 1.0.1 locally; that number was already
taken by the public 1.0.1, so they ship as 1.0.2.

- **Checklist screen**: the whole list as a table (item, total, missing,
  what you carry, who has it) with a check button and a Claim/Drop button
  per row, filters (all / pending / mine), three orders and a search box.
  Hover a row for the total in shulker boxes and stacks. The buttons run the
  same `/ml` commands, so chat, every HUD and the Discord board update as
  usual. Opens with `Shift+K` or a key of its own (unbound by default).
- **`/ml open <schematic>`**: for everyone, not only ops. Takes a schematic
  already shared through Syncmatica (by name or by hash) and opens its list:
  the existing one (brought back if it was saved), or a new import the first
  time. Players running the client mod land straight on the checklist. A
  player can make at most one new list every 30 s. Set
  `anyoneCanOpenShared: false` in the server config to keep new lists for
  ops (players can still open the existing ones).
- **WaveMatica's Materials button** uses `/ml open`: one click on a shared
  placement and you are on its checklist.
- Lists imported from a Syncmatica file remember its hash (`syncHash`), so
  `/ml open` finds them again whatever they are called.
- **Imports count items, not block states**: redstone wire becomes redstone,
  wall torches and wall signs join their item, piston heads and other
  item-less blocks are dropped, doors, tall plants and beds count once,
  double slabs count 2, and candles, pickles, eggs, snow layers and petals
  count their amount. The HUD inventory count now matches these ids.
- **`/ml import` understands Syncmatica names**: suggests and accepts
  `LaCiudadela_Deco` instead of the `<hash>.litematic` file Syncmatica
  stores, and names the list after it.
- **`/ml import` no longer overwrites a list that already exists** (it would
  wipe its checks, claims and progress); use `/ml switch` or rename the file.
- **Custom HUD order is saved per list**: a new list no longer inherits the
  arrangement made for an old one (the old shared order is dropped once).
  Client-side: update the jar on the client to get it.
- Minecraft 26.3: HUD support and active lists restored on startup.

## 1.0.0 (2026-07-10)

First public release: everything a server needs, no external scripts or
bots. Versions below 1.0.0 were internal builds on the MineWave network.

- **Multi-list**: several lists can be active at once. `/ml load` adds,
  `/ml unload` deactivates keeping progress, `/ml switch` re-activates a saved
  list without resetting checks. Ambiguous materials use `list/material`
  (autocomplete handles it). The HUD gets a `2/3` indicator and the `K` key
  cycles the focused list.
- **Claims**: `/ml claim <material>` / `/ml unclaim`. Pending shows *who is
  farming it*; checking off records *who got it*. Visible in the HUD, in
  `/ml status` and on the Discord board.
- **Partial progress**: `/ml have <amount> <material>` reports how much the
  farmer has so far ("5,000 of the 20,000 azaleas"). Claims the material,
  shows next to the claim everywhere and counts toward the fine progress.
  Cleared automatically on check/uncheck/unclaim.
- **Stocking areas**: `/ml stockarea add <from> <to>` marks the drop-off
  containers; the server scans them (nested shulkers included) and progress
  becomes fine-grained (`carrying + stocked / needed` in the HUD, 📦 on the
  board). `/ml stock` prints a compact report of what is already delivered.
- **`/ml import <file.litematic>`**: parses the schematic on the server
  (pure Java NBT) and builds + activates the list. Validated against a
  1.1M-block schematic: identical counts to external parsers, sub-second.
- **Built-in Discord board**: set `discordWebhookUrl` in the server config
  and the mod posts the board through a webhook and edits it in place. No bot
  needed.
- Network channel v2 (`mankelist:material_list_v2`) carrying all lists +
  claim/stocked; 0.4.x clients keep working over v1.
- Fix: `/ml stockarea clear` (or removing every area) now zeroes the
  `stocked` counts on the next scan instead of leaving stale values behind.
- Friendly defaults outside MCDR: the state now defaults to
  `config/mankelist/state.json` and `/ml import` scans `schematics/`
  (auto-created). Legacy schemlist (`../config/schemlist/state.json`) and
  Syncmatica (`syncmatics/`) layouts are picked up automatically when
  present, so existing setups keep working unchanged.
- `Shift+J` opens the MankeList settings screen in-game, so the config is
  reachable without Mod Menu (plain `J` still toggles the HUD; a separate
  rebindable "Open MankeList settings" key stays available).

## 0.4.3

- Manke's inventory prompt is now **opt-in**: `/ml follow` / `/ml unfollow`
  (persisted per player). Nobody gets nudged unless they asked to.

## 0.4.x

- `/ml` as a native Brigadier command (status/lists/check/uncheck/load/reset)
  with real autocomplete.
- Manke's prompt: private clickable "[✓ Yes]" when you carry enough of a
  pending material (works for vanilla clients).
- HUD: block-weighted progress, custom ordering (grab & drop arrange screen
  with search), free line count, right-click cycles backwards in the config.

## 0.1.0 - 0.3.x

- First releases: server watches the shared state file and streams it to
  modded clients; Litematica-style HUD with own-inventory counts.
