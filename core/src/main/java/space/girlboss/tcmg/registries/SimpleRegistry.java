package space.girlboss.tcmg.registries;

import java.util.*;

public final class SimpleRegistry<T> implements MutableRegistry<T> {

    private final String debugName;
    private final Map<ResourceId, T> map = new HashMap<>();

    public SimpleRegistry(String debugName) {
        this.debugName = debugName;
    }

    @Override
    public void register(ResourceId id, T value) {
        if (id == null) throw new IllegalArgumentException("id null");
        if (value == null) throw new IllegalArgumentException("value null");
        if (map.containsKey(id)) {
            throw new IllegalStateException("Duplicate registration in " + debugName + ": " + id);
        }
        map.put(id, value);
    }

    @Override
    public T get(ResourceId id) {
        T v = map.get(id);
        if (v == null) throw new IllegalArgumentException("Missing in " + debugName + ": " + id);
        return v;
    }

    @Override public boolean contains(ResourceId id) { return map.containsKey(id); }

    @Override
    public Collection<ResourceId> ids() {
        return Collections.unmodifiableSet(map.keySet());
    }
}
