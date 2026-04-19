package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.TimeUtils;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ChunkedProceduralTileCache implements Disposable {

    private final int tileSize;
    private final int chunkTiles;
    private final int chunkShift;
    private final int maxLod;

    // cached tile regions: [lod][tileIndex]
    private TextureRegion[][] regionsByIndex;
    private int cachedTileCount = -1;

    private final Map<Long, Entry> chunks = new HashMap<>();

    private final ArrayDeque<Long> hiQueue = new ArrayDeque<>();
    private final ArrayDeque<Long> loQueue = new ArrayDeque<>();
    private final Map<Long, Boolean> queued = new HashMap<>();

    private final OrthographicCamera buildCam = new OrthographicCamera();
    private final SpriteBatch buildBatch = new SpriteBatch();

    // compiled palette (tile indices + weights)
    private CompiledPalette compiled;

    public ChunkedProceduralTileCache(int tileSize, int chunkTiles, int maxLod) {
        if (Integer.bitCount(chunkTiles) != 1) throw new IllegalArgumentException("chunkTiles must be power-of-two");
        this.tileSize = tileSize;
        this.chunkTiles = chunkTiles;
        this.chunkShift = Integer.numberOfTrailingZeros(chunkTiles);
        this.maxLod = maxLod;
    }

    public int chunkTiles() { return chunkTiles; }
    public int chunkShift() { return chunkShift; }

    public void setPalette(GameContext ctx, List<LocationDef.WeightedTile> palette) {
        this.compiled = compilePalette(ctx, palette);
        // palette change invalidates all
        clear();
    }
    public Texture getChunkTextureIfReady(int cx, int cy, int lod) {
        if (compiled == null) return null;

        lod = clamp(lod, 0, maxLod);

        long key = packKey(cx, cy, lod);
        Entry e = chunks.get(key);
        if (e == null || e.dirty) return null;

        return e.fbo.getColorBufferTexture();
    }

    public void clear() {
        for (Entry e : chunks.values()) e.dispose();
        chunks.clear();
        hiQueue.clear();
        loQueue.clear();
        queued.clear();
        regionsByIndex = null;
        cachedTileCount = -1;
    }

    @Override
    public void dispose() {
        clear();
        buildBatch.dispose();
    }

    public void requestChunk(GameContext ctx,
                             long seed,
                             int cx,
                             int cy,
                             int lod,
                             boolean highPriority) {
        if (compiled == null) return;

        lod = clamp(lod, 0, maxLod);

        long key = packKey(cx, cy, lod);
        Entry e = chunks.get(key);
        if (e == null) {
            e = new Entry(createFboForLod(lod));
            chunks.put(key, e);
            e.dirty = true;
        }
        if (e.dirty) queueBuild(key, highPriority);
    }

    public Texture getChunkTexture(GameContext ctx,
                                   long seed,
                                   int cx,
                                   int cy,
                                   int lod) {
        if (compiled == null) return null;

        lod = clamp(lod, 0, maxLod);

        long key = packKey(cx, cy, lod);
        Entry e = chunks.get(key);

        if (e == null) {
            e = new Entry(createFboForLod(lod));
            chunks.put(key, e);
            e.dirty = true;
            queueBuild(key, true);
        } else if (e.dirty) {
            queueBuild(key, true);
        }
        return e.fbo.getColorBufferTexture();
    }

    public void processBuildQueue(GameContext ctx, long seed, float budgetMs) {
        if (compiled == null) return;

        long start = TimeUtils.nanoTime();
        long budgetNs = (long) (budgetMs * 1_000_000L);

        while (TimeUtils.nanoTime() - start < budgetNs) {
            Long keyObj = !hiQueue.isEmpty() ? hiQueue.pollFirst()
                : !loQueue.isEmpty() ? loQueue.pollFirst()
                : null;

            if (keyObj == null) break;

            long key = keyObj;
            queued.remove(key);

            Entry e = chunks.get(key);
            if (e == null || !e.dirty) continue;

            int cx = unpackCx(key);
            int cy = unpackCy(key);
            int lod = unpackLod(key);

            rebuildChunk(ctx, seed, cx, cy, lod, e);
            e.dirty = false;
        }
    }
    public void pruneAroundChunks(int keepCx0, int keepCx1, int keepCy0, int keepCy1) {
        if (chunks.isEmpty()) return;

        // Iterate and remove anything outside keep rectangle (in chunk coords).
        // NOTE: must also remove from build queues + queued-set to avoid building disposed entries.
        var it = chunks.entrySet().iterator();
        while (it.hasNext()) {
            var kv = it.next();
            long key = kv.getKey();

            int cx = unpackCx(key);
            int cy = unpackCy(key);

            if (cx < keepCx0 || cx > keepCx1 || cy < keepCy0 || cy > keepCy1) {
                Entry e = kv.getValue();
                if (e != null) e.dispose();

                it.remove();

                // scrub from queued tracking
                queued.remove(key);

                // scrub from queues (linear scan; fine because queue size is usually small)
                hiQueue.remove(key);
                loQueue.remove(key);
            }
        }
    }

    /* ------------------ internals ------------------ */

    private TextureRegion[] regionsFor(GameContext ctx, int lod) {
        int tileCount = ctx.tiles().size();
        if (tileCount <= 0) return new TextureRegion[0];

        if (regionsByIndex == null || cachedTileCount != tileCount) {
            regionsByIndex = new TextureRegion[maxLod + 1][tileCount];
            cachedTileCount = tileCount;
        }

        TextureRegion[] arr = regionsByIndex[lod];

        // Build once per lod if not initialized
        if (arr[0] == null) {
            for (int i = 0; i < tileCount; i++) {
                arr[i] = ctx.worldSprites().tile(ctx.tiles().idOf(i), tileSize, 0, lod);
            }
        }

        return arr;
    }


    private void rebuildChunk(GameContext ctx,
                              long seed,
                              int cx,
                              int cy,
                              int lod,
                              Entry e) {

        final TextureRegion[] regions = regionsFor(ctx, lod);
        if (regions.length == 0) return;

        int tilePx = Math.max(1, tileSize >> lod);

        int startTx = cx * chunkTiles;
        int startTy = cy * chunkTiles;

        e.fbo.begin();
        Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        buildCam.setToOrtho(false, e.fbo.getWidth(), e.fbo.getHeight());
        buildCam.update();
        buildBatch.setProjectionMatrix(buildCam.combined);

        buildBatch.begin();
        buildBatch.disableBlending();

        for (int ly = 0; ly < chunkTiles; ly++) {
            int ty = startTy + ly;
            float py = ly * tilePx;

            for (int lx = 0; lx < chunkTiles; lx++) {
                int tx = startTx + lx;
                float px = lx * tilePx;

                int baseTx = tx << lod;
                int baseTy = ty << lod;
                int tileIndex = pickFromCompiled(compiled, seed, baseTx, baseTy);

                if (tileIndex < 0 || tileIndex >= regions.length) continue;

                buildBatch.draw(regions[tileIndex], px, py, tilePx, tilePx);
            }
        }

        buildBatch.enableBlending();
        buildBatch.end();
        e.fbo.end();
    }

    private FrameBuffer createFboForLod(int lod) {
        int tilePx = Math.max(1, tileSize >> lod);
        int w = chunkTiles * tilePx;
        int h = chunkTiles * tilePx;

        FrameBuffer fbo = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
        Texture t = fbo.getColorBufferTexture();
        t.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        t.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);

        fbo.begin();
        Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        fbo.end();

        return fbo;
    }

    private void queueBuild(long key, boolean highPriority) {
        if (queued.putIfAbsent(key, Boolean.TRUE) != null) return;
        if (highPriority) hiQueue.addLast(key);
        else loQueue.addLast(key);
    }

    /* ------------------ palette + hashing ------------------ */

    private static final class CompiledPalette {
        final int[] tileIndices;
        final int[] weights;
        final int total;

        CompiledPalette(int[] tileIndices, int[] weights, int total) {
            this.tileIndices = tileIndices;
            this.weights = weights;
            this.total = total;
        }
    }

    private static CompiledPalette compilePalette(GameContext ctx, List<LocationDef.WeightedTile> palette) {
        if (palette == null || palette.isEmpty()) throw new IllegalStateException("[Space] Missing background.groundPalette");

        int n = palette.size();
        int[] idx = new int[n];
        int[] w = new int[n];

        int total = 0;
        for (int i = 0; i < n; i++) {
            LocationDef.WeightedTile wt = palette.get(i);
            if (wt == null || wt.tile == null || wt.tile.isBlank()) {
                idx[i] = 0;
                w[i] = 1;
            } else {
                ResourceId id = ResourceId.parse(wt.tile);
                int tileIndex = ctx.tiles().indexOf(id);
                if (tileIndex < 0) tileIndex = 0;
                idx[i] = tileIndex;
                w[i] = Math.max(1, wt.weight);
            }
            total += w[i];
        }
        total = Math.max(1, total);
        return new CompiledPalette(idx, w, total);
    }

    private static int pickFromCompiled(CompiledPalette p, long seed, int tx, int ty) {
        // same coordinate-mix family as your other procedural stuff
        long h = mix(seed ^ 0x51ED270B3A9C1E55L ^ (tx * 341873128712L) ^ (ty * 132897987541L));
        int pick = (int) Math.floorMod(h, p.total);

        for (int i = 0; i < p.weights.length; i++) {
            pick -= p.weights[i];
            if (pick < 0) return p.tileIndices[i];
        }
        return p.tileIndices[p.tileIndices.length - 1];
    }

    private static long mix(long z) {
        z ^= (z >>> 33);
        z *= 0xff51afd7ed558ccdL;
        z ^= (z >>> 33);
        z *= 0xc4ceb9fe1a85ec53L;
        z ^= (z >>> 33);
        return z;
    }

    /* ------------------ packing helpers (same as yours) ------------------ */

    // key layout: [ lod:8 ][ cy:28 signed ][ cx:28 signed ]
    private static long packKey(int cx, int cy, int lod) {
        long x = (cx & 0x0FFFFFFFL);
        long y = (cy & 0x0FFFFFFFL) << 28;
        long l = ((long) (lod & 0xFF)) << 56;
        return l | y | x;
    }

    private static int unpackCx(long key) {
        int v = (int) (key & 0x0FFFFFFFL);
        if ((v & 0x08000000) != 0) v |= 0xF0000000;
        return v;
    }

    private static int unpackCy(long key) {
        int v = (int) ((key >>> 28) & 0x0FFFFFFFL);
        if ((v & 0x08000000) != 0) v |= 0xF0000000;
        return v;
    }

    private static int unpackLod(long key) {
        return (int) ((key >>> 56) & 0xFF);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static final class Entry {
        final FrameBuffer fbo;
        boolean dirty = true;

        Entry(FrameBuffer fbo) { this.fbo = fbo; }

        void dispose() { fbo.dispose(); }
    }
}
