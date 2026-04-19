package space.girlboss.tcmg.api.econ;

import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.econ.ArrivalSink;
import space.girlboss.tcmg.core.econ.RouteInstance;

public interface RouteLogic {
    void enqueueArrivals(GameContext ctx, RouteInstance inst, long fromTickInclusive, long toTickInclusive, ArrivalSink sink);
}
