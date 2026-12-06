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
    waves: int
    base_mobs: int
    reward_xp: int
    reward_gold: int
    health: int


@dataclass
class DungeonRun:
    player: Player
    difficulty: Difficulty
    wave: int = 0
    entities: dict[int, Actor] = field(default_factory=dict)
    alive: set[int] = field(default_factory=set)


class NEXORADungeons(Plugin):
    api_version = "0.11"
    soft_depend = ["nexora_core"]
    commands = {
        "dungeon": {
            "description": "Открыть подземелье NEXORA.",
            "usages": ["/dungeon", "/dungeon leave", "/dungeon buildmine", "/dungeon setspawn", "/dungeon setexit"],
            "permissions": ["nexora.dungeons.use"],
        },
    }
    permissions = {
        "nexora.dungeons.use": {"description": "Запускать подземелья.", "default": True},
        "nexora.dungeons.admin": {"description": "Настраивать арену подземелья.", "default": "op"},
    }

    PREFIX = "§6✦ NEXORA §8» "
    EASY = Difficulty("easy", "§aЛёгкая", 3, 2, 80, 3, 20)
    NORMAL = Difficulty("normal", "§eОбычная", 5, 3, 160, 7, 30)
    HARD = Difficulty("hard", "§cИспытание", 7, 4, 300, 15, 45)
    MOB_TYPES = {
        "Zombie": "minecraft:zombie",
        "Skeleton": "minecraft:skeleton",
        "Spider": "minecraft:spider",
        "IronGolem": "minecraft:iron_golem",
    }
    BLOCK_TYPES = {
        0: "minecraft:air", 1: "minecraft:stone", 2: "minecraft:grass_block",
        4: "minecraft:cobblestone", 5: "minecraft:oak_planks", 9: "minecraft:water",
        13: "minecraft:gravel", 14: "minecraft:gold_ore", 15: "minecraft:iron_ore",
        16: "minecraft:coal_ore", 17: "minecraft:oak_log", 18: "minecraft:oak_leaves",
        21: "minecraft:lapis_ore", 30: "minecraft:web", 31: "minecraft:short_grass",
        35: "minecraft:gray_wool", 39: "minecraft:brown_mushroom",
        40: "minecraft:red_mushroom", 48: "minecraft:mossy_cobblestone",
        50: "minecraft:torch", 54: "minecraft:chest", 56: "minecraft:diamond_ore",
        66: "minecraft:rail", 85: "minecraft:oak_fence", 89: "minecraft:glowstone",
        106: "minecraft:vine",
    }

    def on_enable(self) -> None:
        self.save_default_config()
        self.positions = JsonStore(self.data_folder / "positions.json")
        try:
            self.core = self.server.plugin_manager.get_plugin("nexora_core")
        except Exception:
            self.core = None
        self.runs: dict[str, DungeonRun] = {}
        self.mob_owners: dict[int, DungeonRun] = {}
        self._import_legacy_positions()
        self.register_events(self)
        self.logger.info("NEXORA_Dungeons 1.0.0 включён. Используй /dungeon.")

    def on_disable(self) -> None:
        for run in list(self.runs.values()):
            self._cleanup(run)
        self.runs.clear()
        self.mob_owners.clear()
        self.positions.save()

    def _import_legacy_positions(self) -> None:
        if self.positions.data:
            return
        candidates = (self.data_folder / "legacy", self.data_folder, self.data_folder.parent / "NEXORA_Dungeons")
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
                        "dimension": str(value.get("dimension") or "overworld"),
                        "x": float(value["x"]),
                        "y": float(value["y"]),
                        "z": float(value["z"]),
                    }
            if self.positions.data:
                self.positions.save()
                self.logger.info("Импортированы координаты старого подземелья; config.yml оставлен без изменений.")
        except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
            self.logger.error(f"Не удалось импортировать старые координаты подземелья: {exc}")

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
        if str(value.get("world", level.name)) != level.name:
            return None
        dimension_name = str(value.get("dimension", "overworld")).lower().replace("minecraft:", "")
        try:
            dimension = level.get_dimension(dimension_name)
            if dimension is None:
                dimension = level.get_dimension("overworld")
            return Location(dimension, float(value["x"]), float(value["y"]), float(value["z"]))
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
        }
        self.positions.save()
        player.send_message(f"{self.PREFIX}§aТочка «{key}» сохранена.")

    def _put(self, dimension: Any, x: int, y: int, z: int, legacy_id: int, meta: int = 0) -> None:
        block_type = self.BLOCK_TYPES.get(legacy_id)
        if block_type is None:
            return
        block = dimension.get_block_at(x, y, z)
        if block.type.id != block_type:
            block.set_type(block_type, apply_physics=False)

    def _build_mine(self, player: Player) -> None:
        location = player.location
        dimension = location.dimension
        cx, cy, cz = location.block_x, location.block_y, location.block_z
        arena_settings = self.config.get("arena", {})
        rng = random.Random(int(arena_settings.get("build_seed", 7319)))
        radius = max(24, min(48, int(arena_settings.get("radius", 24))))
        clear_height = max(10, min(16, int(arena_settings.get("clear_height", 10))))
        player.send_message(f"{self.PREFIX}§eСтрою заброшенную шахту... Это займёт несколько секунд.")

        for dx in range(-radius, radius + 1):
            for dz in range(-radius, radius + 1):
                distance = math.sqrt(dx * dx + dz * dz)
                if distance > radius:
                    continue
                wx, wz = cx + dx, cz + dz
                for y in range(clear_height):
                    self._put(dimension, wx, cy + y, wz, 0)
                floor = 48 if rng.randrange(100) < 13 else (13 if rng.randrange(100) < 10 else 4)
                self._put(dimension, wx, cy - 1, wz, floor)
                if distance >= radius - 2.5:
                    height = 7 + rng.randrange(3)
                    for y in range(height):
                        rock = 48 if rng.randrange(100) < 18 else (1 if rng.getrandbits(1) else 4)
                        self._put(dimension, wx, cy + y, wz, rock)
                    if rng.randrange(100) < 72:
                        self._put(dimension, wx, cy + 9, wz, 48 if rng.randrange(100) < 20 else 1)
                    if rng.randrange(100) < 12:
                        self._put(dimension, wx, cy + 8, wz, 89)
                elif rng.randrange(100) < 3:
                    self._put(dimension, wx, cy - 1, wz, 2)
                    self._put(dimension, wx, cy, wz, 31)

        for sx in (-15, -5, 5, 15):
            for sz in (-15, 0, 15):
                for height in range(7):
                    self._put(dimension, cx + sx, cy + height, cz + sz, 17)
                    self._put(dimension, cx + sx + 1, cy + height, cz + sz, 17)
                for dx in range(3):
                    self._put(dimension, cx + sx + dx, cy + 6, cz + sz, 17)
                self._put(dimension, cx + sx, cy + 7, cz + sz, 5)
                self._put(dimension, cx + sx + 1, cy + 7, cz + sz, 5)

        for dx in range(-17, 18):
            if dx % 3 == 0:
                self._put(dimension, cx + dx, cy - 1, cz - 8, 5)
            self._put(dimension, cx + dx, cy, cz - 8, 66)
            if dx % 3 == 0:
                self._put(dimension, cx + dx, cy, cz - 7, 5)
                self._put(dimension, cx + dx, cy, cz - 9, 5)

        for dz in range(-23, -16):
            for dx in (-4, 4):
                self._put(dimension, cx + dx, cy, cz + dz, 17)
                self._put(dimension, cx + dx, cy + 1, cz + dz, 17)
            if dz % 2 == 0:
                for dx in range(-4, 5):
                    self._put(dimension, cx + dx, cy + 3, cz + dz, 5)

        for dx in range(-13, -6):
            for dz in range(9, 16):
                self._put(dimension, cx + dx, cy - 1, cz + dz, 5)
        for dx in (-13, -7):
            for dz in (9, 15):
                for height in range(3):
                    self._put(dimension, cx + dx, cy + height, cz + dz, 85)
                self._put(dimension, cx + dx, cy + 3, cz + dz, 89)
        for dx in range(-12, -7):
            self._put(dimension, cx + dx, cy + 2, cz + 9, 35)
            self._put(dimension, cx + dx, cy + 2, cz + 15, 35)
        self._put(dimension, cx - 10, cy, cz + 11, 54)
        self._put(dimension, cx - 9, cy, cz + 11, 54)
        self._put(dimension, cx - 11, cy + 1, cz + 12, 50)

        for dx in range(10, 17):
            for dz in range(8, 15):
                if (dx - 13) ** 2 + (dz - 11) ** 2 <= 9:
                    self._put(dimension, cx + dx, cy - 1, cz + dz, 9)
        for _ in range(18):
            x = 10 + rng.randrange(8)
            z = 7 + rng.randrange(9)
            self._put(dimension, cx + x, cy, cz + z, 39 if rng.getrandbits(1) else 40)
            if rng.randrange(3) == 0:
                self._put(dimension, cx + x, cy + 1, cz + z, 89)

        for _ in range(95):
            x = rng.randrange(43) - 21
            z = rng.randrange(43) - 21
            if x * x + z * z > 400:
                continue
            y = rng.randrange(5) + 3
            if rng.getrandbits(1):
                self._put(dimension, cx + x, cy + y, cz + z, 18)
            else:
                self._put(dimension, cx + x, cy + y, cz + z, 106)
        for _ in range(24):
            x = rng.randrange(39) - 19
            z = rng.randrange(39) - 19
            self._put(dimension, cx + x, cy + 1, cz + z, 30)
        ores = (16, 15, 14, 21, 56)
        for _ in range(42):
            angle = rng.random() * math.tau
            x = round(math.cos(angle) * 22)
            z = round(math.sin(angle) * 22)
            self._put(dimension, cx + x, cy + 1 + rng.randrange(4), cz + z, rng.choice(ores))
        for dx in range(-18, 19, 6):
            self._put(dimension, cx + dx, cy + 3, cz - 12, 50)
            self._put(dimension, cx + dx, cy + 3, cz + 12, 50)

        self._save_position("spawn", player)
        player.send_message("§aШахта готова! §7Точка входа сохранена здесь.")
        player.send_message(f"§7Поставь точку выхода командой §e/dungeon setexit§7.")

    def _open_menu(self, player: Player) -> None:
        form = ActionForm(
            title="§l§0✦ NEXORA · ПОДЗЕМЕЛЬЕ",
            content=(
                "§8━━━━━━━━━━━━━━━━━━━━\n§bИСПЫТАНИЕ ГЕРОЯ\n"
                "§7Пройди волны монстров и одолей финального босса.\n"
                "§8Чем выше сложность — тем ценнее награда.\n\n"
                "§aЛЁГКАЯ §8· §f3 волны\n"
                "§eОБЫЧНАЯ §8· §f5 волн\n"
                "§cИСПЫТАНИЕ §8· §f7 волн\n"
                "§8━━━━━━━━━━━━━━━━━━━━\n§7Выбери уровень сложности:"
            ),
            on_submit=lambda selected, index: self._start(selected, (self.EASY, self.NORMAL, self.HARD)[index])
            if 0 <= index < 3 else None,
        )
        form.add_button("§l§a⚔ ЛЁГКОЕ ПОДЗЕМЕЛЬЕ\n§8Для начинающих")
        form.add_button("§l§e⚔ ОБЫЧНОЕ ПОДЗЕМЕЛЬЕ\n§8Настоящее испытание")
        form.add_button("§l§c☠ СЛОЖНОЕ ПОДЗЕМЕЛЬЕ\n§8Для подготовленных")
        form.add_button("§7✕ ЗАКРЫТЬ")
        player.send_form(form)

    def _start(self, player: Player, difficulty: Difficulty) -> None:
        key = self._player_key(player)
        if key in self.runs:
            player.send_message(f"{self.PREFIX}§cТы уже проходишь подземелье. Используй /dungeon leave.")
            return
        spawn = self._read_position("spawn")
        if spawn is None:
            player.send_message(f"{self.PREFIX}§cПодземелье ещё не настроено. Администратор должен выполнить /dungeon buildmine и /dungeon setexit.")
            return
        run = DungeonRun(player, difficulty)
        self.runs[key] = run
        player.teleport(spawn)
        player.send_message(f"{self.PREFIX}§fПодземелье: {difficulty.title}")
        player.send_message("§7Побеждай всех врагов каждой волны. §eВыход: /dungeon leave")
        self._spawn_wave(run)

    def _spawn_mob(self, run: DungeonRun, legacy_type: str, name: str, boss: bool, angle: float, count: int) -> None:
        type_id = self.MOB_TYPES.get(legacy_type, legacy_type)
        location = Location(
            run.player.location.dimension,
            run.player.location.x + math.cos(angle) * 4.0,
            run.player.location.y,
            run.player.location.z + math.sin(angle) * 4.0,
        )
        try:
            mob = location.dimension.spawn_actor(location, type_id)
        except Exception as exc:
            self.logger.error(f"Не удалось создать врага {type_id}: {exc}")
            return
        if mob is None:
            return
        mob.name_tag = name
        mob.is_name_tag_visible = True
        if boss:
            mob.is_name_tag_always_visible = True
            health = run.difficulty.health * 4
            if hasattr(mob, "max_health"):
                mob.max_health = health
                mob.health = health
        actor_id = int(mob.id)
        run.alive.add(actor_id)
        run.entities[actor_id] = mob
        self.mob_owners[actor_id] = run

    def _spawn_wave(self, run: DungeonRun) -> None:
        if self.runs.get(self._player_key(run.player)) is not run:
            return
        if not self._is_online(run.player):
            self._cleanup(run)
            return
        run.wave += 1
        run.alive.clear()
        boss_wave = run.wave == run.difficulty.waves
        count = 1 if boss_wave else run.difficulty.base_mobs + (run.wave - 1)
        run.player.send_message("§8━━━━━━━━━━━━━━━━━━━━")
        run.player.send_message(
            f"§c☠ ФИНАЛЬНЫЙ БОСС! §7Волна {run.wave}/{run.difficulty.waves}"
            if boss_wave else f"§b⚔ ВОЛНА {run.wave}/{run.difficulty.waves} §7· Врагов: {count}"
        )
        for index in range(count):
            if boss_wave:
                mob_type = "IronGolem"
                name = "§c☠ ПОВЕЛИТЕЛЬ ПОДЗЕМЕЛЬЯ"
            else:
                mob_type = ("Zombie", "Skeleton", "Spider")[(run.wave + index) % 3]
                name = "§cСтраж подземелья"
            self._spawn_mob(
                run, mob_type, name, boss_wave,
                math.tau * index / max(1, count), count,
            )
        if not run.alive:
            run.player.send_message("§cНе удалось создать врагов. Подземелье остановлено.")
            self._finish(run, False)

    def _cleanup_mobs(self, run: DungeonRun) -> None:
        for actor_id, mob in list(run.entities.items()):
            self.mob_owners.pop(actor_id, None)
            try:
                if mob.is_valid and not mob.is_dead:
                    mob.remove()
            except Exception:
                pass
        run.entities.clear()
        run.alive.clear()

    def _cleanup(self, run: DungeonRun) -> None:
        self._cleanup_mobs(run)
        self.runs.pop(self._player_key(run.player), None)

    def _finish(self, run: DungeonRun, success: bool) -> None:
        self._cleanup_mobs(run)
        self.runs.pop(self._player_key(run.player), None)
        if not self._is_online(run.player):
            return
        if success:
            run.player.give_exp(run.difficulty.reward_xp)
            run.player.inventory.add_item(ItemStack("minecraft:gold_ingot", run.difficulty.reward_gold))
            run.player.send_message(f"{self.PREFIX}§aПОДЗЕМЕЛЬЕ ПРОЙДЕНО!")
            run.player.send_message(
                f"§7Награда: §b+{run.difficulty.reward_xp} XP §8и §6+{run.difficulty.reward_gold} золотых слитков§7."
            )
        else:
            run.player.send_message("§cПодземелье завершено без награды.")
        exit_location = self._read_position("exit")
        if exit_location is not None:
            run.player.teleport(exit_location)

    @event_handler
    def on_actor_death(self, event: ActorDeathEvent) -> None:
        actor_id = int(event.actor.id)
        run = self.mob_owners.pop(actor_id, None)
        if run is None or self.runs.get(self._player_key(run.player)) is not run:
            return
        run.alive.discard(actor_id)
        run.entities.pop(actor_id, None)
        if not run.alive:
            if run.wave >= run.difficulty.waves:
                self._finish(run, True)
            else:
                def next_wave() -> None:
                    if self.runs.get(self._player_key(run.player)) is run:
                        self._spawn_wave(run)
                self.server.scheduler.run_task(self, next_wave, delay=40)

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        run = self.runs.get(self._player_key(event.player))
        if run is not None:
            self._cleanup(run)

    def _is_admin(self, player: Player) -> bool:
        if player.is_op or player.has_permission("nexora.dungeons.admin"):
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
                player.send_message("§7Ты сейчас не в подземелье.")
                return True
            self._cleanup(run)
            exit_location = self._read_position("exit")
            if exit_location is not None:
                player.teleport(exit_location)
            player.send_message("§eТы покинул подземелье. Награда не выдана.")
            return True
        if action in {"buildmine", "setspawn", "setexit"}:
            if not self._is_admin(player):
                player.send_message(f"{self.PREFIX}§cНедостаточно прав.")
                return True
            if action == "buildmine":
                self._build_mine(player)
            elif action == "setspawn":
                self._save_position("spawn", player)
            else:
                self._save_position("exit", player)
            return True
        if action:
            player.send_message("§e/dungeon §7| §e/dungeon leave §7| §e/dungeon buildmine §7| §e/dungeon setspawn §7| §e/dungeon setexit")
            return True
        if not player.has_permission("nexora.dungeons.use"):
            player.send_message(f"{self.PREFIX}§cНет прав.")
            return True
        self._open_menu(player)
        return True
