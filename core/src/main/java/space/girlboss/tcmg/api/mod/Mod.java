package space.girlboss.tcmg.api.mod;

import space.girlboss.tcmg.registries.RegistrySet;

public interface Mod {
    String id();
    void register(RegistrySet registries);
}
