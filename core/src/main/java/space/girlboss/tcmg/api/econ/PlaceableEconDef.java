package space.girlboss.tcmg.api.econ;

import space.girlboss.tcmg.registries.ResourceId;

import java.util.List;

public final class PlaceableEconDef {
    public final ResourceId factoryDef;           // optional
    public final List<ResStack> capacityBonus;    // optional

    public PlaceableEconDef(ResourceId factoryDef, List<ResStack> capacityBonus) {
        this.factoryDef = factoryDef;
        this.capacityBonus = (capacityBonus == null) ? List.of() : capacityBonus;
    }

    public static PlaceableEconDef factory(ResourceId factoryDef) {
        return new PlaceableEconDef(factoryDef, List.of());
    }

    public static PlaceableEconDef battery(ResourceId res, long cap) {
        return new PlaceableEconDef(null, List.of(new ResStack(res, cap)));
    }

    public static PlaceableEconDef factoryAndCapacity(ResourceId factoryDef, List<ResStack> cap) {
        return new PlaceableEconDef(factoryDef, cap);
    }
}
