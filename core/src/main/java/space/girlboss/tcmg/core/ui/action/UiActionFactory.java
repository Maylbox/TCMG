package space.girlboss.tcmg.core.ui.action;

import com.badlogic.gdx.utils.JsonValue;

@FunctionalInterface
public interface UiActionFactory {
    UiAction create(UiActionContext ctx, JsonValue args);
}
