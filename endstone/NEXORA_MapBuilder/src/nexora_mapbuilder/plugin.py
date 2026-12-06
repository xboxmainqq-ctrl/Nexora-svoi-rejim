from __future__ import annotations

import json
import math
import re
from collections import deque
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import yaml
from endstone import Player
from endstone.command import Command, CommandSender
from endstone.level import Location
from endstone.plugin import Plugin


@dataclass(frozen=True)
class BlockChange:
    x: int
    y: int
    z: int
    block_type: str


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


class NEXORAMapBuilder(Plugin):
    api_version = "0.11"
    soft_depend = ["nexora_core"]
    commands = {
        "mapbuilder": {
            "description": "Сохранённые точки и строительство города Арден.",
            "usages": [
                "/mapbuilder help",
                "/mapbuilder setspawn",
                "/mapbuilder setloc <name>",
                "/mapbuilder locations",
                "/mapbuilder tp <name>",
                "/mapbuilder build arden",
            ],
            "aliases": ["mb", "nexoramb"],
            "permissions": ["nexora.mapbuilder.use"],
        },
    }
    permissions = {
        "nexora.mapbuilder.use": {"description": "Использовать команды MapBuilder.", "default": True},
        "nexora.mapbuilder.admin": {
            "description": "Управление точками и генератором карты NEXORA.",
            "default": "op",
        },
    }

    PREFIX = "§6[NEXORA MapBuilder] §r"
    NAME_PATTERN = re.compile(r"[a-zA-Z0-9_-]{1,32}")
    BLOCK_TYPES = {
        0: "minecraft:air",
        1: "minecraft:stone",
        2: "minecraft:grass_block",
        3: "minecraft:dirt",
        4: "minecraft:cobblestone",
        5: "minecraft:oak_planks",
        7: "minecraft:bedrock",
        9: "minecraft:water",
        12: "minecraft:sand",
        17: "minecraft:oak_log",
        18: "minecraft:oak_leaves",
        20: "minecraft:glass",
        24: "minecraft:sandstone",
        35: "minecraft:white_wool",
        45: "minecraft:brick_block",
        47: "minecraft:bookshelf",
        48: "minecraft:mossy_cobblestone",
        49: "minecraft:obsidian",
        50: "minecraft:torch",
        53: "minecraft:oak_stairs",
        85: "minecraft:oak_fence",
        87: "minecraft:netherrack",
        89: "minecraft:glowstone",
        98: "minecraft:stone_bricks",
        101: "minecraft:iron_bars",
        102: "minecraft:glass_pane",
        126: "minecraft:oak_slab",
        155: "minecraft:quartz_block",
        168: "minecraft:prismarine",
        169: "minecraft:sea_lantern",
    }

    def on_enable(self) -> None:
        self.save_default_config()
        self.store = JsonStore(self.data_folder / "mapbuilder.json")
        self.locations = self.store.data.setdefault("locations", {})
        self.builds = self.store.data.setdefault("builds", {}).setdefault("arden", {})
        self.core = self._get_plugin("nexora_core")
        self.queue: deque[BlockChange] = deque()
        self.task = None
        self.active_dimension = None
        self.active_player: Player | None = None
        self.origin_x = self.origin_y = self.origin_z = 0
        self.clear_x = self.clear_z = 0
        self.clear_y = 0
        self.removed = 0
        self.placed = 0
        self.clearing = False
        for marker in self.builds.values():
            if isinstance(marker, dict) and marker.get("active"):
                marker["active"] = False
        self._import_legacy_locations()
        self.store.save()
        self.logger.info(f"NEXORA MapBuilder 1.0.0 включён. Сохранено точек: {len(self.locations)}.")

    def on_disable(self) -> None:
        self._stop_generation()
        if self.active_player is not None:
            marker = self._build_marker(self.active_dimension.dimension.level.name) if self.active_dimension else None
            if marker is not None:
                marker["active"] = False
        self.store.save()

    def _get_plugin(self, name: str):
        try:
            return self.server.plugin_manager.get_plugin(name)
        except Exception:
            return None

    def _is_admin(self, sender: CommandSender) -> bool:
        if bool(getattr(sender, "is_op", False)):
            return True
        if sender.has_permission("nexora.admin") or sender.has_permission("nexora.mapbuilder.admin"):
            return True
        if isinstance(sender, Player) and self.core is not None:
            try:
                return self.core._staff_rank(sender) in {"admin", "staff"}
            except Exception:
                return False
        return False

    def _import_legacy_locations(self) -> None:
        if self.store.data.get("_legacy_imported"):
            return
        candidates = (self.data_folder / "legacy", self.data_folder, self.data_folder.parent / "NEXORA_MapBuilder")
        source = next((folder / "locations.yml" for folder in candidates if (folder / "locations.yml").exists()), None)
        if source is None:
            self.store.data["_legacy_imported"] = True
            return
        try:
            raw = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
            if isinstance(raw, dict):
                legacy_locations = raw.get("locations", {})
                if isinstance(legacy_locations, dict) and not self.locations:
                    self.locations.update(legacy_locations)
                legacy_builds = raw.get("builds", {})
                if isinstance(legacy_builds, dict) and not self.builds:
                    arden = legacy_builds.get("arden", {})
                    if isinstance(arden, dict):
                        self.builds.update(arden)
                self.store.data["_legacy_imported"] = True
                self.logger.info("Импортированы locations.yml и отметки построек; исходный YAML оставлен без изменений.")
        except (OSError, UnicodeError, yaml.YAMLError, TypeError, ValueError) as exc:
            self.logger.error(f"Не удалось импортировать locations.yml: {exc}")

    def _build_marker(self, world: str) -> dict[str, Any]:
        marker = self.builds.setdefault(world, {})
        if not isinstance(marker, dict):
            marker = {}
            self.builds[world] = marker
        return marker

    @staticmethod
    def _world_name(player: Player) -> str:
        return player.location.dimension.level.name

    def _save_location(self, sender: CommandSender, name: str) -> None:
        if not isinstance(sender, Player):
            sender.send_message(f"{self.PREFIX}§cЭта команда доступна только в игре.")
            return
        if not self.NAME_PATTERN.fullmatch(name):
            sender.send_message(f"{self.PREFIX}§cИмя: латиница, цифры, _ или -, от 1 до 32 символов.")
            return
        location = sender.location
        self.locations[name.lower()] = {
            "world": location.dimension.level.name,
            "dimension": location.dimension.name,
            "x": location.x,
            "y": location.y,
            "z": location.z,
            "yaw": location.yaw,
            "pitch": location.pitch,
        }
        self.store.save()
        sender.send_message(f"{self.PREFIX}§aТочка §f{name.lower()} §aсохранена.")

    def _list_locations(self, sender: CommandSender) -> None:
        if not self.locations:
            sender.send_message(f"{self.PREFIX}§eСохранённых точек пока нет.")
            return
        sender.send_message(f"{self.PREFIX}§6Сохранённые точки NEXORA:")
        for name in sorted(self.locations):
            sender.send_message(f"§e• §f{name}")

    def _teleport_to(self, sender: CommandSender, name: str) -> None:
        if not isinstance(sender, Player):
            sender.send_message(f"{self.PREFIX}§cТелепорт доступен только игроку.")
            return
        if not self.NAME_PATTERN.fullmatch(name):
            sender.send_message(f"{self.PREFIX}§cНекорректное имя точки.")
            return
        value = self.locations.get(name.lower())
        if not isinstance(value, dict):
            sender.send_message(f"{self.PREFIX}§cТочка не найдена.")
            return
        level = self.server.level
        if str(value.get("world", level.name)) != level.name:
            sender.send_message(f"{self.PREFIX}§cМир этой точки сейчас недоступен.")
            return
        try:
            dimension_name = str(value.get("dimension", "overworld")).lower().replace("minecraft:", "")
            dimension = level.get_dimension(dimension_name)
            if dimension is None:
                raise ValueError("dimension unavailable")
            destination = Location(
                dimension,
                float(value["x"]),
                float(value["y"]),
                float(value["z"]),
                float(value.get("pitch", 0)),
                float(value.get("yaw", 0)),
            )
            sender.teleport(destination)
            sender.send_message(f"{self.PREFIX}§aТелепортация к §f{name.lower()}§a.")
        except (KeyError, TypeError, ValueError, RuntimeError) as exc:
            self.logger.warning(f"Не удалось телепортировать к точке {name}: {exc}")
            sender.send_message(f"{self.PREFIX}§cНе удалось прочитать координаты точки.")

    def _put_point(self, name: str, dimension: Any, x: float, y: float, z: float, yaw: float, pitch: float) -> None:
        self.locations[name] = {
            "world": dimension.level.name,
            "dimension": dimension.name,
            "x": x,
            "y": y,
            "z": z,
            "yaw": yaw,
            "pitch": pitch,
        }

    def _build_arden(self, player: Player) -> None:
        if self.task is not None and not self.task.is_cancelled:
            player.send_message(f"{self.PREFIX}§cГенератор уже работает.")
            return
        location = player.location
        dimension = location.dimension
        world = dimension.level.name
        marker = self._build_marker(world)
        if marker.get("complete"):
            player.send_message(f"{self.PREFIX}§eАрден в этом мире уже отмечен как построенный. Повторный запуск заблокирован.")
            return
        self.active_dimension = dimension
        self.active_player = player
        self.origin_x = location.block_x
        self.origin_y = max(5, location.block_y)
        self.origin_z = location.block_z
        self.queue.clear()
        self.placed = 0
        self.removed = 0
        self.clearing = True
        self.clear_x = -int(self.config.get("generation", {}).get("clear_radius", 60))
        self.clear_z = self.clear_x
        self.clear_y = self.origin_y
        marker.update({
            "active": True,
            "complete": False,
            "originX": self.origin_x,
            "originY": self.origin_y,
            "originZ": self.origin_z,
        })
        self.store.save()
        player.send_message(f"{self.PREFIX}§eЭтап 1/2: очищаю круглую площадку радиусом 60 блоков.")
        player.send_message("§cВнимание: область внутри круга будет очищена от деревьев, воды, гор и построек!")
        self.task = self.server.scheduler.run_task(self, self._generation_tick, delay=1, period=1)

    def _generation_tick(self) -> None:
        if self.active_dimension is None:
            self._stop_generation()
            return
        settings = self.config.get("generation", {})
        clear_radius = int(settings.get("clear_radius", 60))
        clear_top = int(settings.get("clear_top_y", 127))
        if self.clearing:
            budget = int(settings.get("clear_budget_per_tick", 1200))
            while budget > 0:
                dx, dz = self.clear_x, self.clear_z
                if dx * dx + dz * dz <= clear_radius * clear_radius:
                    wx, wz = self.origin_x + dx, self.origin_z + dz
                    if self.clear_y <= clear_top:
                        block = self.active_dimension.get_block_at(wx, self.clear_y, wz)
                        if block.type.id != "minecraft:air":
                            block.set_type("minecraft:air", apply_physics=False)
                            self.removed += 1
                        self.clear_y += 1
                        budget -= 1
                        continue
                    self.queue.append(BlockChange(wx, self.origin_y - 1, wz, "minecraft:stone"))
                self.clear_y = self.origin_y
                self.clear_z += 1
                if self.clear_z > clear_radius:
                    self.clear_z = -clear_radius
                    self.clear_x += 1
                if self.clear_x > clear_radius:
                    self.clearing = False
                    self._queue_arden()
                    if self._is_online(self.active_player):
                        self.active_player.send_message(f"{self.PREFIX}§aПлощадка очищена. §eНачинаю строительство города.")
                    break
                budget -= 1
            if self.removed > 0 and self.removed % 50000 < int(settings.get("clear_budget_per_tick", 1200)):
                if self._is_online(self.active_player):
                    self.active_player.send_message(f"§e[Арден] Удалено блоков: §f{self.removed}")
            return

        budget = int(settings.get("place_budget_per_tick", 400))
        while budget > 0 and self.queue:
            change = self.queue.popleft()
            block = self.active_dimension.get_block_at(change.x, change.y, change.z)
            if block.type.id != change.block_type:
                block.set_type(change.block_type, apply_physics=False)
            self.placed += 1
            budget -= 1

        if not self.queue:
            world = self.active_dimension.level.name
            marker = self._build_marker(world)
            marker["complete"] = True
            marker["active"] = False
            marker["queuedBlocks"] = self.placed
            self._put_point("spawn", self.active_dimension, self.origin_x, self.origin_y + 1, self.origin_z, 0, 0)
            self._put_point("castle", self.active_dimension, self.origin_x - 30, self.origin_y + 1, self.origin_z - 29, 0, 0)
            self._put_point("market", self.active_dimension, self.origin_x + 23, self.origin_y + 1, self.origin_z - 29, 0, 0)
            self._put_point("arena", self.active_dimension, self.origin_x, self.origin_y + 1, self.origin_z + 43, 0, 0)
            self._put_point("sanctuary", self.active_dimension, self.origin_x - 34, self.origin_y + 1, self.origin_z + 25, 0, 0)
            self.store.save()
            if self._is_online(self.active_player):
                self.active_player.send_message(f"{self.PREFIX}§aГород Арден построен! Установлено блоков: §f{self.placed}")
            self._stop_generation()
        elif self.placed > 0 and self.placed % 10000 < budget + 1:
            if self._is_online(self.active_player):
                self.active_player.send_message(f"§6[Арден] §eПоставлено: §f{self.placed} §7| в очереди: §f{len(self.queue)}")

    def _is_online(self, player: Player | None) -> bool:
        if player is None:
            return False
        key = str(player.unique_id)
        return any(str(online.unique_id) == key for online in self.server.online_players)

    def _stop_generation(self) -> None:
        if self.task is not None:
            self.task.cancel()
        self.task = None
        self.active_dimension = None
        self.active_player = None
        self.clearing = False
        self.queue.clear()

    def _b(self, x: int, y: int, z: int, legacy_id: int) -> None:
        block_type = self.BLOCK_TYPES.get(legacy_id)
        if block_type is not None:
            self.queue.append(BlockChange(x, y, z, block_type))

    def _fill(self, x1: int, y1: int, z1: int, x2: int, y2: int, z2: int, legacy_id: int) -> None:
        for x in range(x1, x2 + 1):
            for y in range(y1, y2 + 1):
                for z in range(z1, z2 + 1):
                    self._b(x, y, z, legacy_id)

    def _ring(self, cx: int, y: int, cz: int, radius: int, legacy_id: int) -> None:
        for x in range(-radius, radius + 1):
            for z in range(-radius, radius + 1):
                if abs(x) == radius or abs(z) == radius:
                    self._b(cx + x, y, cz + z, legacy_id)

    def _lamp(self, x: int, y: int, z: int) -> None:
        self._fill(x, y, z, x, y + 3, z, 98)
        self._b(x, y + 4, z, 89)
        self._b(x, y + 5, z, 50)

    def _queue_arden(self) -> None:
        x0, y0, z0 = self.origin_x, self.origin_y, self.origin_z
        for x in range(-58, 59):
            for z in range(-58, 59):
                if x * x + z * z > 3364:
                    continue
                self._b(x0 + x, y0 - 1, z0 + z, 1)
                if abs(x) <= 3 or abs(z) <= 3:
                    self._b(x0 + x, y0, z0 + z, 4)
                    continue
                if abs(x) >= 54 or abs(z) >= 54:
                    continue
                self._b(x0 + x, y0, z0 + z, 2)
        self._plaza(x0, y0, z0)
        self._castle(x0 - 30, y0, z0 - 29)
        self._market_house(x0 + 23, y0, z0 - 29, 15, 13)
        self._market_house(x0 + 39, y0, z0 - 13, 13, 15)
        self._market_house(x0 + 23, y0, z0 + 5, 15, 13)
        self._sanctuary(x0 - 34, y0, z0 + 25)
        self._guild(x0 + 31, y0, z0 + 28)
        self._arena(x0, y0, z0 + 43)
        self._perimeter(x0, y0, z0)
        self._avenue_trees(x0, y0, z0)
        marker = self._build_marker(self.active_dimension.level.name)
        marker["queuedBlocks"] = len(self.queue)
        self.store.save()

    def _plaza(self, x: int, y: int, z: int) -> None:
        self._fill(x - 13, y, z - 13, x + 13, y, z + 13, 98)
        self._ring(x, y + 1, z, 12, 155)
        self._ring(x, y + 1, z, 9, 168)
        self._ring(x, y + 1, z, 6, 155)
        self._fill(x - 4, y + 1, z - 4, x + 4, y + 1, z + 4, 169)
        self._fill(x - 3, y + 2, z - 3, x + 3, y + 2, z + 3, 9)
        self._fill(x - 1, y + 3, z - 1, x + 1, y + 7, z + 1, 155)
        self._fill(x - 2, y + 7, z - 2, x + 2, y + 9, z + 2, 168)
        self._b(x, y + 10, z, 89)
        for dx, dz in ((-10, -10), (10, -10), (-10, 10), (10, 10)):
            self._lamp(x + dx, y + 1, z + dz)
        for a in range(-2, 3):
            self._b(x + a, y + 2, z - 3, 20)
            self._b(x + a, y + 2, z + 3, 20)

    def _shell(self, x: int, y: int, z: int, sx: int, sz: int, wall: int, roof: int) -> None:
        self._fill(x, y, z, x + sx - 1, y + 5, z + sz - 1, wall)
        self._fill(x + 1, y + 1, z + 1, x + sx - 2, y + 4, z + sz - 2, 0)
        self._fill(x + 1, y, z + 1, x + sx - 2, y, z + sz - 2, 5)
        for xx in range(x + 2, x + sx - 2, 4):
            self._b(xx, y + 2, z, 20)
            self._b(xx, y + 2, z + sz - 1, 20)
        for zz in range(z + 2, z + sz - 2, 4):
            self._b(x, y + 2, zz, 20)
            self._b(x + sx - 1, y + 2, zz, 20)
        for layer in range(3):
            inset = layer
            self._fill(x + inset, y + 6 + layer, z + inset, x + sx - 1 - inset, y + 6 + layer, z + sz - 1 - inset, roof)
        self._fill(x + sx // 2 - 1, y + 9, z + sz // 2 - 1, x + sx // 2 + 1, y + 11, z + sz // 2 + 1, wall)
        self._b(x + sx // 2, y + 12, z + sz // 2, 89)
        self._fill(x + sx // 2 - 1, y + 1, z - 2, x + sx // 2 + 1, y + 3, z - 1, 98)
        self._fill(x + sx // 2, y + 1, z, x + sx // 2, y + 2, z, 0)
        for xx in range(x + 2, x + sx - 2, 5):
            self._lamp(xx, y, z - 2)

    def _castle(self, x: int, y: int, z: int) -> None:
        self._shell(x, y, z, 27, 23, 98, 98)
        for cx, cz in ((0, 0), (23, 0), (0, 19), (23, 19)):
            self._fill(x + cx, y + 1, z + cz, x + cx + 3, y + 17, z + cz + 3, 98)
            self._fill(x + cx + 1, y + 3, z + cz + 1, x + cx + 2, y + 15, z + cz + 2, 0)
            self._fill(x + cx - 1, y + 18, z + cz - 1, x + cx + 4, y + 19, z + cz + 4, 155)
            self._b(x + cx + 1, y + 20, z + cz + 1, 89)
        self._fill(x + 10, y + 1, z + 9, x + 16, y + 4, z + 13, 155)
        self._fill(x + 11, y + 2, z + 10, x + 15, y + 3, z + 12, 0)
        for xx in range(x + 4, x + 23, 3):
            self._b(xx, y + 8, z + 11, 50)
        self._fill(x + 5, y + 1, z + 5, x + 9, y + 1, z + 8, 2)
        self._fill(x + 17, y + 1, z + 5, x + 21, y + 1, z + 8, 2)
        for i in range(1, 9):
            self._fill(x + 12 - i, y + i, z - 2 - i, x + 14 + i, y + i, z - 1 - i, 98)

    def _market_house(self, x: int, y: int, z: int, sx: int, sz: int) -> None:
        self._shell(x, y, z, sx, sz, 45, 35)
        self._fill(x + 2, y + 1, z + 1, x + sx - 3, y + 1, z + 2, 5)
        for xx in range(x + 2, x + sx - 2, 3):
            self._b(xx, y + 3, z - 1, 35)
            self._b(xx + 1, y + 3, z - 1, 35)
            self._b(xx, y + 4, z - 1, 5)
        self._fill(x + 3, y + 2, z + sz - 3, x + sx - 4, y + 3, z + sz - 3, 47)

    def _sanctuary(self, x: int, y: int, z: int) -> None:
        self._shell(x, y, z, 25, 19, 17, 18)
        for n in range(2):
            px = x + 3 + n * 11
            self._fill(px, y + 1, z + 3, px + 8, y + 1, z + 14, 2)
            self._fill(px, y + 2, z + 3, px + 8, y + 3, z + 3, 85)
            self._fill(px, y + 2, z + 14, px + 8, y + 3, z + 14, 85)
            self._fill(px, y + 2, z + 3, px, y + 3, z + 14, 85)
            self._fill(px + 8, y + 2, z + 3, px + 8, y + 3, z + 14, 85)
            self._fill(px + 3, y + 2, z + 8, px + 5, y + 2, z + 10, 9)
            for i in range(3):
                self._b(px + 2 + i * 2, y + 2, z + 5, 18)

    def _guild(self, x: int, y: int, z: int) -> None:
        self._shell(x, y, z, 19, 19, 98, 155)
        self._fill(x + 6, y + 1, z + 6, x + 12, y + 20, z + 12, 98)
        self._fill(x + 7, y + 2, z + 7, x + 11, y + 18, z + 11, 0)
        for h in range(4, 18, 4):
            self._fill(x + 7, y + h, z + 7, x + 11, y + h, z + 11, 5)
            self._b(x + 9, y + h + 1, z + 9, 89)
        for h in range(3, 18, 3):
            self._b(x + 6, y + h, z + 9, 20)
            self._b(x + 12, y + h, z + 9, 20)
        self._fill(x + 5, y + 21, z + 5, x + 13, y + 21, z + 13, 155)
        self._b(x + 9, y + 22, z + 9, 89)

    def _arena(self, x: int, y: int, z: int) -> None:
        for radius in range(17, 11, -1):
            self._ring(x, y + 1, z, radius, 98)
        self._fill(x - 11, y, z - 11, x + 11, y, z + 11, 12)
        for radius in range(12, 17):
            self._ring(x, y + 2, z, radius, 98)
            self._ring(x, y + 3, z, radius, 155)
        for dx, dz in ((-16, -16), (16, -16), (-16, 16), (16, 16)):
            self._fill(x + dx - 1, y + 1, z + dz - 1, x + dx + 1, y + 9, z + dz + 1, 98)
            self._fill(x + dx - 2, y + 10, z + dz - 2, x + dx + 2, y + 10, z + dz + 2, 155)
            self._b(x + dx, y + 11, z + dz, 89)
        for i in range(-8, 9, 4):
            self._lamp(x + i, y + 1, z - 14)
            self._lamp(x + i, y + 1, z + 14)
        self._fill(x - 3, y + 1, z - 3, x + 3, y + 1, z + 3, 4)
        self._b(x, y + 2, z, 169)

    def _perimeter(self, x: int, y: int, z: int) -> None:
        for i in range(-54, 55):
            for h in range(1, 6):
                self._b(x + i, y + h, z - 54, 98)
                self._b(x + i, y + h, z + 54, 98)
                self._b(x - 54, y + h, z + i, 98)
                self._b(x + 54, y + h, z + i, 98)
            if i % 4 == 0:
                self._b(x + i, y + 6, z - 54, 155)
                self._b(x + i, y + 6, z + 54, 155)
                self._b(x - 54, y + 6, z + i, 155)
                self._b(x + 54, y + 6, z + i, 155)
        for gx, gz in ((0, -54), (0, 54), (-54, 0), (54, 0)):
            gx, gz = x + gx, z + gz
            self._fill(gx - 4, y + 1, gz - 1, gx + 4, y + 5, gz + 1, 0)
            for side in (-6, 6):
                self._fill(gx + side - 1, y + 1, gz - 2, gx + side + 1, y + 12, gz + 2, 98)
                self._fill(gx + side - 2, y + 13, gz - 3, gx + side + 2, y + 13, gz + 3, 155)
                self._b(gx + side, y + 14, gz, 89)

    def _avenue_trees(self, x: int, y: int, z: int) -> None:
        for t in range(-44, 45, 11):
            for sx, sz in ((-7, 0), (7, 0), (0, -7), (0, 7)):
                tx = x + sx + (t if sz == 0 else 0)
                tz = z + sz + (t if sx == 0 else 0)
                self._fill(tx, y + 1, tz, tx, y + 4, tz, 17)
                self._fill(tx - 2, y + 4, tz - 2, tx + 2, y + 6, tz + 2, 18)
                self._fill(tx - 1, y + 7, tz - 1, tx + 1, y + 7, tz + 1, 18)

    def _help(self, sender: CommandSender) -> None:
        sender.send_message("§6§lNEXORA MapBuilder")
        sender.send_message("§e/mapbuilder setspawn §7— сохранить спавн")
        sender.send_message("§e/mapbuilder setloc <имя> §7— сохранить точку")
        sender.send_message("§e/mapbuilder locations §7— список точек")
        sender.send_message("§e/mapbuilder tp <имя> §7— телепортироваться")
        sender.send_message("§e/mapbuilder build arden §7— очистить площадку и построить Арден")

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if not self._is_admin(sender):
            sender.send_message(f"{self.PREFIX}§cНедостаточно прав.")
            return True
        if not args or args[0].lower() == "help":
            self._help(sender)
            return True
        action = args[0].lower()
        if action == "setspawn":
            self._save_location(sender, "spawn")
        elif action == "setloc":
            if len(args) < 2:
                sender.send_message(f"{self.PREFIX}§c/mapbuilder setloc <имя>")
            else:
                self._save_location(sender, args[1])
        elif action == "locations":
            self._list_locations(sender)
        elif action == "tp":
            if len(args) < 2:
                sender.send_message(f"{self.PREFIX}§c/mapbuilder tp <имя>")
            else:
                self._teleport_to(sender, args[1])
        elif action == "build":
            if not isinstance(sender, Player):
                sender.send_message(f"{self.PREFIX}§cСтроительство запускается из игры.")
            else:
                district = args[1].lower() if len(args) > 1 else "arden"
                if district != "arden":
                    sender.send_message(f"{self.PREFIX}§cДоступно: /mapbuilder build arden")
                else:
                    self._build_arden(sender)
        else:
            self._help(sender)
        return True
