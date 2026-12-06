import json
from pathlib import Path
from typing import Any

import yaml
from endstone import Player
from endstone.command import Command, CommandSender
from endstone.event import PlayerJoinEvent, event_handler
from endstone.form import ActionForm
from endstone.inventory import ItemStack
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


class NEXORASeller(Plugin):
    api_version = "0.11"
    soft_depend = ["nexora_survival"]

    commands = {
        "sell": {
            "description": "Продать предметы через скупщика.",
            "usages": ["/sell", "/sell all", "/sell hand [amount: int]"],
            "permissions": ["nexora.seller.use"],
        },
        "seller": {"description": "Открыть меню скупщика.", "usages": ["/seller"], "permissions": ["nexora.seller.use"]},
        "prices": {"description": "Посмотреть цены скупки.", "usages": ["/prices"], "permissions": ["nexora.seller.use"]},
    }

    permissions = {
        "nexora.seller.use": {"description": "Использовать меню скупщика.", "default": True},
    }

    PREFIX = "§6✦ NEXORA §8» "
    CATEGORIES = [
        ("food", "§l§6🍖 ЕДА", "Мясо, хлеб, рыба и готовая еда"),
        ("ores", "§l§b💎 РУДА", "Слитки, драгоценности и минералы"),
        ("blocks", "§l§7▣ БЛОКИ", "Камень, песок, дерево и стройматериалы"),
        ("farm", "§l§a❀ ФЕРМА", "Урожай, семена и растения"),
        ("drops", "§l§c✦ ДОБЫЧА", "Трофеи с мобов и полезные материалы"),
    ]
    ITEM_IDS = {
        "minecraft:coal": 263, "minecraft:iron_ingot": 265, "minecraft:gold_ingot": 266,
        "minecraft:diamond": 264, "minecraft:emerald": 388, "minecraft:redstone": 331,
        "minecraft:wheat": 296, "minecraft:carrot": 391, "minecraft:potato": 392,
        "minecraft:sugar_cane": 338, "minecraft:string": 287, "minecraft:gunpowder": 289,
        "minecraft:bone": 352, "minecraft:apple": 260, "minecraft:bread": 297,
        "minecraft:cooked_porkchop": 320, "minecraft:beef": 363, "minecraft:cooked_beef": 364,
        "minecraft:cod": 349, "minecraft:cooked_cod": 350, "minecraft:baked_potato": 393,
        "minecraft:pumpkin_pie": 400, "minecraft:stone": 1, "minecraft:cobblestone": 4,
        "minecraft:oak_planks": 5, "minecraft:sand": 12, "minecraft:gravel": 13,
        "minecraft:oak_log": 17, "minecraft:bricks": 45, "minecraft:obsidian": 49,
        "minecraft:clay": 82, "minecraft:netherrack": 87, "minecraft:end_stone": 121,
        "minecraft:wheat_seeds": 295, "minecraft:melon_slice": 360,
        "minecraft:pumpkin_seeds": 361, "minecraft:melon_seeds": 362,
        "minecraft:pumpkin": 86, "minecraft:melon_block": 103, "minecraft:feather": 288,
        "minecraft:leather": 334, "minecraft:slime_ball": 341,
        "minecraft:rotten_flesh": 367, "minecraft:spider_eye": 375,
    }
    ITEM_NAMES = {
        263: "Уголь", 265: "Железный слиток", 266: "Золотой слиток", 264: "Алмаз",
        388: "Изумруд", 331: "Красная пыль", 296: "Пшеница", 391: "Морковь",
        392: "Картофель", 338: "Сахарный тростник", 287: "Нить", 289: "Порох",
        352: "Кость", 260: "Яблоко", 297: "Хлеб", 320: "Жареная свинина",
        363: "Сырая говядина", 364: "Стейк", 349: "Сырая рыба", 350: "Жареная рыба",
        393: "Печёный картофель", 400: "Тыквенный пирог", 1: "Камень",
        4: "Булыжник", 5: "Доски", 12: "Песок", 13: "Гравий", 17: "Бревно",
        45: "Кирпичный блок", 49: "Обсидиан", 82: "Глина", 87: "Незерак",
        121: "Эндерняк", 295: "Семена пшеницы", 360: "Ломтик арбуза",
        361: "Семена тыквы", 362: "Семена арбуза", 86: "Тыква",
        103: "Арбузный блок", 288: "Перо", 334: "Кожа", 341: "Слизь",
        367: "Гнилая плоть", 375: "Паучий глаз",
    }

    def on_enable(self) -> None:
        self.save_default_config()
        self.survival = None
        try:
            self.survival = self.server.plugin_manager.get_plugin("nexora_survival")
        except Exception:
            self.survival = None
        if self.survival is not None and not (
            callable(getattr(self.survival, "get_balance", None))
            and callable(getattr(self.survival, "deposit", None))
        ):
            self.logger.warning("NEXORA_Survival не предоставляет economy bridge; включён отдельный баланс Seller.")
            self.survival = None
        self.economy = self.survival.config if self.survival else self.config
        self.balances = None
        if self.survival is None:
            self.balances = JsonStore(self.data_folder / "seller-balances.json")
            self._import_legacy_balances()
        self.register_events(self)
        self.logger.info("NEXORA_Seller 0.1.0 включён. Скупщик подключён к общей экономике." if self.survival else
                         "NEXORA_Seller 0.1.0 включён с отдельным балансом.")

    def on_disable(self) -> None:
        if self.balances is not None:
            self.balances.save()

    @staticmethod
    def _merge_legacy_balance_data(data: dict[str, Any], raw: dict[str, Any]) -> int:
        """Merge seller-balances.yml records without replacing existing JSON values."""
        changed = 0
        balances = raw.get("balances", {})
        names = raw.get("names", {})
        if isinstance(balances, dict):
            for player_id, value in balances.items():
                key = str(player_id)
                if key in data:
                    continue
                try:
                    data[key] = max(0, int(value))
                    changed += 1
                except (TypeError, ValueError, OverflowError):
                    continue
        if isinstance(names, dict):
            existing_names = data.get("_names")
            if existing_names is None:
                existing_names = {}
                data["_names"] = existing_names
            if isinstance(existing_names, dict):
                for key, value in names.items():
                    player_id = str(key)
                    if player_id not in existing_names:
                        existing_names[player_id] = str(value)
                        changed += 1
        return changed

    def _import_legacy_balances(self) -> None:
        if self.balances is None:
            return
        candidates = (self.data_folder / "legacy", self.data_folder, self.data_folder.parent / "NEXORA_Seller")
        source = next((folder / "seller-balances.yml" for folder in candidates if (folder / "seller-balances.yml").exists()), None)
        if source is None:
            return
        try:
            raw = yaml.safe_load(source.read_text(encoding="utf-8")) or {}
            if not isinstance(raw, dict):
                raise ValueError("YAML root must be a mapping")
            changed = self._merge_legacy_balance_data(self.balances.data, raw)
            if changed:
                self.balances.save()
                self.logger.info(
                    f"Импортированы старые seller-balances.yml: добавлено записей {changed}; "
                    "существующие JSON-балансы сохранены, исходный YAML не изменён."
                )
        except (OSError, UnicodeError, yaml.YAMLError, ValueError, TypeError) as exc:
            self.logger.error(f"Не удалось импортировать seller-balances.yml: {exc}")

    @staticmethod
    def _uuid(player: Player) -> str:
        return str(player.unique_id)

    def _currency(self) -> str:
        return str(self.economy.get("economy", {}).get("currency", "монет"))

    def _money(self, amount: int) -> str:
        return f"§e{amount:,} §6{self._currency()}".replace(",", " ")

    def _prices(self) -> dict[str, Any]:
        value = self.economy.get("economy", {}).get("sell_prices", {})
        return value if isinstance(value, dict) else {}

    def _price_entry(self, legacy_id: int) -> Any:
        return self._prices().get(str(legacy_id), 0)

    def _price(self, item: ItemStack | None) -> int:
        if item is None:
            return 0
        meta = item.item_meta
        if meta.has_display_name or meta.has_enchants:
            return 0
        legacy_id = self.ITEM_IDS.get(item.type.id)
        if legacy_id is None:
            return 0
        entry = self._price_entry(legacy_id)
        try:
            return max(0, int(entry.get("price", 0) if isinstance(entry, dict) else entry))
        except (TypeError, ValueError):
            return 0

    def _item_name(self, legacy_id: int) -> str:
        entry = self._price_entry(legacy_id)
        if isinstance(entry, dict) and entry.get("name"):
            return str(entry["name"])
        return self.ITEM_NAMES.get(legacy_id, str(legacy_id))

    def _balance(self, player: Player) -> int:
        if self.survival is not None:
            try:
                return int(self.survival.get_balance(player.unique_id))
            except Exception as exc:
                self.logger.error(f"Не удалось получить баланс из NEXORA_Survival: {exc}")
                return 0
        player_id = self._uuid(player)
        data = self.balances.data
        return int(data.get(player_id, self.economy.get("start_balance", 100)))

    def _deposit(self, player: Player, amount: int) -> bool:
        if amount <= 0:
            return False
        if self.survival is not None:
            try:
                self.survival.deposit(player.unique_id, amount)
                return True
            except Exception as exc:
                self.logger.error(f"Не удалось зачислить баланс в NEXORA_Survival: {exc}")
                player.send_message(f"{self.PREFIX}§cНе удалось зачислить монеты. Предметы оставлены в инвентаре.")
                return False
        player_id = self._uuid(player)
        self.balances.data[player_id] = self._balance(player) + amount
        self.balances.data.setdefault("_names", {})[player_id] = player.name
        self.balances.save()
        return True

    def _category_of(self, legacy_id: int) -> str:
        if legacy_id in {260, 297, 320, 363, 364, 349, 350, 393, 400}:
            return "food"
        if legacy_id in {263, 265, 266, 264, 388, 331, 351, 406}:
            return "ores"
        if legacy_id in {1, 4, 5, 12, 13, 17, 45, 49, 82, 87, 121}:
            return "blocks"
        if legacy_id in {295, 296, 391, 392, 338, 360, 361, 362, 86, 103}:
            return "farm"
        if legacy_id in {287, 288, 289, 334, 341, 352, 367, 375}:
            return "drops"
        return "other"

    def _count(self, player: Player, category: str | None = None, legacy_id: int | None = None) -> int:
        total = 0
        for item in player.inventory.contents:
            price = self._price(item)
            if price <= 0:
                continue
            item_id = self.ITEM_IDS.get(item.type.id)
            if legacy_id is not None and item_id != legacy_id:
                continue
            if category is not None and self._category_of(item_id) != category:
                continue
            total += item.amount
        return total

    def _value(self, player: Player, category: str | None = None) -> int:
        total = 0
        for item in player.inventory.contents:
            price = self._price(item)
            if price <= 0:
                continue
            item_id = self.ITEM_IDS.get(item.type.id)
            if category is not None and self._category_of(item_id) != category:
                continue
            total += price * item.amount
        return total

    def _open_root(self, player: Player) -> None:
        form = ActionForm(
            title="§l§0✦ NEXORA · СКУПЩИК",
            content=(
                "§8━━━━━━━━━━━━━━━━━━━━\n§7Выбирай отдел или продавай всё сразу.\n"
                f"§eБаланс: §f{self._balance(player)} {self._currency()}\n"
                f"§aМожно продать: §f{self._count(player)} шт.\n"
                f"§6Оценка инвентаря: §f{self._value(player)} {self._currency()}"
            ),
            on_submit=lambda selected, index: self._open_category(selected, self.CATEGORIES[index][0])
            if 0 <= index < len(self.CATEGORIES)
            else self._sell_all_and_open(selected) if index == len(self.CATEGORIES)
            else self._open_prices(selected) if index == len(self.CATEGORIES) + 1 else None,
        )
        for category_id, title, description in self.CATEGORIES:
            form.add_button(f"{title}\n§8{description}\n§eВ наличии: §f{self._count(player, category_id)} шт.")
        form.add_button(f"§l§a✦ ПРОДАТЬ ВСЁ\n§8{self._count(player)} шт. · {self._value(player)} {self._currency()}")
        form.add_button("§7Прайс-лист")
        form.add_button("§8Закрыть")
        player.send_form(form)

    def _open_category(self, player: Player, category: str) -> None:
        category_data = next((item for item in self.CATEGORIES if item[0] == category), None)
        if category_data is None:
            return
        _category_id, title, description = category_data
        ids = [
            int(key) for key in self._prices()
            if str(key).isdigit() and self._category_of(int(key)) == category
        ]
        form = ActionForm(
            title=f"§l§0СКУПЩИК · {title}",
            content=(
                f"§8{description}\n§7В отделе: §f{self._count(player, category)} шт.\n"
                f"§7Стоимость: §e{self._value(player, category)} {self._currency()}"
            ),
            on_submit=lambda selected, index: self._sell_id_and_reopen(selected, ids[index], category)
            if 0 <= index < len(ids)
            else self._sell_category_and_reopen(selected, category) if index == len(ids)
            else self._open_root(selected) if index == len(ids) + 1 else None,
        )
        for legacy_id in ids:
            form.add_button(
                f"§f{self._item_name(legacy_id)}\n§7У тебя: §f{self._count(player, legacy_id=legacy_id)} шт. "
                f"§8| §e{self._unit_price(legacy_id)} мон./шт."
            )
        form.add_button(f"§l§a✦ ПРОДАТЬ ВЕСЬ ОТДЕЛ\n§8{self._count(player, category)} шт.")
        form.add_button("§c◼ НАЗАД К ОТДЕЛАМ")
        form.add_button("§8◼ ЗАКРЫТЬ МЕНЮ")
        player.send_form(form)

    def _unit_price(self, legacy_id: int) -> int:
        entry = self._price_entry(legacy_id)
        try:
            return int(entry.get("price", 0) if isinstance(entry, dict) else entry)
        except (TypeError, ValueError):
            return 0

    def _sell_slots(self, player: Player, category: str | None = None, legacy_id: int | None = None) -> tuple[int, int]:
        count = 0
        total = 0
        slots: list[int] = []
        for slot, item in enumerate(player.inventory.contents):
            price = self._price(item)
            if price <= 0:
                continue
            item_id = self.ITEM_IDS.get(item.type.id)
            if legacy_id is not None and item_id != legacy_id:
                continue
            if category is not None and self._category_of(item_id) != category:
                continue
            count += item.amount
            total += price * item.amount
            slots.append(slot)
        if total > 0 and self._deposit(player, total):
            for slot in slots:
                player.inventory.set_item(slot, None)
            return count, total
        return 0, 0

    def _finish_sale(self, player: Player, count: int, total: int, label: str = "Продано") -> None:
        if total <= 0:
            player.send_message(f"{self.PREFIX}§cВ инвентаре нет подходящих товаров для продажи.")
            return
        player.send_message(f"{self.PREFIX}§a{label} §f{count} шт. §aза {self._money(total)}")

    def _sell_all(self, player: Player) -> None:
        count, total = self._sell_slots(player)
        self._finish_sale(player, count, total)

    def _sell_all_and_open(self, player: Player) -> None:
        self._sell_all(player)
        self._open_root(player)

    def _sell_category_and_reopen(self, player: Player, category: str) -> None:
        count, total = self._sell_slots(player, category=category)
        self._finish_sale(player, count, total, "Отдел принял")
        self._open_category(player, category)

    def _sell_id_and_reopen(self, player: Player, legacy_id: int, category: str) -> None:
        count, total = self._sell_slots(player, legacy_id=legacy_id)
        self._finish_sale(player, count, total)
        self._open_category(player, category)

    def _sell_hand(self, player: Player, raw_amount: str | None) -> None:
        item = player.inventory.item_in_main_hand
        unit = self._price(item)
        if unit <= 0:
            player.send_message(f"{self.PREFIX}§cЭтот предмет нельзя продать. §e/prices")
            return
        amount = item.amount
        if raw_amount is not None:
            try:
                amount = min(item.amount, max(0, int(raw_amount)))
            except ValueError:
                player.send_message(f"{self.PREFIX}§cУкажи количество числом.")
                return
        if amount <= 0:
            player.send_message(f"{self.PREFIX}§cКоличество должно быть больше нуля.")
            return
        total = unit * amount
        if not self._deposit(player, total):
            return
        if amount >= item.amount:
            player.inventory.set_item(player.inventory.held_item_slot, None)
        else:
            item.amount -= amount
            player.inventory.set_item(player.inventory.held_item_slot, item)
        player.send_message(f"{self.PREFIX}§aПродано §f{amount} шт. §aза {self._money(total)}")

    def _price_text(self) -> str:
        lines = ["§7Цена за 1 штуку:"]
        for key in self._prices():
            if not str(key).isdigit():
                continue
            legacy_id = int(key)
            lines.append(f"\n§f{self._item_name(legacy_id)} §8— {self._money(self._unit_price(legacy_id))}")
        return "\n".join(lines)

    def _open_prices(self, player: Player) -> None:
        form = ActionForm(
            title="§l§0ЦЕНЫ СКУПКИ",
            content=self._price_text(),
            on_submit=lambda selected, index: self._open_root(selected) if index == 0 else None,
        )
        form.add_button("§c◼ НАЗАД К СКУПЩИКУ")
        form.add_button("§8◼ ЗАКРЫТЬ МЕНЮ")
        player.send_form(form)

    @event_handler
    def on_player_join(self, event: PlayerJoinEvent) -> None:
        if self.survival is not None or self.balances is None:
            return
        player = event.player
        player_id = self._uuid(player)
        self.balances.data.setdefault(player_id, int(self.economy.get("start_balance", 100)))
        self.balances.data.setdefault("_names", {})[player_id] = player.name
        self.balances.save()

    def on_command(self, sender: CommandSender, command: Command, args: list[str]) -> bool:
        name = command.name.lower()
        if name in {"seller", "prices"}:
            if name == "prices" and not isinstance(sender, Player):
                sender.send_message(self._price_text())
                return True
            if not isinstance(sender, Player):
                sender.send_message(f"{self.PREFIX}§cКоманда доступна только игроку.")
                return True
            self._open_prices(sender) if name == "prices" else self._open_root(sender)
            return True
        if name != "sell":
            return False
        if not isinstance(sender, Player):
            sender.send_message(f"{self.PREFIX}§cКоманда доступна только игроку.")
            return True
        if not args:
            self._open_root(sender)
        elif args[0].lower() == "all":
            self._sell_all(sender)
            self._open_root(sender)
        elif args[0].lower() == "hand":
            self._sell_hand(sender, args[1] if len(args) > 1 else None)
        else:
            sender.send_message(f"{self.PREFIX}§e/sell hand [количество] §7или §e/sell all")
        return True
