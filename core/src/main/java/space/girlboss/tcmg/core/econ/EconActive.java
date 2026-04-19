package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class EconActive {

    /** Economy time that only advances when econ is enabled. */
    private long econTick = 0;

    /** Which planet is currently “active” for econ (optional, but handy). */
    private ResourceId activePlanet = null;

    /** Planets we’ve created runtimes for. */
    private final Set<ResourceId> knownPlanets = new HashSet<>();

    /**
     * Call this from your scene when entering/leaving a planet surface.
     * - enter planet: setActivePlanet(base:earth)
     * - leave planet: setActivePlanet(null)
     */
    public void setActivePlanet(ResourceId planetIdOrNull) {
        this.activePlanet = planetIdOrNull;
        if (planetIdOrNull != null) knownPlanets.add(planetIdOrNull);
    }

    /**
     * Call once per fixed sim tick.
     *
     * Econ only advances when "econ enabled" is true.
     * You control that by calling setActivePlanet(...) or changing shouldAdvanceEcon(ctx).
     */
    public void tick(GameContext ctx) {
        if (ctx == null) return;

        // Decide whether economy time should advance THIS tick.
        if (!shouldAdvanceEcon(ctx)) return;

        // Advance econ time by 1 tick (TPS-aligned with your sim tick loop).
        econTick++;

        // Which planet to simulate? Prefer explicit activePlanet, else fall back to UI selection.
        ResourceId pid = (activePlanet != null) ? activePlanet : selectedPlanetId(ctx);
        if (pid == null) return;

        PlanetEconRuntime p = planet(ctx, pid);
        EconCatchUp.catchUpPlanet(ctx, p, econTick);
    }

    /**
     * Override policy here.
     * Right now: econ advances iff activePlanet != null.
     *
     * If you *do* want econ to run in the solar system map too, change this to:
     *   return true;
     */
    private boolean shouldAdvanceEcon(GameContext ctx) {
        return activePlanet != null;
    }

    public PlanetEconRuntime planet(GameContext ctx, ResourceId planetId) {
        GalaxyEconRuntime gal = galaxy(ctx);
        knownPlanets.add(planetId);
        PlanetEconRuntime p = gal.planet(planetId);

        // IMPORTANT: if this is a newly created planet runtime, sync it to current econ time
        // so it doesn’t “catch up” from 0 later.
        if (p.lastSimTick == 0 && econTick > 0) {
            p.lastSimTick = econTick;
        }

        return p;
    }

    private static GalaxyEconRuntime galaxy(GameContext ctx) {
        return ctx.state(GalaxyEconRuntime.class, GalaxyEconRuntime::new);
    }

    private static ResourceId selectedPlanetId(GameContext ctx) {
        var st = ctx.state(
            space.girlboss.tcmg.core.build.SolarMapUiState.class,
            space.girlboss.tcmg.core.build.SolarMapUiState::new
        );

        String raw = st.selectedBodyId;
        if (raw == null) return null;

        raw = raw.trim();
        if (raw.isEmpty()) return null;

        if (raw.indexOf(':') >= 0) return ResourceId.parse(raw);

        String norm = raw.toLowerCase(Locale.ROOT);
        return ResourceId.of("base", norm);
    }
}
