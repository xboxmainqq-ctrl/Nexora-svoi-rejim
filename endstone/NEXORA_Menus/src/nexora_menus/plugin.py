from typing import Callable

from endstone import Player
from endstone.command import Command, CommandSender
from endstone.form import ActionForm
from endstone.plugin import Plugin


class NEXORAMenus(Plugin):
    """NEXORA's central navigation hub using native Bedrock ActionForms."""

    api_version = "0.11"
    soft_depend = [
        "nexora_core", "nexora_survival", "nexora_seller", "nexora_donshop",
        "nexora_cases", "nexora_quests", "nexora_pvp", "nexora_regions",
        "nexora_scoreboard", "nexora_floatingtext",
    ]
    commands = {
        "menu": {
            "description": "Открыть главное меню NEXORA или его раздел.",
            "usages": ["/menu [kits|shop|balance|homes|warps|tp|players|utilities|clans|donate|cases|quests|pvp|regions]"],
            "aliases": ["menus", "меню"],
            "permissions": ["nexora.menus.use"],
        },
    }
    permissions = {
        "nexora.menus.use": {"description": "Открытие меню NEXORA.", "default": True},
    }

    SECTION_LABELS = {
        "kits": "§e⚔ Наборы",
        "shop": "§a🛒 Магазины",
        "balance": "§6◈ Баланс",
        "homes": "§b⌂ Мои дома",
        "warps": "§d✦ Варпы",
        "tp": "§a➤ Телепорты",
        "players": "§f♟ Игроки",
        "utilities": "§b⚙ Полезное",
        "clans": "§9⚑ Кланы",
        "donate": "§d✧ Донат",
        "cases": "§6▣ Кейсы",
        "quests": "§e✪ Квесты",
        "pvp": "§c⚔ PvP",
        "regions": "§2⌖ Приваты",
    }
    ALIASES = {
        "kit": "kits", "наборы": "kits", "киты": "kits",
        "магазин": "shop", "баланс": "balance", "дома": "homes",
        "варпы": "warps", "телепорты": "tp", "игроки": "players",
        "полезное": "utilities", "сервис": "utilities", "кланы": "clans",
        "донат": "donate", "кейсы": "cases", "кейс": "cases",
        "квесты": "quests", "пвп": "pvp", "приваты": "regions",
    }

    def on_enable(self) -> None:
        self.save_default_config()
        self.logger.info("NEXORA Menus включён: единое меню разделов сервера.")

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if command.name.lower() != "menu":
            return False
        if not isinstance(sender, Player):
            sender.send_message("§cМеню доступно только игроку.")
            return True
        section = args[0].lower() if args else ""
        section = self.ALIASES.get(section, section)
        if not section:
            self._open_main(sender)
        elif section in self.SECTION_LABELS:
            self._open_section(sender, section)
        else:
            sender.send_message("§cТакого раздела нет. Используй /menu.")
        return True

    def _open_main(self, player: Player) -> None:
        sections = list(self.SECTION_LABELS)
        form = ActionForm(
            title="§l§0NEXORA §8| §fГЛАВНОЕ МЕНЮ",
            content=f"§7Привет, §f{player.name}§7!\n§8Выбери раздел сервера. §7Онлайн: §f{len(self.server.online_players)}",
            on_submit=lambda selected, index: self._open_section(selected, sections[index])
            if 0 <= index < len(sections) else None,
        )
        for section in sections:
            form.add_button(self.SECTION_LABELS[section])
        form.add_button("§cЗакрыть")
        player.send_form(form)

    def _open_section(self, player: Player, section: str) -> None:
        builders: dict[str, tuple[str, str, list[tuple[str, str | None]]]] = {
            "kits": ("БОЕВЫЕ И ИГРОВЫЕ НАБОРЫ", "§7Выбери наборы Survival или PvP.", [
                ("§eОбычные наборы Survival", "kit"),
                ("§cБоевые PvP-наборы", "pvpkit"),
            ]),
            "shop": ("МАГАЗИНЫ", "§7Покупки за монеты и донат-предметы.", [
                ("§aМагазин сервера", "shop"),
                ("§dДонат-магазин", "donshop"),
            ]),
            "balance": ("БАЛАНС И ВАЛЮТА", "§7Обычные монеты и премиальная валюта.", [
                ("§6Мой баланс", "balance"),
                ("§eТоп богачей", "baltop"),
                ("§bБаланс NEXCoins", "nexcoins"),
            ]),
            "homes": ("МОИ ДОМА", "§7Сохранённые точки и телепортация домой.", [
                ("§bСписок домов", "homes"),
                ("§aСоздать дом здесь", "sethome"),
                ("§eТелепорт домой", "home"),
            ]),
            "warps": ("ВАРПЫ СЕРВЕРА", "§7Общие точки телепортации.", [
                ("§dОткрыть список варпов", "warp"),
                ("§aНа спавн", "spawn"),
            ]),
            "tp": ("ТЕЛЕПОРТАЦИИ", "§7Спавн и запросы к другим игрокам.", [
                ("§aНа спавн", "spawn"),
                ("§bСписок игроков для TPA", None),
            ]),
            "players": ("ИГРОКИ", "§7Список и статистика игроков.", [
                ("§fИгроки онлайн", "list"),
                ("§cМоя PvP-статистика", "pvpstats"),
                ("§bМоё время на сервере", "playtime"),
            ]),
            "utilities": ("ПОЛЕЗНОЕ", "§7Информация и дополнительные команды.", [
                ("§aМой пинг", "ping"),
                ("§eПравила сервера", "rules"),
                ("§bИгроки рядом", "near"),
                ("§dСлучайная телепортация", "rtp"),
                ("§6Эндер-сундук", "enderchest"),
                ("§cУдалить предмет", "trash"),
                ("§7Статус AFK", "afk"),
            ]),
            "clans": ("КЛАНЫ", "§7Создание и управление кланом.", [
                ("§9Меню кланов", "clan"),
                ("§bЧат клана", "cc"),
            ]),
            "donate": ("ПРИВИЛЕГИИ NEXORA", "§7Ранги и возможности.", [
                ("§dКаталог привилегий", "donate"),
            ]),
            "cases": ("КЕЙСЫ", "§7Ключи, NEXCoins, привилегии и донат-предметы.", [
                ("§6Открыть кейсы", "cases"),
            ]),
            "quests": ("КВЕСТЫ", "§7Цепочки заданий, ежедневные и еженедельные задачи.", [
                ("§eОткрыть журнал квестов", "quests"),
            ]),
            "pvp": ("PVP", "§7Боевые наборы и статистика.", [
                ("§cPvP-наборы", "pvpkit"),
                ("§eМоя статистика", "pvpstats"),
            ]),
            "regions": ("ПРИВАТЫ", "§7Защита территории и управление участком.", [
                ("§2Управление регионом", "rg"),
            ]),
        }
        title, description, entries = builders[section]
        commands = [command for _, command in entries]
        form = ActionForm(
            title=f"§l§0NEXORA §8| §f{title}",
            content=description,
            on_submit=lambda selected, index: self._handle_section_click(selected, section, commands[index])
            if 0 <= index < len(commands) else self._open_main(selected) if index == len(commands) else None,
        )
        for label, _ in entries:
            form.add_button(label)
        form.add_button("§7← Главное меню")
        form.add_button("§cЗакрыть")
        player.send_form(form)

    def _handle_section_click(self, player: Player, section: str, command: str | None) -> None:
        if section == "tp" and command is None:
            self._open_player_teleports(player)
            return
        if not command:
            return
        if command == "donate":
            core = self.server.plugin_manager.get_plugin("nexora_core")
            if core is None:
                player.send_message("§cКаталог привилегий сейчас недоступен.")
                return
        if command == "cases" and self.server.plugin_manager.get_plugin("nexora_cases") is None:
            player.send_message("§cКейсы сейчас недоступны.")
            return
        if command == "quests" and self.server.plugin_manager.get_plugin("nexora_quests") is None:
            player.send_message("§cКвесты сейчас недоступны.")
            return
        if command == "pvpkit" and self.server.plugin_manager.get_plugin("nexora_pvp") is None:
            player.send_message("§cPvP-наборы сейчас недоступны.")
            return
        if not player.perform_command(command):
            player.send_message(f"§cКоманда /{command} недоступна. Проверь соответствующий плагин.")

    def _open_player_teleports(self, player: Player) -> None:
        targets = [target for target in self.server.online_players if target.unique_id != player.unique_id]
        form = ActionForm(
            title="§l§0NEXORA §8| §fТЕЛЕПОРТ К ИГРОКУ",
            content="§7Выбери игрока, которому отправить запрос TPA.",
            on_submit=lambda selected, index: selected.perform_command(f"tpa {targets[index].name}")
            if 0 <= index < len(targets) else None,
        )
        for target in targets:
            form.add_button(f"§f{target.name}")
        form.add_button("§7Назад")
        player.send_form(form)
