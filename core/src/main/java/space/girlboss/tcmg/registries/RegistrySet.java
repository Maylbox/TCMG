package space.girlboss.tcmg.registries;

import java.util.HashMap;
import java.util.Map;

public final class RegistrySet {

    private final Map<Class<?>, MutableRegistry<?>> regs = new HashMap<>();

    public <T> void add(Class<T> type, MutableRegistry<T> registry) {
        regs.put(type, registry);
    }

    @SuppressWarnings("unchecked")
    public <T> MutableRegistry<T> mutable(Class<T> type) {
        MutableRegistry<?> r = regs.get(type);
        if (r == null) throw new IllegalStateException("No registry for: " + type.getName());
        return (MutableRegistry<T>) r;
    }

    @SuppressWarnings("unchecked")
    public <T> Registry<T> view(Class<T> type) {
        return (Registry<T>) mutable(type);
    }
}
