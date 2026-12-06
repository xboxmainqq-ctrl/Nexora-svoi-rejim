from __future__ import annotations

from endstone.command import Command, CommandSender
from endstone.plugin import Plugin, PluginManager


class NEXORAPluginManager(Plugin):
    api_version = "0.11"
    commands = {
        "plugin": {
            "description": "Управление загруженными плагинами Endstone.",
            "usages": [
                "/plugin list",
                "/plugin info <название>",
                "/plugin reload <название>",
                "/plugin reloadall",
            ],
            "aliases": ["nexoraplugins", "nplugins", "npl"],
            "permissions": ["nexora.pluginmanager.admin"],
        },
    }
    permissions = {
        "nexora.pluginmanager.admin": {
            "description": "Управление жизненным циклом плагинов.",
            "default": "op",
        },
    }

    PREFIX = "§6§lNEXORA §fPluginManager §8» "

    def on_enable(self) -> None:
        self.logger.info("NEXORA PluginManager 1.0.0 включён. Команда: /plugin")

    def _manager(self) -> PluginManager:
        return self.server.plugin_manager

    def _plugins(self) -> list[Plugin]:
        return list(self._manager().plugins)

    def _find_plugin(self, name: str) -> Plugin | None:
        wanted = name.casefold()
        return next((plugin for plugin in self._plugins() if plugin.name.casefold() == wanted), None)

    def _send_help(self, sender: CommandSender) -> None:
        sender.send_message(f"{self.PREFIX}§e/plugin list §7— список загруженных плагинов")
        sender.send_message(f"{self.PREFIX}§e/plugin info <название> §7— информация о плагине")
        sender.send_message(f"{self.PREFIX}§e/plugin reload <название> §7— перезапуск жизненного цикла")
        sender.send_message(f"{self.PREFIX}§e/plugin reloadall §7— перезапуск всех плагинов")

    def _list_plugins(self, sender: CommandSender) -> None:
        plugins = self._plugins()
        sender.send_message(f"{self.PREFIX}§aЗагружено плагинов: §f{len(plugins)}")
        for plugin in sorted(plugins, key=lambda item: item.name.casefold()):
            status = "§aвключён" if plugin.is_enabled else "§cвыключен"
            sender.send_message(f"§8• §f{plugin.name} §7v{plugin.version} §8— {status}")

    def _show_info(self, sender: CommandSender, name: str) -> None:
        plugin = self._find_plugin(name)
        if plugin is None:
            sender.send_message(f"{self.PREFIX}§cПлагин «{name}» не найден.")
            return
        description = plugin.description
        authors = getattr(description, "authors", None) or getattr(plugin, "authors", None) or []
        dependencies = getattr(plugin, "depend", None) or []
        soft_dependencies = getattr(plugin, "soft_depend", None) or []
        sender.send_message("§8§m━━━━━━━━━━━━━━━━━━━━━━━━")
        sender.send_message(f"§6Плагин: §f{plugin.name}")
        sender.send_message(f"§6Версия: §f{plugin.version}")
        sender.send_message(f"§6Автор: §f{', '.join(str(author) for author in authors) if authors else 'не указан'}")
        sender.send_message(f"§6Статус: {'§aвключён' if plugin.is_enabled else '§cвыключен'}")
        sender.send_message(f"§6Зависимости: §f{', '.join(dependencies) if dependencies else 'нет'}")
        sender.send_message(f"§6Необязательные зависимости: §f{', '.join(soft_dependencies) if soft_dependencies else 'нет'}")
        sender.send_message(f"§6Папка данных: §f{plugin.data_folder}")
        sender.send_message("§8§m━━━━━━━━━━━━━━━━━━━━━━━━")

    def _reload_one(self, sender: CommandSender, name: str) -> None:
        plugin = self._find_plugin(name)
        if plugin is None:
            sender.send_message(f"{self.PREFIX}§cПлагин «{name}» не найден.")
            return
        if plugin is self:
            sender.send_message(f"{self.PREFIX}§cНельзя перезагрузить сам NEXORA PluginManager.")
            return
        sender.send_message(f"{self.PREFIX}§eПерезапускаю {plugin.name}...")
        try:
            manager = self._manager()
            manager.disable_plugin(plugin)
            manager.enable_plugin(plugin)
            if plugin.is_enabled:
                sender.send_message(f"{self.PREFIX}§a{plugin.name} снова включён.")
            else:
                sender.send_message(f"{self.PREFIX}§c{plugin.name} остался выключен. Проверь консоль.")
        except Exception as exc:
            self.logger.error(f"Ошибка перезапуска {plugin.name}: {exc}")
            sender.send_message(f"{self.PREFIX}§cОшибка перезапуска. Подробности в консоли.")

    def _reload_all(self, sender: CommandSender) -> None:
        plugins = [plugin for plugin in self._plugins() if plugin is not self]
        manager = self._manager()
        sender.send_message(f"{self.PREFIX}§eПерезапускаю жизненный цикл {len(plugins)} плагинов...")
        disabled = 0
        enabled = 0
        for plugin in reversed(plugins):
            try:
                if plugin.is_enabled:
                    manager.disable_plugin(plugin)
                    disabled += 1
            except Exception as exc:
                self.logger.error(f"Ошибка отключения {plugin.name}: {exc}")
        for plugin in plugins:
            try:
                if not plugin.is_enabled:
                    manager.enable_plugin(plugin)
                if plugin.is_enabled:
                    enabled += 1
                else:
                    self.logger.error(f"Плагин остался выключенным после reloadall: {plugin.name}")
            except Exception as exc:
                self.logger.error(f"Ошибка включения {plugin.name}: {exc}")
        sender.send_message(f"{self.PREFIX}§aГотово. Выключено: §f{disabled}§a, включено: §f{enabled}")
        if enabled != len(plugins):
            sender.send_message(f"{self.PREFIX}§cНекоторые плагины не запустились. Смотри консоль.")

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        if not sender.has_permission("nexora.pluginmanager.admin"):
            sender.send_message(f"{self.PREFIX}§cНедостаточно прав.")
            return True
        if not args:
            self._send_help(sender)
            return True
        action = args[0].lower()
        if action == "list":
            self._list_plugins(sender)
        elif action == "info":
            if len(args) < 2:
                sender.send_message(f"{self.PREFIX}§eИспользование: /plugin info <название>")
            else:
                self._show_info(sender, args[1])
        elif action == "reload":
            if len(args) < 2:
                sender.send_message(f"{self.PREFIX}§eИспользование: /plugin reload <название>")
            else:
                self._reload_one(sender, args[1])
        elif action == "reloadall":
            self._reload_all(sender)
        else:
            self._send_help(sender)
        return True
