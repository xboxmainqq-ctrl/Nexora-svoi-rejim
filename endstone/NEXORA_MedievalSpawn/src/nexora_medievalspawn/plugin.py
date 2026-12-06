import json
import math
import time
from pathlib import Path
from uuid import UUID

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import PlayerJoinEvent, PlayerRespawnEvent, event_handler
from endstone.level import Location
from endstone.plugin import Plugin


class NEXORAMedievalSpawn(Plugin):
    """Incremental medieval town generator following the original NEXORA spawn layout."""

    api_version = "0.11"
    commands = {
        "spawnbuild": {
            "description": "Построить средневековый спавн NEXORA вокруг игрока.",
            "usages": ["/spawnbuild [confirm]"],
            "permissions": ["nexora.medievalspawn.build"],
        },
    }
    permissions = {
        "nexora.medievalspawn.build": {"description": "Строительство средневекового спавна.", "default": "op"},
    }

    HALF = 64
    WALL = 52
    CLEAR_H = 56
    HEIGHT_NEEDED = 60
    DEPTH_NEEDED = 6
    SPAWN_X = 0
    SPAWN_Z = 15

    def on_enable(self) -> None:
        self.save_default_config()
        self.spawn_path = self.data_folder / "spawn.json"
        self.seen_path = self.data_folder / "seen_players.json"
        self.spawn = self._read_spawn()
        self.seen_players = self._read_seen_players()
        self.building = False
        self.steps = []
        self.step_index = 0
        self.builder_id = ""
        self.level = None
        self.dimension = None
        self.origin = (0, 0, 0)
        self.register_events(self)
        self.logger.info("NEXORA MedievalSpawn включён. Используй /spawnbuild.")

    def on_disable(self) -> None:
        self.server.scheduler.cancel_tasks(self)
        self.building = False

    def _read_spawn(self):
        if not self.spawn_path.is_file():
            return None
        try:
            value = json.loads(self.spawn_path.read_text(encoding="utf-8"))
            return value if isinstance(value, dict) and value.get("world") else None
        except (OSError, UnicodeError, json.JSONDecodeError):
            return None

    def _read_seen_players(self) -> set[str]:
        if not self.seen_path.is_file():
            return set()
        try:
            payload = json.loads(self.seen_path.read_text(encoding="utf-8"))
            seen = set()
            for value in payload if isinstance(payload, list) else []:
                try:
                    seen.add(str(UUID(str(value))))
                except (ValueError, TypeError, AttributeError):
                    continue
            return seen
        except (OSError, UnicodeError, json.JSONDecodeError, TypeError, ValueError):
            return set()

    def _save_seen_players(self) -> None:
        temporary = self.seen_path.with_suffix(".json.tmp")
        temporary.write_text(json.dumps(sorted(self.seen_players), ensure_ascii=False, indent=2), encoding="utf-8")
        temporary.replace(self.seen_path)

    def _save_spawn(self) -> None:
        temporary = self.spawn_path.with_suffix(".json.tmp")
        temporary.write_text(json.dumps(self.spawn, ensure_ascii=False, indent=2), encoding="utf-8")
        temporary.replace(self.spawn_path)

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if command.name.lower() != "spawnbuild":
            return False
        if not isinstance(sender, Player):
            sender.send_message("§6✦ NEXORA §8» §cКоманду можно использовать только в игре.")
            return True
        if not sender.has_permission("nexora.medievalspawn.build"):
            sender.send_message("§6✦ NEXORA §8» §cНет прав.")
            return True
        if self.building:
            sender.send_message("§6✦ NEXORA §8» §eСпавн уже строится, подождите.")
            return True
        loc = sender.location
        gy = math.floor(loc.y) - 1
        ox, oz = math.floor(loc.x), math.floor(loc.z)
        if gy < self.DEPTH_NEEDED + 4 or gy + self.HEIGHT_NEEDED > 250:
            sender.send_message(f"§6✦ NEXORA §8» §cНужно место на {self.HEIGHT_NEEDED} блоков вверх. Встань на землю на высоте 10–180.")
            return True
        if not args or args[0].lower() != "confirm":
            size = self.HALF * 2 + 1
            sender.send_message(f"§6✦ NEXORA §8» §eСпавн займёт квадрат §f{size}×{size} §eблоков вокруг тебя.")
            sender.send_message("§6✦ NEXORA §8» §cВНИМАНИЕ: всё в области будет очищено, включая постройки. Сделай резервную копию мира.")
            sender.send_message("§6✦ NEXORA §8» §aВстань в центр и подтверди: §f/spawnbuild confirm")
            return True
        self.level = sender.level
        self.dimension = sender.dimension
        self.origin = (ox, gy, oz)
        self.builder_id = str(sender.unique_id)
        self._prepare_steps()
        self.building = True
        sender.send_message("§6✦ NEXORA §8» §aНачинаю строительство средневекового города и замка. Это займёт время.")
        self.server.broadcast_message("§6✦ NEXORA §8» §eНачато строительство средневекового спавна. Не заходите в область 129×129.")
        self.server.scheduler.run_task(self, self._run_steps, delay=1, period=1)
        return True

    def _prepare_steps(self) -> None:
        self.steps = [lambda x=x: self._terrain_row(x) for x in range(-self.HALF, self.HALF + 1)]
        self.steps.extend([
            self._walls, self._corner_towers, self._gates, self._streets, self._plaza,
            self._houses, self._tavern, self._market_stalls, self._well, self._smithy,
            self._windmill, self._field, self._castle, self._decorate,
        ])
        self.step_index = 0

    def _run_steps(self) -> None:
        if not self.building:
            return
        try:
            for _ in range(2):
                if self.step_index >= len(self.steps):
                    break
                self.steps[self.step_index]()
                self.step_index += 1
            percent = self.step_index * 100 // len(self.steps)
            if percent in {20, 40, 60, 80}:
                player = self.server.get_player(UUID(self.builder_id))
                if player:
                    player.send_message(f"§7Средневековый спавн готов на §f{percent}%")
            if self.step_index >= len(self.steps):
                self._finish()
        except Exception as exc:
            self.logger.error(f"Ошибка при строительстве MedievalSpawn: {exc}")
            player = self.server.get_player(UUID(self.builder_id))
            if player:
                player.send_message("§cОшибка при строительстве. Подробности в консоли.")
            self.building = False
            self.server.scheduler.cancel_tasks(self)

    def _set(self, x: int, y: int, z: int, material: str) -> None:
        block = self.dimension.get_block_at(self.origin[0] + x, self.origin[1] + y, self.origin[2] + z)
        if block.type != material:
            block.set_type(material, False)

    def _fill(self, x1: int, y1: int, z1: int, x2: int, y2: int, z2: int, material: str) -> None:
        for x in range(min(x1, x2), max(x1, x2) + 1):
            for y in range(min(y1, y2), max(y1, y2) + 1):
                for z in range(min(z1, z2), max(z1, z2) + 1):
                    self._set(x, y, z, material)

    @staticmethod
    def _hash(x: int, z: int, salt: int) -> int:
        mask = 0xFFFFFFFF
        h = (x * 374761393 + z * 668265263 + salt * 2147483647) & mask
        h = ((h ^ (h >> 13)) * 1274126177) & mask
        h ^= h >> 16
        return (h & 0x7FFFFFFF) % 100

    def _terrain_row(self, x: int) -> None:
        ox, gy, oz = self.origin
        for z in range(-self.HALF, self.HALF + 1):
            for y in range(1, self.CLEAR_H + 1):
                block = self.dimension.get_block_at(ox + x, gy + y, oz + z)
                if block.type != "minecraft:air":
                    block.set_type("minecraft:air", False)
            m = max(abs(x), abs(z))
            if 56 <= m <= 59:
                self._set(x, 0, z, "minecraft:air")
                for y in (-1, -2, -3):
                    self._set(x, y, z, "minecraft:water")
                self._set(x, -4, z, "minecraft:sand")
            elif m in {55, 60}:
                self._set(x, 0, z, "minecraft:stone_bricks")
                for y in (-1, -2, -3):
                    self._set(x, y, z, "minecraft:stone_bricks")
                self._set(x, -4, z, "minecraft:dirt")
            else:
                self._set(x, 0, z, "minecraft:grass_block")
                for y in (-1, -2, -3, -4):
                    self._set(x, y, z, "minecraft:dirt")
            for y in range(-5, -41, -1):
                block = self.dimension.get_block_at(ox + x, gy + y, oz + z)
                if block.type in {"minecraft:air", "minecraft:water", "minecraft:oak_leaves", "minecraft:oak_log", "minecraft:short_grass"}:
                    block.set_type("minecraft:dirt", False)
                else:
                    break

    def _walls(self) -> None:
        for x in range(-self.WALL - 1, self.WALL + 2):
            for z in range(-self.WALL - 1, self.WALL + 2):
                m = max(abs(x), abs(z))
                if not self.WALL - 1 <= m <= self.WALL + 1:
                    continue
                for y in range(1, 9):
                    self._set(x, y, z, "minecraft:stone_bricks")
                along = z if abs(x) >= abs(z) else x
                if m == self.WALL + 1:
                    self._set(x, 9, z, "minecraft:stone_bricks")
                    if along % 2 == 0:
                        self._set(x, 10, z, "minecraft:stone_bricks")
                if m == self.WALL - 1:
                    self._set(x, 9, z, "minecraft:dark_oak_fence")
                if m == self.WALL and along % 8 == 3:
                    self._set(x, 9, z, "minecraft:torch")
        for t in range(-48, 49, 12):
            if abs(t) <= 4:
                continue
            for y in range(1, 10):
                for x, z in ((t, self.WALL - 2), (t, -(self.WALL - 2)), (self.WALL - 2, t), (-(self.WALL - 2), t)):
                    self._set(x, y, z, "minecraft:stone_bricks")
            for x, z in ((t, self.WALL - 2), (t, -(self.WALL - 2)), (self.WALL - 2, t), (-(self.WALL - 2), t)):
                self._set(x, 10, z, "minecraft:stone_brick_slab")

    def _tower(self, cx: int, cz: int, radius: int, height: int) -> None:
        for dx in range(-radius, radius + 1):
            for dz in range(-radius, radius + 1):
                d = math.sqrt(dx * dx + dz * dz)
                if d > radius:
                    continue
                shell = d >= radius - 1.5
                for y in range(1, height + 1):
                    if shell:
                        material = "minecraft:stone_bricks"
                        if (y in {5, 6, 12, 13}) and abs(dx) == abs(dz) and dx:
                            material = "minecraft:glass"
                        self._set(cx + dx, y, cz + dz, material)
                    else:
                        self._set(cx + dx, y, cz + dz, "minecraft:air")
                if not shell:
                    self._set(cx + dx, 0, cz + dz, "minecraft:cobblestone")
                    for fy in (8, 15):
                        self._set(cx + dx, fy, cz + dz, "minecraft:spruce_planks")
        for y in range(1, height):
            self._set(cx + radius - 2, y, cz, "minecraft:ladder")
        for dx in range(-radius - 1, radius + 2):
            for dz in range(-radius - 1, radius + 2):
                if math.sqrt(dx * dx + dz * dz) <= radius + 0.8:
                    self._set(cx + dx, height + 1, cz + dz, "minecraft:stone_brick_slab")
        self._cone(cx, cz, height + 2, radius + 1)

    def _cone(self, cx: int, cz: int, y0: int, radius: int) -> None:
        for layer in range(radius + 1):
            r = radius - layer
            for dx in range(-r, r + 1):
                for dz in range(-r, r + 1):
                    if dx * dx + dz * dz <= r * r:
                        self._set(cx + dx, y0 + layer, cz + dz, "minecraft:dark_oak_planks" if layer == radius else "minecraft:dark_oak_stairs")

    def _corner_towers(self) -> None:
        for sx in (-1, 1):
            for sz in (-1, 1):
                cx, cz = sx * self.WALL, sz * self.WALL
                self._tower(cx, cz, 6, 17)
                for y in range(26, 31):
                    self._set(cx, y, cz, "minecraft:dark_oak_fence")
                self._set(cx, 31, cz, "minecraft:glowstone")
                for dx in range(1, 4):
                    self._set(cx + dx, 29, cz, "minecraft:red_wool" if sx == sz else "minecraft:blue_wool")

    @staticmethod
    def _rotate(u: int, w: int, rot: int) -> tuple[int, int]:
        rot %= 4
        if rot == 1:
            return -w, u
        if rot == 2:
            return -u, -w
        if rot == 3:
            return w, -u
        return u, w

    def _gate(self, rot: int, bx: int, bz: int) -> None:
        for u in range(-7, 8):
            for w in range(-3, 3):
                x, z = self._rotate(u, w, rot)
                x += bx
                z += bz
                for y in range(1, 13):
                    if -2 <= u <= 2 and 0 <= y <= 5:
                        self._set(x, y, z, "minecraft:air")
                        continue
                    if abs(u) >= 6 or y >= 7:
                        self._set(x, y, z, "minecraft:stone_bricks")
                if abs(u) in {3, 4}:
                    self._set(x, 13, z, "minecraft:stone_bricks")
        for w in range(3, 9):
            for u in range(-3, 4):
                x, z = self._rotate(u, w, rot)
                self._set(bx + x, 0, bz + z, "minecraft:spruce_planks")
                if u in {-3, 3}:
                    self._set(bx + x, 1, bz + z, "minecraft:spruce_fence")
        for u in (-5, 5):
            for y in range(1, 18):
                x, z = self._rotate(u, 0, rot)
                self._set(bx + x, y, bz + z, "minecraft:stone_bricks")
            x, z = self._rotate(u, 0, rot)
            self._cone(bx + x, bz + z, 18, 4)

    def _gates(self) -> None:
        self._gate(0, 0, self.WALL)
        self._gate(1, -self.WALL, 0)
        self._gate(3, self.WALL, 0)

    def _streets(self) -> None:
        for t in range(-49, 50):
            for width in range(-2, 3):
                self._set(width, 0, t, "minecraft:gravel" if (t + width) % 7 == 0 else "minecraft:cobblestone")
                self._set(t, 0, width, "minecraft:gravel" if (t + width) % 7 == 0 else "minecraft:cobblestone")
        for x in range(-48, 49):
            for z in range(-48, 49):
                if 15 <= max(abs(x), abs(z)) <= 17:
                    self._set(x, 0, z, "minecraft:stone_bricks")
        for sx in (-1, 1):
            for sz in (-1, 1):
                for offset in range(11, 51, 11):
                    self._lamp(sx * offset, sz * offset)

    def _lamp(self, x: int, z: int) -> None:
        self._fill(x, 1, z, x, 3, z, "minecraft:dark_oak_fence")
        self._set(x, 4, z, "minecraft:glowstone")

    def _plaza(self) -> None:
        self._fill(-9, 0, -9, 9, 0, 9, "minecraft:stone_bricks")
        for x in range(-11, 12):
            for z in range(-11, 12):
                if max(abs(x), abs(z)) in {10, 11}:
                    self._set(x, 0, z, "minecraft:stone_brick_slab")
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if math.sqrt(dx * dx + dz * dz) <= 3.2:
                    self._set(dx, 0, dz, "minecraft:stone_bricks")
                    if math.sqrt(dx * dx + dz * dz) <= 2:
                        self._set(dx, 1, dz, "minecraft:water")
        self._fill(-1, 1, -1, 1, 3, 1, "minecraft:stone_bricks")
        self._set(0, 4, 0, "minecraft:sea_lantern")

    def _house(self, bx: int, bz: int, rot: int, width: int, depth: int, floors: int, plaster: str, roof: str) -> None:
        half = width // 2
        height = floors * 4
        for u in range(-half, half + 1):
            for w in range(depth):
                x, z = self._rotate(u, w, rot)
                x += bx
                z += bz
                self._set(x, 0, z, "minecraft:spruce_planks")
                for y in range(1, height + 1):
                    side = abs(u) == half or w in {0, depth - 1}
                    if not side:
                        self._set(x, y, z, "minecraft:air")
                    elif y == 1:
                        self._set(x, y, z, "minecraft:cobblestone")
                    else:
                        material = "minecraft:dark_oak_log" if abs(u) == half and w in {0, depth - 1} else plaster
                        if y in {2, 3} and w in {0, depth - 1} and u % 3 == 0 and u != 0:
                            material = "minecraft:glass_pane"
                        if u == 0 and w == 0 and y <= 2:
                            material = "minecraft:air"
                        self._set(x, y, z, material)
        for floor in range(1, floors):
            y = floor * 4
            for u in range(-half + 1, half):
                for w in range(1, depth - 1):
                    x, z = self._rotate(u, w, rot)
                    self._set(bx + x, y, bz + z, "minecraft:spruce_planks")
        # steep gable roof, with dark timber ridge and contrasting trim
        for layer in range(4):
            y = height + 1 + layer
            inset = layer
            for u in range(-half - 1 + inset, half + 2 - inset):
                for w in range(-1, depth + 1):
                    x, z = self._rotate(u, w, rot)
                    self._set(bx + x, y, bz + z, roof)
        for u in (-half - 1, half + 1):
            for y in range(height + 1, height + 5):
                x, z = self._rotate(u, 0, rot)
                self._set(bx + x, y, bz + z, "minecraft:dark_oak_planks")

    def _houses(self) -> None:
        houses = [
            (-21, -5, 2, 9, 10, 2, "minecraft:white_terracotta", "minecraft:bricks"),
            (-31, -5, 2, 9, 9, 2, "minecraft:light_gray_terracotta", "minecraft:dark_oak_planks"),
            (-41, -5, 2, 9, 11, 2, "minecraft:yellow_terracotta", "minecraft:spruce_planks"),
            (21, -5, 2, 9, 10, 2, "minecraft:orange_terracotta", "minecraft:dark_oak_planks"),
            (-21, 5, 0, 9, 10, 2, "minecraft:yellow_terracotta", "minecraft:bricks"),
            (-31, 5, 0, 9, 9, 1, "minecraft:white_terracotta", "minecraft:bricks"),
            (-41, 5, 0, 9, 10, 2, "minecraft:orange_terracotta", "minecraft:dark_oak_planks"),
            (21, 5, 0, 9, 10, 2, "minecraft:light_gray_terracotta", "minecraft:bricks"),
            (31, 5, 0, 9, 9, 2, "minecraft:white_terracotta", "minecraft:spruce_planks"),
            (41, 5, 0, 9, 10, 2, "minecraft:yellow_terracotta", "minecraft:bricks"),
            (5, 20, 3, 9, 10, 2, "minecraft:light_gray_terracotta", "minecraft:bricks"),
            (5, 31, 3, 9, 9, 2, "minecraft:orange_terracotta", "minecraft:dark_oak_planks"),
            (5, 42, 3, 9, 10, 1, "minecraft:white_terracotta", "minecraft:spruce_planks"),
            (5, -21, 3, 9, 9, 2, "minecraft:yellow_terracotta", "minecraft:bricks"),
            (-5, 20, 1, 9, 10, 2, "minecraft:orange_terracotta", "minecraft:dark_oak_planks"),
            (-5, 31, 1, 9, 9, 2, "minecraft:white_terracotta", "minecraft:bricks"),
            (-5, 42, 1, 9, 10, 2, "minecraft:light_gray_terracotta", "minecraft:spruce_planks"),
            (-5, -21, 1, 9, 9, 2, "minecraft:yellow_terracotta", "minecraft:dark_oak_planks"),
        ]
        for args in houses:
            self._house(*args)

    def _tavern(self) -> None:
        self._house(35, -5, 2, 13, 14, 2, "minecraft:red_terracotta", "minecraft:dark_oak_planks")
        self._fill(32, 1, -5, 38, 2, -5, "minecraft:oak_planks")
        self._fill(33, 5, -5, 37, 5, -5, "minecraft:dark_oak_planks")
        self._set(35, 6, -5, "minecraft:lantern")

    def _stall(self, bx: int, bz: int, rot: int, c1: str, c2: str) -> None:
        for u in (-2, 2):
            for w in (0, 3):
                x, z = self._rotate(u, w, rot)
                self._fill(bx + x, 1, bz + z, bx + x, 3, bz + z, "minecraft:spruce_fence")
        for u in range(-3, 4):
            color = c1 if u % 2 == 0 else c2
            for w in range(-1, 4):
                x, z = self._rotate(u, w, rot)
                self._set(bx + x, 4, bz + z, color)
        for u in range(-2, 3):
            x, z = self._rotate(u, 1, rot)
            self._set(bx + x, 1, bz + z, "minecraft:spruce_planks")
        x, z = self._rotate(0, 2, rot)
        self._set(bx + x, 1, bz + z, "minecraft:chest")

    def _market_stalls(self) -> None:
        self._stall(-18, -9, 0, "minecraft:red_wool", "minecraft:white_wool")
        self._stall(-18, 9, 2, "minecraft:blue_wool", "minecraft:white_wool")
        self._stall(18, -9, 0, "minecraft:orange_wool", "minecraft:white_wool")
        self._stall(18, 9, 2, "minecraft:lime_wool", "minecraft:white_wool")

    def _well(self) -> None:
        cx, cz = -24, 40
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                d = math.sqrt(dx * dx + dz * dz)
                if d <= 2.5:
                    self._set(cx + dx, 0, cz + dz, "minecraft:stone_bricks")
                if 1.2 < d <= 2.5:
                    self._set(cx + dx, 1, cz + dz, "minecraft:cobblestone")
                elif d <= 1.2:
                    self._set(cx + dx, 0, cz + dz, "minecraft:water")
        for u in (-2, 2):
            self._fill(cx + u, 2, cz, cx + u, 4, cz, "minecraft:dark_oak_fence")
        self._fill(cx - 2, 5, cz - 1, cx + 2, 5, cz + 1, "minecraft:dark_oak_planks")

    def _smithy(self) -> None:
        bx, bz = -30, 28
        self._fill(bx - 4, 0, bz - 2, bx + 4, 0, bz + 6, "minecraft:cobblestone")
        for y in range(1, 5):
            for u in range(-4, 5):
                self._set(bx + u, y, bz + 6, "minecraft:stone_bricks")
            for w in range(-1, 6):
                self._set(bx - 4, y, bz + w, "minecraft:stone_bricks")
                self._set(bx + 4, y, bz + w, "minecraft:stone_bricks")
        for u in (-4, 4):
            self._fill(bx + u, 1, bz - 2, bx + u, 4, bz - 2, "minecraft:spruce_log")
        self._fill(bx - 4, 5, bz - 2, bx + 4, 5, bz + 6, "minecraft:dark_oak_planks")
        self._set(bx - 2, 1, bz + 5, "minecraft:furnace")
        self._set(bx + 1, 1, bz + 3, "minecraft:anvil")
        self._set(bx + 3, 1, bz + 3, "minecraft:cauldron")
        self._set(bx + 3, 1, bz + 1, "minecraft:crafting_table")
        self._set(bx, 4, bz, "minecraft:glowstone")

    def _windmill(self) -> None:
        cx, cz = 32, 28
        for y in range(1, 15):
            radius = max(1, 4 - y // 6)
            for dx in range(-4, 5):
                for dz in range(-4, 5):
                    d = math.sqrt(dx * dx + dz * dz)
                    if d <= radius and d >= radius - 1:
                        self._set(cx + dx, y, cz + dz, "minecraft:white_terracotta")
                    elif d < radius - 1:
                        self._set(cx + dx, y, cz + dz, "minecraft:air")
        self._cone(cx, cz, 15, 5)
        self._fill(cx, 12, cz - 6, cx, 12, cz - 5, "minecraft:spruce_log")
        for i in range(1, 9):
            for dx, dy in ((i, 1), (-i, 1), (0, i), (0, -i)):
                self._set(cx + dx, 12 + dy, cz - 7, "minecraft:white_wool")

    def _field(self) -> None:
        for x in range(22, 43):
            for z in range(38, 47):
                if (x + z) % 3 == 0:
                    self._set(x, 0, z, "minecraft:water")
                else:
                    self._set(x, 0, z, "minecraft:farmland")
                    self._set(x, 1, z, "minecraft:wheat")

    def _castle(self) -> None:
        side, front = 22, -31
        self._fill(-side + 2, 0, -50, side - 2, 0, front - 2, "minecraft:grass_block")
        for z in range(front - 1, -39, -1):
            for x in range(-3, 4):
                self._set(x, 0, z, "minecraft:cobblestone" if abs(x) < 3 else "minecraft:stone_bricks")
        # Outer walls and front gate
        for x in range(-side - 1, side + 2):
            for z in range(front - 1, front + 2):
                for y in range(1, 12):
                    self._set(x, y, z, "minecraft:stone_bricks")
                if x % 2 == 0:
                    self._set(x, 13, z, "minecraft:stone_bricks")
        for sign in (-1, 1):
            for z in range(front - 1, -53, -1):
                for x in (sign * (side - 1), sign * side, sign * (side + 1)):
                    for y in range(1, 12):
                        self._set(x, y, z, "minecraft:stone_bricks")
                    if z % 2 == 0:
                        self._set(x, 13, z, "minecraft:stone_bricks")
        # Front gate opening
        self._fill(-3, 1, front - 1, 3, 5, front + 1, "minecraft:air")
        self._fill(-3, 0, front - 4, 3, 0, front + 3, "minecraft:stone_bricks")
        # corner towers and main keep
        for sign in (-1, 1):
            self._tower(sign * side, front, 6, 22)
        self._tower(-10, -44, 5, 25)
        self._tower(10, -44, 5, 25)
        self._fill(-9, 1, -44, 9, 18, -35, "minecraft:stone_bricks")
        self._fill(-7, 2, -43, 7, 16, -36, "minecraft:air")
        self._fill(-8, 19, -45, 8, 19, -34, "minecraft:dark_oak_planks")
        self._cone(0, -40, 20, 10)
        for x in (-15, 15):
            self._fill(x, 1, -42, x, 4, -42, "minecraft:dark_oak_fence")
            self._set(x, 5, -42, "minecraft:glowstone")

    def _tree(self, x: int, z: int, height: int, spruce: bool = False) -> None:
        log = "minecraft:spruce_log" if spruce else "minecraft:oak_log"
        leaves = "minecraft:spruce_leaves" if spruce else "minecraft:oak_leaves"
        for y in range(1, height + 1):
            self._set(x, y, z, log)
        top = height
        for y in range(top - 2, top + 3):
            radius = 2 if y < top + 1 else 1
            for dx in range(-radius, radius + 1):
                for dz in range(-radius, radius + 1):
                    if abs(dx) + abs(dz) <= radius + 1:
                        self._set(x + dx, y, z + dz, leaves)

    def _decorate(self) -> None:
        for x in range(-self.HALF, self.HALF + 1):
            for z in range(-self.HALF, self.HALF + 1):
                m = max(abs(x), abs(z))
                if 55 <= m <= 60:
                    continue
                ground = self.dimension.get_block_at(self.origin[0] + x, self.origin[1], self.origin[2] + z)
                above = self.dimension.get_block_at(self.origin[0] + x, self.origin[1] + 1, self.origin[2] + z)
                if ground.type != "minecraft:grass_block" or above.type != "minecraft:air":
                    continue
                h = self._hash(x, z, 77)
                if m > 60 and h < 12:
                    self._tree(x, z, 5 + h % 3, spruce=h % 5 == 0)
                elif h < 24:
                    self._set(x, 1, z, "minecraft:short_grass")
                elif h < 28:
                    self._set(x, 1, z, "minecraft:poppy" if h % 2 else "minecraft:dandelion")

    def _finish(self) -> None:
        self.building = False
        ox, gy, oz = self.origin
        sx, sy, sz = ox + self.SPAWN_X + 0.5, gy + 1, oz + self.SPAWN_Z + 0.5
        self.spawn = {
            "world": self.level.name, "dimension": self.dimension.name,
            "x": sx, "y": sy, "z": sz, "yaw": 180.0, "pitch": 0.0,
        }
        self._save_spawn()
        player = self.server.get_player(UUID(self.builder_id))
        if player:
            player.send_message("§6✦ NEXORA §8» §aСредневековый город с замком построен! Точка спавна сохранена.")
            player.teleport(Location(self.dimension, sx, sy, sz, 0, 180))
        self.server.broadcast_message("§6✦ NEXORA §8» §aНовый средневековый спавн открыт!")
        self.server.scheduler.cancel_tasks(self)

    def _teleport_online_player(self, player_id: str) -> None:
        try:
            player = self.server.get_player(UUID(player_id))
        except (ValueError, TypeError):
            player = None
        if player is not None:
            self._teleport_to_spawn(player)

    def _teleport_to_spawn(self, player: Player) -> None:
        if not self.spawn or self.spawn.get("world") != player.level.name:
            return
        try:
            dimension = player.level.get_dimension(str(self.spawn.get("dimension", "overworld")))
            destination = Location(
                dimension, float(self.spawn["x"]), float(self.spawn["y"]), float(self.spawn["z"]),
                float(self.spawn.get("pitch", 0)), float(self.spawn.get("yaw", 0)),
            )
            player.teleport(destination)
        except Exception as exc:
            self.logger.warning(f"Не удалось отправить {player.name} на средневековый спавн: {exc}")

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        player_id = str(event.player.unique_id)
        if player_id in self.seen_players:
            return
        self.seen_players.add(player_id)
        self._save_seen_players()
        if self.spawn and self.config.get("force_spawn", True):
            self.server.scheduler.run_task(self, lambda: self._teleport_online_player(player_id), delay=20)

    @event_handler
    def on_player_respawn(self, event: PlayerRespawnEvent) -> None:
        if self.spawn and self.config.get("force_spawn", True):
            player_id = str(event.player.unique_id)
            self.server.scheduler.run_task(self, lambda: self._teleport_online_player(player_id), delay=1)
