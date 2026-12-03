/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  cn.nukkit.Player
 *  cn.nukkit.command.CommandSender
 *  cn.nukkit.event.EventHandler
 *  cn.nukkit.event.Listener
 *  cn.nukkit.event.player.PlayerChatEvent
 *  cn.nukkit.event.player.PlayerJoinEvent
 *  cn.nukkit.event.player.PlayerQuitEvent
 *  cn.nukkit.item.Item
 *  cn.nukkit.math.Vector3
 *  cn.nukkit.plugin.Plugin
 *  cn.nukkit.utils.ConfigSection
 */
package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerChatEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.item.Item;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.utils.ConfigSection;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import ru.nexora.survival.NEXORASurvival;
import ru.nexora.survival.Store;

final class SocialModule
implements Listener {
    private final NEXORASurvival plugin;
    private final Store kits;

    SocialModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        this.kits = plugin.kits().store();
    }

    void flush() {
        this.kits.flush();
    }

    String rankId(UUID id) {
        return this.plugin.rankBridge().rankId(id);
    }

    String prefix(Player player) {
        return this.plugin.rankBridge().prefix(player.getUniqueId());
    }

    int homesLimit(Player player) {
        if (NEXORASurvival.isAdmin((CommandSender)player)) {
            return 100;
        }
        return this.plugin.rankBridge().homesLimit(player.getUniqueId());
    }

    private void applyDisplay(Player player) {
        String clanTag = this.plugin.clans().tag(player);
        String display = null;
        Plugin cosmetics = this.plugin.getServer().getPluginManager().getPlugin("NEXORA_Cosmetics");
        if (cosmetics != null && cosmetics.isEnabled()) {
            try {
                Object value = cosmetics.getClass()
                    .getMethod("formatDisplayName", Player.class, String.class)
                    .invoke(cosmetics, player, clanTag);
                if (value instanceof String text && !text.isBlank()) display = text;
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        if (display == null) {
            String rankPrefix = this.prefix(player);
            String rankTag = rankPrefix.isEmpty() ? "\u00a78[\u00a77Игрок\u00a78]" : "\u00a78[" + rankPrefix + "\u00a78]";
            display = rankTag + (clanTag.isEmpty() ? "" : " " + clanTag) + " \u00a7f" + player.getName();
        }
        player.setDisplayName(display);
        player.setNameTag(display);
    }

    void refreshDisplay(Player player) {
        this.applyDisplay(player);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        boolean firstJoin;
        Player player = event.getPlayer();
        this.applyDisplay(player);
        event.setJoinMessage("\u00a78[\u00a7a+\u00a78] " + this.prefix(player) + " \u00a7f" + player.getName());
        boolean bl = firstJoin = !this.kits.cfg.exists("players." + String.valueOf(player.getUniqueId()) + ".start");
        if (firstJoin && this.plugin.getConfig().getBoolean("start-kit-on-first-join", true) && this.plugin.getConfig().exists("kits.start.items")) {
            this.plugin.getServer().getScheduler().scheduleDelayedTask((Plugin)this.plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                this.plugin.teleports().sendToSpawn(player);
                this.plugin.kits().claim(player, "start", true);
            }, 20);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        event.setQuitMessage("\u00a78[\u00a7c-\u00a78] " + this.prefix(player) + " \u00a7f" + player.getName());
    }

    @EventHandler(ignoreCancelled=true)
    public void onChat(PlayerChatEvent event) {
        if (!this.plugin.getConfig().getBoolean("chat.enabled", true)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        String message = NEXORASurvival.clean(event.getMessage());
        if (message.isEmpty()) {
            return;
        }
        String clanTag = this.plugin.clans().tag(player);
        String line = null;
        Plugin cosmetics = this.plugin.getServer().getPluginManager().getPlugin("NEXORA_Cosmetics");
        if (cosmetics != null && cosmetics.isEnabled()) {
            try {
                Object value = cosmetics.getClass()
                    .getMethod("formatChat", Player.class, String.class, String.class)
                    .invoke(cosmetics, player, clanTag, message);
                if (value instanceof String text && !text.isBlank()) line = text;
            } catch (ReflectiveOperationException | RuntimeException error) {
                this.plugin.getLogger().warning("Не удалось применить формат чата NEXORA_Cosmetics: "
                    + error.getClass().getSimpleName() + ": " + error.getMessage());
            }
        }
        if (line == null) {
            String rankPrefix = this.prefix(player);
            String rankTag = rankPrefix.isEmpty() ? "\u00a78[\u00a77Игрок\u00a78]" : "\u00a78[" + rankPrefix + "\u00a78]";
            line = rankTag + (clanTag.isEmpty() ? "" : " " + clanTag) + " \u00a7f" + player.getName() + "\u00a77: \u00a7f" + message;
        }
        this.plugin.getServer().broadcastMessage(line);
    }

    /** /kit moved to KitModule; this module has no commands of its own any more. */
    boolean handle(CommandSender sender, String cmd, String[] args) {
        return false;
    }
}
