# NEXORA_DonShop — Endstone

Port of the newer feature/nexora-menus-v2 donor shop. The main interface is a real 54-slot double-chest menu provided by the Endstone InventoryUI plugin.

## Commands

- /donshop — open the 54-slot shop.
- /donshop list — list all 22 item IDs and configured prices.
- /donshop give <player> <id> — free item delivery for operators / nexora.donshop.admin.
- /nexcoins — show your NEXCoins balance.
- /nexcoins <player> — show an online player's balance (operator / nexora.donshop.coins).
- /nexcoin give|take|set <player> <amount> — manage NEXCoins (operator / nexora.donshop.coins).

## Catalogue

The same 22 goods, identifiers and base prices from the newer Nukkit branch are included:

- 5 talismans
- 4 special swords
- 3 full armor sets
- 4 orbs
- 6 one-use elixirs (one purchase gives 3 bottles)

Prices can be overridden in config.toml. The plugin stores UUID-keyed balances in nexcoins.json. On first enable, it imports NEXORA_Donate/nexcoins.yml when that legacy file is present and the new wallet is empty; the source YAML is never modified. NEXCoins remains a separate premium currency and is not mixed with Survival coins.

Talismans and orbs grant their passive effects, effect levels from multiple items stack, full armor sets apply their defensive bonus, the Wind Talisman prevents fall damage, the Immortality Seal has a ten-minute cooldown, swords have their special hit effects, and elixirs are consumed with right-click. Swords and armor receive the enchantments from the source catalogue.

## Runtime dependency and compatibility

The wheel declares endstone-inventoryui 2.0.5. It provides the DOUBLE_CHEST (54-slot) virtual inventory API used for the shop; 2.0.6 is yanked upstream because of a duplication issue, so the project pins the non-yanked 2.0.5 release. If InventoryUI cannot be imported at runtime, the plugin falls back to ActionForms and logs a warning.

The original Nukkit custom-item identifiers and NEXORA_DonShop_Items.mcpack cannot be registered by the supported Endstone Python API. Therefore this port uses vanilla item types with custom names, lore markers and real enchantments; the chest layout is preserved, but the original custom textures are not yet active.

The GitHub Actions build checks Python compilation, Endstone and InventoryUI imports, the 54-slot menu type, the 22-item catalogue and wheel packaging. It does not prove in-game behaviour. No production server or live world was tested as part of this migration.
