package space.girlboss.tcmg.registries;

public interface MutableRegistry<T> extends Registry<T> {
    void register(ResourceId id, T value);
}
