<div align="center">

# MankeList

<img src="src/main/resources/assets/mankelist/icon.png" alt="MankeList icon" width="220">

**A shared material list for community builds: live HUD, chat checklists, claims, stock tracking and a self-updating Discord board. One jar.**

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21%20%2F%2026.4.1-brightgreen?logo=minecraft)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-blue)](https://fabricmc.net/)
[![Requires Fabric API](https://img.shields.io/badge/Requires-Fabric%20API-blue)](https://modrinth.com/mod/fabric-api)
[![Environment](https://img.shields.io/badge/Environment-Server%20%2B%20optional%20client-orange)](#installation)
[![License](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

English | [Español](README_es.md)

</div>

A shared material list for big community builds, so everyone can see what is missing, who is
farming what and how far along you are.

<div align="center">
<img src="docs/img/demo.gif" alt="Checking off a material and claiming another, live on the HUD" width="820">
</div>

- A menu for everyone: type `/ml`, pick something to farm and say how much. Clickable chat for
  players without the mod.
- Import the list straight from a `.litematic` on the server with `/ml import`.
- Anyone can check off a finished material, and the server announces it.
- Claims: `/ml claim obsidian` tells everyone you are on it, `/ml take 5sb obsidian` leaves the
  rest for others.
- What is left as raw materials, and how much of the build is already standing, by zone.
- Stocking areas: mark the chest room and stored items count as progress (shulkers included).
- Manke's nudge (opt-in with `/ml follow`): a private clickable message when your inventory
  covers a pending material. Works for players without the mod.
- A Discord board that the mod keeps editing in place, from a webhook. No bot needed.
- Optional client HUD with live counts against your own inventory.

## Installation

- Minecraft 1.21 / 1.21.1, 26.3, 26.4 or 26.4.1, with [Fabric API](https://modrinth.com/mod/fabric-api).
  Java 21 for 1.21; Java 25 and Fabric Loader 0.19.5+ for 26.3. Use Loader 0.20.1+ for 26.4 and 26.4.1.
- **Server (required):** put the jar in the server's `mods/`. Everything works with vanilla clients.
- **Client (optional):** the same jar adds the HUD. Vanilla clients are never sent anything.

When updating, keep `config/mankelist/` and the `mankelist-*.json` files; lists, checks, claims,
followers and stocking areas are kept.

## Usage

```
/ml import my_build.litematic              builds and activates the list from the schematic
/ml                                        the menu
/ml follow                                 opt into Manke's inventory nudges
/ml stockarea add 100 60 100 120 70 120    the chest room where materials get dropped
/ml check <material>                       check a material off
```

<img src="docs/img/manke_prompt.png" alt="Manke's inventory nudge" width="700">

On the client, `J` toggles the HUD and `Shift+J` opens its settings.

<!-- modrinth:end -->

## Reference

Every command, option and detail is in [docs/reference.md](docs/reference.md).

## License

[MIT](LICENSE). HUD layout inspired by Litematica's material list; written
from scratch, no code copied.
