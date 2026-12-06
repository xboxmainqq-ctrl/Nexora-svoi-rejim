# NEXORA_DonShop — Endstone

Port of the newer feature/nexora-menus-v2 donor shop.

## Commands

- /donshop — open the category catalogue.
- /donshop list — list all 22 item IDs and configured prices.
- /donshop give <player> <id> — free item delivery for operators / nexora.donshop.admin.
- /nexcoins — show your NEXCoins balance.
- /nexcoins <player> — show an online player's balance (operator / nexora.donshop.coins).
- /nexcoin give|take|set <player> <amount> — manage NEXCoins (operator / nexora.donshop.coins).

## Catalogue

The same 22 goods, identifiers and base prices from the newer Nukkit branch are included: 5 talismans, 4 special swords, 3 full armor sets, 4 orbs and 6 one-use elixirs.

Prices can be overridden in config.toml. The plugin stores UUID-keyed balances in nexcoins.json. On first enable, it imports NEXORA_Donate/nexcoins.yml when that legacy file is present and the new wallet is empty; the source YAML is never modified. NEXCoins remains a separate premium currency and is not mixed with Survival coins.

Talismans and orbs grant their passive effects, effect levels from multiple items stack, full armor sets apply their defensive bonus, the Wind Talisman prevents fall damage, the Immortality Seal has a ten-minute cooldown, swords have their special hit effects, and elixirs are consumed with right-click.

## Endstone compatibility notes

Endstone 0.11.16's supported Python API exposes ActionForms and player inventories, but not a public API for creating/opening an arbitrary 54-slot chest container or registering Nukkit-style custom item identifiers. Therefore this port uses nested ActionForms rather than pretending to provide the old chest window. Items use vanilla item types with unique display names/lore markers; the original Nukkit custom-item texture pack cannot be activated by this Python port until Endstone exposes a supported custom-item registration path.

The wheel build and API import checks are automated. They do not prove in-game behaviour. No production server or live world was tested as part of this migration.
