from __future__ import annotations

import json
import math
import random
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

import yaml
from endstone import Player
from endstone.actor import Actor
from endstone.command import Command, CommandSender
from endstone.event import ActorDeathEvent, PlayerQuitEvent, event_handler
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


@dataclass(frozen=True)
class Difficulty:
    key: str
    title: str
    hp: int
    xp: int
    diamonds: int
    adds: int


@dataclass
class RaidRun:
    player: Player
    difficulty: Difficulty
    center: Location
    boss_id: int = -1
    mobs: dict[int, Actor] = field(default_factory=dict)
    alive: set[int] = field(default_factory=set)
    stage: int = 0


class NEXORARaids(Plugin):
    api_version = "0.11"
    soft_depend = ["nexora_core"]
    commands = {
        "raid": {
            "description": "Открыть зал древнего стража.",
            "usages": ["/raid", "/raid leave", "/raid build", "/raid setspawn", "/raid setexit"],
            "permissions": ["nexora.raids.use"],
        },
    }
    permissions = {
        "nexora.raids.use": {"description": "Запускать рейды.", "default": True},
        "nexora.raids.admin": {"description": "Настраивать арену рейда.", "default": "op"},
    }

    PREFIX = "§6✦ NEXORA §8» "
    STORY = Difficulty("story", "§aСюжетный", 100, 250, 2, 2)
    HERO = Difficulty("hero", "§eГероический", 180, 500, 4, 3)
    NIGHTMARE = Difficulty("nightmare", "§cКошмар", 300, 900, 8, 4)
    MOB_TYPES = {
        "Zombie": "minecraft:zombie",
        "Skeleton": "minecraft:skeleton",
        "IronGolem": "minecraft:iron_golem",
        "Spider": "minecraft:spider",
    }
    BLOCK_TYPES = {
        0: "minecraft:air",
        1: "minecraft:stone",
        4: "minecraft:cobblestone",
        17: "minecraft:oak_log",
        18: "minecraft:oak_leaves",
        30: "minecraft:web",
        48: "minecraft:mossy_cobblestone",
        50: "minecraft:torch",
        89: "minecraft:glowstone",
        98: "minecraft:stone_bricks",
    }

    def on_enable(self) -> None:
        self.save_default_config()
        self.positions = JsonStore(self.data_folder / "positions.json")
        try:
            self.core = self.server.plugin_manager.get_plugin("nexora_core")
        except Exception:
            self.core = None
        self.runs: dict[str, RaidRun] = {}
        self.owners: dict[int, RaidRun] = {}
        self._import_legacy_positions()
        self.register_events(self)
        self.logger.info("NEXORA_Raids 1.0.0 включён. Используй /raid.")

    def on_disable(self) -> None:
        for run in list(self.runs.values()):
            self._cleanup(run)
        self.positions.save()

    def _import_legacy_positions(self) -> None:
        if self.positions.data:
            return
        candidates = (self.data_folder / "legacy", self.data_folder, self.data_folder.parent / "NEXORA_Raids")
        source = next((folder / "config.yml" for folder in candidates if (folder / "config.yml").exists()), None)
        if source is None:
            return
        try:
            raw = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
            if not isinstance(raw, dict):
                return
            for key in ("spawn", "exit"):
                value = raw.get(key)
                if isinstance(value, dict) and all(field in value for field in ("x", "y", "z")):
                    self.positions.data[key] = {
                        "world": str(value.get("world") or self.server.level.name),
                        "dimension": str(value.get("dimension", "overworld")),
                        "x": float(value["x"]),
                        "y": float(value["y"]),
                        "z": float(value["z"]),
                        "pitch": float(value.get("pitch", 0)),
                        "yaw": float(value.get("yaw", 0)),
                    }
            if self.positions.data:
                self.positions.save()
                self.logger.info("Импортированы координаты рейдовой арены из старого config.yml; исходный файл оставлен без изменений.")
        except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
            self.logger.error(f"Не удалось импортировать старые координаты рейда: {exc}")

    @staticmethod
    def _player_key(player: Player) -> str:
        return str(player.unique_id)

    def _is_online(self, player: Player) -> bool:
        key = self._player_key(player)
        return any(self._player_key(online) == key for online in self.server.online_players)

    def _read_position(self, key: str) -> Location | None:
        value = self.positions.data.get(key)
        if not isinstance(value, dict):
            return None
        level = self.server.level
        world = str(value.get("world", level.name))
        if world != level.name:
            return None
        dimension_name = str(value.get("dimension", "overworld"))
        try:
            dimension = level.get_dimension(dimension_name)
            return Location(
                dimension,
                float(value["x"]),
                float(value["y"]),
                float(value["z"]),
                float(value.get("pitch", 0)),
                float(value.get("yaw", 0)),
            )
        except (KeyError, TypeError, ValueError, RuntimeError) as exc:
            self.logger.warning(f"Не удалось прочитать координаты {key}: {exc}")
            return None

    def _save_position(self, key: str, player: Player) -> None:
        location = player.location
        self.positions.data[key] = {
            "world": location.dimension.level.name,
            "dimension": location.dimension.name,
            "x": location.x,
            "y": location.y,
            "z": location.z,
            "pitch": location.pitch,
            "yaw": location.yaw,
        }
        self.positions.save()
        player.send_message(f"{self.PREFIX}§aКоордината §f{key} §aсохранена.")

    def _put(self, dimension: Any, x: int, y: int, z: int, legacy_id: int, meta: int = 0) -> None:
        block_type = self.BLOCK_TYPES.get(legacy_id)
        if block_type is None:
            return
        block = dimension.get_block_at(x, y, z)
        if block.type.id != block_type:
            block.set_type(block_type, apply_physics=False)

    def _build_raid(self, player: Player) -> None:
        location = player.location
        dimension = location.dimension
        cx, cy, cz = location.block_x, location.block_y, location.block_z
        arena_settings = self.config.get("arena", {})
        rng = random.Random(int(arena_settings.get("build_seed", 44221)))
        radius = max(18, min(36, int(arena_settings.get("radius", 18))))
        clear_height = max(8, min(16, int(arena_settings.get("clear_height", 8))))
        player.send_message(f"{self.PREFIX}§eСоздаю Зал древнего стража...")
        for dx in range(-radius, radius + 1):
            for dz in range(-radius, radius + 1):
                distance = math.sqrt(dx * dx + dz * dz)
                if distance > radius:
                    continue
                self._put(dimension, cx + dx, cy - 1, cz + dz, 4 if rng.randrange(5) == 0 else 1)
                for height in range(clear_height):
                    self._put(dimension, cx + dx, cy + height, cz + dz, 0)
                if distance > radius - 2.5:
                    for height in range(7 + rng.randrange(3)):
                        self._put(dimension, cx + dx, cy + height, cz + dz, 48 if rng.randrange(4) == 0 else 1)
                if distance > radius - 2.5 and rng.randrange(100) < 28:
                    self._put(dimension, cx + dx, cy + 7, cz + dz, 4)

        for px, pz in ((-11, -11), (-11, 11), (11, -11), (11, 11)):
            for height in range(7):
                self._put(dimension, cx + px, cy + height, cz + pz, 4)
                self._put(dimension, cx + px + 1, cy + height, cz + pz, 4)
            for offset in range(-2, 3):
                self._put(dimension, cx + px + offset, cy + 7, cz + pz, 17)
            self._put(dimension, cx + px, cy + 8, cz + pz, 89)

        for dx in range(-4, 5):
            for dz in range(-4, 5):
                if abs(dx) == 4 or abs(dz) == 4:
                    self._put(dimension, cx + dx, cy, cz + dz, 98)
                elif dx * dx + dz * dz <= 9:
                    self._put(dimension, cx + dx, cy, cz + dz, 89)

        for _ in range(100):
            dx = rng.randrange(31) - 15
            dz = rng.randrange(31) - 15
            if dx * dx + dz * dz > 225:
                continue
            if rng.getrandbits(1):
                self._put(dimension, cx + dx, cy - 1, cz + dz, 48)
            else:
                self._put(dimension, cx + dx, cy + 7, cz + dz, 18)

        for _ in range(18):
            dx = rng.randrange(29) - 14
            dz = rng.randrange(29) - 14
            self._put(dimension, cx + dx, cy + 1, cz + dz, 30)

        for index in range(8):
            angle = math.tau * index / 8
            dx = round(math.cos(angle) * 13)
            dz = round(math.sin(angle) * 13)
            self._put(dimension, cx + dx, cy + 3, cz + dz, 89)
            self._put(dimension, cx + dx, cy + 2, cz + dz, 50)

        for wall_z in (-5, 5):
            for dx in range(-14, 15):
                if abs(dx) <= 2:
                    continue
                for height in range(7):
                    self._put(dimension, cx + dx, cy + height, cz + wall_z, 98 if height == 6 else 4)
                if dx % 4 == 0:
                    self._put(dimension, cx + dx, cy + 7, cz + wall_z, 17)
            for dx in range(-2, 3):
                self._put(dimension, cx + dx, cy + 6, cz + wall_z, 98)
                if abs(dx) == 2:
                    for height in range(6):
                        self._put(dimension, cx + dx, cy + height, cz + wall_z, 17)

        for room_z in (-10, 0, 10):
            for dx in range(-6, 7):
                for dz in range(-4, 5):
                    if dx * dx + dz * dz <= 36 and (abs(dx) == 6 or abs(dz) == 4):
                        self._put(dimension, cx + dx, cy - 1, cz + room_z + dz, 98)
            for index in range(8):
                angle = math.tau * index / 8
                dx = round(math.cos(angle) * 5)
                dz = round(math.sin(angle) * 3)
                self._put(dimension, cx + dx, cy, cz + room_z + dz, 89)

        for height in range(5):
            self._put(dimension, cx - 3, cy + height, cz - 17, 17)
            self._put(dimension, cx + 3, cy + height, cz - 17, 17)
        for dx in range(-3, 4):
            self._put(dimension, cx + dx, cy + 5, cz - 17, 17)

        self._save_position("spawn", player)
        player.send_message(f"{self.PREFIX}§aЗал рейда построен! §7Выход установи командой §e/raid setexit§7.")

    def _open_menu(self, player: Player) -> None:
        form = ActionForm(
            title="§l§0✦ NEXORA · РЕЙДЫ",
            content=(
                "§8━━━━━━━━━━━━━━━━━━━━\n§6⚔ ЗАЛ ДРЕВНЕГО СТРАЖА\n"
                "§7Три этапа. Орды врагов. Два босса.\n"
                "§8Питомцы помогут в бою, если ты атакуешь цель.\n\n"
                f"{self.STORY.title} §8· §f250 XP · 2 алмаза\n"
                f"{self.HERO.title} §8· §f500 XP · 4 алмаза\n"
                f"{self.NIGHTMARE.title} §8· §f900 XP · 8 алмазов\n"
                "§8━━━━━━━━━━━━━━━━━━━━\n§7Выбери сложность:"
            ),
            on_submit=lambda selected, index: self._start(selected, (self.STORY, self.HERO, self.NIGHTMARE)[index])
            if 0 <= index < 3 else None,
        )
        form.add_button("§l§a✦ СЮЖЕТНЫЙ\n§8Награда: 2 алмаза")
        form.add_button("§l§e✦ ГЕРОИЧЕСКИЙ\n§8Награда: 4 алмаза")
        form.add_button("§l§c☠ КОШМАР\n§8Награда: 8 алмазов")
        form.add_button("§7Закрыть")
        player.send_form(form)

    def _start(self, player: Player, difficulty: Difficulty) -> None:
        player_id = self._player_key(player)
        if player_id in self.runs:
            player.send_message(f"{self.PREFIX}§cТы уже участвуешь в рейде. /raid leave")
            return
        spawn = self._read_position("spawn")
        if spawn is None:
            player.send_message(f"{self.PREFIX}§cРейд не настроен. Администратор должен выполнить /raid build и /raid setexit.")
            return
        run = RaidRun(player, difficulty, spawn)
        self.runs[player_id] = run
        player.teleport(spawn)
        player.send_message(f"{self.PREFIX}§fРейд начался: {difficulty.title}")
        player.send_message("§7Этапы: зачистка → хранитель → древний страж.")
        self._spawn_stage(run)

    def _spawn_mob(
        self, run: RaidRun, legacy_type: str, name: str, hp: int, angle: float, radius: float
    ) -> int | None:
        type_id = self.MOB_TYPES.get(legacy_type, legacy_type)
        location = Location(
            run.center.dimension,
            run.center.x + math.cos(angle) * radius,
            run.center.y,
            run.center.z + math.sin(angle) * radius,
            run.center.pitch,
            run.center.yaw,
        )
        try:
            mob = location.dimension.spawn_actor(location, type_id)
        except Exception as exc:
            self.logger.error(f"Не удалось создать моба {type_id}: {exc}")
            run.player.send_message(f"§cНе удалось создать врага: {type_id}")
            return None
        if mob is None:
            run.player.send_message(f"§cНе удалось создать врага: {type_id}")
            return None
        mob.name_tag = name
        mob.is_name_tag_visible = True
        mob.is_name_tag_always_visible = True
        if hp > 0 and hasattr(mob, "max_health"):
            mob.max_health = hp
            mob.health = hp
        actor_id = int(mob.id)
        run.alive.add(actor_id)
        run.mobs[actor_id] = mob
        self.owners[actor_id] = run
        return actor_id

    def _spawn_stage(self, run: RaidRun) -> None:
        if self.runs.get(self._player_key(run.player)) is not run:
            return
        if not self._is_online(run.player):
            self._cleanup(run)
            return
        run.stage += 1
        run.alive.clear()
        run.player.send_message("§8━━━━━━━━━━━━━━━━━━━━")
        if run.stage == 1:
            run.center = Location(run.center.dimension, run.center.x, run.center.y, run.center.z - 10, run.center.pitch, run.center.yaw)
            run.player.teleport(run.center)
            run.player.send_message("§b⚔ ЗАЛ I — ЗАРОСШИЙ ВХОД §7· Разорители уже здесь!")
            for index in range(run.difficulty.adds + 2):
                mob_type = "Zombie" if index % 2 == 0 else "Skeleton"
                self._spawn_mob(run, mob_type, "§cРазоритель зала", 0, math.tau * index / (run.difficulty.adds + 2), 4.5)
        elif run.stage == 2:
            run.center = Location(run.center.dimension, run.center.x, run.center.y, run.center.z + 10, run.center.pitch, run.center.yaw)
            run.player.teleport(run.center)
            run.player.send_message("§e☠ ЗАЛ II — ЗАБЫТАЯ КРИПТА")
            run.player.send_message("§7Хранитель призывает пауков из трещин.")
            boss = self._spawn_mob(run, "IronGolem", "§e✦ ХРАНИТЕЛЬ РУИН", run.difficulty.hp // 2, 0, 0)
            run.boss_id = boss if boss is not None else -1
            for index in range(run.difficulty.adds):
                self._spawn_mob(run, "Spider", "§5Паук руин", 0, math.tau * index / max(1, run.difficulty.adds), 5)
            self._schedule_boss_mechanic(run, 2, 220)
        else:
            run.center = Location(run.center.dimension, run.center.x, run.center.y, run.center.z + 10, run.center.pitch, run.center.yaw)
            run.player.teleport(run.center)
            run.player.send_message("§c☠ ЗАЛ III — ТРОН ДРЕВНЕГО СТРАЖА")
            run.player.send_message("§7Босс периодически призывает павших воинов.")
            boss = self._spawn_mob(run, "IronGolem", "§c☠ ДРЕВНИЙ СТРАЖ", run.difficulty.hp, 0, 0)
            run.boss_id = boss if boss is not None else -1
            self._schedule_boss_mechanic(run, 3, 200)
        if not run.alive:
            run.player.send_message("§cНе удалось создать врагов. Рейд остановлен.")
            self._finish(run, False)

    def _schedule_boss_mechanic(self, run: RaidRun, stage: int, delay: int) -> None:
        def mechanic() -> None:
            if (
                self.runs.get(self._player_key(run.player)) is not run
                or run.stage != stage
                or not self._is_online(run.player)
                or run.boss_id not in run.alive
            ):
                return
            if stage == 2:
                run.player.send_message("§5☠ Хранитель раскрывает трещины — из земли лезут пауки!")
                for index in range(2):
                    self._spawn_mob(run, "Spider", "§5Порождение крипты", 0, math.pi * index, 4)
                self._schedule_boss_mechanic(run, stage, 220)
            else:
                run.player.send_message("§c☠ Древний страж зовёт павших! Уничтожь прислужников!")
                for index in range(run.difficulty.adds):
                    mob_type = "Zombie" if index % 2 == 0 else "Skeleton"
                    self._spawn_mob(run, mob_type, "§cПавший воин", 0, math.tau * index / max(1, run.difficulty.adds), 5)
                self._schedule_boss_mechanic(run, stage, 200)
        self.server.scheduler.run_task(self, mechanic, delay=delay)

    def _cleanup_mobs(self, run: RaidRun) -> None:
        for actor_id, mob in list(run.mobs.items()):
            self.owners.pop(actor_id, None)
            try:
                if mob.is_valid and not mob.is_dead:
                    mob.remove()
            except Exception:
                pass
        run.mobs.clear()
        run.alive.clear()

    def _cleanup(self, run: RaidRun) -> None:
        self._cleanup_mobs(run)
        self.runs.pop(self._player_key(run.player), None)

    def _finish(self, run: RaidRun, success: bool) -> None:
        self._cleanup_mobs(run)
        self.runs.pop(self._player_key(run.player), None)
        if not self._is_online(run.player):
            return
        if success:
            run.player.give_exp(run.difficulty.xp)
            run.player.inventory.add_item(ItemStack("minecraft:diamond", run.difficulty.diamonds))
            run.player.inventory.add_item(ItemStack("minecraft:gold_ingot", run.difficulty.diamonds * 3))
            run.player.send_message(f"{self.PREFIX}§aРЕЙД ПРОЙДЕН!")
            run.player.send_message(
                f"§7Награда: §b+{run.difficulty.xp} XP §8· §b{run.difficulty.diamonds} алм. "
                f"§8· §6{run.difficulty.diamonds * 3} золота"
            )
        else:
            run.player.send_message("§cРейд завершён без награды.")
        exit_location = self._read_position("exit")
        if exit_location is not None:
            run.player.teleport(exit_location)

    @event_handler
    def on_actor_death(self, event: ActorDeathEvent) -> None:
        actor_id = int(event.actor.id)
        run = self.owners.pop(actor_id, None)
        if run is None or self.runs.get(self._player_key(run.player)) is not run:
            return
        run.alive.discard(actor_id)
        run.mobs.pop(actor_id, None)
        if not run.alive:
            if run.stage >= 3:
                self._finish(run, True)
            else:
                def next_stage() -> None:
                    if self.runs.get(self._player_key(run.player)) is run:
                        self._spawn_stage(run)
                self.server.scheduler.run_task(self, next_stage, delay=60)

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        run = self.runs.get(self._player_key(event.player))
        if run is not None:
            self._cleanup(run)

    def _is_admin(self, player: Player) -> bool:
        if player.is_op or player.has_permission("nexora.raids.admin"):
            return True
        if self.core is not None:
            try:
                return self.core._staff_rank(player) in {"admin", "staff"}
            except Exception:
                return False
        return False

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if not isinstance(sender, Player):
            sender.send_message(f"{self.PREFIX}§cКоманда доступна только игроку.")
            return True
        player = sender
        action = args[0].lower() if args else ""
        if action == "leave":
            run = self.runs.get(self._player_key(player))
            if run is None:
                player.send_message(f"{self.PREFIX}§7Ты не участвуешь в рейде.")
                return True
            self._cleanup(run)
            exit_location = self._read_position("exit")
            if exit_location is not None:
                player.teleport(exit_location)
            player.send_message("§eТы покинул рейд без награды.")
            return True
        if action in {"build", "setspawn", "setexit"}:
            if not self._is_admin(player):
                player.send_message(f"{self.PREFIX}§cНедостаточно прав.")
                return True
            if action == "build":
                self._build_raid(player)
            elif action == "setspawn":
                self._save_position("spawn", player)
            else:
                self._save_position("exit", player)
            return True
        if action:
            player.send_message("§e/raid §7| §e/raid leave §7| §e/raid build §7| §e/raid setspawn §7| §e/raid setexit")
            return True
        if not player.has_permission("nexora.raids.use"):
            player.send_message(f"{self.PREFIX}§cНет прав.")
            return True
        self._open_menu(player)
        return True
