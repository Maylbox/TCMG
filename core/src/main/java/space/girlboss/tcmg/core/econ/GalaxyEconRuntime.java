package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.registries.ResourceId;

import java.util.HashMap;
import java.util.Map;

public final class GalaxyEconRuntime {
    private final Map<ResourceId, PlanetEconRuntime> planets = new HashMap<>();

    public PlanetEconRuntime planet(ResourceId planetId) {
        return planets.computeIfAbsent(planetId, PlanetEconRuntime::new);
    }
}
