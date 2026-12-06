from decimal import Decimal, ROUND_HALF_UP
from typing import Any
from uuid import UUID

from endstone import Player
from endstone.event import PlayerJoinEvent, PlayerQuitEvent, event_handler
from endstone.plugin import Plugin
from endstone.scoreboard import Criteria, DisplaySlot, ObjectiveSortOrder


class NEXORAScoreboard(Plugin):
    """NEXORA's original HUD, rebuilt with Endstone's supported per-player scoreboard API."""

    api_version = "0.11"
    soft_depend = ["nexora_core", "nexora_survival", "nexora_pvp"]
    prefix = "NEXORA HUD"

    DEFAULT_ICONS = {
        "player": "&f☺", "rank": "&e♛", "coins": "&6$",
        "nexcoins": "&b◆", "kills": "&c⚔", "deaths": "&7☠",
        "combat": "&4⚡", "online": "&a☻",
    }
    DEFAULT_GRADIENT = ["&b", "&3", "&9", "&d", "&5"]
    DEFAULT_WAVE = ["&c", "&6", "&e", "&a", "&b", "&9", "&d"]

    def on_enable(self) -> None:
        self.save_default_config()
        self._boards: dict[UUID, Any] = {}
        self._titles: dict[UUID, str] = {}
        self._frame = 0
        self._refresh_task = self.server.scheduler.run_task(
            self, self.refresh_all, delay=1, period=max(20, int(self.config.get("refresh_ticks", 20)))
        )
        self._wave_task = None
        if str(self.config.get("title_style", "text")).lower() == "wave":
            self._wave_task = self.server.scheduler.run_task(
                self, self.animate_titles, delay=max(40, int(self.config.get("title_wave_ticks", 40))),
                period=max(40, int(self.config.get("title_wave_ticks", 40)))
            )
        self.register_events(self)
        self.server.scheduler.run_task(self, self.refresh_all, delay=2)
        self.logger.info("NEXORA Scoreboard включён: персональный HUD, ранги, экономика и PvP-статистика.")

    def on_disable(self) -> None:
        self.server.scheduler.cancel_tasks(self)
        for player in list(self.server.online_players):
            board = self._boards.get(player.unique_id)
            if board is not None and player.scoreboard is board:
                player.scoreboard = self.server.scoreboard
        self._boards.clear()
        self._titles.clear()

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        self.server.scheduler.run_task(self, lambda: self.show(event.player), delay=2)

    @event_handler
    def on_player_quit(self, event: PlayerQuitEvent) -> None:
        self._boards.pop(event.player.unique_id, None)
        self._titles.pop(event.player.unique_id, None)

    def refresh_all(self) -> None:
        for player in list(self.server.online_players):
            self.show(player)

    def show(self, player: Player) -> None:
        title = self._build_title()
        board = self._ensure_board(player, title)
        rows = self._build_rows(player)
        # Each line is a unique text entry. A zero-width suffix prevents equal labels
        # (for example two identical separators) from collapsing into one score.
        objective = board.get_objective("nexora_hud")
        if objective is None:
            objective = board.add_objective("nexora_hud", Criteria.DUMMY, title)
        objective.display_name = title
        for old_entry in list(board.entries):
            board.reset_scores(old_entry)
        for index, row in enumerate(reversed(rows)):
            entry = row + ("\u200b" * (index + 1))
            objective.get_score(entry).value = len(rows) - index
        objective.set_display(DisplaySlot.SIDE_BAR, ObjectiveSortOrder.DESCENDING)
        player.scoreboard = board

    def _ensure_board(self, player: Player, title: str):
        board = self._boards.get(player.unique_id)
        if board is None:
            board = self.server.create_scoreboard()
            self._boards[player.unique_id] = board
            self._titles[player.unique_id] = title
        return board

    def animate_titles(self) -> None:
        self._frame += 1
        for player in list(self.server.online_players):
            self.show(player)

    def _build_rows(self, player: Player) -> list[str]:
        display = self.config.get("display", {})
        icons = self.config.get("icons", {})
        rows = [self._color(str(self.config.get("divider", "&8━━━━━━━━━━━━━━")))]
        rows.append(f"{self._icon(icons, 'player')} §7Ник §f{player.name}")
        if display.get("show_rank", True):
            rows.append(f"{self._icon(icons, 'rank')} §7Ранг {self._rank_prefix(player)}")
        if display.get("show_coins", True):
            balance = self._number(self._call_plugin("nexora_survival", "get_balance", str(player.unique_id)), -1)
            if balance >= 0:
                rows.append(f"{self._icon(icons, 'coins')} §7Монеты §6{self._compact(balance)}")
        if display.get("show_nexcoins", True):
            nexcoins = self._number(self._call_plugin("nexora_core", "get_nexcoins", player), -1)
            if nexcoins >= 0:
                rows.append(f"{self._icon(icons, 'nexcoins')} §7NexCoins §b{self._compact(nexcoins)}")
        if display.get("show_pvp_stats", True):
            kills = self._number(self._call_plugin("nexora_pvp", "get_kills", str(player.unique_id)), 0)
            deaths = self._number(self._call_plugin("nexora_pvp", "get_deaths", str(player.unique_id)), 0)
            combat = self._number(self._call_plugin("nexora_pvp", "get_combat_seconds", str(player.unique_id)), 0)
            rows.append(f"{self._icon(icons, 'kills')} §7Убийства §c{kills}")
            rows.append(f"{self._icon(icons, 'deaths')} §7Смерти §7{deaths}")
            if combat > 0:
                rows.append(f"{self._icon(icons, 'combat')} §7Бой §c{combat}с")
        rows.append(f"{self._icon(icons, 'online')} §7Онлайн §a{len(self.server.online_players)}")
        return rows

    def _rank_prefix(self, player: Player) -> str:
        core = self._plugin("nexora_core")
        if core is not None:
            method = getattr(core, "_rank_prefix", None)
            if callable(method):
                try:
                    value = method(player)
                    if isinstance(value, str) and value.strip():
                        return value
                except Exception as exc:
                    self.logger.debug(f"Не удалось получить ранг игрока: {exc}")
        return "§7Игрок"

    def _plugin(self, name: str):
        try:
            return self.server.plugin_manager.get_plugin(name)
        except Exception:
            return None

    def _call_plugin(self, plugin_name: str, method_name: str, player_id: str):
        plugin = self._plugin(plugin_name)
        if plugin is None:
            return None
        method = getattr(plugin, method_name, None)
        if not callable(method):
            return None
        try:
            return method(player_id)
        except (TypeError, ValueError, RuntimeError):
            return None

    def _build_title(self) -> str:
        animated = str(self.config.get("title_style", "text")).lower() == "wave"
        palette = self.config.get("title_wave" if animated else "title_gradient")
        if not isinstance(palette, list) or not palette:
            palette = self.DEFAULT_WAVE if animated else self.DEFAULT_GRADIENT
        name = str(self.config.get("server_name", "NEXORA"))
        bold = "§l" if self.config.get("title_bold", True) else ""
        parts = [self._color(str(self.config.get("title_decor_left", "&b◆ ")))]
        for index, char in enumerate(name):
            if animated:
                color_index = (index - self._frame) % len(palette)
            else:
                color_index = 0 if len(name) <= 1 else round(index * (len(palette) - 1) / (len(name) - 1))
            parts.append(self._color(str(palette[color_index])) + bold + char)
        parts.append("§r" + self._color(str(self.config.get("title_decor_right", " &d◆"))))
        return "".join(parts)

    def _icon(self, icons: dict, key: str) -> str:
        return self._color(str(icons.get(key, self.DEFAULT_ICONS[key])))

    @staticmethod
    def _color(value: str) -> str:
        return value.replace("&", "§")

    @staticmethod
    def _number(value: Any, fallback: int) -> int:
        return int(value) if isinstance(value, (int, float)) and not isinstance(value, bool) else fallback

    @staticmethod
    def _compact(value: int) -> str:
        if value < 0:
            return "—"
        if value < 1000:
            return str(value)
        suffixes = ["к", "м", "млрд", "трлн"]
        compact = float(value)
        suffix = -1
        while compact >= 1000 and suffix < len(suffixes) - 1:
            compact /= 1000
            suffix += 1
        rounded = Decimal(str(compact)).quantize(Decimal("1") if compact >= 100 else Decimal("0.1"), rounding=ROUND_HALF_UP)
        return format(rounded.normalize(), "f").replace(".", ",") + suffixes[suffix]
