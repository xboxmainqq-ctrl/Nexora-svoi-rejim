package ru.nexora.donshop;

import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;

import java.lang.reflect.Method;
import java.util.UUID;

/** The NEXCoins wallet of NEXORA_Donate, reached by reflection so that DonShop does not depend on its jar. */
final class Wallet {
    private final PluginBase owner;

    Wallet(PluginBase owner) {
        this.owner = owner;
    }

    private Plugin donate() {
        return owner.getServer().getPluginManager().getPlugin("NEXORA_Donate");
    }

    boolean available() {
        Plugin plugin = donate();
        return plugin != null && plugin.isEnabled();
    }

    long balance(UUID uuid) {
        try {
            Plugin plugin = donate();
            Method method = plugin.getClass().getMethod("getNexCoins", UUID.class);
            return (long) method.invoke(plugin, uuid);
        } catch (ReflectiveOperationException | RuntimeException error) {
            owner.getLogger().warning("Не удалось прочитать баланс NEXCoins: " + error);
            return 0L;
        }
    }

    boolean take(UUID uuid, long amount) {
        return call("takeNexCoins", uuid, amount);
    }

    boolean give(UUID uuid, long amount) {
        return call("addNexCoins", uuid, amount);
    }

    private boolean call(String name, UUID uuid, long amount) {
        try {
            Plugin plugin = donate();
            Method method = plugin.getClass().getMethod(name, UUID.class, long.class);
            return (boolean) method.invoke(plugin, uuid, amount);
        } catch (ReflectiveOperationException | RuntimeException error) {
            owner.getLogger().warning("Операция с NEXCoins не удалась (" + name + "): " + error);
            return false;
        }
    }
}
