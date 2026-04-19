package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import space.girlboss.tcmg.api.content.SpriteDef;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.HashMap;
import java.util.Map;

public final class WorldSpriteCache implements AutoCloseable {

    private static final int MAX_LOD = 3; // 0..3

    // internalPath -> textures[lod]
    private final Map<String, Texture[]> texturesByPathLod = new HashMap<>();

    // regions cache: includes lod in key
    private final Map<String, TextureRegion[]> regionsByKey = new HashMap<>();

    /* ------------------------------------------------------------ */
    /* LOD selection                                                 */
    /* ------------------------------------------------------------ */

    /** Larger zoom = more zoomed-out in libGDX -> use higher lod. */
    public int lodForZoom(float zoom) {
        if (zoom <= 1.0f) return 0;
        if (zoom <= 2.0f) return 1;
        if (zoom <= 4.0f) return 2;
        return 3;
    }

    private static int clampLod(int lod) {
        if (lod < 0) return 0;
        if (lod > MAX_LOD) return MAX_LOD;
        return lod;
    }

    /* ------------------------------------------------------------ */
    /* Public API: tiles                                             */
    /* ------------------------------------------------------------ */

    public TextureRegion tile(ResourceId id, int tileSizePx, int variantIndex, int lod) {
        // lod kept for API compatibility, but we no longer build separate per-lod sheets.
        lod = clampLod(lod);

        final int fw = Math.max(1, tileSizePx);
        final int fh = Math.max(1, tileSizePx);

        // NOTE: key no longer depends on lod internally (see sheetLod)
        TextureRegion[] frames = sheetLod(id, "tile", fw, fh, lod, false /*alphaAware*/);
        if (frames.length == 0) throw new IllegalStateException("No frames for tile " + id);

        int idx = Math.floorMod(variantIndex, frames.length);
        return frames[idx];
    }

    /** Convenience (lod picked elsewhere) */
    public TextureRegion tile(ResourceId id, int tileSizePx, int variantIndex) {
        return tile(id, tileSizePx, variantIndex, 0);
    }

    /* ------------------------------------------------------------ */
    /* Public API: sprites (placeables etc.)                         */
    /* ------------------------------------------------------------ */

    public TextureRegion sprite(SpriteDef def, int frameIndex, int lod) {
        if (def == null) throw new IllegalArgumentException("def null");
        lod = clampLod(lod);

        // Single-image sprite
        if (def.frameW <= 0 || def.frameH <= 0) {
            String path = spritePath(def.texture);
            return fullRegionLod(path, lod, true /*alphaAware*/);
        }

        // Keep original frame size; rely on GPU mipmaps for zoomed-out minification.
        int fw = Math.max(1, def.frameW);
        int fh = Math.max(1, def.frameH);

        TextureRegion[] frames = sheetLod(def.texture, "sprite", fw, fh, lod, true /*alphaAware*/);
        if (frames.length == 0) throw new IllegalStateException("No frames for sprite " + def.texture);

        int usedFrames = def.frames <= 0 ? frames.length : Math.min(def.frames, frames.length);
        int idx = Math.floorMod(frameIndex, usedFrames);
        return frames[idx];
    }

    public TextureRegion sprite(SpriteDef def, int frameIndex) {
        return sprite(def, frameIndex, 0);
    }

    /* ------------------------------------------------------------ */
    /* Core: sheet splitting per-LOD                                */
    /* ------------------------------------------------------------ */

    private TextureRegion[] sheetLod(ResourceId id,
                                     String folder,
                                     int frameW,
                                     int frameH,
                                     int lod,
                                     boolean alphaAware) {

        lod = clampLod(lod);

        int s = 1 << lod;
        int fwL = Math.max(1, frameW / s);
        int fhL = Math.max(1, frameH / s);

        String key = folder + "|" + id + "|" + frameW + "x" + frameH + "|lod=" + lod;
        TextureRegion[] cached = regionsByKey.get(key);
        if (cached != null) return cached;

        String path = "textures/" + id.namespace + "/" + folder + "/" + id.path + ".png";
        Texture tex = textureByPathLod(path, lod, alphaAware);

        int cols = tex.getWidth() / fwL;
        int rows = tex.getHeight() / fhL;

        TextureRegion[] out = new TextureRegion[cols * rows];
        int k = 0;
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                out[k++] = new TextureRegion(tex, x * fwL, y * fhL, fwL, fhL);
            }
        }

        regionsByKey.put(key, out);
        return out;
    }

    private TextureRegion fullRegionLod(String internalPath, int lod, boolean alphaAware) {
        lod = clampLod(lod);

        // IMPORTANT: key no longer includes lod
        String key = "full|" + internalPath + "|lod=" + lod;
        TextureRegion[] cached = regionsByKey.get(key);
        if (cached != null) return cached[0];

        Texture tex = textureByPathLod(internalPath, lod, alphaAware);
        TextureRegion r = new TextureRegion(tex);

        regionsByKey.put(key, new TextureRegion[]{ r });
        return r;
    }

    private static String spritePath(ResourceId id) {
        return "textures/" + id.namespace + "/sprite/" + id.path + ".png";
    }

    /* ------------------------------------------------------------ */
    /* Texture loading: build LOD chain (alpha-aware optional)        */
    /* ------------------------------------------------------------ */

    private Texture textureByPathLod(String internalPath, int lod, boolean alphaAware) {
        lod = clampLod(lod);

        Texture[] arr = texturesByPathLod.get(internalPath);
        if (arr == null) {
            arr = buildLodChain(internalPath, alphaAware);
            texturesByPathLod.put(internalPath, arr);
        }

        Texture t = arr[lod];
        if (t == null) throw new IllegalStateException("Missing texture for " + internalPath);
        return t;
    }
    public int maxLod() { return MAX_LOD; }
    private Texture[] buildLodChain(String internalPath, boolean alphaAware) {
        FileHandle fh = Gdx.files.internal(internalPath);
        if (!fh.exists()) throw new IllegalArgumentException("Missing texture: " + internalPath);

        Pixmap pm = new Pixmap(fh);

        Texture[] out = new Texture[MAX_LOD + 1];

        // lod 0 = original
        out[0] = new Texture(pm);
        out[0].setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
        out[0].setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);

        Pixmap cur = pm;

        for (int lod = 1; lod <= MAX_LOD; lod++) {
            Pixmap next = alphaAware ? downscale2xAlphaAware(cur) : downscale2xBox(cur);

            out[lod] = new Texture(next);
            out[lod].setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
            out[lod].setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);

            // dispose intermediate pixmaps (but not the original until the end)
            if (cur != pm) cur.dispose();
            cur = next;
        }

        // dispose remaining pixmaps
        if (cur != pm) cur.dispose();
        pm.dispose();

        return out;
    }

    /* ------------------------------------------------------------ */
    /* Downscale helpers                                              */
    /* ------------------------------------------------------------ */

    // Opaque-friendly box average (good for tiles)
    private static Pixmap downscale2xBox(Pixmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int nw = Math.max(1, w / 2), nh = Math.max(1, h / 2);

        Pixmap dst = new Pixmap(nw, nh, src.getFormat());

        for (int y = 0; y < nh; y++) {
            for (int x = 0; x < nw; x++) {
                int c1 = src.getPixel(x * 2,     y * 2);
                int c2 = src.getPixel(x * 2 + 1, y * 2);
                int c3 = src.getPixel(x * 2,     y * 2 + 1);
                int c4 = src.getPixel(x * 2 + 1, y * 2 + 1);
                dst.drawPixel(x, y, avgBox(c1, c2, c3, c4));
            }
        }
        return dst;
    }

    private static int avgBox(int a, int b, int c, int d) {
        int r = ((a >>> 24) & 0xff) + ((b >>> 24) & 0xff) + ((c >>> 24) & 0xff) + ((d >>> 24) & 0xff);
        int g = ((a >>> 16) & 0xff) + ((b >>> 16) & 0xff) + ((c >>> 16) & 0xff) + ((d >>> 16) & 0xff);
        int bl = ((a >>> 8) & 0xff) + ((b >>> 8) & 0xff) + ((c >>> 8) & 0xff) + ((d >>> 8) & 0xff);
        int al = (a & 0xff) + (b & 0xff) + (c & 0xff) + (d & 0xff);

        return ((r >> 2) << 24) | ((g >> 2) << 16) | ((bl >> 2) << 8) | (al >> 2);
    }

    // Sprite-friendly alpha-aware downscale (skips fully transparent pixels)
    private static Pixmap downscale2xAlphaAware(Pixmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int nw = Math.max(1, w / 2), nh = Math.max(1, h / 2);

        Pixmap dst = new Pixmap(nw, nh, src.getFormat());

        for (int y = 0; y < nh; y++) {
            for (int x = 0; x < nw; x++) {
                int c1 = src.getPixel(x * 2,     y * 2);
                int c2 = src.getPixel(x * 2 + 1, y * 2);
                int c3 = src.getPixel(x * 2,     y * 2 + 1);
                int c4 = src.getPixel(x * 2 + 1, y * 2 + 1);
                dst.drawPixel(x, y, avgAlphaAware(c1, c2, c3, c4));
            }
        }
        return dst;
    }

    private static int avgAlphaAware(int a, int b, int c, int d) {
        int[] cs = {a, b, c, d};

        int sumR = 0, sumG = 0, sumB = 0;
        int sumW = 0;
        int outA = 0;

        for (int px : cs) {
            int r  = (px >>> 24) & 0xff;
            int g  = (px >>> 16) & 0xff;
            int bl = (px >>> 8) & 0xff;
            int al = (px) & 0xff;

            outA = Math.max(outA, al);  // cutout sprites -> keeps coverage

            if (al == 0) continue;      // skip fully transparent
            int w = al;                 // weight by alpha
            sumR += r * w;
            sumG += g * w;
            sumB += bl * w;
            sumW += w;
        }

        if (sumW == 0) return 0; // fully transparent

        int r = sumR / sumW;
        int g = sumG / sumW;
        int bl = sumB / sumW;

        return (r << 24) | (g << 16) | (bl << 8) | (outA);
    }

    /* ------------------------------------------------------------ */
    /* Cleanup                                                       */
    /* ------------------------------------------------------------ */

    @Override
    public void close() {
        java.util.HashSet<Texture> disposed = new java.util.HashSet<>();

        for (Texture[] arr : texturesByPathLod.values()) {
            if (arr == null) continue;
            for (Texture t : arr) {
                if (t != null && disposed.add(t)) t.dispose();
            }
        }

        texturesByPathLod.clear();
        regionsByKey.clear();
    }
}
