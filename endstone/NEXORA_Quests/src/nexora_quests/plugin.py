import json
from datetime import date
from pathlib import Path
from typing import Any

import yaml
from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import ActorDeathEvent, BlockBreakEvent, PlayerInteractActorEvent, PlayerJoinEvent, event_handler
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
            "usages": ["/quests", "/quests admin tokens <player: target> <amount: int>", "/quests admin bind <miner|lumberjack|hunter>"],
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

    # Постоянные цепочки поручений: следующий этап открывается только
    # после сдачи предыдущего. Прогресс хранится отдельно для каждого игрока.
    TRADERS = {
        "miner": {
            "title": "§6⛏ Шахтёр",
            "ranks": ["Новичок", "Ученик", "Крепкий старатель", "Мастер шахты", "Легенда шахт"],
            "quests": [
                {"id": "miner_1", "title": "Первые кирки", "description": "Помоги шахтёру подготовить запас камня.", "objectives": [("stone", 32, "Камень")], "tokens": 25, "xp": 50},
                {"id": "miner_2", "title": "Уголь для кузни", "description": "Добудь уголь и подготовь камень для плавки.", "objectives": [("coal_ore", 12, "Угольная руда"), ("stone", 48, "Камень")], "tokens": 40, "xp": 75},
                {"id": "miner_3", "title": "Железная жила", "description": "Найди железную руду и принеси уголь.", "objectives": [("iron_ore", 10, "Железная руда"), ("coal_ore", 16, "Угольная руда")], "tokens": 65, "xp": 100},
                {"id": "miner_4", "title": "Глубокие пласты", "description": "Покажи, что не боишься спуститься глубже.", "objectives": [("iron_ore", 24, "Железная руда"), ("diamond_ore", 3, "Алмазная руда")], "tokens": 100, "xp": 150},
                {"id": "miner_5", "title": "Король шахты", "description": "Заверши большую добычу для шахтёрской гильдии.", "objectives": [("stone", 128, "Камень"), ("iron_ore", 32, "Железная руда"), ("diamond_ore", 5, "Алмазная руда")], "tokens": 180, "xp": 250},
            ],
        },
        "lumberjack": {
            "title": "§a♣ Лесник",
            "ranks": ["Подмастерье", "Лесоруб", "Хранитель рощи", "Мастер леса", "Легенда чащи"],
            "quests": [
                {"id": "wood_1", "title": "Пробная вырубка", "description": "Собери первую партию древесины.", "objectives": [("logs", 16, "Брёвна")], "tokens": 25, "xp": 50},
                {"id": "wood_2", "title": "Заказ плотника", "description": "Плотнику нужна большая партия брёвен.", "objectives": [("logs", 32, "Брёвна")], "tokens": 40, "xp": 75},
                {"id": "wood_3", "title": "Запас на зиму", "description": "Заготовь древесину для поселения.", "objectives": [("logs", 64, "Брёвна")], "tokens": 65, "xp": 100},
                {"id": "wood_4", "title": "Лесная артель", "description": "Помоги снабдить строительную артель.", "objectives": [("logs", 96, "Брёвна")], "tokens": 100, "xp": 150},
                {"id": "wood_5", "title": "Хозяин леса", "description": "Выполни самый крупный заказ лесной гильдии.", "objectives": [("logs", 160, "Брёвна")], "tokens": 180, "xp": 250},
            ],
        },
        "hunter": {
            "title": "§c⚔ Охотник",
            "ranks": ["Следопыт", "Охотник", "Истребитель", "Ветеран", "Легенда охоты"],
            "quests": [
                {"id": "hunt_1", "title": "Первая добыча", "description": "Докажи, что умеешь защищать поселение.", "objectives": [("mobs", 5, "Монстры")], "tokens": 25, "xp": 50},
                {"id": "hunt_2", "title": "Ночная угроза", "description": "Отправь на покой ещё несколько монстров.", "objectives": [("mobs", 12, "Монстры")], "tokens": 40, "xp": 75},
                {"id": "hunt_3", "title": "Опасная территория", "description": "Очисти окрестности от опасных существ.", "objectives": [("mobs", 20, "Монстры")], "tokens": 65, "xp": 100},
                {"id": "hunt_4", "title": "Проверка ветерана", "description": "Покажи выдержку в долгой охоте.", "objectives": [("mobs", 35, "Монстры")], "tokens": 100, "xp": 150},
                {"id": "hunt_5", "title": "Главный охотник", "description": "Заверши легендарное поручение гильдии.", "objectives": [("mobs", 60, "Монстры")], "tokens": 180, "xp": 250},
            ],
        },
    }

    def on_enable(self) -> None:
        self.data = JsonStore(self.data_folder / "players.json")
        self.dirty = False
        self.pending_bind: dict[str, str] = {}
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
        trader_data = record.setdefault("traders", {})
        completed = sum(len(trader_data.get(trader_id, {}).get("claimed", [])) for trader_id in self.TRADERS)
        form = ActionForm(
            title="§l§0✦ NEXORA · ГИЛЬДИЯ ЗАДАНИЙ",
            content=(
                "§8━━━━━━━━━━━━━━━━━━━━\n§bГИЛЬДИЯ ПРИКЛЮЧЕНЦЕВ\n"
                "§7Бери поручения у мастеров, повышай репутацию и открывай новые этапы.\n\n"
                f"§e✦ Жетоны: §f{record.get('tokens', 0)}   §a✔ Цепочек пройдено: §f{completed}/15\n"
                "§8━━━━━━━━━━━━━━━━━━━━\n§7Выбери, к кому обратиться:"
            ),
            on_submit=lambda selected, index: (
                self._open_trader_menu(selected, "miner") if index == 0 else
                self._open_trader_menu(selected, "lumberjack") if index == 1 else
                self._open_trader_menu(selected, "hunter") if index == 2 else
                self._open_list(selected, "daily") if index == 3 else
                self._open_list(selected, "weekly") if index == 4 else
                self._open_tokens(selected) if index == 5 else None
            ),
        )
        form.add_button("§l§6⛏ ШАХТЁР\n§8Добыча руды · 5 этапов")
        form.add_button("§l§a♣ ЛЕСНИК\n§8Заготовка древесины · 5 этапов")
        form.add_button("§l§c⚔ ОХОТНИК\n§8Охота на монстров · 5 этапов")
        form.add_button("§l§e☀ ЕЖЕДНЕВНЫЕ\n§8Обновляются каждый день")
        form.add_button("§l§6♛ НЕДЕЛЬНЫЕ\n§8Большие испытания")
        form.add_button("§l§b✦ МОИ ЖЕТОНЫ\n§8Баланс и награды")
        form.add_button("§7✕ ЗАКРЫТЬ")

    def _trader_state(self, player: Player, trader_id: str) -> dict[str, Any]:
        record = self._player_data(player)
        return record.setdefault("traders", {}).setdefault(
            trader_id, {"claimed": [], "progress": {}}
        )

    @staticmethod
    def _objective_matches(objective: str, block_id: str) -> bool:
        if objective == "logs":
            return block_id in NEXORAQuests.LOG_BLOCKS
        if objective == "stone":
            return block_id == "minecraft:stone"
        if objective == "coal_ore":
            return block_id.endswith(":coal_ore") or block_id.endswith(":deepslate_coal_ore")
        if objective == "iron_ore":
            return block_id.endswith(":iron_ore") or block_id.endswith(":deepslate_iron_ore")
        if objective == "diamond_ore":
            return block_id.endswith(":diamond_ore") or block_id.endswith(":deepslate_diamond_ore")
        return False

    def _add_trader_progress(self, player: Player, objective: str, amount: int = 1) -> None:
        record = self._player_data(player)
        traders = record.setdefault("traders", {})
        for trader_id, trader in self.TRADERS.items():
            state = traders.setdefault(trader_id, {"claimed": [], "progress": {}})
            quest_index = len(state.setdefault("claimed", []))
            if quest_index >= len(trader["quests"]):
                continue
            quest = trader["quests"][quest_index]
            progress = state.setdefault("progress", {}).setdefault(quest["id"], {})
            for objective_id, target, _label in quest["objectives"]:
                matched = objective == "mobs" if objective_id == "mobs" else self._objective_matches(objective_id, objective)
                if matched:
                    progress[objective_id] = min(target, int(progress.get(objective_id, 0)) + amount)
                    self.dirty = True

    def _open_trader_menu(self, player: Player, trader_id: str) -> None:
        trader = self.TRADERS[trader_id]
        state = self._trader_state(player, trader_id)
        claimed = state.setdefault("claimed", [])
        current = len(claimed)
        rank = trader["ranks"][min(current, len(trader["ranks"]) - 1)]
        form = ActionForm(
            title=f"§l§0{trader['title']} · ГИЛЬДИЯ",
            content=(
                f"{trader['title']} §7· §f{rank}\n"
                f"§7Выполнено поручений: §f{current}/{len(trader['quests'])}\n"
                "§8Следующее поручение откроется после сдачи текущего."
            ),
            on_submit=lambda selected, index: (
                self._open_trader_quest(selected, trader_id, index)
                if 0 <= index < len(trader["quests"]) else self._open_journal(selected)
            ),
        )
        progress_data = state.setdefault("progress", {})
        for index, quest in enumerate(trader["quests"]):
            if index < current:
                status = "§a✔ СДАНО"
            elif index == current:
                values = progress_data.get(quest["id"], {})
                done = all(int(values.get(obj, 0)) >= target for obj, target, _label in quest["objectives"])
                status = "§e★ ГОТОВО К СДАЧЕ" if done else "§b▶ АКТИВНО"
            else:
                status = "§8🔒 ЗАКРЫТО"
            form.add_button(f"§l§f{index + 1}. {quest['title']}\n{status}")
        form.add_button("§7← НАЗАД")
        player.send_form(form)

    def _open_trader_quest(self, player: Player, trader_id: str, quest_index: int) -> None:
        trader = self.TRADERS[trader_id]
        state = self._trader_state(player, trader_id)
        claimed = state.setdefault("claimed", [])
        if quest_index >= len(trader["quests"]) or quest_index > len(claimed):
            player.send_message(f"{self.PREFIX}§cЭто поручение пока закрыто.")
            self._open_trader_menu(player, trader_id)
            return
        quest = trader["quests"][quest_index]
        progress = state.setdefault("progress", {}).setdefault(quest["id"], {})
        complete = all(int(progress.get(obj, 0)) >= target for obj, target, _label in quest["objectives"])
        already_claimed = quest["id"] in claimed
        lines = [
            f"{trader['title']} §8· §fЭтап {quest_index + 1}",
            f"§l§f{quest['title']}",
            f"§7{quest['description']}",
            "",
            "§l§bЦЕЛИ ПОРУЧЕНИЯ",
        ]
        for objective, target, label in quest["objectives"]:
            value = min(target, int(progress.get(objective, 0)))
            color = "§a" if value >= target else "§e"
            lines.append(f"{color}● §f{label}: {value}/{target}")
            lines.append(f"§8{self._bar(value, target)}")
        lines.extend(["", "§l§6НАГРАДА", f"§e✦ {quest['tokens']} жетонов", f"§b✧ {quest['xp']} опыта", ""])
        lines.append("§aПоручение выполнено — можно забрать награду." if complete and not already_claimed else
                     "§aНаграда уже получена." if already_claimed else "§7Выполняй цели — прогресс сохранится.")
        def submit(selected: Player, index: int) -> None:
            if complete and not already_claimed and index == 0:
                self._claim_trader_quest(selected, trader_id, quest_index)
            else:
                self._open_trader_menu(selected, trader_id)
        form = ActionForm(
            title="§l§0✦ КАРТОЧКА ПОРУЧЕНИЯ",
            content="\n".join(lines),
            on_submit=submit,
        )
        if complete and not already_claimed:
            form.add_button("§l§a✦ СДАТЬ ПОРУЧЕНИЕ")
        form.add_button("§7← К СПИСКУ ПОРУЧЕНИЙ")
        player.send_form(form)

    def _claim_trader_quest(self, player: Player, trader_id: str, quest_index: int) -> None:
        trader = self.TRADERS[trader_id]
        state = self._trader_state(player, trader_id)
        claimed = state.setdefault("claimed", [])
        if quest_index != len(claimed) or quest_index >= len(trader["quests"]):
            return
        quest = trader["quests"][quest_index]
        progress = state.setdefault("progress", {}).setdefault(quest["id"], {})
        if not all(int(progress.get(obj, 0)) >= target for obj, target, _label in quest["objectives"]):
            return
        claimed.append(quest["id"])
        record = self._player_data(player)
        record["tokens"] = int(record.get("tokens", 0)) + quest["tokens"]
        self.data.save()
        self.dirty = False
        player.give_exp(quest["xp"])
        player.send_message(f"{self.PREFIX}§aПоручение «{quest['title']}» сдано!")
        player.send_message(f"§7Награда: §e+{quest['tokens']} жетонов §8и §b+{quest['xp']} XP§7.")
        next_index = len(claimed)
        if next_index < len(trader["quests"]):
            player.send_message(f"{self.PREFIX}§dОткрыто новое поручение: §f{trader['quests'][next_index]['title']}§d!")
        else:
            player.send_message(f"{self.PREFIX}§6Ты достиг максимального ранга: §f{trader['ranks'][-1]}§6!")
        self._open_trader_menu(player, trader_id)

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
        self._add_trader_progress(player, block_id)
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
            self._add_trader_progress(killer, "mobs", 1)

    @event_handler
    def on_player_interact_actor(self, event: PlayerInteractActorEvent) -> None:
        player = event.player
        actor = event.actor
        pending = self.pending_bind.get(self._uuid(player))
        if pending:
            trader = self.TRADERS[pending]
            actor.name_tag = f"{trader['title']} §8[NEXORA:{pending}]"
            self.pending_bind.pop(self._uuid(player), None)
            player.send_message(f"{self.PREFIX}§aКвестодатель привязан: {trader['title']}§a. Нажми на него ещё раз, чтобы открыть поручения.")
            return
        name_tag = str(actor.name_tag or "")
        for trader_id in self.TRADERS:
            if f"[NEXORA:{trader_id}]" in name_tag:
                self._open_trader_menu(player, trader_id)
                return

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if args and args[0].lower() == "admin":
            if not sender.is_op and not sender.has_permission("nexora.quests.admin"):
                sender.send_message(f"{self.PREFIX}§cНедостаточно прав.")
                return True
            if len(args) >= 3 and args[1].lower() == "bind":
                if not isinstance(sender, Player):
                    sender.send_message(f"{self.PREFIX}§cПривязку нужно выполнять в игре.")
                    return True
                trader_id = args[2].lower()
                if trader_id not in self.TRADERS:
                    sender.send_message(f"{self.PREFIX}§eИспользуй: /quests admin bind <miner|lumberjack|hunter>")
                    return True
                self.pending_bind[self._uuid(sender)] = trader_id
                sender.send_message(f"{self.PREFIX}§eТеперь нажми на NPC или жителя, которого хочешь сделать квестодателем.")
                return True
            if len(args) < 4 or args[1].lower() != "tokens":
                sender.send_message(f"{self.PREFIX}§e/quests admin tokens <игрок> <количество> §8| §e/quests admin bind <miner|lumberjack|hunter>")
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
