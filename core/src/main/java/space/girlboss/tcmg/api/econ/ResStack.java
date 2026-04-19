package space.girlboss.tcmg.api.econ;

import space.girlboss.tcmg.registries.ResourceId;

public record ResStack(ResourceId res, long amount) {
    public ResStack {
        if (res == null) throw new IllegalArgumentException("res");
        if (amount < 0) throw new IllegalArgumentException("amount < 0");
    }
}
