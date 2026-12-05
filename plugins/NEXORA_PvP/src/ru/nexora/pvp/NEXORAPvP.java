package ru.nexora.pvp;

import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.Listener;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;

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
        kits = new KitModule(this);
        combat = new CombatModule(this);
        pearls = new PearlModule(this);
        for (Listener listener : new Listener[]{combat, pearls}) {
            getServer().getPluginManager().registerEvents(listener, (Plugin) this);
        }
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, combat::tick, 20);
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, pearls::tick, 20);
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, combat::flush, 1200);
        getLogger().info("NEXORA_PvP включён: боевой режим, статистика, КД жемчуга и система PvP-китов.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return kits != null && kits.handle(sender, command.getName(), args);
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
        if (kits != null) kits.flush();
    }
}
