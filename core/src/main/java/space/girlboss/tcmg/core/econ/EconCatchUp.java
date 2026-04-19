package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.api.econ.*;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.*;

public final class EconCatchUp {

    private EconCatchUp() {}

    /**
     * Catch up a single planet from planet.lastSimTick to nowTick (inclusive-ish).
     * Deterministic: only uses ticks + route phase math.
     */
    public static void catchUpPlanet(GameContext ctx, PlanetEconRuntime planet, long nowTick) {
        long from = planet.lastSimTick;
        if (nowTick <= from) return;

        // 1) Collect all arrivals in (from, now]
        List<ArrivalEvent> arrivals = new ArrayList<>();
        ArrivalSink sink = (tick, payload) -> {
            if (tick > from && tick <= nowTick) arrivals.add(new ArrivalEvent(tick, payload));
        };

        // cache route logic by provider id for this catchup
        HashMap<ResourceId, RouteLogic> routeLogicCache = new HashMap<>();

        for (RouteInstance rInst : planet.inboundRoutes) {
            if (!rInst.enabled) continue;
            if (rInst.dstPlanet == null) continue;
            if (!rInst.dstPlanet.equals(planet.planetId)) continue;

            RouteDef type = get(ctx, RouteDef.class, rInst.routeTypeId);
            if (type == null) continue;

            RouteLogic logic = routeLogicCache.computeIfAbsent(type.logic, pid -> {
                RouteLogicProvider p = get(ctx, RouteLogicProvider.class, pid);
                return (p != null) ? p.create(ctx) : null;
            });

            if (logic != null) {
                logic.enqueueArrivals(ctx, rInst, from + 1, nowTick, sink);
            }
        }

        arrivals.sort(Comparator.comparingLong(a -> a.tick));

        // cache factory logic by provider id for this catchup
        HashMap<ResourceId, FactoryLogic> factoryLogicCache = new HashMap<>();

        // 2) Step time between arrivals, running factories analytically
        long t = from;

        for (ArrivalEvent ev : arrivals) {
            long dt = ev.tick - t;
            if (dt > 0) runFactories(ctx, planet, dt, factoryLogicCache);

            applyPayload(planet, ev.payload);
            t = ev.tick;
        }

        // tail
        long dtTail = nowTick - t;
        if (dtTail > 0) runFactories(ctx, planet, dtTail, factoryLogicCache);

        planet.lastSimTick = nowTick;
    }

    private static void applyPayload(PlanetEconRuntime planet, List<ResStack> payload) {
        for (ResStack s : payload) {
            planet.inv.add(s.res(), s.amount());
        }
    }

    private static void runFactories(GameContext ctx, PlanetEconRuntime planet, long dtTicks,
                                     HashMap<ResourceId, FactoryLogic> logicCache) {
        if (dtTicks <= 0) return;

        for (FactoryInstance inst : planet.factories) {
            FactoryDef def = get(ctx, FactoryDef.class, inst.defId);
            if (def == null) continue;

            FactoryLogic logic = logicCache.computeIfAbsent(def.logic, pid -> {
                FactoryLogicProvider p = get(ctx, FactoryLogicProvider.class, pid);
                return (p != null) ? p.create(ctx) : null;
            });

            if (logic != null) {
                logic.catchUp(ctx, planet, inst, dtTicks);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T get(GameContext ctx, Class<T> cls, ResourceId id) {
        return ctx.registries().view(cls).get(id);
    }
}
