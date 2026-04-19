package space.girlboss.tcmg.core.ui.def;

import java.util.ArrayList;
import java.util.List;

public final class UiLayerDef {
    public String id;
    public int z = 0; // layer ordering (lower first)
    public final List<UiWidgetDef> widgets = new ArrayList<>();
}
