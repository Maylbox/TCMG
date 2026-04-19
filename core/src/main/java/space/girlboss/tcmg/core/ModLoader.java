package space.girlboss.tcmg.core;

import space.girlboss.tcmg.api.mod.Mod;
import space.girlboss.tcmg.registries.RegistrySet;

import java.util.*;

public final class ModLoader {

    private ModLoader() {}

    public static List<Mod> loadMods() {
        ServiceLoader<Mod> sl = ServiceLoader.load(Mod.class);
        List<Mod> mods = new ArrayList<>();
        for (Mod m : sl) mods.add(m);

        // deterministic order (helps debugging)
        mods.sort(Comparator.comparing(Mod::id));
        return mods;
    }

    public static void registerAll(RegistrySet registries) {
        List<Mod> mods = loadMods();
        System.out.println("[Mods] Found " + mods.size() + " mod(s).");
        for (Mod m : mods) {
            System.out.println("[Mods] Registering: " + m.id());
            m.register(registries);
        }
    }
}
