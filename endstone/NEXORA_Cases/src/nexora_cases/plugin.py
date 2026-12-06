import json
import random
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from uuid import UUID

import yaml

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import PlayerInteractEvent, PlayerQuitEvent, event_handler
from endstone.form import ActionForm
from endstone.plugin import Plugin


class NEXORACases(Plugin):
    """NEXORA's four-key weighted cases, migrated to native Endstone forms."""

    api_version = "0.11"
    soft_depend = ["nexora_core", "nexora_donshop"]
    commands = {
        "cases": {
            "description": "Открыть меню кейсов.",
            "usages": ["/cases"],
            "aliases": ["кейс", "кейсы"],
            "permissions": ["nexora.cases.use"],
        },
        "casecreate": {
            "description": "Привязать или отвязать сундук-кейс.",
            "usages": ["/casecreate <keys|nexcoins|donate|items|remove|cancel>"],
            "permissions": ["nexora.cases.admin"],
        },
        "casekey": {
            "description": "Управление ключами кейсов.",
            "usages": ["/casekey <give|take|set> <player: str> <case: str> [amount: int]"],
            "permissions": ["nexora.cases.admin"],
        },
    }
    permissions = {
        "nexora.cases.use": {"description": "Открытие кейсов.", "default": True},
        "nexora.cases.admin": {"description": "Управление кейсами и ключами.", "default": "op"},
    }
    CASES = ("keys", "nexcoins", "donate", "items")
    TITLES = {
        "keys": "§bКЕЙС КЛЮЧЕЙ",
        "nexcoins": "§6КЕЙС NEXCOINS",
        "donate": "§6КЕЙС ДОНАТА",
        "items": "§dКЕЙС ДОНАТ-ПРЕДМЕТОВ",
    }
    RANK_LABELS = {
        "nova": "Искра", "pulse": "Рубин", "vortex": "Сапфир",
        "eclipse": "Аметист", "astral": "Изумруд", "phantom": "Обсидиан",
        "sovereign": "Титан", "infinity": "Бессмертный",
        "aurvex": "Искра", "zyreth": "Рубин", "veloria": "Сапфир",
        "kryon": "Аметист", "nymeris": "Изумруд", "solvex": "Обсидиан",
        "eclyra": "Титан", "nexorion": "Бессмертный",
    }

    def on_enable(self) -> None:
        self.data_folder.mkdir(parents=True, exist_ok=True)
        self.save_resources("config.yml")
        self.config_path = self.data_folder / "config.yml"
        legacy_dir = self.data_folder.parent / "NEXORA_Cases"
        if (legacy_dir / "config.yml").is_file():
            self.config_path = legacy_dir / "config.yml"
        loaded = yaml.safe_load(self.config_path.read_text(encoding="utf-8")) or {}
        self.settings = loaded if isinstance(loaded, dict) else {}
        self.keys_path = self.data_folder / "keys.json"
        self.history_path = self.data_folder / "history.json"
        self.blocks_path = self.data_folder / "case-blocks.json"
        self.keys = self._read_json(self.keys_path, {"players": {}})
        self.history = self._read_json(self.history_path, {"players": {}})
        self.blocks = self._read_json(self.blocks_path, {"locations": {}})
        self.pending: dict[str, str] = {}
        self.opening: set[str] = set()
        self._import_legacy_data(legacy_dir)
        self.register_events(self)
        self.logger.info("NEXORA Cases включён: 4 отдельных типа ключей, взвешенные награды и привязка сундуков.")

    def on_disable(self) -> None:
        self._save_all()
        self.pending.clear()
        self.opening.clear()

    def _read_json(self, path: Path, default: dict[str, Any]) -> dict[str, Any]:
        if not path.is_file():
            return default
        try:
            value = json.loads(path.read_text(encoding="utf-8"))
            if not isinstance(value, dict):
                raise ValueError("ожидался JSON-объект")
            return value
        except (OSError, UnicodeError, json.JSONDecodeError, ValueError) as exc:
            self.logger.error(f"Не удалось загрузить {path.name}: {exc}")
            raise RuntimeError(f"NEXORA Cases остановлен, чтобы не перезаписать {path.name}.") from exc

    @staticmethod
    def _atomic_save(path: Path, payload: dict[str, Any]) -> None:
        temporary = path.with_suffix(path.suffix + ".tmp")
        temporary.write_text(json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=True), encoding="utf-8")
        temporary.replace(path)

    def _save_all(self) -> None:
        self._atomic_save(self.keys_path, self.keys)
        self._atomic_save(self.history_path, self.history)
        self._atomic_save(self.blocks_path, self.blocks)

    def _import_legacy_data(self, legacy_dir: Path) -> None:
        sources = (
            (legacy_dir / "keys.yml", self.keys, "players", "players"),
            (legacy_dir / "history.yml", self.history, "players", "players"),
        )
        imported = 0
        for path, target, target_key, source_key in sources:
            if not path.is_file():
                continue
            try:
                payload = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
                records = payload.get(source_key, {}) if isinstance(payload, dict) else {}
                if not isinstance(records, dict):
                    continue
                destination = target.setdefault(target_key, {})
                for raw_id, record in records.items():
                    try:
                        player_id = str(UUID(str(raw_id)))
                    except (ValueError, TypeError, AttributeError):
                        continue
                    if player_id not in destination:
                        destination[player_id] = record
                        imported += 1
            except (OSError, UnicodeError, yaml.YAMLError, ValueError) as exc:
                self.logger.warning(f"Не удалось импортировать {path.name}: {exc}. Старый YAML не изменён.")
        block_file = legacy_dir / "case-blocks.yml"
        if block_file.is_file():
            try:
                payload = yaml.safe_load(block_file.read_text(encoding="utf-8")) or {}
                locations = payload.get("locations", []) if isinstance(payload, dict) else []
                destination = self.blocks.setdefault("locations", {})
                for entry in locations if isinstance(locations, list) else []:
                    parts = str(entry).split("|", 4)
                    if len(parts) != 5:
                        continue
                    case_id = self._normalize_case(parts[4])
                    if case_id:
                        destination.setdefault("|".join(parts[:4]), case_id)
            except (OSError, UnicodeError, yaml.YAMLError, ValueError) as exc:
                self.logger.warning(f"Не удалось импортировать case-blocks.yml: {exc}. Старый YAML не изменён.")
        if imported or self.blocks.get("locations"):
            self._save_all()
            self.logger.info(f"Импортированы старые данные кейсов: {imported} записей. YAML-файлы не изменялись.")

    @staticmethod
    def _normalize_case(value: str) -> str | None:
        normalized = str(value).strip().lower()
        aliases = {
            "keys": "keys", "key": "keys", "ключи": "keys", "ключей": "keys",
            "nexcoins": "nexcoins", "nexcoin": "nexcoins", "nex": "nexcoins", "некскоины": "nexcoins",
            "donate": "donate", "донат": "donate", "привилегия": "donate", "привилегии": "donate",
            "items": "items", "item": "items", "предметы": "items", "донатпредметы": "items",
            "донат-предметы": "items",
        }
        return aliases.get(normalized)

    @staticmethod
    def _player_id(player: Player) -> str:
        return str(player.unique_id)

    @staticmethod
    def _chest_key(block) -> str:
        return f"{block.dimension.level.name}|{block.x}|{block.y}|{block.z}"

    @event_handler
    def on_player_interact(self, event: PlayerInteractEvent) -> None:
        if event.is_cancelled or event.action != PlayerInteractEvent.RIGHT_CLICK_BLOCK or not event.has_block:
            return
        block = event.block
        if block.type not in {"minecraft:chest", "minecraft:trapped_chest"}:
            return
        player = event.player
        player_id = self._player_id(player)
        location_key = self._chest_key(block)
        pending = self.pending.pop(player_id, None)
        if pending:
            event.is_cancelled = True
            if pending == "remove":
                removed = self.blocks.setdefault("locations", {}).pop(location_key, None)
                if removed:
                    self._atomic_save(self.blocks_path, self.blocks)
                    self._refresh_floating_text()
                    player.send_message("§aПривязка кейса к сундуку снята.")
                else:
                    player.send_message("§cНа этом сундуке кейс не установлен.")
            else:
                self.blocks.setdefault("locations", {})[location_key] = pending
                self._atomic_save(self.blocks_path, self.blocks)
                self._refresh_floating_text()
                player.send_message(f"§aСундук стал кейсом: {self.TITLES[pending]}§a.")
            return
        case_id = self.blocks.setdefault("locations", {}).get(location_key)
        if case_id:
            event.is_cancelled = True
            self._open_case(player, case_id)

    def _refresh_floating_text(self) -> None:
        floating = self.server.plugin_manager.get_plugin("nexora_floatingtext")
        if floating is not None:
            refresh = getattr(floating, "refresh_case_holograms", None)
            if callable(refresh):
                refresh()

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        player_id = str(event.player.unique_id)
        self.pending.pop(player_id, None)
        self.opening.discard(player_id)

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        name = command.name.lower()
        if name == "cases":
            if not isinstance(sender, Player):
                sender.send_message("§cЭта команда доступна только игроку.")
                return True
            self._open_menu(sender)
            return True
        if name == "casecreate":
            if not isinstance(sender, Player):
                sender.send_message("§cВыполни команду в игре.")
                return True
            if not sender.has_permission("nexora.cases.admin"):
                sender.send_message("§cНедостаточно прав.")
                return True
            if len(args) != 1:
                sender.send_message("§e/casecreate <keys|nexcoins|donate|items|remove|cancel>")
                sender.send_message("§7После команды нажми ПКМ по обычному или ловушечному сундуку.")
                return True
            action = args[0].lower()
            if action in {"cancel", "отмена"}:
                self.pending.pop(self._player_id(sender), None)
                sender.send_message("§7Создание кейса отменено.")
                return True
            normalized = "remove" if action in {"remove", "удалить"} else self._normalize_case(action)
            if normalized is None:
                sender.send_message("§cТип: keys, nexcoins, donate, items или remove.")
                return True
            self.pending[self._player_id(sender)] = normalized
            sender.send_message("§eНажми ПКМ по сундуку, чтобы " + ("снять привязку" if normalized == "remove" else f"создать {self.TITLES[normalized]}") + ".")
            sender.send_message("§7Отмена: §f/casecreate cancel")
            return True
        if name == "casekey":
            if not sender.has_permission("nexora.cases.admin"):
                sender.send_message("§cНедостаточно прав.")
                return True
            if len(args) not in {3, 4}:
                sender.send_message("§e/casekey give|take|set <игрок> <keys|nexcoins|donate|items> [количество]")
                return True
            action, player_name, raw_case = args[0].lower(), args[1], args[2]
            target = self.server.get_player(player_name)
            case_id = self._normalize_case(raw_case)
            if target is None or case_id is None:
                sender.send_message("§cИгрок должен быть онлайн, а тип кейса указан неверно.")
                return True
            try:
                amount = int(args[3]) if len(args) == 4 else 1
            except ValueError:
                amount = -1
            if amount < 0 or amount > 1_000_000:
                sender.send_message("§cКоличество должно быть от 0 до 1 000 000.")
                return True
            player_id = self._player_id(target)
            records = self.keys.setdefault("players", {}).setdefault(player_id, {})
            current = max(0, int(records.get(case_id, 0)))
            if action == "give":
                value = current + amount
            elif action == "take":
                value = max(0, current - amount)
            elif action == "set":
                value = amount
            else:
                sender.send_message("§cДействие: give, take или set.")
                return True
            records[case_id] = value
            self._atomic_save(self.keys_path, self.keys)
            sender.send_message(f"§aКлючи {case_id} игрока §f{target.name}§a: §f{value}")
            target.send_message(f"§aТвои ключи {self.TITLES[case_id]}§a: §f{value}")
            return True
        return False

    def _open_menu(self, player: Player) -> None:
        player_id = self._player_id(player)
        records = self.keys.setdefault("players", {}).get(player_id, {})
        form = ActionForm(
            title="§l§0NEXORA §8| §fКЕЙСЫ",
            content="§7У каждого кейса отдельный ключ. Ключи не взаимозаменяемы.\n§7В кейсе ключей можно выиграть привилегии и ключ от кейса донат-предметов.",
            on_submit=lambda selected, index: self._open_case(selected, self.CASES[index])
            if 0 <= index < len(self.CASES) else self._open_history(selected) if index == len(self.CASES) else None,
        )
        for case_id in self.CASES:
            amount = max(0, int(records.get(case_id, 0)))
            form.add_button(f"{self.TITLES[case_id]}\n§7Твои ключи: §f{amount}")
        form.add_button("§eИСТОРИЯ ОТКРЫТИЙ\n§7Последние 30 наград")
        form.add_button("§cЗакрыть")
        player.send_form(form)

    def _open_history(self, player: Player) -> None:
        entries = self.history.setdefault("players", {}).get(self._player_id(player), [])
        body = "§7Последние открытия кейсов:\n\n"
        body += "\n".join(f"§f{entry}" for entry in entries[:30]) if entries else "§8История пока пуста."
        form = ActionForm(title="§l§0NEXORA §8| §fИСТОРИЯ", content=body)
        form.add_button("§7Назад к кейсам")
        form.add_button("§cЗакрыть")
        form.on_submit = lambda selected, index: self._open_menu(selected) if index == 0 else None
        player.send_form(form)

    def _open_case(self, player: Player, case_id: str) -> None:
        player_id = self._player_id(player)
        amount = max(0, int(self.keys.setdefault("players", {}).get(player_id, {}).get(case_id, 0)))
        if amount <= 0:
            player.send_message("§cУ тебя нет ключа от этого кейса.")
            return
        rewards = self.settings.get("cases", {}).get(case_id, {}).get("rewards", [])
        if not isinstance(rewards, list) or not rewards:
            player.send_message("§cВ этом кейсе пока нет наград. Сообщи администрации.")
            return
        if self._needs_donshop(rewards):
            player.send_message("§cКейс донат-предметов временно недоступен: NEXORA DonShop не запущен. Ключ не потрачен.")
            return
        preview = "\n".join("§7• " + str(reward.get("name", "Сюрприз")) for reward in rewards[:8] if isinstance(reward, dict))
        form = ActionForm(
            title=self.TITLES[case_id],
            content=f"§7Ключей: §f{amount}\n§7Нажми «Открыть», чтобы запустить кейс.\n\n§fВозможные награды:\n{preview}\n\n§8Ключ спишется один раз перед выдачей.",
            on_submit=lambda selected, index: self._start_opening(selected, case_id) if index == 0 else self._open_menu(selected) if index == 1 else None,
        )
        form.add_button("§aОТКРЫТЬ КЕЙС")
        form.add_button("§7Назад")
        player.send_form(form)

    def _start_opening(self, player: Player, case_id: str) -> None:
        player_id = self._player_id(player)
        if player_id in self.opening:
            player.send_message("§cКейс уже открывается.")
            return
        rewards = self.settings.get("cases", {}).get(case_id, {}).get("rewards", [])
        reward = self._choose_reward(rewards)
        if reward is None:
            player.send_message("§cНе удалось выбрать награду. Попробуй позже.")
            return
        records = self.keys.setdefault("players", {}).setdefault(player_id, {})
        amount = max(0, int(records.get(case_id, 0)))
        if amount <= 0:
            player.send_message("§cУ тебя больше нет ключа от этого кейса.")
            return
        if self._needs_donshop(rewards):
            player.send_message("§cDonShop не запущен. Ключ не потрачен.")
            return
        if not self._reward_available(reward):
            player.send_message("§cЭта награда сейчас недоступна. Ключ не потрачен; сообщи администрации.")
            return
        records[case_id] = amount - 1
        self._atomic_save(self.keys_path, self.keys)
        self.opening.add(player_id)
        reward_name = str(reward.get("name", "Сюрприз"))
        try:
            self._grant_reward(player, case_id, reward)
            self._save_history(player, case_id, reward_name)
            self._announce(player, case_id, rewards, reward, reward_name)
            player.send_message(f"§8[§dNEXORA§8] §aТвоя награда: §f{reward_name}")
            player.send_title("§dКЕЙС ОТКРЫТ", reward_name, fade_in=5, stay=35, fade_out=10)
        except Exception as exc:
            self.logger.error(f"Ошибка выдачи награды {reward_name} игроку {player.name}: {exc}")
            player.send_message("§cОшибка выдачи награды. Сообщи администрации; открытие записано в истории.")
        finally:
            self.opening.discard(player_id)
        self._open_menu(player)

    def _needs_donshop(self, rewards: list[Any]) -> bool:
        shop = self.server.plugin_manager.get_plugin("nexora_donshop")
        if shop is not None and shop.is_enabled:
            return False
        for reward in rewards:
            if not isinstance(reward, dict):
                continue
            commands = reward.get("commands", [])
            if isinstance(commands, list) and any(str(raw).startswith("donshop ") for raw in commands):
                return True
        return False

    @staticmethod
    def _choose_reward(rewards: list[Any]) -> dict[str, Any] | None:
        valid = [reward for reward in rewards if isinstance(reward, dict) and int(reward.get("weight", 1)) > 0]
        total = sum(int(reward.get("weight", 1)) for reward in valid)
        if total <= 0:
            return None
        roll = random.randrange(total)
        for reward in valid:
            roll -= int(reward.get("weight", 1))
            if roll < 0:
                return reward
        return valid[-1]

    def _reward_available(self, reward: dict[str, Any]) -> bool:
        reward_type = str(reward.get("type", "command")).lower()
        if reward_type == "case_key":
            return self._normalize_case(str(reward.get("case", "keys"))) is not None
        if reward_type == "donate_rank":
            return self.server.plugin_manager.get_plugin("nexora_core") is not None
        commands = reward.get("commands", [])
        if not isinstance(commands, list):
            return False
        for raw in commands:
            command = str(raw).replace("%player%", "Player").strip().lstrip("/")
            if not command:
                continue
            command_name = command.split()[0]
            if self.server.get_plugin_command(command_name) is None:
                return False
        return True

    def _grant_reward(self, player: Player, case_id: str, reward: dict[str, Any]) -> None:
        reward_type = str(reward.get("type", "command")).lower()
        if reward_type == "case_key":
            target_case = self._normalize_case(str(reward.get("case", "keys")))
            if target_case is None:
                raise ValueError("неизвестный тип ключа в награде")
            amount = max(1, int(reward.get("amount", 1)))
            records = self.keys.setdefault("players", {}).setdefault(self._player_id(player), {})
            records[target_case] = max(0, int(records.get(target_case, 0))) + amount
            self._atomic_save(self.keys_path, self.keys)
            player.send_message(f"§aПолучено ключей кейса {self.TITLES[target_case]}§a: +{amount}")
            return
        if reward_type == "donate_rank":
            raw_rank = str(reward.get("rank", "")).lower()
            label = self.RANK_LABELS.get(raw_rank)
            if label is None:
                raise ValueError(f"неизвестный ранг {raw_rank}")
            core = self.server.plugin_manager.get_plugin("nexora_core")
            if core is None:
                raise RuntimeError("NEXORA Core не запущен")
            target_rank = core._resolve_donate_rank(label)
            current_rank = core._donate_rank(player)
            order = list(core.DONATE_RANKS)
            if target_rank is None:
                raise RuntimeError(f"неизвестная привилегия {label}")
            if current_rank in order and order.index(current_rank) >= order.index(target_rank):
                player.send_message("§eУ тебя уже есть такая или более высокая привилегия. Текущий ранг сохранён.")
                return
            command = f"donaterank {player.name} {label}"
            if not self.server.dispatch_command(self.server.command_sender, command):
                raise RuntimeError(f"команда выдачи ранга не выполнена: {command}")
            return
        commands = reward.get("commands", [])
        if isinstance(commands, list):
            for raw in commands:
                command = str(raw).replace("%player%", player.name).strip().lstrip("/")
                if command and not self.server.dispatch_command(self.server.command_sender, command):
                    raise RuntimeError(f"Команда награды не выполнена: {command}")

    def _announce(self, player: Player, case_id: str, rewards: list[Any], reward: dict[str, Any], reward_name: str) -> None:
        flags = self.settings.get("broadcast-rare", {})
        if not flags.get("enabled", True) or not flags.get(case_id, True):
            return
        total = sum(max(0, int(item.get("weight", 1))) for item in rewards if isinstance(item, dict))
        weight = max(0, int(reward.get("weight", 1)))
        if total <= 0 or weight / total > 0.025:
            return
        self.server.broadcast_message(f"§8[§dNEXORA§8] §f{player.name} §7выбил §6легендарную §7награду §f{reward_name} §7из §f{self.TITLES[case_id]}§7!")

    def _save_history(self, player: Player, case_id: str, name: str) -> None:
        entries = self.history.setdefault("players", {}).setdefault(self._player_id(player), [])
        entries.insert(0, f"{datetime.now(timezone.utc).strftime('%Y-%m-%d %H:%M UTC')} | {case_id} | {name}")
        del entries[30:]
        self._atomic_save(self.history_path, self.history)
