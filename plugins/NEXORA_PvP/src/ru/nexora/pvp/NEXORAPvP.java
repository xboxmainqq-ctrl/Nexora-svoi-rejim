package ru.nexora.pvp;

import cn.nukkit.event.Listener;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;

import java.io.File;

public final class NEXORAPvP extends PluginBase {
    static final String PREFIX = "§d✦ NEXORA PvP §8» §r";
    private CombatModule combat;
    private PearlModule pearls;
    private KitModule kits;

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
        kits = new KitModule(this);
        for (Listener listener : new Listener[]{combat, pearls}) {
            getServer().getPluginManager().registerEvents(listener, (Plugin) this);
        }
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, combat::tick, 20);
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, pearls::tick, 20);
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, combat::flush, 1200);
        getLogger().info("NEXORA_PvP включён: боевой режим, защита от выхода, статистика, КД жемчуга и PvP-киты.");
    }

    @Override
    public boolean onCommand(cn.nukkit.command.CommandSender sender, cn.nukkit.command.Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("kit") || command.getName().equalsIgnoreCase("kits")) {
            return kits != null && kits.handleCommand(sender, args);
        }
        return false;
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
        if (kits != null) kits.close();
        if (combat != null) {
            combat.close();
            combat.flush();
        }
    }
}
