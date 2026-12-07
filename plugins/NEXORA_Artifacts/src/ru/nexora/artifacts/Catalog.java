package ru.nexora.artifacts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything the shop sells: 6 spheres, 6 talismans, 6 potions. Names, texts, default prices and effects. */
final class Catalog {
    enum Kind {
        SPHERE("Сферы", "Сфера"), TALISMAN("Талисманы", "Талисман"), POTION("Зелья", "Зелье");

        final String title;
        final String single;

        Kind(String title, String single) {
            this.title = title;
            this.single = single;
        }
    }

    /** One effect. dur/min are in ticks: it is given again when less than min ticks are left. */
    static final class Fx {
        final int id;
        final int amp;
        final int dur;
        final int min;

        Fx(int id, int amp, int dur, int min) {
            this.id = id;
            this.amp = amp;
            this.dur = dur;
            this.min = min;
        }
    }

    static final class Def {
        final String id;
        final Kind kind;
        final String name;
        final String[] lore;
        final int price;
        final Class<? extends Items.Art> cls;
        final Fx[] fx;

        Def(String id, Kind kind, String name, int price, Class<? extends Items.Art> cls, String[] lore, Fx... fx) {
            this.id = id;
            this.kind = kind;
            this.name = name;
            this.price = price;
            this.cls = cls;
            this.lore = lore;
            this.fx = fx;
        }

        String namespaceId() {
            return "nexora:" + id;
        }
    }

    // vanilla effect ids
    static final int SPEED = 1, SLOWNESS = 2, HASTE = 3, STRENGTH = 5, JUMP = 8, REGEN = 10, RESISTANCE = 11,
            FIRE_RES = 12, WATER = 13, NIGHT = 16, HEALTH_BOOST = 21, ABSORPTION = 22, SATURATION = 23;

    private static final Map<String, Def> BY_ID = new LinkedHashMap<>();
    private static final Map<String, Def> BY_NAMESPACE = new LinkedHashMap<>();

    /** passive effect: given for 5 s, renewed when less than 1.5 s is left */
    private static Fx on(int id, int amp) {
        return new Fx(id, amp, 100, 30);
    }

    /** night vision flickers below 10 s, so it is renewed early */
    private static Fx night() {
        return new Fx(NIGHT, 0, 400, 260);
    }

    /** drunk effect: seconds */
    private static Fx drink(int id, int amp, int seconds) {
        return new Fx(id, amp, seconds * 20, 0);
    }

    private static void add(Def d) {
        BY_ID.put(d.id, d);
        BY_NAMESPACE.put(d.namespaceId(), d);
    }

    static {
        // ---- spheres: work in the LEFT hand --------------------------------------------------------------
        add(new Def("sph_gale", Kind.SPHERE, "§l§bСфера Вихря", 600, Items.SphGale.class,
                new String[]{"§7Лёгкость ветра.", "§aПрыжок II и скорость I", "§aНет урона от падения"},
                on(JUMP, 1), on(SPEED, 0)));
        add(new Def("sph_magma", Kind.SPHERE, "§l§6Сфера Магмы", 700, Items.SphMagma.class,
                new String[]{"§7Жар земных глубин.", "§aОгнестойкость", "§aТот, кто ударил вас, загорается"},
                on(FIRE_RES, 0)));
        add(new Def("sph_lunar", Kind.SPHERE, "§l§fЛунная сфера", 800, Items.SphLunar.class,
                new String[]{"§7Свет луны в ладони.", "§aНочное зрение", "§aРегенерация I"},
                night(), on(REGEN, 0)));
        add(new Def("sph_shadow", Kind.SPHERE, "§l§5Сфера Тени", 1100, Items.SphShadow.class,
                new String[]{"§7Тень не поймать.", "§aСкорость II", "§aШанс уклониться от удара"},
                on(SPEED, 1)));
        add(new Def("sph_vampire", Kind.SPHERE, "§l§cСфера Вампира", 1500, Items.SphVampire.class,
                new String[]{"§7Жажда крови.", "§aВозвращает часть нанесённого урона", "§aкак здоровье"}));
        add(new Def("sph_titan", Kind.SPHERE, "§l§6Сфера Титана", 1800, Items.SphTitan.class,
                new String[]{"§7Сила гор.", "§aСопротивление II, +2 сердца", "§cМедлительность I"},
                on(RESISTANCE, 1), on(HEALTH_BOOST, 0), on(SLOWNESS, 0)));

        // ---- talismans: work while they lie ANYWHERE in the inventory ---------------------------------------
        add(new Def("tal_hawk", Kind.TALISMAN, "§l§bТалисман Ястреба", 500, Items.TalHawk.class,
                new String[]{"§7Зоркий и быстрый.", "§aСкорость I и прыжок I"},
                on(SPEED, 0), on(JUMP, 0)));
        add(new Def("tal_aqua", Kind.TALISMAN, "§l§3Талисман Водолаза", 400, Items.TalAqua.class,
                new String[]{"§7Вода — дом.", "§aДыхание под водой"},
                on(WATER, 0)));
        add(new Def("tal_miner", Kind.TALISMAN, "§l§6Талисман Шахтёра", 600, Items.TalMiner.class,
                new String[]{"§7Кирка поёт сама.", "§aСпешка II"},
                on(HASTE, 1)));
        add(new Def("tal_satiety", Kind.TALISMAN, "§l§eТалисман Сытости", 500, Items.TalSatiety.class,
                new String[]{"§7Голод больше не страшен.", "§aНасыщение"},
                new Fx(SATURATION, 0, 60, 20)));
        add(new Def("tal_aegis", Kind.TALISMAN, "§l§9Талисман Эгиды", 900, Items.TalAegis.class,
                new String[]{"§7Невидимый щит.", "§aСопротивление I", "§aОгнестойкость"},
                on(RESISTANCE, 0), on(FIRE_RES, 0)));
        add(new Def("tal_warlord", Kind.TALISMAN, "§l§cТалисман Воителя", 1000, Items.TalWarlord.class,
                new String[]{"§7Сила в каждом ударе.", "§aСила I"},
                on(STRENGTH, 0)));

        // ---- potions: right click to drink ---------------------------------------------------------------
        add(new Def("pot_rage", Kind.POTION, "§l§cЗелье Ярости", 150, Items.PotRage.class,
                new String[]{"§aСила II и скорость I", "§760 секунд"},
                drink(STRENGTH, 1, 60), drink(SPEED, 0, 60)));
        add(new Def("pot_swift", Kind.POTION, "§l§bЗелье Стремительности", 120, Items.PotSwift.class,
                new String[]{"§aСкорость III и прыжок II", "§790 секунд"},
                drink(SPEED, 2, 90), drink(JUMP, 1, 90)));
        add(new Def("pot_stone", Kind.POTION, "§l§7Зелье Каменной кожи", 150, Items.PotStone.class,
                new String[]{"§aСопротивление II", "§cМедлительность I", "§760 секунд"},
                drink(RESISTANCE, 1, 60), drink(SLOWNESS, 0, 60)));
        add(new Def("pot_heal", Kind.POTION, "§l§dЭликсир Жизни", 200, Items.PotHeal.class,
                new String[]{"§aМгновенно лечит до полного здоровья", "§aРегенерация III, поглощение II"},
                drink(REGEN, 2, 15), drink(ABSORPTION, 1, 120)));
        add(new Def("pot_dive", Kind.POTION, "§l§9Зелье Глубины", 100, Items.PotDive.class,
                new String[]{"§aДыхание под водой и ночное зрение", "§75 минут"},
                drink(WATER, 0, 300), drink(NIGHT, 0, 300)));
        add(new Def("pot_fire", Kind.POTION, "§l§6Огненная душа", 130, Items.PotFire.class,
                new String[]{"§aОгнестойкость на 5 минут", "§aСила I на 60 секунд"},
                drink(FIRE_RES, 0, 300), drink(STRENGTH, 0, 60)));
    }

    private Catalog() {
    }

    static Def get(String id) {
        return BY_ID.get(id);
    }

    static Def byNamespace(String namespaceId) {
        return namespaceId == null ? null : BY_NAMESPACE.get(namespaceId);
    }

    static List<Def> all() {
        return Collections.unmodifiableList(new ArrayList<>(BY_ID.values()));
    }

    static List<Def> of(Kind kind) {
        List<Def> out = new ArrayList<>();
        for (Def d : BY_ID.values()) {
            if (d.kind == kind) {
                out.add(d);
            }
        }
        return out;
    }
}
