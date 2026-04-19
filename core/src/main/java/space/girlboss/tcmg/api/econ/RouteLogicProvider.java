package space.girlboss.tcmg.api.econ;

import space.girlboss.tcmg.core.GameContext;

@FunctionalInterface
public interface RouteLogicProvider {
    RouteLogic create(GameContext ctx);
}
