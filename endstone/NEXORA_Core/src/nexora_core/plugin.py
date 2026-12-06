import json
import re
from pathlib import Path
from typing import Any
from uuid import UUID

import yaml

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import PlayerChatEvent, event_handler
from endstone.form import ActionForm
from endstone.plugin import Plugin


class NEXORACore(Plugin):
    """First Endstone-native port of NEXORA's rank and chat foundation."""

    api_version = "0.11"
    commands = {
        "nexora": {
            "description": "Информация о системах NEXORA.",
            "usages": ["/nexora"],
            "permissions": ["nexora.core.use"],
        },
        "adminrank": {
            "description": "Выдать или снять административный ранг.",
            "usages": ["/adminrank <player: str> <rank: str>"],
            "permissions": ["nexora.adminranks.manage"],
        },
        "donaterank": {
            "description": "Выдать или снять донат-привилегию.",
            "usages": ["/donaterank <player: str> <rank: str>"],
            "permissions": ["nexora.donate.manage"],
        },
        "donate": {
            "description": "Открыть каталог привилегий NEXORA.",
            "usages": ["/donate"],
            "aliases": ["донат", "привилегии"],
            "permissions": ["nexora.donate.view"],
        },
        "prefix": {
            "description": "Установить или снять дополнительный префикс игрока.",
            "usages": ["/prefix <set|remove|list> [player: str] [prefix: message]"],
            "permissions": ["nexora.prefix.manage"],
        },
        "nexcoins": {
            "description": "Посмотреть баланс премиальной валюты NEXCoins.",
            "usages": ["/nexcoins [player: str]"],
            "permissions": ["nexora.nexcoins.use"],
        },
        "nexcoin": {
            "description": "Управление премиальной валютой NEXCoins.",
            "usages": ["/nexcoin <give|take|set> <player: str> <amount: int>"],
            "permissions": ["nexora.nexcoins.manage"],
        },
    }
    permissions = {
        "nexora.core.use": {
            "description": "Просмотр информации о NEXORA Core.",
            "default": True,
        },
        "nexora.adminranks.manage": {
            "description": "Управление административными рангами.",
            "default": True,
        },
        "nexora.donate.manage": {
            "description": "Управление донат-привилегиями.",
            "default": "op",
        },
        "nexora.donate.view": {
            "description": "Просмотр каталога донат-привилегий.",
            "default": True,
        },
        "nexora.prefix.manage": {
            "description": "Управление дополнительными префиксами игроков.",
            "default": "op",
        },
        "nexora.nexcoins.use": {
            "description": "Просмотр баланса NEXCoins.",
            "default": True,
        },
        "nexora.nexcoins.manage": {
            "description": "Выдача, снятие и установка NEXCoins.",
            "default": "op",
        },
    }

    STAFF_RANKS = {
        "junior_helper": "МЛАДШИЙ ХЕЛПЕР",
        "helper": "ХЕЛПЕР",
        "senior_helper": "СТАРШИЙ ХЕЛПЕР",
        "junior_moder": "МЛАДШИЙ МОДЕРАТОР",
        "moder": "МОДЕРАТОР",
        "senior_moder": "СТАРШИЙ МОДЕРАТОР",
        "admin": "АДМИНИСТРАТОР",
        "staff": "ГЛАВНЫЙ АДМИНИСТРАТОР",
    }
    STAFF_ALIASES = {
        "мл_хелпер": "junior_helper",
        "младший_хелпер": "junior_helper",
        "ст_хелпер": "senior_helper",
        "старший_хелпер": "senior_helper",
        "мл_модер": "junior_moder",
        "младший_модер": "junior_moder",
        "модер": "moder",
        "ст_модер": "senior_moder",
        "старший_модер": "senior_moder",
        "главный_админ": "staff",
        "chief_admin": "staff",
        "chiefadmin": "staff",
        "main_admin": "staff",
    }
    # Старые внутренние ID оставлены для совместимости с уже сохранёнными данными.
    DONATE_RANKS = {
        "aurvex": {"label": "ИСКРА", "homes": 4, "description": "Стартовая привилегия с дополнительными удобствами."},
        "zyreth": {"label": "РУБИН", "homes": 5, "description": "Расширенные возможности и больше комфорта."},
        "veloria": {"label": "САПФИР", "homes": 6, "description": "Повышенные лимиты и дополнительные преимущества."},
        "kryon": {"label": "АМЕТИСТ", "homes": 7, "description": "Привилегия для активных игроков."},
        "nymeris": {"label": "ИЗУМРУД", "homes": 8, "description": "Особый статус и расширенные возможности."},
        "solvex": {"label": "ОБСИДИАН", "homes": 10, "description": "Высокий статус с увеличенными лимитами."},
        "eclyra": {"label": "ТИТАН", "homes": 12, "description": "Премиальный статус проекта."},
        "nexorion": {"label": "БЕССМЕРТНЫЙ", "homes": 16, "description": "Высшая донат-привилегия NEXORA."},
    }
    DONATE_ALIASES = {
        "iskra": "aurvex", "искра": "aurvex",
        "ruby": "zyreth", "рубин": "zyreth",
        "sapphire": "veloria", "сапфир": "veloria",
        "amethyst": "kryon", "аметист": "kryon",
        "emerald": "nymeris", "изумруд": "nymeris",
        "obsidian": "solvex", "обсидиан": "solvex",
        "titan": "eclyra", "титан": "eclyra",
        "immortal": "nexorion", "бессмертный": "nexorion",
    }
    LEGACY_DONATE_IDS = {
        "nova": "aurvex", "pulse": "zyreth", "vortex": "veloria", "eclipse": "kryon",
        "astral": "nymeris", "phantom": "solvex", "sovereign": "eclyra", "infinity": "nexorion",
    }
    STAFF_HOME_LIMITS = {
        "junior_helper": 3, "helper": 3, "senior_helper": 3,
        "junior_moder": 3, "moder": 10, "senior_moder": 10, "admin": 20, "staff": 20,
    }
    STAFF_KITS = {
        "junior_helper": {"start", "daily"}, "helper": {"start", "daily"},
        "senior_helper": {"start", "daily"}, "junior_moder": {"start", "daily"},
        "moder": {"start", "daily", "vip"}, "senior_moder": {"start", "daily", "vip"},
        "admin": {"start", "daily", "vip"}, "staff": {"start", "daily", "vip"},
    }

    def on_enable(self) -> None:
        self.data_folder.mkdir(parents=True, exist_ok=True)
        self.data_file = self.data_folder / "players.json"
        self.players: dict[str, dict[str, str]] = {}
        if self.data_file.exists():
            try:
                loaded = json.loads(self.data_file.read_text(encoding="utf-8"))
                if not isinstance(loaded, dict):
                    raise ValueError("players.json должен содержать JSON-объект")
                self.players = loaded
            except (OSError, json.JSONDecodeError, ValueError) as exc:
                self.logger.error(f"Не удалось загрузить {self.data_file}: {exc}")
                raise RuntimeError("NEXORA_Core остановлен, чтобы не перезаписать повреждённые данные игроков.") from exc

        self._import_legacy_rank_data()
        self._import_legacy_prefix_data()
        self._import_legacy_nexcoins()
        self._canonicalize_existing_ranks()
        self.register_events(self)
        self.logger.info("NEXORA_Core 0.1.0 включён: ранги, донат-каталог и формат чата.")

    def on_disable(self) -> None:
        if hasattr(self, "players"):
            self._save()

    def _save(self) -> None:
        self.data_folder.mkdir(parents=True, exist_ok=True)
        temporary = self.data_file.with_suffix(".json.tmp")
        temporary.write_text(
            json.dumps(self.players, ensure_ascii=False, indent=2, sort_keys=True),
            encoding="utf-8",
        )
        temporary.replace(self.data_file)

    def _import_legacy_rank_data(self) -> None:
        """Import old Nukkit rank maps without overwriting existing Endstone assignments."""
        plugin_root = self.data_folder.parent
        sources = (
            (plugin_root / "NEXORA_AdminRanks" / "ranks.yml", "staff_rank"),
            (plugin_root / "NEXORA_Donate" / "ranks.yml", "donate_rank"),
        )
        imported = 0
        for source, field in sources:
            if not source.is_file():
                continue
            try:
                payload = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
                records = payload.get("players", {}) if isinstance(payload, dict) else {}
                if not isinstance(records, dict):
                    raise ValueError("секция players должна быть YAML-объектом")
                imported += self._merge_legacy_rank_records(self.players, records, field, source.name, self.logger)
            except (OSError, UnicodeError, yaml.YAMLError, ValueError) as exc:
                self.logger.warning(f"Не удалось импортировать {source.name}: {exc}. Исходный файл оставлен без изменений.")
        if imported:
            self._save()
            self.logger.info(f"Импортировано старых назначений рангов: {imported}. YAML-файлы не изменялись.")

    def _import_legacy_nexcoins(self) -> None:
        """Merge the old Donate NexCoins wallet into Core player records."""
        source = self.data_folder.parent / "NEXORA_Donate" / "nexcoins.yml"
        if not source.is_file():
            return
        try:
            payload = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
            balances = payload.get("balances", {}) if isinstance(payload, dict) else {}
            names = payload.get("names", {}) if isinstance(payload, dict) else {}
            if not isinstance(balances, dict):
                raise ValueError("секция balances должна быть YAML-объектом")
            imported = self._merge_legacy_nexcoin_records(self.players, balances, names)
            if imported:
                self._save()
                self.logger.info(f"Импортировано старых балансов NEXCoins: {imported}. Исходный YAML не изменён.")
        except (OSError, UnicodeError, yaml.YAMLError, ValueError) as exc:
            self.logger.warning(f"Не удалось импортировать NEXORA_Donate/nexcoins.yml: {exc}. Исходный файл оставлен без изменений.")

    @classmethod
    def _merge_legacy_nexcoin_records(
        cls, players: dict[str, dict[str, str]], balances: dict[str, Any],
        names: dict[str, Any] | None = None,
    ) -> int:
        imported = 0
        for raw_uuid, raw_balance in balances.items():
            try:
                player_id = str(UUID(str(raw_uuid).strip()))
                balance = int(raw_balance)
            except (ValueError, TypeError, AttributeError):
                continue
            if balance < 0:
                continue
            record = players.setdefault(player_id, {})
            if "nexcoins" not in record:
                record["nexcoins"] = str(balance)
                imported += 1
            if isinstance(names, dict) and isinstance(names.get(raw_uuid), str):
                record.setdefault("last_name", names[raw_uuid])
        return imported

    @staticmethod
    def _sanitize_prefix(raw_prefix: str) -> str | None:
        value = raw_prefix.strip().replace("&", "§").replace("\\n", " ").replace("\\r", " ")
        value = value.replace("\n", " ").replace("\r", " ")
        visible = re.sub(r"(?i)§[0-9a-fk-or]", "", value)
        return value if visible.strip() and len(visible) <= 20 else None

    def _import_legacy_prefix_data(self) -> None:
        """Merge the old NEXORA_Prefix players.yml into Core without overwriting JSON values."""
        source = self.data_folder.parent / "NEXORA_Prefix" / "players.yml"
        if not source.is_file():
            return
        try:
            payload = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
            records = payload.get("players", {}) if isinstance(payload, dict) else {}
            if not isinstance(records, dict):
                raise ValueError("секция players должна быть YAML-объектом")
            imported = 0
            for raw_uuid, record in records.items():
                try:
                    player_id = str(UUID(str(raw_uuid).strip()))
                except (ValueError, TypeError, AttributeError):
                    self.logger.warning(f"Пропущен некорректный UUID {raw_uuid!r} в players.yml.")
                    continue
                if not isinstance(record, dict) or not isinstance(record.get("prefix"), str):
                    continue
                prefix = self._sanitize_prefix(record["prefix"])
                if prefix is None:
                    continue
                current = self.players.setdefault(player_id, {})
                if not current.get("custom_prefix"):
                    current["custom_prefix"] = prefix
                    if isinstance(record.get("name"), str):
                        current.setdefault("last_name", record["name"])
                    imported += 1
            if imported:
                self._save()
                self.logger.info(f"Импортировано дополнительных префиксов: {imported}. Исходный YAML не изменён.")
        except (OSError, UnicodeError, yaml.YAMLError, ValueError) as exc:
            self.logger.warning(f"Не удалось импортировать NEXORA_Prefix/players.yml: {exc}. Исходный файл оставлен без изменений.")

    @classmethod
    def _resolve_legacy_rank(cls, field: str, raw_rank: Any) -> str | None:
        if not isinstance(raw_rank, (str, int)) or isinstance(raw_rank, bool):
            return None
        rank = cls._normalize(str(raw_rank))
        if field == "donate_rank":
            rank = cls.LEGACY_DONATE_IDS.get(rank, cls.DONATE_ALIASES.get(rank, rank))
            return rank if rank in cls.DONATE_RANKS else None
        if field == "staff_rank":
            rank = cls.STAFF_ALIASES.get(rank, rank)
            return rank if rank in cls.STAFF_RANKS else None
        return None

    @classmethod
    def _merge_legacy_rank_records(
        cls, players: dict[str, dict[str, str]], records: dict[str, Any],
        field: str, source_name: str = "ranks.yml", logger: Any = None,
    ) -> int:
        imported = 0
        for raw_uuid, raw_rank in records.items():
            try:
                player_id = str(UUID(str(raw_uuid).strip()))
            except (ValueError, TypeError, AttributeError):
                if logger:
                    logger.warning(f"Пропущен некорректный UUID {raw_uuid!r} в {source_name}.")
                continue
            rank = cls._resolve_legacy_rank(field, raw_rank)
            if rank is None:
                if logger:
                    logger.warning(f"Пропущен неизвестный ранг {raw_rank!r} в {source_name}.")
                continue
            current = players.setdefault(player_id, {})
            if not current.get(field):
                current[field] = rank
                imported += 1
        return imported

    def _canonicalize_existing_ranks(self) -> None:
        changed = False
        for record in self.players.values():
            if not isinstance(record, dict):
                continue
            staff = self._normalize(str(record.get("staff_rank", "")))
            staff = self.STAFF_ALIASES.get(staff, staff)
            if staff in self.STAFF_RANKS and record.get("staff_rank") != staff:
                record["staff_rank"] = staff
                changed = True
            donate = self._normalize(str(record.get("donate_rank", "")))
            donate = self.LEGACY_DONATE_IDS.get(donate, self.DONATE_ALIASES.get(donate, donate))
            if donate in self.DONATE_RANKS and record.get("donate_rank") != donate:
                record["donate_rank"] = donate
                changed = True
        if changed:
            self._save()

    @staticmethod
    def _key(player: Player) -> str:
        return str(player.unique_id)

    def _player_data(self, player: Player) -> dict[str, str]:
        return self.players.setdefault(self._key(player), {})

    @staticmethod
    def _normalize(value: str) -> str:
        return value.strip().lower().replace("-", "_").replace(" ", "_")

    @classmethod
    def _resolve_donate_rank(cls, value: str) -> str | None:
        normalized = cls._normalize(value)
        # Internal storage IDs must never be accepted as player-facing grant names.
        if normalized in cls.DONATE_RANKS:
            return None
        resolved = cls.DONATE_ALIASES.get(normalized, normalized)
        return resolved if resolved in cls.DONATE_RANKS else None

    def _staff_rank(self, player: Player) -> str:
        return self._player_data(player).get("staff_rank", "")

    def _donate_rank(self, player: Player) -> str:
        rank = self._normalize(self._player_data(player).get("donate_rank", ""))
        return self.LEGACY_DONATE_IDS.get(rank, self.DONATE_ALIASES.get(rank, rank))

    def get_homes_limit(self, player: Player) -> int:
        """Public rank bridge used by NEXORA_Survival."""
        staff = self._staff_rank(player)
        if staff in self.STAFF_HOME_LIMITS:
            return self.STAFF_HOME_LIMITS[staff]
        donate = self._donate_rank(player)
        if donate in self.DONATE_RANKS:
            return int(self.DONATE_RANKS[donate]["homes"])
        return 1

    def has_kit(self, player: Player, kit: str) -> bool:
        """Public rank bridge used by NEXORA_Survival."""
        staff = self._staff_rank(player)
        if staff in self.STAFF_KITS:
            return kit in self.STAFF_KITS[staff]
        return bool(self._donate_rank(player)) and kit in {"start", "daily", "vip"}

    def get_prefix(self, player_id: Any) -> str:
        """Public custom-prefix bridge for chat, name tags and the NEXORA HUD."""
        try:
            key = str(UUID(str(player_id)))
        except (ValueError, TypeError, AttributeError):
            return ""
        record = self.players.get(key, {})
        value = record.get("custom_prefix", "") if isinstance(record, dict) else ""
        return value if isinstance(value, str) else ""

    def _rank_prefix(self, player: Player) -> str:
        custom = self.get_prefix(player.unique_id)
        extra = f"{custom} " if custom else ""
        staff = self._staff_rank(player)
        if staff in self.STAFF_RANKS:
            return extra + f"§8[§c{self.STAFF_RANKS[staff]}§8] §r"
        donate = self._donate_rank(player)
        if donate in self.DONATE_RANKS:
            return extra + f"§8[§d{self.DONATE_RANKS[donate]['label']}§8] §r"
        return extra + "§7"

    @event_handler
    def on_player_chat(self, event: PlayerChatEvent) -> None:
        prefix = self._rank_prefix(event.player)
        event.format = f"{prefix}{{0}} §8» §f{{1}}"

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        name = command.name.lower()

        if name == "nexora":
            sender.send_message("§d✦ §l§fNEXORA §r§8» §7Core §f0.1.0")
            sender.send_message("§7Системы: §aадмин-ранги§7, §aдонат-ранги§7, §aчат.")
            sender.send_message("§7Команды: §f/adminrank§7, §f/donaterank§7, §f/donate")
            return True

        if name == "donate":
            if not isinstance(sender, Player):
                sender.send_message("Каталог привилегий доступен только в игре.")
                return True
            self._open_donate_catalog(sender)
            return True

        if name == "adminrank":
            return self._handle_rank_command(sender, args, "staff_rank", self.STAFF_RANKS, self.STAFF_ALIASES, "административный ранг")

        if name == "donaterank":
            labels = {key: value["label"] for key, value in self.DONATE_RANKS.items()}
            return self._handle_rank_command(sender, args, "donate_rank", labels, self.DONATE_ALIASES, "донат-привилегию")

        if name == "prefix":
            return self._handle_prefix_command(sender, args)

        if name == "nexcoins":
            return self._handle_nexcoins_view(sender, args)

        if name == "nexcoin":
            return self._handle_nexcoin_admin(sender, args)

        return False

    def get_nexcoins(self, player_id: Any) -> int:
        """Public wallet bridge for Scoreboard, Cases and other NEXORA modules."""
        if isinstance(player_id, Player):
            player_id = player_id.unique_id
        try:
            key = str(UUID(str(player_id)))
        except (ValueError, TypeError, AttributeError):
            return 0
        record = self.players.get(key, {})
        try:
            return max(0, int(record.get("nexcoins", 0))) if isinstance(record, dict) else 0
        except (ValueError, TypeError):
            return 0

    def deposit_nexcoins(self, player_id: Any, amount: int) -> bool:
        if isinstance(player_id, Player):
            player_id = player_id.unique_id
        try:
            key = str(UUID(str(player_id)))
            amount = int(amount)
        except (ValueError, TypeError, AttributeError):
            return False
        if amount <= 0 or amount > 1_000_000_000:
            return False
        current = self.get_nexcoins(key)
        if current + amount > 1_000_000_000:
            return False
        self.players.setdefault(key, {})["nexcoins"] = str(current + amount)
        self._save()
        return True

    def withdraw_nexcoins(self, player_id: Any, amount: int) -> bool:
        if isinstance(player_id, Player):
            player_id = player_id.unique_id
        try:
            key = str(UUID(str(player_id)))
            amount = int(amount)
        except (ValueError, TypeError, AttributeError):
            return False
        current = self.get_nexcoins(key)
        if amount <= 0 or current < amount:
            return False
        self.players.setdefault(key, {})["nexcoins"] = str(current - amount)
        self._save()
        return True

    def set_nexcoins(self, player_id: Any, amount: int) -> bool:
        if isinstance(player_id, Player):
            player_id = player_id.unique_id
        try:
            key = str(UUID(str(player_id)))
            amount = int(amount)
        except (ValueError, TypeError, AttributeError):
            return False
        if amount < 0 or amount > 1_000_000_000:
            return False
        self.players.setdefault(key, {})["nexcoins"] = str(amount)
        self._save()
        return True

    def _handle_nexcoins_view(self, sender: CommandSender, args: list[str]) -> bool:
        if args:
            target = self.server.get_player(args[0])
            if target is None:
                sender.send_message("§cИгрок должен быть онлайн.")
                return True
        else:
            target = sender if isinstance(sender, Player) else None
            if target is None:
                sender.send_message("§eИспользование: /nexcoins <игрок>")
                return True
        sender.send_message(f"§8[§b✦ §lNEXORA§8] §7Баланс §f{target.name}§7: §b§l{self.get_nexcoins(target)} NEXCoins")
        return True

    def _handle_nexcoin_admin(self, sender: CommandSender, args: list[str]) -> bool:
        if not sender.has_permission("nexora.nexcoins.manage"):
            sender.send_message("§cНедостаточно прав.")
            return True
        if len(args) != 3:
            sender.send_message("§e/nexcoin <give|take|set> <игрок> <количество>")
            return True
        action = args[0].lower()
        target = self.server.get_player(args[1])
        try:
            amount = int(args[2])
        except ValueError:
            amount = -1
        if target is None:
            sender.send_message("§cИгрок должен быть онлайн.")
            return True
        if amount < 0 or amount > 1_000_000_000 or (amount == 0 and action != "set"):
            sender.send_message("§cКоличество должно быть от 1 до 1 000 000 000 (для set можно 0).")
            return True
        if action == "give":
            success = self.deposit_nexcoins(target, amount)
        elif action == "take":
            success = self.withdraw_nexcoins(target, amount)
        elif action == "set":
            success = self.set_nexcoins(target, amount)
        else:
            sender.send_message("§eДействие: give, take или set.")
            return True
        if not success:
            sender.send_message("§cОперация не выполнена: проверь баланс и лимит.")
            return True
        sender.send_message(f"§aБаланс NEXCoins игрока §f{target.name}§a: §b{self.get_nexcoins(target)}")
        target.send_message(f"§8[§b✦ §lNEXORA§8] §7Твой баланс NEXCoins: §b§l{self.get_nexcoins(target)}")
        return True

    def _handle_prefix_command(self, sender: CommandSender, args: list[str]) -> bool:
        if not sender.is_op and not sender.has_permission("nexora.prefix.manage"):
            sender.send_message("§cНедостаточно прав. Управлять префиксами может администрация.")
            return True
        if not args or args[0].lower() in {"help", "помощь"}:
            sender.send_message("§l§6NEXORA §8| §fПРЕФИКСЫ")
            sender.send_message("§e/prefix set <игрок> <префикс> §7— установить")
            sender.send_message("§e/prefix remove <игрок> §7— снять")
            sender.send_message("§e/prefix list §7— список")
            sender.send_message("§7Цвета: &a, &b, &c, &6 и другие.")
            return True
        action = args[0].lower()
        if action in {"list", "список"}:
            entries = []
            for player_id, record in self.players.items():
                if isinstance(record, dict) and record.get("custom_prefix"):
                    entries.append(f"§f{record.get('last_name', player_id)} §8» {record['custom_prefix']}")
            sender.send_message("§l§6NEXORA §8| §fПРЕФИКСЫ")
            if not entries:
                sender.send_message("§7Пока нет установленных префиксов.")
            else:
                for entry in entries[:50]:
                    sender.send_message(entry)
            return True
        if action in {"remove", "reset", "удалить", "снять"}:
            if len(args) < 2:
                sender.send_message("§eИспользование: /prefix remove <игрок>")
                return True
            target = self.server.get_player(args[1])
            if target is None:
                sender.send_message("§cИгрок должен быть онлайн.")
                return True
            self._player_data(target).pop("custom_prefix", None)
            self._save()
            sender.send_message(f"§aДополнительный префикс игрока §f{target.name} §aснят.")
            target.send_message("§eТвой дополнительный префикс был снят.")
            return True
        if action in {"set", "установить"}:
            if len(args) < 3:
                sender.send_message("§eИспользование: /prefix set <игрок> <префикс>")
                return True
            player_name, raw = args[1], " ".join(args[2:])
        elif len(args) >= 2:
            player_name, raw = args[0], " ".join(args[1:])
        else:
            sender.send_message("§eИспользование: /prefix set <игрок> <префикс>")
            return True
        target = self.server.get_player(player_name)
        if target is None:
            sender.send_message("§cИгрок должен быть онлайн.")
            return True
        value = self._sanitize_prefix(raw)
        if value is None:
            sender.send_message("§cПрефикс пустой или слишком длинный. Максимум: 20 символов.")
            return True
        data = self._player_data(target)
        data["custom_prefix"] = value
        data["last_name"] = target.name
        self._save()
        sender.send_message(f"§aПрефикс игрока §f{target.name} §aизменён: {value}")
        target.send_message(f"§aТебе установлен префикс: {value}")
        return True

    def _can_manage_staff_rank(self, sender: CommandSender, new_rank: str, current_rank: str | None) -> bool:
        if sender.is_op:
            return True
        manager_rank = self._staff_rank(sender) if isinstance(sender, Player) else ""
        if manager_rank == "staff":
            return True
        if manager_rank != "admin":
            return False
        manageable = {"junior_helper", "helper", "senior_helper", "junior_moder", "moder"}
        current_ok = current_rank is None or current_rank in manageable
        target_ok = new_rank in manageable or new_rank in {"remove", "none"}
        return current_ok and target_ok

    def _handle_rank_command(
        self,
        sender: CommandSender,
        args: list[str],
        field: str,
        ranks: dict[str, Any],
        aliases: dict[str, str],
        title: str,
    ) -> bool:
        command_name = "adminrank" if field == "staff_rank" else "donaterank"
        if len(args) < 2:
            sender.send_message(f"§eИспользование: /{command_name} <player: str> <rank: str>")
            available = [value["label"] for value in self.DONATE_RANKS.values()] if field == "donate_rank" else list(ranks.values())
            sender.send_message("§7Доступно: §f" + ", ".join(available))
            return True

        target = self.server.get_player(args[0])
        if target is None:
            sender.send_message("§cИгрок должен быть онлайн.")
            return True

        normalized_rank = self._normalize(args[1])
        if field == "donate_rank" and normalized_rank not in {"remove", "none"}:
            rank = self._resolve_donate_rank(args[1])
            if rank is None:
                available = [value["label"] for value in self.DONATE_RANKS.values()]
                sender.send_message("§cНеизвестная привилегия. Используй одно из новых названий: §f" + ", ".join(available))
                return True
        else:
            rank = aliases.get(normalized_rank, normalized_rank)
        data = self._player_data(target)
        if field == "staff_rank":
            current_rank = data.get("staff_rank")
            if not self._can_manage_staff_rank(sender, rank, current_rank):
                sender.send_message("§cАдминистратор может управлять рангами только до Модера включительно.")
                return True
        if rank in {"remove", "none"}:
            data.pop(field, None)
            self._save()
            sender.send_message(f"§aСнят {title} у §f{target.name}§a.")
            target.send_message(f"§7Твой {title} снят.")
            return True

        if rank not in ranks:
            available = [value["label"] for value in self.DONATE_RANKS.values()] if field == "donate_rank" else list(ranks.values())
            sender.send_message("§cНеизвестный ранг. Доступно: §f" + ", ".join(available))
            return True

        data[field] = rank
        self._save()
        label = ranks[rank] if isinstance(ranks[rank], str) else ranks[rank]["label"]
        sender.send_message(f"§aВыдан {title} §f{label} §aигроку §f{target.name}§a.")
        target.send_message(f"§aТебе выдан {title}: §f{label}§a.")
        return True

    def _open_donate_catalog(self, player: Player) -> None:
        order = list(self.DONATE_RANKS)
        form = ActionForm(
            title="§l§0NEXORA §8| §dПРИВИЛЕГИИ",
            content="§7Выбери привилегию, чтобы посмотреть её возможности.\n§8Покупка через сайт пока отключена.",
            on_submit=lambda selected_player, index: self._open_donate_detail(selected_player, order[index])
            if 0 <= index < len(order) else None,
        )
        for rank_id in order:
            rank = self.DONATE_RANKS[rank_id]
            form.add_button(f"§d✦ §f{rank['label']} §8— §7до {rank['homes']} домов")
        player.send_form(form)

    def _open_donate_detail(self, player: Player, rank_id: str) -> None:
        rank = self.DONATE_RANKS[rank_id]
        form = ActionForm(
            title=f"§l§0NEXORA §8| §d{rank['label'].upper()}",
            content=(
                f"§7{rank['description']}\n\n"
                f"§7Лимит домов: §f{rank['homes']}\n"
                "§7Наборы: §fstart, daily, vip\n"
                "§7Цена: §eСкоро на сайте"
            ),
        )
        form.add_button("§cЗакрыть")
        player.send_form(form)
