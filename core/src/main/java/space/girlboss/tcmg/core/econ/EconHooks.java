package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.api.econ.PlaceableEconDef;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.registries.ResourceId;

public final class EconHooks {
    private EconHooks() {}

    public static void onPlaceablePlaced(GameContext ctx, PlanetEconRuntime planet, ResourceId placeableId, int runtimeId) {
        PlaceableDef pdef = ctx.registries().view(PlaceableDef.class).get(placeableId);
        if (pdef == null || pdef.econ == null) return;

        var econ = pdef.econ;

        // 1) capacity bonuses (update planet bonusCap, then write inv cap = base + bonus)
        for (var bonus : econ.capacityBonus) {
            ResourceId res = bonus.res();
            long add = bonus.amount();

            long curBonus = planet.bonusCap.getOrDefault(res, 0L);
            long nextBonus = curBonus + add;
            planet.bonusCap.put(res, nextBonus);

            long base = planet.baseCap(ctx, res);
            long effective = base + nextBonus;

            planet.inv.setCap(res, effective);

            System.out.println("[Econ] capacity +" + add + " " + res
                + " -> effectiveCap=" + effective + " (base=" + base + ", bonus=" + nextBonus
                + ", planet=" + planet.planetId + ")");
        }


        // 2) factory
        if (econ.factoryDef != null) {
            planet.factories.add(new FactoryInstance(econ.factoryDef, runtimeId));
            System.out.println("[Econ] spawned factory " + econ.factoryDef + " for " + placeableId + " (rid=" + runtimeId + ")");
        }
    }

}
