import json
import random
import time

import yaml
from pathlib import Path
from typing import Any

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import ActorDamageEvent, PlayerInteractEvent, PlayerJoinEvent, PlayerQuitEvent, event_handler
from endstone.form import ActionForm
from endstone.inventory import ItemStack
from endstone.plugin import Plugin

try:
    from endstone_inventoryui import Menu, MenuType
except ImportError:
    Menu = None
    MenuType = None


class NEXORADonShop(Plugin):
    """Endstone port of the newer 22-item NEXORA donor shop."""

    api_version = "0.11"
    soft_depend = ["inventoryui"]
    commands = {
        "donshop": {
            "description": "Открыть новый магазин особых предметов NEXORA.",
            "usages": ["/donshop", "/donshop list", "/donshop give <player: str> <id: str>"],
            "permissions": ["nexora.donshop.use"],
        },
        "nexcoins": {
            "description": "Показать баланс NEXCoins.",
            "usages": ["/nexcoins", "/nexcoins <player: str>"],
            "permissions": ["nexora.donshop.use"],
        },
        "nexcoin": {
            "description": "Управление валютой NEXCoins.",
            "usages": ["/nexcoin <give|take|set> <player: str> <amount: int>"],
            "permissions": ["nexora.donshop.use"],
        },
    }
    permissions = {
        "nexora.donshop.use": {"description": "Открывать магазин особых предметов.", "default": True},
        "nexora.donshop.coins": {"description": "Управлять NEXCoins.", "default": "op"},
        "nexora.donshop.admin": {"description": "Бесплатно выдавать предметы магазина.", "default": "op"},
    }

    PREFIX = "§8[§b✦ §lNEXORA§8] §r"
    CATEGORIES = {
        "talisman": ("§l§dТАЛИСМАНЫ", "Пассивные бонусы, пока предмет находится в инвентаре", "minecraft:totem_of_undying"),
        "sword": ("§l§cМЕЧИ", "Зачарованные клинки с особыми ударами", "minecraft:netherite_sword"),
        "armor": ("§l§bНАБОРЫ БРОНИ", "Полные комплекты с бонусом за четыре части", "minecraft:netherite_chestplate"),
        "orb": ("§l§aСФЕРЫ", "Положи сферу в левую руку, чтобы получить усиления", "minecraft:heart_of_the_sea"),
        "potion": ("§l§5ЗЕЛЬЯ", "Одноразовые эликсиры с мощными эффектами", "minecraft:experience_bottle"),
    }

    # The Nukkit catalogue sells three elixirs per purchase.
    POTION_PACK = 3
    ENCHANTMENTS = {
        "s_abyss": {"minecraft:sharpness": 5, "minecraft:looting": 3, "minecraft:unbreaking": 3},
        "s_storm": {"minecraft:sharpness": 5, "minecraft:fire_aspect": 1, "minecraft:knockback": 2, "minecraft:unbreaking": 3},
        "s_frost": {"minecraft:sharpness": 5, "minecraft:looting": 3, "minecraft:unbreaking": 3},
        "s_dawn": {"minecraft:sharpness": 4, "minecraft:looting": 3, "minecraft:mending": 1, "minecraft:unbreaking": 3},
        "a_dragon": {"minecraft:protection": 4, "minecraft:mending": 1, "minecraft:unbreaking": 3},
        "a_shadow": {"minecraft:protection": 3, "minecraft:unbreaking": 3},
        "a_titan": {"minecraft:protection": 4, "minecraft:thorns": 3, "minecraft:unbreaking": 3},
    }

    # IDs, prices and effects are taken from the newer feature/nexora-menus-v2 catalogue.
    GOODS: dict[str, dict[str, Any]] = {
        "t_phoenix": {"cat":"talisman","name":"§6§lТалисман Феникса","item":"minecraft:magma_cream","price":700,"desc":"Пламя, которое не даёт сгореть","lore":["Прилив здоровья I (+2 сердца)","Огнестойкость"],"effects":[("health_boost",0),("fire_resistance",0)]},
        "t_wind": {"cat":"talisman","name":"§b§lТалисман Ветра","item":"minecraft:feather","price":600,"desc":"Лёгкость птицы","lore":["Скорость I","Прыгучесть II","Нет урона от падения"],"effects":[("speed",0),("jump_boost",1)]},
        "t_titan": {"cat":"talisman","name":"§c§lТалисман Титана","item":"minecraft:netherite_ingot","price":900,"desc":"Сила гор в одном камне","lore":["Сила I","Спешка I"],"effects":[("strength",0),("haste",0)]},
        "t_deep": {"cat":"talisman","name":"§3§lТалисман Глубин","item":"minecraft:prismarine_crystals","price":500,"desc":"Тьма и вода ему не помеха","lore":["Ночное зрение","Подводное дыхание"],"effects":[("night_vision",0),("water_breathing",0)]},
        "t_immortal": {"cat":"talisman","name":"§d§lПечать Бессмертия","item":"minecraft:nether_star","price":2500,"desc":"Один раз спасает от смертельного удара","lore":["Спасает от смертельного удара","Лечит до половины здоровья","Регенерация II и защита на 3 сек.","Перезарядка: 10 минут"],"effects":[]},
        "s_abyss": {"cat":"sword","name":"§5§lКлинок Бездны","item":"minecraft:netherite_sword","price":2200,"desc":"Пьёт жизнь врагов","lore":["Острота V · Добыча III · Прочность III","30% шанс наложить иссушение","15% урона возвращается тебе"],"effects":[]},
        "s_storm": {"cat":"sword","name":"§e§lГромовой Раскол","item":"minecraft:diamond_sword","price":1800,"desc":"Удар, после которого гремит небо","lore":["Острота V · Возгорание I · Отдача II · Прочность III","20% шанс +4 урона и замедление врага"],"effects":[]},
        "s_frost": {"cat":"sword","name":"§b§lЛедяной Клык","item":"minecraft:iron_sword","price":1500,"desc":"Враг не уйдёт от холодной стали","lore":["Острота V · Добыча III · Прочность III","Каждый удар замедляет врага","25% шанс сильного замедления"],"effects":[]},
        "s_dawn": {"cat":"sword","name":"§6§lКлинок Рассвета","item":"minecraft:golden_sword","price":1600,"desc":"Каждый удар лечит хозяина","lore":["Острота IV · Добыча III · Починка · Прочность III","Каждый удар лечит на ½ сердца","15% шанс Регенерации II и Скорости"],"effects":[]},
        "a_dragon": {"cat":"armor","name":"§5§lДоспех Дракона","item":"minecraft:netherite_chestplate","price":4500,"desc":"Чешуя, которую не берёт огонь","lore":["Полный комплект: урон −12%","Огнестойкость","Прилив здоровья I (+2 сердца)"],"effects":[("fire_resistance",0),("health_boost",0)],"set":["minecraft:netherite_helmet","minecraft:netherite_chestplate","minecraft:netherite_leggings","minecraft:netherite_boots"]},
        "a_shadow": {"cat":"armor","name":"§8§lТеневая Кольчуга","item":"minecraft:chainmail_chestplate","price":3000,"desc":"Тише тени, быстрее ветра","lore":["Полный комплект: скорость II","Прыгучесть I","Урон по тебе −8%"],"effects":[("speed",1),("jump_boost",0)],"set":["minecraft:chainmail_helmet","minecraft:chainmail_chestplate","minecraft:chainmail_leggings","minecraft:chainmail_boots"]},
        "a_titan": {"cat":"armor","name":"§b§lБроня Титана","item":"minecraft:diamond_chestplate","price":3800,"desc":"Тяжёлая, прочная, колючая","lore":["Полный комплект: прилив здоровья II (+4 сердца)","Урон по тебе −10%"],"effects":[("health_boost",1)],"set":["minecraft:diamond_helmet","minecraft:diamond_chestplate","minecraft:diamond_leggings","minecraft:diamond_boots"]},
        "o_life": {"cat":"orb","name":"§c§lСфера Жизни","item":"minecraft:heart_of_the_sea","price":600,"desc":"Бьётся, как живое сердце","lore":["Регенерация I"],"effects":[("regeneration",0)]},
        "o_storm": {"cat":"orb","name":"§f§lСфера Бури","item":"minecraft:phantom_membrane","price":700,"desc":"Несёт тебя, как порыв ветра","lore":["Скорость II","Прыгучесть I"],"effects":[("speed",1),("jump_boost",0)]},
        "o_fury": {"cat":"orb","name":"§6§lСфера Ярости","item":"minecraft:blaze_powder","price":900,"desc":"Горячая, как кузнечный огонь","lore":["Сила I","Спешка I"],"effects":[("strength",0),("haste",0)]},
        "o_abyss": {"cat":"orb","name":"§9§lСфера Бездны","item":"minecraft:amethyst_shard","price":500,"desc":"Холодный свет глубин","lore":["Ночное зрение","Подводное дыхание"],"effects":[("night_vision",0),("water_breathing",0)]},
        "p_berserk": {"cat":"potion","name":"§c§lНектар Берсерка","item":"minecraft:honey_bottle","price":500,"desc":"Кровь кипит, руки сами тянутся к топору","lore":["Сила II (3:00)","Спешка II (3:00)"],"effects":[("strength",1,180),("haste",1,180)]},
        "p_cheetah": {"cat":"potion","name":"§e§lЭликсир Гепарда","item":"minecraft:potion","price":400,"desc":"Догонишь даже собственную тень","lore":["Скорость III (4:00)","Прыгучесть III (4:00)"],"effects":[("speed",2,240),("jump_boost",2,240)]},
        "p_phoenix": {"cat":"potion","name":"§6§lСлеза Феникса","item":"minecraft:ghast_tear","price":700,"desc":"Возвращает с того света, и не только","lore":["Полное исцеление","Регенерация III (0:20)","Поглощение IV (2:00)","Огнестойкость (5:00)"],"effects":[("regeneration",2,20),("absorption",3,120),("fire_resistance",0,300)]},
        "p_miner": {"cat":"potion","name":"§7§lГномий Самогон","item":"minecraft:experience_bottle","price":300,"desc":"Крепкий, зато шахта становится светлее","lore":["Спешка III (5:00)","Ночное зрение (8:00)"],"effects":[("haste",2,300),("night_vision",0,480)]},
        "p_dragon": {"cat":"potion","name":"§5§lДыхание Дракона","item":"minecraft:dragon_breath","price":800,"desc":"Чешуя, которую не берёт ни огонь, ни меч","lore":["Сопротивление III (1:30)","Огнестойкость (5:00)","Сила I (1:30)"],"effects":[("resistance",2,90),("fire_resistance",0,300),("strength",0,90)]},
        "p_ghost": {"cat":"potion","name":"§f§lЭктоплазма Призрака","item":"minecraft:phantom_membrane","price":550,"desc":"Тебя нет. Совсем. Ну почти","lore":["Невидимость (3:00)","Скорость II (3:00)","Ночное зрение (3:00)"],"effects":[("invisibility",0,180),("speed",1,180),("night_vision",0,180)]},
    }

    def on_enable(self) -> None:
        self.save_default_config()
        self.wallet_path = self.data_folder / "nexcoins.json"
        self.wallet: dict[str, int] = {}
        if self.wallet_path.exists():
            loaded = json.loads(self.wallet_path.read_text(encoding="utf-8"))
            if not isinstance(loaded, dict):
                raise RuntimeError("nexcoins.json должен содержать объект; магазин остановлен, чтобы не потерять данные.")
            self.wallet = {str(k): max(0, int(v)) for k, v in loaded.items() if str(k) != "_names"}
        self._import_legacy_wallet()
        self.cooldowns: dict[str, float] = {}
        self.seal_cooldowns: dict[str, float] = {}
        self.open_menus: dict[str, Any] = {}
        menu_settings = self.config.get("menu", {})
        use_chest = bool(menu_settings.get("use_inventoryui", False)) if isinstance(menu_settings, dict) else False
        self.inventoryui_available = use_chest and Menu is not None and MenuType is not None
        if not self.inventoryui_available:
            self.logger.info("NEXORA_DonShop использует безопасные формы; 54-слотовый режим выключен до проверки совместимой InventoryUI.")
        self.register_events(self)
        self.server.scheduler.run_task(self, self._tick_buffs, delay=20, period=20)
        self.logger.info(f"NEXORA_DonShop 0.1.0 включён: /donshop, {len(self.GOODS)} товаров, валюта NEXCoins, меню 54 слота: {self.inventoryui_available}.")

    def on_disable(self) -> None:
        for menu in list(getattr(self, "open_menus", {}).values()):
            try:
                menu.close_all()
            except Exception:
                pass
        self.open_menus.clear()
        self._save_wallet()

    def _import_legacy_wallet(self) -> None:
        if self.wallet:
            return
        candidates = (
            self.data_folder.parent / "NEXORA_Donate" / "nexcoins.yml",
            self.data_folder.parent / "legacy" / "NEXORA_Donate" / "nexcoins.yml",
        )
        source = next((path for path in candidates if path.is_file()), None)
        if source is None:
            return
        try:
            raw = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
            balances = raw.get("balances", {}) if isinstance(raw, dict) else {}
            if not isinstance(balances, dict):
                raise ValueError("секция balances должна быть YAML-объектом")
            for player_id, value in balances.items():
                try:
                    self.wallet[str(player_id)] = max(0, int(value))
                except (TypeError, ValueError):
                    continue
            if self.wallet:
                self._save_wallet()
                self.logger.info(f"Импортированы старые NEXCoins из {source}; исходный nexcoins.yml не изменён.")
        except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
            self.logger.error(f"Не удалось импортировать старый nexcoins.yml: {exc}")

    def _save_wallet(self) -> None:
        self.wallet_path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.wallet_path.with_suffix(".json.tmp")
        tmp.write_text(json.dumps(self.wallet, ensure_ascii=False, indent=2, sort_keys=True), encoding="utf-8")
        tmp.replace(self.wallet_path)

    @staticmethod
    def _uuid(player: Player) -> str:
        return str(player.unique_id)

    def _balance(self, player: Player) -> int:
        return int(self.wallet.get(self._uuid(player), 0))

    def _give_coins(self, player: Player, amount: int) -> None:
        key = self._uuid(player)
        self.wallet[key] = self._balance(player) + amount
        self._save_wallet()

    def _take_coins(self, player: Player, amount: int) -> bool:
        key = self._uuid(player)
        if amount <= 0 or self._balance(player) < amount:
            return False
        self.wallet[key] = self._balance(player) - amount
        self._save_wallet()
        return True

    def _make_item(self, good_id: str, base_type: str | None = None, amount: int = 1) -> ItemStack:
        good = self.GOODS[good_id]
        item = ItemStack(base_type or good["item"], amount)
        meta = item.item_meta
        meta.display_name = good["name"]
        for enchantment, level in self.ENCHANTMENTS.get(good_id, {}).items():
            meta.add_enchant(enchantment, level, True)
        meta.lore = ["§7" + good["desc"], ""] + ["§e▸ " + line for line in good["lore"]] + ["", "§8NEXORA_DON:" + good_id]
        item.item_meta = meta
        return item

    def _open_shop(self, player: Player) -> None:
        if self.inventoryui_available:
            self._show_chest(player, "root")
        else:
            self._open_root(player)

    def _open_shop_category(self, player: Player, category: str) -> None:
        if self.inventoryui_available:
            self._show_chest(player, "category", category=category)
        else:
            self._open_category(player, category)

    def _open_shop_good(self, player: Player, good_id: str) -> None:
        if self.inventoryui_available:
            self._show_chest(player, "good", good_id=good_id)
        else:
            self._open_shop_good(player, good_id)

    @staticmethod
    def _menu_item(type_id: str, title: str, lore: list[str] | None = None) -> ItemStack:
        item = ItemStack(type_id, 1)
        meta = item.item_meta
        meta.display_name = title
        meta.lore = lore or []
        item.item_meta = meta
        return item

    def _show_chest(self, player: Player, page: str, category: str | None = None,
                    good_id: str | None = None) -> None:
        if not self.inventoryui_available:
            self._open_root(player)
            return
        player_key = self._uuid(player)
        previous = self.open_menus.get(player_key)
        if previous is not None:
            try:
                previous.close(player)
            except Exception:
                pass

        titles = {
            "root": "§l§dДОНАТ-МАГАЗИН",
            "category": self.CATEGORIES[category][0] if category else "§l§dДОНАТ-МАГАЗИН",
            "good": self.GOODS[good_id]["name"] if good_id else "§l§dДОНАТ-МАГАЗИН",
        }
        menu = Menu(MenuType.DOUBLE_CHEST, titles[page])
        for slot in range(54):
            menu.inventory.set_item(slot, self._menu_item("minecraft:gray_stained_glass_pane", "§8 "))
        menu.inventory.set_item(4, self._menu_item(
            "minecraft:diamond", f"§bБаланс: §f{self._balance(player)} NEXCoins",
            ["§7Премиальная валюта NEXORA", "§7Команда: §e/nexcoins"],
        ))

        if page == "root":
            slots = (11, 12, 13, 14, 15)
            for (cat_id, (title, hint, icon)), slot in zip(self.CATEGORIES.items(), slots):
                count = sum(1 for good in self.GOODS.values() if good["cat"] == cat_id)
                menu.inventory.set_item(slot, self._menu_item(
                    icon, title, [f"§7{hint}", "", f"§8Товаров: §f{count}", "", "§e▶ Нажми, чтобы открыть"],
                ))
            menu.inventory.set_item(31, self._menu_item(
                "minecraft:book", "§bО магазине",
                ["§7Покупки за NEXCoins", "§7Талисманы работают из инвентаря",
                 "§7Сферы держи в левой руке", "§7Броню надевай полным комплектом",
                 "§7Зелья используй правым кликом"],
            ))
            menu.inventory.set_item(49, self._menu_item("minecraft:barrier", "§cЗакрыть"))
        elif page == "category" and category:
            goods = [(gid, data) for gid, data in self.GOODS.items() if data["cat"] == category]
            first = 9 + (9 - len(goods)) // 2
            for index, (item_id, good) in enumerate(goods):
                menu.inventory.set_item(first + index, self._menu_item(
                    good["item"], good["name"],
                    [f"§7{good['desc']}", "", *[f"§e▸ {line}" for line in good["lore"]],
                     "", f"§7Цена: §b{self._price(item_id)} NEXCoins", "§e▶ Нажми для подробностей"],
                ))
            menu.inventory.set_item(45, self._menu_item("minecraft:arrow", "§e← В магазин"))
            menu.inventory.set_item(49, self._menu_item(
                self.CATEGORIES[category][2], self.CATEGORIES[category][0],
                [f"§7{self.CATEGORIES[category][1]}"],
            ))
            menu.inventory.set_item(53, self._menu_item("minecraft:barrier", "§cЗакрыть"))
        elif page == "good" and good_id:
            good = self.GOODS[good_id]
            price = self._price(good_id)
            pieces = good.get("set", [good["item"]])
            piece_count = self.POTION_PACK if good["cat"] == "potion" else len(pieces)
            menu.inventory.set_item(22, self._make_item(good_id))
            if len(pieces) > 1:
                for slot, item_type in zip((19, 20, 24, 25), pieces):
                    menu.inventory.set_item(slot, self._make_item(good_id, item_type))
            affordable = self._balance(player) >= price
            menu.inventory.set_item(31, self._menu_item(
                "minecraft:emerald" if affordable else "minecraft:redstone",
                "§a§lКУПИТЬ" if affordable else "§c§lНЕ ХВАТАЕТ МОНЕТ",
                [f"§7Цена: §b{price} NEXCoins",
                 f"§7Баланс: §f{self._balance(player)} NEXCoins",
                 f"§7Получишь предметов: §f{piece_count}", "",
                 "§a▶ Нажми, чтобы купить" if affordable else "§cНедостаточно NEXCoins"],
            ))
            menu.inventory.set_item(45, self._menu_item("minecraft:arrow", "§e← Назад"))
            menu.inventory.set_item(53, self._menu_item("minecraft:barrier", "§cЗакрыть"))

        def close_listener(closed_player: Player) -> None:
            if self.open_menus.get(player_key) is menu:
                self.open_menus.pop(player_key, None)

        menu.set_close_listener(close_listener)
        menu.set_listener(lambda transaction: self._on_chest_click(
            transaction, page, category=category, good_id=good_id
        ))
        self.open_menus[player_key] = menu
        menu.send_to(player)

    def _on_chest_click(self, transaction: Any, page: str, category: str | None = None,
                        good_id: str | None = None) -> Any:
        player = transaction.player
        slot = transaction.slot
        if page == "root":
            category_slots = {11: "talisman", 12: "sword", 13: "armor", 14: "orb", 15: "potion"}
            if slot in category_slots:
                self._open_shop_category(player, category_slots[slot])
            elif slot == 49:
                menu = self.open_menus.get(self._uuid(player))
                if menu is not None:
                    menu.close(player)
        elif page == "category" and category:
            goods = [gid for gid, good in self.GOODS.items() if good["cat"] == category]
            first = 9 + (9 - len(goods)) // 2
            selected = slot - first
            if 0 <= selected < len(goods):
                self._open_shop_good(player, goods[selected])
            elif slot == 45:
                self._open_shop(player)
            elif slot == 53:
                menu = self.open_menus.get(self._uuid(player))
                if menu is not None:
                    menu.close(player)
        elif page == "good" and good_id:
            if slot == 31:
                self._buy(player, good_id)
            elif slot == 45:
                self._open_shop_category(player, self.GOODS[good_id]["cat"])
            elif slot == 53:
                menu = self.open_menus.get(self._uuid(player))
                if menu is not None:
                    menu.close(player)
        return transaction.discard()

    def _open_root(self, player: Player) -> None:
        content = (
            "§8━━━━━━━━━━━━━━━━━━━━\n§7Особые предметы и экипировка NEXORA.\n"
            f"§7Твой баланс: §b{self._balance(player)} NEXCoins\n"
            "§8Талисманы работают из инвентаря, сферы — из левой руки."
        )
        form = ActionForm(title="§l§0✦ NEXORA · ДОНАТ-МАГАЗИН", content=content)
        for cat_id, (title, hint, icon) in self.CATEGORIES.items():
            count = sum(1 for g in self.GOODS.values() if g["cat"] == cat_id)
            form.add_button(f"{title}\n§8{hint}\n§7Товаров: §f{count}", icon=icon.replace("minecraft:", "textures/items/"),
                            on_click=lambda selected, category=cat_id: self._open_shop_category(selected, category))
        form.add_button("§bМой баланс NEXCoins", icon="textures/items/diamond",
                        on_click=lambda selected: self._open_root(selected))
        player.send_form(form)

    def _open_category(self, player: Player, category: str) -> None:
        title, hint, icon = self.CATEGORIES[category]
        goods = [(gid, data) for gid, data in self.GOODS.items() if data["cat"] == category]
        form = ActionForm(title=f"§l§0NEXORA · {title}", content=f"§7{hint}\n§7Баланс: §b{self._balance(player)} NEXCoins")
        for good_id, good in goods:
            form.add_button(
                f"{good['name']}\n§8{good['desc']}\n§eЦена: §b{self._price(good_id)} NEXCoins",
                icon=good["item"].replace("minecraft:", "textures/items/"),
                on_click=lambda selected, item_id=good_id: self._open_shop_good(selected, item_id),
            )
        form.add_button("§e← Назад к категориям", on_click=self._open_shop)
        player.send_form(form)

    def _price(self, good_id: str) -> int:
        prices = self.config.get("prices", {})
        try:
            return max(1, int(prices.get(good_id, self.GOODS[good_id]["price"])))
        except (TypeError, ValueError, AttributeError):
            return int(self.GOODS[good_id]["price"])

    def _open_good(self, player: Player, good_id: str) -> None:
        good = self.GOODS[good_id]
        price = self._price(good_id)
        pieces = good.get("set", [good["item"]])
        piece_count = self.POTION_PACK if good["cat"] == "potion" else len(pieces)
        details = "\n".join("§e▸ " + line for line in good["lore"])
        form = ActionForm(
            title=f"§l§0{good['name']}",
            content=(
                f"§7{good['desc']}\n\n{details}\n\n"
                f"§7Цена: §b{price} NEXCoins\n§7Баланс: §f{self._balance(player)} NEXCoins\n"
                f"§7Получишь предметов: §f{piece_count}"
            ),
        )
        form.add_button("§a✦ КУПИТЬ", icon="textures/items/emerald",
                        on_click=lambda selected: self._buy(selected, good_id))
        form.add_button("§e← НАЗАД", on_click=lambda selected: self._open_shop_category(selected, good["cat"]))
        player.send_form(form)

    def _buy(self, player: Player, good_id: str) -> None:
        good = self.GOODS[good_id]
        types = good.get("set", [good["item"]])
        free = sum(1 for item in player.inventory.contents if item is None)
        if free < len(types):
            player.send_message(self.PREFIX + "§cОсвободи место в инвентаре: нужно слотов — " + str(len(types)) + ".")
            self._open_shop_good(player, good_id)
            return
        price = self._price(good_id)
        if self._balance(player) < price:
            player.send_message(self.PREFIX + f"§cНе хватает NEXCoins: нужно {price}, у тебя {self._balance(player)}.")
            self._open_shop_good(player, good_id)
            return
        # Check again immediately before charging; no item is delivered if the charge fails.
        if not self._take_coins(player, price):
            player.send_message(self.PREFIX + "§cНе удалось списать NEXCoins. Покупка отменена.")
            return
        amount = self.POTION_PACK if good["cat"] == "potion" else 1
        for item_type in types:
            item = self._make_item(good_id, item_type, amount)
            leftovers = player.inventory.add_item(item)
            if leftovers:
                # The free-slot check is conservative; if the API still rejects delivery, refund the full price.
                self._give_coins(player, price)
                player.send_message(self.PREFIX + "§cНе удалось выдать предметы. Монеты возвращены.")
                return
        player.send_message(self.PREFIX + f"§aПокупка успешна: §f{good['name']} §7за §b{price} NEXCoins.")
        self._open_shop_category(player, good["cat"])

    def _list(self, sender: CommandSender) -> None:
        for good_id, good in self.GOODS.items():
            sender.send_message(f"§7{good_id} §8— §f{good['name']} §8(§b{self._price(good_id)} NEXCoins§8)")

    def _handle_coins(self, sender: CommandSender, command_name: str, args: list[str]) -> bool:
        if command_name == "nexcoins":
            if not args:
                if isinstance(sender, Player):
                    sender.send_message(self.PREFIX + f"§7Твой баланс: §b{self._balance(sender)} NEXCoins")
                else:
                    sender.send_message("Использование: /nexcoins <игрок>")
                return True
            if len(args) != 1 or not (sender.is_op or sender.has_permission("nexora.donshop.coins")):
                sender.send_message("§cНедостаточно прав. Для просмотра чужого баланса: /nexcoins <игрок>.")
                return True
            target = self.server.get_player(args[0])
            if target is None:
                sender.send_message("§cИгрок должен быть онлайн.")
                return True
            sender.send_message(self.PREFIX + f"§7Баланс §f{target.name}§7: §b{self._balance(target)} NEXCoins")
            return True

        if len(args) != 3 or args[0].lower() not in {"give", "take", "set"}:
            sender.send_message("§e/nexcoin <give|take|set> <игрок> <количество>")
            return True
        if not (sender.is_op or sender.has_permission("nexora.donshop.coins")):
            sender.send_message("§cНедостаточно прав.")
            return True
        target = self.server.get_player(args[1])
        try:
            amount = int(args[2])
        except ValueError:
            amount = -1
        if target is None or amount < 0 or amount > 1_000_000_000:
            sender.send_message("§cИгрок должен быть онлайн, количество — от 0 до 1 000 000 000.")
            return True
        action = args[0].lower()
        if action == "give":
            if amount <= 0:
                sender.send_message("§cДля give укажи сумму больше нуля.")
                return True
            self._give_coins(target, amount)
        elif action == "take":
            if amount <= 0 or not self._take_coins(target, amount):
                sender.send_message("§cНедостаточно средств или неверная сумма.")
                return True
        else:
            self.wallet[self._uuid(target)] = amount
            self._save_wallet()
        sender.send_message(self.PREFIX + f"§aБаланс {target.name}: §b{self._balance(target)} NEXCoins.")
        target.send_message(self.PREFIX + f"§7Твой баланс: §b{self._balance(target)} NEXCoins.")
        return True

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if command.name.lower() in {"nexcoins", "nexcoin"}:
            return self._handle_coins(sender, command.name.lower(), args)
        if command.name.lower() != "donshop":
            return False
        if not args:
            if not isinstance(sender, Player):
                sender.send_message("Команда доступна только игроку.")
                return True
            self._open_shop(sender)
            return True
        sub = args[0].lower()
        if sub == "list":
            self._list(sender)
            return True
        if sub == "give" and len(args) == 3 and (sender.is_op or sender.has_permission("nexora.donshop.admin")):
            target = self.server.get_player(args[1])
            good_id = args[2]
            if target is None or good_id not in self.GOODS:
                sender.send_message(self.PREFIX + "§cИгрок должен быть онлайн, id проверь в /donshop list.")
                return True
            good = self.GOODS[good_id]
            amount = self.POTION_PACK if good["cat"] == "potion" else 1
            for item_type in good.get("set", [good["item"]]):
                target.inventory.add_item(self._make_item(good_id, item_type, amount))
            sender.send_message(self.PREFIX + f"§aВыдано: {self.GOODS[good_id]['name']} §7→ {target.name}")
            return True
        sender.send_message(self.PREFIX + "§e/donshop §7| §e/donshop list §7| §e/donshop give <игрок> <id>")
        return True

    def _has_item(self, player: Player, good_id: str) -> bool:
        marker = "NEXORA_DON:" + good_id
        for item in player.inventory.contents:
            if item is not None and any(marker in line for line in (item.item_meta.lore or [])):
                return True
        return False

    def _tick_buffs(self) -> None:
        caps = {"speed": 3, "jump_boost": 3, "strength": 2, "haste": 2,
                "regeneration": 2, "health_boost": 4}
        for player in self.server.online_players:
            try:
                levels: dict[str, int] = {}

                def merge(good_id: str) -> None:
                    for effect, amplifier in self.GOODS[good_id]["effects"]:
                        levels[effect] = levels.get(effect, 0) + amplifier + 1

                for good_id, good in self.GOODS.items():
                    if good["cat"] == "talisman" and good_id != "t_immortal" and self._has_item(player, good_id):
                        merge(good_id)

                offhand = player.inventory.item_in_off_hand
                if offhand is not None:
                    lore = offhand.item_meta.lore or []
                    for good_id, good in self.GOODS.items():
                        marker = "NEXORA_DON:" + good_id
                        if good["cat"] == "orb" and any(marker in line for line in lore):
                            merge(good_id)

                armor = [player.inventory.helmet, player.inventory.chestplate,
                         player.inventory.leggings, player.inventory.boots]
                for good_id, good in self.GOODS.items():
                    if good["cat"] == "armor" and good.get("set"):
                        marker = "NEXORA_DON:" + good_id
                        if all(piece is not None and any(marker in line for line in (piece.item_meta.lore or [])) for piece in armor):
                            merge(good_id)

                for effect, level in levels.items():
                    amplifier = min(caps.get(effect, 1), level) - 1
                    player.perform_command(f"effect @s {effect} 3 {amplifier} true")
            except Exception as exc:
                self.logger.warning(f"Не удалось обновить эффекты NEXORA_DonShop для {player.name}: {exc}")

    @event_handler
    def on_player_interact(self, event: PlayerInteractEvent) -> None:
        action = str(event.action).lower()
        if "right_click" not in action:
            return
        player = event.player
        item = player.inventory.item_in_main_hand
        if item is None:
            return
        lore = item.item_meta.lore or []
        good_id = next((gid for gid in self.GOODS
                        if any(("NEXORA_DON:" + gid) in line for line in lore)), None)
        if good_id is None or self.GOODS[good_id]["cat"] != "potion":
            return
        now = time.monotonic()
        key = self._uuid(player)
        if now - self.cooldowns.get(key, 0.0) < 0.5:
            return
        self.cooldowns[key] = now
        event.is_cancelled = True
        if item.amount <= 1:
            player.inventory.set_item(player.inventory.held_item_slot, None)
        else:
            item.amount -= 1
            player.inventory.set_item(player.inventory.held_item_slot, item)
        for effect, amplifier, seconds in self.GOODS[good_id]["effects"]:
            player.perform_command(f"effect @s {effect} {seconds} {amplifier} true")
        if good_id == "p_phoenix":
            player.health = player.max_health
        player.send_message(self.PREFIX + f"§dВыпито: §f{self.GOODS[good_id]['name']}")

    @event_handler
    def on_actor_damage(self, event: ActorDamageEvent) -> None:
        victim = event.actor
        source = event.damage_source
        source_type = str(source.type).lower()
        attacker = source.damaging_actor

        if isinstance(victim, Player):
            if source_type.endswith("fall") and self._has_item(victim, "t_wind"):
                event.is_cancelled = True
                return

            armor = [victim.inventory.helmet, victim.inventory.chestplate,
                     victim.inventory.leggings, victim.inventory.boots]
            for good_id, reduction in (("a_dragon", 0.12), ("a_shadow", 0.08), ("a_titan", 0.10)):
                marker = "NEXORA_DON:" + good_id
                if all(piece is not None and any(marker in line for line in (piece.item_meta.lore or [])) for piece in armor):
                    event.damage = max(0.0, event.damage * (1.0 - reduction))
                    break

            if (not source_type.endswith(("void", "suicide", "out_of_world")) and self._has_item(victim, "t_immortal")
                    and event.damage >= victim.health):
                key = self._uuid(victim)
                now = time.monotonic()
                if now >= self.seal_cooldowns.get(key, 0.0):
                    self.seal_cooldowns[key] = now + 600.0
                    event.is_cancelled = True
                    victim.health = max(1.0, victim.max_health * 0.5)
                    victim.perform_command("effect @s regeneration 5 1 true")
                    victim.perform_command("effect @s resistance 3 2 true")
                    victim.send_message(self.PREFIX + "§dПечать Бессмертия спасла тебя! §7Перезарядка: 10 минут.")
                    return

        if not isinstance(attacker, Player) or not source_type.endswith(("entity_attack", "entityattack")):
            return
        held = attacker.inventory.item_in_main_hand
        if held is None:
            return
        lore = held.item_meta.lore or []
        sword_id = next((gid for gid in ("s_abyss", "s_storm", "s_frost", "s_dawn")
                         if any(("NEXORA_DON:" + gid) in line for line in lore)), None)
        if sword_id is None:
            return
        if sword_id == "s_abyss":
            if random.random() < 0.30:
                victim.perform_command("effect @s wither 3 0 true")
            attacker.health = min(attacker.max_health, attacker.health + event.damage * 0.15)
        elif sword_id == "s_storm" and random.random() < 0.20:
            event.damage += 4.0
            victim.perform_command("effect @s slowness 2 1 true")
            attacker.send_popup("§e⚡ Раскат!")
        elif sword_id == "s_frost":
            victim.perform_command("effect @s slowness 3 0 true")
            if random.random() < 0.25:
                victim.perform_command("effect @s slowness 2 3 true")
                attacker.send_popup("§b❄ Ледяной плен!")
        elif sword_id == "s_dawn":
            attacker.health = min(attacker.max_health, attacker.health + 1.0)
            if random.random() < 0.15:
                attacker.perform_command("effect @s regeneration 4 1 true")
                attacker.perform_command("effect @s speed 4 0 true")
                attacker.send_popup("§6☀ Рассвет!")

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        self.wallet.setdefault(self._uuid(event.player), 0)
        self._save_wallet()

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        key = self._uuid(event.player)
        self.cooldowns.pop(key, None)
        self.seal_cooldowns.pop(key, None)
        self.open_menus.pop(key, None)
