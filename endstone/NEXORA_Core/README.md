# NEXORA_Core — Endstone

Первый Python-порт базовых систем NEXORA для Endstone 1.26.60–1.26.65.

## Перенесено в 0.1.0

- Административные ранги: junior_helper, helper, senior_helper, junior_moder, moder, senior_moder, admin, staff.
- Донат-привилегии (в порядке возрастания): Искра, Рубин, Сапфир, Аметист, Изумруд, Обсидиан, Титан, Бессмертный.
- Старые внутренние ID сохранены для совместимости: aurvex, zyreth, veloria, kryon, nymeris, solvex, eclyra, nexorion; старые названия привилегий больше не принимаются в командах.
- Команды /adminrank, /donaterank, /donate, /nexora.
- Каталог донат-привилегий в Bedrock ActionForm.
- Отображение ранга в чате.
- Данные игроков хранятся по UUID в players.json; запись атомарная.
- Повреждённый файл данных не перезаписывается автоматически.

## Сборка

    cd endstone/NEXORA_Core
    python -m pip install build
    python -m build --wheel

Файл wheel появится в dist/. Его нужно загрузить в plugins/ Endstone.

## Команды

- /adminrank <игрок> <ранг|remove> — административный ранг, только OP.
- /donaterank <игрок> <ранг|remove> — донат-привилегия, только OP.
- /donate — интерактивный каталог.
- /nexora — информация о Core.

## Важно

Это первая миграционная версия. Она сохраняет известные ID и каталог из старых конфигураций, но пока не импортирует автоматически старые YAML-файлы Nukkit-MOT и не заменяет остальные плагины NEXORA. Перенос их игровых данных будет отдельным этапом.
