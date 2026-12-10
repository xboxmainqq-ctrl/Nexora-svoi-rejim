package ru.nexora.tab;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;

/**
 * NEXORA player-list presentation.
 * Player.setDisplayName updates the Bedrock player-list entry on Nukkit-MOT.
 */
public final class NEXORATab extends PluginBase implements Listener {
    private static final String RESET = "§r";

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        refreshAll();
        int interval = Math.max(20, getConfig().getInt("refresh-ticks", 40));
        getServer().getScheduler().scheduleRepeatingTask(this, this::refreshAll, interval);
        getLogger().info("NEXORA_TAB включён: оформление списка игроков активно.");
    }

    @Override
    public void onDisable() {
        for (Player player : getServer().getOnlinePlayers().values()) {
            player.setDisplayName(player.getName());
            setHeaderFooter(player, "", "");
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Wait until the player has completed login and was added to the player list.
        getServer().getScheduler().scheduleDelayedTask(this, () -> refreshAll(), 10);
    }

    private void refreshAll() {
        int online = getServer().getOnlinePlayers().size();
        String header = color(getConfig().getString("header",
                "§b✦ §lNEXORA §r§8| §fТВОЙ МИР — ТВОИ ПРАВИЛА"));
        String footerTemplate = getConfig().getString("footer",
                "§7Онлайн: §b%online% §8/ §7%max%\n§bplay.nexora.ru");
        String footer = color(footerTemplate
                .replace("%online%", String.valueOf(online))
                .replace("%max%", String.valueOf(getServer().getMaxPlayers())));

        for (Player viewer : getServer().getOnlinePlayers().values()) {
            setHeaderFooter(viewer, header, footer);
        }
        for (Player target : getServer().getOnlinePlayers().values()) {
            target.setDisplayName(buildPlayerName(target));
        }
    }

    private String buildPlayerName(Player player) {
        String rank = getAdminRankLabel(player.getUniqueId());
        String customPrefix = getCustomPrefix(player.getUniqueId());

        StringBuilder result = new StringBuilder();
        if (!rank.isEmpty()) {
            result.append(rank).append(" §8» ");
        } else if (getConfig().getBoolean("mark-operators", true) && player.isOp()) {
            result.append("§cАДМИН §8» ");
        } else if (getConfig().getBoolean("show-player-label", true)) {
            result.append("§7ИГРОК §8» ");
        }

        if (!customPrefix.isBlank()) {
            result.append(customPrefix).append(" ");
        }
        result.append("§f").append(player.getName()).append(RESET);
        return result.toString();
    }

    private String getAdminRankLabel(UUID uuid) {
        Plugin ranks = getServer().getPluginManager().getPlugin("NEXORA_AdminRanks");
        if (ranks == null || !ranks.isEnabled()) return "";
        try {
            Method getRankId = ranks.getClass().getMethod("getAdminRankId", UUID.class);
            Object value = getRankId.invoke(ranks, uuid);
            if (!(value instanceof String id) || id.isBlank()) return "";
            Method getPrefix = ranks.getClass().getMethod("getPrefix", UUID.class);
            Object label = getPrefix.invoke(ranks, uuid);
            return label instanceof String text ? text : "";
        } catch (ReflectiveOperationException | RuntimeException error) {
            return "";
        }
    }

    private String getCustomPrefix(UUID uuid) {
        if (!getConfig().getBoolean("show-custom-prefix", true)) return "";
        Plugin prefixes = getServer().getPluginManager().getPlugin("NEXORA_Prefix");
        if (prefixes == null || !prefixes.isEnabled()) return "";
        try {
            Object value = prefixes.getClass().getMethod("getPrefix", UUID.class).invoke(prefixes, uuid);
            return value instanceof String text ? text.trim() : "";
        } catch (ReflectiveOperationException | RuntimeException error) {
            return "";
        }
    }

    private void setHeaderFooter(Player player, String header, String footer) {
        // MOT builds may expose the combined setter or separate setters. Reflection
        // keeps the plugin loadable on compatible Nukkit-MOT builds either way.
        try {
            Method combined = player.getClass().getMethod("setPlayerListHeaderFooter", String.class, String.class);
            combined.invoke(player, header, footer);
            return;
        } catch (ReflectiveOperationException ignored) {
            // Try the split API below.
        }
        try {
            player.getClass().getMethod("setPlayerListHeader", String.class).invoke(player, header);
            player.getClass().getMethod("setPlayerListFooter", String.class).invoke(player, footer);
        } catch (ReflectiveOperationException ignored) {
            // Some older clients/server builds do not implement list header/footer.
        }
    }

    private String color(String value) {
        if (value == null) return "";
        return value.replace('&', '§').replace("\\n", "\n");
    }
}