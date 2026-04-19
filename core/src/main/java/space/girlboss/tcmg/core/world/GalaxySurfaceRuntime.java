package space.girlboss.tcmg.core.world;

import space.girlboss.tcmg.registries.ResourceId;
import java.util.HashMap;
import java.util.Map;

public final class GalaxySurfaceRuntime {
    private final Map<ResourceId, LocationWorld> worlds = new HashMap<>();

    public LocationWorld getOrCreate(ResourceId planetId, java.util.function.Supplier<LocationWorld> factory) {
        return worlds.computeIfAbsent(planetId, id -> factory.get());
    }
}
