package space.girlboss.tcmg.core.ui.def;

import space.girlboss.tcmg.registries.ResourceId;

public final class HexButtonDef extends UiWidgetDef {

    // required
    public ResourceId hex;
    public ResourceId icon; // nullable

    // position + size in UI pixels
    public float x, y, w, h;

    // widget z within layer
    public int z = 0;

    // tooltip (optional)
    public String tooltip = "";

    // action (optional)
    public UiActionDef action;

    // NEW: icon scale relative to a 32x32 logical icon
    public float iconScale = 1.0f;
    public float iconW = 0f;
    public float iconH = 0f;
    public float iconTiltDeg = 0f;

    public HexButtonDef() {
        this.type = "hex_button";
    }
}
