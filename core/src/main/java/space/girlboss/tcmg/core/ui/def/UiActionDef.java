package space.girlboss.tcmg.core.ui.def;

import com.badlogic.gdx.utils.JsonValue;
import space.girlboss.tcmg.registries.ResourceId;

public final class UiActionDef {
    public ResourceId type;
    public JsonValue args; // may be null
}
