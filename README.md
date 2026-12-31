# HammerCore

[简体中文](README.zh-CN.md)

HammerCore runs personal minecarts and station gates on Paper and Folia. Players can return a cart, look up busy routes or claim missed event rewards. Operators can protect worlds, tune raid cooldowns, customize the HUD and connect brewing, recipes and player temperature to other plugins.

## Install and configure

Stop the server and copy the [built plugin](docs/building.md) into `plugins/`. Start it and edit `config.yml` and `messages.yml` under `plugins/HammerCore/`. Before opening the server, review world names, spawn points, protection boundaries and quick action commands. Use `settings.enabled` as the master switch.

| Section | What it controls |
| --- | --- |
| `world-protection`, `anti-raid-farm` | Block damage and explosions by world, raid cooldowns and exemptions |
| `info-bar`, `action-bar` | Content and refresh intervals, with optional PlaceholderAPI and Floodgate support |
| `util.quick-actions` | Hand swaps, drops and clock use |
| `cauldron-interact` | BreweryX water, bottling, ingredients and distillation |
| `element-temperature` | Temperature changes for ProjectKorra fire and water players with RealisticSeasons. By default `elementtemperature.exempt` skips adjustments. |
| `minecart` | [Carts and gates](docs/minecart.md) and [Nexo integration](docs/nexo.md) |

## Commands

| Command | Permission | Action |
| --- | --- | --- |
| `/menu` | `util.quick-actions.menu-permission` selects the entry | Open the menu. |
| `/hammercore minecart` | `hammercore.minecart` | Claim a cart. |
| `/hammercore toggle minecart` | `hammercore.toggle` | Toggle collection on dismount. |
| `/hammercore rewards` | `hammercore.rewards` | Collect [event rewards](docs/event-rewards.md). |
| `/hammercore restorevillagers [radius]` | `hammercore.restorevillagers` | Restore nearby optimized villagers. |
| `/hammercore ride [clean]` | `hammercore.ride` | Ride the target or remove your passengers. |
| `/hammercore say <text>` | `hammercore.say` | Send a single argument as player chat. |
| `/hammercore admin <action>` | `hammercore.admin` and `hammercore.admin.<action>` | Manage landmarks, send chat on behalf of a player or trigger effects. |
| `/hammercore status`, `/hammercore reload` | `hammercore.status`, `hammercore.reload` | Inspect status or reload. |
| `/cauldroninteract status`, `/ci reload` | `cauldroninteract.admin` | Inspect brewing or reload. |
| `/elementtemp status`, `/elementtemp reload` | `elementtemperature.admin` | Inspect temperature changes or reload. |

`hammercore.admin` groups administrative permissions. Both integration reloads also require `hammercore.reload`. For new commands, update [plugin.yml](src/main/resources/plugin.yml) and `command/sub`. Keep integrations in the corresponding `feature` package.
