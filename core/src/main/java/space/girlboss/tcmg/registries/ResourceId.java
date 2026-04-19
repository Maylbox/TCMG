package space.girlboss.tcmg.registries;

import java.util.Objects;

public final class ResourceId {
    public final String namespace;
    public final String path;

    private ResourceId(String namespace, String path) {
        this.namespace = namespace;
        this.path = path;
    }

    public static ResourceId of(String namespace, String path) {
        if (namespace == null || namespace.isBlank()) throw new IllegalArgumentException("namespace blank");
        if (path == null || path.isBlank()) throw new IllegalArgumentException("path blank");
        if (namespace.contains(":")) throw new IllegalArgumentException("namespace must not contain ':'");
        if (path.contains(":")) throw new IllegalArgumentException("path must not contain ':'");
        return new ResourceId(namespace, path);
    }

    public static ResourceId parse(String s) {
        if (s == null) throw new IllegalArgumentException("id null");
        int i = s.indexOf(':');
        if (i <= 0 || i == s.length() - 1) throw new IllegalArgumentException("Invalid id: " + s);
        return of(s.substring(0, i), s.substring(i + 1));
    }

    @Override public String toString() { return namespace + ":" + path; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ResourceId other)) return false;
        return namespace.equals(other.namespace) && path.equals(other.path);
    }

    @Override
    public int hashCode() {
        return Objects.hash(namespace, path);
    }
}
