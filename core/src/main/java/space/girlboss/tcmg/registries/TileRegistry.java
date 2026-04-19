package space.girlboss.tcmg.registries;

import space.girlboss.tcmg.api.content.TileDef;

import java.util.*;

public final class TileRegistry implements MutableRegistry<TileDef> {

    private final String debugName;
    private final List<ResourceId> byIndex = new ArrayList<>();
    private final Map<ResourceId, Integer> toIndex = new HashMap<>();
    private final Map<ResourceId, TileDef> defs = new HashMap<>();

    public TileRegistry(String debugName) {
        this.debugName = debugName;
    }

    public int size() { return byIndex.size(); }

    @Override
    public void register(ResourceId id, TileDef def) {
        if (id == null) throw new IllegalArgumentException("id null");
        if (def == null) throw new IllegalArgumentException("def null");
        if (toIndex.containsKey(id)) throw new IllegalStateException("Duplicate tile in " + debugName + ": " + id);

        int idx = byIndex.size();
        byIndex.add(id);
        toIndex.put(id, idx);
        defs.put(id, def);
    }

    @Override
    public TileDef get(ResourceId id) {
        TileDef d = defs.get(id);
        if (d == null) throw new IllegalArgumentException("Missing tile in " + debugName + ": " + id);
        return d;
    }

    @Override
    public boolean contains(ResourceId id) { return defs.containsKey(id); }

    @Override
    public Collection<ResourceId> ids() { return Collections.unmodifiableList(byIndex); }

    public int indexOf(ResourceId id) {
        Integer idx = toIndex.get(id);
        if (idx == null) throw new IllegalArgumentException("Unknown tile: " + id);
        return idx;
    }

    public ResourceId idOf(int idx) {
        if (idx < 0 || idx >= byIndex.size()) throw new IllegalArgumentException("Tile index OOB: " + idx);
        return byIndex.get(idx);
    }

    public TileDef defOf(int idx) {
        return defs.get(idOf(idx));
    }
}
