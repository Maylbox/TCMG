package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.api.econ.ResourceDef;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.ArrayList;
import java.util.List;

public final class PlanetEconRuntime {
    public final ResourceId planetId;

    public long lastSimTick;

    public final Inventory inv = new Inventory();
    public final List<FactoryInstance> factories = new ArrayList<>();
    public final List<RouteInstance> inboundRoutes = new ArrayList<>();
    public final java.util.HashMap<ResourceId, Long> bonusCap = new java.util.HashMap<>();
    public PlanetEconRuntime(ResourceId planetId) {
        this.planetId = planetId;
    }

    public long baseCap(GameContext ctx, ResourceId res) {
        var def = ctx.registries().view(ResourceDef.class).get(res);
        return (def != null) ? def.defaultCap : 0;
    }
}
