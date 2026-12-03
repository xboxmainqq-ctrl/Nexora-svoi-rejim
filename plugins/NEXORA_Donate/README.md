# NEXORA_Donate

Каталог донат-привилегий NEXORA, выдача рангов и управление доступом к дополнительным командам.

## Команды

- `/donate` — открыть каталог привилегий. Если включён `NEXORA_Menus`, откроется красивое меню-сундук с отдельными иконками рангов; без него используется стандартное окно.
- `/donaterank <игрок> <nova|pulse|vortex|eclipse|astral|phantom|sovereign|infinity|remove>` — выдать или снять привилегию. Доступно оператору или обладателю `nexora.donate.manage`.
- Игрок может быть офлайн, если он хотя бы один раз заходил на сервер.

## Настройка config.yml

Файл обновляется до `config-version: 8`. При обновлении существующего конфига новые поля добавляются без перезаписи пользовательских описаний, цен и лимитов.

Для каждого ранга в `privileges.<rank>` доступны:

- `label` — цветной префикс ранга.
- `homes` — максимальное число домов.
- `kits` — доступные наборы; наборы более низких рангов включены в следующие уровни.
- `commands` — дополнительные команды, доступные рангу.
- `permissions` — узлы прав, которые плагины NEXORA могут проверять через API.
- `description`, `short`, `benefits`, `price` — описание для каталога.

Список `managed-commands` определяет команды, для которых включена проверка рангов. Для этих команд доступ выдаётся из `privileges.<rank>.commands`. Игрокам без донат-ранга выдаются команды из `default-commands`.

Сейчас права команд интегрированы с `NEXORA_Survival`:

| Ранг | Дополнительные команды |
|---|---|
| Без ранга | `/back`, `/rtp`, `/hat` |
| NOVA | `/back`, `/rtp`, `/hat` |
| PULSE | Всё из NOVA + `/enderchest` |
| VORTEX | Всё из PULSE + `/trash` |
| ECLIPSE и выше | Всё из VORTEX + `/fly` |

Право `nexora.survival.fly` выдаётся с ECLIPSE и выше. Операторы и администраторы Survival сохраняют административный доступ.

## API для других плагинов

- `getRankId(UUID)`
- `getPrefix(UUID)`
- `getHomesLimit(UUID)`
- `hasKit(UUID, String)`
- `hasCommand(UUID, String)`
- `hasPermission(UUID, String)`
- `setRank(UUID, String)`
- `removeRank(UUID)`

## Сборка

Java-исходники находятся в `src/main/java`, Maven-проект — в `pom.xml`. Целевая платформа — Nukkit-MOT, Java 21.

Контрольный бинарный архив находится в `artifacts/`; он не заменяет Maven-исходники.
