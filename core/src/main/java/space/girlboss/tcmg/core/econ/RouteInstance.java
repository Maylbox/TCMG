package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.api.econ.ResStack;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.ArrayList;
import java.util.List;

public final class RouteInstance {
    // Points to RouteDef (logic type), e.g. base:route/fixed_batch
    public final ResourceId routeTypeId;

    // Player-defined endpoints
    public ResourceId srcPlanet;
    public ResourceId dstPlanet;

    // Player-defined schedule
    public int departEveryTicks;
    public int travelTicks;
    public long phaseTicks;

    // Player-defined payload (for now fixed batch)
    public final List<ResStack> payload = new ArrayList<>();

    public boolean enabled = true;

    public RouteInstance(ResourceId routeTypeId) {
        this.routeTypeId = routeTypeId;
    }
}
