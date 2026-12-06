import json
import time
from pathlib import Path
from typing import Any

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import PlayerInteractEvent, PlayerJoinEvent, PlayerQuitEvent, event_handler
from endstone.form import ActionForm
from endstone.inventory import ItemStack
from endstone.plugin import Plugin


class NEXORADonShop(Plugin):
    """Endstone port of the newer 22-item NEXORA donor shop."""

    api_version = "0.11"
    commands = {
        "donshop": {
            "description": "Открыть новый магазин особых предметов NEXORA.",
            "usages": ["/donshop", "/donshop list", "/donshop give <player: str> <id: str>"],
            "permissions": ["nexora.donshop.use"],
        },
        "nexcoins": {
            "description": "Баланс валюты NEXCoins.",
            "usages": ["/nexcoins", "/nexcoins give <player: str> <amount: int>", "/nexcoins take <player: str> <amount: int>", "/nexcoins set <player: str> <amount: int>"],
            "permissions": ["nexora.donshop.coins"],
        },
    }
    permissions = {
        "nexora.donshop.use": {"description": "Открывать магазин особых предметов.", "default": True},
        "nexora.donshop.coins": {"description": "Управлять NEXCoins.", "default": "op"},
        "nexora.donshop.admin": {"description": "Бесплатно выдавать предметы магазина.", "default": "op"},
    }

    PREFIX = "§8[§b✦ §lNEXORA§8] §r"
    CATEGORIES = {
        "talisman": ("§l§dТАЛИСМАНЫ", "Пассивные бонусы, пока предмет находится в инвентаре", "minecraft:totem"),
        "sword": ("§l§cМЕЧИ", "Зачарованные клинки с особыми ударами", "minecraft:netherite_sword"),
        "armor": ("§l§bНАБОРЫ БРОНИ", "Полные комплекты с бонусом за четыре части", "minecraft:netherite_chestplate"),
        "orb": ("§l§aСФЕРЫ", "Положи сферу в левую руку, чтобы получить усиления", "minecraft:heart_of_the_sea"),
        "potion": ("§l§5ЗЕЛЬЯ", "Одноразовые эликсиры с мощными эффектами", "minecraft:experience_bottle"),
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
        self.cooldowns: dict[str, float] = {}
        self.seal_cooldowns: dict[str, float] = {}
        self.register_events(self)
        self.server.scheduler.run_task(self, self._tick_buffs, delay=20, period=20)
        self.logger.info(f"NEXORA_DonShop 0.1.0 включён: /donshop, {len(self.GOODS)} товаров, валюта NEXCoins.")

    def on_disable(self) -> None:
        self._save_wallet()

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

    def _make_item(self, good_id: str, base_type: str | None = None) -> ItemStack:
        good = self.GOODS[good_id]
        item = ItemStack(base_type or good["item"], 1)
        meta = item.item_meta
        meta.display_name = good["name"]
        meta.lore = ["§7" + good["desc"], ""] + ["§e▸ " + line for line in good["lore"]] + ["", "§8NEXORA_DON:" + good_id]
        item.item_meta = meta
        return item

    def _open_root(self, player: Player) -> None:
        content = (
            "§8━━━━━━━━━━━━━━━━━━━━\n§7Особые предметы и экипировка NEXORA.\n"
            f"§7Твой баланс: §b{self._balance(player)} NEXCoins\n"
            "§8Талисманы работают из инвентаря, сферы — из левой руки."
        )
        form = ActionForm(title="§l§0✦ NEXORA · ДОНАТ-МАГАЗИН", content=content)
        for cat_id, (title, hint, icon) in self.CATEGORIES.items():
            count = sum(1 for g in self.GOODS.values() if g["cat"] == cat_id)
            form.add_button(f"{title}\n§8{hint}\n§7Товаров: §f{count}", icon=icon,
                            on_click=lambda selected, category=cat_id: self._open_category(selected, category))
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
                icon=good["item"],
                on_click=lambda selected, item_id=good_id: self._open_good(selected, item_id),
            )
        form.add_button("§e← Назад к категориям", on_click=self._open_root)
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
        details = "\n".join("§e▸ " + line for line in good["lore"])
        form = ActionForm(
            title=f"§l§0{good['name']}",
            content=(
                f"§7{good['desc']}\n\n{details}\n\n"
                f"§7Цена: §b{price} NEXCoins\n§7Баланс: §f{self._balance(player)} NEXCoins\n"
                f"§7Получишь предметов: §f{len(pieces)}"
            ),
        )
        form.add_button("§a✦ КУПИТЬ", icon="textures/items/emerald",
                        on_click=lambda selected: self._buy(selected, good_id))
        form.add_button("§e← НАЗАД", on_click=lambda selected: self._open_category(selected, good["cat"]))
        player.send_form(form)

    def _buy(self, player: Player, good_id: str) -> None:
        good = self.GOODS[good_id]
        types = good.get("set", [good["item"]])
        free = sum(1 for item in player.inventory.contents if item is None)
        if free < len(types):
            player.send_message(self.PREFIX + "§cОсвободи место в инвентаре: нужно слотов — " + str(len(types)) + ".")
            self._open_good(player, good_id)
            return
        price = self._price(good_id)
        if self._balance(player) < price:
            player.send_message(self.PREFIX + f"§cНе хватает NEXCoins: нужно {price}, у тебя {self._balance(player)}.")
            self._open_good(player, good_id)
            return
        # Check again immediately before charging; no item is delivered if the charge fails.
        if not self._take_coins(player, price):
            player.send_message(self.PREFIX + "§cНе удалось списать NEXCoins. Покупка отменена.")
            return
        for item_type in types:
            item = self._make_item(good_id, item_type)
            leftovers = player.inventory.add_item(item)
            if leftovers:
                # The free-slot check is conservative; if the API still rejects delivery, refund the full price.
                self._give_coins(player, price)
                player.send_message(self.PREFIX + "§cНе удалось выдать предметы. Монеты возвращены.")
                return
        player.send_message(self.PREFIX + f"§aПокупка успешна: §f{good['name']} §7за §b{price} NEXCoins.")
        self._open_category(player, good["cat"])

    def _list(self, sender: CommandSender) -> None:
        for good_id, good in self.GOODS.items():
            sender.send_message(f"§7{good_id} §8— §f{good['name']} §8(§b{self._price(good_id)} NEXCoins§8)")

    def _handle_coins(self, sender: CommandSender, args: list[str]) -> bool:
        if not args:
            if isinstance(sender, Player):
                sender.send_message(self.PREFIX + f"§7Баланс: §b{self._balance(sender)} NEXCoins")
            else:
                sender.send_message("Использование: /nexcoins <give|take|set> <игрок> <количество>")
            return True
        if len(args) != 3 or args[0].lower() not in {"give", "take", "set"}:
            sender.send_message("§e/nexcoins give <игрок> <количество> §7| §e/nexcoins take <игрок> <количество> §7| §e/nexcoins set <игрок> <количество>")
            return True
        if not (sender.is_op or sender.has_permission("nexora.donshop.coins")):
            sender.send_message("§cНедостаточно прав.")
            return True
        target = self.server.get_player(args[1])
        try:
            amount = int(args[2])
        except ValueError:
            amount = -1
        if target is None or amount < 0:
            sender.send_message("§cИгрок должен быть онлайн, количество — неотрицательное число.")
            return True
        if args[0].lower() == "give":
            self._give_coins(target, amount)
        elif args[0].lower() == "take":
            if not self._take_coins(target, amount):
                sender.send_message("§cНедостаточно средств или неверная сумма.")
                return True
        else:
            self.wallet[self._uuid(target)] = amount
            self._save_wallet()
        sender.send_message(self.PREFIX + f"§aБаланс {target.name}: §b{self._balance(target)} NEXCoins.")
        target.send_message(self.PREFIX + f"§7Твой баланс: §b{self._balance(target)} NEXCoins.")
        return True

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if command.name.lower() == "nexcoins":
            return self._handle_coins(sender, args)
        if command.name.lower() != "donshop":
            return False
        if not args:
            if not isinstance(sender, Player):
                sender.send_message("Команда доступна только игроку.")
                return True
            self._open_root(sender)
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
            for item_type in self.GOODS[good_id].get("set", [self.GOODS[good_id]["item"]]):
                target.inventory.add_item(self._make_item(good_id, item_type))
            sender.send_message(self.PREFIX + f"§aВыдано: {self.GOODS[good_id]['name']} §7→ {target.name}")
            return True
        sender.send_message(self.PREFIX + "§e/donshop §7| §e/donshop list §7| §e/donshop give <игрок> <id>")
        return True

    def _has_item(self, player: Player, good_id: str) -> bool:
        marker = "NEXORA_DON:" + good_id
        for item in player.inventory.contents:
            if item is not None and marker in (item.item_meta.lore or []):
                return True
        return False

    def _tick_buffs(self) -> None:
        for player in self.server.online_players:
            try:
                effects: dict[str, int] = {}
                for good_id, good in self.GOODS.items():
                    if good["cat"] == "talisman" and good_id != "t_immortal" and self._has_item(player, good_id):
                        for effect, amplifier in good["effects"]:
                            effects[effect] = max(effects.get(effect, -1), amplifier)
                offhand = player.inventory.item_in_off_hand
                if offhand is not None:
                    lore = offhand.item_meta.lore or []
                    for good_id, good in self.GOODS.items():
                        if good["cat"] == "orb" and "NEXORA_DON:" + good_id in lore:
                            for effect, amplifier in good["effects"]:
                                effects[effect] = max(effects.get(effect, -1), amplifier)
                armor = [player.inventory.helmet, player.inventory.chestplate, player.inventory.leggings, player.inventory.boots]
                for good_id, good in self.GOODS.items():
                    if good["cat"] == "armor" and good.get("set"):
                        markers = ["NEXORA_DON:" + good_id]
                        if all(piece is not None and markers[0] in (piece.item_meta.lore or []) for piece in armor):
                            for effect, amplifier in good["effects"]:
                                effects[effect] = max(effects.get(effect, -1), amplifier)
                for effect, amplifier in effects.items():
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
        good_id = next((gid for gid in self.GOODS if "NEXORA_DON:" + gid in lore), None)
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
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        self.wallet.setdefault(self._uuid(event.player), 0)
        self._save_wallet()

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        key = self._uuid(event.player)
        self.cooldowns.pop(key, None)
        self.seal_cooldowns.pop(key, None)
