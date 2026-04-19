package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.registries.ResourceId;

public final class FactoryInstance {
    public final ResourceId defId;
    public final int ownerPlaceableRuntimeId; // -1 if none
    public int progressTicks; // [0..duration)

    public FactoryInstance(ResourceId defId, int ownerPlaceableRuntimeId) {
        this.defId = defId;
        this.ownerPlaceableRuntimeId = ownerPlaceableRuntimeId;
        this.progressTicks = 0;
    }
}
