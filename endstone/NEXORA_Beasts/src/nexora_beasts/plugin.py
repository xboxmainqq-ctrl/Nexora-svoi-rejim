from __future__ import annotations

import json
import math
import random
from pathlib import Path
from typing import Any

import yaml

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import PlayerJoinEvent, PlayerQuitEvent, event_handler
from endstone.form import ActionForm
from endstone.level import Location
from endstone.plugin import Plugin


class JsonStore:
    """Atomic JSON persistence. Invalid files are never silently overwritten."""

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


class NEXORABeasts(Plugin):
    """First Endstone migration slice of NEXORA: BEASTS."""

    api_version = "0.11"
    commands = {
        "beasts": {
            "description": "Коллекция существ и команда питомцев NEXORA.",
            "usages": [
                "/beasts",
                "/beasts collection",
                "/beasts summon",
                "/beasts recall",
                "/beasts team <slot: int> <id: string>",
                "/beasts info <id: string>",
                "/beasts release <id: string>",
                "/beasts add <species: string> [rarity: string]",
            ],
            "aliases": ["beast"],
            "permissions": ["nexora.beasts.use"],
        },
        "aura": {
            "description": "Настройки аур NEXORA BEASTS.",
            "usages": ["/aura"],
            "aliases": ["auras"],
            "permissions": ["nexora.beasts.use"],
        },
    }
    permissions = {
        "nexora.beasts.use": {
            "description": "Использовать коллекцию и питомцев NEXORA.",
            "default": True,
        },
        "nexora.beasts.admin": {
            "description": "Выдавать существ для тестирования и управления.",
            "default": "op",
        },
    }

    PREFIX = "§b✦ BEASTS §8» "
    RARITIES = (
        "common", "uncommon", "rare", "epic", "legendary",
        "mythic", "ancient", "divine", "forbidden", "absolute",
    )
    RARITY_NAMES = (
        "Обычное", "Необычное", "Редкое", "Эпическое", "Легендарное",
        "Мифическое", "Древнее", "Божественное", "Запретное", "Абсолютное",
    )
    RARITY_COLORS = ("§7", "§a", "§b", "§5", "§6", "§d", "§3", "§e", "§c", "§f")
    WILD_WEIGHTS = (500, 220, 130, 70, 35, 20, 12, 7, 4, 2)
    SPECIES = {
        "wolf": ("Волк", "minecraft:wolf"),
        "fox": ("Лиса", "minecraft:fox"),
        "rabbit": ("Кролик", "minecraft:rabbit"),
        "cat": ("Кот", "minecraft:cat"),
        "bee": ("Пчела", "minecraft:bee"),
        "axolotl": ("Аксолотль", "minecraft:axolotl"),
        "horse": ("Лошадь", "minecraft:horse"),
        "panda": ("Панда", "minecraft:panda"),
        "polar_bear": ("Белый медведь", "minecraft:polar_bear"),
        "ocelot": ("Оцелот", "minecraft:ocelot"),
        "turtle": ("Черепаха", "minecraft:turtle"),
        "dolphin": ("Дельфин", "minecraft:dolphin"),
        "parrot": ("Попугай", "minecraft:parrot"),
        # Ender dragon is intentionally excluded from ordinary companion spawning:
        # it is a boss actor and can damage the world.
    }

    def on_enable(self) -> None:
        self.save_default_config()
        self.store = JsonStore(self.data_folder / "players.json")
        self.active: dict[str, dict[int, Any]] = {}
        self._import_legacy()
        self.register_events(self)
        self.follow_task = self.server.scheduler.run_task(
            self, self._tick_companions, delay=10, period=10
        )
        self.logger.info(
            "NEXORA_Beasts 0.1.0 включён: коллекция, редкости, команда до 3 питомцев."
        )

    def on_disable(self) -> None:
        for companions in list(self.active.values()):
            for actor in list(companions.values()):
                self._remove_actor(actor)
        self.active.clear()
        if hasattr(self, "store"):
            self.store.save()

    def _import_legacy(self) -> None:
        if self.store.data.get("players"):
            return
        candidates = (
            self.data_folder / "legacy",
            self.data_folder,
            self.data_folder.parent / "NEXORA_Beasts",
        )
        source = next(
            (folder / "players.yml" for folder in candidates if (folder / "players.yml").exists()),
            None,
        )
        if source is None:
            return
        try:
            raw = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
            players = raw.get("players", {}) if isinstance(raw, dict) else {}
            if not isinstance(players, dict):
                raise ValueError("players.yml must contain a players mapping")
            # Preserve collection/team/aura records as-is. The UUID keys and
            # legacy IDs remain intact; no source YAML is modified.
            self.store.data["players"] = {
                str(player_id): record
                for player_id, record in players.items()
                if isinstance(record, dict)
            }
            if self.store.data["players"]:
                self.store.save()
                self.logger.info(
                    f"Импортирована коллекция BEASTS: {len(self.store.data['players'])} записей; players.yml не изменён."
                )
        except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
            self.logger.error(f"Не удалось импортировать старый players.yml: {exc}")

    @staticmethod
    def _key(player: Player) -> str:
        return str(player.unique_id)

    def _record(self, player: Player) -> dict[str, Any]:
        return self.store.data.setdefault("players", {}).setdefault(
            self._key(player), {"collection": {}, "team": {}, "aura": {"enabled": True, "tier": -1, "style": "classic"}}
        )

    def _collection(self, player: Player) -> dict[str, Any]:
        record = self._record(player)
        collection = record.setdefault("collection", {})
        if not isinstance(collection, dict):
            raise ValueError("Повреждена коллекция существ BEASTS в players.json")
        return collection

    def _is_admin(self, sender: CommandSender) -> bool:
        return sender.is_op or sender.has_permission("nexora.beasts.admin")

    def _rarity_index(self, rarity: str) -> int:
        try:
            return self.RARITIES.index(rarity.lower())
        except ValueError:
            return 0

    def _rarity_label(self, rarity: str) -> str:
        index = self._rarity_index(rarity)
        return f"{self.RARITY_COLORS[index]}{self.RARITY_NAMES[index]}"

    def _add_beast(self, player: Player, species: str, rarity: str, source: str) -> str:
        species = species.lower().replace("-", "_")
        if species not in self.SPECIES:
            raise ValueError("Неизвестный вид существа.")
        rarity = rarity.lower()
        if rarity not in self.RARITIES:
            raise ValueError("Неизвестная редкость.")
        collection = self._collection(player)
        beast_id = f"beast_{len(collection) + 1}_{random.randrange(1000, 9999)}"
        while beast_id in collection:
            beast_id = f"beast_{len(collection) + 1}_{random.randrange(1000, 9999)}"
        collection[beast_id] = {
            "species": species,
            "rarity": rarity,
            "source": source,
            "level": 1,
            "xp": 0,
            "power": 5 + self._rarity_index(rarity) * 2,
            "vitality": 20 + self._rarity_index(rarity) * 3,
            "defense": 2 + self._rarity_index(rarity),
        }
        self.store.save()
        return beast_id

    def _team(self, player: Player) -> dict[int, str]:
        raw = self._record(player).setdefault("team", {})
        if not isinstance(raw, dict):
            return {}
        result: dict[int, str] = {}
        for slot, beast_id in raw.items():
            try:
                index = int(slot)
            except (TypeError, ValueError):
                continue
            if 1 <= index <= 3 and str(beast_id) in self._collection(player):
                result[index] = str(beast_id)
        return result

    def _set_slot(self, player: Player, slot: int, beast_id: str) -> None:
        if slot not in (1, 2, 3):
            raise ValueError("Слот должен быть от 1 до 3.")
        if beast_id not in self._collection(player):
            raise ValueError("Существа с таким ID нет в коллекции.")
        team = self._record(player).setdefault("team", {})
        team[str(slot)] = beast_id
        self.store.save()

    def _remove_actor(self, actor: Any) -> None:
        try:
            if actor is not None and actor.is_valid and not actor.is_dead:
                actor.remove()
        except Exception:
            pass

    def _recall(self, player: Player, notify: bool = True) -> None:
        companions = self.active.pop(self._key(player), {})
        for actor in companions.values():
            self._remove_actor(actor)
        if notify:
            player.send_message(f"{self.PREFIX}§7Питомцы возвращены в коллекцию.")

    def _spawn_team(self, player: Player) -> None:
        self._recall(player, notify=False)
        team = self._team(player)
        for slot, beast_id in team.items():
            record = self._collection(player).get(beast_id, {})
            species = str(record.get("species", "wolf"))
            type_id = self.SPECIES.get(species, self.SPECIES["wolf"])[1]
            location = Location(
                player.location.dimension,
                player.location.x + math.cos(slot * math.tau / 3) * 1.8,
                player.location.y,
                player.location.z + math.sin(slot * math.tau / 3) * 1.8,
            )
            try:
                actor = location.dimension.spawn_actor(location, type_id)
                if actor is None:
                    continue
                actor.name_tag = (
                    f"{self._rarity_label(str(record.get('rarity', 'common')))} "
                    f"{self.SPECIES[species][0]} §8· §7ур. {int(record.get('level', 1))}"
                )
                actor.is_name_tag_visible = True
                self.active.setdefault(self._key(player), {})[slot] = actor
            except Exception as exc:
                self.logger.warning(f"Не удалось призвать питомца {beast_id}: {exc}")
        player.send_message(f"{self.PREFIX}§aПризвано питомцев: §f{len(self.active.get(self._key(player), {}))}/3")

    def _tick_companions(self) -> None:
        for player in list(self.server.online_players):
            companions = self.active.get(self._key(player), {})
            if not companions:
                continue
            for slot, actor in list(companions.items()):
                try:
                    if not actor.is_valid or actor.is_dead:
                        companions.pop(slot, None)
                        continue
                    target = Location(
                        player.location.dimension,
                        player.location.x + math.cos(slot * math.tau / 3) * 2.2,
                        player.location.y,
                        player.location.z + math.sin(slot * math.tau / 3) * 2.2,
                    )
                    dx = target.x - actor.location.x
                    dy = target.y - actor.location.y
                    dz = target.z - actor.location.z
                    distance_sq = dx * dx + dy * dy + dz * dz
                    if actor.location.dimension != player.location.dimension or distance_sq > 324:
                        actor.teleport(target)
                    elif distance_sq > 9:
                        actor.teleport(target)
                except Exception:
                    companions.pop(slot, None)

    def _open_main(self, player: Player) -> None:
        collection = self._collection(player)
        team = self._team(player)
        form = ActionForm(
            title="§l§0✦ NEXORA · BEASTS",
            content=(
                "§8━━━━━━━━━━━━━━━━━━━━\n§bКОЛЛЕКЦИЯ СУЩЕСТВ\n"
                f"§7Открыто существ: §f{len(collection)}\n"
                f"§7Активная команда: §f{len(team)}/3\n\n"
                "§8Выбери действие:"
            ),
            on_submit=lambda selected, index: (
                self._open_collection(selected) if index == 0 else
                self._open_team(selected) if index == 1 else
                self._spawn_team(selected) if index == 2 else
                self._recall(selected) if index == 3 else None
            ),
        )
        form.add_button("§l§b✦ КОЛЛЕКЦИЯ\n§8Все найденные существа")
        form.add_button("§l§e♛ МОЯ КОМАНДА\n§8Три активных питомца")
        form.add_button("§l§a✚ ПРИЗВАТЬ\n§8Вызвать выбранную команду")
        form.add_button("§l§7↩ ОТОЗВАТЬ\n§8Вернуть питомцев")
        form.add_button("§7✕ ЗАКРЫТЬ")
        player.send_form(form)

    def _open_collection(self, player: Player) -> None:
        collection = self._collection(player)
        ids = list(collection)
        form = ActionForm(
            title="§l§0✦ КОЛЛЕКЦИЯ BEASTS",
            content=f"§7Всего существ: §f{len(ids)}\n§8Нажми на существо, чтобы посмотреть характеристики.",
            on_submit=lambda selected, index: self._show_info(selected, ids[index])
            if 0 <= index < len(ids) else self._open_main(selected),
        )
        for beast_id in ids:
            record = collection[beast_id]
            species = str(record.get("species", "wolf"))
            name = self.SPECIES.get(species, self.SPECIES["wolf"])[0]
            rarity = str(record.get("rarity", "common"))
            form.add_button(
                f"{self._rarity_label(rarity)} {name}\n"
                f"§7Уровень {int(record.get('level', 1))} §8· §fID: {beast_id}"
            )
        form.add_button("§7← НАЗАД")
        player.send_form(form)

    def _show_info(self, player: Player, beast_id: str) -> None:
        record = self._collection(player).get(beast_id)
        if not record:
            player.send_message(f"{self.PREFIX}§cСущество не найдено.")
            return
        species = str(record.get("species", "wolf"))
        name = self.SPECIES.get(species, self.SPECIES["wolf"])[0]
        rarity = str(record.get("rarity", "common"))
        form = ActionForm(
            title=f"§l§0{name}",
            content=(
                f"{self._rarity_label(rarity)}\n"
                f"§7ID: §f{beast_id}\n"
                f"§7Уровень: §f{int(record.get('level', 1))}\n"
                f"§7Опыт: §f{int(record.get('xp', 0))}\n"
                f"§cСила: §f{int(record.get('power', 5))}\n"
                f"§aЖивучесть: §f{int(record.get('vitality', 20))}\n"
                f"§bЗащита: §f{int(record.get('defense', 2))}\n"
                f"§8Получено: {record.get('source', 'unknown')}"
            ),
            on_submit=lambda selected, index: self._open_collection(selected),
        )
        form.add_button("§7← К КОЛЛЕКЦИИ")
        player.send_form(form)

    def _open_team(self, player: Player) -> None:
        team = self._team(player)
        collection = self._collection(player)
        form = ActionForm(
            title="§l§0♛ КОМАНДА ПИТОМЦЕВ",
            content="§7В команде может быть до трёх существ.\n§8Слот можно назначить командой /beasts team.",
            on_submit=lambda selected, index: self._open_collection(selected),
        )
        for slot in (1, 2, 3):
            beast_id = team.get(slot)
            if beast_id:
                record = collection[beast_id]
                species = str(record.get("species", "wolf"))
                form.add_button(
                    f"§eСЛОТ {slot}: §f{self.SPECIES.get(species, self.SPECIES['wolf'])[0]}\n"
                    f"§8{self._rarity_label(str(record.get('rarity', 'common')))} · {beast_id}"
                )
            else:
                form.add_button(f"§7СЛОТ {slot}: ПУСТО\n§8Выбери существо в коллекции")
        form.add_button("§7← НАЗАД")
        player.send_form(form)

    def _open_aura(self, player: Player) -> None:
        record = self._record(player)
        aura = record.setdefault("aura", {"enabled": True, "tier": -1, "style": "classic"})
        enabled = bool(aura.get("enabled", True))
        form = ActionForm(
            title="§l§0✦ АУРЫ NEXORA",
            content=(
                f"§7Статус: {'§aВКЛЮЧЕНА' if enabled else '§cВЫКЛЮЧЕНА'}\n"
                "§8Аура по редкости активных питомцев. Визуальные частицы NEXORA Pack будут подключены отдельным этапом."
            ),
            on_submit=lambda selected, index: self._toggle_aura(selected)
            if index == 0 else None,
        )
        form.add_button("§eПереключить ауру")
        form.add_button("§7Закрыть")
        player.send_form(form)

    def _toggle_aura(self, player: Player) -> None:
        aura = self._record(player).setdefault("aura", {})
        aura["enabled"] = not bool(aura.get("enabled", True))
        self.store.save()
        player.send_message(f"{self.PREFIX}§aАура {'включена' if aura['enabled'] else 'выключена'}.")

    def _show_eggs(self, sender: CommandSender) -> None:
        sender.send_message(f"{self.PREFIX}§fРедкости яиц:")
        for index, name in enumerate(self.RARITY_NAMES):
            sender.send_message(f"{self.RARITY_COLORS[index]}{name} §8· §7вес дикого выпадения {self.WILD_WEIGHTS[index]}")

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        action = args[0].lower() if args else ""
        if command.name.lower() in {"aura", "auras"}:
            if isinstance(sender, Player):
                self._open_aura(sender)
            else:
                sender.send_message("Команда доступна только игроку.")
            return True
        if not isinstance(sender, Player):
            if action == "eggs":
                self._show_eggs(sender)
            else:
                sender.send_message("Команда BEASTS доступна в игре.")
            return True
        player = sender
        if not action or action in {"menu", "gui", "help"}:
            self._open_main(player)
        elif action in {"collection", "list"}:
            self._open_collection(player)
        elif action in {"team"}:
            if len(args) == 3:
                try:
                    self._set_slot(player, int(args[1]), args[2])
                    player.send_message(f"{self.PREFIX}§aСлот команды обновлён.")
                except (ValueError, TypeError) as exc:
                    player.send_message(f"{self.PREFIX}§c{exc}")
            else:
                self._open_team(player)
        elif action in {"summon", "call"}:
            self._spawn_team(player)
        elif action in {"recall", "hide"}:
            self._recall(player)
        elif action == "info" and len(args) >= 2:
            self._show_info(player, args[1])
        elif action == "release" and len(args) >= 2:
            collection = self._collection(player)
            beast_id = args[1]
            if beast_id not in collection:
                player.send_message(f"{self.PREFIX}§cСущество не найдено.")
            else:
                for slot, selected in list(self._team(player).items()):
                    if selected == beast_id:
                        self._record(player).setdefault("team", {}).pop(str(slot), None)
                del collection[beast_id]
                self.store.save()
                self._recall(player, notify=False)
                player.send_message(f"{self.PREFIX}§eСущество отпущено.")
        elif action == "eggs":
            self._show_eggs(player)
        elif action == "add" and len(args) >= 2:
            if not self._is_admin(player):
                player.send_message(f"{self.PREFIX}§cНедостаточно прав.")
                return True
            species = args[1].lower()
            rarity = args[2].lower() if len(args) >= 3 else "common"
            try:
                beast_id = self._add_beast(player, species, rarity, "admin")
                player.send_message(f"{self.PREFIX}§aДобавлено: §f{beast_id} §7({species}, {rarity}).")
            except ValueError as exc:
                player.send_message(f"{self.PREFIX}§c{exc}")
        else:
            player.send_message(
                "§e/beasts §7| §e/beasts collection §7| §e/beasts team <1-3> <ID> "
                "§7| §e/beasts summon §7| §e/beasts recall §7| §e/beasts info <ID> §7| §e/beasts release <ID>"
            )
        return True

    @event_handler
    def on_join(self, event: PlayerJoinEvent) -> None:
        player = event.player
        if self._team(player):
            self.server.scheduler.run_task(self, lambda: self._spawn_team(player), delay=20)

    @event_handler
    def on_quit(self, event: PlayerQuitEvent) -> None:
        player = event.player
        self._recall(player, notify=False)


