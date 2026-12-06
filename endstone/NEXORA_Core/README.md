# NEXORA_Core — Endstone

Первый Python-порт базовых систем NEXORA для Endstone 1.26.60–1.26.65.

## Перенесено в 0.1.0

- Административные ранги: junior_helper, helper, senior_helper, junior_moder, moder, senior_moder, admin, staff.
- Донат-привилегии (в порядке возрастания): Искра, Рубин, Сапфир, Аметист, Изумруд, Обсидиан, Титан, Бессмертный.
- Старые внутренние ID сохранены только для чтения и хранения существующих назначений: aurvex, zyreth, veloria, kryon, nymeris, solvex, eclyra, nexorion. Их нельзя использовать в /donaterank; выдача принимает только новые названия привилегий.
- Команды /adminrank, /donaterank, /donate, /nexora.
- Каталог донат-привилегий в Bedrock ActionForm.
- Отображение ранга в чате.
- Данные игроков хранятся по UUID в players.json; запись атомарная.
- Безопасный импорт `NEXORA_AdminRanks/ranks.yml` и `NEXORA_Donate/ranks.yml` по UUID; уже назначенные ранги в JSON имеют приоритет, некорректные UUID и неизвестные ранги пропускаются, исходные YAML-файлы не изменяются.
- Старые ID Nova/Pulse/Vortex/Eclipse/Astral/Phantom/Sovereign/Infinity преобразуются в новые внутренние ID только при безопасном импорте старых данных. Они не принимаются командой выдачи.
- Передача лимитов домов и доступности наборов в NEXORA_Survival для административных и донат-рангов.
- Повреждённый файл данных не перезаписывается автоматически.

## Сборка

    cd endstone/NEXORA_Core
    python -m pip install build
    python -m build --wheel

Файл wheel появится в dist/. Его нужно загрузить в plugins/ Endstone.

## Команды

- /adminrank <игрок> <ранг|remove> — OP может назначать любые ранги; главный администратор управляет рангами полностью; администратор может повышать и понижать сотрудников не выше модератора.
- /donaterank <игрок> <ранг|remove> — управление донат-привилегиями доступно OP.
- /donate — интерактивный каталог.
- /nexora — информация о Core.

## Важно

Это миграционная версия базовых рангов. Импорт рангов выполняется только при отсутствии соответствующего назначения в players.json; повреждённые или неизвестные записи пропускаются с предупреждением, а исходные YAML-файлы не изменяются.


## Дополнительные префиксы (перенос NEXORA_Prefix)

- `/prefix set <игрок> <префикс>` — назначить цветной дополнительный префикс.
- `/prefix remove <игрок>` — снять его.
- `/prefix list` — посмотреть назначенные префиксы.
- Управление доступно операторам и обладателям `nexora.prefix.manage`.
- Дополнительный префикс показывается вместе с административным/донат-рангом в чате и над игроком.
- Старый `NEXORA_Prefix/players.yml` импортируется в Core по UUID; существующие значения JSON имеют приоритет, исходный YAML не меняется.


## NEXCoins wallet (ported from Donate)

- `/nexcoins` — посмотреть свой баланс.
- `/nexcoins <игрок>` — посмотреть баланс игрока.
- `/nexcoin give <игрок> <количество>`, `take`, `set` — управление валютой для операторов.
- Core exposes `get_nexcoins`, `deposit_nexcoins`, `withdraw_nexcoins` and `set_nexcoins` for Cases and Scoreboard.
- Legacy `NEXORA_Donate/nexcoins.yml` imports by UUID; existing Core JSON balances take precedence and old YAML remains untouched.
