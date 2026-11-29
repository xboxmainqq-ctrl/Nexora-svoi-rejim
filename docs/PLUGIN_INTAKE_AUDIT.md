# NEXORA plugin intake audit

Дата проверки: 2026-11-29

## Полученные артефакты

Получено и проверено 12 ZIP-архивов, каждый архив содержит структуру JAR (plugin.yml, .class и при наличии config.yml и Maven metadata). Все 12 архивов прошли проверку целостности ZIP. В манифестах указана сборка Java 21.

| Плагин | plugin.yml version | Команды / назначение | Состояние в репозитории |
|---|---:|---|---|
| NEXORA_AdminRanks | 1.0.0 | /adminrank | Только готовый JAR; исходников в загрузке нет |
| NEXORA_Beasts | 0.1.0-SNAPSHOT | /beasts, /aura | Только готовый JAR; исходников в загрузке нет |
| NEXORA_Dungeons | 1.0.0 | /dungeon | Только готовый JAR; исходников в загрузке нет |
| NEXORA_Donate | 1.1.2 | /donate, /donaterank | Только готовый JAR; исходников в загрузке нет |
| NEXORA_MapBuilder | 0.1.0-SNAPSHOT | /nexora | Исходный проект уже есть в plugins/NEXORA_MapBuilder |
| NEXORA_PluginManager | 1.0.0 | /plugin | Исходный проект уже есть в plugins/NEXORA_PluginManager |
| NEXORA_Quests | 1.0.0 | /quests | Только готовый JAR; исходников в загрузке нет |
| NEXORA_Raids | 1.0.0 | /raid | Только готовый JAR; исходников в загрузке нет |
| NEXORA_RealisticWorldGen | 0.4.0 | /worldgen | Исходный проект уже есть в plugins/NEXORA_RealisticWorldGen |
| NEXORA_Regions | 1.0.0 | /rg | Только готовый JAR; исходников в загрузке нет |
| NEXORA_Seller | 1.0.0 | /sell, /seller, /prices | Только готовый JAR; исходников в загрузке нет |
| NEXORA_Survival | 1.1.0 | экономика, homes/warps, TPA, /kit, clans, shop, moderation, reports | Только готовый JAR; исходников в загрузке нет |

## Платформа и зависимости

В Maven metadata всех загруженных JAR указаны Java release 21 и provided dependency `com.nukkit-mot:nukkit-mot:1.26.60-R1`. Это заявленная compile-time зависимость, а не доказательство запуска на конкретной серверной сборке. Нужен тест на целевом Nukkit-MOT.

Связи из plugin.yml:
- `NEXORA_Survival` требует `NEXORA_Donate` и `NEXORA_AdminRanks` через `depend`.
- `NEXORA_Seller` объявляет `softdepend: NEXORA_Survival`.

## Замечания, требующие внимания

1. Имя загруженного файла Survival — `nexora-survival-1.0.0.jar.zip`, но его plugin.yml объявляет версию `1.1.0`. Встроенный Maven pom указывает `1.0.0`. Для публикации следует использовать plugin.yml как runtime-версию и отдельно привести Maven version в соответствие в исходниках.
2. У Donate plugin.yml объявляет `1.1.2`, а встроенный Maven pom — `1.0.0`. Нужно синхронизировать Maven version при восстановлении исходного проекта.
3. В Survival config наборы используют внутренние ключи `aurvex`, `zyreth`, `veloria`, `kryon`, `nymeris`, `solvex`, `eclyra`, `nexorion`; в Donate config этим ключам соответствуют отображаемые названия Nova, Pulse, Vortex, Eclipse, Astral, Phantom, Sovereign, Infinity. Это выглядит как намеренное разделение ID и отображаемых названий — внутренние ключи менять нельзя без миграции данных.
4. Seller подключается к Survival как soft dependency и заявляет, что берёт цены из его config.yml при наличии. Это следует проверить в игровом тесте.
5. Команда /kit реализована в NEXORA_Survival по plugin.yml. Отдельного kit-плагина среди полученных архивов нет.
6. В Quests alias записан как `" задания"` с ведущим пробелом. Следует проверить регистрацию alias; возможно, это опечатка.
7. Regions config задаёт spawn-protection radius 16, а Survival teleport config также содержит spawn-protect-radius 16. Проверить, не дублируется ли защита спавна двумя плагинами.

## Ограничения текущего импорта

Полученные архивы содержат скомпилированные классы (.class), plugin.yml и конфиги, но не Java-исходники. Поэтому по ним нельзя корректно восстановить поддерживаемые Maven-проекты, внести безопасные изменения в реализацию или настроить воспроизводимую сборку девяти плагинов, которых пока нет в репозитории.

В репозитории уже есть исходные Maven-проекты и GitHub Actions для MapBuilder, PluginManager и RealisticWorldGen. Эти проекты следует считать source-of-truth; загруженные JAR для них — контрольные бинарные артефакты, а не замена исходников.

Архивы проверены на целостность контейнера ZIP и наличие plugin.yml. Это не является проверкой загрузки плагинов на сервере, корректности всех команд или отсутствия runtime-ошибок.

## Следующие шаги

- Добавить Java-исходники и ресурсы для девяти плагинов, для которых пока переданы только JAR.
- Сверить три уже имеющихся исходных проекта с контрольными JAR и запустить GitHub Actions.
- После получения исходников настроить отдельный workflow Maven build для каждого проекта.
- Выполнить тестовый запуск на копии сервера Nukkit-MOT и проверить порядок загрузки зависимостей.
