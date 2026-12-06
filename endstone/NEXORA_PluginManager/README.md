# NEXORA PluginManager for Endstone

Port of the legacy Nukkit plugin lifecycle manager.

## Commands
- `/plugin list` — list loaded plugins and their enabled state.
- `/plugin info <name>` — show version, authors, dependencies and data folder.
- `/plugin reload <name>` — disable and re-enable one plugin.
- `/plugin reloadall` — disable plugins in reverse order and enable them in load order.

Aliases: `/nexoraplugins`, `/nplugins`, `/npl`.

Permission: `nexora.pluginmanager.admin` (operator by default).

## Important reload limitation
Endstone exposes plugin lifecycle enable/disable operations. This command restarts the existing loaded plugin instance; it does not unload the Python module, replace a wheel/JAR on disk, or guarantee cleanup of resources a plugin failed to release in `on_disable()`. Installing a new version, changing dependencies, or recovering from a module-level leak still requires a full server restart. The manager protects itself from reload.
