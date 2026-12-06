import json
import time
from pathlib import Path
from typing import Any
from uuid import UUID

import yaml

from endstone import Player
from endstone.boss import BarColor, BarStyle
from endstone.command import Command, CommandSender
from endstone.enchantments import Enchantment
from endstone.event import (
    ActorDamageEvent, PlayerDeathEvent, PlayerInteractEvent,
    PlayerJoinEvent, PlayerQuitEvent, event_handler,
)
from endstone.form import ActionForm
from endstone.inventory import ItemStack
from endstone.plugin import Plugin


class NEXORAPvP(Plugin):
    """NEXORA PvP combat timer, persistent stats, pearl cooldowns and donor kits."""

    api_version = "0.11"
    soft_depend = ["nexora_core"]
    prefix = "NEXORA PvP"
    commands = {
        "pvpkit": {
            "description": "Открыть меню боевых PvP-наборов.",
            "usages": ["/pvpkit [name: str]"],
            "aliases": ["pvpkits", "пвпнаборы"],
            "permissions": ["nexora.pvp.use"],
        },
        "pvpstats": {
            "description": "Посмотреть статистику PvP.",
            "usages": ["/pvpstats [player: str]"],
            "permissions": ["nexora.pvp.use"],
        },
    }
    permissions = {
        "nexora.pvp.use": {"description": "Использование PvP-наборов и статистики.", "default": True},
    }

    LEGACY_ITEMS = {
        4: "minecraft:cobblestone", 17: "minecraft:oak_log",
        268: "minecraft:wooden_sword", 269: "minecraft:wooden_shovel",
        270: "minecraft:wooden_pickaxe", 271: "minecraft:wooden_axe",
        272: "minecraft:stone_sword", 273: "minecraft:stone_shovel",
        274: "minecraft:stone_pickaxe", 275: "minecraft:stone_axe",
        256: "minecraft:iron_shovel", 257: "minecraft:iron_pickaxe",
        258: "minecraft:iron_axe", 261: "minecraft:bow", 262: "minecraft:arrow",
        267: "minecraft:iron_sword", 276: "minecraft:diamond_sword",
        277: "minecraft:diamond_shovel", 278: "minecraft:diamond_pickaxe",
        279: "minecraft:diamond_axe", 297: "minecraft:bread",
        298: "minecraft:leather_helmet", 299: "minecraft:leather_chestplate",
        300: "minecraft:leather_leggings", 301: "minecraft:leather_boots",
        306: "minecraft:iron_helmet", 307: "minecraft:iron_chestplate",
        308: "minecraft:iron_leggings", 309: "minecraft:iron_boots",
        310: "minecraft:diamond_helmet", 311: "minecraft:diamond_chestplate",
        312: "minecraft:diamond_leggings", 313: "minecraft:diamond_boots",
        320: "minecraft:cooked_porkchop", 322: "minecraft:golden_apple",
        364: "minecraft:cooked_beef", 450: "minecraft:totem_of_undying",
    }
    ENCHANTMENTS = {
        0: "minecraft:protection",
        9: "minecraft:sharpness",
        12: "minecraft:knockback",
        13: "minecraft:fire_aspect",
        15: "minecraft:efficiency",
        17: "minecraft:unbreaking",
        18: "minecraft:fortune",
        19: "minecraft:power",
        20: "minecraft:punch",
        21: "minecraft:flame",
    }
    RANK_KITS = {
        "aurvex": "nova", "zyreth": "pulse", "veloria": "vortex",
        "kryon": "eclipse", "nymeris": "astral", "solvex": "phantom",
        "eclyra": "sovereign", "nexorion": "infinity",
    }
    KIT_ORDER = ["start", "daily", "nova", "pulse", "vortex", "eclipse", "astral", "phantom", "sovereign", "infinity"]

    def on_enable(self) -> None:
        self.data_folder.mkdir(parents=True, exist_ok=True)
        self.save_resources("config.yml")
        self.config_path = self.data_folder / "config.yml"
        legacy_dir = self.data_folder.parent / "NEXORA_PvP"
        legacy_config = legacy_dir / "config.yml"
        if legacy_config.is_file():
            self.config_path = legacy_config
        loaded = yaml.safe_load(self.config_path.read_text(encoding="utf-8")) or {}
        self.settings = loaded if isinstance(loaded, dict) else {}
        self.duration_ms = max(1, int(self.settings.get("combat", {}).get("duration-seconds", 30))) * 1000
        self.pearl_cooldown_ms = max(0, int(self.settings.get("ender-pearl", {}).get("cooldown-seconds", 15))) * 1000
        self.kits = self.settings.get("kits", {})
        self.store_path = self.data_folder / "pvp.json"
        self.store: dict[str, Any] = {"players": {}, "kit_claims": {}}
        if self.store_path.is_file():
            data = json.loads(self.store_path.read_text(encoding="utf-8"))
            if not isinstance(data, dict):
                raise ValueError("pvp.json должен содержать JSON-объект")
            self.store.update(data)
        self._import_legacy_data(legacy_dir)
        self.tagged_until: dict[str, float] = {}
        self.last_damager: dict[str, str] = {}
        self.opponents: dict[str, str] = {}
        self.bars: dict[str, Any] = {}
        self.pearl_until: dict[str, float] = {}
        self.register_events(self)
        self.server.scheduler.run_task(self, self._tick, delay=20, period=20)
        self.logger.info("NEXORA PvP включён: боевой режим, статистика, КД жемчуга и 10 наборов.")

    def on_disable(self) -> None:
        self.server.scheduler.cancel_tasks(self)
        for bar in self.bars.values():
            bar.remove_all()
        self.bars.clear()
        self._save()

    def _save(self) -> None:
        temporary = self.store_path.with_suffix(".json.tmp")
        temporary.write_text(json.dumps(self.store, ensure_ascii=False, indent=2, sort_keys=True), encoding="utf-8")
        temporary.replace(self.store_path)

    def _import_legacy_data(self, legacy_dir: Path) -> None:
        stats_file = legacy_dir / "pvp.yml"
        claims_file = legacy_dir / "kit-claims.yml"
        imported = 0
        for path, target_key in ((stats_file, "players"), (claims_file, "kit_claims")):
            if not path.is_file():
                continue
            try:
                payload = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
                records = payload.get("players", {}) if isinstance(payload, dict) else {}
                if not isinstance(records, dict):
                    continue
                target = self.store.setdefault(target_key, {})
                for raw_id, record in records.items():
                    try:
                        player_id = str(UUID(str(raw_id)))
                    except (ValueError, TypeError, AttributeError):
                        continue
                    if not isinstance(record, dict):
                        continue
                    current = target.setdefault(player_id, {})
                    for key, value in record.items():
                        if key not in current:
                            current[key] = value
                            imported += 1
            except (OSError, UnicodeError, yaml.YAMLError, ValueError) as exc:
                self.logger.warning(f"Не удалось импортировать {path.name}: {exc}. Старый файл не изменён.")
        if imported:
            self._save()
            self.logger.info(f"Импортировано старых PvP-записей: {imported}. YAML-файлы не изменялись.")

    @event_handler
    def on_actor_damage(self, event: ActorDamageEvent) -> None:
        if event.is_cancelled or not isinstance(event.actor, Player):
            return
        victim = event.actor
        attacker = event.damage_source.actor
        if not isinstance(attacker, Player) or attacker.unique_id == victim.unique_id:
            return
        first, second = str(attacker.unique_id), str(victim.unique_id)
        until = time.monotonic() + self.duration_ms / 1000
        self._link_opponents(first, second)
        self.tagged_until[first] = until
        self.tagged_until[second] = until
        self.last_damager[second] = first
        self._update_bar(attacker, until)
        self._update_bar(victim, until)

    @event_handler
    def on_player_death(self, event: PlayerDeathEvent) -> None:
        victim = event.player
        victim_id = str(victim.unique_id)
        self._increment(victim_id, "deaths")
        source = event.damage_source.actor
        attacker_id = str(source.unique_id) if isinstance(source, Player) else self.last_damager.get(victim_id)
        if attacker_id and attacker_id != victim_id:
            self._increment(attacker_id, "kills")
            attacker = self.server.get_player(UUID(attacker_id))
            if attacker:
                attacker.send_message(f"§d✦ NEXORA PvP §8» §aУбийство засчитано. §7Всего: §f{self.get_kills(attacker_id)}")
        self._clear_combat(victim_id)
        self._save()

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        player = event.player
        player_id = str(player.unique_id)
        if self._is_tagged(player_id):
            self._increment(player_id, "deaths")
            opponent_id = self.opponents.get(player_id)
            if opponent_id:
                self._increment(opponent_id, "kills")
                opponent = self.server.get_player(UUID(opponent_id))
                if opponent:
                    opponent.send_message(f"§d✦ NEXORA PvP §8» §a{player.name} вышел во время боя. Убийство засчитано.")
            self.server.broadcast_message(f"§d✦ NEXORA PvP §8» §c{player.name} §7вышел во время боя и получил смерть.")
        self._clear_combat(player_id)
        self.pearl_until.pop(player_id, None)
        self._save()

    @event_handler
    def on_player_interact(self, event: PlayerInteractEvent) -> None:
        if event.is_cancelled or event.action not in {
            PlayerInteractEvent.RIGHT_CLICK_AIR, PlayerInteractEvent.RIGHT_CLICK_BLOCK
        }:
            return
        item = event.item
        if item is None or item.type.id != "minecraft:ender_pearl" or self.pearl_cooldown_ms <= 0:
            return
        player = event.player
        player_id = str(player.unique_id)
        now = time.monotonic()
        until = self.pearl_until.get(player_id, 0.0)
        if until > now:
            event.is_cancelled = True
            player.send_tip(f"§d✦ §fЭндер-жемчуг перезаряжается: §d{int(until - now + 0.999)}с")
            return
        self.pearl_until[player_id] = now + self.pearl_cooldown_ms / 1000
        player.send_tip(f"§d✦ §fЭндер-жемчуг использован §8• §7КД §d{self.pearl_cooldown_ms // 1000}с")

    def _tick(self) -> None:
        now = time.monotonic()
        for player_id, until in list(self.tagged_until.items()):
            player = self.server.get_player(UUID(player_id))
            if until <= now:
                self._clear_combat(player_id)
                if player:
                    player.send_tip("§a✓ Боевой режим завершён")
            elif player:
                self._update_bar(player, until)
                player.send_tip(f"§d✦ §fБОЕВОЙ РЕЖИМ §8┃ §c{int(until - now + 0.999)}с")
        for player_id, until in list(self.pearl_until.items()):
            if until <= now:
                self.pearl_until.pop(player_id, None)
                player = self.server.get_player(UUID(player_id))
                if player:
                    player.send_tip("§a✓ Эндер-жемчуг готов к использованию")

    def _update_bar(self, player: Player, until: float) -> None:
        player_id = str(player.unique_id)
        remaining = max(0.0, until - time.monotonic())
        bar = self.bars.get(player_id)
        if bar is None:
            bar = self.server.create_boss_bar("§l§d⚔ NEXORA §8» §cБОЕВОЙ РЕЖИМ", BarColor.PURPLE, BarStyle.SOLID)
            bar.add_player(player)
            self.bars[player_id] = bar
        bar.title = f"§l§d⚔ NEXORA §8» §cБОЕВОЙ РЕЖИМ §8┃ §f{int(remaining + 0.999)} сек."
        bar.progress = max(0.0, min(1.0, remaining / (self.duration_ms / 1000)))

    def _link_opponents(self, first: str, second: str) -> None:
        self._unlink_opponent(first)
        self._unlink_opponent(second)
        self.opponents[first] = second
        self.opponents[second] = first

    def _unlink_opponent(self, player_id: str) -> None:
        previous = self.opponents.pop(player_id, None)
        if previous and self.opponents.get(previous) == player_id:
            self.opponents.pop(previous, None)

    def _clear_combat(self, player_id: str) -> None:
        self.tagged_until.pop(player_id, None)
        self.last_damager.pop(player_id, None)
        self._unlink_opponent(player_id)
        bar = self.bars.pop(player_id, None)
        if bar:
            bar.remove_all()

    def _is_tagged(self, player_id: str) -> bool:
        return self.tagged_until.get(player_id, 0.0) > time.monotonic()

    def _increment(self, player_id: str, field: str) -> None:
        record = self.store.setdefault("players", {}).setdefault(player_id, {})
        record[field] = int(record.get(field, 0)) + 1

    def get_kills(self, player_id: Any) -> int:
        return int(self.store.get("players", {}).get(str(player_id), {}).get("kills", 0))

    def get_deaths(self, player_id: Any) -> int:
        return int(self.store.get("players", {}).get(str(player_id), {}).get("deaths", 0))

    def get_combat_seconds(self, player_id: Any) -> int:
        remaining = self.tagged_until.get(str(player_id), 0.0) - time.monotonic()
        return max(0, int(remaining + 0.999))

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        name = command.name.lower()
        if name == "pvpstats":
            target = self.server.get_player(args[0]) if args else sender if isinstance(sender, Player) else None
            if target is None:
                sender.send_message("§cИгрок должен быть онлайн. Использование: /pvpstats [игрок]")
                return True
            sender.send_message("§l§dNEXORA PvP §8| §fСТАТИСТИКА")
            sender.send_message(f"§7Игрок: §f{target.name}")
            sender.send_message(f"§cУбийства: §f{self.get_kills(target.unique_id)}")
            sender.send_message(f"§7Смерти: §f{self.get_deaths(target.unique_id)}")
            return True
        if name == "pvpkit":
            if not isinstance(sender, Player):
                sender.send_message("§cЭта команда доступна только игроку.")
                return True
            if args:
                return self._claim(sender, args[0].lower())
            self._open_kit_menu(sender)
            return True
        return False

    def _open_kit_menu(self, player: Player) -> None:
        available = []
        form = ActionForm(
            title="§l§d⚔ NEXORA PvP-КИТЫ",
            content="§7Выбери боевой набор. §8Перезарядка каждого набора — 24 часа.",
            on_submit=lambda selected, index: self._claim(selected, available[index])
            if 0 <= index < len(available) else None,
        )
        for kit_id in self.KIT_ORDER:
            if not self._has_access(player, kit_id):
                continue
            cfg = self.kits.get(kit_id, {})
            if not isinstance(cfg, dict) or not cfg.get("items"):
                continue
            available.append(kit_id)
            remaining = 0 if player.is_op else self._remaining(player.unique_id, kit_id)
            label = str(cfg.get("name", kit_id.upper()))
            form.add_button(label + (f"\n§7Повторно через {self._format_time(remaining)}" if remaining else "\n§aДоступен к получению"))
        form.add_button("§cЗакрыть")
        if not available:
            player.send_message("§d✦ NEXORA PvP §8» §cНет доступных наборов.")
            return
        player.send_form(form)

    def _claim(self, player: Player, kit_id: str) -> bool:
        cfg = self.kits.get(kit_id)
        if not isinstance(cfg, dict) or not cfg.get("items"):
            player.send_message("§d✦ NEXORA PvP §8» §cТакого набора нет. Используй §f/pvpkit§c.")
            return True
        if not self._has_access(player, kit_id):
            player.send_message("§d✦ NEXORA PvP §8» §cЭтот набор доступен только владельцам соответствующей привилегии.")
            return True
        remaining = 0 if player.is_op else self._remaining(player.unique_id, kit_id)
        if remaining > 0:
            player.send_message(f"§d✦ NEXORA PvP §8» §cНабор перезаряжается: §f{self._format_time(remaining)}")
            return True
        stacks = self._build_stacks(cfg.get("items", []))
        if not stacks:
            player.send_message("§d✦ NEXORA PvP §8» §cВ наборе нет поддерживаемых предметов.")
            return True
        free_slots = sum(1 for item in player.inventory.contents if item is None)
        if free_slots < len(stacks):
            player.send_message("§d✦ NEXORA PvP §8» §cОсвободи инвентарь: нужно минимум " + str(len(stacks)) + " свободных слотов.")
            return True
        leftovers = player.inventory.add_item(*stacks)
        if leftovers:
            player.send_message("§d✦ NEXORA PvP §8» §cНе все предметы поместились. Перезарядка не запущена.")
            return True
        self.store.setdefault("kit_claims", {}).setdefault(str(player.unique_id), {})[kit_id] = int(time.time() * 1000)
        self._save()
        player.send_message(f"§d✦ NEXORA PvP §8» §aНабор {cfg.get('name', kit_id)} §aполучен.")
        return True

    def _build_stacks(self, specs: list[str]) -> list[ItemStack]:
        stacks = []
        for spec in specs:
            try:
                parts = str(spec).split(":", 3)
                legacy_id, meta, amount = int(parts[0]), int(parts[1]), int(parts[2])
                item_name = self.LEGACY_ITEMS.get(legacy_id)
                if not item_name or amount < 1:
                    raise ValueError(spec)
                stack = ItemStack(item_name, amount, meta)
                if len(parts) > 3 and parts[3]:
                    item_meta = stack.item_meta
                    for pair in parts[3].split(","):
                        enchant_id, level = pair.split("=", 1)
                        enchant_name = self.ENCHANTMENTS.get(int(enchant_id))
                        if enchant_name:
                            enchant = Enchantment.get(enchant_name)
                            if enchant:
                                item_meta.add_enchant(enchant.id, int(level), True)
                    stack.set_item_meta(item_meta)
                stacks.append(stack)
            except (ValueError, TypeError, IndexError) as exc:
                self.logger.warning(f"Пропущен некорректный предмет PvP-кита {spec!r}: {exc}")
        return stacks

    def _has_access(self, player: Player, kit_id: str) -> bool:
        if kit_id in {"start", "daily"} or player.is_op:
            return True
        core = self.server.plugin_manager.get_plugin("nexora_core")
        if core is None:
            return False
        try:
            rank = core._donate_rank(player)
        except Exception:
            return False
        tier = self.RANK_KITS.get(rank)
        if tier is None:
            return False
        return self.KIT_ORDER.index(kit_id) <= self.KIT_ORDER.index(tier)

    def _remaining(self, player_id: UUID, kit_id: str) -> int:
        value = self.store.get("kit_claims", {}).get(str(player_id), {}).get(kit_id, 0)
        try:
            claimed = int(value)
        except (ValueError, TypeError):
            return 0
        cooldown = int(self.kits.get(kit_id, {}).get("cooldown-seconds", 86400))
        return max(0, claimed + cooldown * 1000 - int(time.time() * 1000))

    @staticmethod
    def _format_time(milliseconds: int) -> str:
        seconds = max(0, (milliseconds + 999) // 1000)
        hours, remainder = divmod(seconds, 3600)
        minutes, seconds = divmod(remainder, 60)
        if hours:
            return f"{hours}ч {minutes}м"
        if minutes:
            return f"{minutes}м {seconds}с"
        return f"{seconds}с"
