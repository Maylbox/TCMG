package space.girlboss.tcmg.api.content;

import space.girlboss.tcmg.api.econ.PlaceableEconDef;

public final class PlaceableDef {

    public final FootprintDef footprint;
    public final SpriteDef sprite;
    public PlaceableEconDef econ;
    public final boolean blocks;

    /** Optional: visual-only connection/stitching. */
    public ConnectDef connect; // null = no connections

    public PlaceableDef(FootprintDef footprint, SpriteDef sprite, boolean blocks) {
        if (footprint == null) throw new IllegalArgumentException("footprint null");
        if (sprite == null) throw new IllegalArgumentException("sprite null");
        this.footprint = footprint;
        this.sprite = sprite;
        this.blocks = blocks;
    }
}
