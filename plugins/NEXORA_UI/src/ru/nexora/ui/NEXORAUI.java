package ru.nexora.ui;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.plugin.PluginBase;

import java.util.Locale;

public final class NEXORAUI extends PluginBase implements Listener {
    private static final String PREFIX = "§9NEXORA §8» §r";
    private static final String MAIN = "NEXORA | ГЛАВНАЯ";
    private static final String PROFILE = "NEXORA | ПРОФИЛЬ";
    private static final String MODES = "NEXORA | РЕЖИМЫ";
    private static final String SERVICES = "NEXORA | СЕРВИСЫ";
    private static final String SETTINGS = "NEXORA | НАСТРОЙКИ";

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("NEXORA_UI 0.1.0 включён. Команда /nexora");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Эту команду можно использовать только в игре.");
            return true;
        }
        if (!player.hasPermission("nexora.ui.open")) {
            player.sendMessage("§cУ тебя нет доступа к меню NEXORA.");
            return true;
        }
        openMain(player);
        return true;
    }

    private void openMain(Player p) {
        int online = getServer().getOnlinePlayers().size();
        FormWindowSimple f = new FormWindowSimple("§l§9N E X O R A", 
            "§7ТВОЙ СЕРВЕР. ТВОИ ПРАВИЛА.\n\n§fИгрок: §b" + p.getName()
            + "\n§fОнлайн: §b" + online + "§7/§b" + getServer().getMaxPlayers()
            + "\n§fМир: §b" + p.getLevel().getName()
            + "\n\n§7Выбери нужный раздел:");
        f.addButton(new ElementButton("§9✦ ПРОФИЛЬ\n§7Статистика и привилегии"));
        f.addButton(new ElementButton("§9◈ РЕЖИМЫ\n§7Перемещение и миры"));
        f.addButton(new ElementButton("§9▣ СЕРВИСЫ\n§7Магазин и кейсы"));
        f.addButton(new ElementButton("§9⚙ НАСТРОЙКИ\n§7Персональные функции"));
        f.addButton(new ElementButton("§cЗАКРЫТЬ"));
        p.showFormWindow(f);
    }

    @EventHandler
    public void onForm(PlayerFormRespondedEvent event) {
        if (!(event.getWindow() instanceof FormWindowSimple form) || form.getResponse() == null) return;
        Player p = event.getPlayer();
        String title = form.getTitle();
        if (title == null || !title.startsWith("NEXORA |")) return;
        int id = form.getResponse().getClickedButtonId();
        switch (title) {
            case MAIN -> {
                switch (id) {
                    case 0 -> openProfile(p);
                    case 1 -> openModes(p);
                    case 2 -> openServices(p);
                    case 3 -> openSettings(p);
                    default -> { }
                }
            }
            case PROFILE, MODES, SERVICES, SETTINGS -> handleSubmenu(p, title, id);
            default -> { }
        }
    }

    private void openProfile(Player p) {
        FormWindowSimple f = new FormWindowSimple("§l§9ПРОФИЛЬ ИГРОКА",
            "§fНик: §b" + p.getName() + "\n§fЗдоровье: §b" + (int) p.getHealth()
            + "§7/§b" + (int) p.getMaxHealth() + "\n§fУровень опыта: §b" + p.getExperienceLevel()
            + "\n§fМир: §b" + p.getLevel().getName()
            + "\n\n§7Привилегии и статистику можно подключить к серверным системам следующим этапом.");
        f.addButton(new ElementButton("§9Привилегии"));
        f.addButton(new ElementButton("§cНазад"));
        p.showFormWindow(f);
    }

    private void openModes(Player p) {
        FormWindowSimple f = new FormWindowSimple("§l§9РЕЖИМЫ И ПЕРЕМЕЩЕНИЕ",
            "§7Выбери действие. Команды настраиваются в config.yml.");
        f.addButton(new ElementButton("§9СПАВН"));
        f.addButton(new ElementButton("§9СЛУЧАЙНАЯ ТЕЛЕПОРТАЦИЯ"));
        f.addButton(new ElementButton("§cНазад"));
        p.showFormWindow(f);
    }

    private void openServices(Player p) {
        FormWindowSimple f = new FormWindowSimple("§l§9СЕРВИСЫ NEXORA",
            "§7Дополнительные сервисы сервера.");
        f.addButton(new ElementButton("§9МАГАЗИН"));
        f.addButton(new ElementButton("§9КЕЙСЫ"));
        f.addButton(new ElementButton("§cНазад"));
        p.showFormWindow(f);
    }

    private void openSettings(Player p) {
        FormWindowSimple f = new FormWindowSimple("§l§9НАСТРОЙКИ",
            "§7Персональные функции будут подключаться отдельными модулями.");
        f.addButton(new ElementButton("§9ОТКРЫТЬ НАСТРОЙКИ СЕРВЕРА"));
        f.addButton(new ElementButton("§cНазад"));
        p.showFormWindow(f);
    }

    private void handleSubmenu(Player p, String title, int id) {
        if (id < 0) return;
        if (id == (title.equals(PROFILE) || title.equals(SETTINGS) ? 1 : 2)) {
            openMain(p);
            return;
        }
        String action = "";
        if (title.equals(PROFILE) && id == 0) action = "privileges";
        else if (title.equals(MODES) && id == 0) action = "spawn";
        else if (title.equals(MODES) && id == 1) action = "rtp";
        else if (title.equals(SERVICES) && id == 0) action = "shop";
        else if (title.equals(SERVICES) && id == 1) action = "cases";
        else if (title.equals(SETTINGS) && id == 0) action = "settings";
        if (!action.isEmpty()) runConfiguredAction(p, action);
    }

    private void runConfiguredAction(Player p, String key) {
        String command = getConfig().getString("actions." + key, "").trim();
        if (command.isEmpty()) {
            p.sendMessage(PREFIX + "§fРаздел §b" + key + " §fпока не подключён. Настрой actions." + key + " в config.yml.");
            return;
        }
        if (command.startsWith("/")) command = command.substring(1);
        getServer().dispatchCommand(p, command);
    }
}
