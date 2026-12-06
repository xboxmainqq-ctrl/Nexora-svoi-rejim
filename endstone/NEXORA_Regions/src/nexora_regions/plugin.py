import json
import re
import time
from pathlib import Path
from typing import Any

import yaml
from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import (
    ActorDamageEvent,
    ActorExplodeEvent,
    BlockBreakEvent,
    BlockExplodeEvent,
    BlockFormEvent,
    BlockFromToEvent,
    BlockPlaceEvent,
    BlockPistonExtendEvent,
    BlockPistonRetractEvent,
    PlayerInteractActorEvent,
    PlayerInteractEvent,
    PlayerJoinEvent,
    event_handler,
)
from endstone.form import ActionForm
from endstone.inventory import ItemStack
from endstone.level import Location
from endstone.plugin import Plugin


class JsonStore:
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
        temporary.write_text(json.dumps(self.data, ensure_ascii=False, indent=2), encoding="utf-8")
        temporary.replace(self.path)


class NEXORARegions(Plugin):
    api_version = "0.11"
    soft_depend = ["nexora_survival", "nexora_core"]

    commands = {
        "rg": {
            "description": "Управление приватами NEXORA.",
            "usages": ["/rg", "/rg <action: string> [arguments: message]"],
            "aliases": ["region", "regions"],
            "permissions": ["nexora.regions.use"],
        },
    }
    permissions = {
        "nexora.regions.use": {"description": "Использовать команды регионов.", "default": True},
        "nexora.regions.admin": {
            "description": "Администраторский обход защиты и управление регионами.",
            "default": "op",
        },
    }

    PREFIX = "§6✦ NEXORA Регионы §8» "
    FLAGS = {
        "pvp": ("PvP", "Разрешает или запрещает урон между игроками."),
        "explosions": ("Взрывы", "Разрешает или запрещает взрывам ломать блоки."),
        "fire": ("Огонь", "Разрешает или запрещает распространение огня."),
        "mob-grief": ("Mob grief", "Разрешает или запрещает мобам менять блоки."),
    }
    DEFAULT_FLAGS = {"pvp": "allow", "explosions": "deny", "fire": "deny", "mob-grief": "deny"}
    WAND_NAME = "§6NEXORA · Топор выделения"

    def on_enable(self) -> None:
        self.save_default_config()
        self.regions = JsonStore(self.data_folder / "regions.json")
        self.trust = JsonStore(self.data_folder / "trust.json")
        self.selections: dict[str, dict[str, tuple[int, int, str]]] = {}
        self.warn_cooldowns: dict[str, float] = {}
        self.survival = self._get_plugin("nexora_survival")
        self.core = self._get_plugin("nexora_core")
        self._import_legacy_data()
        self.register_events(self)
        self.logger.info("NEXORA_Regions 0.1.0 включён: приваты, флаги, доверенные игроки и защита мира.")

    def on_disable(self) -> None:
        self.regions.save()
        self.trust.save()

    def _get_plugin(self, name: str):
        try:
            return self.server.plugin_manager.get_plugin(name)
        except Exception:
            return None

    @staticmethod
    def _uuid(player: Player) -> str:
        return str(player.unique_id)

    @staticmethod
    def _clean(value: str) -> str:
        return re.sub(r"[^\wА-Яа-яЁё -]", "", value, flags=re.UNICODE).strip()

    def _is_admin(self, sender: CommandSender) -> bool:
        if bool(getattr(sender, "is_op", False)) or sender.has_permission("nexora.regions.admin"):
            return True
        if isinstance(sender, Player) and self.core is not None:
            try:
                return self.core._staff_rank(sender) in {"admin", "staff"}
            except Exception:
                return False
        return False

    def _claims(self) -> dict[str, dict[str, Any]]:
        return self.regions.data.setdefault("claims", {})

    def _trust_data(self) -> dict[str, list[str]]:
        return self.trust.data.setdefault("trust", {})

    def _legacy_dirs(self) -> tuple[Path, ...]:
        # The original RegionsModule stored claims and trust together in
        # plugins/NEXORA_Survival/claims.yml.
        return (
            self.data_folder / "legacy",
            self.data_folder,
            self.data_folder.parent / "NEXORA_Regions",
            self.data_folder.parent / "NEXORA_Survival",
        )

    @staticmethod
    def _merge_legacy_data(target: dict[str, Any], converted: dict[str, Any]) -> int:
        """Fill missing legacy values and union membership lists without overwriting JSON."""
        changed = 0
        for key, value in converted.items():
            if key not in target:
                target[key] = value
                changed += 1
            elif isinstance(target[key], dict) and isinstance(value, dict):
                changed += NEXORARegions._merge_legacy_data(target[key], value)
            elif isinstance(target[key], list) and isinstance(value, list):
                for item in value:
                    if item not in target[key]:
                        target[key].append(item)
                        changed += 1
        return changed

    @staticmethod
    def _convert_legacy_claims(raw: dict[str, Any], default_world: str) -> tuple[dict[str, Any], dict[str, str]]:
        source = raw.get("claims", {})
        converted: dict[str, Any] = {}
        names: dict[str, str] = {}
        if not isinstance(source, dict):
            return converted, names
        for key, region in source.items():
            if not isinstance(region, dict):
                continue
            item = dict(region)
            for old, new in (("minX", "min_x"), ("maxX", "max_x"),
                             ("minZ", "min_z"), ("maxZ", "max_z")):
                if old in item:
                    item[new] = int(item.pop(old))
            if "ownerName" in item:
                item["owner_name"] = item.pop("ownerName")
            owner = str(item.get("owner", ""))
            owner_name = item.get("owner_name")
            if owner and owner_name:
                names[owner] = str(owner_name)
            members = item.pop("members", {})
            if isinstance(members, dict):
                item["coowners"] = [str(member_id) for member_id in members]
                names.update({str(member_id): str(member_name) for member_id, member_name in members.items()})
            elif isinstance(members, list):
                item["coowners"] = [str(member_id) for member_id in members]
            if "cx" in item and "cz" in item:
                cx, cz = int(item.pop("cx")), int(item.pop("cz"))
                item.setdefault("min_x", cx * 16)
                item.setdefault("max_x", cx * 16 + 15)
                item.setdefault("min_z", cz * 16)
                item.setdefault("max_z", cz * 16 + 15)
            item.setdefault("coowners", [])
            item.setdefault("flags", {})
            item.setdefault("world", default_world)
            converted[str(key)] = item
        return converted, names

    @staticmethod
    def _convert_legacy_trust(raw: dict[str, Any]) -> tuple[dict[str, list[str]], dict[str, str]]:
        source = raw.get("trust", {})
        converted: dict[str, list[str]] = {}
        names: dict[str, str] = {}
        if not isinstance(source, dict):
            return converted, names
        for owner, values in source.items():
            if isinstance(values, dict):
                converted[str(owner)] = [str(player_id) for player_id in values]
                names.update({str(player_id): str(player_name) for player_id, player_name in values.items()})
            elif isinstance(values, (list, tuple, set)):
                converted[str(owner)] = [str(player_id) for player_id in values]
        return converted, names

    def _import_legacy_data(self) -> None:
        regions_changed = 0
        trust_changed = 0
        processed: set[Path] = set()
        for folder in self._legacy_dirs():
            claims_source = folder / "claims.yml"
            if claims_source.is_file() and claims_source not in processed:
                processed.add(claims_source)
                try:
                    raw = yaml.safe_load(claims_source.read_text(encoding="utf-8")) or {}
                    if not isinstance(raw, dict):
                        raise ValueError("YAML root must be a mapping")
                    claims, names = self._convert_legacy_claims(raw, self.server.level.name)
                    regions_changed += self._merge_legacy_data(self.regions.data.setdefault("claims", {}), claims)
                    regions_changed += self._merge_legacy_data(self.regions.data.setdefault("names", {}), names)
                    # The old RegionsModule kept trust.<owner>.<player> in this same file.
                    trust, trust_names = self._convert_legacy_trust(raw)
                    trust_changed += self._merge_legacy_data(self.trust.data.setdefault("trust", {}), trust)
                    regions_changed += self._merge_legacy_data(self.regions.data.setdefault("names", {}), trust_names)
                except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
                    self.logger.error(f"Не удалось импортировать {claims_source}: {exc}. Старый файл оставлен без изменений.")

            trust_source = folder / "trust.yml"
            if trust_source.is_file() and trust_source not in processed:
                processed.add(trust_source)
                try:
                    raw = yaml.safe_load(trust_source.read_text(encoding="utf-8")) or {}
                    if not isinstance(raw, dict):
                        raise ValueError("YAML root must be a mapping")
                    trust, names = self._convert_legacy_trust(raw if "trust" in raw else {"trust": raw})
                    trust_changed += self._merge_legacy_data(self.trust.data.setdefault("trust", {}), trust)
                    regions_changed += self._merge_legacy_data(self.regions.data.setdefault("names", {}), names)
                except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
                    self.logger.error(f"Не удалось импортировать {trust_source}: {exc}. Старый файл оставлен без изменений.")

        if regions_changed:
            self.regions.save()
        if trust_changed:
            self.trust.save()
        if regions_changed or trust_changed:
            self.logger.info(
                f"Импорт старых данных регионов завершён: изменено записей регионов/имён {regions_changed}, "
                f"списков доверия {trust_changed}. Исходные YAML оставлены без изменений."
            )

    def _spawn_center(self, world: str) -> tuple[float, float] | None:
        if self.survival is not None:
            try:
                spawn = self.survival.stores["warps"].data.get("spawn", {})
                if spawn:
                    if not spawn.get("world") or spawn.get("world") == world:
                        return float(spawn["x"]), float(spawn["z"])
                    return None
            except Exception:
                pass
        settings = self.config.get("spawn", {})
        configured_world = str(settings.get("world", ""))
        if configured_world and configured_world != world:
            return None
        return float(settings.get("x", 0)), float(settings.get("z", 0))

    def _in_spawn_protection(self, location: Location) -> bool:
        radius = int(self.config.get("regions", {}).get("spawn_protect_radius", 16))
        center = self._spawn_center(location.dimension.level.name)
        if center is None:
            return False
        return abs(location.x - center[0]) <= radius and abs(location.z - center[1]) <= radius

    def _overlaps_spawn(self, world: str, bounds: tuple[int, int, int, int]) -> bool:
        center = self._spawn_center(world)
        if center is None:
            return False
        radius = int(self.config.get("regions", {}).get("spawn_protect_radius", 16))
        min_x, max_x, min_z, max_z = bounds
        return (
            min_x <= center[0] + radius and max_x >= center[0] - radius
            and min_z <= center[1] + radius and max_z >= center[1] - radius
        )

    @staticmethod
    def _location_world(location: Location) -> str:
        return location.dimension.level.name

    def _region_at(self, location: Location) -> tuple[str, dict[str, Any]] | None:
        world = self._location_world(location)
        x, z = location.block_x, location.block_z
        for key, region in self._claims().items():
            if str(region.get("world", world)) != world:
                continue
            min_x = int(region.get("min_x", region.get("minX", 0)))
            max_x = int(region.get("max_x", region.get("maxX", 0)))
            min_z = int(region.get("min_z", region.get("minZ", 0)))
            max_z = int(region.get("max_z", region.get("maxZ", 0)))
            if min_x <= x <= max_x and min_z <= z <= max_z:
                return key, region
        return None

    def _domain_at(self, location: Location) -> str:
        if self._in_spawn_protection(location):
            return "spawn"
        found = self._region_at(location)
        return found[0] if found else "public"

    def _is_trusted(self, owner_id: str, player_id: str) -> bool:
        return player_id in self._trust_data().get(owner_id, [])

    def _can_build(self, player: Player, location: Location) -> bool:
        if self._is_admin(player):
            return True
        if self._in_spawn_protection(location):
            return False
        found = self._region_at(location)
        if found is None:
            return True
        _key, region = found
        player_id = self._uuid(player)
        owner = str(region.get("owner", ""))
        if player_id == owner:
            return True
        if player_id in [str(value) for value in region.get("coowners", [])]:
            return True
        return self._is_trusted(owner, player_id)

    def _default_flags(self) -> dict[str, str]:
        configured = self.config.get("flags", {})
        result = dict(self.DEFAULT_FLAGS)
        for flag in self.FLAGS:
            value = str(configured.get(flag.replace("-", "_"), configured.get(flag, result[flag]))).lower()
            if value in {"allow", "deny"}:
                result[flag] = value
        return result

    def _flag_value(self, key: str, flag: str) -> str:
        region = self._claims().get(key, {})
        flags = region.get("flags", {}) if isinstance(region.get("flags", {}), dict) else {}
        default = self._default_flags().get(flag, "deny")
        return str(flags.get(flag, default)).lower()

    def _flag_denied_at(self, location: Location, flag: str) -> bool:
        if self._in_spawn_protection(location):
            return True
        found = self._region_at(location)
        return bool(found and self._flag_value(found[0], flag) == "deny")

    def _warn(self, player: Player, message: str) -> None:
        key = self._uuid(player)
        now = time.monotonic()
        if now - self.warn_cooldowns.get(key, 0) < 2:
            return
        self.warn_cooldowns[key] = now
        player.send_message(f"{self.PREFIX}§c{message}")

    def _online(self, name: str) -> Player | None:
        wanted = name.casefold()
        return next((player for player in self.server.online_players if player.name.casefold() == wanted), None)

    def _resolve_player(self, name: str) -> tuple[str, str] | None:
        online = self._online(name)
        if online:
            return self._uuid(online), online.name
        names = self.regions.data.setdefault("names", {})
        for player_id, player_name in names.items():
            if str(player_name).casefold() == name.casefold():
                return str(player_id), str(player_name)
        return None

    def _owner_region_at_player(self, player: Player) -> tuple[str, dict[str, Any]] | None:
        found = self._region_at(player.location)
        if found is None:
            return None
        if self._is_admin(player) or str(found[1].get("owner", "")) == self._uuid(player):
            return found
        return None

    def _claim_count(self, player_id: str) -> int:
        return sum(1 for region in self._claims().values() if str(region.get("owner", "")) == player_id)

    def _overlaps(self, world: str, bounds: tuple[int, int, int, int], ignore: str = "") -> bool:
        min_x, max_x, min_z, max_z = bounds
        for key, region in self._claims().items():
            if key == ignore or str(region.get("world", world)) != world:
                continue
            if (min_x <= int(region.get("max_x", region.get("maxX", -1)))
                and max_x >= int(region.get("min_x", region.get("minX", 0)))
                and min_z <= int(region.get("max_z", region.get("maxZ", -1)))
                and max_z >= int(region.get("min_z", region.get("minZ", 0)))):
                return True
        return False

    def _charge(self, player: Player, amount: int) -> bool:
        if amount <= 0:
            return True
        if self.survival is None:
            player.send_message(f"{self.PREFIX}§cДля платных приватов нужна экономика NEXORA_Survival.")
            return False
        try:
            if self.survival.withdraw(player.unique_id, amount):
                return True
        except Exception as exc:
            self.logger.error(f"Ошибка списания за приват: {exc}")
        player.send_message(f"{self.PREFIX}§cНедостаточно монет или экономика недоступна.")
        return False

    def _refund(self, player: Player, amount: int) -> None:
        if amount <= 0 or self.survival is None:
            return
        try:
            self.survival.deposit(player.unique_id, amount)
        except Exception as exc:
            self.logger.error(f"Ошибка возврата за приват: {exc}")

    def _selection_point(self, player: Player, point: tuple[int, int, str], which: str) -> None:
        selection = self.selections.setdefault(self._uuid(player), {})
        selection[which] = point
        player.send_message(f"{self.PREFIX}§aТочка {which} установлена: §fX={point[0]} Z={point[1]}")

    def _set_point_at_player(self, player: Player, which: str) -> None:
        location = player.location
        self._selection_point(player, (location.block_x, location.block_z, self._location_world(location)), which)

    def _create_claim(self, player: Player, name: str) -> None:
        selection = self.selections.get(self._uuid(player), {})
        pos1, pos2 = selection.get("pos1"), selection.get("pos2")
        if not pos1 or not pos2 or pos1[2] != pos2[2]:
            player.send_message(f"{self.PREFIX}§cОтметь две точки: топором ЛКМ/ПКМ или /rg pos1 и /rg pos2.")
            return
        min_x, max_x = sorted((pos1[0], pos2[0]))
        min_z, max_z = sorted((pos1[1], pos2[1]))
        width, depth = max_x - min_x + 1, max_z - min_z + 1
        settings = self.config.get("regions", {})
        if width > int(settings.get("max_width", 256)) or depth > int(settings.get("max_width", 256)) or width * depth > int(settings.get("max_area", 65536)):
            player.send_message(f"{self.PREFIX}§cУчасток слишком большой. Максимум 256×256 блоков.")
            return
        player_id = self._uuid(player)
        admin = self._is_admin(player)
        limit = int(settings.get("admin_claim_limit", 100) if admin else settings.get("claim_limit", 3))
        if self._claim_count(player_id) >= limit:
            player.send_message(f"{self.PREFIX}§cДостигнут лимит приватов: {limit}.")
            return
        world = pos1[2]
        bounds = (min_x, max_x, min_z, max_z)
        if self._overlaps_spawn(world, bounds):
            player.send_message(f"{self.PREFIX}§cНельзя создать приват в защищённой зоне спавна.")
            return
        if self._overlaps(world, bounds):
            player.send_message(f"{self.PREFIX}§cЭтот участок пересекается с другим приватом.")
            return
        clean_name = self._clean(name)[:24] or f"region-{self._claim_count(player_id) + 1}"
        key = f"{player_id}:{clean_name.casefold().replace(' ', '_')}"
        if key in self._claims():
            player.send_message(f"{self.PREFIX}§cУ тебя уже есть приват с таким именем.")
            return
        price = int(settings.get("price", 0))
        if not self._charge(player, price):
            return
        self.regions.data.setdefault("names", {})[player_id] = player.name
        self._claims()[key] = {
            "name": clean_name,
            "owner": player_id,
            "owner_name": player.name,
            "world": world,
            "min_x": min_x,
            "max_x": max_x,
            "min_z": min_z,
            "max_z": max_z,
            "coowners": [],
            "flags": self._default_flags(),
            "price_paid": price,
        }
        self.regions.save()
        self.selections.pop(player_id, None)
        player.send_message(f"{self.PREFIX}§aПриват §f{clean_name} §aсоздан. Размер: §f{width}×{depth}§a.")

    def _unclaim(self, player: Player) -> None:
        found = self._owner_region_at_player(player)
        if found is None:
            player.send_message(f"{self.PREFIX}§cЗдесь нет твоего привата.")
            return
        key, region = found
        if not self._is_admin(player) and str(region.get("owner", "")) != self._uuid(player):
            player.send_message(f"{self.PREFIX}§cОсвободить этот участок может только владелец.")
            return
        paid = int(region.get("price_paid", 0))
        percent = max(0, min(100, int(self.config.get("regions", {}).get("refund_percent", 0))))
        refund = paid * percent // 100 if str(region.get("owner", "")) == self._uuid(player) else 0
        self._claims().pop(key, None)
        self.regions.save()
        self._refund(player, refund)
        player.send_message(f"{self.PREFIX}§aПриват §f{region.get('name', key)} §aудалён.")

    def _expand(self, player: Player, direction: str, amount: int) -> None:
        found = self._owner_region_at_player(player)
        if found is None:
            player.send_message(f"{self.PREFIX}§cВстань в свой приват.")
            return
        key, region = found
        if amount <= 0 or amount > 256:
            player.send_message(f"{self.PREFIX}§cКоличество должно быть от 1 до 256.")
            return
        bounds = {
            "min_x": int(region.get("min_x", 0)),
            "max_x": int(region.get("max_x", 0)),
            "min_z": int(region.get("min_z", 0)),
            "max_z": int(region.get("max_z", 0)),
        }
        if direction == "north":
            bounds["min_z"] -= amount
        elif direction == "south":
            bounds["max_z"] += amount
        elif direction == "east":
            bounds["max_x"] += amount
        elif direction == "west":
            bounds["min_x"] -= amount
        else:
            player.send_message(f"{self.PREFIX}§e/rg expand <north|south|east|west> <блоки>")
            return
        width = bounds["max_x"] - bounds["min_x"] + 1
        depth = bounds["max_z"] - bounds["min_z"] + 1
        settings = self.config.get("regions", {})
        if width > int(settings.get("max_width", 256)) or depth > int(settings.get("max_width", 256)) or width * depth > int(settings.get("max_area", 65536)):
            player.send_message(f"{self.PREFIX}§cПосле расширения участок станет слишком большим.")
            return
        world = str(region.get("world", self.server.level.name))
        new_bounds = (bounds["min_x"], bounds["max_x"], bounds["min_z"], bounds["max_z"])
        if self._overlaps_spawn(world, new_bounds):
            player.send_message(f"{self.PREFIX}§cНельзя расширить приват в защищённую зону спавна.")
            return
        if self._overlaps(world, new_bounds, ignore=key):
            player.send_message(f"{self.PREFIX}§cРасширение пересекает другой приват.")
            return
        old_area = (int(region.get("max_x", 0)) - int(region.get("min_x", 0)) + 1) * (int(region.get("max_z", 0)) - int(region.get("min_z", 0)) + 1)
        added_area = width * depth - old_area
        rate = int(settings.get("expand_price_per_block", 0))
        cost = max(0, added_area * rate)
        if not self._charge(player, cost):
            return
        region.update(bounds)
        region["price_paid"] = int(region.get("price_paid", 0)) + cost
        self.regions.save()
        player.send_message(f"{self.PREFIX}§aПриват расширен на §f{amount} §aблоков.")

    def _transfer(self, player: Player, target_name: str) -> None:
        found = self._owner_region_at_player(player)
        target = self._resolve_player(target_name)
        if found is None or target is None:
            player.send_message(f"{self.PREFIX}§cВстань в свой приват и укажи известного игрока.")
            return
        key, region = found
        if not self._is_admin(player) and str(region.get("owner", "")) != self._uuid(player):
            player.send_message(f"{self.PREFIX}§cПередать приват может только владелец.")
            return
        region["owner"] = target[0]
        region["owner_name"] = target[1]
        self.regions.data.setdefault("names", {})[target[0]] = target[1]
        region["coowners"] = []
        self.regions.save()
        player.send_message(f"{self.PREFIX}§aПриват передан игроку §f{target[1]}§a.")

    def _coowner(self, player: Player, args: list[str]) -> None:
        found = self._owner_region_at_player(player)
        if found is None:
            player.send_message(f"{self.PREFIX}§cВстань в свой приват.")
            return
        key, region = found
        if not self._is_admin(player) and str(region.get("owner", "")) != self._uuid(player):
            player.send_message(f"{self.PREFIX}§cУправлять совладельцами может только владелец.")
            return
        action = args[0].lower() if args else "list"
        coowners = [str(value) for value in region.setdefault("coowners", [])]
        if action == "list":
            names = self.regions.data.setdefault("names", {})
            display = [names.get(value, value[:8]) for value in coowners]
            player.send_message(f"{self.PREFIX}§7Совладельцы: §f{', '.join(display) if display else 'нет'}")
            return
        if len(args) < 2 or action not in {"add", "remove"}:
            player.send_message(f"{self.PREFIX}§e/rg coowner <add|remove|list> [игрок]")
            return
        target = self._resolve_player(args[1])
        if target is None:
            player.send_message(f"{self.PREFIX}§cИгрок не найден. Он должен хотя бы раз зайти на сервер.")
            return
        target_id = target[0]
        if target_id == str(region.get("owner", "")):
            player.send_message(f"{self.PREFIX}§cВладелец уже имеет полный доступ.")
            return
        if action == "add":
            if target_id not in coowners:
                coowners.append(target_id)
        else:
            coowners = [value for value in coowners if value != target_id]
        region["coowners"] = coowners
        self.regions.data.setdefault("names", {})[target_id] = target[1]
        self.regions.save()
        player.send_message(f"{self.PREFIX}§aСписок совладельцев обновлён.")

    def _trust_player(self, player: Player, target_name: str, remove: bool) -> None:
        found = self._owner_region_at_player(player)
        target = self._resolve_player(target_name)
        if found is None or target is None:
            player.send_message(f"{self.PREFIX}§cВстань в свой приват и укажи известного игрока.")
            return
        _key, region = found
        owner_id = str(region.get("owner", ""))
        if not self._is_admin(player) and owner_id != self._uuid(player):
            player.send_message(f"{self.PREFIX}§cДоступ может менять только владелец.")
            return
        trusted = self._trust_data().setdefault(owner_id, [])
        self.regions.data.setdefault("names", {})[target[0]] = target[1]
        if remove:
            trusted[:] = [value for value in trusted if value != target[0]]
        elif target[0] not in trusted:
            trusted.append(target[0])
        self.trust.save()
        player.send_message(f"{self.PREFIX}§aСписок доверенных игроков обновлён.")

    def _set_flag(self, player: Player, args: list[str]) -> None:
        found = self._owner_region_at_player(player)
        if found is None:
            player.send_message(f"{self.PREFIX}§cВстань в свой приват.")
            return
        key, region = found
        if not self._is_admin(player) and str(region.get("owner", "")) != self._uuid(player):
            player.send_message(f"{self.PREFIX}§cМенять флаги может только владелец.")
            return
        if not args:
            player.send_message(f"{self.PREFIX}§6Флаги привата:")
            for flag, (label, description) in self.FLAGS.items():
                player.send_message(f"§e{flag} §8— §7{label}: {description} §8| §f{self._flag_value(key, flag)}")
            return
        flag = args[0].lower()
        value = args[1].lower() if len(args) > 1 else ""
        if flag not in self.FLAGS or value not in {"allow", "deny"}:
            player.send_message(f"{self.PREFIX}§cИспользование: /rg flag <pvp|explosions|fire|mob-grief> <allow|deny>")
            return
        region.setdefault("flags", {})[flag] = value
        self.regions.save()
        player.send_message(f"{self.PREFIX}§aФлаг §f{flag} §aустановлен: §f{value}")

    def _info(self, player: Player) -> None:
        found = self._region_at(player.location)
        if found is None:
            if self._in_spawn_protection(player.location):
                player.send_message(f"{self.PREFIX}§6Ты находишься в защищённой зоне спавна.")
            else:
                player.send_message(f"{self.PREFIX}§7Здесь нет привата. §eЗанять: /rg create")
            return
        key, region = found
        names = self.regions.data.setdefault("names", {})
        owner_id = str(region.get("owner", ""))
        owner_name = str(region.get("owner_name", names.get(owner_id, owner_id[:8])))
        player.send_message(f"§8§m------------------------")
        player.send_message(f"§6§lПРИВАТ §f{region.get('name', key)}")
        player.send_message(f"§7Владелец: §f{owner_name}")
        player.send_message(f"§7Размер: §f{int(region.get('max_x', 0))-int(region.get('min_x', 0))+1}×{int(region.get('max_z', 0))-int(region.get('min_z', 0))+1}")
        player.send_message(f"§7Флаги: §f" + ", ".join(f"{flag}={self._flag_value(key, flag)}" for flag in self.FLAGS))

    def _list(self, player: Player) -> None:
        player_id = self._uuid(player)
        owned = [(key, region) for key, region in self._claims().items() if str(region.get("owner", "")) == player_id]
        player.send_message(f"{self.PREFIX}§6Твои приваты: §f{len(owned)}")
        for key, region in owned[:20]:
            player.send_message(f"§8• §f{region.get('name', key)} §8— §7{region.get('world', '?')} §8[{region.get('min_x', 0)},{region.get('min_z', 0)} → {region.get('max_x', 0)},{region.get('max_z', 0)}]")

    def _help(self, player: Player) -> None:
        lines = [
            "§6§lNEXORA · РЕГИОНЫ",
            "§e/rg wand §8— §7получить топор выделения",
            "§e/rg pos1 §8и §e/rg pos2 §8— §7отметить две точки",
            "§e/rg create [имя] §8— §7создать приват по выделению",
            "§e/rg unclaim §8— §7удалить приват под ногами",
            "§e/rg list §8— §7список твоих приватов",
            "§e/rg info §8— §7информация о привате",
            "§e/rg trust <игрок> §8/ §e/rg untrust <игрок> §8— §7доверие",
            "§e/rg coowner <add|remove|list> [игрок] §8— §7совладельцы",
            "§e/rg expand <north|south|east|west> <блоки> §8— §7расширение",
            "§e/rg transfer <игрок> §8— §7передать приват",
            "§e/rg flag <флаг> <allow|deny> §8— §7настройка защиты",
        ]
        for line in lines:
            player.send_message(line)

    def _open_menu(self, player: Player) -> None:
        labels = (
            "§6Получить топор выделения", "§eПоставить точку 1", "§eПоставить точку 2",
            "§aСоздать приват", "§bИнформация об участке", "§7Мои приваты", "§cУдалить приват",
            "§dДоверенные игроки", "§bСовладельцы", "§6Расширить участок",
            "§eФлаги защиты", "§5Передать приват", "§fПомощь",
        )
        form = ActionForm(
            title="§l§0NEXORA · РЕГИОНЫ",
            content="§7Управляй своим участком. §8Настройки доступа и защиты открываются отдельными меню.",
            on_submit=lambda selected, index: self._menu_action(selected, index),
        )
        for label in labels:
            form.add_button(label)
        player.send_form(form)

    def _menu_action(self, player: Player, index: int) -> None:
        actions = [
            lambda: self._rg_command(player, ["wand"]),
            lambda: self._rg_command(player, ["pos1"]),
            lambda: self._rg_command(player, ["pos2"]),
            lambda: self._rg_command(player, ["create"]),
            lambda: self._rg_command(player, ["info"]),
            lambda: self._rg_command(player, ["list"]),
            lambda: self._rg_command(player, ["unclaim"]),
            lambda: self._open_access_menu(player),
            lambda: self._open_coowner_menu(player),
            lambda: self._open_expand_menu(player),
            lambda: self._open_flags_menu(player),
            lambda: self._open_transfer_menu(player),
            lambda: self._rg_command(player, ["help"]),
        ]
        if 0 <= index < len(actions):
            actions[index]()

    def _open_target_menu(self, player: Player, title: str, action: str | list[str], names: list[str]) -> None:
        targets = list(dict.fromkeys(name for name in names if name and name.casefold() != player.name.casefold()))
        if not targets:
            player.send_message(f"{self.PREFIX}§7Подходящих игроков для выбора нет.")
            self._open_menu(player)
            return
        form = ActionForm(
            title=title,
            content="§7Выбери игрока. §8Проверка прав и существования игрока выполняется при подтверждении.",
            on_submit=lambda selected, index: self._rg_command(
                selected, ([*action, targets[index]] if isinstance(action, list) else [action, targets[index]])
            ) if 0 <= index < len(targets) else None,
        )
        for name in targets:
            form.add_button(f"§f{name}")
        form.add_button("§cЗакрыть")
        player.send_form(form)

    def _open_access_menu(self, player: Player) -> None:
        form = ActionForm(
            title="§l§0ДОСТУП К ПРИВАТУ",
            content="§7Доверенные игроки могут строить в твоих приватах.",
            on_submit=lambda selected, index: (
                self._open_target_menu(selected, "§l§0ДОБАВИТЬ ДОВЕРЕННОГО", "trust",
                                       [target.name for target in self.server.online_players])
                if index == 0 else
                self._open_trusted_remove_menu(selected) if index == 1 else
                self._open_menu(selected) if index == 2 else None
            ),
        )
        for label in ("§aДобавить доверенного игрока", "§cУбрать доверенного игрока", "§7Назад"):
            form.add_button(label)
        player.send_form(form)

    def _open_trusted_remove_menu(self, player: Player) -> None:
        found = self._owner_region_at_player(player)
        if found is None:
            player.send_message(f"{self.PREFIX}§cВстань в свой приват.")
            return
        _key, region = found
        owner_id = str(region.get("owner", ""))
        ids = self._trust_data().get(owner_id, [])
        known = self.regions.data.setdefault("names", {})
        names = [str(known.get(value, value[:8])) for value in ids]
        self._open_target_menu(player, "§l§0УБРАТЬ ДОВЕРЕННОГО", "untrust", names)

    def _open_coowner_menu(self, player: Player) -> None:
        form = ActionForm(
            title="§l§0СОВЛАДЕЛЬЦЫ",
            content="§7Совладельцы имеют расширенные права на конкретный приват.",
            on_submit=lambda selected, index: (
                self._open_target_menu(selected, "§l§0ДОБАВИТЬ СОВЛАДЕЛЬЦА", ["coowner", "add"],
                                       [target.name for target in self.server.online_players])
                if index == 0 else
                self._open_coowner_remove_menu(selected) if index == 1 else
                self._rg_command(selected, ["coowner", "list"]) if index == 2 else
                self._open_menu(selected) if index == 3 else None
            ),
        )
        for label in ("§aДобавить совладельца", "§cУбрать совладельца", "§eПоказать список", "§7Назад"):
            form.add_button(label)
        player.send_form(form)

    def _open_coowner_remove_menu(self, player: Player) -> None:
        found = self._owner_region_at_player(player)
        if found is None:
            player.send_message(f"{self.PREFIX}§cВстань в свой приват.")
            return
        _key, region = found
        known = self.regions.data.setdefault("names", {})
        names = [str(known.get(value, value[:8])) for value in region.get("coowners", [])]
        self._open_target_menu(player, "§l§0УБРАТЬ СОВЛАДЕЛЬЦА", ["coowner", "remove"], names)

    def _open_expand_menu(self, player: Player) -> None:
        choices = [(direction, amount) for amount in (5, 10, 20) for direction in ("north", "south", "east", "west")]
        labels = {"north": "Север", "south": "Юг", "east": "Восток", "west": "Запад"}
        form = ActionForm(
            title="§l§0РАСШИРЕНИЕ ПРИВАТА",
            content="§7Выбери сторону и размер расширения. §8Стоимость рассчитывается по настройкам сервера.",
            on_submit=lambda selected, index: self._rg_command(
                selected, ["expand", choices[index][0], str(choices[index][1])]
            ) if 0 <= index < len(choices) else None,
        )
        for direction, amount in choices:
            form.add_button(f"§e{labels[direction]} §8+ §f{amount} блоков")
        player.send_form(form)

    def _open_flags_menu(self, player: Player) -> None:
        found = self._owner_region_at_player(player)
        if found is None:
            player.send_message(f"{self.PREFIX}§cВстань в свой приват.")
            return
        key, _region = found
        flags = list(self.FLAGS)
        form = ActionForm(
            title="§l§0ФЛАГИ ЗАЩИТЫ",
            content="§7Нажатие переключает выбранный флаг между разрешено и запрещено.",
            on_submit=lambda selected, index: self._rg_command(
                selected, ["flag", flags[index],
                           "allow" if self._flag_value(key, flags[index]) == "deny" else "deny"]
            ) if 0 <= index < len(flags) else None,
        )
        for flag in flags:
            label, _description = self.FLAGS[flag]
            value = self._flag_value(key, flag)
            status = "§aРАЗРЕШЕНО" if value == "allow" else "§cЗАПРЕЩЕНО"
            form.add_button(f"§f{label}\n{status}")
        form.add_button("§7Назад")
        player.send_form(form)

    def _open_transfer_menu(self, player: Player) -> None:
        self._open_target_menu(
            player, "§l§0ПЕРЕДАТЬ ПРИВАТ", "transfer",
            [target.name for target in self.server.online_players],
        )

    def _rg_command(self, sender: CommandSender, args: list[str]) -> bool:
        if not isinstance(sender, Player):
            sender.send_message(f"{self.PREFIX}§cКоманды регионов доступны только игроку.")
            return True
        if not args:
            self._open_menu(sender)
            return True
        action = args[0].lower()
        player = sender
        if action in {"menu", "gui"}:
            self._open_menu(player)
        elif action == "help":
            self._help(player)
        elif action == "wand":
            item = ItemStack("minecraft:wooden_axe", 1)
            meta = item.item_meta
            meta.display_name = self.WAND_NAME
            meta.lore = ["§7ЛКМ — точка 1", "§7ПКМ — точка 2"]
            item.set_item_meta(meta)
            player.inventory.add_item(item)
            player.send_message(f"{self.PREFIX}§aТопор выделения выдан.")
        elif action in {"pos1", "pos2"}:
            self._set_point_at_player(player, action)
        elif action in {"create", "claim"}:
            self._create_claim(player, " ".join(args[1:]))
        elif action == "unclaim":
            self._unclaim(player)
        elif action == "info":
            self._info(player)
        elif action == "list":
            self._list(player)
        elif action == "expand":
            if len(args) < 3:
                player.send_message(f"{self.PREFIX}§e/rg expand <north|south|east|west> <блоки>")
            else:
                try:
                    amount = int(args[2])
                except ValueError:
                    amount = 0
                self._expand(player, args[1].lower(), amount)
        elif action == "transfer":
            if len(args) < 2:
                player.send_message(f"{self.PREFIX}§e/rg transfer <игрок>")
            else:
                self._transfer(player, args[1])
        elif action == "coowner":
            self._coowner(player, args[1:])
        elif action == "trust":
            if len(args) < 2:
                player.send_message(f"{self.PREFIX}§e/rg trust <игрок>")
            else:
                self._trust_player(player, args[1], False)
        elif action == "untrust":
            if len(args) < 2:
                player.send_message(f"{self.PREFIX}§e/rg untrust <игрок>")
            else:
                self._trust_player(player, args[1], True)
        elif action == "flag":
            self._set_flag(player, args[1:])
        else:
            player.send_message(f"{self.PREFIX}§cНеизвестная команда. §e/rg help")
        return True

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        return self._rg_command(sender, args)

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        names = self.regions.data.setdefault("names", {})
        player_id = self._uuid(event.player)
        if names.get(player_id) != event.player.name:
            names[player_id] = event.player.name
            self.regions.save()

    def _deny_build(self, player: Player) -> None:
        self._warn(player, "Этот участок защищён. У тебя нет доступа.")

    @event_handler
    def on_block_break(self, event: BlockBreakEvent) -> None:
        if not self._can_build(event.player, event.block.location):
            event.is_cancelled = True
            self._deny_build(event.player)

    @event_handler
    def on_block_place(self, event: BlockPlaceEvent) -> None:
        if not self._can_build(event.player, event.block.location):
            event.is_cancelled = True
            self._deny_build(event.player)

    @event_handler
    def on_player_interact(self, event: PlayerInteractEvent) -> None:
        player = event.player
        if event.has_block and event.item is not None and event.item.type.id == "minecraft:wooden_axe":
            display_name = event.item.item_meta.display_name or ""
            if display_name == self.WAND_NAME:
                if event.action == PlayerInteractEvent.LEFT_CLICK_BLOCK:
                    which = "pos1"
                elif event.action == PlayerInteractEvent.RIGHT_CLICK_BLOCK:
                    which = "pos2"
                else:
                    return
                block = event.block
                location = block.location
                self._selection_point(player, (location.block_x, location.block_z, self._location_world(location)), which)
                event.is_cancelled = True
                return
        if event.has_block and not self._can_build(player, event.block.location):
            event.is_cancelled = True
            self._deny_build(player)

    @event_handler
    def on_player_interact_actor(self, event: PlayerInteractActorEvent) -> None:
        if not self._can_build(event.player, event.actor.location):
            event.is_cancelled = True
            self._deny_build(event.player)

    @event_handler
    def on_actor_damage(self, event: ActorDamageEvent) -> None:
        victim = event.actor
        attacker = event.damage_source.actor
        if not isinstance(attacker, Player):
            attacker = event.damage_source.damaging_actor
        if isinstance(victim, Player) and isinstance(attacker, Player):
            if self._flag_denied_at(victim.location, "pvp"):
                event.is_cancelled = True
                self._warn(attacker, "PvP запрещено на этом участке.")

    @event_handler
    def on_actor_explode(self, event: ActorExplodeEvent) -> None:
        location = event.location
        actor_type = str(getattr(getattr(event.actor, "type", None), "id", "")).lower()
        mob_explosion = any(value in actor_type for value in ("creeper", "ghast", "wither"))
        if self._flag_denied_at(location, "explosions"):
            event.is_cancelled = True
            return
        flag = "mob-grief" if mob_explosion else "explosions"
        if self._flag_denied_at(location, flag):
            event.block_list = []
            return
        event.block_list = [block for block in event.block_list if not self._flag_denied_at(block.location, flag)]

    @event_handler
    def on_block_explode(self, event: BlockExplodeEvent) -> None:
        location = event.block.location
        if self._flag_denied_at(location, "explosions"):
            event.is_cancelled = True
            return
        event.block_list = [block for block in event.block_list if not self._flag_denied_at(block.location, "explosions")]

    @event_handler
    def on_block_form(self, event: BlockFormEvent) -> None:
        new_type = str(getattr(getattr(event.new_state, "type", None), "id", "")).lower()
        if "fire" in new_type and self._flag_denied_at(event.block.location, "fire"):
            event.is_cancelled = True

    @event_handler
    def on_block_from_to(self, event: BlockFromToEvent) -> None:
        source_domain = self._domain_at(event.block.location)
        target_domain = self._domain_at(event.to_block.location)
        if source_domain != target_domain and (source_domain != "public" or target_domain != "public"):
            event.is_cancelled = True

    def _piston_crosses_domain(self, event: Any) -> bool:
        location = event.block.location
        origin_domain = self._domain_at(location)
        directions = (
            (1, 0, 0), (-1, 0, 0), (0, 0, 1),
            (0, 0, -1), (0, 1, 0), (0, -1, 0),
        )
        # Endstone's piston events do not expose the facing direction. Check
        # the 12-block movement envelope in each axis and stop boundary crossing.
        for vector in directions:
            for step in range(1, 13):
                point = Location(
                    location.dimension,
                    location.x + vector[0] * step,
                    location.y + vector[1] * step,
                    location.z + vector[2] * step,
                )
                if self._domain_at(point) != origin_domain:
                    return True
        return False

    @event_handler
    def on_piston_extend(self, event: BlockPistonExtendEvent) -> None:
        if self._piston_crosses_domain(event):
            event.is_cancelled = True

    @event_handler
    def on_piston_retract(self, event: BlockPistonRetractEvent) -> None:
        if self._piston_crosses_domain(event):
            event.is_cancelled = True
