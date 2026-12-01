# NEXORA — режим Minecraft Bedrock

Единый репозиторий плагинов режима NEXORA для Nukkit-MOT.

## Состав активной ветки

В активной ветке `feature/nexora-menus-v2` находится 14 плагинов:

- `NEXORA_AdminRanks`
- `NEXORA_Beasts`
- `NEXORA_Donate`
- `NEXORA_MapBuilder`
- `NEXORA_Menus`
- `NEXORA_PluginManager`
- `NEXORA_PvP`
- `NEXORA_Quests`
- `NEXORA_Raids`
- `NEXORA_RealisticWorldGen`
- `NEXORA_Regions`
- `NEXORA_Scoreboard`
- `NEXORA_Seller`
- `NEXORA_Survival`

Семь проектов содержат обычные Java-исходники и Maven-сборку: Donate, MapBuilder, Menus, PluginManager, PvP, Scoreboard и RealisticWorldGen. Ещё семь представлены восстановленным декомпилированным кодом в `src-decompiled`; это не оригинальные исходники, поэтому такие проекты требуют отдельной проверки перед дальнейшей разработкой.

## Сборка и CI

GitHub Actions собирает исходные Maven-проекты. PvP и Scoreboard имеют отдельные workflows; серверный пакет обновления включает Menus, Survival, Donate, PvP и Scoreboard.

## Целевая серверная платформа

Nukkit-MOT. В Maven metadata указаны Java 21 и `com.nukkit-mot:nukkit-mot:1.26.60-R1`. Это compile-time зависимость; совместимость и поведение нужно дополнительно проверять на целевой сборке сервера.

## Важно

Успешная компиляция не гарантирует отсутствие ошибок во время игры. Перед установкой обновлений останови сервер и сделай резервную копию JAR-файлов и папок данных плагинов. Ветку `main` изменения этой рабочей ветки не затрагивают.
