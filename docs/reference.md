# MankeList reference

The full reference. For what the mod does and how to install it, see the [README](../README.md).

## Commands

Everyone:

| Command | What it does |
| --- | --- |
| `/ml` or `/ml menu` | The menu: a screen with the client mod, clickable chat without it |
| `/ml status` | List(s) with progress, stock and claims |
| `/ml check <material>` | Check a material off (announced server-wide) |
| `/ml uncheck <material>` | Oops button |
| `/ml claim <material>` | Take everything nobody has taken yet |
| `/ml take <amount> <material>` | Take a share of it: `320`, `10st` (stacks), `5sb` (shulker boxes), `2k` or `all`. Again changes your share |
| `/ml mine` | What you took and how far you are |
| `/ml raw` | What is left as raw materials |
| `/ml progress` | How much of the build is standing, by zone |
| `/ml have <amount> <material>` | Report partial progress ("I have 5,000 of the azaleas so far"): claims it for you and counts toward the progress bars. With several people on it, each one reports their own |
| `/ml unclaim <material>` | Release your share (OPs without one release everybody's) |
| `/ml follow` / `/ml unfollow` | Opt in/out of Manke's inventory nudges |
| `/ml stock` | Compact report of what is already in the stocking areas |
| `/ml open <schematic>` | Open the list of a schematic shared through Syncmatica, made on the spot the first time |
| `/ml lists` | Active lists, saved lists and available list files |

OPs (permission level 2):

| Command | What it does |
| --- | --- |
| `/ml import <file.litematic>` | Parse a schematic into a list and activate it |
| `/ml load <list>` | (Re)read a list file and activate it (**resets checks**) |
| `/ml switch <list>` | Re-activate a saved list **keeping its progress** |
| `/ml unload <list>` | Deactivate (progress kept for later `/ml switch`) |
| `/ml reset [list]` | Uncheck everything |
| `/ml stockarea add <x1 y1 z1> <x2 y2 z2> [list]` | Add a stocking area (your current dimension), for every list or only for one |
| `/ml stockarea list` / `remove <number>` / `clear` | Inspect / remove stocking areas |

Materials match by short id (`emerald_block`), full id or display name, with
real tab-completion. Several lists can be active at once; when a material
exists in more than one, disambiguate as `list/material` (e.g.
`/ml check xpfarm/hopper`): the autocomplete and Manke's buttons do this for
you.

<div align="center">
<img src="img/claims.gif" alt="Claiming a material and reporting partial progress" width="820">
<img src="img/stocking.gif" alt="Stocking areas counting chest contents as progress" width="820">
</div>

## Build progress

A list made from a schematic shared through Syncmatica (`/ml open`, or WaveMatica's Materials
button) knows where every block goes. The server compares it with the world a few chunks per tick,
only the ones players already have loaded, and remembers the rest. The zones are the names of the
schematic's subregions; `mines x3 z-1` and `mines x4 z0` count together as `mines`.

## The HUD (client mod)

<img src="img/hud.png" alt="The HUD with live inventory counts" width="820">

| Key | Action |
| --- | --- |
| `J` | Toggle the HUD |
| `Shift+J` | Open the config screen (also via Mod Menu or a rebindable key) |
| `K` | Cycle the focused list (when several are active) |
| unbound | Open the menu |
| `Shift+K` | Open the checklist |

All keys are rebindable in **Options → Controls → Key Binds** under the
*MankeList* category, in case `J`/`K` clash with your other mods.

<div align="center">
<img src="img/config.gif" alt="Tuning the HUD in-game with Shift+J" width="700">
</div>

Pending rows show **carrying + stocked / needed** against your own inventory
(shulker and bundle contents included) with red/yellow/green coloring; checked
rows collapse to a ✓ and claims render as `@Name`. Sort by amount or arrange a
fully custom order (grab & drop, searchable). Corner, scale, icons, background
and line count are all configurable in-game.

## Discord board

1. In your Discord channel: **Edit channel → Integrations → Webhooks → New
   webhook**, copy its URL.
2. Put it in `config/mankelist-server.json` → `"discordWebhookUrl"`.
3. Restart. The mod posts the board and from then on **edits it in place**
   whenever the list changes (at most once every 10 s).

<div align="center">
<img src="img/discord.gif" alt="A check in game editing the Discord board live" width="820">
</div>

## Server config

The server reads `config/mankelist-server.json`:

| Field | Default | Meaning |
| --- | --- | --- |
| `statePath` | `config/mankelist/state.json` | Where the shared state lives (auto-created). If a legacy schemlist/MCDR layout (`../config/schemlist/state.json`) already exists, it is reused |
| `importDir` | `schematics` | Folder scanned for `.litematic` files by `/ml import` (auto-created; `syncmatics` is used if that folder already exists) |
| `discordWebhookUrl` | `""` | Discord webhook for the built-in board (empty = off) |
| `pollSeconds` | `5` | How often the state file's mtime is checked |
| `promptsEnabled` | `true` | Master switch for Manke's nudges |
| `scanSeconds` | `30` | Inventory scan interval for the nudges |
| `promptCooldownSeconds` | `600` | Per player+material nudge cooldown |
| `stockScanSeconds` | `60` | Stocking-area container scan interval |
| `anyoneCanOpenShared` | `true` | Whether players without op can make a list with `/ml open` |
| `buildScanSeconds` | `60` | How often a loaded chunk is compared with the schematic (`0` = off) |

## List file format

Lists are plain JSON next to the state file:

```json
{
  "name": "xpfarm",
  "source": "xpfarm.litematic",
  "blocks": [
    { "id": "minecraft:obsidian", "display": "Obsidian", "count": 189746, "done": false }
  ]
}
```

The state file adds `claim` (who), `claims` (each person's share and progress) and `stocked` (how many delivered) per
entry, and an `active` array. External tools can read or write these files;
the server picks changes up within `pollSeconds`.

## Compatibility

- Minecraft **1.21 / 1.21.1**, **26.3**, **26.4** and **26.4.1**, with the matching Fabric API.
  Build all supported jars with `python3 tools/multiversion.py` (JDK 21 and 25).
- Old clients keep working against newer servers (versioned network channels).
- The state format is compatible with the schemlist MCDR plugin, if you come
  from that ecosystem.
