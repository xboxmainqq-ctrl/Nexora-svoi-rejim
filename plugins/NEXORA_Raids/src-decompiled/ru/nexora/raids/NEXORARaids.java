/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  cn.nukkit.Player
 *  cn.nukkit.block.Block
 *  cn.nukkit.command.Command
 *  cn.nukkit.command.CommandSender
 *  cn.nukkit.entity.Entity
 *  cn.nukkit.event.EventHandler
 *  cn.nukkit.event.Listener
 *  cn.nukkit.event.entity.EntityDeathEvent
 *  cn.nukkit.event.player.PlayerQuitEvent
 *  cn.nukkit.form.element.ElementButton
 *  cn.nukkit.form.handler.FormResponseHandler
 *  cn.nukkit.form.window.FormWindow
 *  cn.nukkit.form.window.FormWindowSimple
 *  cn.nukkit.item.Item
 *  cn.nukkit.level.Level
 *  cn.nukkit.level.Position
 *  cn.nukkit.math.Vector3
 *  cn.nukkit.plugin.Plugin
 *  cn.nukkit.plugin.PluginBase
 *  cn.nukkit.utils.Config
 */
package ru.nexora.raids;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDeathEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Position;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.Config;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class NEXORARaids
extends PluginBase
implements Listener {
    private Config config;
    private final Map<UUID, RaidRun> runs = new ConcurrentHashMap<UUID, RaidRun>();
    private final Map<Long, RaidRun> owners = new ConcurrentHashMap<Long, RaidRun>();
    private static final Difficulty STORY = new Difficulty("story", "\u00a7a\u0421\u044e\u0436\u0435\u0442\u043d\u044b\u0439", 100, 250, 2, 2);
    private static final Difficulty HERO = new Difficulty("hero", "\u00a7e\u0413\u0435\u0440\u043e\u0438\u0447\u0435\u0441\u043a\u0438\u0439", 180, 500, 4, 3);
    private static final Difficulty NIGHTMARE = new Difficulty("nightmare", "\u00a7c\u041a\u043e\u0448\u043c\u0430\u0440", 300, 900, 8, 4);

    public void onEnable() {
        if (!this.getDataFolder().exists() && !this.getDataFolder().mkdirs()) {
            this.getLogger().error("\u041d\u0435 \u0443\u0434\u0430\u043b\u043e\u0441\u044c \u0441\u043e\u0437\u0434\u0430\u0442\u044c \u043f\u0430\u043f\u043a\u0443 NEXORA_Raids.");
            this.getServer().getPluginManager().disablePlugin((Plugin)this);
            return;
        }
        this.config = new Config(new File(this.getDataFolder(), "config.yml"), 2);
        this.getServer().getPluginManager().registerEvents((Listener)this, (Plugin)this);
        this.getLogger().info("NEXORA_Raids 1.0.0 \u0437\u0430\u0433\u0440\u0443\u0436\u0435\u043d. \u0418\u0441\u043f\u043e\u043b\u044c\u0437\u0443\u0439 /raid.");
    }

    public void onDisable() {
        for (RaidRun run : new ArrayList<RaidRun>(this.runs.values())) {
            this.cleanup(run);
        }
        this.runs.clear();
        this.owners.clear();
        if (this.config != null) {
            this.config.save();
        }
    }

    private Position readPosition(String key) {
        Level level;
        if (!this.config.exists(key + ".world")) {
            return null;
        }
        String world = this.config.getString(key + ".world");
        if (!this.getServer().isLevelLoaded(world)) {
            this.getServer().loadLevel(world);
        }
        if ((level = this.getServer().getLevelByName(world)) == null) {
            return null;
        }
        return new Position(this.config.getDouble(key + ".x"), this.config.getDouble(key + ".y"), this.config.getDouble(key + ".z"), level);
    }

    private void savePosition(String key, Player p) {
        this.config.set(key + ".world", (Object)p.getLevel().getName());
        this.config.set(key + ".x", (Object)p.getX());
        this.config.set(key + ".y", (Object)p.getY());
        this.config.set(key + ".z", (Object)p.getZ());
        this.config.save();
        p.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7a\u0422\u043e\u0447\u043a\u0430 \u0440\u0435\u0439\u0434\u0430 \u00ab" + key + "\u00bb \u0441\u043e\u0445\u0440\u0430\u043d\u0435\u043d\u0430.");
    }

    private void put(Level level, int x, int y, int z, int id, int meta) {
        level.setBlock(new Vector3((double)x, (double)y, (double)z), Block.get((int)id, (int)meta), false, false);
    }

    private void buildRaid(Player p) {
        int x;
        int z;
        int x2;
        int i;
        int h;
        int z2;
        Level level = p.getLevel();
        int cx = p.getFloorX();
        int cy = p.getFloorY();
        int cz = p.getFloorZ();
        Random r = new Random(44221L);
        p.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7e\u0421\u043e\u0437\u0434\u0430\u044e \u0417\u0430\u043b \u0434\u0440\u0435\u0432\u043d\u0435\u0433\u043e \u0441\u0442\u0440\u0430\u0436\u0430...");
        for (int x3 = -18; x3 <= 18; ++x3) {
            for (z2 = -18; z2 <= 18; ++z2) {
                double d = Math.sqrt(x3 * x3 + z2 * z2);
                if (d > 18.0) continue;
                this.put(level, cx + x3, cy - 1, cz + z2, r.nextInt(5) == 0 ? 4 : 1, 0);
                for (h = 0; h < 8; ++h) {
                    this.put(level, cx + x3, cy + h, cz + z2, 0, 0);
                }
                if (d > 15.5) {
                    for (h = 0; h < 7 + r.nextInt(3); ++h) {
                        this.put(level, cx + x3, cy + h, cz + z2, r.nextInt(4) == 0 ? 48 : 1, 0);
                    }
                }
                if (!(d > 15.5) || r.nextInt(100) >= 28) continue;
                this.put(level, cx + x3, cy + 7, cz + z2, 4, 0);
            }
        }
        int[][] x3 = new int[][]{{-11, -11}, {-11, 11}, {11, -11}, {11, 11}};
        z2 = x3.length;
        for (int d = 0; d < z2; ++d) {
            int[] q = x3[d];
            for (h = 0; h < 7; ++h) {
                this.put(level, cx + q[0], cy + h, cz + q[1], 4, 0);
                this.put(level, cx + q[0] + 1, cy + h, cz + q[1], 4, 0);
            }
            for (int k = -2; k <= 2; ++k) {
                this.put(level, cx + q[0] + k, cy + 7, cz + q[1], 17, 0);
            }
            this.put(level, cx + q[0], cy + 8, cz + q[1], 89, 0);
        }
        for (int x4 = -4; x4 <= 4; ++x4) {
            for (z2 = -4; z2 <= 4; ++z2) {
                if (Math.abs(x4) == 4 || Math.abs(z2) == 4) {
                    this.put(level, cx + x4, cy, cz + z2, 98, 0);
                    continue;
                }
                if (x4 * x4 + z2 * z2 > 9) continue;
                this.put(level, cx + x4, cy, cz + z2, 89, 0);
            }
        }
        for (i = 0; i < 100; ++i) {
            x2 = r.nextInt(31) - 15;
            if (x2 * x2 + (z = r.nextInt(31) - 15) * z > 225) continue;
            if (r.nextBoolean()) {
                this.put(level, cx + x2, cy - 1, cz + z, 48, 0);
                continue;
            }
            this.put(level, cx + x2, cy + 7, cz + z, 18, r.nextInt(4));
        }
        for (i = 0; i < 18; ++i) {
            x2 = r.nextInt(29) - 14;
            z = r.nextInt(29) - 14;
            this.put(level, cx + x2, cy + 1, cz + z, 30, 0);
        }
        for (int a = 0; a < 8; ++a) {
            double angle = Math.PI * 2 * (double)a / 8.0;
            int x5 = (int)Math.round(Math.cos(angle) * 13.0);
            int z3 = (int)Math.round(Math.sin(angle) * 13.0);
            this.put(level, cx + x5, cy + 3, cz + z3, 89, 0);
            this.put(level, cx + x5, cy + 2, cz + z3, 50, 5);
        }
        for (int wallZ : new int[]{-5, 5}) {
            int y;
            for (x = -14; x <= 14; ++x) {
                if (Math.abs(x) <= 2) continue;
                for (y = 0; y < 7; ++y) {
                    this.put(level, cx + x, cy + y, cz + wallZ, y == 6 ? 98 : 4, 0);
                }
                if (x % 4 != 0) continue;
                this.put(level, cx + x, cy + 7, cz + wallZ, 17, 0);
            }
            for (x = -2; x <= 2; ++x) {
                this.put(level, cx + x, cy + 6, cz + wallZ, 98, 0);
                if (Math.abs(x) != 2) continue;
                for (y = 0; y < 6; ++y) {
                    this.put(level, cx + x, cy + y, cz + wallZ, 17, 0);
                }
            }
        }
        for (int roomZ : new int[]{-10, 0, 10}) {
            for (x = -6; x <= 6; ++x) {
                for (int z4 = -4; z4 <= 4; ++z4) {
                    if (x * x + z4 * z4 > 36 || Math.abs(x) != 6 && Math.abs(z4) != 4) continue;
                    this.put(level, cx + x, cy - 1, cz + roomZ + z4, 98, 0);
                }
            }
            for (int a = 0; a < 8; ++a) {
                double angle = Math.PI * 2 * (double)a / 8.0;
                int x6 = (int)Math.round(Math.cos(angle) * 5.0);
                int z5 = (int)Math.round(Math.sin(angle) * 3.0);
                this.put(level, cx + x6, cy, cz + roomZ + z5, 89, 0);
            }
        }
        for (int y = 0; y < 5; ++y) {
            this.put(level, cx - 3, cy + y, cz - 17, 17, 0);
            this.put(level, cx + 3, cy + y, cz - 17, 17, 0);
        }
        for (int x7 = -3; x7 <= 3; ++x7) {
            this.put(level, cx + x7, cy + 5, cz - 17, 17, 0);
        }
        this.savePosition("spawn", p);
        p.sendMessage("\u00a7a\u0417\u0430\u043b \u0440\u0435\u0439\u0434\u0430 \u043f\u043e\u0441\u0442\u0440\u043e\u0435\u043d! \u00a77\u0412\u044b\u0445\u043e\u0434 \u0443\u0441\u0442\u0430\u043d\u043e\u0432\u0438 \u043a\u043e\u043c\u0430\u043d\u0434\u043e\u0439 \u00a7e/raid setexit\u00a77.");
    }

    private void openMenu(Player p) {
        FormWindowSimple form = new FormWindowSimple("\u00a7l\u00a70\u2726 NEXORA \u00b7 \u0420\u0415\u0419\u0414\u042b", "\u00a78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\n\u00a76\u2694 \u0417\u0410\u041b \u0414\u0420\u0415\u0412\u041d\u0415\u0413\u041e \u0421\u0422\u0420\u0410\u0416\u0410\n\u00a77\u0422\u0440\u0438 \u044d\u0442\u0430\u043f\u0430. \u041e\u0440\u0434\u044b \u0432\u0440\u0430\u0433\u043e\u0432. \u0414\u0432\u0430 \u0431\u043e\u0441\u0441\u0430.\n\u00a78\u041f\u0438\u0442\u043e\u043c\u0446\u044b \u043f\u043e\u043c\u043e\u0433\u0443\u0442 \u0432 \u0431\u043e\u044e, \u0435\u0441\u043b\u0438 \u0442\u044b \u0430\u0442\u0430\u043a\u0443\u0435\u0448\u044c \u0446\u0435\u043b\u044c.\n\n\u00a7a\u0421\u042e\u0416\u0415\u0422\u041d\u042b\u0419 \u00a78\u00b7 \u00a7f\u0414\u043b\u044f \u0437\u043d\u0430\u043a\u043e\u043c\u0441\u0442\u0432\u0430\n\u00a7e\u0413\u0415\u0420\u041e\u0418\u0427\u0415\u0421\u041a\u0418\u0419 \u00a78\u00b7 \u00a7f\u0421\u0435\u0440\u044c\u0451\u0437\u043d\u043e\u0435 \u0438\u0441\u043f\u044b\u0442\u0430\u043d\u0438\u0435\n\u00a7c\u041a\u041e\u0428\u041c\u0410\u0420 \u00a78\u00b7 \u00a7f\u041c\u0430\u043a\u0441\u0438\u043c\u0430\u043b\u044c\u043d\u0430\u044f \u043e\u043f\u0430\u0441\u043d\u043e\u0441\u0442\u044c\n\u00a78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\n\u00a77\u0412\u044b\u0431\u0435\u0440\u0438 \u0441\u043b\u043e\u0436\u043d\u043e\u0441\u0442\u044c:");
        form.addButton(new ElementButton("\u00a7l\u00a7a\u2726 \u0421\u042e\u0416\u0415\u0422\u041d\u042b\u0419\n\u00a78\u041d\u0430\u0433\u0440\u0430\u0434\u0430: 2 \u0430\u043b\u043c\u0430\u0437\u0430"));
        form.addButton(new ElementButton("\u00a7l\u00a7e\u2726 \u0413\u0415\u0420\u041e\u0418\u0427\u0415\u0421\u041a\u0418\u0419\n\u00a78\u041d\u0430\u0433\u0440\u0430\u0434\u0430: 4 \u0430\u043b\u043c\u0430\u0437\u0430"));
        form.addButton(new ElementButton("\u00a7l\u00a7c\u2620 \u041a\u041e\u0428\u041c\u0410\u0420\n\u00a78\u041d\u0430\u0433\u0440\u0430\u0434\u0430: 8 \u0430\u043b\u043c\u0430\u0437\u043e\u0432"));
        form.addButton(new ElementButton("\u00a77\u0417\u0430\u043a\u0440\u044b\u0442\u044c"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed()) {
                return;
            }
            switch (form.getResponse().getClickedButtonId()) {
                case 0: {
                    this.start(p, STORY);
                    break;
                }
                case 1: {
                    this.start(p, HERO);
                    break;
                }
                case 2: {
                    this.start(p, NIGHTMARE);
                    break;
                }
            }
        }));
        p.showFormWindow((FormWindow)form);
    }

    private void start(Player p, Difficulty d) {
        if (this.runs.containsKey(p.getUniqueId())) {
            p.sendMessage("\u00a7c\u0422\u044b \u0443\u0436\u0435 \u0443\u0447\u0430\u0441\u0442\u0432\u0443\u0435\u0448\u044c \u0432 \u0440\u0435\u0439\u0434\u0435. /raid leave");
            return;
        }
        Position spawn = this.readPosition("spawn");
        if (spawn == null) {
            p.sendMessage("\u00a7c\u0420\u0435\u0439\u0434 \u043d\u0435 \u043d\u0430\u0441\u0442\u0440\u043e\u0435\u043d. \u0410\u0434\u043c\u0438\u043d\u0438\u0441\u0442\u0440\u0430\u0442\u043e\u0440 \u0434\u043e\u043b\u0436\u0435\u043d \u0432\u044b\u043f\u043e\u043b\u043d\u0438\u0442\u044c /raid build \u0438 /raid setexit.");
            return;
        }
        RaidRun run = new RaidRun(p, d, spawn);
        this.runs.put(p.getUniqueId(), run);
        p.teleport(spawn);
        p.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7f\u0420\u0435\u0439\u0434 \u043d\u0430\u0447\u0430\u043b\u0441\u044f: " + d.title);
        p.sendMessage("\u00a77\u042d\u0442\u0430\u043f\u044b: \u0437\u0430\u0447\u0438\u0441\u0442\u043a\u0430 \u2192 \u0445\u0440\u0430\u043d\u0438\u0442\u0435\u043b\u044c \u2192 \u0434\u0440\u0435\u0432\u043d\u0438\u0439 \u0441\u0442\u0440\u0430\u0436.");
        this.spawnStage(run);
    }

    private void spawnMob(RaidRun run, String type, String name, int hp, double angle, double radius) {
        Position pos = new Position(run.center.x + Math.cos(angle) * radius, run.center.y, run.center.z + Math.sin(angle) * radius, run.center.getLevel());
        Entity mob = Entity.createEntity((String)type, (Position)pos, (Object[])new Object[0]);
        if (mob == null) {
            run.player.sendMessage("\u00a7c\u041d\u0435 \u0443\u0434\u0430\u043b\u043e\u0441\u044c \u0441\u043e\u0437\u0434\u0430\u0442\u044c \u0432\u0440\u0430\u0433\u0430: " + type);
            return;
        }
        mob.setNameTag(name);
        mob.setNameTagVisible(true);
        mob.setNameTagAlwaysVisible(true);
        if (hp > 0) {
            mob.setMaxHealth(hp);
            mob.setHealth((float)hp);
        }
        mob.spawnToAll();
        run.alive.add(mob.getId());
        run.mobs.put(mob.getId(), mob);
        this.owners.put(mob.getId(), run);
    }

    private void spawnStage(RaidRun run) {
        if (!run.player.isOnline()) {
            this.cleanup(run);
            return;
        }
        ++run.stage;
        run.alive.clear();
        run.player.sendMessage("\u00a78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501");
        if (run.stage == 1) {
            run.center = new Position(run.center.x, run.center.y, run.center.z - 10.0, run.center.getLevel());
            run.player.teleport(run.center);
            run.player.sendMessage("\u00a7b\u2694 \u0417\u0410\u041b I \u2014 \u0417\u0410\u0420\u041e\u0421\u0428\u0418\u0419 \u0412\u0425\u041e\u0414 \u00a77\u00b7 \u0420\u0430\u0437\u043e\u0440\u0438\u0442\u0435\u043b\u0438 \u0443\u0436\u0435 \u0437\u0434\u0435\u0441\u044c!");
            for (int i = 0; i < run.difficulty.adds + 2; ++i) {
                this.spawnMob(run, i % 2 == 0 ? "Zombie" : "Skeleton", "\u00a7c\u0420\u0430\u0437\u043e\u0440\u0438\u0442\u0435\u043b\u044c \u0437\u0430\u043b\u0430", 0, Math.PI * 2 * (double)i / (double)(run.difficulty.adds + 2), 4.5);
            }
        } else if (run.stage == 2) {
            run.center = new Position(run.center.x, run.center.y, run.center.z + 10.0, run.center.getLevel());
            run.player.teleport(run.center);
            run.player.sendMessage("\u00a7e\u2620 \u0417\u0410\u041b II \u2014 \u0417\u0410\u0411\u042b\u0422\u0410\u042f \u041a\u0420\u0418\u041f\u0422\u0410");
            run.player.sendMessage("\u00a77\u0425\u0440\u0430\u043d\u0438\u0442\u0435\u043b\u044c \u043f\u0440\u0438\u0437\u044b\u0432\u0430\u0435\u0442 \u043f\u0430\u0443\u043a\u043e\u0432 \u0438\u0437 \u0442\u0440\u0435\u0449\u0438\u043d.");
            this.spawnMob(run, "IronGolem", "\u00a7e\u2726 \u0425\u0420\u0410\u041d\u0418\u0422\u0415\u041b\u042c \u0420\u0423\u0418\u041d", run.difficulty.hp / 2, 0.0, 0.0);
            run.bossId = run.alive.iterator().next();
            for (int i = 0; i < run.difficulty.adds; ++i) {
                this.spawnMob(run, "Spider", "\u00a75\u041f\u0430\u0443\u043a \u0440\u0443\u0438\u043d", 0, Math.PI * 2 * (double)i / (double)run.difficulty.adds, 5.0);
            }
            this.scheduleBossMechanic(run, 2, 220);
        } else {
            run.center = new Position(run.center.x, run.center.y, run.center.z + 10.0, run.center.getLevel());
            run.player.teleport(run.center);
            run.player.sendMessage("\u00a7c\u2620 \u0417\u0410\u041b III \u2014 \u0422\u0420\u041e\u041d \u0414\u0420\u0415\u0412\u041d\u0415\u0413\u041e \u0421\u0422\u0420\u0410\u0416\u0410");
            run.player.sendMessage("\u00a77\u0411\u043e\u0441\u0441 \u043f\u0435\u0440\u0438\u043e\u0434\u0438\u0447\u0435\u0441\u043a\u0438 \u043f\u0440\u0438\u0437\u044b\u0432\u0430\u0435\u0442 \u043f\u0430\u0432\u0448\u0438\u0445 \u0432\u043e\u0438\u043d\u043e\u0432.");
            this.spawnMob(run, "IronGolem", "\u00a7c\u2620 \u0414\u0420\u0415\u0412\u041d\u0418\u0419 \u0421\u0422\u0420\u0410\u0416", run.difficulty.hp, 0.0, 0.0);
            run.bossId = run.alive.iterator().next();
            this.scheduleBossMechanic(run, 3, 200);
        }
        if (run.alive.isEmpty()) {
            run.player.sendMessage("\u00a7c\u041d\u0435 \u0443\u0434\u0430\u043b\u043e\u0441\u044c \u0441\u043e\u0437\u0434\u0430\u0442\u044c \u0432\u0440\u0430\u0433\u043e\u0432. \u0420\u0435\u0439\u0434 \u043e\u0441\u0442\u0430\u043d\u043e\u0432\u043b\u0435\u043d.");
            this.finish(run, false);
        }
    }

    private void scheduleBossMechanic(RaidRun run, int stage, int delay) {
        this.getServer().getScheduler().scheduleDelayedTask((Plugin)this, () -> {
            if (this.runs.get(run.player.getUniqueId()) != run || run.stage != stage || !run.player.isOnline() || !run.alive.contains(run.bossId)) {
                return;
            }
            if (stage == 2) {
                run.player.sendMessage("\u00a75\u2620 \u0425\u0440\u0430\u043d\u0438\u0442\u0435\u043b\u044c \u0440\u0430\u0441\u043a\u0440\u044b\u0432\u0430\u0435\u0442 \u0442\u0440\u0435\u0449\u0438\u043d\u044b \u2014 \u0438\u0437 \u0437\u0435\u043c\u043b\u0438 \u043b\u0435\u0437\u0443\u0442 \u043f\u0430\u0443\u043a\u0438!");
                for (int i = 0; i < 2; ++i) {
                    this.spawnMob(run, "Spider", "\u00a75\u041f\u043e\u0440\u043e\u0436\u0434\u0435\u043d\u0438\u0435 \u043a\u0440\u0438\u043f\u0442\u044b", 0, Math.PI * (double)i, 4.0);
                }
                this.scheduleBossMechanic(run, stage, 220);
            } else {
                run.player.sendMessage("\u00a7c\u2620 \u0414\u0440\u0435\u0432\u043d\u0438\u0439 \u0441\u0442\u0440\u0430\u0436 \u0437\u043e\u0432\u0451\u0442 \u043f\u0430\u0432\u0448\u0438\u0445! \u0423\u043d\u0438\u0447\u0442\u043e\u0436\u044c \u043f\u0440\u0438\u0441\u043b\u0443\u0436\u043d\u0438\u043a\u043e\u0432!");
                for (int i = 0; i < run.difficulty.adds; ++i) {
                    this.spawnMob(run, i % 2 == 0 ? "Zombie" : "Skeleton", "\u00a7c\u041f\u0430\u0432\u0448\u0438\u0439 \u0432\u043e\u0438\u043d", 0, Math.PI * 2 * (double)i / (double)run.difficulty.adds, 5.0);
                }
                this.scheduleBossMechanic(run, stage, 200);
            }
        }, delay);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        long id = event.getEntity().getId();
        RaidRun run = this.owners.remove(id);
        if (run == null || this.runs.get(run.player.getUniqueId()) != run) {
            return;
        }
        run.alive.remove(id);
        run.mobs.remove(id);
        if (run.alive.isEmpty()) {
            if (run.stage >= 3) {
                this.finish(run, true);
            } else {
                this.getServer().getScheduler().scheduleDelayedTask((Plugin)this, () -> {
                    if (this.runs.get(run.player.getUniqueId()) == run) {
                        this.spawnStage(run);
                    }
                }, 60);
            }
        }
    }

    private void cleanupMobs(RaidRun run) {
        for (Map.Entry<Long, Entity> e : new HashMap<Long, Entity>(run.mobs).entrySet()) {
            Entity mob = e.getValue();
            if (mob != null && !mob.isClosed()) {
                mob.close();
            }
            this.owners.remove(e.getKey());
        }
        run.mobs.clear();
        run.alive.clear();
    }

    private void cleanup(RaidRun run) {
        this.cleanupMobs(run);
        this.runs.remove(run.player.getUniqueId());
    }

    private void finish(RaidRun run, boolean success) {
        this.cleanupMobs(run);
        this.runs.remove(run.player.getUniqueId());
        if (!run.player.isOnline()) {
            return;
        }
        if (success) {
            run.player.addExperience(run.difficulty.xp);
            run.player.getInventory().addItem(new Item[]{Item.get((int)264, (Integer)0, (int)run.difficulty.diamonds)});
            run.player.getInventory().addItem(new Item[]{Item.get((int)266, (Integer)0, (int)(run.difficulty.diamonds * 3))});
            run.player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7a\u0420\u0415\u0419\u0414 \u041f\u0420\u041e\u0419\u0414\u0415\u041d!");
            run.player.sendMessage("\u00a77\u041d\u0430\u0433\u0440\u0430\u0434\u0430: \u00a7b+" + run.difficulty.xp + " XP \u00a78\u00b7 \u00a7b" + run.difficulty.diamonds + " \u0430\u043b\u043c. \u00a78\u00b7 \u00a76" + run.difficulty.diamonds * 3 + " \u0437\u043e\u043b\u043e\u0442\u0430");
        } else {
            run.player.sendMessage("\u00a7c\u0420\u0435\u0439\u0434 \u0437\u0430\u0432\u0435\u0440\u0448\u0451\u043d \u0431\u0435\u0437 \u043d\u0430\u0433\u0440\u0430\u0434\u044b.");
        }
        Position exit = this.readPosition("exit");
        if (exit != null) {
            run.player.teleport(exit);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        RaidRun run = this.runs.get(event.getPlayer().getUniqueId());
        if (run != null) {
            this.cleanup(run);
        }
    }

    private boolean hasUnifiedPermission(CommandSender sender, String permission) {
        if (sender instanceof Player player) {
            Plugin donate = this.getServer().getPluginManager().getPlugin("NEXORA_Donate");
            if (donate != null && donate.isEnabled()) {
                try {
                    Object allowed = donate.getClass().getMethod("hasPermission", java.util.UUID.class, String.class)
                        .invoke(donate, player.getUniqueId(), permission);
                    if (Boolean.TRUE.equals(allowed)) return true;
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Preserve native Nukkit permissions when the bridge is unavailable.
                }
            }
        }
        return sender.isOp() || sender.hasPermission(permission);
    }

    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("\u00a7c\u041a\u043e\u043c\u0430\u043d\u0434\u0430 \u0434\u043e\u0441\u0442\u0443\u043f\u043d\u0430 \u0442\u043e\u043b\u044c\u043a\u043e \u0438\u0433\u0440\u043e\u043a\u0443.");
            return true;
        }
        Player p = (Player)sender;
        if (args.length > 0) {
            if (args[0].equalsIgnoreCase("leave")) {
                RaidRun run = this.runs.get(p.getUniqueId());
                if (run == null) {
                    p.sendMessage("\u00a77Ты не участвуешь в рейде.");
                    return true;
                }
                this.cleanup(run);
                Position exit = this.readPosition("exit");
                if (exit != null) {
                    p.teleport(exit);
                }
                p.sendMessage("\u00a7eТы покинул рейд без награды.");
                return true;
            }
            if (!this.hasUnifiedPermission(p, "nexora.raids.admin")) {
                p.sendMessage("\u00a7c\u041d\u0435\u0434\u043e\u0441\u0442\u0430\u0442\u043e\u0447\u043d\u043e \u043f\u0440\u0430\u0432.");
                return true;
            }
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "build": {
                    this.buildRaid(p);
                    return true;
                }
                case "setspawn": {
                    this.savePosition("spawn", p);
                    return true;
                }
                case "setexit": {
                    this.savePosition("exit", p);
                    return true;
                }
                case "leave": {
                    RaidRun run = this.runs.get(p.getUniqueId());
                    if (run == null) {
                        p.sendMessage("\u00a77\u0422\u044b \u043d\u0435 \u0443\u0447\u0430\u0441\u0442\u0432\u0443\u0435\u0448\u044c \u0432 \u0440\u0435\u0439\u0434\u0435.");
                        return true;
                    }
                    this.cleanup(run);
                    Position exit = this.readPosition("exit");
                    if (exit != null) {
                        p.teleport(exit);
                    }
                    p.sendMessage("\u00a7e\u0422\u044b \u043f\u043e\u043a\u0438\u043d\u0443\u043b \u0440\u0435\u0439\u0434 \u0431\u0435\u0437 \u043d\u0430\u0433\u0440\u0430\u0434\u044b.");
                    return true;
                }
            }
            p.sendMessage("\u00a7e/raid \u00a77| \u00a7e/raid build \u00a77| \u00a7e/raid setspawn \u00a77| \u00a7e/raid setexit \u00a77| \u00a7e/raid leave");
            return true;
        }
        if (!p.hasPermission("nexora.raids.use")) {
            p.sendMessage("\u00a7c\u041d\u0435\u0442 \u043f\u0440\u0430\u0432.");
            return true;
        }
        this.openMenu(p);
        return true;
    }

    private static final class RaidRun {
        final Player player;
        final Difficulty difficulty;
        Position center;
        long bossId = -1L;
        final Map<Long, Entity> mobs = new HashMap<Long, Entity>();
        final Set<Long> alive = new HashSet<Long>();
        int stage = 0;

        RaidRun(Player player, Difficulty difficulty, Position center) {
            this.player = player;
            this.difficulty = difficulty;
            this.center = new Position(center.x, center.y, center.z, center.getLevel());
        }
    }

    private static final class Difficulty {
        final String id;
        final String title;
        final int hp;
        final int xp;
        final int diamonds;
        final int adds;

        Difficulty(String id, String title, int hp, int xp, int diamonds, int adds) {
            this.id = id;
            this.title = title;
            this.hp = hp;
            this.xp = xp;
            this.diamonds = diamonds;
            this.adds = adds;
        }
    }
}

