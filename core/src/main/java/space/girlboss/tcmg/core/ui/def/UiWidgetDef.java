package space.girlboss.tcmg.core.ui.def;

public abstract class UiWidgetDef {
    public String type;   // e.g. "hex_button"
    public String id;     // widget id within screen
    public int z = 0;     // draw/hit priority within layer

    public float x, y;    // position in UI pixels (bottom-left origin)
    public float w, h;    // size in UI pixels
}
