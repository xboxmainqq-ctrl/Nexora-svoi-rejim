import json
import time
from pathlib import Path
from typing import Any
from uuid import UUID

import yaml

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import PlayerJoinEvent, PlayerQuitEvent, event_handler
from endstone.level import Location
from endstone.plugin import Plugin


class NEXORAFloatingText(Plugin):
    """Persistent NEXORA welcome and leaderboard name-tag holograms."""

    api_version = "0.11"
    soft_depend = ["nexora_survival", "nexora_pvp", "nexora_cases"]
    commands = {
        "floattext": {
            "description": "Управление приветствием и топами FloatingText.",
            "usages": ["/floattext <welcome|top|refresh|remove>"],
            "aliases": ["ft", "hologram"],
            "permissions": ["nexora.floatingtext.admin"],
        },
    }
    permissions = {
        "nexora.floatingtext.admin": {"description": "Управление летающим текстом.", "default": "op"},
    }
    BOARD_TYPES = ("coins", "online", "kills", "clans")
    BOARD_TITLES = {
        "coins": "§l§6ТОП МОНЕТ",
        "online": "§l§bТОП ОНЛАЙНА",
        "kills": "§l§cТОП УБИЙСТВ",
        "clans": "§l§dТОП КЛАНОВ",
    }
    CASE_LABELS = {
        "keys": "§l§bКЕЙС КЛЮЧЕЙ",
        "nexcoins": "§l§6КЕЙС NEXCOINS",
        "donate": "§l§6КЕЙС ДОНАТА",
        "items": "§l§dКЕЙС ДОНАТ-ПРЕДМЕТОВ",
    }

    def on_enable(self) -> None:
        self.data_folder.mkdir(parents=True, exist_ok=True)
        config_path = self.data_folder / "config.yml"
        if not config_path.is_file():
            self.save_resources("config.yml")
        try:
            loaded_config = yaml.safe_load(config_path.read_text(encoding="utf-8")) or {}
        except (OSError, UnicodeError, yaml.YAMLError) as exc:
            self.logger.error(f"Не удалось прочитать config.yml: {exc}")
            raise RuntimeError("FloatingText остановлен: config.yml недоступен или повреждён.") from exc
        if not isinstance(loaded_config, dict):
            raise RuntimeError("FloatingText остановлен: config.yml должен содержать YAML-объект.")
        self.settings = loaded_config
        self.stats_path = self.data_folder / "stats.json"
        self.holograms_path = self.data_folder / "holograms.json"
        self.stats = self._read_json(self.stats_path, {"players": {}})
        self.holograms = self._read_json(self.holograms_path, {"locations": {}, "texts": {}})
        self.joined_at: dict[str, float] = {}
        self.actors: dict[str, list[Any]] = {}
        self._import_legacy_data()
        self._ensure_spawn_text()
        self._remove_all_actors()
        self.register_events(self)
        for player in self.server.online_players:
            self._start_session(player)
        self.refresh_all()
        interval = max(15, int(self.settings.get("spawn", {}).get("update-seconds", 60)))
        self.server.scheduler.run_task(self, self.refresh_all, delay=interval * 20, period=interval * 20)
        self.logger.info("NEXORA FloatingText включён: приветствие, кейсы и 4 таблицы лидеров.")

    def on_disable(self) -> None:
        for player_id, started in list(self.joined_at.items()):
            self._add_playtime(player_id, int(max(0.0, time.time() - started)))
        self.joined_at.clear()
        self._save_stats()
        self._save_holograms()
        self._remove_all_actors()
        self.server.scheduler.cancel_tasks(self)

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
            raise RuntimeError(f"FloatingText остановлен, чтобы не перезаписать {path.name}.") from exc

    @staticmethod
    def _save(path: Path, payload: dict[str, Any]) -> None:
        temporary = path.with_suffix(path.suffix + ".tmp")
        temporary.write_text(json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=True), encoding="utf-8")
        temporary.replace(path)

    def _save_stats(self) -> None:
        self._save(self.stats_path, self.stats)

    def _save_holograms(self) -> None:
        self._save(self.holograms_path, self.holograms)

    def _import_legacy_data(self) -> None:
        legacy = self.data_folder.parent / "NEXORA_FloatingText"
        stats_file = legacy / "stats.yml"
        hologram_file = legacy / "holograms.yml"
        imported = 0
        if stats_file.is_file():
            try:
                payload = yaml.safe_load(stats_file.read_text(encoding="utf-8")) or {}
                records = payload.get("players", {}) if isinstance(payload, dict) else {}
                for raw_id, record in records.items() if isinstance(records, dict) else []:
                    try:
                        player_id = str(UUID(str(raw_id)))
                    except (ValueError, TypeError, AttributeError):
                        continue
                    if not isinstance(record, dict):
                        continue
                    target = self.stats.setdefault("players", {}).setdefault(player_id, {})
                    for key in ("name", "playtime", "kills"):
                        if key in record and key not in target:
                            target[key] = record[key]
                            imported += 1
            except (OSError, UnicodeError, yaml.YAMLError, ValueError) as exc:
                self.logger.warning(f"Не удалось импортировать stats.yml: {exc}")
        if hologram_file.is_file():
            try:
                payload = yaml.safe_load(hologram_file.read_text(encoding="utf-8")) or {}
                locations = payload.get("locations", {}) if isinstance(payload, dict) else {}
                texts = payload.get("texts", {}) if isinstance(payload, dict) else {}
                if isinstance(locations, dict):
                    for key, value in locations.items():
                        if isinstance(value, dict):
                            self.holograms.setdefault("locations", {}).setdefault(key, {
                                "world": value.get("world", ""),
                                "dimension": value.get("dimension", "overworld"),
                                "x": value.get("x", 0), "y": value.get("y", 0), "z": value.get("z", 0),
                            })
                if isinstance(texts, dict):
                    for key, value in texts.items():
                        self.holograms.setdefault("texts", {}).setdefault(key, value)
            except (OSError, UnicodeError, yaml.YAMLError, ValueError) as exc:
                self.logger.warning(f"Не удалось импортировать holograms.yml: {exc}")
        if imported or hologram_file.is_file():
            self._save_stats()
            self._save_holograms()
            self.logger.info(f"Импортированы старые данные FloatingText: {imported} полей. YAML оставлен без изменений.")

    def _survival(self):
        return self.server.plugin_manager.get_plugin("nexora_survival")

    def _ensure_spawn_text(self) -> None:
        spawn_cfg = self.settings.get("spawn", {})
        if not spawn_cfg.get("enabled", True):
            return
        survival = self._survival()
        if survival is None:
            self.logger.warning("Спавн-тексты не созданы: NEXORA Survival не найден.")
            return
        path = Path(survival.data_folder) / "warps.json"
        if not path.is_file():
            return
        try:
            spawn = json.loads(path.read_text(encoding="utf-8")).get("spawn", {})
        except (OSError, UnicodeError, json.JSONDecodeError):
            return
        if not isinstance(spawn, dict) or not spawn.get("world"):
            return
        world = str(spawn["world"])
        x, y, z = float(spawn.get("x", 0)), float(spawn.get("y", 64)), float(spawn.get("z", 0))
        dimension = str(spawn.get("dimension", "overworld"))
        locations = self.holograms.setdefault("locations", {})
        locations.setdefault("welcome", {"world": world, "dimension": dimension, "x": x, "y": y + 3.0, "z": z})
        offsets = {"coins": (3.5, 0), "online": (-3.5, 0), "kills": (0, 3.5), "clans": (0, -3.5)}
        for board, (dx, dz) in offsets.items():
            if spawn_cfg.get("boards", {}).get(board, True):
                locations.setdefault(board, {"world": world, "dimension": dimension, "x": x + dx, "y": y + 2.4, "z": z + dz})
        self._save_holograms()

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        self._start_session(event.player)
        self._save_stats()

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        player_id = str(event.player.unique_id)
        started = self.joined_at.pop(player_id, None)
        if started is not None:
            self._add_playtime(player_id, int(max(0.0, time.time() - started)))
        self._save_stats()

    def _start_session(self, player: Player) -> None:
        player_id = str(player.unique_id)
        self.joined_at[player_id] = time.time()
        record = self.stats.setdefault("players", {}).setdefault(player_id, {})
        record["name"] = player.name

    def get_playtime(self, player_id: Any) -> int:
        if isinstance(player_id, Player):
            player_id = player_id.unique_id
        key = str(player_id)
        record = self.stats.get("players", {}).get(key, {})
        seconds = max(0, int(record.get("playtime", 0)))
        started = self.joined_at.get(key)
        if started is not None:
            seconds += max(0, int(time.time() - started))
        return seconds

    def _add_playtime(self, player_id: str, seconds: int) -> None:
        record = self.stats.setdefault("players", {}).setdefault(player_id, {})
        record["playtime"] = max(0, int(record.get("playtime", 0))) + max(0, seconds)

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if command.name.lower() != "floattext":
            return False
        if not sender.has_permission("nexora.floatingtext.admin"):
            sender.send_message("§cНедостаточно прав.")
            return True
        if not isinstance(sender, Player):
            sender.send_message("§cКоманда доступна только в игре.")
            return True
        if not args:
            sender.send_message("§e/floattext welcome §7— приветствие в твоей точке")
            sender.send_message("§e/floattext top <coins|online|kills|clans> §7— поставить топ")
            sender.send_message("§e/floattext refresh §7— обновить тексты и кейсы")
            sender.send_message("§e/floattext remove <welcome|coins|online|kills|clans> §7— убрать")
            return True
        action = args[0].lower()
        if action == "welcome":
            self._save_location("welcome", sender)
            self.holograms.setdefault("texts", {})["welcome"] = self.settings.get("spawn", {}).get("welcome", "§fДобро пожаловать!")
            self._save_holograms()
            self.refresh_all()
            sender.send_message("§aПриветствие установлено в твоей точке.")
            return True
        if action == "top" and len(args) > 1:
            kind = self._normalize_top(args[1])
            if kind is None:
                sender.send_message("§cТип: coins, online, kills или clans.")
                return True
            self._save_location(kind, sender)
            self._save_holograms()
            self.refresh_all()
            sender.send_message(f"§aТоп {kind} установлен здесь.")
            return True
        if action == "remove" and len(args) > 1:
            key = args[1].lower()
            if key not in {"welcome", *self.BOARD_TYPES}:
                sender.send_message("§cНеизвестный текст.")
                return True
            self.holograms.setdefault("locations", {}).pop(key, None)
            self._save_holograms()
            self.refresh_all()
            sender.send_message("§aТочка текста удалена.")
            return True
        if action == "refresh":
            self.refresh_all()
            sender.send_message("§aЛетающий текст обновлён.")
            return True
        sender.send_message("§eИспользуй /floattext для списка команд.")
        return True

    @staticmethod
    def _normalize_top(value: str) -> str | None:
        aliases = {
            "coins": "coins", "money": "coins", "монеты": "coins", "деньги": "coins",
            "online": "online", "playtime": "online", "время": "online", "онлайн": "online",
            "kills": "kills", "kill": "kills", "убийства": "kills", "киллы": "kills",
            "clans": "clans", "clan": "clans", "кланы": "clans",
        }
        return aliases.get(value.lower())

    def _save_location(self, key: str, player: Player) -> None:
        loc = player.location
        self.holograms.setdefault("locations", {})[key] = {
            "world": player.level.name, "dimension": player.dimension.name,
            "x": loc.x, "y": loc.y + 2.2, "z": loc.z,
        }

    def refresh_all(self) -> None:
        welcome = self._location("welcome")
        if welcome:
            body = str(self.holograms.get("texts", {}).get("welcome", self.settings.get("spawn", {}).get("welcome", "§fДобро пожаловать!")))
            self._refresh_hologram("welcome", welcome, "§l§6✦ NEXORA ✦", body.splitlines())
        else:
            self._refresh_hologram("welcome", None, "", [])
        for kind, title in self.BOARD_TITLES.items():
            location = self._location(kind)
            lines = ["§7Топ игроков сервера"] + self._top_rows(kind)
            self._refresh_hologram(kind, location, title, lines)
        self.refresh_case_holograms()

    def _location(self, key: str):
        data = self.holograms.get("locations", {}).get(key)
        if not isinstance(data, dict):
            return None
        level = self.server.level
        if level.name != data.get("world"):
            return None
        dimension_name = str(data.get("dimension", "overworld"))
        try:
            dimension = level.get_dimension(dimension_name)
        except Exception:
            try:
                dimension = level.get_dimension("overworld")
            except Exception:
                return None
        return Location(dimension, float(data.get("x", 0)), float(data.get("y", 0)), float(data.get("z", 0)))

    def _refresh_hologram(self, key: str, location, title: str, body: list[str]) -> None:
        lines = ([title] if title else []) + body if location else []
        current = self.actors.get(key, [])
        if len(current) != len(lines) or any(not actor.is_valid for actor in current):
            for actor in current:
                if actor.is_valid:
                    actor.remove()
            current = []
            if location:
                for index, line in enumerate(lines):
                    actor_location = Location(location.dimension, location.x, location.y - 1.8 + index * 0.25, location.z)
                    actor = location.dimension.spawn_actor(actor_location, "minecraft:armor_stand")
                    if actor is None:
                        continue
                    actor.add_scoreboard_tag("nexora_floattext")
                    actor.add_scoreboard_tag("nexora_ft_" + key)
                    actor.name_tag = str(line)
                    actor.is_name_tag_visible = True
                    actor.is_name_tag_always_visible = True
                    current.append(actor)
            self.actors[key] = current
        else:
            for actor, line in zip(current, lines):
                actor.name_tag = str(line)

    def _remove_all_actors(self) -> None:
        for dimension in self.server.level.dimensions:
            for actor in list(dimension.actors):
                if "nexora_floattext" in actor.scoreboard_tags:
                    actor.remove()
        self.actors.clear()

    def refresh_case_holograms(self) -> None:
        cases = self.server.plugin_manager.get_plugin("nexora_cases")
        active: dict[str, tuple[Location, list[str]]] = {}
        if cases is not None:
            path = Path(cases.data_folder) / "case-blocks.json"
            if path.is_file():
                try:
                    records = json.loads(path.read_text(encoding="utf-8")).get("locations", {})
                    for key, case_id in records.items():
                        parts = str(key).split("|")
                        if len(parts) != 4 or parts[0] != self.server.level.name:
                            continue
                        label = self.CASE_LABELS.get(str(case_id))
                        if not label:
                            continue
                        dimension = self.server.level.get_dimension("overworld")
                        x, y, z = float(parts[1]), float(parts[2]), float(parts[3])
                        active["case_" + key] = (Location(dimension, x + 0.5, y + 2.4, z + 0.5), [label, "§7Нажми на сундук, чтобы открыть"])
                except (OSError, UnicodeError, json.JSONDecodeError, ValueError) as exc:
                    self.logger.warning(f"Не удалось обновить подписи кейсов: {exc}")
        for key in list(self.actors):
            if key.startswith("case_") and key not in active:
                self._refresh_hologram(key, None, "", [])
        for key, (location, lines) in active.items():
            self._refresh_hologram(key, location, "", lines)

    def _top_rows(self, kind: str) -> list[str]:
        if kind == "coins":
            return self._top_coins()
        if kind == "online":
            return self._top_playtime()
        if kind == "kills":
            return self._top_kills()
        return self._top_clans()

    def _name(self, player_id: str) -> str:
        return str(self.stats.get("players", {}).get(player_id, {}).get("name", player_id[:8]))

    def _place(self, index: int) -> str:
        return ("§6①", "§f②", "§c③")[index] if index < 3 else f"§8{index + 1}."

    def _top_coins(self) -> list[str]:
        survival = self._survival()
        if survival is None:
            return ["§cNEXORA Survival не найден"]
        path = Path(survival.data_folder) / "economy.json"
        if not path.is_file():
            return []
        try:
            balances = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, UnicodeError, json.JSONDecodeError):
            return []
        rows = sorted(((str(uid), int(value)) for uid, value in balances.items()), key=lambda row: row[1], reverse=True)
        return [f"{self._place(i)} §f{self._name(uid)} §8— §e{value:,} монет".replace(",", " ") for i, (uid, value) in enumerate(rows[:10])]

    def _top_playtime(self) -> list[str]:
        rows = []
        for uid, record in self.stats.get("players", {}).items():
            seconds = max(0, int(record.get("playtime", 0)))
            if uid in self.joined_at:
                seconds += max(0, int(time.time() - self.joined_at[uid]))
            rows.append((uid, seconds))
        rows.sort(key=lambda row: row[1], reverse=True)
        return [f"{self._place(i)} §f{self._name(uid)} §8— §b{seconds // 3600}ч {(seconds % 3600) // 60}м" for i, (uid, seconds) in enumerate(rows[:10])]

    def _top_kills(self) -> list[str]:
        pvp = self.server.plugin_manager.get_plugin("nexora_pvp")
        if pvp is None:
            return ["§cNEXORA PvP не найден"]
        path = Path(pvp.data_folder) / "pvp.json"
        if not path.is_file():
            return []
        try:
            records = json.loads(path.read_text(encoding="utf-8")).get("players", {})
        except (OSError, UnicodeError, json.JSONDecodeError):
            return []
        rows = sorted(((uid, int(record.get("kills", 0))) for uid, record in records.items()), key=lambda row: row[1], reverse=True)
        return [f"{self._place(i)} §f{self._name(uid)} §8— §c{kills} убийств" for i, (uid, kills) in enumerate(rows[:10])]

    def _top_clans(self) -> list[str]:
        survival = self._survival()
        if survival is None:
            return ["§cNEXORA Survival не найден"]
        path = Path(survival.data_folder) / "clans.json"
        if not path.is_file():
            return []
        try:
            clans = json.loads(path.read_text(encoding="utf-8")).get("clans", {})
        except (OSError, UnicodeError, json.JSONDecodeError):
            return []
        rows = []
        for clan_id, clan in clans.items():
            name = str(clan.get("name", clan_id))
            members = len(clan.get("members", [])) + (1 if clan.get("leader") else 0)
            rows.append((name, members))
        rows.sort(key=lambda row: row[1], reverse=True)
        return [f"{self._place(i)} §f{name} §8— §d{members} участников" for i, (name, members) in enumerate(rows[:10])]
