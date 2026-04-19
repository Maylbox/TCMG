package space.girlboss.tcmg.core.world;

import space.girlboss.tcmg.registries.ResourceId;

/** Runtime instance stored in the world. */
public final class PlaceableInstance {
    public final int runtimeId;     // unique per world
    public final ResourceId defId;  // registry id of PlaceableDef
    public int ax, ay;              // anchor tile coord

    public PlaceableInstance(int runtimeId, ResourceId defId, int ax, int ay) {
        this.runtimeId = runtimeId;
        this.defId = defId;
        this.ax = ax;
        this.ay = ay;
    }
}
