package ru.nexora.pvp;

import cn.nukkit.event.Listener;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;

import java.io.File;

public final class NEXORAPvP extends PluginBase {
    static final String PREFIX = "§d✦ NEXORA PvP §8» §r";
    private CombatModule combat;
    private PearlModule pearls;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().error("Не удалось создать папку NEXORA_PvP.");
            getServer().getPluginManager().disablePlugin((Plugin) this);
            return;
        }
        saveDefaultConfig();
        combat = new CombatModule(this);
        pearls = new PearlModule(this);
        for (Listener listener : new Listener[]{combat, pearls}) {
            getServer().getPluginManager().registerEvents(listener, (Plugin) this);
        }
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, combat::tick, 20);
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, pearls::tick, 20);
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, combat::flush, 1200);
        getLogger().info("NEXORA_PvP включён: боевой режим 30 секунд, защита от выхода, статистика и КД эндер-жемчуга.");
    }

    public int getKills(java.util.UUID playerId) {
        return combat == null ? 0 : combat.kills(playerId);
    }

    public int getDeaths(java.util.UUID playerId) {
        return combat == null ? 0 : combat.deaths(playerId);
    }

    public int getCombatSeconds(java.util.UUID playerId) {
        return combat == null ? 0 : combat.combatSeconds(playerId);
    }

    /** Name of the player this one is fighting right now, or "" when not in a fight. */
    public String getOpponentName(java.util.UUID playerId) {
        return combat == null ? "" : combat.opponentName(playerId);
    }

    /** Health of the opponent, rounded up (20 = full), or 0 when not in a fight. */
    public int getOpponentHealth(java.util.UUID playerId) {
        return combat == null ? 0 : combat.opponentHealth(playerId);
    }

    @Override
    public void onDisable() {
        if (combat != null) {
            combat.close();
            combat.flush();
        }
    }
}
