package space.girlboss.tcmg.game.econ;

import space.girlboss.tcmg.api.econ.RouteLogic;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.econ.ArrivalSink;
import space.girlboss.tcmg.core.econ.RouteInstance;

public final class FixedBatchRouteLogic implements RouteLogic {

    @Override
    public void enqueueArrivals(GameContext ctx, RouteInstance inst,
                                long fromTickInclusive, long toTickInclusive,
                                ArrivalSink sink) {
        if (!inst.enabled) return;
        if (toTickInclusive < fromTickInclusive) return;

        long P = inst.departEveryTicks;
        long T = inst.travelTicks;
        long phase = inst.phaseTicks;

        if (P <= 0) return;

        // arrivals at: a = (phase + n*P) + T
        long left = fromTickInclusive - T - phase;
        long right = toTickInclusive - T - phase;

        long nMin = ceilDiv(left, P);
        long nMax = floorDiv(right, P);

        for (long n = nMin; n <= nMax; n++) {
            long arrival = phase + n * P + T;
            sink.addArrival(arrival, inst.payload);
        }
    }

    private static long floorDiv(long a, long b) {
        return Math.floorDiv(a, b);
    }

    private static long ceilDiv(long a, long b) {
        return -Math.floorDiv(-a, b);
    }
}
