# NEXORA PvP port notes

The original Nukkit PvP configuration and kit lists are retained as the packaged default `config.yml`. All ten kits, their 24-hour cooldowns, legacy item IDs and configured enchantments are carried into the Endstone port.

The Endstone implementation uses native ActionForms, BossBars, item metadata enchantments, ActorDamageEvent/PlayerDeathEvent and UUID-keyed JSON persistence. Old `pvp.yml` and `kit-claims.yml` records are imported additively.

Combat logout records a death and opponent kill. The original Nukkit inventory-drop pipeline cannot be invoked through Endstone's public quit event, so the first port deliberately does not clear or drop the disconnecting player's inventory.

No live-server gameplay test has been performed.
