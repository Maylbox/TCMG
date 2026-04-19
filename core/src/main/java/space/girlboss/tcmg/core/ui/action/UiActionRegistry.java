package space.girlboss.tcmg.core.ui.action;

import com.badlogic.gdx.utils.JsonValue;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class UiActionRegistry {

    private final Map<ResourceId, UiActionFactory> factories = new HashMap<>();

    public void register(ResourceId id, UiActionFactory factory) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(factory, "factory");
        factories.put(id, factory);
    }

    public boolean has(ResourceId id) {
        return factories.containsKey(id);
    }

    public UiAction create(ResourceId id, UiActionContext ctx, JsonValue args) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(ctx, "ctx");
        UiActionFactory f = factories.get(id);
        if (f == null) {
            throw new IllegalArgumentException("Unknown UI action type: " + id);
        }
        UiAction a = f.create(ctx, args);
        if (a == null) {
            throw new IllegalStateException("UiActionFactory returned null for id=" + id);
        }
        return a;
    }
}
