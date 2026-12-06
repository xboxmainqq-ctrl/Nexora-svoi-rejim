# NEXORA Scoreboard — Endstone

Endstone-native port of the old NEXORA HUD for Endstone 0.11.16.

## Included
- A separate personal sidebar for each player, avoiding a shared global objective.
- Animated or fixed-gradient NEXORA title, configurable icons and divider.
- Player name, rank from NEXORA_Core, balance from NEXORA_Survival, optional NEXCoins bridge and PvP kills/deaths/combat timer when NEXORA_PvP is installed.
- Refresh interval and display sections configurable in `config.toml`.
- On disable, players are returned to the server's primary scoreboard.

## Install
Build with `python -m build --wheel` and install the wheel in the Endstone Python environment.

The old Nukkit YAML configuration is preserved in the source project. Copy its values into the generated `config.toml` if you customised the old HUD.

## Compatibility note
This port uses Endstone's public Scoreboard API (per-player boards, dummy objectives and sidebar display). It does not use Nukkit scoreboard classes or reflection.
