# Nexo recipes and blocks

Install Nexo, enable `settings.enabled`, remove overlapping glyph and furniture plugins and restart. `NexoIntegration` installs glyph support at startup and registers catalog, furniture, loom and gate listeners again on reload. Use the separate `NexoNoteblock` plugin for vanilla note blocks and redstone or TNT duplicators.

Players get `innova.catalog` by default. Open `/innovacatalog` or append a search term. Categories follow Nexo item files and appear only for recipes with previews. Click an item for ingredients and results, then return to keep browsing. Smelting pages include equipment and time.

| Component | Behavior |
| --- | --- |
| `NexoRecipeCatalog`, `NexoCatalogRecipeView` | Read registered items and recipes for read-only previews. |
| `NexoFurnitureProtection` | Only owners and players with `codframe.admin` can break, damage or rotate furniture with ownership tags. |
| `NexoFabricLoom` | Apply the same recipe rules to trades and previews. |
| `NexoBuiltinGlyphs`, `NexoShiftPackets` | For recognized layouts, use PacketEvents to shift legacy text in upper inventories, chat, HUD, Tab and scoreboards. Missing dependencies leave the default font. |
| `NexoMineCartGate` | Use the preset and block ID to register [gates](minecart.md) on placement. Only registered gates receive interaction and protection. Interacting with or mining malformed old unregistered note blocks restores vanilla blocks. |
