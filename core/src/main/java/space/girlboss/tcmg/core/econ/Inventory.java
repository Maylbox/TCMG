package space.girlboss.tcmg.core.econ;

import space.girlboss.tcmg.registries.ResourceId;

import java.util.HashMap;
import java.util.Map;

public final class Inventory {
    private final Map<ResourceId, Long> qty = new HashMap<>();
    private final Map<ResourceId, Long> cap = new HashMap<>(); // optional per-resource caps

    public long get(ResourceId res) {
        return qty.getOrDefault(res, 0L);
    }

    public void setCap(ResourceId res, long capacity) {
        cap.put(res, Math.max(0, capacity));
        // clamp current if needed
        long c = cap.get(res);
        if (c > 0) qty.put(res, Math.min(get(res), c));
    }
    public long addCapped(ResourceId res, long amount, long cap) {
        if (amount <= 0) return get(res);

        long cur = get(res);
        long next = cur + amount;

        if (cap > 0 && next > cap) next = cap;

        qty.put(res, next);
        return next;
    }

    public long getCap(ResourceId res) {
        return cap.getOrDefault(res, 0L);
    }

    public long add(ResourceId res, long amount) {
        if (amount == 0) return get(res);
        if (amount < 0) throw new IllegalArgumentException("add amount < 0 (use sub)");
        long cur = get(res);
        long next = cur + amount;
        long c = getCap(res);
        if (c > 0 && next > c) next = c;
        qty.put(res, next);
        return next;
    }

    public boolean canSub(ResourceId res, long amount) {
        if (amount < 0) throw new IllegalArgumentException("sub amount < 0");
        return get(res) >= amount;
    }

    public void sub(ResourceId res, long amount) {
        if (amount == 0) return;
        if (amount < 0) throw new IllegalArgumentException("sub amount < 0");
        long cur = get(res);
        if (cur < amount) throw new IllegalStateException("insufficient " + res + " have=" + cur + " need=" + amount);
        qty.put(res, cur - amount);
    }
}
