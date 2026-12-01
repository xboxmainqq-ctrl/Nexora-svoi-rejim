/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  cn.nukkit.Player
 *  cn.nukkit.command.CommandSender
 *  cn.nukkit.item.Item
 */
package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.item.Item;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import ru.nexora.survival.GearModule;
import ru.nexora.survival.NEXORASurvival;

final class ShopModule {
    private static final double MIN_MARKUP = 1.5;
    private static final int[] PACK_OPTIONS = new int[]{1, 2, 5};
    private static final String LINE = "\u00a78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\n";
    private final NEXORASurvival plugin;
    private final List<Section> sections = new ArrayList<Section>();

    ShopModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        this.buildCatalog();
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equals("shop")) {
            return false;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7c\u041a\u043e\u043c\u0430\u043d\u0434\u0430 \u0434\u043e\u0441\u0442\u0443\u043f\u043d\u0430 \u0442\u043e\u043b\u044c\u043a\u043e \u0438\u0433\u0440\u043e\u043a\u0443.");
            return true;
        }
        Player player = (Player)sender;
        this.openRoot(player);
        return true;
    }

    private void buildCatalog() {
        this.sections.add(new Section("\u00a76\u0415\u0414\u0410", "\u0425\u043b\u0435\u0431, \u043c\u044f\u0441\u043e, \u044f\u0431\u043b\u043e\u043a\u0438 \u0438 \u0434\u0440\u0443\u0433\u043e\u0435", List.of(this.item("\u00a76\u0425\u043b\u0435\u0431", "\u0415\u0434\u0430 \u043d\u0430 \u043a\u0430\u0436\u0434\u044b\u0439 \u0434\u0435\u043d\u044c", 297, 0, 16, 72), this.item("\u00a76\u042f\u0431\u043b\u043e\u043a\u0438", "\u0411\u044b\u0441\u0442\u0440\u044b\u0439 \u043f\u0435\u0440\u0435\u043a\u0443\u0441", 260, 0, 16, 48), this.item("\u00a76\u0421\u0442\u0435\u0439\u043a", "\u0421\u044b\u0442\u043d\u0430\u044f \u0435\u0434\u0430", 364, 0, 16, 144), this.item("\u00a76\u0416\u0430\u0440\u0435\u043d\u0430\u044f \u0441\u0432\u0438\u043d\u0438\u043d\u0430", "\u0421\u044b\u0442\u043d\u0430\u044f \u0435\u0434\u0430", 320, 0, 16, 120), this.item("\u00a76\u0416\u0430\u0440\u0435\u043d\u0430\u044f \u0440\u044b\u0431\u0430", "\u0415\u0434\u0430 \u0434\u043b\u044f \u043f\u0443\u0442\u0435\u0448\u0435\u0441\u0442\u0432\u0438\u0439", 350, 0, 16, 96), this.item("\u00a76\u041f\u0435\u0447\u0451\u043d\u044b\u0439 \u043a\u0430\u0440\u0442\u043e\u0444\u0435\u043b\u044c", "\u041f\u0440\u043e\u0441\u0442\u043e\u0439 \u0437\u0430\u043f\u0430\u0441 \u0435\u0434\u044b", 393, 0, 16, 72), this.item("\u00a76\u0417\u043e\u043b\u043e\u0442\u043e\u0435 \u044f\u0431\u043b\u043e\u043a\u043e", "\u0420\u0435\u0434\u043a\u0430\u044f \u0435\u0434\u0430 \u0434\u043b\u044f PvP", 322, 0, 2, 180), this.item("\u00a76\u0422\u044b\u043a\u0432\u0435\u043d\u043d\u044b\u0439 \u043f\u0438\u0440\u043e\u0433", "\u0421\u043b\u0430\u0434\u043a\u0438\u0439 \u0437\u0430\u043f\u0430\u0441 \u0435\u0434\u044b", 400, 0, 8, 84))));
        this.sections.add(new Section("\u00a7c\u041e\u0420\u0423\u0416\u0418\u0415", "\u041c\u0435\u0447\u0438, \u0442\u043e\u043f\u043e\u0440\u044b, \u043b\u0443\u043a\u0438 \u0438 \u043e\u0441\u043e\u0431\u043e\u0435 \u043e\u0440\u0443\u0436\u0438\u0435", this.gearGoods(GearModule.WEAPONS)));
        this.sections.add(new Section("\u00a7b\u0411\u0420\u041e\u041d\u042f", "\u041a\u043e\u043c\u043f\u043b\u0435\u043a\u0442\u044b \u0437\u0430\u0449\u0438\u0442\u044b \u0438\u0437 4 \u0447\u0430\u0441\u0442\u0435\u0439", this.gearGoods(GearModule.ARMOR)));
        this.sections.add(new Section("\u00a77\u0418\u041d\u0421\u0422\u0420\u0423\u041c\u0415\u041d\u0422\u042b", "\u041a\u0438\u0440\u043a\u0438, \u0442\u043e\u043f\u043e\u0440\u044b, \u043b\u043e\u043f\u0430\u0442\u044b \u0438 \u0434\u0440\u0443\u0433\u043e\u0435", this.gearGoods(GearModule.tools())));
        this.sections.add(new Section("\u00a7e\u0418\u041d\u0421\u0422\u0420\u0423\u041c\u0415\u041d\u0422\u042b \u00b7 PRO", "\u0413\u043e\u0442\u043e\u0432\u044b\u0435 \u0438\u043d\u0441\u0442\u0440\u0443\u043c\u0435\u043d\u0442\u044b \u0441 \u044d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u044b\u043c\u0438 \u0447\u0430\u0440\u0430\u043c\u0438", List.of(
            this.enchanted("\u00a7f\u0416\u0435\u043b\u0435\u0437\u043d\u0430\u044f \u043a\u0438\u0440\u043a\u0430 \u00a78\u00b7 \u041f\u0440\u043e\u0444\u0438", "\u042d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u043e\u0441\u0442\u044c V \u00b7 \u041f\u0440\u043e\u0447\u043d\u043e\u0441\u0442\u044c III", 257, 0, 1, 950, 15, 5, 17, 3),
            this.enchanted("\u00a7b\u0410\u043b\u043c\u0430\u0437\u043d\u0430\u044f \u043a\u0438\u0440\u043a\u0430 \u00a78\u00b7 \u0428\u0430\u0445\u0442\u0451\u0440", "\u042d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u043e\u0441\u0442\u044c V \u00b7 \u0423\u0434\u0430\u0447\u0430 III \u00b7 \u041f\u0440\u043e\u0447\u043d\u043e\u0441\u0442\u044c III", 278, 0, 1, 4200, 15, 5, 18, 3, 17, 3),
            this.enchanted("\u00a7b\u0410\u043b\u043c\u0430\u0437\u043d\u0430\u044f \u043a\u0438\u0440\u043a\u0430 \u00a78\u00b7 \u0428\u0451\u043b\u043a", "\u042d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u043e\u0441\u0442\u044c IV \u00b7 \u0428\u0451\u043b\u043a\u043e\u0432\u043e\u0435 \u043a\u0430\u0441\u0430\u043d\u0438\u0435 I", 278, 0, 1, 3900, 15, 4, 16, 1, 17, 3),
            this.enchanted("\u00a7f\u0416\u0435\u043b\u0435\u0437\u043d\u044b\u0439 \u0442\u043e\u043f\u043e\u0440 \u00a78\u00b7 \u041b\u0435\u0441\u043e\u0440\u0443\u0431", "\u042d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u043e\u0441\u0442\u044c IV \u00b7 \u041f\u0440\u043e\u0447\u043d\u043e\u0441\u0442\u044c III", 258, 0, 1, 900, 15, 4, 17, 3),
            this.enchanted("\u00a7b\u0410\u043b\u043c\u0430\u0437\u043d\u044b\u0439 \u0442\u043e\u043f\u043e\u0440 \u00a78\u00b7 \u0414\u0440\u0435\u0432\u043e\u0440\u0443\u0431", "\u042d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u043e\u0441\u0442\u044c V \u00b7 \u0423\u0434\u0430\u0447\u0430 II \u00b7 \u041f\u0440\u043e\u0447\u043d\u043e\u0441\u0442\u044c III", 279, 0, 1, 3600, 15, 5, 18, 2, 17, 3),
            this.enchanted("\u00a7b\u0410\u043b\u043c\u0430\u0437\u043d\u0430\u044f \u043b\u043e\u043f\u0430\u0442\u0430 \u00a78\u00b7 \u041a\u043e\u043f\u0430\u0442\u0435\u043b\u044c", "\u042d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u043e\u0441\u0442\u044c V \u00b7 \u041f\u0440\u043e\u0447\u043d\u043e\u0441\u0442\u044c III", 277, 0, 1, 2800, 15, 5, 17, 3),
            this.enchanted("\u00a7b\u0410\u043b\u043c\u0430\u0437\u043d\u0430\u044f \u043c\u043e\u0442\u044b\u0433\u0430 \u00a78\u00b7 \u0424\u0435\u0440\u043c\u0435\u0440", "\u042d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u043e\u0441\u0442\u044c IV \u00b7 \u041f\u0440\u043e\u0447\u043d\u043e\u0441\u0442\u044c III", 293, 0, 1, 2200, 15, 4, 17, 3),
            this.enchanted("\u00a7b\u0423\u0434\u043e\u0447\u043a\u0430 \u00a78\u00b7 \u0420\u044b\u0431\u043e\u043b\u043e\u0432", "\u0412\u0435\u0437\u0443\u0447\u0438\u0439 I \u00b7 \u041f\u0440\u043e\u0447\u043d\u043e\u0441\u0442\u044c III", 346, 0, 1, 1600, 24, 1, 17, 3)
        )));
        this.sections.add(new Section("\u00a7d\u041a\u041d\u0418\u0413\u0418 \u00b7 \u0417\u0410\u0427\u0410\u0420\u041e\u0412\u0410\u041d\u0418\u042f", "\u041e\u0442\u0434\u0435\u043b\u044c\u043d\u044b\u0439 \u043a\u0430\u0442\u0430\u043b\u043e\u0433 \u0437\u0430\u0447\u0430\u0440\u043e\u0432\u0430\u043d\u043d\u044b\u0445 \u043a\u043d\u0438\u0433", List.of(
            this.enchantedBook("\u00a7c\u041e\u0441\u0442\u0440\u043e\u0442\u0430 V", "\u0423\u0441\u0438\u043b\u0438\u0432\u0430\u0435\u0442 \u0443\u0440\u043e\u043d \u043c\u0435\u0447\u0430", 9, 5, 900),
            this.enchantedBook("\u00a76\u041e\u0433\u043d\u0435\u043d\u043d\u0430\u044f \u0434\u0430\u0442\u0430 II", "\u041f\u043e\u0434\u0436\u0438\u0433\u0430\u0435\u0442 \u043f\u0440\u043e\u0442\u0438\u0432\u043d\u0438\u043a\u0430", 13, 2, 850),
            this.enchantedBook("\u00a7e\u0414\u043e\u0431\u044b\u0447\u0430 III", "\u0411\u043e\u043b\u044c\u0448\u0435 \u0434\u0440\u043e\u0431\u0438 \u0441 \u043c\u043e\u0431\u043e\u0432", 14, 3, 1100),
            this.enchantedBook("\u00a7b\u0417\u0430\u0449\u0438\u0442\u0430 IV", "\u0421\u043d\u0438\u0436\u0430\u0435\u0442 \u0432\u0445\u043e\u0434\u044f\u0449\u0438\u0439 \u0443\u0440\u043e\u043d", 0, 4, 1100),
            this.enchantedBook("\u00a7d\u041f\u0440\u043e\u0447\u043d\u043e\u0441\u0442\u044c III", "\u041c\u0435\u043d\u044c\u0448\u0435 \u0438\u0437\u043d\u043e\u0441\u0430 \u043f\u0440\u0435\u0434\u043c\u0435\u0442\u0430", 17, 3, 800),
            this.enchantedBook("\u00a7a\u042d\u0444\u0444\u0435\u043a\u0442\u0438\u0432\u043d\u043e\u0441\u0442\u044c V", "\u0423\u0441\u043a\u043e\u0440\u044f\u0435\u0442 \u0434\u043e\u0431\u044b\u0447\u0443", 15, 5, 1000),
            this.enchantedBook("\u00a7e\u0423\u0434\u0430\u0447\u0430 III", "\u041f\u043e\u0432\u044b\u0448\u0430\u0435\u0442 \u0434\u043e\u0431\u044b\u0447\u0443 \u0440\u0443\u0434", 18, 3, 1200),
            this.enchantedBook("\u00a7f\u0428\u0451\u043b\u043a\u043e\u0432\u043e\u0435 \u043a\u0430\u0441\u0430\u043d\u0438\u0435 I", "\u0414\u043e\u0431\u044b\u0447\u0430 \u0431\u043b\u043e\u043a\u043e\u0432 \u0432 \u0438\u0441\u0445\u043e\u0434\u043d\u043e\u043c \u0432\u0438\u0434\u0435", 16, 1, 1200),
            this.enchantedBook("\u00a7c\u0417\u0430\u0449\u0438\u0442\u0430 \u043e\u0442 \u043e\u0433\u043d\u044f IV", "\u0421\u043d\u0438\u0436\u0430\u0435\u0442 \u0443\u0440\u043e\u043d \u043e\u0442 \u043e\u0433\u043d\u044f", 1, 4, 900),
            this.enchantedBook("\u00a7b\u0417\u0430\u0449\u0438\u0442\u0430 \u043e\u0442 \u0432\u0437\u0440\u044b\u0432\u043e\u0432 IV", "\u0417\u0430\u0449\u0438\u0442\u0430 \u043e\u0442 \u0432\u0437\u0440\u044b\u0432\u043e\u0432", 3, 4, 900)
        )));
        this.sections.add(new Section("\u00a7cPvP \u00b7 \u0420\u0410\u0421\u0425\u041e\u0414\u041d\u0418\u041a\u0418", "\u0412\u0441\u0451 \u0434\u043b\u044f \u0431\u043e\u044f: \u0442\u043e\u0442\u0435\u043c\u044b, \u0433\u0435\u043f\u043b\u044b, \u0447\u0430\u0440\u043a\u0438 \u0438 \u043f\u0435\u0440\u043b\u044b", List.of(
            this.item("\u00a76\u0417\u043e\u043b\u043e\u0442\u043e\u0435 \u044f\u0431\u043b\u043e\u043a\u043e", "\u0413\u0435\u043f\u043b \u00b7 \u043f\u043e\u0434\u0445\u043e\u0434\u0438\u0442 \u0434\u043b\u044f \u0431\u043e\u044f", 322, 0, 4, 520),
            this.item("\u00a7d\u0417\u0430\u0447\u0430\u0440\u043e\u0432\u0430\u043d\u043d\u043e\u0435 \u0437\u043e\u043b\u043e\u0442\u043e\u0435 \u044f\u0431\u043b\u043e\u043a\u043e", "\u0427\u0430\u0440\u043a\u0430 \u00b7 \u0440\u0435\u0434\u043a\u0438\u0439 \u0431\u043e\u0435\u0432\u043e\u0439 \u0440\u0435\u0441\u0443\u0440\u0441", 322, 1, 1, 1800),
            this.item("\u00a7e\u0422\u043e\u0442\u0435\u043c \u0431\u0435\u0441\u0441\u043c\u0435\u0440\u0442\u0438\u044f", "\u0421\u043f\u0430\u0441\u0430\u0435\u0442 \u043e\u0442 \u0441\u043c\u0435\u0440\u0442\u0435\u043b\u044c\u043d\u043e\u0433\u043e \u0443\u0440\u043e\u043d\u0430", 450, 0, 1, 2400),
            this.item("\u00a7b\u042d\u043d\u0434\u0435\u0440-\u0436\u0435\u043c\u0447\u0443\u0433", "\u0411\u044b\u0441\u0442\u0440\u043e\u0435 \u043f\u0435\u0440\u0435\u043c\u0435\u0449\u0435\u043d\u0438\u0435", 368, 0, 8, 280),
            this.item("\u00a7f\u0417\u0435\u043b\u044c\u0435 \u043b\u0435\u0447\u0435\u043d\u0438\u044f", "\u041c\u0433\u043d\u043e\u0432\u0435\u043d\u043d\u043e\u0435 \u0432\u043e\u0441\u0441\u0442\u0430\u043d\u043e\u0432\u043b\u0435\u043d\u0438\u0435 \u0437\u0434\u043e\u0440\u043e\u0432\u044c\u044f", 438, 22, 1, 650),
            this.item("\u00a7c\u0417\u0435\u043b\u044c\u0435 \u0441\u0438\u043b\u044b", "\u0411\u043e\u0435\u0432\u043e\u0435 \u0443\u0441\u0438\u043b\u0435\u043d\u0438\u0435", 438, 31, 1, 650),
            this.item("\u00a7a\u0417\u0435\u043b\u044c\u0435 \u0441\u043a\u043e\u0440\u043e\u0441\u0442\u0438", "\u0423\u0441\u043a\u043e\u0440\u044f\u0435\u0442 \u0434\u0432\u0438\u0436\u0435\u043d\u0438\u0435", 438, 14, 1, 600),
            this.item("\u00a7f\u0417\u0435\u043b\u044c\u0435 \u043e\u0433\u043d\u0435\u0441\u0442\u043e\u0439\u043a\u043e\u0441\u0442\u0438", "\u0417\u0430\u0449\u0438\u0442\u0430 \u043e\u0442 \u043e\u0433\u043d\u044f", 438, 12, 1, 550),
            this.item("\u00a7f\u0421\u0442\u0440\u0435\u043b\u044b", "\u0411\u043e\u0435\u0437\u0430\u043f\u0430\u0441 \u0434\u043b\u044f \u043b\u0443\u043a\u0430", 262, 0, 32, 120),
            this.item("\u00a76\u0417\u043e\u043b\u043e\u0442\u043e\u0439 \u0441\u043b\u0438\u0442\u043e\u043a", "\u0414\u043b\u044f \u043a\u0440\u0430\u0444\u0442\u0430 \u0433\u0435\u043f\u043b\u043e\u0432", 266, 0, 8, 180)
        )));
        this.sections.add(new Section("\u00a76\u0411\u041b\u041e\u041a\u0418", "\u0421\u0442\u0440\u043e\u0438\u0442\u0435\u043b\u044c\u043d\u044b\u0435 \u0431\u043b\u043e\u043a\u0438 \u0438 \u0443\u043a\u0440\u0435\u043f\u043b\u0435\u043d\u0438\u044f", List.of(this.item("\u00a77\u0411\u0443\u043b\u044b\u0436\u043d\u0438\u043a", "\u0421\u0442\u0440\u043e\u0438\u0442\u0435\u043b\u044c\u043d\u044b\u0439 \u0431\u043b\u043e\u043a", 4, 0, 64, 96), this.item("\u00a77\u041a\u0430\u043c\u0435\u043d\u044c", "\u0421\u0442\u0440\u043e\u0438\u0442\u0435\u043b\u044c\u043d\u044b\u0439 \u0431\u043b\u043e\u043a", 1, 0, 64, 96), this.item("\u00a76\u0414\u0443\u0431\u043e\u0432\u044b\u0435 \u0434\u043e\u0441\u043a\u0438", "\u0414\u043b\u044f \u0441\u0442\u0440\u043e\u0438\u0442\u0435\u043b\u044c\u0441\u0442\u0432\u0430 \u0438 \u043a\u0440\u0430\u0444\u0442\u0430", 5, 0, 64, 96), this.item("\u00a76\u0414\u0443\u0431\u043e\u0432\u044b\u0435 \u0431\u0440\u0451\u0432\u043d\u0430", "\u041c\u0430\u0442\u0435\u0440\u0438\u0430\u043b \u0434\u043b\u044f \u0441\u0442\u0440\u043e\u0438\u0442\u0435\u043b\u044c\u0441\u0442\u0432\u0430", 17, 0, 32, 96), this.item("\u00a7f\u0421\u0442\u0435\u043a\u043b\u043e", "\u0414\u043b\u044f \u043e\u043a\u043e\u043d \u0438 \u0434\u0435\u043a\u043e\u0440\u0430", 20, 0, 32, 70), this.item("\u00a7e\u041f\u0435\u0441\u043e\u043a", "\u0421\u0442\u0440\u043e\u0438\u0442\u0435\u043b\u044c\u0441\u0442\u0432\u043e \u0438 \u043f\u043b\u0430\u0432\u043a\u0430", 12, 0, 64, 96), this.item("\u00a77\u0413\u0440\u0430\u0432\u0438\u0439", "\u0421\u0442\u0440\u043e\u0438\u0442\u0435\u043b\u044c\u043d\u044b\u0439 \u043c\u0430\u0442\u0435\u0440\u0438\u0430\u043b", 13, 0, 64, 96), this.item("\u00a75\u041e\u0431\u0441\u0438\u0434\u0438\u0430\u043d", "\u041f\u0440\u043e\u0447\u043d\u044b\u0439 \u0431\u043b\u043e\u043a \u0434\u043b\u044f \u0431\u0430\u0437", 49, 0, 16, 220), this.item("\u00a7c\u041d\u0435\u0437\u0435\u0440\u0430\u043a", "\u0411\u043b\u043e\u043a \u041d\u0438\u0436\u043d\u0435\u0433\u043e \u043c\u0438\u0440\u0430", 87, 0, 32, 70), this.item("\u00a7b\u0411\u043b\u043e\u043a \u0436\u0435\u043b\u0435\u0437\u0430", "\u0425\u0440\u0430\u043d\u0435\u043d\u0438\u0435 \u0440\u0435\u0441\u0443\u0440\u0441\u043e\u0432", 42, 0, 4, 240))));
        this.sections.add(new Section("\u00a7a\u0424\u0415\u0420\u041c\u0410", "\u0421\u0435\u043c\u0435\u043d\u0430, \u0440\u0430\u0441\u0442\u0435\u043d\u0438\u044f \u0438 \u0438\u043d\u0432\u0435\u043d\u0442\u0430\u0440\u044c", List.of(this.item("\u00a7a\u0421\u0435\u043c\u0435\u043d\u0430 \u043f\u0448\u0435\u043d\u0438\u0446\u044b", "\u041f\u043e\u0441\u0430\u0434\u043a\u0430 \u043f\u0448\u0435\u043d\u0438\u0446\u044b", 295, 0, 16, 24), this.item("\u00a7a\u0421\u0435\u043c\u0435\u043d\u0430 \u0442\u044b\u043a\u0432\u044b", "\u041f\u043e\u0441\u0430\u0434\u043a\u0430 \u0442\u044b\u043a\u0432\u044b", 361, 0, 8, 25), this.item("\u00a7a\u0421\u0435\u043c\u0435\u043d\u0430 \u0430\u0440\u0431\u0443\u0437\u0430", "\u041f\u043e\u0441\u0430\u0434\u043a\u0430 \u0430\u0440\u0431\u0443\u0437\u0430", 362, 0, 8, 25), this.item("\u00a7a\u041c\u043e\u0440\u043a\u043e\u0432\u044c", "\u0414\u043b\u044f \u043f\u043e\u0441\u0430\u0434\u043a\u0438 \u0438 \u0435\u0434\u044b", 391, 0, 16, 30), this.item("\u00a7a\u041a\u0430\u0440\u0442\u043e\u0444\u0435\u043b\u044c", "\u0414\u043b\u044f \u043f\u043e\u0441\u0430\u0434\u043a\u0438 \u0438 \u0435\u0434\u044b", 392, 0, 16, 30), this.item("\u00a7a\u0421\u0430\u0445\u0430\u0440\u043d\u044b\u0439 \u0442\u0440\u043e\u0441\u0442\u043d\u0438\u043a", "\u0414\u043b\u044f \u0444\u0435\u0440\u043c\u044b \u0438 \u043a\u0440\u0430\u0444\u0442\u0430", 338, 0, 16, 35), this.item("\u00a7a\u0422\u044b\u043a\u0432\u0430", "\u0414\u043b\u044f \u0444\u0435\u0440\u043c\u044b", 86, 0, 8, 36), this.item("\u00a7a\u0410\u0440\u0431\u0443\u0437", "\u0414\u043b\u044f \u0444\u0435\u0440\u043c\u044b", 103, 0, 8, 48), this.item("\u00a7a\u041a\u043e\u0441\u0442\u043d\u0430\u044f \u043c\u0443\u043a\u0430", "\u0423\u0441\u043a\u043e\u0440\u044f\u0435\u0442 \u0440\u043e\u0441\u0442 \u0440\u0430\u0441\u0442\u0435\u043d\u0438\u0439", 351, 15, 16, 45), this.item("\u00a7a\u0412\u0435\u0434\u0440\u043e \u0432\u043e\u0434\u044b", "\u0414\u043b\u044f \u043f\u043e\u043b\u0438\u0432\u0430 \u0438 \u0444\u0435\u0440\u043c", 325, 8, 1, 90))));
        this.sections.add(new Section("\u00a7d\u0420\u0415\u0421\u0423\u0420\u0421\u042b", "\u0420\u0443\u0434\u044b \u0438 \u043c\u0430\u0442\u0435\u0440\u0438\u0430\u043b\u044b \u0434\u043b\u044f \u043a\u0440\u0430\u0444\u0442\u0430", List.of(this.item("\u00a7f\u0416\u0435\u043b\u0435\u0437\u043d\u044b\u0439 \u0441\u043b\u0438\u0442\u043e\u043a", "\u041c\u0430\u0442\u0435\u0440\u0438\u0430\u043b \u0434\u043b\u044f \u043a\u0440\u0430\u0444\u0442\u0430", 265, 0, 16, 144), this.item("\u00a76\u0417\u043e\u043b\u043e\u0442\u043e\u0439 \u0441\u043b\u0438\u0442\u043e\u043a", "\u041c\u0430\u0442\u0435\u0440\u0438\u0430\u043b \u0434\u043b\u044f \u043a\u0440\u0430\u0444\u0442\u0430", 266, 0, 8, 100), this.item("\u00a7b\u0410\u043b\u043c\u0430\u0437", "\u0426\u0435\u043d\u043d\u044b\u0439 \u0440\u0435\u0441\u0443\u0440\u0441", 264, 0, 4, 300), this.item("\u00a7a\u0418\u0437\u0443\u043c\u0440\u0443\u0434", "\u0426\u0435\u043d\u043d\u044b\u0439 \u0440\u0435\u0441\u0443\u0440\u0441", 388, 0, 4, 180), this.item("\u00a78\u0423\u0433\u043e\u043b\u044c", "\u0422\u043e\u043f\u043b\u0438\u0432\u043e \u0434\u043b\u044f \u043f\u0435\u0447\u0438", 263, 0, 32, 96), this.item("\u00a7c\u0420\u0435\u0434\u0441\u0442\u043e\u0443\u043d", "\u0414\u043b\u044f \u043c\u0435\u0445\u0430\u043d\u0438\u0437\u043c\u043e\u0432", 331, 0, 32, 75), this.item("\u00a7f\u041d\u0438\u0442\u044c", "\u0414\u043b\u044f \u043a\u0440\u0430\u0444\u0442\u0430", 287, 0, 16, 48), this.item("\u00a7c\u041f\u043e\u0440\u043e\u0445", "\u0414\u043b\u044f \u043a\u0440\u0430\u0444\u0442\u0430", 289, 0, 16, 72), this.item("\u00a7f\u041a\u043e\u0436\u0430", "\u0414\u043b\u044f \u043a\u0440\u0430\u0444\u0442\u0430", 334, 0, 16, 72), this.item("\u00a7a\u0421\u043b\u0438\u0437\u044c", "\u0414\u043b\u044f \u043c\u0435\u0445\u0430\u043d\u0438\u0437\u043c\u043e\u0432", 341, 0, 8, 90))));
    }

    private Good enchanted(String name, String description, int id, int meta, int count, int price, int... enchantPairs) {
        return new Good(name, description, price, count, false, () -> {
            Item item = Item.get(id, meta, count);
            for (int i = 0; i + 1 < enchantPairs.length; i += 2) {
                cn.nukkit.item.enchantment.Enchantment enchantment =
                    cn.nukkit.item.enchantment.Enchantment.getEnchantment(enchantPairs[i]);
                if (enchantment != null && enchantPairs[i + 1] > 0) {
                    item.addEnchantment(enchantment.setLevel(enchantPairs[i + 1]));
                }
            }
            item.setCustomName(name);
            item.setLore(new String[]{"\u00a77" + description});
            return List.of(item);
        });
    }

    private Good enchantedBook(String name, String description, int enchantId, int level, int price) {
        return new Good(name, description, price, 1, false, () -> {
            Item book = Item.get(403, 0, 1);
            cn.nukkit.item.enchantment.Enchantment enchantment =
                cn.nukkit.item.enchantment.Enchantment.getEnchantment(enchantId);
            if (enchantment != null) {
                book.addEnchantment(enchantment.setLevel(level));
            }
            book.setCustomName(name);
            book.setLore(new String[]{"\u00a77" + description});
            return List.of(book);
        });
    }

    private Good item(String name, String description, int id, int meta, int count, int price) {
        int sell = this.plugin.getConfig().getInt("economy.sell-prices." + id + ".price", 0);
        int floor = (int)Math.ceil((double)sell * (double)count * 1.5);
        int finalPrice = Math.max(price, floor);
        if (finalPrice != price) {
            this.plugin.getLogger().warning("\u041c\u0430\u0433\u0430\u0437\u0438\u043d: \u0446\u0435\u043d\u0430 '" + ShopModule.clean(name) + "' \u043f\u043e\u0434\u043d\u044f\u0442\u0430 \u0441 " + price + " \u0434\u043e " + finalPrice + ", \u0438\u043d\u0430\u0447\u0435 \u0435\u0451 \u043c\u043e\u0436\u043d\u043e \u0431\u044b\u043b\u043e \u0431\u044b \u043a\u0443\u043f\u0438\u0442\u044c \u0434\u0435\u0448\u0435\u0432\u043b\u0435, \u0447\u0435\u043c \u043f\u0440\u043e\u0434\u0430\u0442\u044c \u0441\u043a\u0443\u043f\u0449\u0438\u043a\u0443.");
        }
        return new Good(name, description, finalPrice, count, false, () -> List.of(Item.get((int)id, (Integer)meta, (int)count)));
    }

    private List<Good> gearGoods(List<GearModule.Gear> gear) {
        ArrayList<Good> goods = new ArrayList<Good>();
        for (GearModule.Gear entry : gear) {
            int pieces = entry.armorSet() ? 4 : 1;
            goods.add(new Good(entry.name(), entry.description(), entry.price(), pieces, true, () -> GearModule.createItems(entry)));
        }
        return goods;
    }

    private static String clean(String text) {
        return text.replaceAll("\u00a7.", "");
    }

    private void openRoot(Player player) {
        ArrayList<String> labels = new ArrayList<String>();
        for (Section section : this.sections) {
            labels.add(section.title() + "\n\u00a78" + section.hint());
        }
        labels.add("\u00a78\u0417\u0430\u043a\u0440\u044b\u0442\u044c");
        String body = "\u00a78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\n\u00a77\u0412\u044b\u0431\u0435\u0440\u0438 \u0440\u0430\u0437\u0434\u0435\u043b \u0438 \u043a\u0443\u043f\u0438 \u043d\u0443\u0436\u043d\u043e\u0435 \u0437\u0430 \u043c\u043e\u043d\u0435\u0442\u044b.\n\u00a77\u041b\u0438\u0448\u043d\u0435\u0435 \u043c\u043e\u0436\u043d\u043e \u043f\u0440\u043e\u0434\u0430\u0442\u044c \u0441\u043a\u0443\u043f\u0449\u0438\u043a\u043e\u043c: \u00a7e/sell\n\u00a78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\n\u00a7e\u0411\u0430\u043b\u0430\u043d\u0441: \u00a7f" + this.balance(player) + " " + this.currency();
        NEXORASurvival.choose(player, "\u00a7l\u00a70\u2726 NEXORA \u00b7 \u041c\u0410\u0413\u0410\u0417\u0418\u041d", body, labels, index -> {
            if (index < this.sections.size()) {
                this.openSection(player, this.sections.get(index));
            }
        });
    }

    private void openSection(Player player, Section section) {
        ArrayList<String> labels = new ArrayList<String>();
        long balance = this.balance(player);
        for (Good good : section.goods()) {
            labels.add(good.name() + "\n\u00a78" + ShopModule.sizeText(good) + " \u00b7 " + (balance >= (long)good.price() ? "\u00a7e" : "\u00a7c") + good.price() + " " + this.currency());
        }
        labels.add("\u00a7e\u2190 \u041d\u0430\u0437\u0430\u0434 \u0432 \u043c\u0430\u0433\u0430\u0437\u0438\u043d");
        String body = "\u00a78" + section.hint() + "\n\u00a7e\u0411\u0430\u043b\u0430\u043d\u0441: \u00a7f" + balance + " " + this.currency() + "\n\n\u00a77\u0412\u044b\u0431\u0435\u0440\u0438 \u0442\u043e\u0432\u0430\u0440:";
        NEXORASurvival.choose(player, "\u00a7l\u00a70\u041c\u0410\u0413\u0410\u0417\u0418\u041d \u00b7 " + section.title(), body, labels, index -> {
            if (index < section.goods().size()) {
                this.openGood(player, section, section.goods().get(index));
            } else {
                this.openRoot(player);
            }
        });
    }

    private void openGood(Player player, Section section, Good good) {
        int[] nArray;
        long balance = this.balance(player);
        if (good.single()) {
            int[] nArray2 = new int[1];
            nArray = nArray2;
            nArray2[0] = 1;
        } else {
            nArray = PACK_OPTIONS;
        }
        int[] packs = nArray;
        ArrayList<String> labels = new ArrayList<String>();
        for (int pack : packs) {
            long total = (long)good.price() * (long)pack;
            String what = good.single() ? "\u041a\u0443\u043f\u0438\u0442\u044c" : "\u041a\u0443\u043f\u0438\u0442\u044c \u00d7" + pack + " (" + (long)good.count() * (long)pack + " \u0448\u0442.)";
            labels.add((balance >= total ? "\u00a7a" : "\u00a7c") + what + "\n\u00a78" + total + " " + this.currency() + (balance >= total ? "" : " \u00b7 \u043d\u0435 \u0445\u0432\u0430\u0442\u0430\u0435\u0442"));
        }
        labels.add("\u00a7e\u2190 \u041d\u0430\u0437\u0430\u0434 \u043a \u0440\u0430\u0437\u0434\u0435\u043b\u0443");
        String body = LINE + good.name() + "\n\u00a77" + good.description() + "\n\u00a78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\n\u00a7f\u0412 \u043d\u0430\u0431\u043e\u0440\u0435: \u00a7e" + ShopModule.sizeText(good) + "\n\u00a7f\u0426\u0435\u043d\u0430 \u043d\u0430\u0431\u043e\u0440\u0430: \u00a7e" + good.price() + " " + this.currency() + "\n\u00a7f\u0422\u0432\u043e\u0439 \u0431\u0430\u043b\u0430\u043d\u0441: \u00a7e" + balance + " " + this.currency();
        NEXORASurvival.choose(player, "\u00a7l\u00a70\u0422\u041e\u0412\u0410\u0420", body, labels, index -> {
            if (index < packs.length) {
                this.buy(player, good, packs[index]);
            }
            this.openGoodOrSection(player, section, good, index < packs.length);
        });
    }

    private void openGoodOrSection(Player player, Section section, Good good, boolean stayOnGood) {
        if (stayOnGood) {
            this.openGood(player, section, good);
        } else {
            this.openSection(player, section);
        }
    }

    private void buy(Player player, Good good, int packs) {
        long total = (long)good.price() * (long)packs;
        long balance = this.balance(player);
        if (balance < total) {
            player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7c\u041d\u0435 \u0445\u0432\u0430\u0442\u0430\u0435\u0442 \u043c\u043e\u043d\u0435\u0442. \u041d\u0443\u0436\u043d\u043e \u00a7e" + total + "\u00a7c, \u0443 \u0442\u0435\u0431\u044f \u00a7e" + balance + "\u00a7c.");
            return;
        }
        ArrayList<Item> stacks = new ArrayList<Item>();
        for (int i = 0; i < packs; ++i) {
            for (Item item : good.factory().get()) {
                stacks.addAll(ShopModule.split(item));
            }
        }
        if (!ShopModule.fits(player, stacks)) {
            player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7c\u041d\u0435 \u0445\u0432\u0430\u0442\u0430\u0435\u0442 \u043c\u0435\u0441\u0442\u0430 \u0432 \u0438\u043d\u0432\u0435\u043d\u0442\u0430\u0440\u0435. \u041c\u043e\u043d\u0435\u0442\u044b \u043d\u0435 \u0441\u043f\u0438\u0441\u0430\u043d\u044b.");
            return;
        }
        if (!this.plugin.economy().withdraw(player.getUniqueId(), total)) {
            player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7c\u041f\u043e\u043a\u0443\u043f\u043a\u0430 \u043d\u0435 \u043f\u0440\u043e\u0448\u043b\u0430: \u0431\u0430\u043b\u0430\u043d\u0441 \u0438\u0437\u043c\u0435\u043d\u0438\u043b\u0441\u044f. \u041c\u043e\u043d\u0435\u0442\u044b \u043d\u0435 \u0441\u043f\u0438\u0441\u0430\u043d\u044b.");
            return;
        }
        for (Item stack : stacks) {
            player.getInventory().addItem(new Item[]{stack});
        }
        player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7a\u041a\u0443\u043f\u043b\u0435\u043d\u043e: " + good.name() + (String)(good.single() ? "" : " \u00a77\u00d7" + (long)good.count() * (long)packs) + " \u00a78\u0437\u0430 \u00a7e" + total + " " + this.currency() + "\u00a7a.");
        if (good.single() && good.count() > 1) {
            player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a77\u041f\u043e\u043b\u043d\u044b\u0439 \u043a\u043e\u043c\u043f\u043b\u0435\u043a\u0442 \u0432\u044b\u0434\u0430\u043d. \u0411\u043e\u043d\u0443\u0441 \u0434\u0435\u0439\u0441\u0442\u0432\u0443\u0435\u0442 \u043f\u0440\u0438 \u043d\u043e\u0448\u0435\u043d\u0438\u0438 \u0432\u0441\u0435\u0445 4 \u0447\u0430\u0441\u0442\u0435\u0439.");
        }
    }

    private static List<Item> split(Item item) {
        Item part;
        ArrayList<Item> result = new ArrayList<Item>();
        int max = Math.max(1, item.getMaxStackSize());
        for (int left = item.getCount(); left > 0; left -= part.getCount()) {
            part = item.clone();
            part.setCount(Math.min(max, left));
            result.add(part);
        }
        return result;
    }

    private static boolean fits(Player player, List<Item> stacks) {
        int size = player.getInventory().getSize();
        Item[] slots = new Item[size];
        for (int i = 0; i < size; ++i) {
            Item current = player.getInventory().getItem(i);
            slots[i] = current == null ? Item.get((int)0, (Integer)0, (int)0) : current.clone();
        }
        for (Item stack : stacks) {
            int i;
            int left = stack.getCount();
            int max = Math.max(1, stack.getMaxStackSize());
            for (i = 0; i < size && left > 0; ++i) {
                Item slot = slots[i];
                if (slot.isNull() || !slot.equals(stack, true, true) || slot.getCount() >= max) continue;
                int moved = Math.min(max - slot.getCount(), left);
                slot.setCount(slot.getCount() + moved);
                left -= moved;
            }
            for (i = 0; i < size && left > 0; ++i) {
                if (!slots[i].isNull()) continue;
                Item placed = stack.clone();
                placed.setCount(Math.min(max, left));
                slots[i] = placed;
                left -= placed.getCount();
            }
            if (left <= 0) continue;
            return false;
        }
        return true;
    }

    private long balance(Player player) {
        return this.plugin.economy().balance(player.getUniqueId());
    }

    private String currency() {
        return this.plugin.getConfig().getString("economy.currency", "\u043c\u043e\u043d\u0435\u0442");
    }

    private static String sizeText(Good good) {
        if (good.single()) {
            return good.count() > 1 ? "\u043a\u043e\u043c\u043f\u043b\u0435\u043a\u0442 \u0438\u0437 " + good.count() + " \u0447\u0430\u0441\u0442\u0435\u0439" : "1 \u0448\u0442.";
        }
        return good.count() + " \u0448\u0442.";
    }

    private record Section(String title, String hint, List<Good> goods) {
    }

    private record Good(String name, String description, int price, int count, boolean single, Supplier<List<Item>> factory) {
    }
}

