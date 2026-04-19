package space.girlboss.tcmg.api.content;

import space.girlboss.tcmg.registries.ResourceId;

public record WeightedId(ResourceId id, int weight) {
    public WeightedId {
        if (id == null) throw new IllegalArgumentException("id null");
        if (weight <= 0) throw new IllegalArgumentException("weight <= 0");
    }
}
