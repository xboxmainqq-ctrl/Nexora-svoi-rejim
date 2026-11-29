package ru.nexora.pluginmanager;

import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.plugin.InternalPlugin;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.plugin.PluginManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class NexoraPluginManager extends PluginBase {

    @Override
    public void onEnable() {
        getLogger().info("NEXORA PluginManager 1.0.0 включён. Команда: /nexoraplugins");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("nexora.pluginmanager.admin")) {
            sender.sendMessage("§cНедостаточно прав. Требуется nexora.pluginmanager.admin");
            return true;
        }
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> listPlugins(sender);
            case "info" -> {
                if (args.length < 2) sender.sendMessage("§eИспользование: /nexoraplugins info <название>");
                else showInfo(sender, args[1]);
            }
            case "reload" -> {
                if (args.length < 2) sender.sendMessage("§eИспользование: /nexoraplugins reload <название>");
                else reloadOne(sender, args[1]);
            }
            case "reloadall" -> reloadAll(sender);
            default -> sendHelp(sender);
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§6§lNEXORA §fУправление плагинами");
        sender.sendMessage("§e/nexoraplugins list §7— список загруженных плагинов");
        sender.sendMessage("§e/nexoraplugins info <название> §7— информация о плагине");
        sender.sendMessage("§e/nexoraplugins reload <название> §7— выключить и снова включить плагин");
        sender.sendMessage("§e/nexoraplugins reloadall §7— перезапустить жизненный цикл всех плагинов");
    }

    private void listPlugins(CommandSender sender) {
        Map<String, Plugin> plugins = getServer().getPluginManager().getPlugins();
        sender.sendMessage("§6Загружено плагинов: §f" + plugins.size());
        for (Plugin plugin : plugins.values()) {
            String state = plugin.isEnabled() ? "§aвключён" : "§cвыключен";
            sender.sendMessage(" §7• §f" + plugin.getName() + " §8v" + plugin.getDescription().getVersion() + " §7— " + state);
        }
    }

    private void showInfo(CommandSender sender, String name) {
        Plugin plugin = findPlugin(name);
        if (plugin == null) {
            sender.sendMessage("§cПлагин '" + name + "' не найден.");
            return;
        }
        sender.sendMessage("§6Информация о плагине");
        sender.sendMessage("§7Название: §f" + plugin.getName());
        sender.sendMessage("§7Версия: §f" + plugin.getDescription().getVersion());
        sender.sendMessage("§7Автор: §f" + String.join(", ", plugin.getDescription().getAuthors()));
        sender.sendMessage("§7Статус: " + (plugin.isEnabled() ? "§aвключён" : "§cвыключен"));
        sender.sendMessage("§7Файл: §f" + (plugin.getFile() == null ? "неизвестен" : plugin.getFile().getName()));
        sender.sendMessage("§7Зависимости: §f" + (plugin.getDescription().getDepend().isEmpty() ? "нет" : String.join(", ", plugin.getDescription().getDepend())));
    }

    private void reloadOne(CommandSender sender, String name) {
        Plugin plugin = findPlugin(name);
        if (plugin == null) {
            sender.sendMessage("§cПлагин '" + name + "' не найден.");
            return;
        }
        if (plugin == this || plugin == InternalPlugin.INSTANCE) {
            sender.sendMessage("§cНельзя перезагрузить сам менеджер или внутренний плагин Nukkit-MOT.");
            return;
        }
        sender.sendMessage("§eПерезагрузка " + plugin.getName() + "...");
        if (restartLifecycle(plugin)) sender.sendMessage("§a" + plugin.getName() + " снова включён.");
        else sender.sendMessage("§cНе удалось включить " + plugin.getName() + ". Проверь консоль сервера.");
    }

    private void reloadAll(CommandSender sender) {
        PluginManager manager = getServer().getPluginManager();
        List<Plugin> ordered = new ArrayList<>(manager.getPlugins().values());
        ordered.removeIf(plugin -> plugin == this || plugin == InternalPlugin.INSTANCE);
        sender.sendMessage("§eПерезапуск жизненного цикла " + ordered.size() + " плагинов...");
        int disabled = 0;
        int enabled = 0;
        List<Plugin> reverse = new ArrayList<>(ordered);
        Collections.reverse(reverse);
        for (Plugin plugin : reverse) {
            try {
                if (plugin.isEnabled()) {
                    manager.disablePlugin(plugin);
                    disabled++;
                }
            } catch (Throwable error) {
                getLogger().error("Ошибка отключения " + plugin.getName(), error);
            }
        }
        for (Plugin plugin : ordered) {
            try {
                if (!plugin.isEnabled()) manager.enablePlugin(plugin);
                if (plugin.isEnabled()) enabled++;
                else getLogger().error("Плагин остался выключенным после reloadall: " + plugin.getName());
            } catch (Throwable error) {
                getLogger().error("Ошибка включения " + plugin.getName(), error);
            }
        }
        sender.sendMessage("§aГотово. Выключено: §f" + disabled + "§a, снова включено: §f" + enabled);
        if (enabled != ordered.size()) sender.sendMessage("§cНекоторые плагины не запустились. Подробности в консоли.");
    }

    private boolean restartLifecycle(Plugin plugin) {
        PluginManager manager = getServer().getPluginManager();
        try {
            manager.disablePlugin(plugin);
            manager.enablePlugin(plugin);
            return plugin.isEnabled();
        } catch (Throwable error) {
            getLogger().error("Ошибка перезагрузки плагина " + plugin.getName(), error);
            return false;
        }
    }

    private Plugin findPlugin(String name) {
        for (Plugin plugin : getServer().getPluginManager().getPlugins().values()) {
            if (plugin.getName().equalsIgnoreCase(name)) return plugin;
        }
        return null;
    }
}
