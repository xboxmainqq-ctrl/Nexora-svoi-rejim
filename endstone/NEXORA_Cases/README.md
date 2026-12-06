# NEXORA Cases — Endstone

Port of the original NEXORA Cases plugin for Endstone 0.11.16.

## Preserved systems
- Four independent case types: keys, NEXCoins, donate ranks and donor items.
- Original weighted reward tables and rare-reward broadcast threshold.
- Separate key counts per player and case.
- Reward commands (including NEXCoins, rank grants and DonShop rewards).
- Additional case-key rewards.
- Persistent opening history (last 30 rewards).
- Physical chest/trapped-chest binding and unbinding.
- Imports legacy `keys.yml`, `history.yml` and `case-blocks.yml` additively without editing old YAML.

## Commands
- `/cases` — open case menu.
- `/casecreate <keys|nexcoins|donate|items|remove|cancel>` — bind/unbind a chest.
- `/casekey give|take|set <player> <case> [amount]` — manage keys (operator).

## UI note
Endstone 0.11.16 does not expose Nukkit's virtual chest-window API. The old chest roulette window is therefore replaced with native Bedrock ActionForms and a reveal title. Case blocks remain real chests; tapping one opens the form. Rewards and weighted chances are preserved.

No live-server gameplay test has been performed.
