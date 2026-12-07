package ru.nexora.pvp;

import cn.nukkit.event.Listener;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;

import java.io.File;

public final class NEXORAPvP extends PluginBase {
    static final String PREFIX = "§d✦ NEXORA PvP §8» §r";
    private CombatModule combat;
    private NewbieProtectionModule newbieProtection;
    private PearlModule pearls;
    private ItemCooldownModule itemCooldowns;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().error("Не удалось создать папку NEXORA_PvP.");
            getServer().getPluginManager().disablePlugin((Plugin) this);
            return;
        }
        saveDefaultConfig();
        newbieProtection = new NewbieProtectionModule(this);
        combat = new CombatModule(this);
        pearls = new PearlModule(this);
        itemCooldowns = new ItemCooldownModule(this);
        for (Listener listener : new Listener[]{newbieProtection, combat, pearls, itemCooldowns}) {
            getServer().getPluginManager().registerEvents(listener, (Plugin) this);
        }
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, combat::tick, 20);
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, pearls::tick, 20);
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, combat::flush, 1200);
        getLogger().info("NEXORA_PvP включён: боевой режим, блок команд, защита новичков на 15 минут, защита от выхода, статистика и PvP-КД предметов.");
    }

    boolean isInCombat(java.util.UUID playerId) {
        return combat != null && combat.isTagged(playerId);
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

    @Override
    public void onDisable() {
        if (combat != null) {
            combat.close();
            combat.flush();
        }
        if (newbieProtection != null) {
            newbieProtection.flush();
        }
    }
}
