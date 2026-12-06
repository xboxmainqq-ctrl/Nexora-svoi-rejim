import json
import re
import shutil
import time
from pathlib import Path
from typing import Any
from uuid import UUID

import yaml

from endstone import Player
from endstone.level import Location
from endstone.command import Command, CommandSender
from endstone.event import ActorDamageEvent, PlayerChatEvent, PlayerJoinEvent, PlayerQuitEvent, event_handler
from endstone.form import ActionForm
from endstone.inventory import ItemStack
from endstone.plugin import Plugin


class JsonStore:
    """Small atomic JSON store; malformed files are never silently replaced."""

    def __init__(self, path: Path) -> None:
        self.path = path
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self.data: dict[str, Any] = {}
        if path.exists():
            loaded = json.loads(path.read_text(encoding="utf-8"))
            if not isinstance(loaded, dict):
                raise ValueError(f"{path.name} must contain a JSON object")
            self.data = loaded

    def save(self) -> None:
        temporary = self.path.with_suffix(self.path.suffix + ".tmp")
        temporary.write_text(
            json.dumps(self.data, ensure_ascii=False, indent=2, sort_keys=True),
            encoding="utf-8",
        )
        temporary.replace(self.path)


class NEXORASurvival(Plugin):
    """Endstone-native port of the NEXORA survival gameplay systems."""

    api_version = "0.11"
    soft_depend = ["nexora_core"]

    commands = {
        "balance": {"description": "Показать баланс.", "usages": ["/balance [player: target]"], "aliases": ["bal", "money"], "permissions": ["nexora.survival.use"]},
        "pay": {"description": "Перевести монеты игроку.", "usages": ["/pay <player: target> <amount: int>"], "permissions": ["nexora.survival.use"]},
        "baltop": {"description": "Топ богатых игроков.", "usages": ["/baltop"], "permissions": ["nexora.survival.use"]},
        "eco": {"description": "Управление балансом.", "usages": ["/eco <give|take|set> <player: target> <amount: int>"], "permissions": ["nexora.survival.admin"]},
        "sethome": {"description": "Сохранить дом.", "usages": ["/sethome [name: string]"], "permissions": ["nexora.survival.use"]},
        "home": {"description": "Телепортироваться домой.", "usages": ["/home [name: string]"], "permissions": ["nexora.survival.use"]},
        "homes": {"description": "Список домов.", "usages": ["/homes"], "permissions": ["nexora.survival.use"]},
        "delhome": {"description": "Удалить дом.", "usages": ["/delhome <name: string>"], "permissions": ["nexora.survival.use"]},
        "spawn": {"description": "Телепортироваться на спавн.", "usages": ["/spawn"], "permissions": ["nexora.survival.use"]},
        "setspawn": {"description": "Установить спавн.", "usages": ["/setspawn"], "permissions": ["nexora.survival.admin"]},
        "warp": {"description": "Открыть список варпов или перейти к варпу.", "usages": ["/warp [name: string]"], "permissions": ["nexora.survival.use"]},
        "setwarp": {"description": "Создать варп.", "usages": ["/setwarp <name: string>"], "permissions": ["nexora.survival.admin"]},
        "delwarp": {"description": "Удалить варп.", "usages": ["/delwarp <name: string>"], "permissions": ["nexora.survival.admin"]},
        "tpa": {"description": "Запросить телепортацию к игроку.", "usages": ["/tpa <player: target>"], "permissions": ["nexora.survival.use"]},
        "tpaccept": {"description": "Принять запрос телепортации.", "usages": ["/tpaccept"], "permissions": ["nexora.survival.use"]},
        "tpdeny": {"description": "Отклонить запрос телепортации.", "usages": ["/tpdeny"], "permissions": ["nexora.survival.use"]},
        "kit": {"description": "Открыть список наборов.", "usages": ["/kit [name: string]"], "permissions": ["nexora.survival.use"]},
        "report": {"description": "Отправить жалобу.", "usages": ["/report <player: string> <reason: message>"], "permissions": ["nexora.survival.use"]},
        "reports": {"description": "Просмотр жалоб.", "usages": ["/reports"], "permissions": ["nexora.survival.staff"]},
        "nexorakick": {"description": "Исключить игрока средствами NEXORA.", "usages": ["/nexorakick <player: string> [reason: message]"], "aliases": ["nkick"], "permissions": ["nexora.survival.staff"]},
        "nexoraban": {"description": "Заблокировать игрока средствами NEXORA.", "usages": ["/nexoraban <player: string> [duration: string] <reason: message>"], "aliases": ["nban"], "permissions": ["nexora.survival.staff"]},
        "mute": {"description": "Выдать мут.", "usages": ["/mute <player: string> [duration: string] <reason: message>"], "permissions": ["nexora.survival.staff"]},
        "nexoraunban": {"description": "Снять бан NEXORA.", "usages": ["/nexoraunban <player: string>"], "aliases": ["nunban"], "permissions": ["nexora.survival.staff"]},
        "unmute": {"description": "Снять мут.", "usages": ["/unmute <player: string>"], "permissions": ["nexora.survival.staff"]},
        "shop": {"description": "Открыть магазин NEXORA.", "usages": ["/shop"], "permissions": ["nexora.survival.use"]},
        "clan": {"description": "Управление кланом.", "usages": ["/clan <action: string> [arguments: message]"], "permissions": ["nexora.survival.use"]},
        "cc": {"description": "Чат клана.", "usages": ["/cc <message: message>"], "permissions": ["nexora.survival.use"]},
        "gear": {"description": "Выдать особую экипировку.", "usages": ["/gear give <player: target> <id: string>"], "permissions": ["nexora.survival.admin"]},
    }
    permissions = {
        "nexora.survival.use": {"description": "Базовые команды выживания.", "default": True},
        "nexora.survival.admin": {"description": "Полное управление NEXORA Survival.", "default": True},
        "nexora.survival.staff": {"description": "Модерация и просмотр жалоб.", "default": True},
    }

    PREFIX = "§6✦ NEXORA §8» "
    CLAN_SOLID_COLORS = [
        ("Красный", "FF3B30"), ("Коралловый", "FF6B6B"), ("Оранжевый", "FF8C42"),
        ("Золотой", "FFC247"), ("Жёлтый", "FFE45E"), ("Лаймовый", "B7E34B"),
        ("Зелёный", "35C46A"), ("Изумрудный", "00A878"), ("Бирюзовый", "00C9B7"),
        ("Голубой", "38C9FF"), ("Синий", "2878FF"), ("Королевский синий", "536DFE"),
        ("Фиолетовый", "8B5CF6"), ("Лиловый", "B56BFF"), ("Розовый", "FF63B8"),
        ("Белый", "F4F7FF"),
    ]
    CLAN_GRADIENTS = {
        "sunset": ("Закат", ((255, 50, 120), (255, 120, 60), (255, 205, 70))),
        "ocean": ("Океан", ((40, 235, 255), (50, 150, 255), (90, 90, 255))),
        "neon": ("Неон", ((255, 50, 230), (170, 70, 255), (70, 120, 255))),
        "royal": ("Королевский", ((130, 80, 255), (220, 110, 255), (255, 200, 100))),
    }
    MAX_AMOUNT = 1_000_000_000
    HOME_LIMITS = {
        "aurvex": 4, "zyreth": 5, "veloria": 6, "kryon": 7,
        "nymeris": 8, "solvex": 10, "eclyra": 12, "nexorion": 16,
    }
    LEGACY_ITEMS = {
        1: "minecraft:stone", 4: "minecraft:cobblestone", 5: "minecraft:oak_planks",
        12: "minecraft:sand", 13: "minecraft:gravel", 17: "minecraft:oak_log",
        20: "minecraft:glass", 42: "minecraft:iron_block", 45: "minecraft:bricks",
        49: "minecraft:obsidian", 50: "minecraft:torch", 82: "minecraft:clay",
        86: "minecraft:pumpkin", 87: "minecraft:netherrack", 103: "minecraft:melon_block",
        121: "minecraft:end_stone", 257: "minecraft:iron_pickaxe",
        258: "minecraft:iron_axe", 261: "minecraft:bow", 262: "minecraft:arrow",
        263: "minecraft:coal", 264: "minecraft:diamond", 265: "minecraft:iron_ingot",
        266: "minecraft:gold_ingot", 267: "minecraft:iron_sword", 268: "minecraft:wooden_sword",
        272: "minecraft:stone_sword",
        273: "minecraft:stone_shovel", 274: "minecraft:stone_pickaxe",
        275: "minecraft:stone_axe", 287: "minecraft:string", 288: "minecraft:feather",
        289: "minecraft:gunpowder", 295: "minecraft:wheat_seeds", 296: "minecraft:wheat",
        297: "minecraft:bread", 298: "minecraft:leather_helmet",
        299: "minecraft:leather_chestplate", 300: "minecraft:leather_leggings",
        301: "minecraft:leather_boots", 320: "minecraft:cooked_porkchop",
        310: "minecraft:diamond_helmet", 311: "minecraft:diamond_chestplate",
        312: "minecraft:diamond_leggings", 313: "minecraft:diamond_boots",
        322: "minecraft:golden_apple", 325: "minecraft:water_bucket", 331: "minecraft:redstone",
        334: "minecraft:leather", 338: "minecraft:sugar_cane", 341: "minecraft:slime_ball",
        346: "minecraft:fishing_rod", 349: "minecraft:cod", 350: "minecraft:cooked_cod",
        369: "minecraft:blaze_rod",
        351: "minecraft:bone_meal", 352: "minecraft:bone", 359: "minecraft:shears",
        360: "minecraft:melon_slice", 361: "minecraft:pumpkin_seeds",
        362: "minecraft:melon_seeds", 363: "minecraft:beef", 364: "minecraft:cooked_beef",
        367: "minecraft:rotten_flesh", 375: "minecraft:spider_eye",
        388: "minecraft:emerald", 391: "minecraft:carrot", 392: "minecraft:potato",
        393: "minecraft:baked_potato", 400: "minecraft:pumpkin_pie",
        3: "minecraft:dirt", 24: "minecraft:sandstone", 48: "minecraft:mossy_cobblestone",
        98: "minecraft:stone_bricks", 35: "minecraft:white_wool", 168: "minecraft:prismarine",
        155: "minecraft:quartz_block", 89: "minecraft:glowstone", 41: "minecraft:gold_block",
        57: "minecraft:diamond_block", 81: "minecraft:cactus", 133: "minecraft:emerald_block", 260: "minecraft:apple",
        357: "minecraft:cookie", 348: "minecraft:glowstone_dust", 372: "minecraft:nether_wart", 366: "minecraft:cooked_chicken", 424: "minecraft:cooked_mutton",
        412: "minecraft:cooked_rabbit", 396: "minecraft:golden_carrot", 458: "minecraft:beetroot_seeds",
        406: "minecraft:quartz", 368: "minecraft:ender_pearl", 420: "minecraft:lead",
        421: "minecraft:name_tag", 329: "minecraft:saddle", 145: "minecraft:anvil",
        130: "minecraft:ender_chest", 116: "minecraft:enchanting_table", 384: "minecraft:experience_bottle",
        355: "minecraft:bed", 324: "minecraft:oak_door", 65: "minecraft:ladder", 66: "minecraft:rail",
        328: "minecraft:minecart", 333: "minecraft:oak_boat", 47: "minecraft:bookshelf",
        58: "minecraft:crafting_table", 61: "minecraft:furnace", 54: "minecraft:chest",
        279: "minecraft:diamond_axe", 277: "minecraft:diamond_shovel", 256: "minecraft:iron_shovel",
        292: "minecraft:iron_hoe", 293: "minecraft:diamond_hoe", 259: "minecraft:flint_and_steel",
        283: "minecraft:golden_sword", 276: "minecraft:diamond_sword",
    }

    LEGACY_ITEM_VARIANTS = {
        (5, 0): "minecraft:oak_planks", (5, 1): "minecraft:spruce_planks",
        (5, 2): "minecraft:birch_planks", (5, 3): "minecraft:jungle_planks",
        (5, 4): "minecraft:acacia_planks", (5, 5): "minecraft:dark_oak_planks",
        (17, 0): "minecraft:oak_log", (17, 1): "minecraft:spruce_log",
        (17, 2): "minecraft:birch_log", (17, 3): "minecraft:jungle_log",
        (162, 0): "minecraft:acacia_log", (162, 1): "minecraft:dark_oak_log",
        (35, 0): "minecraft:white_wool", (351, 1): "minecraft:charcoal",
        (263, 1): "minecraft:charcoal", (351, 3): "minecraft:cocoa_beans",
        (351, 4): "minecraft:lapis_lazuli", (351, 15): "minecraft:bone_meal",
        (6, 0): "minecraft:oak_sapling", (6, 1): "minecraft:spruce_sapling",
        (6, 2): "minecraft:birch_sapling", (6, 3): "minecraft:jungle_sapling",
        (325, 0): "minecraft:bucket", (325, 8): "minecraft:water_bucket",
        (325, 10): "minecraft:lava_bucket", (350, 0): "minecraft:cooked_cod",
        (350, 1): "minecraft:cooked_salmon",
    }

    def on_enable(self) -> None:
        self.save_default_config()
        self.stores = {
            "economy": JsonStore(self.data_folder / "economy.json"),
            "homes": JsonStore(self.data_folder / "homes.json"),
            "warps": JsonStore(self.data_folder / "warps.json"),
            "kits": JsonStore(self.data_folder / "kits.json"),
            "moderation": JsonStore(self.data_folder / "moderation.json"),
            "reports": JsonStore(self.data_folder / "reports.json"),
            "clans": JsonStore(self.data_folder / "clans.json"),
        }
        self.tpa_requests: dict[str, tuple[str, float]] = {}
        self.last_teleport: dict[str, float] = {}
        self.report_cooldowns: dict[str, float] = {}
        self._load_shop_catalog()
        self._import_legacy_data()
        self.register_events(self)
        self.logger.info("NEXORA_Survival 0.1.0 включён: экономика, телепорты, наборы и модерация.")

    def on_disable(self) -> None:
        for store in getattr(self, "stores", {}).values():
            store.save()

    def _save(self, name: str) -> None:
        self.stores[name].save()

    @staticmethod
    def _uuid(player: Player) -> str:
        return str(player.unique_id)

    @staticmethod
    def _clean(value: str) -> str:
        return re.sub(r"[\x00-\x1f§]", "", value).strip()

    def _core_staff_rank(self, sender: CommandSender) -> str:
        if not isinstance(sender, Player):
            return ""
        try:
            core = self._core_plugin()
            return str(core._staff_rank(sender)) if core else ""
        except Exception:
            return ""

    def _core_plugin(self):
        for plugin_name in ("nexora_core", "nexora-core", "endstone-nexora-core"):
            try:
                core = self.server.plugin_manager.get_plugin(plugin_name)
                if core is not None:
                    return core
            except Exception:
                continue
        return None

    def _is_admin(self, sender: CommandSender) -> bool:
        return sender.is_op or self._core_staff_rank(sender) in {"admin", "staff"}

    def _is_staff(self, sender: CommandSender) -> bool:
        return sender.is_op or self._core_staff_rank(sender) in {
            "junior_helper", "helper", "senior_helper", "junior_moder",
            "moder", "senior_moder", "admin", "staff",
        }

    def _online(self, name: str) -> Player | None:
        wanted = name.casefold()
        return next((p for p in self.server.online_players if p.name.casefold() == wanted), None)

    def _money(self, amount: int) -> str:
        return f"§e{amount:,} §6{self.config.get('economy', {}).get('currency', 'монет')}".replace(",", " ")

    def _balance(self, player_id: str) -> int:
        return int(self.stores["economy"].data.get(player_id, self.config.get("economy", {}).get("start_balance", 100)))

    def get_balance(self, player_id: Any) -> int:
        """Public economy bridge used by NEXORA_Seller."""
        return self._balance(str(player_id))

    def deposit(self, player_id: Any, amount: int) -> None:
        """Public economy bridge used by NEXORA_Seller."""
        value = int(amount)
        if value > 0:
            self._set_balance(str(player_id), self._balance(str(player_id)) + value)

    def withdraw(self, player_id: Any, amount: int) -> bool:
        """Public economy bridge used by NEXORA_Regions."""
        value = int(amount)
        if value < 0:
            return False
        key = str(player_id)
        current = self._balance(key)
        if current < value:
            return False
        self._set_balance(key, current - value)
        return True

    def _set_balance(self, player_id: str, amount: int) -> None:
        self.stores["economy"].data[player_id] = max(0, min(self.MAX_AMOUNT, amount))
        self._save("economy")

    def _player_data(self, player: Player) -> dict[str, Any]:
        return self.stores["homes"].data.setdefault(self._uuid(player), {})

    def _donate_rank(self, player: Player) -> str:
        try:
            core = self._core_plugin()
            data = getattr(core, "players", {}).get(self._uuid(player), {}) if core else {}
            return str(data.get("donate_rank", ""))
        except Exception:
            return ""

    def _homes_limit(self, player: Player) -> int:
        core = self._core_plugin()
        getter = getattr(core, "get_homes_limit", None) if core else None
        if callable(getter):
            try:
                return max(1, int(getter(player)))
            except (TypeError, ValueError, RuntimeError):
                self.logger.warning("Не удалось получить лимит домов из NEXORA_Core; использую резервный лимит.")
        return self.HOME_LIMITS.get(self._donate_rank(player), 1)

    def _has_rank_kit(self, player: Player, kit: str) -> bool:
        core = self._core_plugin()
        checker = getattr(core, "has_kit", None) if core else None
        if callable(checker):
            try:
                return bool(checker(player, kit))
            except (TypeError, RuntimeError):
                self.logger.warning("Не удалось проверить набор через NEXORA_Core; использую резервные права.")
        return kit in {"start", "daily"} or (kit == "vip" and bool(self._donate_rank(player)))

    @staticmethod
    def _location_data(location: Location) -> dict[str, Any]:
        dimension = getattr(location.dimension, "type", None)
        dimension_name = getattr(dimension, "name", "OVERWORLD").lower()
        return {
            "world": location.dimension.level.name,
            "dimension": dimension_name,
            "x": location.x, "y": location.y, "z": location.z,
            "pitch": location.pitch, "yaw": location.yaw,
        }

    def _location_from_data(self, data: dict[str, Any]) -> Location | None:
        level = self.server.level
        if level is None or level.name != str(data.get("world", "")):
            return None
        try:
            dimension = level.get_dimension(str(data.get("dimension", "overworld")))
            return Location(dimension, float(data["x"]), float(data["y"]), float(data["z"]),
                            float(data.get("pitch", 0)), float(data.get("yaw", 0)))
        except (KeyError, TypeError, ValueError, RuntimeError):
            return None

    def _teleport(self, player: Player, destination: Location, label: str) -> None:
        key = self._uuid(player)
        cooldown = int(self.config.get("teleport", {}).get("cooldown_seconds", 10))
        remaining = self.last_teleport.get(key, 0) + cooldown - time.monotonic()
        if not self._is_admin(player) and remaining > 0:
            player.send_message(f"{self.PREFIX}§cПодожди {int(remaining) + 1} сек. перед следующим телепортом.")
            return
        warmup = 0 if self._is_admin(player) else int(self.config.get("teleport", {}).get("warmup_seconds", 3))
        if warmup <= 0:
            player.teleport(destination)
            self.last_teleport[key] = time.monotonic()
            player.send_message(f"{self.PREFIX}§aТелепортация: §f{label}")
            return
        player.send_message(f"{self.PREFIX}§eНе двигайся. Телепортация через {warmup} сек.")
        start = player.location
        def finish() -> None:
            if self._online(player.name) is None:
                return
            current = player.location
            if (current.x, current.y, current.z) != (start.x, start.y, start.z):
                player.send_message(f"{self.PREFIX}§cТелепортация отменена: ты двигался.")
                return
            player.teleport(destination)
            self.last_teleport[key] = time.monotonic()
            player.send_message(f"{self.PREFIX}§aТелепортация: §f{label}")
        self.server.scheduler.run_task(self, finish, delay=warmup * 20)

    def _give_items(self, player: Player, specs: list[str]) -> bool:
        stacks = []
        for spec in specs:
            try:
                legacy_id, meta, amount = (int(part) for part in spec.split(":"))
                item_name = self.LEGACY_ITEMS.get(legacy_id)
                if not item_name or amount < 1:
                    raise ValueError(spec)
                stacks.append(ItemStack(item_name, amount, meta))
            except (ValueError, TypeError):
                self.logger.warning(f"Пропущен неизвестный предмет набора: {spec}")
        if not stacks:
            return False
        leftovers = player.inventory.add_item(*stacks)
        if leftovers:
            player.send_message(f"{self.PREFIX}§eЧасть предметов не поместилась в инвентарь.")
        return True

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        name = command.name.lower()
        if name in {"balance", "pay", "baltop", "eco"}:
            return self._economy_command(sender, name, args)
        if name in {"sethome", "home", "homes", "delhome", "spawn", "setspawn", "warp", "setwarp", "delwarp", "tpa", "tpaccept", "tpdeny"}:
            return self._teleport_command(sender, name, args)
        if name == "kit":
            return self._kit_command(sender, args)
        if name in {"report", "reports"}:
            return self._report_command(sender, name, args)
        if name in {"nexorakick", "nexoraban", "mute", "nexoraunban", "unmute"}:
            return self._moderation_command(sender, name, args)
        if name == "shop":
            return self._shop_command(sender)
        if name == "clan":
            return self._clan_command(sender, args)
        if name == "cc":
            return self._clan_chat(sender, args)
        if name == "gear":
            return self._gear_command(sender, args)
        return False

    def _economy_command(self, sender: CommandSender, name: str, args: list[str]) -> bool:
        if name == "balance":
            target = self._online(args[0]) if args else (sender if isinstance(sender, Player) else None)
            if target is None:
                sender.send_message(f"{self.PREFIX}§cУкажи онлайн-игрока: /balance <игрок>.")
            else:
                sender.send_message(f"{self.PREFIX}§7Баланс §f{target.name}§7: {self._money(self._balance(self._uuid(target)))}")
            return True
        if name == "pay":
            if not isinstance(sender, Player) or len(args) < 2:
                sender.send_message(f"{self.PREFIX}§e/pay <игрок> <сумма>")
                return True
            target = self._online(args[0])
            amount = self._amount(args[1], allow_zero=False)
            if target is None or target.unique_id == sender.unique_id or amount is None:
                sender.send_message(f"{self.PREFIX}§cПроверь игрока и сумму.")
                return True
            source_id, target_id = self._uuid(sender), self._uuid(target)
            if self._balance(source_id) < amount:
                sender.send_message(f"{self.PREFIX}§cНедостаточно монет.")
                return True
            self.stores["economy"].data[source_id] = self._balance(source_id) - amount
            self.stores["economy"].data[target_id] = self._balance(target_id) + amount
            self._save("economy")
            sender.send_message(f"{self.PREFIX}§aТы отправил {target.name}: {self._money(amount)}")
            target.send_message(f"{self.PREFIX}§f{sender.name} §aотправил тебе {self._money(amount)}")
            return True
        if name == "baltop":
            rows = sorted(
                ((key, value) for key, value in self.stores["economy"].data.items() if key != "_names" and isinstance(value, (int, float))),
                key=lambda row: int(row[1]), reverse=True
            )[:10]
            sender.send_message(f"{self.PREFIX}§6Самые богатые игроки:")
            for place, (player_id, balance) in enumerate(rows, 1):
                sender.send_message(f"§8{place}. §f{self.stores['economy'].data.get('_names', {}).get(player_id, player_id[:8]) if isinstance(self.stores['economy'].data.get('_names'), dict) else player_id[:8]} §8— {self._money(int(balance))}")
            return True
        if name == "eco":
            if not self._is_admin(sender) or len(args) < 3:
                sender.send_message(f"{self.PREFIX}§c/eco <give|take|set> <игрок> <сумма> (только администрация)")
                return True
            target = self._online(args[1])
            amount = self._amount(args[2], allow_zero=args[0].lower() == "set")
            if target is None or amount is None or args[0].lower() not in {"give", "take", "set"}:
                sender.send_message(f"{self.PREFIX}§cНеверная команда или игрок не в сети.")
                return True
            current = self._balance(self._uuid(target))
            value = {"give": current + amount, "take": current - amount, "set": amount}[args[0].lower()]
            self._set_balance(self._uuid(target), value)
            sender.send_message(f"{self.PREFIX}§aБаланс {target.name}: {self._money(self._balance(self._uuid(target)))}")
            return True
        return False

    @staticmethod
    def _amount(raw: str, allow_zero: bool = False) -> int | None:
        try:
            value = int(raw)
            if value < 0 or value > NEXORASurvival.MAX_AMOUNT or (value == 0 and not allow_zero):
                return None
            return value
        except (TypeError, ValueError):
            return None

    def _teleport_command(self, sender: CommandSender, name: str, args: list[str]) -> bool:
        if not isinstance(sender, Player) and name not in {"setspawn", "setwarp", "delwarp"}:
            sender.send_message(f"{self.PREFIX}§cКоманда доступна только игроку.")
            return True
        if name in {"setspawn", "setwarp", "delwarp"} and not self._is_admin(sender):
            sender.send_message(f"{self.PREFIX}§cНедостаточно прав.")
            return True
        if name in {"setspawn", "setwarp"} and not isinstance(sender, Player):
            sender.send_message(f"{self.PREFIX}§cЭту команду можно выполнить только в игре.")
            return True
        if name == "setspawn":
            self.stores["warps"].data["spawn"] = self._location_data(sender.location)
            self._save("warps")
            sender.send_message(f"{self.PREFIX}§aТочка спавна сохранена.")
            return True
        if name == "setwarp":
            if not args:
                sender.send_message(f"{self.PREFIX}§e/setwarp <название>")
                return True
            key = self._clean(args[0]).lower()
            self.stores["warps"].data.setdefault("warps", {})[key] = self._location_data(sender.location)
            self._save("warps")
            sender.send_message(f"{self.PREFIX}§aВарп §f{key} §aсоздан.")
            return True
        if name == "delwarp":
            key = self._clean(args[0]).lower() if args else ""
            if self.stores["warps"].data.setdefault("warps", {}).pop(key, None) is None:
                sender.send_message(f"{self.PREFIX}§cТакого варпа нет.")
            else:
                self._save("warps")
                sender.send_message(f"{self.PREFIX}§aВарп удалён.")
            return True
        player = sender
        player_id = self._uuid(player)
        if name == "sethome":
            key = self._clean(args[0]).lower() if args else "home"
            homes = self._player_data(player).setdefault("homes", {})
            if key not in homes and len(homes) >= self._homes_limit(player):
                player.send_message(f"{self.PREFIX}§cЛимит домов: {self._homes_limit(player)}. Удали лишний через /delhome.")
                return True
            homes[key] = self._location_data(player.location)
            self._save("homes")
            player.send_message(f"{self.PREFIX}§aДом §f{key} §aсохранён.")
            return True
        if name == "homes":
            homes = self._player_data(player).setdefault("homes", {})
            player.send_message(f"{self.PREFIX}§7Дома ({len(homes)}/{self._homes_limit(player)}): §f{', '.join(homes) if homes else 'нет'}")
            return True
        if name == "delhome":
            key = self._clean(args[0]).lower() if args else ""
            homes = self._player_data(player).setdefault("homes", {})
            if homes.pop(key, None) is None:
                player.send_message(f"{self.PREFIX}§cТакого дома нет.")
            else:
                self._save("homes")
                player.send_message(f"{self.PREFIX}§aДом удалён.")
            return True
        if name == "home":
            homes = self._player_data(player).setdefault("homes", {})
            if args:
                key = self._clean(args[0]).lower()
                destination = self._location_from_data(homes.get(key, {}))
                if destination is None:
                    player.send_message(f"{self.PREFIX}§cДом не найден. Используй /homes.")
                else:
                    self._teleport(player, destination, f"дом {key}")
            elif not homes:
                player.send_message(f"{self.PREFIX}§cУ тебя нет домов. Создай: /sethome")
            elif len(homes) == 1:
                key = next(iter(homes))
                destination = self._location_from_data(homes[key])
                if destination:
                    self._teleport(player, destination, f"дом {key}")
            else:
                names = list(homes)
                form = ActionForm(
                    title="§l§0МОИ ДОМА",
                    content="§7Выбери дом для телепортации.",
                    on_submit=lambda selected, index: self._teleport(
                        selected, self._location_from_data(homes[names[index]]), f"дом {names[index]}"
                    ) if 0 <= index < len(names) and self._location_from_data(homes[names[index]]) else None,
                )
                for key in names:
                    form.add_button(f"§f{key}")
                player.send_form(form)
            return True
        if name == "spawn":
            destination = self._location_from_data(self.stores["warps"].data.get("spawn", {}))
            if destination is None:
                player.send_message(f"{self.PREFIX}§cСпавн ещё не установлен.")
            else:
                self._teleport(player, destination, "спавн")
            return True
        if name == "warp":
            warps = self.stores["warps"].data.setdefault("warps", {})
            if args:
                key = self._clean(args[0]).lower()
                destination = self._location_from_data(warps.get(key, {}))
                if destination is None:
                    player.send_message(f"{self.PREFIX}§cВарп не найден.")
                else:
                    self._teleport(player, destination, f"варп {key}")
            elif not warps:
                player.send_message(f"{self.PREFIX}§7Варпов пока нет.")
            else:
                names = list(warps)
                form = ActionForm(
                    title="§l§0ВАРПЫ",
                    content="§7Выбери место для телепортации.",
                    on_submit=lambda selected, index: self._teleport(
                        selected, self._location_from_data(warps[names[index]]), f"варп {names[index]}"
                    ) if 0 <= index < len(names) and self._location_from_data(warps[names[index]]) else None,
                )
                for key in names:
                    form.add_button(f"§f{key}")
                player.send_form(form)
            return True
        if name == "tpa":
            if not args:
                player.send_message(f"{self.PREFIX}§e/tpa <игрок>")
                return True
            target = self._online(args[0])
            if target is None or target.unique_id == player.unique_id:
                player.send_message(f"{self.PREFIX}§cИгрок не найден.")
                return True
            timeout = int(self.config.get("teleport", {}).get("tpa_timeout_seconds", 60))
            self.tpa_requests[self._uuid(target)] = (player_id, time.monotonic() + timeout)
            target.send_message(f"{self.PREFIX}§e{player.name} §fхочет телепортироваться к тебе. §a/tpaccept §7или §c/tpdeny")
            player.send_message(f"{self.PREFIX}§aЗапрос отправлен игроку {target.name}.")
            return True
        if name in {"tpaccept", "tpdeny"}:
            request = self.tpa_requests.pop(player_id, None)
            if request is None or request[1] < time.monotonic():
                player.send_message(f"{self.PREFIX}§cАктивных запросов нет.")
                return True
            requester = next((p for p in self.server.online_players if self._uuid(p) == request[0]), None)
            if requester is None:
                player.send_message(f"{self.PREFIX}§cИгрок уже вышел.")
                return True
            if name == "tpdeny":
                requester.send_message(f"{self.PREFIX}§c{player.name} отклонил запрос.")
                player.send_message(f"{self.PREFIX}§7Запрос отклонён.")
            else:
                self._teleport(requester, player.location, f"к {player.name}")
                player.send_message(f"{self.PREFIX}§aЗапрос принят.")
            return True
        return False

    def _kit_command(self, sender: CommandSender, args: list[str]) -> bool:
        if not isinstance(sender, Player):
            sender.send_message("Команда доступна только игроку.")
            return True
        kits = self.config.get("kits", {})
        allowed = [key for key in ("start", "daily", "vip") if self._has_rank_kit(sender, key)]
        if not args:
            names = [key for key in allowed if key in kits]
            if not names:
                sender.send_message(f"{self.PREFIX}§7Тебе пока недоступны наборы.")
                return True
            form = ActionForm(
                title="§l§0НАБОРЫ",
                content="§7Выбери набор. §8Наборы имеют время перезарядки.",
                on_submit=lambda selected, index: self._kit_command(selected, [names[index]])
                if 0 <= index < len(names) else None,
            )
            for key in names:
                kit = kits[key]
                last = float(self.stores["kits"].data.get(self._uuid(sender), {}).get(key, 0))
                cooldown = int(kit.get("cooldown_hours", 24)) * 3600
                remaining = last + cooldown - time.time()
                status = "§aГотов к получению" if remaining <= 0 else f"§cДоступен через {self._duration(remaining)}"
                form.add_button(f"§f{kit.get('name', key)}\n§8{status}")
            sender.send_form(form)
            return True
        key = args[0].lower()
        if key not in allowed or key not in kits:
            sender.send_message(f"{self.PREFIX}§cНабор не найден или недоступен.")
            return True
        kit = kits[key]
        player_id = self._uuid(sender)
        last = float(self.stores["kits"].data.get(player_id, {}).get(key, 0))
        cooldown = int(kit.get("cooldown_hours", 24)) * 3600
        remaining = last + cooldown - time.time()
        if remaining > 0:
            sender.send_message(f"{self.PREFIX}§cНабор будет доступен через {self._duration(remaining)}.")
            return True
        if not self._give_items(sender, list(kit.get("items", []))):
            sender.send_message(f"{self.PREFIX}§cВ наборе нет доступных предметов.")
            return True
        self.stores["kits"].data.setdefault(player_id, {})[key] = time.time()
        self._save("kits")
        sender.send_message(f"{self.PREFIX}§aТы получил набор §f{kit.get('name', key)}§a.")
        return True

    @staticmethod
    def _duration(seconds: float) -> str:
        seconds = max(0, int(seconds))
        days, rem = divmod(seconds, 86400)
        hours, rem = divmod(rem, 3600)
        minutes, _ = divmod(rem, 60)
        return (f"{days}д " if days else "") + (f"{hours}ч " if hours else "") + f"{minutes}м"

    def _report_command(self, sender: CommandSender, name: str, args: list[str]) -> bool:
        reports = self.stores["reports"].data.setdefault("items", {})
        if name == "reports":
            if not self._is_staff(sender):
                sender.send_message(f"{self.PREFIX}§cНедостаточно прав.")
                return True
            opened = [(key, value) for key, value in reports.items() if value.get("status", "open") == "open"]
            sender.send_message(f"{self.PREFIX}§6Открытые жалобы: {len(opened)}")
            for key, value in opened[:20]:
                sender.send_message(f"§8#{key} §f{value.get('target', '?')} §8| §7от §f{value.get('reporter', '?')}: §7{value.get('reason', '')}")
            sender.send_message("§7Закрыть: /report close <номер>")
            return True
        if args and args[0].lower() == "close":
            if not self._is_staff(sender) or len(args) < 2:
                sender.send_message(f"{self.PREFIX}§c/report close <номер> (для администрации)")
                return True
            value = reports.get(args[1])
            if not value:
                sender.send_message(f"{self.PREFIX}§cЖалоба не найдена.")
            else:
                value["status"] = "closed"
                self._save("reports")
                sender.send_message(f"{self.PREFIX}§aЖалоба закрыта.")
            return True
        if not isinstance(sender, Player) or len(args) < 2:
            sender.send_message(f"{self.PREFIX}§e/report <игрок> <причина>")
            return True
        player_id = self._uuid(sender)
        now = time.time()
        cooldowns = self.stores["reports"].data.setdefault("cooldowns", {})
        last = float(cooldowns.get(player_id, self.report_cooldowns.get(player_id, 0)))
        if now - last < 60:
            sender.send_message(f"{self.PREFIX}§cСледующую жалобу можно отправить через {int(60 - (now - last))} сек.")
            return True
        reason = " ".join(args[1:])[:120]
        if not reason:
            sender.send_message(f"{self.PREFIX}§cУкажи причину жалобы.")
            return True
        report_id = str(max([int(k) for k in reports if str(k).isdigit()] + [0]) + 1)
        reports[report_id] = {"target": self._clean(args[0]), "reporter": sender.name, "reporter_uuid": player_id,
                              "reason": reason, "created": now, "status": "open"}
        self.report_cooldowns[player_id] = now
        cooldowns[player_id] = now
        self._save("reports")
        staff_message = f"{self.PREFIX}§cНовая жалоба #{report_id} §8| §f{args[0]} §8| §7от §f{sender.name} §8— §7/reports"
        for online in self.server.online_players:
            if self._is_staff(online):
                online.send_message(staff_message)
        sender.send_message(f"{self.PREFIX}§aЖалоба отправлена администрации.")
        return True

    def _moderation_command(self, sender: CommandSender, name: str, args: list[str]) -> bool:
        if not self._is_staff(sender):
            sender.send_message(f"{self.PREFIX}§cНедостаточно прав.")
            return True
        if not args:
            sender.send_message(f"{self.PREFIX}§e/{name} <игрок> [время] <причина>")
            return True
        target_name = self._clean(args[0])
        if name == "nexorakick":
            target = self._online(target_name)
            if target is None:
                sender.send_message(f"{self.PREFIX}§cИгрок не найден.")
                return True
            reason = " ".join(args[1:]) or "Нарушение правил"
            target.kick(f"§cВы исключены с сервера NEXORA\n§7Причина: §f{reason}")
            sender.send_message(f"{self.PREFIX}§aИгрок {target_name} кикнут.")
            return True
        if name in {"nexoraunban", "unmute"}:
            bucket = "bans" if name == "nexoraunban" else "mutes"
            if self.stores["moderation"].data.setdefault(bucket, {}).pop(target_name.casefold(), None) is None:
                sender.send_message(f"{self.PREFIX}§cЗапись не найдена.")
            else:
                self._save("moderation")
                sender.send_message(f"{self.PREFIX}§aНаказание снято с {target_name}.")
            return True
        duration = 0
        reason_index = 1
        if len(args) > 1:
            parsed = self._parse_duration(args[1])
            if parsed is not None:
                duration = parsed
                reason_index = 2
        reason = " ".join(args[reason_index:]) or "Нарушение правил"
        expires = time.time() + duration if duration > 0 else 0
        bucket = "bans" if name == "nexoraban" else "mutes"
        self.stores["moderation"].data.setdefault(bucket, {})[target_name.casefold()] = {
            "reason": reason, "expires": expires, "by": sender.name if isinstance(sender, Player) else "Console"
        }
        self._save("moderation")
        target = self._online(target_name)
        if target:
            if name == "nexoraban":
                target.kick(f"§cДоступ на сервер закрыт\n§7Причина: §f{reason}")
            else:
                target.send_message(f"{self.PREFIX}§cТебе выдан мут. Причина: §f{reason}")
        sender.send_message(f"{self.PREFIX}§a{name.upper()} выдан игроку {target_name}.")
        return True

    @staticmethod
    def _parse_duration(value: str) -> int | None:
        matches = list(re.finditer(r"(\d+)([smhdw])", value.lower()))
        if not matches or "".join(match.group(0) for match in matches) != value.lower():
            return None
        units = {"s": 1, "m": 60, "h": 3600, "d": 86400, "w": 604800}
        return sum(int(match.group(1)) * units[match.group(2)] for match in matches)


    SHOP_SECTIONS = [
        ("§6ЕДА", [
            ("Хлеб", "Еда на каждый день", 297, 16, 72),
            ("Яблоки", "Быстрый перекус", 260, 16, 48),
            ("Стейк", "Сытная еда", 364, 16, 144),
            ("Жареная свинина", "Сытная еда", 320, 16, 120),
            ("Жареная рыба", "Еда для путешествий", 350, 16, 96),
            ("Печёный картофель", "Простой запас еды", 393, 16, 72),
            ("Золотое яблоко", "Редкая еда для PvP", 322, 2, 180),
            ("Тыквенный пирог", "Сладкий запас еды", 400, 8, 84),
        ]),
        ("§6БЛОКИ", [
            ("Булыжник", "Строительный блок", 4, 64, 96),
            ("Камень", "Строительный блок", 1, 64, 96),
            ("Дубовые доски", "Для строительства и крафта", 5, 64, 96),
            ("Дубовые брёвна", "Материал для строительства", 17, 32, 96),
            ("Стекло", "Для окон и декора", 20, 32, 70),
            ("Песок", "Строительство и плавка", 12, 64, 96),
            ("Гравий", "Строительный материал", 13, 64, 96),
            ("Обсидиан", "Прочный блок для баз", 49, 16, 220),
            ("Незерак", "Блок Нижнего мира", 87, 32, 70),
            ("Блок железа", "Хранение ресурсов", 42, 4, 240),
        ]),
        ("§aФЕРМА", [
            ("Семена пшеницы", "Посадка пшеницы", 295, 16, 24),
            ("Семена тыквы", "Посадка тыквы", 361, 8, 25),
            ("Семена арбуза", "Посадка арбуза", 362, 8, 25),
            ("Морковь", "Для посадки и еды", 391, 16, 30),
            ("Картофель", "Для посадки и еды", 392, 16, 30),
            ("Сахарный тростник", "Для фермы и крафта", 338, 16, 35),
            ("Тыква", "Для фермы", 86, 8, 36),
            ("Арбуз", "Для фермы", 103, 8, 48),
            ("Костная мука", "Ускоряет рост растений", 351, 15, 45),
            ("Ведро воды", "Для полива и ферм", 325, 1, 90),
        ]),
        ("§dРЕСУРСЫ", [
            ("Железный слиток", "Материал для крафта", 265, 16, 144),
            ("Золотой слиток", "Материал для крафта", 266, 8, 100),
            ("Алмаз", "Ценный ресурс", 264, 4, 300),
            ("Изумруд", "Ценный ресурс", 388, 4, 180),
            ("Уголь", "Топливо для печи", 263, 32, 96),
            ("Редстоун", "Для механизмов", 331, 32, 75),
            ("Нить", "Для крафта", 287, 16, 48),
            ("Порох", "Для крафта", 289, 16, 72),
            ("Кожа", "Для крафта", 334, 16, 72),
            ("Слизь", "Для механизмов", 341, 8, 90),
        ]),
        ("§cОРУЖИЕ", [
            ("Ржавая сабля", "Яд на 2 секунды", "gear:rust_blade", 1, 250),
            ("Каменный тесак", "Замедление на 2 секунды", "gear:stone_cleaver", 1, 650),
            ("Железный клык", "Вампиризм 8%", "gear:iron_fang", 1, 1400),
            ("Золотой кинжал", "Скорость на 2 секунды", "gear:gold_dagger", 1, 1900),
            ("Алмазный разрез", "Слабость на 3 секунды", "gear:diamond_edge", 1, 4500),
            ("Топор берсерка", "Поджог на 2 секунды", "gear:war_axe", 1, 5200),
            ("Лук охотника", "Замедление на 2 секунды", "gear:hunter_bow", 1, 3200),
            ("Посох искр", "Отравление на 3 секунды", "gear:arcane_staff", 1, 6000),
        ]),
        ("§bБРОНЯ", [
            ("Комплект разведчика", "Алмазная броня · бонус защиты +4%", "gear:scout", 4, 900),
            ("Комплект стража", "Алмазная броня · бонус защиты +5%", "gear:guard", 4, 2600),
            ("Комплект рыцаря", "Алмазная броня · бонус защиты +6%", "gear:knight", 4, 5200),
            ("Комплект налётчика", "Алмазная броня · бонус защиты +7%", "gear:raider", 4, 6800),
            ("Комплект дракона", "Алмазная броня · бонус защиты +8%", "gear:dragon", 4, 12500),
        ]),
        ("§7ИНСТРУМЕНТЫ", [
            ("Каменная кирка", "Для добычи камня и руды", "gear:stone_pickaxe", 1, 180),
            ("Железная кирка", "Прочная кирка для шахты", "gear:iron_pickaxe", 1, 650),
            ("Алмазная кирка", "Быстрая кирка для шахты", "gear:diamond_pickaxe", 1, 2400),
            ("Каменный топор", "Для рубки деревьев", "gear:stone_axe", 1, 180),
            ("Железный топор", "Прочный топор лесоруба", "gear:iron_axe", 1, 650),
            ("Алмазный топор", "Быстрый топор лесоруба", "gear:diamond_axe", 1, 2400),
            ("Каменная лопата", "Для земли, песка и гравия", "gear:stone_shovel", 1, 120),
            ("Железная лопата", "Прочная лопата", "gear:iron_shovel", 1, 450),
            ("Алмазная лопата", "Быстрая лопата", "gear:diamond_shovel", 1, 1600),
            ("Железная мотыга", "Для обработки грядок", "gear:iron_hoe", 1, 400),
            ("Алмазная мотыга", "Для фермы", "gear:diamond_hoe", 1, 1200),
            ("Ножницы", "Для шерсти и листвы", "gear:shears", 1, 300),
            ("Удочка", "Для рыбалки", "gear:fishing_rod", 1, 350),
            ("Огниво", "Для розжига огня", "gear:flint_steel", 1, 250),
        ]),
    ]

    GEAR_CATALOG = {
        "rust_blade": ("Ржавая сабля", 268, 15000, "+1 урона · яд на 2 сек."),
        "stone_cleaver": ("Каменный тесак", 272, 40000, "+1.8 урона · замедление на 2 сек."),
        "iron_fang": ("Железный клык", 267, 90000, "+2.5 урона · вампиризм 8%"),
        "gold_dagger": ("Золотой кинжал", 283, 120000, "+2.2 урона · скорость на 2 сек."),
        "diamond_edge": ("Алмазный разрез", 276, 300000, "+3.5 урона · слабость на 3 сек."),
        "war_axe": ("Топор берсерка", 258, 350000, "+4 урона · поджог на 2 сек."),
        "hunter_bow": ("Лук охотника", 261, 200000, "+2 урона · замедление на 2 сек."),
        "arcane_staff": ("Посох искр", 369, 400000, "+3 урона · отравление на 3 сек."),
        "blood_blade": ("Кровавый клинок", 267, 480000, "+2.8 урона · восстановление 10%"),
        "frost_sword": ("Ледяной меч", 276, 500000, "+2.4 урона · замедление 2 сек."),
        "thunder_hammer": ("Молот грома", 258, 550000, "+3.2 урона · слабость 2 сек."),
        "assassin_dagger": ("Кинжал ассасина", 283, 450000, "+1.8 урона · ускорение 2 сек."),
        "scout": ("Комплект разведчика", 310, 100000, "Алмазная броня · 3% защиты за часть · полный комплект +4%"),
        "guard": ("Комплект стража", 310, 250000, "Алмазная броня · 4% защиты за часть · полный комплект +5%"),
        "knight": ("Комплект рыцаря", 310, 450000, "Алмазная броня · 5% защиты за часть · полный комплект +6%"),
        "raider": ("Комплект налётчика", 310, 700000, "Алмазная броня · 6% защиты за часть · полный комплект +7%"),
        "dragon": ("Комплект дракона", 310, 950000, "Алмазная броня · 7% защиты за часть · полный комплект +8%"),
        "stone_pickaxe": ("Каменная кирка", 274, 1440, "Для добычи камня и руды"),
        "iron_pickaxe": ("Железная кирка", 257, 5200, "Прочная кирка для шахты"),
        "diamond_pickaxe": ("Алмазная кирка", 278, 19200, "Быстрая кирка для шахты"),
        "stone_axe": ("Каменный топор", 275, 1440, "Для рубки деревьев"),
        "iron_axe": ("Железный топор", 258, 5200, "Прочный топор лесоруба"),
        "diamond_axe": ("Алмазный топор", 279, 19200, "Быстрый топор лесоруба"),
        "stone_shovel": ("Каменная лопата", 273, 960, "Для земли, песка и гравия"),
        "iron_shovel": ("Железная лопата", 256, 3600, "Прочная лопата"),
        "diamond_shovel": ("Алмазная лопата", 277, 12800, "Быстрая лопата"),
        "iron_hoe": ("Железная мотыга", 292, 3200, "Для обработки грядок"),
        "diamond_hoe": ("Алмазная мотыга", 293, 9600, "Прочная мотыга для фермы"),
        "shears": ("Ножницы", 359, 2400, "Для шерсти и листвы"),
        "fishing_rod": ("Удочка", 346, 2800, "Для рыбалки"),
        "flint_steel": ("Огниво", 259, 2000, "Для розжига огня"),
    }

    def _load_shop_catalog(self) -> None:
        packaged = Path(__file__).with_name("shop.yml")
        destination = self.data_folder / "shop.yml"
        if not packaged.exists():
            self.logger.error("Новый каталог /shop не найден в пакете; магазин не загружен.")
            self.shop_sections = []
            return
        if destination.exists():
            try:
                current = yaml.safe_load(destination.read_text(encoding="utf-8")) or {}
                version = int(current.get("shop-version", 0)) if isinstance(current, dict) else 0
            except (OSError, ValueError, yaml.YAMLError):
                self.logger.error("shop.yml повреждён; исходный файл сохранён, каталог не перезаписываю.")
                self.shop_sections = []
                return
            if version < 3:
                backup = self.data_folder / "shop-old.yml"
                if backup.exists():
                    backup = self.data_folder / f"shop-old-v{version}.yml"
                shutil.copy2(destination, backup)
                shutil.copy2(packaged, destination)
                self.logger.info(f"Каталог магазина обновлён до версии 3; прежний файл сохранён: {backup.name}.")
        else:
            shutil.copy2(packaged, destination)

        try:
            catalog = yaml.safe_load(destination.read_text(encoding="utf-8")) or {}
        except (OSError, yaml.YAMLError) as error:
            self.logger.error(f"Не удалось прочитать shop.yml: {error}")
            self.shop_sections = []
            return
        self.shop_sections: list[dict[str, Any]] = []
        problems: list[str] = []
        sections = catalog.get("sections", {}) if isinstance(catalog, dict) else {}
        for section_id, raw_section in sections.items():
            goods: list[dict[str, Any]] = []
            raw_goods = raw_section.get("goods", {}) if isinstance(raw_section, dict) else {}
            for good_id, raw in raw_goods.items():
                if not isinstance(raw, dict):
                    problems.append(f"{section_id}.{good_id}: неверная запись")
                    continue
                gear_id = str(raw.get("gear", "")).strip()
                if gear_id:
                    gear = self.GEAR_CATALOG.get(gear_id)
                    if gear is None:
                        problems.append(f"{section_id}.{good_id}: неизвестная экипировка {gear_id}")
                        continue
                    gear_pieces = 4 if gear_id in {"scout", "guard", "knight", "raider", "dragon"} else 1
                    price = int(raw.get("price", gear[2]))
                    goods.append({
                        "id": good_id, "name": str(raw.get("name", gear[0])),
                        "description": str(raw.get("desc", gear[3])),
                        "price": max(1, price), "count": gear_pieces, "single": True,
                        "gear_id": gear_id, "item_type": "", "meta": 0,
                    })
                    continue
                spec = str(raw.get("item", "")).strip().split(":")
                try:
                    legacy_id = int(spec[0])
                    meta = int(spec[1]) if len(spec) > 1 else 0
                    if len(spec) > 2:
                        raise ValueError
                except (ValueError, IndexError):
                    problems.append(f"{section_id}.{good_id}: неверный item ID")
                    continue
                variant_type = self.LEGACY_ITEM_VARIANTS.get((legacy_id, meta))
                item_type = variant_type or self.LEGACY_ITEMS.get(legacy_id)
                if variant_type:
                    meta = 0
                if not item_type:
                    problems.append(f"{section_id}.{good_id}: item {legacy_id}:{meta} не перенесён")
                    continue
                count = max(1, int(raw.get("count", 1)))
                price = int(raw.get("price", 0))
                if price <= 0:
                    problems.append(f"{section_id}.{good_id}: цена должна быть больше нуля")
                    continue
                economy_cfg = self.config.get("economy", {})
                sell_cfg = economy_cfg.get("sell_prices", economy_cfg.get("sell-prices", {}))
                sell_record = sell_cfg.get(str(legacy_id), 0) if isinstance(sell_cfg, dict) else 0
                sell_price = int(sell_record.get("price", 0)) if isinstance(sell_record, dict) else int(sell_record or 0)
                floor = int((sell_price * count * 1.5) + 0.999999)
                if floor > price:
                    problems.append(f"{section_id}.{good_id}: цена повышена {price} → {floor}, защита от перепродажи")
                    price = floor
                goods.append({
                    "id": good_id, "name": str(raw.get("name", good_id)),
                    "description": str(raw.get("desc", "")), "price": price,
                    "count": count, "single": bool(raw.get("single", False)),
                    "gear_id": "", "item_type": item_type, "meta": meta,
                })
            self.shop_sections.append({
                "id": str(section_id), "title": str(raw_section.get("title", section_id)),
                "hint": str(raw_section.get("hint", "")), "goods": goods,
            })
        total = sum(len(section["goods"]) for section in self.shop_sections)
        self.logger.info(f"Новый /shop: каталог v{catalog.get('shop-version', 0)}, разделов {len(self.shop_sections)}, товаров {total}.")
        for problem in problems:
            self.logger.warning("Магазин: " + problem)

    def _shop_command(self, sender: CommandSender) -> bool:
        if not isinstance(sender, Player):
            sender.send_message("Магазин доступен только в игре.")
            return True
        if not self.shop_sections:
            sender.send_message(f"{self.PREFIX}§cКаталог магазина не загружен. Сообщи администрации.")
            return True
        actions = [lambda player, i=i: self._shop_section(player, i, 0)
                   for i in range(len(self.shop_sections))]
        form = ActionForm(
            title="§l§0NEXORA §8| §6МАГАЗИН",
            content=f"§7Выбери раздел магазина.\n§7Твой баланс: {self._money(self._balance(self._uuid(sender)))}",
            on_submit=lambda player, index: actions[index](player) if 0 <= index < len(actions) else None,
        )
        for section in self.shop_sections:
            form.add_button(f"{section['title']}\n§8{section['hint']} · §7{len(section['goods'])} товаров")
        form.add_button("§cЗакрыть")
        sender.send_form(form)
        return True

    def _shop_section(self, player: Player, section_index: int, page: int = 0) -> None:
        if not 0 <= section_index < len(self.shop_sections):
            self._shop_command(player)
            return
        section = self.shop_sections[section_index]
        goods = section["goods"]
        per_page = 18
        pages = max(1, (len(goods) + per_page - 1) // per_page)
        page = max(0, min(page, pages - 1))
        first = page * per_page
        current = goods[first:first + per_page]
        actions = [lambda selected, i=first + i: self._shop_good(selected, section_index, i, page)
                   for i in range(len(current))]
        nav: list[tuple[str, Any]] = []
        if page > 0:
            nav.append((f"§e← Предыдущая · {page}/{pages}", lambda selected: self._shop_section(selected, section_index, page - 1)))
        if page < pages - 1:
            nav.append((f"§eСледующая → · {page + 2}/{pages}", lambda selected: self._shop_section(selected, section_index, page + 1)))
        nav.append(("§cНазад к разделам", lambda selected: self._shop_command(selected)))
        actions.extend(callback for _label, callback in nav)
        form = ActionForm(
            title=f"§l§0NEXORA §8| {section['title']}",
            content=f"§7{section['hint']}\n§7Баланс: {self._money(self._balance(self._uuid(player)))}\n§8Страница {page + 1}/{pages}",
            on_submit=lambda selected, index: actions[index](selected) if 0 <= index < len(actions) else None,
        )
        for good in current:
            amount = "комплект" if good["single"] and good["gear_id"] else f"{good['count']} шт."
            form.add_button(f"{good['name']}\n§8{good['description']} · {amount} · §e{good['price']} монет")
        for label, _callback in nav:
            form.add_button(label)
        player.send_form(form)

    def _shop_good(self, player: Player, section_index: int, good_index: int, page: int = 0) -> None:
        section = self.shop_sections[section_index]
        if not 0 <= good_index < len(section["goods"]):
            self._shop_section(player, section_index, page)
            return
        good = section["goods"][good_index]
        balance = self._balance(self._uuid(player))
        packs = (1,) if good["single"] else (1, 5, 10)
        actions = [lambda selected, amount=amount: self._buy_shop_good(selected, section_index, good_index, amount, page)
                   for amount in packs]
        actions.append(lambda selected: self._shop_section(selected, section_index, page))
        form = ActionForm(
            title=f"§l§0NEXORA §8| {good['name']}",
            content=f"§7{good['description']}\n§7В пачке: §f{good['count']} шт.\n§7Цена: §e{good['price']} монет\n§7Баланс: §e{balance} монет",
            on_submit=lambda selected, index: actions[index](selected) if 0 <= index < len(actions) else None,
        )
        for amount in packs:
            label = "Купить" if good["single"] else f"Купить ×{amount}"
            form.add_button(f"§a{label} §8— §e{good['price'] * amount} монет")
        form.add_button("§cНазад")
        player.send_form(form)

    def _buy_shop_good(self, player: Player, section_index: int, good_index: int,
                       packs: int, page: int = 0) -> None:
        section = self.shop_sections[section_index]
        good = section["goods"][good_index]
        player_id = self._uuid(player)
        total_price = good["price"] * packs
        balance = self._balance(player_id)
        if balance < total_price:
            player.send_message(f"{self.PREFIX}§cНе хватает монет. Нужно {total_price}, у тебя {balance}.")
            self._shop_good(player, section_index, good_index, page)
            return
        items: list[ItemStack] = []
        if good["gear_id"]:
            gear_id = good["gear_id"]
            pieces = 4 if gear_id in {"scout", "guard", "knight", "raider", "dragon"} else 1
            if sum(1 for item in player.inventory.contents if item is None) < pieces * packs:
                player.send_message(f"{self.PREFIX}§cОсвободи минимум {pieces * packs} слотов в инвентаре.")
                return
            items = [self._create_gear_stack(gear_id, index)
                     for _ in range(packs) for index in range(pieces)]
        else:
            total_count = good["count"] * packs
            stack_limit = 64
            items = [ItemStack(good["item_type"], min(stack_limit, total_count - offset), good["meta"])
                     for offset in range(0, total_count, stack_limit)]
            if sum(1 for item in player.inventory.contents if item is None) < len(items):
                player.send_message(f"{self.PREFIX}§cНе хватает свободных слотов. Нужно минимум {len(items)}.")
                return
        if not self.withdraw(player_id, total_price):
            player.send_message(f"{self.PREFIX}§cПокупка не прошла: баланс изменился.")
            return
        leftovers = player.inventory.add_item(*items)
        if leftovers:
            # We reserve enough empty slots before charging; this branch is a defensive rollback.
            self.deposit(player_id, total_price)
            player.send_message(f"{self.PREFIX}§cНе удалось выдать предметы. Монеты возвращены.")
            return
        if good["gear_id"]:
            delivered = good["name"]
        else:
            delivered = f"{good['name']} ×{good['count'] * packs}"
        player.send_message(f"{self.PREFIX}§aКуплено: §f{delivered} §8| §e-{total_price} монет")
        self._shop_good(player, section_index, good_index, page)

    def _create_gear_stack(self, gear_id: str, piece_index: int = 0) -> ItemStack:
        name, legacy_id, _price, description = self.GEAR_CATALOG[gear_id]
        if gear_id in {"scout", "guard", "knight", "raider", "dragon"}:
            legacy_id = 310 + piece_index
        stack = ItemStack(self.LEGACY_ITEMS[legacy_id], 1)
        meta = stack.item_meta
        slot_names = ("Шлем", "Нагрудник", "Поножи", "Ботинки")
        meta.display_name = f"§b{name}" + (
            f" §8· {slot_names[piece_index]}" if gear_id in {"scout", "guard", "knight", "raider", "dragon"} else ""
        )
        meta.lore = [f"§7{description}", f"§8NEXORA_GEAR:{gear_id}"]
        stack.set_item_meta(meta)
        return stack

    def _gear_command(self, sender: CommandSender, args: list[str]) -> bool:
        if not self._is_admin(sender):
            sender.send_message(f"{self.PREFIX}§cНедостаточно прав.")
            return True
        if len(args) < 3 or args[0].lower() != "give":
            sender.send_message(f"{self.PREFIX}§e/gear give <игрок> <id>")
            sender.send_message("§7ID: " + ", ".join(self.GEAR_CATALOG))
            return True
        target = self._online(args[1])
        gear = self.GEAR_CATALOG.get(args[2].lower())
        if target is None or gear is None:
            sender.send_message(f"{self.PREFIX}§cИгрок или ID экипировки не найден.")
            return True
        name, legacy_id, _price, description = gear
        item_name = self.LEGACY_ITEMS.get(legacy_id)
        if not item_name:
            sender.send_message(f"{self.PREFIX}§cПредмет не поддерживается.")
            return True
        pieces = 4 if args[2].lower() in {"scout", "guard", "knight", "raider", "dragon"} else 1
        free_slots = sum(1 for item in target.inventory.contents if item is None)
        if free_slots < pieces:
            sender.send_message(f"{self.PREFIX}§cУ игрока недостаточно свободных слотов.")
            return True
        for index in range(pieces):
            target.inventory.add_item(self._create_gear_stack(args[2].lower(), index))
        sender.send_message(f"{self.PREFIX}§aВыдано: §f{name} §aигроку §f{target.name}")
        target.send_message(f"{self.PREFIX}§aТебе выдано: §f{name}")
        return True



    def _legacy_directory(self) -> Path | None:
        candidates = (
            self.data_folder / "legacy",
            self.data_folder.parent / "NEXORA_Survival",
            self.data_folder.parent / "nexora_survival_legacy",
        )
        for directory in candidates:
            if directory.is_dir() and any(directory.glob("*.yml")):
                return directory
        return None

    @staticmethod
    def _legacy_location(raw: Any) -> dict[str, Any] | None:
        if not isinstance(raw, dict) or not raw.get("world"):
            return None
        try:
            return {
                "world": str(raw["world"]),
                "dimension": "overworld",
                "x": float(raw.get("x", 0)),
                "y": float(raw.get("y", 0)),
                "z": float(raw.get("z", 0)),
                "yaw": float(raw.get("yaw", 0)),
                "pitch": float(raw.get("pitch", 0)),
            }
        except (TypeError, ValueError):
            return None

    def _import_legacy_data(self) -> None:
        directory = self._legacy_directory()
        if directory is None:
            self.logger.info("Legacy Survival YAML не найден; импорт старых данных пропущен.")
            return
        mappings = {
            "economy": "economy.yml",
            "homes": "homes.yml",
            "warps": "warps.yml",
            "kits": "kits.yml",
            "moderation": "moderation.yml",
            "reports": "reports.yml",
            "clans": "clans.yml",
        }
        imported: list[str] = []
        for store_name, filename in mappings.items():
            source = directory / filename
            if not source.exists():
                continue
            try:
                raw = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
                if not isinstance(raw, dict):
                    raise ValueError("YAML root must be a mapping")
                converted = self._convert_legacy_store(store_name, raw)
                if store_name == "economy":
                    changed = self._merge_legacy_economy(converted)
                else:
                    # Merge record-by-record: a partially migrated JSON store must
                    # not prevent importing other players' homes, cooldowns or clans.
                    changed = self._merge_legacy_data(self.stores[store_name].data, converted)
                if changed:
                    self._save(store_name)
                    imported.append(f"{filename} ({changed} записей)")
            except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
                self.logger.error(f"Не удалось импортировать {filename}: {exc}. Старый файл оставлен без изменений.")
        if imported:
            self.logger.info("Импортированы старые данные NEXORA_Survival: " + ", ".join(imported))
        else:
            self.logger.info("В старых YAML не найдено подходящих данных для импорта.")

    @staticmethod
    def _merge_legacy_data(target: dict[str, Any], converted: dict[str, Any]) -> int:
        """Recursively fill missing legacy records; current JSON values always win."""
        changed = 0
        for key, value in converted.items():
            if key not in target:
                target[key] = value
                changed += 1
            elif isinstance(target[key], dict) and isinstance(value, dict):
                changed += NEXORASurvival._merge_legacy_data(target[key], value)
        return changed

    @classmethod
    def _convert_legacy_economy(cls, raw: dict[str, Any]) -> dict[str, Any]:
        """Convert the original Nukkit balances.<UUID>/names.<UUID> YAML schema."""
        result: dict[str, Any] = {}
        balances = raw.get("balances", {})
        names = raw.get("names", {})
        if isinstance(balances, dict):
            for player_id, value in balances.items():
                try:
                    result[str(player_id)] = max(0, min(cls.MAX_AMOUNT, int(value)))
                except (TypeError, ValueError, OverflowError):
                    continue
        if isinstance(names, dict):
            result["_names"] = {str(key): str(value) for key, value in names.items()}
        return result

    @staticmethod
    def _merge_legacy_economy_data(target: dict[str, Any], converted: dict[str, Any]) -> int:
        """Merge legacy balances and names without replacing existing JSON values."""
        changed = 0
        for player_id, balance in converted.items():
            if player_id == "_names":
                legacy_names = balance if isinstance(balance, dict) else {}
                current_names = target.get("_names")
                if current_names is None:
                    current_names = {}
                    target["_names"] = current_names
                if isinstance(current_names, dict):
                    for key, value in legacy_names.items():
                        if key not in current_names:
                            current_names[key] = value
                            changed += 1
            elif player_id not in target:
                target[player_id] = balance
                changed += 1
        return changed

    def _merge_legacy_economy(self, converted: dict[str, Any]) -> int:
        return self._merge_legacy_economy_data(self.stores["economy"].data, converted)

    def _convert_legacy_store(self, name: str, raw: dict[str, Any]) -> dict[str, Any]:
        if name == "economy":
            return self._convert_legacy_economy(raw)
        if name == "homes":
            homes = raw.get("homes", {})
            result = {}
            if isinstance(homes, dict):
                for player_id, entries in homes.items():
                    if not isinstance(entries, dict):
                        continue
                    converted = {}
                    for home_name, location in entries.items():
                        point = self._legacy_location(location)
                        if point:
                            converted[str(home_name)] = point
                    if converted:
                        result[str(player_id)] = {"homes": converted}
            return result
        if name == "warps":
            result = {}
            spawn = self._legacy_location(raw.get("spawn"))
            if spawn:
                result["spawn"] = spawn
            warps = raw.get("warps", {})
            if isinstance(warps, dict):
                converted = {}
                for warp_name, location in warps.items():
                    point = self._legacy_location(location)
                    if point:
                        converted[str(warp_name)] = point
                if converted:
                    result["warps"] = converted
            return result
        if name == "kits":
            players = raw.get("players", {})
            return {str(player_id): {str(kit): float(stamp) / 1000.0 for kit, stamp in entries.items()
                    if isinstance(entries, dict) and self._is_number(stamp)}
                    for player_id, entries in players.items() if isinstance(entries, dict)} if isinstance(players, dict) else {}
        if name == "moderation":
            result = {}
            for bucket in ("bans", "mutes"):
                records = raw.get(bucket, {})
                if isinstance(records, dict):
                    converted_records = {}
                    for player, record in records.items():
                        if not isinstance(record, dict):
                            continue
                        entry = dict(record)
                        expires = entry.get("expires", 0)
                        if self._is_number(expires) and float(expires) > 10_000_000_000:
                            entry["expires"] = float(expires) / 1000.0
                        converted_records[str(player).casefold()] = entry
                    result[bucket] = converted_records
            return result
        if name == "reports":
            result = {}
            reports = raw.get("reports", {})
            if isinstance(reports, dict):
                result["items"] = {}
                for key, value in reports.items():
                    if not isinstance(value, dict):
                        continue
                    entry = dict(value)
                    created = entry.get("created", 0)
                    if self._is_number(created) and float(created) > 10_000_000_000:
                        entry["created"] = float(created) / 1000.0
                    result["items"][str(key)] = entry
            cooldowns = raw.get("cooldowns", {})
            if isinstance(cooldowns, dict):
                result["cooldowns"] = {str(key): float(value) / 1000.0 for key, value in cooldowns.items()
                                        if self._is_number(value)}
            return result
        if name == "clans":
            result = {}
            clans = raw.get("clans", {})
            if isinstance(clans, dict):
                converted = {}
                for clan_id, clan in clans.items():
                    if not isinstance(clan, dict):
                        continue
                    converted[str(clan_id)] = {
                        "name": str(clan.get("name", clan_id)),
                        "leader": str(clan.get("leader", "")),
                        "members": [str(value) for value in clan.get("members", [])],
                        "officers": [str(value) for value in clan.get("officers", [])],
                        "color": {
                            "type": str(clan.get("color", {}).get("type", "solid")) if isinstance(clan.get("color", {}), dict) else "solid",
                            "solid": str(clan.get("color", {}).get("solid", "38C9FF")) if isinstance(clan.get("color", {}), dict) else "38C9FF",
                            "gradient": str(clan.get("color", {}).get("gradient", "ocean")) if isinstance(clan.get("color", {}), dict) else "ocean",
                        },
                    }
                result["clans"] = converted
            invites = raw.get("invites", {})
            if isinstance(invites, dict):
                result["invites"] = {
                    str(player_id): {str(clan_id): float(stamp) / 1000.0 for clan_id, stamp in entries.items()
                                     if self._is_number(stamp)}
                    for player_id, entries in invites.items() if isinstance(entries, dict)
                }
            names = raw.get("names", {})
            if isinstance(names, dict):
                result["names"] = {str(key): str(value) for key, value in names.items()}
            return result
        return {}

    @staticmethod
    def _is_number(value: Any) -> bool:
        return isinstance(value, (int, float)) and not isinstance(value, bool)

    def _clan_data(self) -> dict[str, Any]:
        return self.stores["clans"].data

    def _clan_id(self, player_id: str) -> str:
        for clan_id, clan in self._clan_data().setdefault("clans", {}).items():
            if clan.get("leader") == player_id or player_id in clan.get("members", []):
                return clan_id
        return ""

    def _clan_role(self, clan_id: str, player_id: str) -> str:
        clan = self._clan_data()["clans"][clan_id]
        if clan.get("leader") == player_id:
            return "лидер"
        if player_id in clan.get("officers", []):
            return "заместитель"
        return "участник"

    def _clan_name(self, clan_id: str) -> str:
        return str(self._clan_data().get("clans", {}).get(clan_id, {}).get("name", clan_id))

    def _clan_broadcast(self, clan_id: str, message: str) -> None:
        clan = self._clan_data().get("clans", {}).get(clan_id, {})
        member_ids = set(clan.get("members", [])) | ({clan.get("leader")} if clan.get("leader") else set())
        for player in self.server.online_players:
            if self._uuid(player) in member_ids:
                player.send_message(message)

    def _refresh_clan_displays(self, clan_id: str) -> None:
        clan = self._clan_data().get("clans", {}).get(clan_id, {})
        member_ids = set(clan.get("members", [])) | ({clan.get("leader")} if clan.get("leader") else set())
        for player in self.server.online_players:
            if self._uuid(player) in member_ids:
                self._refresh_player_display(player)

    def _clan_command(self, sender: CommandSender, args: list[str]) -> bool:
        if not isinstance(sender, Player):
            sender.send_message("Команды клана доступны только игроку.")
            return True
        player = sender
        player_id = self._uuid(player)
        clans = self._clan_data().setdefault("clans", {})
        invites = self._clan_data().setdefault("invites", {})
        if not args:
            clan_id = self._clan_id(player_id)
            if clan_id:
                clan = clans[clan_id]
                player.send_message(f"{self.PREFIX}§bКлан {clan['name']} §8| §7Роль: §f{self._clan_role(clan_id, player_id)} §8| §7Участников: §f{len(clan.get('members', [])) + 1}/20")
                player.send_message("§7Команды: /clan info, /clan invite, /clan leave, /cc")
            else:
                player.send_message(f"{self.PREFIX}§7Создай клан: §e/clan create <название> §7или прими приглашение: §e/clan accept")
            return True
        action = args[0].lower()
        clan_id = self._clan_id(player_id)
        if action == "create":
            name = self._clean(" ".join(args[1:]))
            if clan_id or len(name) < 3 or len(name) > 16 or not re.fullmatch(r"[A-Za-zА-Яа-яЁё0-9_ -]+", name):
                player.send_message(f"{self.PREFIX}§cНельзя создать клан: проверь название (3–16 символов) и своё участие в клане.")
                return True
            new_id = name.casefold().replace(" ", "_")
            if new_id in clans:
                player.send_message(f"{self.PREFIX}§cЭто название уже занято.")
                return True
            clans[new_id] = {"name": name, "leader": player_id, "members": [], "officers": [], "color": "§b"}
            self._save("clans")
            self._refresh_player_display(player)
            player.send_message(f"{self.PREFIX}§aКлан §b{name} §aсоздан. Ты лидер.")
            return True
        if action == "invite":
            if not clan_id or self._clan_role(clan_id, player_id) == "участник" or len(args) < 2:
                player.send_message(f"{self.PREFIX}§cПриглашать могут только лидер и заместители: /clan invite <игрок>")
                return True
            target = self._online(args[1])
            clan = clans[clan_id]
            if target is None or self._clan_id(self._uuid(target)) or len(clan.get("members", [])) >= 19:
                player.send_message(f"{self.PREFIX}§cИгрок не найден, уже в клане или клан заполнен (20/20).")
                return True
            target_id = self._uuid(target)
            invites.setdefault(target_id, {})[clan_id] = time.time()
            self._save("clans")
            target.send_message(f"{self.PREFIX}§b{player.name} §7приглашает тебя в клан §f{clan['name']}§7. /clan accept")
            player.send_message(f"{self.PREFIX}§aПриглашение отправлено.")
            return True
        if action == "accept":
            if clan_id:
                player.send_message(f"{self.PREFIX}§cТы уже состоишь в клане.")
                return True
            clan_id = args[1].casefold() if len(args) > 1 else ""
            pending = invites.get(player_id, {})
            if not clan_id:
                valid = [key for key, stamp in pending.items() if key in clans and time.time() - float(stamp) <= 300]
                clan_id = valid[-1] if valid else ""
            stamp = pending.get(clan_id)
            if not stamp or clan_id not in clans or time.time() - float(stamp) > 300:
                player.send_message(f"{self.PREFIX}§cДействующего приглашения нет.")
                return True
            clan = clans[clan_id]
            if len(clan.get("members", [])) >= 19:
                player.send_message(f"{self.PREFIX}§cКлан заполнен.")
                return True
            clan.setdefault("members", []).append(player_id)
            invites.pop(player_id, None)
            self._save("clans")
            self._refresh_player_display(player)
            player.send_message(f"{self.PREFIX}§aТы вступил в клан §b{clan['name']}§a.")
            self._clan_broadcast(clan_id, f"§b{player.name} §7вступил в клан.")
            return True
        if action == "deny":
            invites.pop(player_id, None)
            self._save("clans")
            player.send_message(f"{self.PREFIX}§7Приглашения отклонены.")
            return True
        if action == "info":
            if not clan_id:
                player.send_message(f"{self.PREFIX}§cТы не состоишь в клане.")
                return True
            clan = clans[clan_id]
            saved_names = self._clan_data().get("names", {})
            leader_id = clan.get("leader", "")
            leader = next((p.name for p in self.server.online_players if self._uuid(p) == leader_id), saved_names.get(leader_id, leader_id[:8]))
            player.send_message("§8§m------------------------")
            player.send_message(f"§b§lКЛАН §f{clan['name']}")
            player.send_message(f"§7Лидер: §f{leader}")
            player.send_message(f"§7Участников: §f{len(clan.get('members', [])) + 1}/20")
            player.send_message(f"§7Твоя роль: §b{self._clan_role(clan_id, player_id)}")
            for member_id in clan.get("members", []):
                member_name = next((p.name for p in self.server.online_players if self._uuid(p) == member_id), saved_names.get(member_id, member_id[:8]))
                role = "заместитель" if member_id in clan.get("officers", []) else "участник"
                player.send_message(f"§8• §f{member_name} §7— {role}")
            return True
        if action == "list":
            player.send_message(f"{self.PREFIX}§bКланы:")
            for key, clan in list(clans.items())[:20]:
                player.send_message(f"§8• §f{clan.get('name', key)} §7— {len(clan.get('members', [])) + 1}/20")
            return True
        if action == "leave":
            if not clan_id or self._clan_role(clan_id, player_id) == "лидер":
                player.send_message(f"{self.PREFIX}§cЛидер не может выйти. Передай лидерство или распусти клан.")
                return True
            clan = clans[clan_id]
            clan["members"] = [value for value in clan.get("members", []) if value != player_id]
            clan["officers"] = [value for value in clan.get("officers", []) if value != player_id]
            self._save("clans")
            self._refresh_player_display(player)
            player.send_message(f"{self.PREFIX}§7Ты покинул клан.")
            self._clan_broadcast(clan_id, f"§f{player.name} §7покинул клан.")
            return True
        if action == "disband":
            if not clan_id or self._clan_role(clan_id, player_id) != "лидер":
                player.send_message(f"{self.PREFIX}§cРаспустить клан может только лидер.")
                return True
            clan_name = clans[clan_id].get("name", clan_id)
            self._clan_broadcast(clan_id, f"§cКлан {clan_name} распущен лидером.")
            clans.pop(clan_id, None)
            self._save("clans")
            for online in self.server.online_players:
                self._refresh_player_display(online)
            player.send_message(f"{self.PREFIX}§cКлан распущен.")
            return True
        if action in {"kick", "promote", "demote", "transfer"}:
            if not clan_id or len(args) < 2:
                player.send_message(f"{self.PREFIX}§e/clan {action} <игрок>")
                return True
            clan = clans[clan_id]
            target = self._online(args[1])
            if target is None or self._clan_id(self._uuid(target)) != clan_id:
                player.send_message(f"{self.PREFIX}§cИгрок должен быть онлайн и состоять в твоём клане.")
                return True
            target_id = self._uuid(target)
            role = self._clan_role(clan_id, player_id)
            target_role = self._clan_role(clan_id, target_id)
            if action == "kick":
                if role == "участник" or target_role == "лидер" or (role == "заместитель" and target_role == "заместитель"):
                    player.send_message(f"{self.PREFIX}§cНедостаточно прав для исключения.")
                    return True
                clan["members"] = [value for value in clan.get("members", []) if value != target_id]
                clan["officers"] = [value for value in clan.get("officers", []) if value != target_id]
                target.send_message(f"{self.PREFIX}§cТебя исключили из клана §f{clan['name']}§c.")
                self._refresh_player_display(target)
                self._clan_broadcast(clan_id, f"§f{target.name} §7больше не состоит в клане.")
            elif action == "promote":
                if role != "лидер" or target_role == "лидер":
                    player.send_message(f"{self.PREFIX}§cНазначить заместителя может только лидер.")
                    return True
                if target_id not in clan.setdefault("officers", []):
                    clan["officers"].append(target_id)
                self._clan_broadcast(clan_id, f"§b{target.name} §7назначен заместителем.")
            elif action == "demote":
                if role != "лидер" or target_id not in clan.setdefault("officers", []):
                    player.send_message(f"{self.PREFIX}§cИгрок не заместитель или ты не лидер.")
                    return True
                clan["officers"].remove(target_id)
                self._clan_broadcast(clan_id, f"§f{target.name} §7больше не заместитель.")
            elif action == "transfer":
                if role != "лидер":
                    player.send_message(f"{self.PREFIX}§cПередать лидерство может только лидер.")
                    return True
                clan["members"] = [value for value in clan.get("members", []) if value != target_id]
                if player_id not in clan["members"]:
                    clan["members"].append(player_id)
                clan["leader"] = target_id
                clan["officers"] = [value for value in clan.get("officers", []) if value not in {target_id, player_id}]
                self._clan_broadcast(clan_id, f"§b{target.name} §7теперь лидер клана.")
            self._save("clans")
            self._refresh_clan_displays(clan_id)
            if action == "transfer":
                self._refresh_player_display(player)
                self._refresh_player_display(target)
            return True
        if action == "color":
            if not clan_id or self._clan_role(clan_id, player_id) != "лидер":
                player.send_message(f"{self.PREFIX}§cМенять цвет клана может только лидер.")
            elif len(args) > 1 and args[1].lower() == "reset":
                clans[clan_id]["color"] = "§b"
                self._save("clans")
                self._refresh_clan_displays(clan_id)
                player.send_message(f"{self.PREFIX}§aЦвет сброшен.")
            else:
                self._clan_color_menu(player)
            return True
        if action == "gradient":
            if not clan_id or self._clan_role(clan_id, player_id) != "лидер" or len(args) < 2:
                player.send_message(f"{self.PREFIX}§e/clan gradient <sunset|ocean|neon|royal> (лидер)")
                return True
            selected = args[1].lower()
            if selected not in self.CLAN_GRADIENTS:
                player.send_message(f"{self.PREFIX}§cНеизвестный градиент. Доступно: sunset, ocean, neon, royal.")
            else:
                self._set_clan_color(player, clan_id, {"type": "gradient", "gradient": selected})
            return True
        player.send_message(f"{self.PREFIX}§7Команды: create, invite, accept, deny, leave, disband, kick, promote, demote, transfer, info, color, gradient, list")
        return True

    @staticmethod
    def _hex_color_code(value: str) -> str:
        code = str(value).strip().replace("#", "").upper()
        if not re.fullmatch(r"[0-9A-F]{6}", code):
            code = "38C9FF"
        return "§x" + "".join(f"§{char}" for char in code)

    @classmethod
    def _solid_clan_text(cls, value: str, color: str) -> str:
        code = cls._hex_color_code(color)
        return "".join(f"{code}{char}" for char in value)

    @classmethod
    def _gradient_clan_text(cls, value: str, gradient_id: str) -> str:
        _label, stops = cls.CLAN_GRADIENTS.get(gradient_id, cls.CLAN_GRADIENTS["ocean"])
        output = []
        last = max(1, len(value) - 1)
        for index, char in enumerate(value):
            if char.isspace():
                output.append(char)
                continue
            position = index / last
            scaled = position * (len(stops) - 1)
            stop_index = min(int(scaled), len(stops) - 2)
            blend = scaled - stop_index
            rgb = tuple(round(stops[stop_index][channel] * (1 - blend) + stops[stop_index + 1][channel] * blend)
                        for channel in range(3))
            output.append(cls._hex_color_code("".join(f"{component:02X}" for component in rgb)) + char)
        return "".join(output)

    def _clan_color_text(self, clan: dict[str, Any], value: str) -> str:
        color = clan.get("color", "§b")
        if isinstance(color, dict):
            if color.get("type") == "gradient":
                return self._gradient_clan_text(value, str(color.get("gradient", "ocean")).lower())
            return self._solid_clan_text(value, str(color.get("solid", "38C9FF")))
        return f"{color}{value}"

    def _set_clan_color(self, player: Player, clan_id: str, color: dict[str, str]) -> None:
        self._clan_data()["clans"][clan_id]["color"] = color
        self._save("clans")
        self._refresh_clan_displays(clan_id)
        clan_name = self._clan_name(clan_id)
        preview = self._clan_color_text(self._clan_data()["clans"][clan_id], clan_name)
        player.send_message(f"{self.PREFIX}§aОформление клана обновлено: §8[{preview}§8]")

    def _clan_color_menu(self, player: Player) -> None:
        clan_id = self._clan_id(self._uuid(player))
        if not clan_id or self._clan_role(clan_id, self._uuid(player)) != "лидер":
            player.send_message(f"{self.PREFIX}§cОформление клана может менять только лидер.")
            return
        actions = []
        form = ActionForm(
            title="§l§0ОФОРМЛЕНИЕ КЛАНА",
            content="§7Выбери однотонный цвет или плавный RGB-градиент. Цвет будет виден в чате и над игроками.",
            on_submit=lambda selected, index: actions[index](selected) if 0 <= index < len(actions) else None,
        )
        for label, hex_value in self.CLAN_SOLID_COLORS:
            actions.append(lambda selected, hex_value=hex_value: self._set_clan_color(
                selected, clan_id, {"type": "solid", "solid": hex_value}
            ))
            form.add_button(f"{self._hex_color_code(hex_value)}§l{label}")
        for gradient_id, (label, _stops) in self.CLAN_GRADIENTS.items():
            actions.append(lambda selected, gradient_id=gradient_id: self._set_clan_color(
                selected, clan_id, {"type": "gradient", "gradient": gradient_id}
            ))
            form.add_button(f"§l§b{label} §8— §7градиент")
        actions.append(lambda selected: self._set_clan_color(selected, clan_id, {"type": "solid", "solid": "38C9FF"}))
        form.add_button("§bСбросить на голубой")
        player.send_form(form)

    def _clan_chat(self, sender: CommandSender, args: list[str]) -> bool:
        if not isinstance(sender, Player):
            sender.send_message("Чат клана доступен только игроку.")
            return True
        clan_id = self._clan_id(self._uuid(sender))
        message = self._clean(" ".join(args))
        if not clan_id or not message:
            sender.send_message(f"{self.PREFIX}§e/cc <сообщение> (нужно состоять в клане)")
            return True
        clan = self._clan_data()["clans"][clan_id]
        clan_name = self._clan_color_text(clan, str(clan.get("name", clan_id)))
        self._clan_broadcast(clan_id, f"§8[§r{clan_name}§8] §f{sender.name}§7: §f{message}")
        return True



    WEAPON_STATS = {
        "rust_blade": (1.0, "poison", 2),
        "stone_cleaver": (1.8, "slowness", 2),
        "iron_fang": (2.5, "vampirism", 0),
        "gold_dagger": (2.2, "speed", 2),
        "diamond_edge": (3.5, "weakness", 3),
        "war_axe": (4.0, "fire", 2),
        "hunter_bow": (2.0, "slowness", 2),
        "arcane_staff": (3.0, "poison", 3),
        "blood_blade": (2.8, "vampirism", 0),
        "frost_sword": (2.4, "slowness", 2),
        "thunder_hammer": (3.2, "weakness", 2),
        "assassin_dagger": (1.8, "speed", 2),
    }
    ARMOR_STATS = {
        "scout": (0.03, 0.04),
        "guard": (0.04, 0.05),
        "knight": (0.05, 0.06),
        "raider": (0.06, 0.07),
        "dragon": (0.07, 0.08),
    }

    @staticmethod
    def _gear_id_from_stack(stack: ItemStack | None) -> str:
        if stack is None:
            return ""
        try:
            lore = stack.item_meta.lore or []
            for line in lore:
                if line.startswith("§8NEXORA_GEAR:"):
                    return line.split(":", 1)[1].strip()
        except (AttributeError, RuntimeError):
            return ""
        return ""

    def _apply_effect(self, target: Player, effect: str, seconds: int) -> None:
        if effect == "fire":
            # Bedrock's /damage fire cause gives the original short burning-style bonus hit.
            self.server.dispatch_command(self.server.command_sender, f'damage "{target.name}" 1 fire')
            return
        self.server.dispatch_command(
            self.server.command_sender,
            f'effect "{target.name}" {effect} {max(1, seconds)} 0 true',
        )

    @event_handler
    def on_actor_damage(self, event: ActorDamageEvent) -> None:
        target = event.actor
        if isinstance(target, Player):
            armor_ids = [
                self._gear_id_from_stack(target.inventory.helmet),
                self._gear_id_from_stack(target.inventory.chestplate),
                self._gear_id_from_stack(target.inventory.leggings),
                self._gear_id_from_stack(target.inventory.boots),
            ]
            pieces = [gear_id for gear_id in armor_ids if gear_id in self.ARMOR_STATS]
            if pieces:
                counts: dict[str, int] = {}
                for gear_id in pieces:
                    counts[gear_id] = counts.get(gear_id, 0) + 1
                reduction = sum(self.ARMOR_STATS[gear_id][0] for gear_id in pieces)
                for gear_id, count in counts.items():
                    if count == 4:
                        reduction += self.ARMOR_STATS[gear_id][1]
                event.damage = max(0.0, event.damage * (1.0 - min(0.60, reduction)))

        attacker = event.damage_source.actor
        if not isinstance(attacker, Player):
            attacker = event.damage_source.damaging_actor
        if not isinstance(attacker, Player):
            return
        gear_id = self._gear_id_from_stack(attacker.inventory.item_in_main_hand)
        stats = self.WEAPON_STATS.get(gear_id)
        if not stats:
            return
        bonus, effect, seconds = stats
        event.damage = min(1000.0, event.damage + bonus)
        if effect == "vampirism":
            heal = max(1, round(event.damage * 0.08))
            attacker.health = min(attacker.max_health, attacker.health + heal)
            attacker.send_message(f"{self.PREFIX}§aВампиризм: +{heal} HP")
        elif effect == "speed":
            self._apply_effect(attacker, "speed", seconds)
        elif isinstance(target, Player):
            self._apply_effect(target, effect, seconds)

    def _rank_label(self, player: Player) -> str:
        try:
            core = self._core_plugin()
            if core:
                staff = core._staff_rank(player)
                if staff in core.STAFF_RANKS:
                    return f"§c{core.STAFF_RANKS[staff]}"
                donate = core._donate_rank(player)
                if donate in core.DONATE_RANKS:
                    return f"§d{core.DONATE_RANKS[donate]['label']}"
        except Exception:
            pass
        return "§7Игрок"

    def _rank_prefix(self, player: Player) -> str:
        custom = ""
        try:
            core = self._core_plugin()
            if core:
                custom = core.get_prefix(str(player.unique_id))
        except Exception:
            custom = ""
        extra = f"{custom} " if custom else ""
        return f"{extra}§8[{self._rank_label(player)}§8] "

    def _clan_tag(self, player: Player) -> str:
        clan_id = self._clan_id(self._uuid(player))
        if not clan_id:
            return ""
        clan_name = self._clan_color_text(clan, str(clan.get("name", clan_id)))
        return f"§8[§r{clan_name}§8] "

    def _refresh_player_display(self, player: Player) -> None:
        player.name_tag = f"{self._rank_prefix(player)}{self._clan_tag(player)}§f{player.name}"

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        player = event.player
        player_id = self._uuid(player)
        economy = self.stores["economy"].data
        economy.setdefault("_names", {})[player_id] = player.name
        economy.setdefault(player_id, int(self.config.get("economy", {}).get("start_balance", 100)))
        self._save("economy")
        clan_names = self._clan_data().setdefault("names", {})
        if clan_names.get(player_id) != player.name:
            clan_names[player_id] = player.name
            self._save("clans")
        name_key = player.name.casefold()
        record = self.stores["moderation"].data.setdefault("bans", {}).get(name_key)
        if record:
            expires = float(record.get("expires", 0))
            if expires == 0 or expires > time.time():
                player.kick(f"§cДоступ на сервер закрыт\n§7Причина: §f{record.get('reason', 'Блокировка')}")
                return
            self.stores["moderation"].data["bans"].pop(name_key, None)
            self._save("moderation")

        event.join_message = f"§8[§a+§8] {self._rank_label(player)} §f{player.name}"
        self._refresh_player_display(player)
        kit_data = self.stores["kits"].data.setdefault(player_id, {})
        first_join = "start" not in kit_data
        if first_join and self.config.get("start-kit-on-first-join", True):
            start_kit = self.config.get("kits", {}).get("start", {})
            def give_first_join_kit() -> None:
                if self._online(player.name) is None:
                    return
                spawn = self._location_from_data(self.stores["warps"].data.get("spawn", {}))
                if spawn is not None:
                    player.teleport(spawn)
                if self._give_items(player, list(start_kit.get("items", []))):
                    self.stores["kits"].data.setdefault(player_id, {})["start"] = time.time()
                    self._save("kits")
                    player.send_message(f"{self.PREFIX}§aТы получил стартовый набор!")
            self.server.scheduler.run_task(self, give_first_join_kit, delay=20)

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        player = event.player
        event.quit_message = f"§8[§c-§8] {self._rank_label(player)} §f{player.name}"

    @event_handler
    def on_player_chat(self, event: PlayerChatEvent) -> None:
        player = event.player
        record = self.stores["moderation"].data.setdefault("mutes", {}).get(player.name.casefold())
        if record:
            expires = float(record.get("expires", 0))
            if expires == 0 or expires > time.time():
                event.is_cancelled = True
                player.send_message(f"{self.PREFIX}§cТы не можешь писать в чат. Причина: §f{record.get('reason', 'Мут')}")
                return
            self.stores["moderation"].data["mutes"].pop(player.name.casefold(), None)
            self._save("moderation")
        if self.config.get("chat", {}).get("enabled", True):
            event.message = self._clean(event.message)
            template = self.config.get("chat", {}).get(
                "format", "§8[§r{prefix}§8] {clan} §f{name}§7: §f{message}"
            )
            event.format = (
                str(template)
                .replace("{prefix}", self._rank_label(player))
                .replace("{clan}", self._clan_tag(player))
                .replace("{name}", "{0}")
                .replace("{message}", "{1}")
            )
