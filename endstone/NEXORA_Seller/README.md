# NEXORA_Seller for Endstone

Endstone-native port of the legacy NEXORA_Seller plugin.

## Commands
- `/sell` — open the buyer menu.
- `/sell all` — sell every eligible item in the inventory.
- `/sell hand [amount]` — sell the held stack or a selected amount.
- `/seller` — open the buyer menu.
- `/prices` — show the price list.

## Features
- Original five categories: food, ores, blocks, farming and mob drops.
- Category forms show item counts and the estimated sale value.
- Sell one item type, one category, the whole inventory, or the held stack.
- Custom-named and enchanted items are never accepted.
- Uses the shared NEXORA_Survival economy when that plugin is installed.
- The default TOML keeps every original sell-price entry as a named `{name, price}` record, so the seller's item labels and exact per-item prices survive the YAML-to-TOML migration.
- The standalone balance fallback retains the original 100-coin starting balance.
- If Survival is absent, uses its own UUID-based JSON balance store and imports old `seller-balances.yml` by UUID. The import merges missing balances and names, never overwrites existing JSON values, and leaves the YAML unchanged.

## Build
```bash
python -m pip install build endstone==0.11.16
python -m compileall -q src
python -m build --wheel
```
