package ru.nexora.survival;

import cn.nukkit.Player;

import java.util.UUID;

final class HudModule {
    private final NEXORASurvival plugin;

    HudModule(NEXORASurvival plugin) {
        this.plugin = plugin;
    }

    void tick() {
        for (Player player : this.plugin.getServer().getOnlinePlayers().values()) {
            UUID id = player.getUniqueId();
            CombatModule combat = this.plugin.combat();
            int combatSeconds = combat.combatSeconds(id);

            String combatStatus = combatSeconds > 0
                    ? "§c⚔ БОЙ " + combatSeconds + "с"
                    : "§a✓ БЕЗОПАСНО";
            String line = "§6✦ §e" + this.plugin.getBalance(id)
                    + " §8Мон §7┃ §aУбийства §f" + combat.kills(id)
                    + " §8/ §cСмерти §f" + combat.deaths(id)
                    + " §7┃ " + combatStatus;

            player.sendActionBar(line, 0, 25, 0);
        }
    }
}
