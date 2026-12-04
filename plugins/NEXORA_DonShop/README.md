# NEXORA_DonShop

Донат-магазин `/donshop` (алиас `/donatshop`) в виде сундука на 54 слота. Сейчас магазин пустой:
окно показывает табличку «Скоро в продаже» и кнопку «Закрыть». Товары добавим по списку.

- Сборка: GitHub Actions `Build NEXORA_DonShop` (артефакт `NEXORA_DonShop`), локально `mvn -f plugins/NEXORA_DonShop/pom.xml clean package`.
- Конфиг: `plugins/NEXORA_DonShop/config.yml` (заголовок, `swap-halves`, `debug`).
- Окно построено на тех же классах сундука, что и NEXORA_Seller и /shop (ChestService, ChestWindow, ChestIcons).
- Не проверено в игре: если верх и низ сундука поменялись местами, поставь `swap-halves: true`.
