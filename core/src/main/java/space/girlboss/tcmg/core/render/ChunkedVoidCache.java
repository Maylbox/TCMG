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

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

public final class ChunkedVoidCache implements Disposable {

    private final int tileSize;
    private final int chunkTiles;
    private final int chunkShift;
    private final int maxLod;

    private TextureRegion[][] regionsByIndex;
    private int cachedTileCount = -1;

    private final Map<Long, Entry> chunks = new HashMap<>();

    private final ArrayDeque<Long> hiQueue = new ArrayDeque<>();
    private final ArrayDeque<Long> loQueue = new ArrayDeque<>();
    private final Map<Long, Boolean> queued = new HashMap<>();

    private final OrthographicCamera buildCam = new OrthographicCamera();
    private final SpriteBatch buildBatch = new SpriteBatch();

    public ChunkedVoidCache(int tileSize, int chunkTiles, int maxLod) {
        if (Integer.bitCount(chunkTiles) != 1) throw new IllegalArgumentException("chunkTiles must be power-of-two");
        this.tileSize = tileSize;
        this.chunkTiles = chunkTiles;
        this.chunkShift = Integer.numberOfTrailingZeros(chunkTiles);
        this.maxLod = maxLod;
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
                             LocationDef def,
                             long seed,
                             int mapW,
                             int mapH,
                             int cx,
                             int cy,
                             int lod,
                             boolean highPriority) {
        lod = clamp(lod, 0, maxLod);

        // If this chunk does NOT contain any out-of-bounds tiles, skip.
        // (Because void ground only matters outside map.)
        if (!chunkHasVoidTiles(cx, cy, mapW, mapH)) return;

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
                                   LocationDef def,
                                   long seed,
                                   int mapW,
                                   int mapH,
                                   int cx,
                                   int cy,
                                   int lod) {
        lod = clamp(lod, 0, maxLod);

        if (!chunkHasVoidTiles(cx, cy, mapW, mapH)) return null;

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

    public void processBuildQueue(GameContext ctx,
                                  LocationDef def,
                                  long seed,
                                  int mapW,
                                  int mapH,
                                  float budgetMs) {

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

            rebuildChunk(ctx, def, seed, mapW, mapH, cx, cy, lod, e);
            e.dirty = false;
        }
    }

    private TextureRegion[] regionsFor(GameContext ctx, int lod) {
        int tileCount = ctx.tiles().size();
        if (tileCount <= 0) return new TextureRegion[0];

        if (regionsByIndex == null || cachedTileCount != tileCount) {
            regionsByIndex = new TextureRegion[maxLod + 1][tileCount];
            cachedTileCount = tileCount;
        }

        TextureRegion[] arr = regionsByIndex[lod];
        if (arr[0] == null) {
            for (int i = 0; i < tileCount; i++) {
                arr[i] = ctx.worldSprites().tile(ctx.tiles().idOf(i), tileSize, 0, lod);
            }
        }
        return arr;
    }


    private void rebuildChunk(GameContext ctx,
                              LocationDef def,
                              long seed,
                              int mapW,
                              int mapH,
                              int cx,
                              int cy,
                              int lod,
                              Entry e) {

        if (def == null || def.voidBiome == null) return;

        // Build a cached lookup for tile regions (same idea you already added)
        final TextureRegion[] regions = regionsFor(ctx, lod);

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
        // Local in-bounds rectangle inside this chunk in LOCAL coords [0..chunkTiles)
        int in0x = clampInt(-startTx, 0, chunkTiles);
        int in0y = clampInt(-startTy, 0, chunkTiles);
        int in1x = clampInt(mapW - startTx, 0, chunkTiles);
        int in1y = clampInt(mapH - startTy, 0, chunkTiles);

// Draw OOB in up to 4 rectangles around the in-bounds rect.
// Top strip (above in-bounds)
        drawRectOob(ctx, def, seed, mapW, mapH, regions, lod,
            startTx, startTy,
            0, in1y, chunkTiles, chunkTiles);

// Bottom strip (below in-bounds)
        drawRectOob(ctx, def, seed, mapW, mapH, regions, lod,
            startTx, startTy,
            0, 0, chunkTiles, in0y);

// Left strip (left of in-bounds), only across in-bounds vertical span
        drawRectOob(ctx, def, seed, mapW, mapH, regions, lod,
            startTx, startTy,
            0, in0y, in0x, in1y);

// Right strip (right of in-bounds)
        drawRectOob(ctx, def, seed, mapW, mapH, regions, lod,
            startTx, startTy,
            in1x, in0y, chunkTiles, in1y);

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
    private static int clampInt(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
    private void drawRectOob(GameContext ctx,
                             LocationDef def,
                             long seed,
                             int mapW,
                             int mapH,
                             TextureRegion[] regions,
                             int lod,
                             int startTx,
                             int startTy,
                             int lx0,
                             int ly0,
                             int lx1,
                             int ly1) {

        if (lx1 <= lx0 || ly1 <= ly0) return;

        int tilePx = Math.max(1, tileSize >> lod);

        for (int ly = ly0; ly < ly1; ly++) {
            int ty = startTy + ly;
            float py = ly * tilePx;

            for (int lx = lx0; lx < lx1; lx++) {
                int tx = startTx + lx;

                // Safety: only draw if actually out-of-bounds
                if (tx >= 0 && ty >= 0 && tx < mapW && ty < mapH) continue;

                int groundIdx = VoidBiomeRenderer.pickVoidGroundTileIndexStatic(
                    ctx, def.voidBiome.groundPalette, seed, tx, ty
                );

                TextureRegion r = regions[groundIdx];

                float px = lx * tilePx;
                buildBatch.draw(r, px, py, tilePx, tilePx);
            }
        }
    }

    private void queueBuild(long key, boolean highPriority) {
        if (queued.putIfAbsent(key, Boolean.TRUE) != null) return;
        if (highPriority) hiQueue.addLast(key);
        else loQueue.addLast(key);
    }

    private boolean chunkHasVoidTiles(int cx, int cy, int mapW, int mapH) {
        int startTx = cx * chunkTiles;
        int startTy = cy * chunkTiles;
        int endTx = startTx + chunkTiles - 1;
        int endTy = startTy + chunkTiles - 1;

        // Entire chunk fully inside map => no void tiles
        if (startTx >= 0 && startTy >= 0 && endTx < mapW && endTy < mapH) return false;
        return true;
    }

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
