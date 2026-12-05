package ru.nexora.cases;

import cn.nukkit.Player;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Sound;
import cn.nukkit.level.particle.Particle;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.scheduler.Task;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The opening animation of a case: a roulette in a chest window. Nine rewards run through the middle row and slow
 * down until the prize stops under the pointer, the frame changes colors, there are sounds and particles around the
 * physical chest, and the finish is colored by the rarity of the prize. The prize is chosen before the animation
 * starts and is handed out at the reveal, so closing the window never loses it.
 */
final class Roulette {
    /** How many positions the strip moves before it stops. */
    private static final int STEPS = 40;
    /** Ticks to wait before every step: fast at the start, slower and slower at the end. */
    private static final int[] SLOWDOWN = {1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            2, 2, 2, 2, 2, 2, 2, 2, 3, 3, 3, 3, 3, 4, 4, 4, 6, 6, 9, 14};
    private static final int REVEAL_TICKS = 70;
    private static final int CENTER = 4;
    /** Colors of the stained glass pane that run along the frame while the roulette spins. */
    private static final int[] RAINBOW = {14, 1, 4, 5, 3, 11, 10, 2};

    enum Rarity {
        COMMON("§7", "Обычная", 7),
        UNCOMMON("§a", "Необычная", 5),
        RARE("§b", "Редкая", 3),
        EPIC("§d", "Эпическая", 10),
        LEGENDARY("§6", "Легендарная", 4);

        final String color;
        final String title;
        final int pane;

        Rarity(String color, String title, int pane) {
            this.color = color;
            this.title = title;
            this.pane = pane;
        }

        boolean atLeast(Rarity other) {
            return ordinal() >= other.ordinal();
        }
    }

    /** One position of the strip. */
    record Entry(Item icon, String name, Rarity rarity) {
        String shown() {
            return name.contains("§") ? name : rarity.color + name;
        }
    }

    private enum Phase {
        WAIT, SPIN, REVEAL
    }

    /** The state of one opening. */
    static final class Run {
        final String caseTitle;
        final List<Entry> strip = new ArrayList<>();
        final Entry winner;
        Phase phase = Phase.WAIT;
        int step;
        int wait;
        int age;

        Run(String caseTitle, Entry winner) {
            this.caseTitle = caseTitle;
            this.winner = winner;
        }
    }

    private final PluginBase plugin;
    private final Random random = new Random();
    private final Map<UUID, Run> runs = new HashMap<>();
    private ChestService chest;

    Roulette(PluginBase plugin) {
        this.plugin = plugin;
    }

    void bind(ChestService chest) {
        this.chest = chest;
    }

    // ------------------------------------------------------------------ rarity and icons

    static Rarity rarityOf(int weight, long total) {
        double share = total <= 0 ? 1 : (double) weight / total;
        if (share <= 0.025) {
            return Rarity.LEGENDARY;
        }
        if (share <= 0.06) {
            return Rarity.EPIC;
        }
        if (share <= 0.11) {
            return Rarity.RARE;
        }
        if (share <= 0.18) {
            return Rarity.UNCOMMON;
        }
        return Rarity.COMMON;
    }

    private static final Map<String, String[]> RANK_ICONS = Map.of(
            "nova", new String[]{"minecraft:emerald", "388"},
            "pulse", new String[]{"minecraft:diamond", "264"},
            "vortex", new String[]{"minecraft:amethyst_shard", "771"},
            "eclipse", new String[]{"minecraft:ender_eye", "381"},
            "astral", new String[]{"minecraft:nether_star", "399"},
            "phantom", new String[]{"minecraft:phantom_membrane", "470"},
            "sovereign", new String[]{"minecraft:netherite_ingot", "742"},
            "infinity", new String[]{"minecraft:dragon_egg", "122"});

    /** The icon of a reward: the "icon" of the config, otherwise a guess by the type of the reward. */
    static Item iconFor(Map<?, ?> reward) {
        String icon = String.valueOf(reward.get("icon") == null ? "" : reward.get("icon"));
        if (!icon.isBlank()) {
            Item item = ChestIcons.named(icon, 0, 0);
            if (ChestIcons.valid(item)) {
                return item;
            }
            if (icon.contains(":t_")) {
                return ChestIcons.named("minecraft:totem_of_undying", 450, 0);
            }
            if (icon.contains(":p_")) {
                return ChestIcons.named("minecraft:experience_bottle", 384, 0);
            }
            if (icon.contains(":o_")) {
                return ChestIcons.named("minecraft:heart_of_the_sea", 467, 0);
            }
        }
        String type = String.valueOf(reward.get("type")).toLowerCase();
        if (type.equals("donate_rank")) {
            String[] pair = RANK_ICONS.get(String.valueOf(reward.get("rank")).toLowerCase());
            if (pair != null) {
                return ChestIcons.named(pair[0], Integer.parseInt(pair[1]), 0);
            }
            return ChestIcons.named("minecraft:nether_star", 399, 0);
        }
        if (type.equals("case_key")) {
            return ChestIcons.named("minecraft:tripwire_hook", 131, 0);
        }
        String text = String.valueOf(reward.get("name")).replaceAll("[^0-9]", "");
        int amount = 0;
        try {
            amount = text.isEmpty() ? 0 : Integer.parseInt(text);
        } catch (NumberFormatException ignored) {
            // an icon is only decoration
        }
        if (amount >= 2500) {
            return ChestIcons.named("minecraft:emerald_block", 133, 0);
        }
        if (amount >= 500) {
            return ChestIcons.named("minecraft:gold_block", 41, 0);
        }
        if (amount >= 100) {
            return ChestIcons.named("minecraft:gold_ingot", 266, 0);
        }
        return ChestIcons.named("minecraft:gold_nugget", 371, 0);
    }

    // ------------------------------------------------------------------ start

    boolean running(Player player) {
        return runs.containsKey(player.getUniqueId());
    }

    /**
     * Starts the roulette. onReveal runs when the prize has stopped (it hands the prize out), onEnd when everything
     * is over (to free the player for the next opening).
     */
    void start(Player player, String caseTitle, List<Map> rewards, Map winner, Vector3 center,
               Runnable onReveal, Runnable onEnd) {
        long total = 0;
        for (Map reward : rewards) {
            total += Math.max(0, weightOf(reward));
        }
        List<Entry> pool = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        Entry win = null;
        for (Map reward : rewards) {
            int weight = Math.max(0, weightOf(reward));
            Entry entry = new Entry(iconOf(reward), String.valueOf(reward.getOrDefault("name", "Сюрприз")),
                    rarityOf(weight, total));
            pool.add(entry);
            weights.add(weight);
            if (reward == winner) {
                win = entry;
            }
        }
        if (win == null) {
            win = new Entry(iconOf(winner), String.valueOf(winner.getOrDefault("name", "Сюрприз")),
                    rarityOf(Math.max(0, weightOf(winner)), total));
        }
        Run run = new Run(caseTitle, win);
        for (int i = 0; i < STEPS + 9; i++) {
            run.strip.add(i == STEPS + CENTER ? win : pick(pool, weights));
        }
        runs.put(player.getUniqueId(), run);
        chest.open(player, run);
        new Ticker(player, run, center, onReveal, onEnd).start();
    }

    private static int weightOf(Map<?, ?> reward) {
        Object value = reward.get("weight");
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException error) {
            return 1;
        }
    }

    private static Item iconOf(Map<?, ?> reward) {
        return iconFor(reward);
    }

    private Entry pick(List<Entry> pool, List<Integer> weights) {
        int total = 0;
        for (int weight : weights) {
            total += weight;
        }
        if (total <= 0) {
            return pool.get(random.nextInt(pool.size()));
        }
        int roll = ThreadLocalRandom.current().nextInt(total);
        for (int i = 0; i < pool.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) {
                return pool.get(i);
            }
        }
        return pool.get(pool.size() - 1);
    }

    // ------------------------------------------------------------------ drawing

    /** Draws the window of the roulette (called by the chest service after every change). */
    void draw(Player player, ChestWindow window) {
        if (!(window.state instanceof Run run)) {
            return;
        }
        boolean revealed = run.phase == Phase.REVEAL;
        int tone = revealed ? run.winner.rarity().pane : -1;
        for (int i = 0; i < 9; i++) {
            Item top = pane(revealed ? flash(run, i, tone) : RAINBOW[(run.step + i) % RAINBOW.length]);
            Item bottom = pane(revealed ? flash(run, i + 1, tone) : RAINBOW[(run.step + 8 - i) % RAINBOW.length]);
            window.set(i, top, null);
            window.set(18 + i, bottom, null);
        }
        window.set(4, ChestIcons.make(ChestIcons.arrow(), "§e§l▼ Твой приз ▼"), null);
        window.set(22, ChestIcons.make(ChestIcons.arrow(), "§e§l▲ Твой приз ▲"), null);
        for (int i = 0; i < 9; i++) {
            Entry entry = revealed ? null : run.strip.get(run.step + i);
            if (revealed) {
                if (i == CENTER) {
                    window.set(9 + i, ChestIcons.make(run.winner.icon(), run.winner.shown(),
                            "§7Редкость: " + run.winner.rarity().color + run.winner.rarity().title), null);
                } else {
                    window.set(9 + i, pane(i % 2 == run.age / 2 % 2 ? tone : 7), null);
                }
            } else {
                window.set(9 + i, ChestIcons.make(entry.icon(), entry.shown(),
                        "§7Редкость: " + entry.rarity().color + entry.rarity().title), null);
            }
        }
        window.set(40, ChestIcons.make(ChestIcons.paper(), run.caseTitle,
                revealed ? "§aПриз получен!" : "§7Крутится рулетка..."), null);
        if (revealed) {
            window.set(31, ChestIcons.make(run.winner.icon(), "§f§lТвоя награда: " + run.winner.shown(),
                    "§7Редкость: " + run.winner.rarity().color + run.winner.rarity().title), null);
        }
    }

    private static int flash(Run run, int index, int tone) {
        return (run.age / 2 + index) % 2 == 0 ? tone : 0;
    }

    private static final String[] COLORS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};

    private static Item pane(int meta) {
        int color = Math.floorMod(meta, COLORS.length);
        return ChestIcons.make(ChestIcons.named("minecraft:" + COLORS[color] + "_stained_glass_pane", 160, color), "§8 ");
    }

    // ------------------------------------------------------------------ the animation

    private final class Ticker extends Task {
        private final Player player;
        private final Run run;
        private final Vector3 center;
        private final Runnable onReveal;
        private final Runnable onEnd;
        private boolean done;

        Ticker(Player player, Run run, Vector3 center, Runnable onReveal, Runnable onEnd) {
            this.player = player;
            this.run = run;
            this.center = center != null ? center : new Vector3(player.getX(), player.getY() + 1, player.getZ());
            this.onReveal = onReveal;
            this.onEnd = onEnd;
        }

        void start() {
            plugin.getServer().getScheduler().scheduleRepeatingTask(plugin, this, 1);
        }

        @Override
        public void onRun(int currentTick) {
            try {
                tick();
            } catch (RuntimeException error) {
                plugin.getLogger().warning("Анимация кейса сломалась: " + error);
                finishNow();
            }
        }

        private void tick() {
            if (done) {
                return;
            }
            run.age++;
            if (!player.isOnline()) {
                finishNow();
                return;
            }
            switch (run.phase) {
                case WAIT -> {
                    // wait for the window (the open is delayed by a few ticks), but not forever
                    if (chest.window(player) != null || run.age > 40) {
                        run.phase = Phase.SPIN;
                        run.age = 0;
                        run.wait = 1;
                        sound(Sound.RANDOM_CHESTOPEN, 1f, 1f);
                    }
                }
                case SPIN -> {
                    spin();
                    orbit();
                    if (--run.wait > 0) {
                        return;
                    }
                    if (run.step < STEPS) {
                        run.step++;
                        float pitch = 0.7f + 1.3f * run.step / STEPS;
                        sound(run.step > STEPS - 6 ? Sound.NOTE_HARP : Sound.RANDOM_CLICK, 0.8f, pitch);
                        run.wait = SLOWDOWN[Math.min(SLOWDOWN.length - 1, run.step - 1)];
                        if (chest.window(player) != null) {
                            chest.redraw(player);
                        } else {
                            Entry now = run.strip.get(run.step + CENTER);
                            player.sendPopup("§8» " + now.shown() + " §8«");
                        }
                    } else {
                        reveal();
                    }
                }
                case REVEAL -> {
                    if (run.age % 2 == 0 && chest.window(player) != null) {
                        chest.redraw(player);
                    }
                    if (run.age % 4 == 0 && run.age <= 24) {
                        burst(run.age / 4);
                    }
                    if (run.age >= REVEAL_TICKS) {
                        finishNow();
                    }
                }
            }
        }

        private void spin() {
            // nothing to draw here: the strip moves on the steps, the frame colors move with them
        }

        private void reveal() {
            run.phase = Phase.REVEAL;
            run.age = 0;
            Rarity rarity = run.winner.rarity();
            try {
                onReveal.run();
            } catch (RuntimeException error) {
                plugin.getLogger().warning("Не удалось выдать награду кейса: " + error);
            }
            sound(rarity.atLeast(Rarity.RARE) ? Sound.RANDOM_LEVELUP : Sound.RANDOM_ORB, 1f, 1f);
            if (rarity.atLeast(Rarity.EPIC)) {
                sound(Sound.RANDOM_TOTEM, 1f, 1f);
                sound(Sound.FIREWORK_BLAST, 1f, 1f);
            }
            player.sendTitle("§l" + rarity.color + "✦ " + rarity.title.toUpperCase() + " ✦", "§f" + run.winner.shown(),
                    5, 60, 15);
            if (chest.window(player) != null) {
                chest.redraw(player);
            }
        }

        private void finishNow() {
            if (done) {
                return;
            }
            done = true;
            cancel();
            try {
                if (run.phase != Phase.REVEAL) {
                    // the player left or the animation broke before the reveal: the prize must not be lost
                    onReveal.run();
                }
                if (chest.window(player) != null) {
                    chest.close(player);
                }
            } catch (RuntimeException error) {
                plugin.getLogger().warning("Не удалось закончить кейс: " + error);
            } finally {
                runs.remove(player.getUniqueId());
                try {
                    onEnd.run();
                } catch (RuntimeException ignored) {
                    // the opening is over anyway
                }
            }
        }

        private void sound(Sound sound, float volume, float pitch) {
            if (player.isOnline() && player.getLevel() != null) {
                player.getLevel().addSound(center, sound, volume, pitch, new Player[]{player});
            }
        }

        /** A spiral of particles around the physical chest while the roulette spins. */
        private void orbit() {
            Level level = player.getLevel();
            if (level == null) {
                return;
            }
            int frame = run.step * 3 + run.age;
            String type = switch (run.step % 3) {
                case 0 -> "FlameParticle";
                case 1 -> "EnchantmentTableParticle";
                default -> "CriticalParticle";
            };
            for (int i = 0; i < 6; i++) {
                double angle = frame * 0.34 + Math.PI * 2 * i / 6.0;
                double radius = 0.8 + 0.1 * Math.sin(frame * 0.4 + i);
                double height = 0.15 + 0.9 * ((frame * 0.05 + i / 6.0) % 1.0);
                emit(level, type, new Vector3(center.x + Math.cos(angle) * radius, center.y + height,
                        center.z + Math.sin(angle) * radius));
            }
        }

        /** Rings that fly up from the chest when the prize is shown; the bigger the rarity, the more of them. */
        private void burst(int index) {
            Level level = player.getLevel();
            if (level == null) {
                return;
            }
            Rarity rarity = run.winner.rarity();
            String type = switch (rarity) {
                case COMMON -> "HappyVillagerParticle";
                case UNCOMMON -> "EnchantmentTableParticle";
                case RARE -> "CriticalParticle";
                case EPIC -> "PortalParticle";
                case LEGENDARY -> index % 2 == 0 ? "FlameParticle" : "HeartParticle";
            };
            int count = 10 + rarity.ordinal() * 4;
            double radius = 0.5 + index * 0.22;
            for (int i = 0; i < count; i++) {
                double angle = Math.PI * 2 * i / count + index * 0.4;
                emit(level, type, new Vector3(center.x + Math.cos(angle) * radius, center.y + 0.2 + index * 0.18,
                        center.z + Math.sin(angle) * radius));
            }
        }
    }

    private static void emit(Level level, String simpleName, Vector3 position) {
        try {
            Class<?> type = Class.forName("cn.nukkit.level.particle." + simpleName);
            Object particle = type.getConstructor(Vector3.class).newInstance(position);
            if (particle instanceof Particle real) {
                level.addParticle(real);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // particles are decoration and must never block a prize
        }
    }
}
