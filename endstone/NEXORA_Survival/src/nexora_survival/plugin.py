from __future__ import annotations

import json
import re
import time
from pathlib import Path
from typing import Any
from uuid import UUID

from endstone import Player
from endstone.level import Location
from endstone.command import Command, CommandSender
from endstone.event import PlayerChatEvent, PlayerJoinEvent, event_handler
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
        "balance": {"description": "Показать баланс.", "usages": ["/balance [player: target]"], "aliases": ["bal", "money"]},
        "pay": {"description": "Перевести монеты игроку.", "usages": ["/pay <player: target> <amount: int>"]},
        "baltop": {"description": "Топ богатых игроков.", "usages": ["/baltop"]},
        "eco": {"description": "Управление балансом.", "usages": ["/eco <give|take|set> <player: target> <amount: int>"], "permissions": ["nexora.survival.admin"]},
        "sell": {"description": "Продать предметы из руки.", "usages": ["/sell [all]"]},
        "sethome": {"description": "Сохранить дом.", "usages": ["/sethome [name: string]"]},
        "home": {"description": "Телепортироваться домой.", "usages": ["/home [name: string]"]},
        "homes": {"description": "Список домов.", "usages": ["/homes"]},
        "delhome": {"description": "Удалить дом.", "usages": ["/delhome <name: string>"]},
        "spawn": {"description": "Телепортироваться на спавн.", "usages": ["/spawn"]},
        "setspawn": {"description": "Установить спавн.", "usages": ["/setspawn"], "permissions": ["nexora.survival.admin"]},
        "warp": {"description": "Открыть список варпов или перейти к варпу.", "usages": ["/warp [name: string]"]},
        "setwarp": {"description": "Создать варп.", "usages": ["/setwarp <name: string>"], "permissions": ["nexora.survival.admin"]},
        "delwarp": {"description": "Удалить варп.", "usages": ["/delwarp <name: string>"], "permissions": ["nexora.survival.admin"]},
        "tpa": {"description": "Запросить телепортацию к игроку.", "usages": ["/tpa <player: target>"]},
        "tpaccept": {"description": "Принять запрос телепортации.", "usages": ["/tpaccept"]},
        "tpdeny": {"description": "Отклонить запрос телепортации.", "usages": ["/tpdeny"]},
        "kit": {"description": "Открыть список наборов.", "usages": ["/kit [name: string]"]},
        "report": {"description": "Отправить жалобу.", "usages": ["/report <player: string> <reason: message>"]},
        "reports": {"description": "Просмотр жалоб.", "usages": ["/reports"], "permissions": ["nexora.survival.staff"]},
        "kick": {"description": "Кикнуть игрока.", "usages": ["/kick <player: target> <reason: message>"], "permissions": ["nexora.survival.staff"]},
        "ban": {"description": "Заблокировать игрока.", "usages": ["/ban <player: string> [duration: string] <reason: message>"], "permissions": ["nexora.survival.staff"]},
        "mute": {"description": "Выдать мут.", "usages": ["/mute <player: string> [duration: string] <reason: message>"], "permissions": ["nexora.survival.staff"]},
        "unban": {"description": "Снять бан.", "usages": ["/unban <player: string>"], "permissions": ["nexora.survival.staff"]},
        "unmute": {"description": "Снять мут.", "usages": ["/unmute <player: string>"], "permissions": ["nexora.survival.staff"]},
    }
    permissions = {
        "nexora.survival.admin": {"description": "Полное управление NEXORA Survival.", "default": "op"},
        "nexora.survival.staff": {"description": "Модерация и просмотр жалоб.", "default": "op"},
    }

    PREFIX = "§6✦ NEXORA §8» "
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
        86: "minecraft:pumpkin", 87: "minecraft:netherrack", 103: "minecraft:melon",
        121: "minecraft:end_stone", 257: "minecraft:iron_pickaxe",
        258: "minecraft:iron_axe", 261: "minecraft:bow", 262: "minecraft:arrow",
        263: "minecraft:coal", 264: "minecraft:diamond", 265: "minecraft:iron_ingot",
        266: "minecraft:gold_ingot", 272: "minecraft:stone_sword",
        273: "minecraft:stone_shovel", 274: "minecraft:stone_pickaxe",
        275: "minecraft:stone_axe", 287: "minecraft:string", 288: "minecraft:feather",
        289: "minecraft:gunpowder", 295: "minecraft:wheat_seeds", 296: "minecraft:wheat",
        297: "minecraft:bread", 298: "minecraft:leather_helmet",
        299: "minecraft:leather_chestplate", 300: "minecraft:leather_leggings",
        301: "minecraft:leather_boots", 320: "minecraft:cooked_porkchop",
        322: "minecraft:golden_apple", 325: "minecraft:bucket", 331: "minecraft:redstone",
        334: "minecraft:leather", 338: "minecraft:sugar_cane", 341: "minecraft:slime_ball",
        346: "minecraft:fishing_rod", 349: "minecraft:raw_fish", 350: "minecraft:cooked_fish",
        351: "minecraft:bone_meal", 352: "minecraft:bone", 359: "minecraft:shears",
        360: "minecraft:melon_slice", 361: "minecraft:pumpkin_seeds",
        362: "minecraft:melon_seeds", 363: "minecraft:beef", 364: "minecraft:cooked_beef",
        367: "minecraft:rotten_flesh", 375: "minecraft:spider_eye",
        388: "minecraft:emerald", 391: "minecraft:carrot", 392: "minecraft:potato",
        393: "minecraft:baked_potato", 400: "minecraft:pumpkin_pie",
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
        }
        self.tpa_requests: dict[str, tuple[str, float]] = {}
        self.last_teleport: dict[str, float] = {}
        self.report_cooldowns: dict[str, float] = {}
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

    def _is_admin(self, sender: CommandSender) -> bool:
        return sender.is_op or sender.has_permission("nexora.survival.admin")

    def _is_staff(self, sender: CommandSender) -> bool:
        return self._is_admin(sender) or sender.has_permission("nexora.survival.staff")

    def _online(self, name: str) -> Player | None:
        wanted = name.casefold()
        return next((p for p in self.server.online_players if p.name.casefold() == wanted), None)

    def _money(self, amount: int) -> str:
        return f"§e{amount:,} §6{self.config.get('economy', {}).get('currency', 'монет')}".replace(",", " ")

    def _balance(self, player_id: str) -> int:
        return int(self.stores["economy"].data.get(player_id, self.config.get("economy", {}).get("start_balance", 100)))

    def _set_balance(self, player_id: str, amount: int) -> None:
        self.stores["economy"].data[player_id] = max(0, min(self.MAX_AMOUNT, amount))
        self._save("economy")

    def _player_data(self, player: Player) -> dict[str, Any]:
        return self.stores["homes"].data.setdefault(self._uuid(player), {})

    def _donate_rank(self, player: Player) -> str:
        try:
            core = self.server.plugin_manager.get_plugin("nexora_core")
            data = getattr(core, "players", {}).get(self._uuid(player), {}) if core else {}
            return str(data.get("donate_rank", ""))
        except Exception:
            return ""

    def _homes_limit(self, player: Player) -> int:
        return self.HOME_LIMITS.get(self._donate_rank(player), 1)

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
        level = self.server.get_level(str(data.get("world", "")))
        if level is None:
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
        if name in {"balance", "pay", "baltop", "eco", "sell"}:
            return self._economy_command(sender, name, args)
        if name in {"sethome", "home", "homes", "delhome", "spawn", "setspawn", "warp", "setwarp", "delwarp", "tpa", "tpaccept", "tpdeny"}:
            return self._teleport_command(sender, name, args)
        if name == "kit":
            return self._kit_command(sender, args)
        if name in {"report", "reports"}:
            return self._report_command(sender, name, args)
        if name in {"kick", "ban", "mute", "unban", "unmute"}:
            return self._moderation_command(sender, name, args)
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
        if name == "sell":
            if not isinstance(sender, Player):
                return True
            held = sender.inventory.item_in_main_hand
            if held is None:
                sender.send_message(f"{self.PREFIX}§cВозьми предмет в руку.")
                return True
            legacy_id = next((key for key, value in self.LEGACY_ITEMS.items() if value == held.type.id), None)
            prices = self.config.get("economy", {}).get("sell_prices", {})
            price = int(prices.get(str(legacy_id), 0)) if legacy_id is not None else 0
            if price <= 0:
                sender.send_message(f"{self.PREFIX}§cЭтот предмет нельзя продать.")
                return True
            count = held.amount
            sender.inventory.set_item(sender.inventory.held_item_slot, None)
            self._set_balance(self._uuid(sender), self._balance(self._uuid(sender)) + price * count)
            sender.send_message(f"{self.PREFIX}§aПродано {count} шт. за {self._money(price * count)}")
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
            key = self._clean(args[0]).lower() if args else (next(iter(homes), ""))
            destination = self._location_from_data(homes.get(key, {})) if key else None
            if destination is None:
                player.send_message(f"{self.PREFIX}§cДом не найден. Используй /homes.")
            else:
                self._teleport(player, destination, f"дом {key}")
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
            key = self._clean(args[0]).lower() if args else ""
            if not key:
                player.send_message(f"{self.PREFIX}§7Варпы: §f{', '.join(warps) if warps else 'нет'}")
            else:
                destination = self._location_from_data(warps.get(key, {}))
                if destination is None:
                    player.send_message(f"{self.PREFIX}§cВарп не найден.")
                else:
                    self._teleport(player, destination, f"варп {key}")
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
        allowed = ["start", "daily"]
        if self._donate_rank(sender):
            allowed.append("vip")
        if not args:
            sender.send_message(f"{self.PREFIX}§7Доступные наборы: §f{', '.join(k for k in allowed if k in kits)}")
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
        last = self.report_cooldowns.get(player_id, 0)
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
        self._save("reports")
        self.server.broadcast_message(f"{self.PREFIX}§cНовая жалоба #{report_id} §8| §f{args[0]} §8| §7от §f{sender.name} §8— §7/reports",
                                      "nexora.survival.staff")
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
        if name == "kick":
            target = self._online(target_name)
            if target is None:
                sender.send_message(f"{self.PREFIX}§cИгрок не найден.")
                return True
            reason = " ".join(args[1:]) or "Нарушение правил"
            target.kick(f"§cВы исключены с сервера NEXORA\n§7Причина: §f{reason}")
            sender.send_message(f"{self.PREFIX}§aИгрок {target_name} кикнут.")
            return True
        if name in {"unban", "unmute"}:
            bucket = "bans" if name == "unban" else "mutes"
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
        bucket = "bans" if name == "ban" else "mutes"
        self.stores["moderation"].data.setdefault(bucket, {})[target_name.casefold()] = {
            "reason": reason, "expires": expires, "by": sender.name if isinstance(sender, Player) else "Console"
        }
        self._save("moderation")
        target = self._online(target_name)
        if target:
            if name == "ban":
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

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        player = event.player
        economy = self.stores["economy"].data
        economy.setdefault("_names", {})[self._uuid(player)] = player.name
        economy.setdefault(self._uuid(player), int(self.config.get("economy", {}).get("start_balance", 100)))
        self._save("economy")
        name_key = player.name.casefold()
        record = self.stores["moderation"].data.setdefault("bans", {}).get(name_key)
        if record:
            expires = float(record.get("expires", 0))
            if expires == 0 or expires > time.time():
                player.kick(f"§cДоступ на сервер закрыт\n§7Причина: §f{record.get('reason', 'Блокировка')}")
            else:
                self.stores["moderation"].data["bans"].pop(name_key, None)
                self._save("moderation")

    @event_handler
    def on_player_chat(self, event: PlayerChatEvent) -> None:
        player = event.player
        record = self.stores["moderation"].data.setdefault("mutes", {}).get(player.name.casefold())
        if not record:
            return
        expires = float(record.get("expires", 0))
        if expires and expires <= time.time():
            self.stores["moderation"].data["mutes"].pop(player.name.casefold(), None)
            self._save("moderation")
            return
        event.is_cancelled = True
        player.send_message(f"{self.PREFIX}§cТы не можешь писать в чат. Причина: §f{record.get('reason', 'Мут')}")
