package space.girlboss.tcmg.api.econ;

import space.girlboss.tcmg.registries.ResourceId;

public final class RouteDef {
    public final ResourceId logic; // points to RouteLogicProvider registry

    public RouteDef(ResourceId logic) {
        if (logic == null) throw new IllegalArgumentException("logic");
        this.logic = logic;
    }
}
