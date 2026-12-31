# Personal minecarts and gates

Everyone gets `hammercore.minecart` by default. Right-click a registered gate to claim or return one cart. By default you need not switch hands. Persistent tags on items and entities distinguish personal carts from ordinary carts.

## Ride and return

Use these commands after `/hammercore minecart`. By default dismounting puts the cart back in your inventory. Return it before claiming another.

| Subcommand | Action |
| --- | --- |
| `claim` or none | Claim a cart. |
| `status`, `recover` | Inspect your cart or return it from your main hand or the track. |
| `use` | Perform the gate action for your current state. |
| `stats top`, `stats routes`, `stats station <name>` | View station rankings, popular routes or station traffic. |

By default players cannot drop, store or craft with these carts. Empty carts return after 30 seconds on the track. With a full inventory the cart disappears and the claim resets. Under `minecart.special`, adjust `allow-drop`, `require-main-hand-at-gate` and `idle-recover-seconds`. Set the last to `0` to disable idle recovery.

## Register gates

These subcommands also require `hammercore.minecart.admin`. Aim at a block within six blocks and identify stations by name or `setId:markerId`. With `minecart.special.nexo-gate` enabled, placing `minecart_gate` registers it automatically.

| Subcommand | Action |
| --- | --- |
| `gate add [station]`, `gate info` | Register or inspect the target. Omit the station for a nearby match. |
| `gate bind <station>`, `gate unbind`, `gate auto-bind` | Bind, detach or match all unbound gates. |
| `gate list [page]`, `gate remove [index]` | List gates or remove one by index or aim. |
| `gate clear confirm` | Delete every gate registration. |
| `stats refresh`, `admin reset <player>` | Refresh the map layer or remove the player’s cart and release the claim. |

## Station traffic

By default `minecart.special.transit` matches stations within 64 blocks, requires a 32-block ride and waits 15 seconds before counting a repeat. Trips to the same station and gate taps without rides do not count toward route traffic.

`MineCartGates` writes `minecart-gates.yml`. `MineCartStatsStore` records taps and rides in SQLite at `minecart-stats.db`. With Dynmap, `minecart.special.dynmap` searches marker sets starting with `line-` and matches stations within 128 blocks by default. Enable the hidden `metro-heatmap` web layer to see traffic.
