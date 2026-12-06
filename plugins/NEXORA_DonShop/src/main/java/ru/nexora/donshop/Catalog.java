package ru.nexora.donshop;

import cn.nukkit.item.Item;
import cn.nukkit.item.enchantment.Enchantment;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.potion.Effect;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Everything the donate shop sells: talismans, swords, armor sets and orbs. The buffs of the items live here as
 * data (Fx lists and the set bonuses), the Buffs class only applies them. Every item carries the NBT tag
 * "nexora_don" with its id, that is how the plugin recognises it later.
 */
final class Catalog {
    static final String TAG = "nexora_don";

    /** A potion effect given by an item: effect id and amplifier (0 = level I). */
    record Fx(int effect, int amp) {
    }

    enum Category {
        TALISMAN("§l§dТалисманы", "Пассивные баффы, пока лежат в инвентаре", "minecraft:magma_cream", 378),
        SWORD("§l§cМечи", "Зачарованные мечи с особыми ударами", "minecraft:netherite_sword", 743),
        ARMOR("§l§bНаборы брони", "Полные комплекты с бонусом за все 4 части", "minecraft:netherite_chestplate", 749),
        ORB("§l§aСферы", "Кладутся в левую руку и дают баффы", "minecraft:heart_of_the_sea", 467),
        POTION("§l§5Зелья", "Одноразовые эликсиры с мощными баффами", "minecraft:experience_bottle", 384);

        final String title;
        final String hint;
        final String iconName;
        final int iconId;

        Category(String title, String hint, String iconName, int iconId) {
            this.title = title;
            this.hint = hint;
            this.iconName = iconName;
            this.iconId = iconId;
        }

        Item icon() {
            Item custom = this == TALISMAN ? CustomItems.create("t_immortal")
                    : this == ORB ? CustomItems.create("o_life")
                    : this == POTION ? CustomItems.create("p_phoenix") : null;
            return custom != null ? custom : plainIcon(iconName, iconId);
        }
    }

    /** One shop position. factory builds a fresh set of items (several for an armor set) on every call. */
    record Good(String id, Category category, String name, String summary, List<String> buffs, int price,
                Supplier<List<Item>> factory) {
        Item icon() {
            List<Item> items = factory.get();
            return items.isEmpty() ? ChestIcons.paper() : items.get(0);
        }
    }

    // ------------------------------------------------------------------ buff data

    /** An effect of an elixir: effect id, amplifier (0 = level I) and duration in seconds. */
    record Brew(int effect, int amp, int seconds) {
    }

    /** Elixirs: effects when drunk. p_phoenix additionally heals fully (see Buffs.drink). */
    static final Map<String, List<Brew>> POTION_FX = new LinkedHashMap<>();
    /** How many bottles one purchase gives. */
    static final int POTION_PACK = 3;
    static final Map<String, List<Fx>> TALISMAN_FX = new LinkedHashMap<>();
    static final Map<String, List<Fx>> ORB_FX = new LinkedHashMap<>();
    static final Map<String, List<Fx>> SET_FX = new LinkedHashMap<>();
    /** Part of the damage that remains after the armor which a full set takes away. */
    static final Map<String, Double> SET_CUT = new LinkedHashMap<>();

    static {
        TALISMAN_FX.put("t_phoenix", List.of(new Fx(Effect.HEALTH_BOOST, 0), new Fx(Effect.FIRE_RESISTANCE, 0)));
        TALISMAN_FX.put("t_wind", List.of(new Fx(Effect.SPEED, 0), new Fx(Effect.JUMP, 1)));
        TALISMAN_FX.put("t_titan", List.of(new Fx(Effect.STRENGTH, 0), new Fx(Effect.HASTE, 0)));
        TALISMAN_FX.put("t_deep", List.of(new Fx(Effect.NIGHT_VISION, 0), new Fx(Effect.WATER_BREATHING, 0)));
        TALISMAN_FX.put("t_guardian", List.of(new Fx(Effect.RESISTANCE, 0)));
        TALISMAN_FX.put("t_hunter", List.of(new Fx(Effect.SPEED, 0), new Fx(Effect.NIGHT_VISION, 0)));
        TALISMAN_FX.put("t_sage", List.of(new Fx(Effect.REGENERATION, 0), new Fx(Effect.HASTE, 0)));

        ORB_FX.put("o_life", List.of(new Fx(Effect.REGENERATION, 0)));
        ORB_FX.put("o_storm", List.of(new Fx(Effect.SPEED, 1), new Fx(Effect.JUMP, 0)));
        ORB_FX.put("o_fury", List.of(new Fx(Effect.STRENGTH, 0), new Fx(Effect.HASTE, 0)));
        ORB_FX.put("o_abyss", List.of(new Fx(Effect.NIGHT_VISION, 0), new Fx(Effect.WATER_BREATHING, 0)));
        ORB_FX.put("o_miner", List.of(new Fx(Effect.HASTE, 1), new Fx(Effect.NIGHT_VISION, 0)));
        ORB_FX.put("o_ember", List.of(new Fx(Effect.FIRE_RESISTANCE, 0)));

        SET_FX.put("a_dragon", List.of(new Fx(Effect.FIRE_RESISTANCE, 0), new Fx(Effect.HEALTH_BOOST, 0)));
        SET_FX.put("a_shadow", List.of(new Fx(Effect.SPEED, 1), new Fx(Effect.JUMP, 0)));
        SET_FX.put("a_titan", List.of(new Fx(Effect.HEALTH_BOOST, 1)));

        POTION_FX.put("p_berserk", List.of(new Brew(Effect.STRENGTH, 1, 180), new Brew(Effect.HASTE, 1, 180)));
        POTION_FX.put("p_cheetah", List.of(new Brew(Effect.SPEED, 2, 240), new Brew(Effect.JUMP, 2, 240)));
        POTION_FX.put("p_phoenix", List.of(new Brew(Effect.REGENERATION, 2, 20), new Brew(Effect.ABSORPTION, 3, 120),
                new Brew(Effect.FIRE_RESISTANCE, 0, 300)));
        POTION_FX.put("p_miner", List.of(new Brew(Effect.HASTE, 2, 300), new Brew(Effect.NIGHT_VISION, 0, 480)));
        POTION_FX.put("p_dragon", List.of(new Brew(Effect.RESISTANCE, 2, 90), new Brew(Effect.FIRE_RESISTANCE, 0, 300),
                new Brew(Effect.STRENGTH, 0, 90)));
        POTION_FX.put("p_ghost", List.of(new Brew(Effect.INVISIBILITY, 0, 180), new Brew(Effect.SPEED, 1, 180),
                new Brew(Effect.NIGHT_VISION, 0, 180)));

        SET_CUT.put("a_dragon", 0.12);
        SET_CUT.put("a_shadow", 0.08);
        SET_CUT.put("a_titan", 0.10);
    }

    // ------------------------------------------------------------------ catalog

    private static final List<Good> GOODS = new ArrayList<>();

    static {
        // ---- talismans
        GOODS.add(new Good("t_phoenix", Category.TALISMAN, "§6§lТалисман Феникса",
                "Пламя, которое не даёт сгореть", List.of(
                "§e▸ Прилив здоровья I §7(+2 сердца)", "§e▸ Огнестойкость"), 700,
                () -> List.of(talisman("minecraft:magma_cream", 378, "§6§lТалисман Феникса", "t_phoenix",
                        "§e▸ Прилив здоровья I §7(+2 сердца)", "§e▸ Огнестойкость"))));
        GOODS.add(new Good("t_wind", Category.TALISMAN, "§b§lТалисман Ветра",
                "Лёгкость птицы", List.of(
                "§e▸ Скорость I", "§e▸ Прыгучесть II", "§e▸ Нет урона от падения"), 600,
                () -> List.of(talisman("minecraft:feather", 288, "§b§lТалисман Ветра", "t_wind",
                        "§e▸ Скорость I", "§e▸ Прыгучесть II", "§e▸ Нет урона от падения"))));
        GOODS.add(new Good("t_titan", Category.TALISMAN, "§c§lТалисман Титана",
                "Сила гор в одном камне", List.of(
                "§e▸ Сила I", "§e▸ Спешка I"), 900,
                () -> List.of(talisman("minecraft:netherite_ingot", 742, "§c§lТалисман Титана", "t_titan",
                        "§e▸ Сила I", "§e▸ Спешка I"))));
        GOODS.add(new Good("t_deep", Category.TALISMAN, "§3§lТалисман Глубин",
                "Тьма и вода ему не помеха", List.of(
                "§e▸ Ночное зрение", "§e▸ Подводное дыхание"), 500,
                () -> List.of(talisman("minecraft:prismarine_crystals", 422, "§3§lТалисман Глубин", "t_deep",
                        "§e▸ Ночное зрение", "§e▸ Подводное дыхание"))));
        GOODS.add(new Good("t_immortal", Category.TALISMAN, "§d§lПечать Бессмертия",
                "Один раз спасает от смерти", List.of(
                "§e▸ Спасает от смертельного удара", "§e▸ Лечит до половины здоровья",
                "§e▸ Регенерация II и защита на 3 сек.", "§e▸ Перезарядка: 10 минут"), 2500,
                () -> List.of(talisman("minecraft:nether_star", 399, "§d§lПечать Бессмертия", "t_immortal",
                        "§e▸ Спасает от смертельного удара", "§e▸ Лечит до половины здоровья",
                        "§e▸ Регенерация II и защита на 3 сек.", "§e▸ Перезарядка: 10 минут"))));

        GOODS.add(new Good("t_guardian", Category.TALISMAN, "§a§lЗнак Стража",
                "Спокойствие древнего хранителя", List.of("§e▸ Сопротивление I"), 950,
                () -> List.of(talisman("minecraft:shield", 513, "§a§lЗнак Стража", "t_guardian",
                        "§e▸ Сопротивление I"))));
        GOODS.add(new Good("t_hunter", Category.TALISMAN, "§2§lКлык Охотника",
                "След виден даже в темноте", List.of("§e▸ Скорость I", "§e▸ Ночное зрение"), 750,
                () -> List.of(talisman("minecraft:compass", 345, "§2§lКлык Охотника", "t_hunter",
                        "§e▸ Скорость I", "§e▸ Ночное зрение"))));
        GOODS.add(new Good("t_sage", Category.TALISMAN, "§d§lПечать Мудреца",
                "Поддерживает силы в долгом бою", List.of("§e▸ Регенерация I", "§e▸ Спешка I"), 1100,
                () -> List.of(talisman("minecraft:echo_shard", 770, "§d§lПечать Мудреца", "t_sage",
                        "§e▸ Регенерация I", "§e▸ Спешка I"))));

        // ---- swords
        GOODS.add(new Good("s_dawn", Category.SWORD, "§6§lКлинок Рассвета",
                "Каждый удар лечит хозяина", List.of(
                "§7Острота VI · Добыча III · Починка · Прочность III",
                "§6▸ Свет зари: каждый удар лечит на ½ сердца",
                "§6▸ Рассвет: 15% шанс Регенерации II и Скорости"), 1600,
                () -> List.of(sword("minecraft:netherite_sword", 743, "§6§lКлинок Рассвета", "s_dawn",
                        new String[]{"§7Острота VI · Добыча III · Починка · Прочность III",
                                "§6▸ Свет зари: каждый удар лечит на ½ сердца",
                                "§6▸ Рассвет: 15% шанс Регенерации II и Скорости"},
                        new int[][]{{Enchantment.ID_DAMAGE_ALL, 5}, {Enchantment.ID_LOOTING, 3},
                                {Enchantment.ID_MENDING, 1}, {Enchantment.ID_DURABILITY, 3}}))));

        GOODS.add(new Good("s_nova", Category.SWORD, "§d§lКлинок Нова",
                "Сила звёзд заключена в клинке", List.of(
                "§7Острота VII · Добыча III · Прочность III",
                "§d▸ Сила II · Казнь II",
                "§d▸ Огненный клинок II"), 1900,
                () -> List.of(sword("minecraft:netherite_sword", 743, "§d§lКлинок Нова", "s_nova",
                        new String[]{"§7Острота VII · Добыча III · Прочность III",
                                "§d▸ Сила II · Казнь II",
                                "§d▸ Огненный клинок II"},
                        new int[][]{{Enchantment.ID_DAMAGE_ALL, 5}, {Enchantment.ID_LOOTING, 3},
                                {Enchantment.ID_DURABILITY, 3}}))));

        GOODS.add(new Good("s_frost", Category.SWORD, "§b§lЛедяной Клык",
                "Враг не уйдёт от холодной стали", List.of(
                "§7Острота VIII · Добыча III · Прочность III",
                "§b▸ Обморожение: каждый удар замедляет врага",
                "§b▸ Ледяной плен: 25% шанс сильного замедления"), 1500,
                () -> List.of(sword("minecraft:netherite_sword", 743, "§b§lЛедяной Клык", "s_frost",
                        new String[]{"§7Острота VIII · Добыча III · Прочность III",
                                "§b▸ Обморожение: каждый удар замедляет врага",
                                "§b▸ Ледяной плен: 25% шанс сильного замедления"},
                        new int[][]{{Enchantment.ID_DAMAGE_ALL, 5}, {Enchantment.ID_LOOTING, 3}, {Enchantment.ID_DURABILITY, 3}}))));
        GOODS.add(new Good("s_storm", Category.SWORD, "§e§lГромовой Раскол",
                "Удар, после которого гремит небо", List.of(
                "§7Острота IX · Возгорание I · Отдача II · Прочность III",
                "§e▸ Раскат: 20% шанс +4 урона и замедление врага"), 1800,
                () -> List.of(sword("minecraft:netherite_sword", 743, "§e§lГромовой Раскол", "s_storm",
                        new String[]{"§7Острота IX · Возгорание I · Отдача II · Прочность III",
                                "§e▸ Раскат: 20% шанс +4 урона и замедление врага"},
                        new int[][]{{Enchantment.ID_DAMAGE_ALL, 5}, {Enchantment.ID_FIRE_ASPECT, 1},
                                {Enchantment.ID_KNOCKBACK, 2}, {Enchantment.ID_DURABILITY, 3}}))));
        GOODS.add(new Good("s_abyss", Category.SWORD, "§5§lКлинок Бездны",
                "Пьёт жизнь врагов", List.of(
                "§7Острота X · Добыча III · Прочность III",
                "§5▸ Иссушение: 30% шанс наложить иссушение",
                "§5▸ Вампиризм: 15% урона возвращается тебе"), 2200,
                () -> List.of(sword("minecraft:netherite_sword", 743, "§5§lКлинок Бездны", "s_abyss",
                        new String[]{"§7Острота X · Добыча III · Прочность III",
                                "§5▸ Иссушение: 30% шанс наложить иссушение",
                                "§5▸ Вампиризм: 15% урона возвращается тебе"},
                        new int[][]{{Enchantment.ID_DAMAGE_ALL, 5}, {Enchantment.ID_LOOTING, 3}, {Enchantment.ID_DURABILITY, 3}}))));
        // ---- armor sets
        GOODS.add(new Good("a_shadow", Category.ARMOR, "§8§lТеневая Кольчуга",
                "Тише тени, быстрее ветра", List.of(
                "§7Кастомная защита VI · Прочность III на каждой части",
                "§6Бонус полного комплекта:", "§e▸ Скорость II", "§e▸ Прыгучесть I", "§e▸ Урон по тебе −8%"), 3000,
                () -> armorSet("a_shadow", "minecraft:netherite_", 748, "Тени", "§8§l",
                        new String[]{"§6Бонус полного комплекта:", "§e▸ Скорость II", "§e▸ Прыгучесть I", "§e▸ Урон по тебе −8%"},
                        new int[][]{{Enchantment.ID_PROTECTION_ALL, 3}, {Enchantment.ID_DURABILITY, 3}})));
        GOODS.add(new Good("a_titan", Category.ARMOR, "§b§lБроня Титана",
                "Тяжёлая, прочная, колючая", List.of(
                "§7Кастомная защита VIII · Шипы III · Прочность III на каждой части",
                "§6Бонус полного комплекта:", "§e▸ Прилив здоровья II §7(+4 сердца)", "§e▸ Урон по тебе −10%"), 3800,
                () -> armorSet("a_titan", "minecraft:netherite_", 748, "Титана", "§b§l",
                        new String[]{"§6Бонус полного комплекта:", "§e▸ Прилив здоровья II §7(+4 сердца)", "§e▸ Урон по тебе −10%"},
                        new int[][]{{Enchantment.ID_PROTECTION_ALL, 4}, {Enchantment.ID_THORNS, 3}, {Enchantment.ID_DURABILITY, 3}})));

        GOODS.add(new Good("a_dragon", Category.ARMOR, "§5§lДоспех Дракона",
                "Чешуя, которую не берёт огонь", List.of(
                "§7Кастомная защита X · Починка · Прочность III на каждой части",
                "§6Бонус полного комплекта:", "§e▸ Урон по тебе −12%", "§e▸ Огнестойкость",
                "§e▸ Прилив здоровья I §7(+2 сердца)"), 4500,
                () -> armorSet("a_dragon", "minecraft:netherite_", 748, "Дракона", "§5§l",
                        new String[]{"§6Бонус полного комплекта:", "§e▸ Урон по тебе −12%", "§e▸ Огнестойкость",
                                "§e▸ Прилив здоровья I §7(+2 сердца)"},
                        new int[][]{{Enchantment.ID_PROTECTION_ALL, 4}, {Enchantment.ID_MENDING, 1}, {Enchantment.ID_DURABILITY, 3}})));
        // ---- orbs
        GOODS.add(new Good("o_life", Category.ORB, "§c§lСфера Жизни",
                "Бьётся, как живое сердце", List.of("§e▸ Регенерация I"), 600,
                () -> List.of(orb("minecraft:heart_of_the_sea", 467, "§c§lСфера Жизни", "o_life", "§e▸ Регенерация I"))));
        GOODS.add(new Good("o_storm", Category.ORB, "§f§lСфера Бури",
                "Несёт тебя, как порыв ветра", List.of("§e▸ Скорость II", "§e▸ Прыгучесть I"), 700,
                () -> List.of(orb("minecraft:phantom_membrane", 470, "§f§lСфера Бури", "o_storm",
                        "§e▸ Скорость II", "§e▸ Прыгучесть I"))));
        GOODS.add(new Good("o_fury", Category.ORB, "§6§lСфера Ярости",
                "Горячая, как кузнечный огонь", List.of("§e▸ Сила I", "§e▸ Спешка I"), 900,
                () -> List.of(orb("minecraft:blaze_powder", 377, "§6§lСфера Ярости", "o_fury",
                        "§e▸ Сила I", "§e▸ Спешка I"))));
        GOODS.add(new Good("o_abyss", Category.ORB, "§9§lСфера Бездны",
                "Холодный свет глубин", List.of("§e▸ Ночное зрение", "§e▸ Подводное дыхание"), 500,
                () -> List.of(orb("minecraft:amethyst_shard", 771, "§9§lСфера Бездны", "o_abyss",
                        "§e▸ Ночное зрение", "§e▸ Подводное дыхание"))));

        GOODS.add(new Good("o_miner", Category.ORB, "§7§lСфера Шахтёра",
                "Помогает работать быстрее и видеть руду", List.of("§e▸ Спешка II", "§e▸ Ночное зрение"), 650,
                () -> List.of(orb("minecraft:echo_shard", 770, "§7§lСфера Шахтёра", "o_miner",
                        "§e▸ Спешка II", "§e▸ Ночное зрение"))));
        GOODS.add(new Good("o_ember", Category.ORB, "§6§lСфера Углей",
                "Защита от жара и пламени", List.of("§e▸ Огнестойкость"), 550,
                () -> List.of(orb("minecraft:blaze_rod", 369, "§6§lСфера Углей", "o_ember",
                        "§e▸ Огнестойкость"))));

        // ---- elixirs (one purchase = a pack of bottles)
        GOODS.add(potionGood("p_berserk", "§c§lНектар Берсерка", "Кровь кипит, руки сами тянутся к топору", 500,
                "§c▸ Сила II §7(3:00)", "§c▸ Спешка II §7(3:00)"));
        GOODS.add(potionGood("p_cheetah", "§e§lЭликсир Гепарда", "Догонишь даже собственную тень", 400,
                "§e▸ Скорость III §7(4:00)", "§e▸ Прыгучесть III §7(4:00)"));
        GOODS.add(potionGood("p_phoenix", "§6§lСлеза Феникса", "Возвращает с того света, и не только", 700,
                "§6▸ Мгновенное полное исцеление", "§6▸ Регенерация III §7(0:20)", "§6▸ Поглощение IV §7(2:00)",
                "§6▸ Огнестойкость §7(5:00)"));
        GOODS.add(potionGood("p_miner", "§7§lГномий Самогон", "Крепкий, зато шахта становится светлее", 300,
                "§7▸ Спешка III §7(5:00)", "§7▸ Ночное зрение §7(8:00)"));
        GOODS.add(potionGood("p_dragon", "§5§lДыхание Дракона", "Чешуя, которую не берёт ни огонь, ни меч", 800,
                "§5▸ Сопротивление III §7(1:30)", "§5▸ Огнестойкость §7(5:00)", "§5▸ Сила I §7(1:30)"));
        GOODS.add(potionGood("p_ghost", "§f§lЭктоплазма Призрака", "Тебя нет. Совсем. Ну почти", 550,
                "§f▸ Невидимость §7(3:00)", "§f▸ Скорость II §7(3:00)", "§f▸ Ночное зрение §7(3:00)"));
    }

    private static Good potionGood(String id, String name, String summary, int price, String... buffs) {
        List<String> shown = new ArrayList<>(List.of(buffs));
        shown.add("§8В упаковке: " + POTION_PACK + " шт.");
        return new Good(id, Category.POTION, name, summary, shown, price,
                () -> List.of(potion(name, id, buffs)));
    }

    private static Item potion(String title, String id, String... buffs) {
        Item item = base(id, "minecraft:experience_bottle", 384);
        item.setCustomName(title);
        List<String> lore = new ArrayList<>(List.of("§7Эликсир · правый клик, чтобы выпить", "", "§6Эффекты:"));
        lore.addAll(List.of(buffs));
        lore.add("");
        lore.add("§8Одна бутылка за раз");
        item.setLore(lore.toArray(new String[0]));
        glow(item);
        Item done = finish(item, id);
        done.setCount(POTION_PACK);
        return done;
    }

    private Catalog() {
    }

    static List<Good> all() {
        return GOODS;
    }

    static List<Good> of(Category category) {
        List<Good> list = new ArrayList<>();
        for (Good good : GOODS) {
            if (good.category() == category) {
                list.add(good);
            }
        }
        return list;
    }

    static Good find(String id) {
        for (Good good : GOODS) {
            if (good.id().equalsIgnoreCase(id)) {
                return good;
            }
        }
        return null;
    }

    /** The id of the donate item (NBT tag), or null for any other item. */
    static String idOf(Item item) {
        if (item == null || item.isNull() || !item.hasCompoundTag()) {
            return null;
        }
        CompoundTag tag = item.getNamedTag();
        return tag.contains(TAG) ? tag.getString(TAG) : null;
    }

    // ------------------------------------------------------------------ item builders

    private static Item plainIcon(String name, int legacyId) {
        Item item = ChestIcons.named(name, legacyId, 0);
        return ChestIcons.valid(item) ? item : ChestIcons.paper();
    }

    private static Item finish(Item item, String id) {
        CompoundTag tag = item.hasCompoundTag() ? item.getNamedTag() : new CompoundTag();
        tag.putString(TAG, id);
        item.setNamedTag(tag);
        item.setCount(1);
        return item;
    }

    /** The own textured item when it is registered, otherwise the plain vanilla icon. */
    private static Item base(String id, String name, int legacy) {
        Item custom = CustomItems.create(id);
        return custom != null ? custom : plainIcon(name, legacy).clone();
    }

    private static Item talisman(String name, int legacy, String title, String id, String... buffs) {
        Item item = base(id, name, legacy);
        item.setCustomName(title);
        List<String> lore = new ArrayList<>(List.of("§7Талисман · работает, пока лежит в инвентаре", "", "§6Баффы:"));
        lore.addAll(List.of(buffs));
        lore.add("");
        lore.add("§8Одинаковые талисманы не складываются, разные и броня с сферой — складываются");
        item.setLore(lore.toArray(new String[0]));
        glow(item);
        return finish(item, id);
    }

    private static Item orb(String name, int legacy, String title, String id, String... buffs) {
        Item item = base(id, name, legacy);
        item.setCustomName(title);
        List<String> lore = new ArrayList<>(List.of("§7Сфера · кладётся в левую руку", "", "§6Баффы в левой руке:"));
        lore.addAll(List.of(buffs));
        lore.add("");
        lore.add("§8Левая рука: кнопка смены рук или слот щита");
        lore.add("§8Баффы складываются с бронёй и талисманами");
        item.setLore(lore.toArray(new String[0]));
        glow(item);
        return finish(item, id);
    }

    private static Item sword(String name, int legacy, String title, String id, String[] lore, int[][] enchants) {
        Item item = plainIcon(name, legacy).clone();
        item.setCustomName(title);
        List<String> lines = new ArrayList<>(List.of("§7Донат-меч", ""));
        lines.addAll(List.of(lore));
        item.setLore(lines.toArray(new String[0]));
        enchant(item, enchants);
        applyCustomEnchants(item, id);
        return finish(item, id);
    }

    /** Stores the same custom-enchantment IDs read by NEXORA_CustomEnchantments. */
    private static void applyCustomEnchants(Item item, String id) {
        Map<String, Integer> custom = switch (id) {
            case "s_abyss" -> Map.of("power", 3, "vampirism", 3, "execution", 2, "sharpness", 10);
            case "s_storm" -> Map.of("power", 2, "execution", 2, "flame", 3, "sharpness", 9);
            case "s_frost" -> Map.of("power", 2, "vampirism", 1, "execution", 3, "sharpness", 8);
            case "s_dawn" -> Map.of("power", 1, "vampirism", 2, "flame", 1, "sharpness", 6);
            case "s_nova" -> Map.of("power", 2, "execution", 2, "flame", 2, "sharpness", 7);
            default -> Map.of();
        };
        CompoundTag tag = item.hasCompoundTag() ? item.getNamedTag() : new CompoundTag();
        for (Map.Entry<String, Integer> entry : custom.entrySet()) {
            tag.putInt("nexora_ce_" + entry.getKey(), entry.getValue());
        }
        item.setNamedTag(tag);
        List<String> lore = new ArrayList<>(List.of(item.getLore()));
        lore.add("");
        lore.add("§8✦ §bКастомные чары NEXORA:");
        switch (id) {
            case "s_abyss" -> { lore.add("§cСила III"); lore.add("§dВампиризм III"); lore.add("§6Казнь II"); }
            case "s_storm" -> { lore.add("§cСила II"); lore.add("§6Казнь II"); lore.add("§eОгненный клинок III"); }
            case "s_frost" -> { lore.add("§cСила II"); lore.add("§dВампиризм I"); lore.add("§6Казнь III"); }
            case "s_dawn" -> { lore.add("§cСила I"); lore.add("§dВампиризм II"); lore.add("§eОгненный клинок I"); }
            case "s_nova" -> { lore.add("§cСила II"); lore.add("§6Казнь II"); lore.add("§eОгненный клинок II"); }
        }
        item.setLore(lore.toArray(new String[0]));
    }

    private static List<Item> armorSet(String id, String prefix, int firstLegacyId, String owner, String color,
                                       String[] bonus, int[][] enchants) {
        int protectionLevel = switch (id) {
            case "a_shadow" -> 6;
            case "a_titan" -> 8;
            case "a_dragon" -> 10;
            default -> 0;
        };
        String[] kinds = {"helmet", "chestplate", "leggings", "boots"};
        String[] names = {"Шлем ", "Нагрудник ", "Поножи ", "Сапоги "};
        List<Item> pieces = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Item item = plainIcon(prefix + kinds[i], firstLegacyId + i).clone();
            item.setCustomName(color + names[i] + owner);
            List<String> lines = new ArrayList<>(List.of("§7Донат-броня · часть " + (i + 1) + " из 4", ""));
            lines.addAll(List.of(bonus));
            item.setLore(lines.toArray(new String[0]));
            enchant(item, enchants);
            if (protectionLevel > 0) {
                CompoundTag tag = item.hasCompoundTag() ? item.getNamedTag() : new CompoundTag();
                tag.putInt("nexora_ce_protection", protectionLevel);
                item.setNamedTag(tag);
                List<String> customLore = new ArrayList<>(List.of(item.getLore()));
                customLore.add("§b✦ Кастомная защита " + protectionLevel);
                item.setLore(customLore.toArray(new String[0]));
            }
            pieces.add(finish(item, id));
        }
        return pieces;
    }

    private static void enchant(Item item, int[][] enchants) {
        for (int[] pair : enchants) {
            Enchantment enchantment = Enchantment.getEnchantment(pair[0]);
            if (enchantment != null) {
                item.addEnchantment(enchantment.setLevel(pair[1], false));
            }
        }
    }

    /** An item without real enchants glows with a harmless Unbreaking I that the client shows as a glint. */
    private static void glow(Item item) {
        Enchantment enchantment = Enchantment.getEnchantment(Enchantment.ID_DURABILITY);
        if (enchantment != null) {
            item.addEnchantment(enchantment.setLevel(1, false));
        }
    }
}
