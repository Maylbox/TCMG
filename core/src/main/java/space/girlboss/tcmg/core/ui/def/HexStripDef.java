package space.girlboss.tcmg.core.ui.def;

public final class HexStripDef extends UiWidgetDef {
    public String hex;
    public int[] iconSize;

    public int spacing = 72;
    public boolean centered = false;     // recommend default false for "starts at pos"

    /** NEW: how many hexes are visible (clip window). 0 = show all (no clip, no scroll). */
    public int visibleSlots = 0;

    public StaticItemDef[] items;

    public SourceDef source;
    public static final class SourceDef {
        public String type;
        public String category;
    }

    public static final class StaticItemDef {
        public String id;
        public String icon;
        public String tooltip;
        public UiActionDef action;
    }
}
