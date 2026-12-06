from __future__ import annotations

import json
from datetime import date
from pathlib import Path
from typing import Any

import yaml
from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import ActorDeathEvent, BlockBreakEvent, PlayerJoinEvent, event_handler
from endstone.form import ActionForm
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


class NEXORAQuests(Plugin):
    api_version = "0.11"
    commands = {
        "quests": {
            "description": "Журнал ежедневных и еженедельных заданий NEXORA.",
            "usages": ["/quests", "/quests admin tokens <player: target> <amount: int>"],
            "permissions": ["nexora.quests.use"],
        },
    }
    permissions = {
        "nexora.quests.use": {
            "description": "Открывать журнал заданий.",
            "default": True,
        },
        "nexora.quests.admin": {
            "description": "Выдавать жетоны заданий.",
            "default": "op",
        },
    }

    PREFIX = "§6✦ NEXORA §8» "
    DAILY = ("stone", "wood", "hunt", "play")
    WEEKLY = ("miner", "hunter", "adventurer")
    LOG_BLOCKS = {
        "minecraft:oak_log", "minecraft:spruce_log", "minecraft:birch_log",
        "minecraft:jungle_log", "minecraft:acacia_log", "minecraft:dark_oak_log",
        "minecraft:mangrove_log", "minecraft:cherry_log", "minecraft:log", "minecraft:log2",
    }
    TARGETS = {
        "stone": 32, "wood": 16, "hunt": 5, "play": 30,
        "miner": 250, "hunter": 50, "adventurer": 180,
    }
    TITLES = {
        "stone": "§f⛏ Каменный промысел",
        "wood": "§a♣ Лесоруб",
        "hunt": "§c⚔ Охотник",
        "play": "§b◷ Время приключений",
        "miner": "§6◆ Великий шахтёр",
        "hunter": "§c✦ Истребитель",
        "adventurer": "§d✧ Путешественник",
    }
    DESCRIPTIONS = {
        "stone": "Добудь 32 каменных блока.",
        "wood": "Сруби 16 блоков древесины.",
        "hunt": "Победи 5 любых монстров.",
        "play": "Проведи в игре 30 минут.",
        "miner": "Добудь 250 каменных блоков за неделю.",
        "hunter": "Победи 50 монстров за неделю.",
        "adventurer": "Проведи в игре 180 минут за неделю.",
    }
    REWARD_TOKENS = {
        "stone": 15, "wood": 15, "hunt": 25, "play": 20,
        "miner": 100, "hunter": 150, "adventurer": 120,
    }
    REWARD_XP = {
        "stone": 30, "wood": 30, "hunt": 45, "play": 45,
        "miner": 150, "hunter": 200, "adventurer": 175,
    }

    def on_enable(self) -> None:
        self.data = JsonStore(self.data_folder / "players.json")
        self.dirty = False
        self._import_legacy_data()
        self.playtime_task = self.server.scheduler.run_task(
            self, self._tick_playtime, delay=1200, period=1200
        )
        self.register_events(self)
        self.logger.info("NEXORA_Quests 1.0.0 включён: ежедневные и еженедельные задания.")

    def on_disable(self) -> None:
        if self.data is not None:
            self.data.save()

    def _import_legacy_data(self) -> None:
        if self.data.data.get("players"):
            return
        candidates = (self.data_folder / "legacy", self.data_folder, self.data_folder.parent / "NEXORA_Quests")
        source = next((folder / "players.yml" for folder in candidates if (folder / "players.yml").exists()), None)
        if source is None:
            return
        try:
            raw = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
            players = raw.get("players", {}) if isinstance(raw, dict) else {}
            if not isinstance(players, dict):
                raise ValueError("players.yml must contain a players mapping")
            converted: dict[str, Any] = {}
            for player_id, record in players.items():
                if not isinstance(record, dict):
                    continue
                daily = record.get("daily", {})
                weekly = record.get("weekly", {})
                if not isinstance(daily, dict):
                    daily = {}
                if not isinstance(weekly, dict):
                    weekly = {}
                converted[str(player_id)] = {
                    "daily_date": str(record.get("daily-date", "")),
                    "weekly_date": str(record.get("weekly-date", "")),
                    "daily": {
                        "stone": int(daily.get("stone", 0) or 0),
                        "wood": int(daily.get("wood", 0) or 0),
                        "hunt": int(daily.get("hunt", 0) or 0),
                        "play": int(daily.get("play", 0) or 0),
                        "claimed": [part for part in str(daily.get("claimed", "")).split(",") if part],
                    },
                    "weekly": {
                        "miner": int(weekly.get("miner", 0) or 0),
                        "hunter": int(weekly.get("hunter", 0) or 0),
                        "adventurer": int(weekly.get("adventurer", 0) or 0),
                        "claimed": [part for part in str(weekly.get("claimed", "")).split(",") if part],
                    },
                    "tokens": max(0, int(record.get("tokens", 0) or 0)),
                }
            if converted:
                self.data.data["players"] = converted
                self.data.save()
                self.logger.info(f"Импортированы данные заданий для игроков: {len(converted)}. players.yml оставлен без изменений.")
        except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
            self.logger.error(f"Не удалось импортировать старый players.yml: {exc}. Исходный файл не изменён.")

    @staticmethod
    def _uuid(player: Player) -> str:
        return str(player.unique_id)

    def _player_data(self, player: Player) -> dict[str, Any]:
        return self.data.data.setdefault("players", {}).setdefault(
            self._uuid(player),
            {
                "daily_date": "",
                "weekly_date": "",
                "daily": {},
                "weekly": {},
                "tokens": 0,
            },
        )

    @staticmethod
    def _today() -> str:
        return date.today().isoformat()

    @staticmethod
    def _week() -> str:
        current = date.today().isocalendar()
        return f"{current.year}-W{current.week}"

    def _prepare(self, player: Player) -> dict[str, Any]:
        record = self._player_data(player)
        if record.get("daily_date") != self._today():
            record["daily_date"] = self._today()
            record["daily"] = {key: 0 for key in self.DAILY}
            record["daily"]["claimed"] = []
            self.dirty = True
        if record.get("weekly_date") != self._week():
            record["weekly_date"] = self._week()
            record["weekly"] = {key: 0 for key in self.WEEKLY}
            record["weekly"]["claimed"] = []
            self.dirty = True
        record.setdefault("daily", {}).setdefault("claimed", [])
        record.setdefault("weekly", {}).setdefault("claimed", [])
        record.setdefault("tokens", 0)
        return record

    def _progress(self, player: Player, period: str, quest_id: str) -> int:
        record = self._prepare(player)
        return int(record.get(period, {}).get(quest_id, 0))

    def _add(self, player: Player, period: str, quest_id: str, amount: int = 1) -> None:
        record = self._prepare(player)
        progress = record[period]
        progress[quest_id] = min(self.TARGETS[quest_id], int(progress.get(quest_id, 0)) + amount)
        self.dirty = True

    def _claimed(self, player: Player, period: str, quest_id: str) -> bool:
        record = self._prepare(player)
        return quest_id in record[period].get("claimed", [])

    def _claim(self, player: Player, period: str, quest_id: str) -> None:
        if self._progress(player, period, quest_id) < self.TARGETS[quest_id] or self._claimed(player, period, quest_id):
            return
        record = self._prepare(player)
        record[period].setdefault("claimed", []).append(quest_id)
        tokens = self.REWARD_TOKENS[quest_id]
        xp = self.REWARD_XP[quest_id]
        record["tokens"] = int(record.get("tokens", 0)) + tokens
        self.data.save()
        self.dirty = False
        player.give_exp(xp)
        player.send_message(f"{self.PREFIX}§aЗадание выполнено!")
        player.send_message(f"§7Награда: §e+{tokens} жетонов §8и §b+{xp} XP§7.")
        player.send_message("§8Жетоны можно будет использовать в будущих системах NEXORA.")

    def _target(self, quest_id: str) -> int:
        return self.TARGETS[quest_id]

    @staticmethod
    def _bar(value: int, maximum: int) -> str:
        filled = min(10, int(value * 10 / maximum))
        return "§a" + "▰" * filled + "§8" + "▱" * (10 - filled)

    def _open_journal(self, player: Player) -> None:
        record = self._prepare(player)
        daily_done = sum(1 for quest_id in self.DAILY if quest_id in record["daily"]["claimed"])
        form = ActionForm(
            title="§l§0✦ NEXORA · ЖУРНАЛ ЗАДАНИЙ",
            content=(
                "§8━━━━━━━━━━━━━━━━━━━━\n§bПУТЬ ПРИКЛЮЧЕНИЙ\n"
                "§7Ежедневные и недельные испытания\n\n"
                f"§e✦ Жетоны: §f{record.get('tokens', 0)}    §a✔ Сегодня: §f{daily_done}/4\n"
                "§8Обновление ежедневных заданий: §f00:00\n"
                "§8━━━━━━━━━━━━━━━━━━━━\n§7Выбери раздел:"
            ),
            on_submit=lambda selected, index: self._open_list(selected, "daily")
            if index == 0 else self._open_list(selected, "weekly")
            if index == 1 else self._open_tokens(selected) if index == 2 else None,
        )
        form.add_button("§l§e☀ ЕЖЕДНЕВНЫЕ ЗАДАНИЯ\n§8Новые испытания каждый день")
        form.add_button("§l§6♛ НЕДЕЛЬНЫЕ ИСПЫТАНИЯ\n§8Большие цели и награды")
        form.add_button("§l§b✦ МОИ ЖЕТОНЫ\n§8Баланс и информация")
        form.add_button("§l§7✕ ЗАКРЫТЬ")
        player.send_form(form)

    def _open_list(self, player: Player, period: str) -> None:
        self._prepare(player)
        quest_ids = self.DAILY if period == "daily" else self.WEEKLY
        title = "§l§0☀ ЕЖЕДНЕВНЫЕ ЗАДАНИЯ" if period == "daily" else "§l§0♛ НЕДЕЛЬНЫЕ ИСПЫТАНИЯ"
        form = ActionForm(
            title=title,
            content="§7Выполняй цели, забирай награды и развивайся.\n§8Нажми на задание для подробностей.",
            on_submit=lambda selected, index: self._open_quest(selected, period, quest_ids[index])
            if 0 <= index < len(quest_ids) else self._open_journal(selected),
        )
        for quest_id in quest_ids:
            value = self._progress(player, period, quest_id)
            maximum = self._target(quest_id)
            status = "§a✓ ПОЛУЧЕНО" if self._claimed(player, period, quest_id) else (
                "§e★ ГОТОВО К СБОРУ" if value >= maximum else "§7В ПРОЦЕССЕ"
            )
            form.add_button(f"{self.TITLES[quest_id]}\n{self._bar(value, maximum)} §f{value}/{maximum}  {status}")
        form.add_button("§7← НАЗАД В ЖУРНАЛ")
        player.send_form(form)

    def _open_quest(self, player: Player, period: str, quest_id: str) -> None:
        value = self._progress(player, period, quest_id)
        maximum = self._target(quest_id)
        is_claimed = self._claimed(player, period, quest_id)
        complete = value >= maximum
        content = (
            f"{self.TITLES[quest_id]}\n\n§7{self.DESCRIPTIONS[quest_id]}\n\n"
            "§8━━━━━━━━━━━━━━━━━━━━\n§fПРОГРЕСС\n"
            f"{self._bar(value, maximum)} §b{value}§7/§f{maximum}\n\n"
            "§fНАГРАДА\n"
            f"§e✦ {self.REWARD_TOKENS[quest_id]} жетонов\n"
            f"§b✧ {self.REWARD_XP[quest_id]} опыта\n\n"
            + ("§aНаграда уже получена." if is_claimed else
               "§eЦель выполнена! Забери награду." if complete else
               "§7Продолжай, у тебя всё получится!")
            + "\n§8━━━━━━━━━━━━━━━━━━━━"
        )
        def submit(selected: Player, index: int) -> None:
            if complete and not is_claimed and index == 0:
                self._claim(selected, period, quest_id)
            self._open_list(selected, period)
        form = ActionForm(
            title="§l§0✦ КАРТОЧКА ЗАДАНИЯ",
            content=content,
            on_submit=submit,
        )
        if complete and not is_claimed:
            form.add_button("§l§a✦ ЗАБРАТЬ НАГРАДУ")
        form.add_button("§7← НАЗАД")
        player.send_form(form)

    def _open_tokens(self, player: Player) -> None:
        record = self._prepare(player)
        form = ActionForm(
            title="§l§0✦ КОШЕЛЁК ПРИКЛЮЧЕНЦА",
            content=(
                f"§e✦ ТВОИ ЖЕТОНЫ: §f{record.get('tokens', 0)}\n\n"
                "§7Жетоны выдаются за выполненные задания.\n"
                "§8В будущих обновлениях их можно будет тратить в магазине NEXORA."
            ),
            on_submit=lambda selected, index: self._open_journal(selected),
        )
        form.add_button("§7← НАЗАД")
        player.send_form(form)

    def _tick_playtime(self) -> None:
        for player in self.server.online_players:
            self._add(player, "daily", "play", 1)
            self._add(player, "weekly", "adventurer", 1)
        if self.dirty:
            self.data.save()
            self.dirty = False

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        self._prepare(event.player)
        self.data.save()
        self.dirty = False

    @event_handler
    def on_block_break(self, event: BlockBreakEvent) -> None:
        player = event.player
        block_id = event.block.type.id
        if block_id == "minecraft:stone":
            self._add(player, "daily", "stone", 1)
            self._add(player, "weekly", "miner", 1)
        if block_id in self.LOG_BLOCKS:
            self._add(player, "daily", "wood", 1)

    @event_handler
    def on_actor_death(self, event: ActorDeathEvent) -> None:
        killer = event.damage_source.actor
        if not isinstance(killer, Player):
            killer = event.damage_source.damaging_actor
        if isinstance(killer, Player):
            self._add(killer, "daily", "hunt", 1)
            self._add(killer, "weekly", "hunter", 1)

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if args and args[0].lower() == "admin":
            if not sender.is_op and not sender.has_permission("nexora.quests.admin"):
                sender.send_message(f"{self.PREFIX}§cНедостаточно прав.")
                return True
            if len(args) < 4 or args[1].lower() != "tokens":
                sender.send_message(f"{self.PREFIX}§e/quests admin tokens <игрок> <количество>")
                return True
            target = next((player for player in self.server.online_players
                           if player.name.casefold() == args[2].casefold()), None)
            if target is None:
                sender.send_message(f"{self.PREFIX}§cИгрок должен быть онлайн.")
                return True
            try:
                amount = int(args[3])
                if amount < 0:
                    raise ValueError
            except ValueError:
                sender.send_message(f"{self.PREFIX}§cКоличество должно быть неотрицательным числом.")
                return True
            record = self._prepare(target)
            record["tokens"] = int(record.get("tokens", 0)) + amount
            self.data.save()
            self.dirty = False
            sender.send_message(f"{self.PREFIX}§aВыдано жетонов: §f{amount} §aигроку §f{target.name}")
            target.send_message(f"{self.PREFIX}§aТебе выдали §e{amount} §aжетонов.")
            return True
        if not isinstance(sender, Player):
            sender.send_message(f"{self.PREFIX}§cКоманда доступна только игроку.")
            return True
        if not sender.has_permission("nexora.quests.use"):
            sender.send_message(f"{self.PREFIX}§cНет прав.")
            return True
        self._open_journal(sender)
        return True
