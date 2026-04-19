package space.girlboss.tcmg.core.ui.def;

import com.badlogic.gdx.utils.JsonValue;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.Objects;

public final class SpriteRef {

    public final ResourceId id;   // nullable
    public final String path;     // nullable

    private SpriteRef(ResourceId id, String path) {
        this.id = id;
        this.path = path;
        if (id == null && (path == null || path.isBlank())) {
            throw new IllegalArgumentException("SpriteRef must have either id or path");
        }
        if (id != null && path != null) {
            throw new IllegalArgumentException("SpriteRef cannot have both id and path");
        }
    }

    public static SpriteRef ofId(ResourceId id) {
        Objects.requireNonNull(id, "id");
        return new SpriteRef(id, null);
    }

    public static SpriteRef ofPath(String path) {
        if (path == null || path.isBlank()) throw new IllegalArgumentException("path blank");
        return new SpriteRef(null, path);
    }

    public boolean isId() { return id != null; }
    public boolean isPath() { return path != null; }

    /**
     * Parse a sprite reference from JSON value:
     * - string: "base:ui/hex_big"
     * - object: { "id": "base:ui/hex_big" } or { "path": "textures/..." }
     */
    public static SpriteRef parse(JsonValue v) {
        if (v == null) throw new IllegalArgumentException("SpriteRef json is null");

        if (v.isString()) {
            return ofId(ResourceId.parse(v.asString()));
        }

        if (v.isObject()) {
            JsonValue idv = v.get("id");
            JsonValue pathv = v.get("path");

            if (idv != null && pathv != null) {
                throw new IllegalArgumentException("SpriteRef cannot contain both 'id' and 'path': " + v);
            }
            if (idv != null) {
                if (!idv.isString()) throw new IllegalArgumentException("'id' must be string in SpriteRef: " + v);
                return ofId(ResourceId.parse(idv.asString()));
            }
            if (pathv != null) {
                if (!pathv.isString()) throw new IllegalArgumentException("'path' must be string in SpriteRef: " + v);
                return ofPath(pathv.asString());
            }

            throw new IllegalArgumentException("SpriteRef object must contain 'id' or 'path': " + v);
        }

        throw new IllegalArgumentException("SpriteRef must be string or object, got: " + v.type());
    }

    @Override
    public String toString() {
        return isId() ? id.toString() : path;
    }
}
