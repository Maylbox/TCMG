package space.girlboss.tcmg.core.ui.gfx;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import space.girlboss.tcmg.core.ui.def.SpriteRef;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Loads UI textures directly from PNG files (no atlas).
 * Caches Textures and TextureRegions and disposes textures when closed.
 */
public final class UiSpriteCache implements AutoCloseable {

    private final Map<String, Texture> texturesByPath = new HashMap<>();
    private final Map<String, TextureRegion> regionsByPath = new HashMap<>();

    private final Map<ResourceId, String> resolvedIdPaths = new HashMap<>();

    /**
     * Resolve a SpriteRef to a TextureRegion.
     */
    public TextureRegion region(SpriteRef ref) {
        Objects.requireNonNull(ref, "ref");
        if (ref.isPath()) {
            return regionByPath(ref.path);
        } else {
            String path = idToPath(ref.id);
            return regionByPath(path);
        }
    }
    public TextureRegion regionIdOrPath(String s) {
        if (s == null || s.isBlank()) return null;

        String v = s.trim();

        if (v.indexOf(':') >= 0) {
            return region(ResourceId.parse(v));
        }
        return regionByPath(v);
    }

    /**
     * Resolve a ResourceId using the convention:
     * textures/<namespace>/sprite/<path>.png
     */
    public TextureRegion region(ResourceId id) {
        Objects.requireNonNull(id, "id");
        return regionByPath(idToPath(id));
    }

    /**
     * Load/cached region by explicit internal path.
     * Example: "textures/base/sprite/ui/hex_big.png"
     */
    public TextureRegion regionByPath(String internalPath) {
        if (internalPath == null || internalPath.isBlank()) {
            throw new IllegalArgumentException("internalPath blank");
        }

        TextureRegion r = regionsByPath.get(internalPath);
        if (r != null) return r;

        Texture t = texturesByPath.get(internalPath);
        if (t == null) {
            FileHandle fh = Gdx.files.internal(internalPath);
            if (!fh.exists()) {
                throw new IllegalArgumentException("Missing UI texture file: " + internalPath);
            }
            t = new Texture(fh);
            t.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
            t.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
            texturesByPath.put(internalPath, t);
        }

        r = new TextureRegion(t);
        regionsByPath.put(internalPath, r);
        return r;
    }
    /**
     * Resolve a ResourceId string like "base:ui/hex_small" to a TextureRegion.
     */
    public TextureRegion region(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id blank");
        }
        return region(ResourceId.parse(id));
    }

    /**
     * Same as region(String) but returns null if input is null/blank.
     * Handy for optional icons.
     */
    public TextureRegion regionOrNull(String id) {
        if (id == null || id.isBlank()) return null;
        return region(ResourceId.parse(id));
    }


    /**
     * Convert id -> internal texture path once and cache.
     */
    public String idToPath(ResourceId id) {
        String cached = resolvedIdPaths.get(id);
        if (cached != null) return cached;

        // important: id.path may contain subfolders like "ui.icon/build/hammer"
        String p = "textures/" + id.namespace + "/sprite/" + id.path + ".png";
        resolvedIdPaths.put(id, p);
        return p;
    }

    /**
     * Dispose all loaded textures.
     */
    @Override
    public void close() {
        for (Texture t : texturesByPath.values()) {
            t.dispose();
        }
        texturesByPath.clear();
        regionsByPath.clear();
        resolvedIdPaths.clear();
    }
}
