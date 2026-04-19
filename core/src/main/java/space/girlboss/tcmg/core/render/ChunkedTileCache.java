package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.TimeUtils;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.world.TileGrid;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public final class ChunkedTileCache implements Disposable {

    private final int tileSize;
    private final int chunkTiles;
    private final int chunkShift;
    private final int maxLod;

    private final Map<Long, ChunkEntry> chunks = new HashMap<>();

    private final ArrayDeque<Long> hiQueue = new ArrayDeque<>();
    private final ArrayDeque<Long> loQueue = new ArrayDeque<>();
    private final Map<Long, Boolean> queued = new HashMap<>();

    private final OrthographicCamera buildCam = new OrthographicCamera();
    private final SpriteBatch buildBatch = new SpriteBatch();

    public ChunkedTileCache(int tileSize, int chunkTiles, int maxLod) {
        if (Integer.bitCount(chunkTiles) != 1) throw new IllegalArgumentException("chunkTiles must be power-of-two");
        this.tileSize = tileSize;
        this.chunkTiles = chunkTiles;
        this.chunkShift = Integer.numberOfTrailingZeros(chunkTiles);
        this.maxLod = maxLod;
    }

    public void requestChunk(GameContext ctx, TileGrid map, int cx, int cy, int lod, boolean highPriority) {
        lod = clamp(lod, 0, maxLod);

        int startTx = cx * chunkTiles;
        int startTy = cy * chunkTiles;
        if (startTx >= map.width || startTy >= map.height) return;
        if (startTx + chunkTiles <= 0 || startTy + chunkTiles <= 0) return;

        long key = packKey(cx, cy, lod);
        ChunkEntry e = chunks.get(key);

        if (e == null) {
            e = new ChunkEntry();
            chunks.put(key, e);
            e.dirty = true;
        }
        if (e.dirty) queueBuild(key, highPriority);
    }

    public void invalidateTile(int tx, int ty) {
        int cx = tx >> chunkShift;
        int cy = ty >> chunkShift;

        for (int lod = 0; lod <= maxLod; lod++) {
            long key = packKey(cx, cy, lod);
            ChunkEntry e = chunks.get(key);
            if (e != null) {
                e.dirty = true;
                queueBuild(key, true); // treat invalidations as high priority
            }
        }
    }
    public Texture getChunkTextureIfReady(int cx, int cy, int lod) {
        lod = clamp(lod, 0, maxLod);
        long key = packKey(cx, cy, lod);
        ChunkEntry e = chunks.get(key);
        if (e == null || e.dirty || e.fbo == null) return null;
        return e.fbo.getColorBufferTexture();
    }
    public Texture getChunkTextureBestReady(int cx, int cy, int lod) {
        lod = clamp(lod, 0, maxLod);
        for (int l = lod; l <= maxLod; l++) {
            Texture t = getChunkTextureIfReady(cx, cy, l);
            if (t != null) return t;
        }
        return null;
    }

    public Texture getChunkTextureOrRequest(GameContext ctx, TileGrid map, int cx, int cy, int lod, boolean hi) {
        requestChunk(ctx, map, cx, cy, lod, hi);
        return getChunkTextureIfReady(cx, cy, lod);
    }

    public void processBuildQueue(GameContext ctx, TileGrid map, float budgetMs) {
        long start = com.badlogic.gdx.utils.TimeUtils.nanoTime();
        long budgetNs = (long)(budgetMs * 1_000_000L);

        while (com.badlogic.gdx.utils.TimeUtils.nanoTime() - start < budgetNs) {
            Long keyObj = !hiQueue.isEmpty() ? hiQueue.pollFirst()
                : !loQueue.isEmpty() ? loQueue.pollFirst()
                : null;

            if (keyObj == null) break;

            long key = keyObj;
            queued.remove(key);

            ChunkEntry e = chunks.get(key);
            if (e == null || !e.dirty) continue;
            int lod = unpackLod(key);
            e.ensureFbo(this, lod);
            rebuildChunk(ctx, map, unpackCx(key), unpackCy(key), lod, e);
            e.dirty = false;
        }
    }

    private void queueBuild(long key, boolean highPriority) {
        if (queued.putIfAbsent(key, Boolean.TRUE) != null) return;
        if (highPriority) hiQueue.addLast(key);
        else loQueue.addLast(key);
    }

    public void pruneAroundChunks(int keepCx0, int keepCx1, int keepCy0, int keepCy1) {
        var it = chunks.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            long k = en.getKey();
            int cx = unpackCx(k);
            int cy = unpackCy(k);

            if (cx < keepCx0 || cx > keepCx1 || cy < keepCy0 || cy > keepCy1) {
                en.getValue().dispose();
                it.remove();

                queued.remove(k);
                hiQueue.remove(k);
                loQueue.remove(k);
            }
        }
    }

    public void pruneOutside(int minCx, int minCy, int maxCx, int maxCy, int lod) {
        lod = clamp(lod, 0, maxLod);

        Iterator<Map.Entry<Long, ChunkEntry>> it = chunks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, ChunkEntry> en = it.next();
            long k = en.getKey();
            if (unpackLod(k) != lod) continue;

            int cx = unpackCx(k);
            int cy = unpackCy(k);

            if (cx < minCx || cx > maxCx || cy < minCy || cy > maxCy) {
                en.getValue().dispose();
                it.remove();
            }
        }
    }

    private FrameBuffer createFboForLod(int lod) {
        int tilePx = Math.max(1, tileSize >> lod);
        int w = chunkTiles * tilePx;
        int h = chunkTiles * tilePx;

        FrameBuffer fbo = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
        Texture t = fbo.getColorBufferTexture();
        t.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        t.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);

        // initialize to transparent once
        fbo.begin();
        com.badlogic.gdx.Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        com.badlogic.gdx.Gdx.gl.glClear(com.badlogic.gdx.graphics.GL20.GL_COLOR_BUFFER_BIT);
        fbo.end();

        return fbo;
    }

    private void rebuildChunk(GameContext ctx, TileGrid map, int cx, int cy, int lod, ChunkEntry e) {
        int tilePx = Math.max(1, tileSize >> lod);
        int startTx = cx * chunkTiles;
        int startTy = cy * chunkTiles;

        e.fbo.begin();

        com.badlogic.gdx.Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        com.badlogic.gdx.Gdx.gl.glClear(com.badlogic.gdx.graphics.GL20.GL_COLOR_BUFFER_BIT);

        buildCam.setToOrtho(false, e.fbo.getWidth(), e.fbo.getHeight());
        buildCam.update();
        buildBatch.setProjectionMatrix(buildCam.combined);

        buildBatch.begin();

        for (int ly = 0; ly < chunkTiles; ly++) {
            int ty = startTy + ly;
            if (ty < 0 || ty >= map.height) continue;

            for (int lx = 0; lx < chunkTiles; lx++) {
                int tx = startTx + lx;
                if (tx < 0 || tx >= map.width) continue;

                float px = lx * tilePx;
                float py = ly * tilePx;

                int g = map.ground(tx, ty);
                if (g >= 0) {
                    ResourceId gId = ctx.tiles().idOf(g);
                    var gReg = ctx.worldSprites().tile(gId, tileSize, 0, lod);
                    buildBatch.draw(gReg, px, py, tilePx, tilePx);
                }

                int o = map.obstacle(tx, ty);
                if (o >= 0) {
                    ResourceId oId = ctx.tiles().idOf(o);
                    var oReg = ctx.worldSprites().tile(oId, tileSize, 0, lod);
                    buildBatch.draw(oReg, px, py, tilePx, tilePx);
                }
            }
        }

        buildBatch.end();
        e.fbo.end();
    }
    public void clear() {
        for (ChunkEntry e : chunks.values()) {
            e.dispose();
        }
        chunks.clear();

        hiQueue.clear();
        loQueue.clear();
        queued.clear();
    }

    @Override
    public void dispose() {
        clear();
        buildBatch.dispose();
    }

    /* ----------------------------- packing helpers ----------------------------- */

    // key layout: [ lod:8 ][ cy:28 signed ][ cx:28 signed ] -> 64 bits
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

    private static final class ChunkEntry {
        FrameBuffer fbo;       // nullable
        boolean dirty = true;

        void ensureFbo(ChunkedTileCache self, int lod) {
            if (fbo == null) fbo = self.createFboForLod(lod);
        }

        void dispose() {
            if (fbo != null) fbo.dispose();
            fbo = null;
        }
    }
}
