package space.girlboss.tcmg.registries;

import java.util.Collection;

public interface Registry<T> {
    T get(ResourceId id);
    boolean contains(ResourceId id);
    Collection<ResourceId> ids();
}
