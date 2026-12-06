# NEXORA_DonShop — Endstone

Port of the newer feature/nexora-menus-v2 donor shop. The 22-item catalogue, prices, NEXCoins wallet, effects and enchantments are ported.

## Commands

- /donshop — open the shop.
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

## Menu compatibility

The default menu uses Endstone ActionForms. A 54-slot DOUBLE_CHEST implementation is included behind config.toml's [menu] use_inventoryui option, but it is disabled by default.

Reason: the non-yanked InventoryUI 2.0.5 release predates Bedrock 26.50 support, while 2.0.6 added 26.50 support but was yanked upstream because of an item-duplication issue. The server target here is Endstone 0.11.16 / Bedrock 1.26.65, so neither release is safe to enable on the production server without a compatible fixed release and a copied-world test. The DonShop wheel does not automatically install either InventoryUI version.

The original Nukkit custom-item identifiers and NEXORA_DonShop_Items.mcpack cannot be registered by the supported Endstone Python API. This port uses vanilla item types with custom names, lore markers and real enchantments; the original custom textures are not yet active.

GitHub Actions checks Python compilation, API imports, the 22-item catalogue and wheel packaging. It does not prove in-game behaviour. No production server or live world was tested as part of this migration.
