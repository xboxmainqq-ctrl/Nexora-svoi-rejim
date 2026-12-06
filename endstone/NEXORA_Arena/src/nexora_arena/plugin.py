import math
import random
import time
from uuid import UUID

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import (
    BlockBreakEvent, BlockPlaceEvent, PlayerMoveEvent, PlayerTeleportEvent, event_handler,
)
from endstone.level import Location
from endstone.plugin import Plugin


class NEXORAArena(Plugin):
    """NEXORA round arena, incremental builder, join/leave and invisible movement barrier."""

    api_version = "0.11"
    commands = {
        "arena": {
            "description": "Управление большой круглой ареной NEXORA.",
            "usages": ["/arena <join|leave|info|build|setspawn|on|off>"],
            "permissions": ["nexora.arena.use"],
        },
    }
    permissions = {
        "nexora.arena.use": {"description": "Использование арены.", "default": True},
        "nexora.arena.admin": {"description": "Строительство и управление барьером.", "default": "op"},
        "nexora.arena.bypass": {"description": "Игнорирование барьера и защиты арены.", "default": "op"},
    }

    FLOOR_R = 50.5
    ROWS = 12
    STANDS_R = FLOOR_R + ROWS
    PROMENADE_R = STANDS_R + 3
    WALL_R = PROMENADE_R + 2
    APRON_R = WALL_R + 3
    OUTER_R = APRON_R + 3
    BARRIER_R = 68
    CEILING = 50
    WALL_H = 24
    HALF = 74
    CLEAR_H = 62
    HEIGHT_NEEDED = CLEAR_H + 2
    DEPTH_NEEDED = 6

    def on_enable(self) -> None:
        self.save_default_config()
        cfg = self.config
        self.world_name = str(cfg.get("world", ""))
        self.dimension_name = str(cfg.get("dimension", "overworld"))
        self.cx = int(cfg.get("center_x", 0))
        self.cy = int(cfg.get("center_y", 0))
        self.cz = int(cfg.get("center_z", 0))
        self.radius = int(cfg.get("radius", self.BARRIER_R))
        self.ceiling = int(cfg.get("ceiling", self.CEILING))
        self.active = bool(cfg.get("active", False)) and bool(self.world_name)
        self.spawn_set = bool(cfg.get("spawn_set", False))
        self.spawn_world = str(cfg.get("spawn_world", ""))
        self.spawn_dimension = str(cfg.get("spawn_dimension", "overworld"))
        self.spawn_x = float(cfg.get("spawn_x", 0))
        self.spawn_y = float(cfg.get("spawn_y", 0))
        self.spawn_z = float(cfg.get("spawn_z", 0))
        self.spawn_yaw = float(cfg.get("spawn_yaw", 0))
        self.spawn_pitch = float(cfg.get("spawn_pitch", 0))
        self.previous: dict[str, Location] = {}
        self.crossing: set[str] = set()
        self.last_warn: dict[str, float] = {}
        self.building = False
        self._build_x = -self.HALF
        self._build_player = ""
        self._build_dimension = None
        self._build_level = None
        self._build_origin = (0, 0, 0)
        self.register_events(self)
        self.logger.info(f"NEXORA Arena включён: {'активна' if self.active else 'ещё не построена'}.")

    def on_disable(self) -> None:
        self.server.scheduler.cancel_tasks(self)
        self.previous.clear()
        self.crossing.clear()

    def _save(self) -> None:
        values = {
            "world": self.world_name, "dimension": self.dimension_name,
            "center_x": self.cx, "center_y": self.cy, "center_z": self.cz,
            "radius": self.radius, "ceiling": self.ceiling, "active": self.active,
            "spawn_set": self.spawn_set, "spawn_world": self.spawn_world,
            "spawn_dimension": self.spawn_dimension, "spawn_x": self.spawn_x,
            "spawn_y": self.spawn_y, "spawn_z": self.spawn_z,
            "spawn_yaw": self.spawn_yaw, "spawn_pitch": self.spawn_pitch,
        }
        for key, value in values.items():
            self.config[key] = value
        self.save_config()

    def _admin(self, sender: CommandSender) -> bool:
        return sender.has_permission("nexora.arena.admin")

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if command.name.lower() != "arena":
            return False
        action = args[0].lower() if args else "info"
        if action == "info":
            if not self.active:
                sender.send_message("§cАрена ещё не построена. Администратор: §f/arena build")
            else:
                sender.send_message(f"§c⚔ NEXORA §8» §aАрена активна: §f{self.world_name} §7центр {self.cx}, {self.cy}, {self.cz}")
                sender.send_message(f"§7Барьер: радиус §f{self.radius}§7, потолок §f{self.ceiling}§7. Команды: §f/arena join§7, §f/arena leave")
            return True
        if action == "build":
            return self._build_command(sender, args)
        if action in {"on", "off"}:
            if not self._admin(sender):
                sender.send_message("§cНедостаточно прав.")
                return True
            if not self.world_name:
                sender.send_message("§cСначала построй арену: /arena build")
                return True
            self.active = action == "on"
            self._save()
            sender.send_message("§aБарьер арены включён." if self.active else "§eБарьер арены выключен.")
            return True
        if action == "setspawn":
            return self._set_spawn(sender)
        if action == "join":
            return self._join(sender)
        if action == "leave":
            return self._leave(sender)
        sender.send_message("§e/arena join|leave|info|build|setspawn|on|off")
        return True

    def _build_command(self, sender: CommandSender, args: list[str]) -> bool:
        if not isinstance(sender, Player):
            sender.send_message("§cСтроительство запускается только из игры.")
            return True
        if not self._admin(sender):
            sender.send_message("§cНедостаточно прав.")
            return True
        if self.building:
            sender.send_message("§eАрена уже строится.")
            return True
        if len(args) < 2 or args[1].lower() != "confirm":
            size = self.HALF * 2 + 1
            sender.send_message(f"§cВНИМАНИЕ: /arena build confirm сотрёт и перестроит квадрат {size}×{size} блоков вокруг тебя.")
            sender.send_message(f"§7Будет очищено до {self.CLEAR_H} блоков вверх; опорные слои займут до 3 блоков вниз. Сделай резервную копию мира.")
            sender.send_message("§eВстань в центр будущей арены и подтверди: §f/arena build confirm")
            return True
        loc = sender.location
        ground_y = math.floor(loc.y) - 1
        if ground_y < self.DEPTH_NEEDED + 4 or ground_y + self.HEIGHT_NEEDED > 250:
            sender.send_message("§cСлишком низко или высоко. Встань на землю примерно на высоте 10–180.")
            return True
        self._build_dimension = sender.dimension
        self._build_level = sender.level
        self._build_origin = (math.floor(loc.x), ground_y, math.floor(loc.z))
        self._build_x = -self.HALF
        self._build_player = str(sender.unique_id)
        self.building = True
        self.active = False
        self.server.broadcast_message("§c⚔ NEXORA §8» §eНачато строительство арены. Не заходите в область постройки.")
        self.logger.warning(f"Arena build started by {sender.name} at {self._build_origin} in {sender.level.name}/{sender.dimension.name}")
        self.server.scheduler.run_task(self, self._build_step, delay=1, period=1)
        return True

    def _build_step(self) -> None:
        if not self.building:
            return
        try:
            ox, gy, oz = self._build_origin
            self._build_row(self._build_x, ox, gy, oz)
            self._build_x += 1
            completed = self._build_x + self.HALF
            if completed in {30, 60, 90, 120}:
                player = self.server.get_player(UUID(self._build_player))
                if player:
                    player.send_message(f"§7Строительство арены: §f{completed * 100 // (self.HALF * 2 + 1)}%")
            if self._build_x > self.HALF:
                self._build_decorations(ox, gy, oz)
                self._finish_build()
        except Exception as exc:
            self.logger.error(f"Ошибка строительства арены: {exc}")
            player = self.server.get_player(UUID(self._build_player))
            if player:
                player.send_message("§cОшибка строительства. Подробности в консоли; барьер оставлен выключенным.")
            self.building = False
            self.server.scheduler.cancel_tasks(self)

    def _set(self, x: int, y: int, z: int, block_type: str) -> None:
        block = self._build_dimension.get_block_at(x, y, z)
        if block.type != block_type:
            block.set_type(block_type, False)

    def _build_row(self, x: int, ox: int, gy: int, oz: int) -> None:
        for z in range(-self.HALF, self.HALF + 1):
            radius = math.sqrt(x * x + z * z)
            if radius > self.OUTER_R:
                continue
            wx, wz = ox + x, oz + z
            for y in range(1, self.CLEAR_H + 1):
                block = self._build_dimension.get_block_at(wx, gy + y, wz)
                if block.type != "minecraft:air":
                    block.set_type("minecraft:air", False)
            if radius <= self.FLOOR_R:
                self._build_floor(wx, gy, wz, x, z, radius)
            elif radius <= self.STANDS_R:
                k = min(self.ROWS - 1, int(radius - self.FLOOR_R))
                height = k + 1
                for y in range(height):
                    self._set(wx, gy + y, wz, "minecraft:stone_bricks")
                self._set(wx, gy + height, wz, "minecraft:stone_brick_stairs")
                self._support(wx, gy, wz, 3, "minecraft:stone")
            elif radius <= self.PROMENADE_R:
                for y in range(13):
                    self._set(wx, gy + y, wz, "minecraft:stone_bricks")
                if (x + z) & 1:
                    self._set(wx, gy + 12, wz, "minecraft:cobblestone")
            elif radius <= self.WALL_R:
                angle = math.degrees(math.atan2(z, x)) % 360
                gate = min(abs(angle - a) for a in (0, 90, 180, 270, 360)) <= 4 and 51 <= radius <= 68
                for y in range(self.WALL_H + 1):
                    if gate and 1 <= y <= 4:
                        continue
                    self._set(wx, gy + y, wz, "minecraft:stone_bricks")
                if int(angle) % 12 == 0:
                    for y in range(15, 20):
                        self._set(wx, gy + y, wz, "minecraft:iron_bars")
                if (x // 2 + z // 2) % 2 == 0:
                    self._set(wx, gy + self.WALL_H + 1, wz, "minecraft:stone_bricks")
                self._support(wx, gy, wz, 3, "minecraft:stone")
            elif radius <= self.APRON_R:
                material = "minecraft:stone_bricks" if radius > self.APRON_R - 0.6 else ("minecraft:cobblestone" if (x * 31 + z * 17) % 5 else "minecraft:gravel")
                self._set(wx, gy, wz, material)
                self._support(wx, gy, wz, 3, "minecraft:stone")
            else:
                self._set(wx, gy, wz, "minecraft:grass_block")
                self._support(wx, gy, wz, 4, "minecraft:dirt")

    def _build_floor(self, wx: int, gy: int, wz: int, x: int, z: int, radius: float) -> None:
        material = "minecraft:sand"
        if radius <= 5.5:
            material = "minecraft:quartz_block" if ((x + z) & 1) == 0 else "minecraft:red_terracotta"
        elif radius <= 7:
            material = "minecraft:stone_bricks"
        elif (20 <= radius < 21.5) or (34 <= radius < 35.5) or (47.5 <= radius < 48.5):
            material = "minecraft:red_terracotta"
        elif (21.5 <= radius < 22.5) or (35.5 <= radius < 36.5) or (48.5 <= radius < 49.3):
            material = "minecraft:white_terracotta"
        elif radius >= 49.3:
            material = "minecraft:stone_bricks"
        elif (x * 31 + z * 17) % 100 < 14:
            material = "minecraft:sandstone"
        self._set(wx, gy, wz, material)
        self._support(wx, gy, wz, 3, "minecraft:stone")

    def _support(self, x: int, y: int, z: int, depth: int, material: str) -> None:
        for dy in range(1, depth + 1):
            self._set(x, y - dy, z, material)

    def _build_decorations(self, ox: int, gy: int, oz: int) -> None:
        # Four gate tunnels and eight compact watchtowers follow the original arena's cardinal layout.
        for side in range(4):
            for depth in range(51, 69):
                for width in range(-3, 4):
                    x, z = self._rotate(width, depth, side)
                    wx, wz = ox + x, oz + z
                    self._set(wx, gy, wz, "minecraft:stone_bricks")
                    for y in range(1, 5):
                        for dx in (-3, 3):
                            gx, gz = self._rotate(dx, depth, side)
                            self._set(ox + gx, gy + y, oz + gz, "minecraft:stone_bricks")
                    for width2 in range(-3, 4):
                        rx, rz = self._rotate(width2, depth, side)
                        self._set(ox + rx, gy + 5, oz + rz, "minecraft:stone_bricks")
                for depth2 in range(54, 68, 4):
                    x, z = self._rotate(0, depth2, side)
                    self._set(ox + x, gy + 6, oz + z, "minecraft:glowstone")
        for index in range(8):
            angle = math.radians(22.5 + 45 * index)
            cx = round(69 * math.cos(angle))
            cz = round(69 * math.sin(angle))
            for dx in range(-3, 4):
                for dz in range(-3, 4):
                    if dx * dx + dz * dz > 12:
                        continue
                    for y in range(1, 29):
                        edge = abs(dx) == 3 or abs(dz) == 3
                        if edge or y == 1:
                            self._set(ox + cx + dx, gy + y, oz + cz + dz, "minecraft:stone_bricks")
                    self._set(ox + cx + dx, gy + 29, oz + cz + dz, "minecraft:dark_oak_planks")
            self._set(ox + cx, gy + 30, oz + cz, "minecraft:glowstone")
            flag = "minecraft:red_wool" if index % 2 == 0 else "minecraft:blue_wool"
            for y in range(31, 35):
                self._set(ox + cx, gy + y, oz + cz, "minecraft:dark_oak_fence")
            for dx in range(1, 4):
                self._set(ox + cx + dx, gy + 33, oz + cz, flag)
        # Central plinth and lamps.
        for x in range(-3, 4):
            for z in range(-3, 4):
                if x * x + z * z <= 12:
                    self._set(ox + x, gy + 1, oz + z, "minecraft:stone_bricks")
        for x in (-5, 5):
            for z in (-5, 5):
                for y in range(1, 4):
                    self._set(ox + x, gy + y, oz + z, "minecraft:stone_bricks")
                self._set(ox + x, gy + 4, oz + z, "minecraft:sea_lantern")

    @staticmethod
    def _rotate(x: int, z: int, side: int) -> tuple[int, int]:
        if side == 0:
            return x, z
        if side == 1:
            return -z, x
        if side == 2:
            return -x, -z
        return z, -x

    def _finish_build(self) -> None:
        self.building = False
        self.world_name = self._build_level.name
        self.dimension_name = self._build_dimension.name
        self.cx, self.cy, self.cz = self._build_origin
        self.radius = self.BARRIER_R
        self.ceiling = self.CEILING
        self.active = True
        self.spawn_set = True
        self.spawn_world = self.world_name
        self.spawn_dimension = self.dimension_name
        self.spawn_x, self.spawn_y, self.spawn_z = self.cx + 0.5, self.cy + 4, self.cz + 8.5
        self.spawn_yaw = 0
        self.spawn_pitch = 0
        self._save()
        player = self.server.get_player(UUID(self._build_player))
        if player:
            player.send_message("§aАрена построена! Барьер включён. Войти: §f/arena join§a, выйти: §f/arena leave")
            self._teleport_allowed(player, self._saved_spawn())
        self.server.broadcast_message("§c⚔ NEXORA §8» §aКруглая арена построена и открыта!")
        self.server.scheduler.cancel_tasks(self)

    def _saved_spawn(self):
        level = self.server.level
        dimension = level.get_dimension(self.spawn_dimension)
        return Location(dimension, self.spawn_x, self.spawn_y, self.spawn_z, self.spawn_pitch, self.spawn_yaw)

    def _set_spawn(self, sender: CommandSender) -> bool:
        if not isinstance(sender, Player):
            sender.send_message("§cТолько в игре.")
            return True
        if not self._admin(sender):
            sender.send_message("§cНедостаточно прав.")
            return True
        if not self._inside(sender.location):
            sender.send_message("§cУстановить точку можно только внутри активной арены.")
            return True
        loc = sender.location
        self.spawn_set = True
        self.spawn_world = sender.level.name
        self.spawn_dimension = sender.dimension.name
        self.spawn_x, self.spawn_y, self.spawn_z = loc.x, loc.y, loc.z
        self.spawn_yaw, self.spawn_pitch = loc.yaw, loc.pitch
        self._save()
        sender.send_message("§aТочка появления арены сохранена.")
        return True

    def _join(self, sender: CommandSender) -> bool:
        if not isinstance(sender, Player):
            sender.send_message("§cТолько в игре.")
            return True
        if not self.active:
            sender.send_message("§cАрена сейчас недоступна.")
            return True
        if self._inside(sender.location):
            sender.send_message("§eТы уже на арене.")
            return True
        loc = sender.location
        self.previous[str(sender.unique_id)] = Location(sender.dimension, loc.x, loc.y, loc.z, loc.pitch, loc.yaw)
        if self.spawn_set and self.spawn_world == self.world_name and self.spawn_dimension == self.dimension_name:
            destination = self._saved_spawn()
        else:
            angle = random.random() * math.tau
            radius = random.uniform(12, 40)
            destination = self._arena_location(self.cx + 0.5 + math.cos(angle) * radius, self.cy + 1, self.cz + 0.5 + math.sin(angle) * radius)
        self._teleport_allowed(sender, destination)
        sender.send_message("§aТы на арене! Чтобы выйти: §f/arena leave")
        return True

    def _leave(self, sender: CommandSender) -> bool:
        if not isinstance(sender, Player):
            sender.send_message("§cТолько в игре.")
            return True
        if not self._inside(sender.location):
            sender.send_message("§eТы не на арене.")
            return True
        player_id = str(sender.unique_id)
        back = self.previous.pop(player_id, None)
        if back is None or self._inside(back):
            back = self._arena_location(self.cx + self.radius + 4.5, self.cy + 1, self.cz + 0.5)
        self._teleport_allowed(sender, back)
        sender.send_message("§7Ты покинул арену.")
        return True

    def _arena_location(self, x: float, y: float, z: float):
        return Location(self._dimension(), x, y, z)

    def _dimension(self):
        level = self.server.level
        return level.get_dimension(self.dimension_name)

    def _teleport_allowed(self, player: Player, destination: Location) -> None:
        player_id = str(player.unique_id)
        self.crossing.add(player_id)
        player.teleport(destination)
        self.server.scheduler.run_task(self, lambda: self.crossing.discard(player_id), delay=20)

    def _same_arena(self, location: Location) -> bool:
        try:
            return location.dimension.level.name == self.world_name and location.dimension.name == self.dimension_name
        except Exception:
            return False

    def _inside(self, location: Location) -> bool:
        if not self.active or not self._same_arena(location):
            return False
        dx = location.x - (self.cx + 0.5)
        dz = location.z - (self.cz + 0.5)
        return dx * dx + dz * dz <= self.radius * self.radius

    def _warn(self, player: Player, message: str) -> None:
        now = time.time()
        player_id = str(player.unique_id)
        if now - self.last_warn.get(player_id, 0) < 1.5:
            return
        self.last_warn[player_id] = now
        player.send_tip(message)

    @event_handler
    def on_player_move(self, event: PlayerMoveEvent) -> None:
        if not self.active or event.is_cancelled:
            return
        player = event.player
        if player.has_permission("nexora.arena.bypass"):
            return
        before, after = event.from_location, event.to_location
        was_inside, is_inside = self._inside(before), self._inside(after)
        if was_inside != is_inside and str(player.unique_id) not in self.crossing:
            event.is_cancelled = True
            self._warn(player, "§cГраница арены: вход §f/arena join §c, выход §f/arena leave")
            return
        if is_inside and after.y > self.cy + self.ceiling and after.y > before.y:
            event.is_cancelled = True
            self._warn(player, "§cВыше барьера арены подняться нельзя.")

    @event_handler
    def on_player_teleport(self, event: PlayerTeleportEvent) -> None:
        if not self.active or event.is_cancelled:
            return
        player = event.player
        if player.has_permission("nexora.arena.bypass") or str(player.unique_id) in self.crossing:
            return
        if self._inside(event.from_location) != self._inside(event.to_location):
            event.is_cancelled = True
            self._warn(player, "§cТелепортация через границу запрещена. Используй /arena leave.")

    @event_handler
    def on_block_break(self, event: BlockBreakEvent) -> None:
        if self.active and self._inside(event.block.location) and not event.player.has_permission("nexora.arena.bypass"):
            event.is_cancelled = True

    @event_handler
    def on_block_place(self, event: BlockPlaceEvent) -> None:
        if self.active and self._inside(event.block.location) and not event.player.has_permission("nexora.arena.bypass"):
            event.is_cancelled = True
