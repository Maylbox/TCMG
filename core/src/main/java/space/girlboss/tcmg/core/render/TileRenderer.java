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
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.world.TileGrid;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * TileRenderer with 3 LOD modes:
 * 0: per-tile
 * 1: baked 32x32 chunks (LRU)
 * 2: baked overview (1px per N tiles)
 *
 * Key changes for "seamless" transitions / no spikes:
 * - We compute NEXT lod mode before committing; if we're about to enter LOD0,
 *   we prewarm visible tile textures/regions (covers LOD2->LOD0 jumps).
 * - We DO NOT generate mipmaps for FBO textures on every bake (glGenerateMipmap stalls hard).
 *   Instead, use ClampToEdge + Linear min filter for chunk/overview textures.
 */
public final class TileRenderer implements Disposable {

    private final int tileSize;

    // zoom grows when you zoom OUT
    private static final float LOD1_ENTER_ZOOM = 3.0f;   // per-tile -> chunk
    private static final float LOD1_EXIT_ZOOM  = 2.2f;   // chunk -> per-tile
    // chunk -> overview (kick in earlier)
    private static final float LOD2_ENTER_ZOOM = 3.5f;
    private static final float LOD2_EXIT_ZOOM  = 3.4f;   // hysteresis (must be < ENTER)
    // 0 = per-tile, 1 = chunk, 2 = overview
    private int lodMode = 0;

    private static final int CHUNK_TILES = 32;
    private static final int MAX_CACHED_CHUNKS = 128;

    private static final int OVERVIEW_TILES_PER_PIXEL = 4;

    private final SpriteBatch bakeBatch = new SpriteBatch();

    private final LinkedHashMap<Long, ChunkEntry> chunkLru =
        new LinkedHashMap<>(256, 0.75f, true);

    private boolean overviewDirty = true;
    private FrameBuffer overviewFbo;
    private TextureRegion overviewReg;
    private int overviewWpx, overviewHpx;
    private int lastMapW = -1, lastMapH = -1;

    // --- LOD0 batching buckets (reduces SpriteBatch flushes) ---
    private com.badlogic.gdx.utils.IntArray[] bucketGround;
    private com.badlogic.gdx.utils.IntArray[] bucketObstacle;
    private final com.badlogic.gdx.utils.IntArray bucketUsed = new com.badlogic.gdx.utils.IntArray(false, 128);
    private int bucketTileCount = -1;

    private void ensureBuckets(GameContext ctx) {
        int tileCount = ctx.tiles().size();
        if (tileCount <= 0) return;
        if (bucketGround != null && bucketTileCount == tileCount) return;

        bucketTileCount = tileCount;
        bucketGround = new com.badlogic.gdx.utils.IntArray[tileCount];
        bucketObstacle = new com.badlogic.gdx.utils.IntArray[tileCount];
        for (int i = 0; i < tileCount; i++) {
            bucketGround[i] = new com.badlogic.gdx.utils.IntArray(false, 256);
            bucketObstacle[i] = new com.badlogic.gdx.utils.IntArray(false, 256);
        }
    }

    public TileRenderer(int tileSize) {
        this.tileSize = tileSize;
    }

    /** Call BEFORE your main batch.begin() each frame. */
    /** Call BEFORE your main batch.begin() each frame. */
    public void prep(GameContext ctx, OrthographicCamera cam, TileGrid map) {
        // hard invalidation if map size changed
        if (map.width != lastMapW || map.height != lastMapH) {
            lastMapW = map.width;
            lastMapH = map.height;
            invalidateAll();
            lodMode = 0;
        }

        final float z = cam.zoom;

        // ---- compute next mode first (so we can prewarm on LOD2->LOD0 jumps) ----
        int prevMode = lodMode;
        int nextMode = computeNextLodMode(prevMode, z);

        // If we are about to ENTER per-tile mode from chunk OR overview: prewarm.
        if (prevMode != 0 && nextMode == 0) {
            int lodPerTile = pickTileLodForZoom(ctx, z);
            prewarmVisibleTileSprites(ctx, cam, map, lodPerTile);
        }

        // commit the discrete mode
        lodMode = nextMode;

        // --- dominant prep ---
        if (lodMode == 2) {
            ensureOverview(ctx, map);
        } else if (lodMode == 1) {
            bakeVisibleChunks(ctx, cam, map); // passes zoom internally now
        }

        // --- extra prep during blend bands (ensures the "other side" is ready) ---
        LodBlend blend = computeBlend(z);
        if (blend.a != blend.b) {
            if ((blend.a == 0 && blend.b == 1) || (blend.a == 1 && blend.b == 0)) {
                bakeVisibleChunks(ctx, cam, map);
            } else if ((blend.a == 1 && blend.b == 2) || (blend.a == 2 && blend.b == 1)) {
                ensureOverview(ctx, map);
            }
        }
    }

    public void invalidateTile(int tx, int ty) {
        int cx = Math.floorDiv(tx, CHUNK_TILES);
        int cy = Math.floorDiv(ty, CHUNK_TILES);
        long key = pack(cx, cy);

        ChunkEntry e = chunkLru.get(key);
        if (e != null) e.dirty = true;

        overviewDirty = true;
    }

    public void invalidateAll() {
        for (ChunkEntry e : chunkLru.values()) e.dispose();
        chunkLru.clear();

        if (overviewFbo != null) {
            overviewFbo.dispose();
            overviewFbo = null;
            overviewReg = null;
        }
        overviewDirty = true;
    }

    @Override
    public void dispose() {
        invalidateAll();
        bakeBatch.dispose();
    }

    private void prewarmVisibleTileSprites(GameContext ctx, OrthographicCamera cam, TileGrid map, int lodToWarm) {
        float halfW = cam.viewportWidth * cam.zoom * 0.5f;
        float halfH = cam.viewportHeight * cam.zoom * 0.5f;

        float left   = cam.position.x - halfW;
        float right  = cam.position.x + halfW;
        float bottom = cam.position.y - halfH;
        float top    = cam.position.y + halfH;

        int x0 = (int)Math.floor(left / tileSize) - 2;
        int x1 = (int)Math.floor(right / tileSize) + 2;
        int y0 = (int)Math.floor(bottom / tileSize) - 2;
        int y1 = (int)Math.floor(top / tileSize) + 2;

        if (x0 < 0) x0 = 0;
        if (y0 < 0) y0 = 0;
        if (x1 >= map.width)  x1 = map.width  - 1;
        if (y1 >= map.height) y1 = map.height - 1;

        // Touch regions so any lazy load/upload happens before the transition frame.
        for (int ty = y0; ty <= y1; ty++) {
            for (int tx = x0; tx <= x1; tx++) {
                int g = map.ground(tx, ty);
                if (g >= 0) {
                    ResourceId gId = ctx.tiles().idOf(g);
                    ctx.worldSprites().tile(gId, tileSize, 0, lodToWarm);
                }
                int o = map.obstacle(tx, ty);
                if (o >= 0) {
                    ResourceId oId = ctx.tiles().idOf(o);
                    ctx.worldSprites().tile(oId, tileSize, 0, lodToWarm);
                }
            }
        }
    }
    private static void setupFboTexture(Texture tex) {
        tex.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
        tex.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
    }
    private int pickTileLodForZoom(GameContext ctx, float zoom) {
        // Never change LOD while zoomed IN (zoom < 1).
        // This keeps tiles perfectly stable / no popping while zooming in.
        if (zoom < 1f) return 0;

        float pxPerTile = tileSize / zoom;

        int lod;
        if (pxPerTile >= 12f) lod = 0;
        else if (pxPerTile >= 6f) lod = 1;
        else if (pxPerTile >= 3f) lod = 2;
        else if (pxPerTile >= 1.5f) lod = 3;
        else lod = 4; // request smaller than available -> will clamp

        int safeMax = ctx.worldSprites().maxLod();
        if (lod > safeMax) lod = safeMax;
        return lod;
    }
    public void render(GameContext ctx,
                       SpriteBatch batch,
                       OrthographicCamera cam,
                       TileGrid map,
                       float unusedLastZoom) {

        final float z = cam.zoom;
        LodBlend blend = computeBlend(z);

        if (overviewReg == null && (lodMode == 2 || blend.a == 2 || blend.b == 2)) {
            ensureOverview(ctx, map);
        }

        // Not blending -> original fast path
        if (blend.a == blend.b) {
            if (lodMode == 2) {
                renderOverview(batch, map);
                return;
            }
            if (lodMode == 1) {
                renderBakedChunks(batch, cam, map);
                return;
            }
            renderPerTile(ctx, batch, cam, map);
            return;
        }

        // Blending -> draw A and B with alpha weights
        final float aA = 1f - blend.t;
        final float aB = blend.t;

        // Save current batch color
        final float r = batch.getColor().r;
        final float g = batch.getColor().g;
        final float b = batch.getColor().b;
        final float a = batch.getColor().a;

        // Draw A
        batch.setColor(r, g, b, a * aA);
        renderMode(ctx, batch, cam, map, blend.a);

        // Draw B
        batch.setColor(r, g, b, a * aB);
        renderMode(ctx, batch, cam, map, blend.b);

        // Restore
        batch.setColor(r, g, b, a);
    }
    private void renderMode(GameContext ctx, SpriteBatch batch, OrthographicCamera cam, TileGrid map, int mode) {
        if (mode == 2) {
            if (overviewReg == null) ensureOverview(ctx, map);
            renderOverview(batch, map);
            return;
        }
        if (mode == 1) {
            renderBakedChunks(batch, cam, map);
            return;
        }
        renderPerTile(ctx, batch, cam, map);
    }
    // ------------------------------------------------------------
    // LOD0 (per-tile)
    // ------------------------------------------------------------

    private void renderPerTile(GameContext ctx, SpriteBatch batch, OrthographicCamera cam, TileGrid map) {
        final int lodNow = pickTileLodForZoom(ctx, cam.zoom);

        ensureBuckets(ctx);
        bucketUsed.clear();

        float halfW = cam.viewportWidth * cam.zoom * 0.5f;
        float halfH = cam.viewportHeight * cam.zoom * 0.5f;

        float left   = cam.position.x - halfW;
        float right  = cam.position.x + halfW;
        float bottom = cam.position.y - halfH;
        float top    = cam.position.y + halfH;

        int x0 = (int)Math.floor(left / tileSize) - 1;
        int x1 = (int)Math.floor(right / tileSize) + 1;
        int y0 = (int)Math.floor(bottom / tileSize) - 1;
        int y1 = (int)Math.floor(top / tileSize) + 1;

        if (x0 < 0) x0 = 0;
        if (y0 < 0) y0 = 0;
        if (x1 >= map.width)  x1 = map.width  - 1;
        if (y1 >= map.height) y1 = map.height - 1;

        // 1) collect into buckets
        for (int ty = y0; ty <= y1; ty++) {
            for (int tx = x0; tx <= x1; tx++) {

                int g = map.ground(tx, ty);
                if (g >= 0) {
                    if (bucketGround[g].size == 0) bucketUsed.add(g);
                    bucketGround[g].add(tx);
                    bucketGround[g].add(ty);
                }

                int o = map.obstacle(tx, ty);
                if (o >= 0) {
                    if (bucketObstacle[o].size == 0) bucketUsed.add(o);
                    bucketObstacle[o].add(tx);
                    bucketObstacle[o].add(ty);
                }
            }
        }

        // 2) draw ground
        for (int i = 0; i < bucketUsed.size; i++) {
            int tileIndex = bucketUsed.get(i);
            var pts = bucketGround[tileIndex];
            if (pts.size == 0) continue;

            TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(tileIndex), tileSize, 0, lodNow);
            for (int p = 0; p < pts.size; p += 2) {
                int tx = pts.get(p);
                int ty = pts.get(p + 1);
                batch.draw(reg, tx * (float)tileSize, ty * (float)tileSize, tileSize, tileSize);
            }
        }

        // 3) draw obstacles
        for (int i = 0; i < bucketUsed.size; i++) {
            int tileIndex = bucketUsed.get(i);
            var pts = bucketObstacle[tileIndex];
            if (pts.size == 0) continue;

            TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(tileIndex), tileSize, 0, lodNow);
            for (int p = 0; p < pts.size; p += 2) {
                int tx = pts.get(p);
                int ty = pts.get(p + 1);
                batch.draw(reg, tx * (float)tileSize, ty * (float)tileSize, tileSize, tileSize);
            }
        }

        // 4) clear touched buckets
        for (int i = 0; i < bucketUsed.size; i++) {
            int tileIndex = bucketUsed.get(i);
            bucketGround[tileIndex].clear();
            bucketObstacle[tileIndex].clear();
        }
    }

    // ------------------------------------------------------------
    // LOD1 (chunk baking)
    // ------------------------------------------------------------

    private void bakeVisibleChunks(GameContext ctx, OrthographicCamera cam, TileGrid map) {
        final float zoom = cam.zoom;

        float halfW = cam.viewportWidth * zoom * 0.5f;
        float halfH = cam.viewportHeight * zoom * 0.5f;

        float left   = cam.position.x - halfW;
        float right  = cam.position.x + halfW;
        float bottom = cam.position.y - halfH;
        float top    = cam.position.y + halfH;

        int x0 = (int)Math.floor(left / tileSize) - 2;
        int x1 = (int)Math.floor(right / tileSize) + 2;
        int y0 = (int)Math.floor(bottom / tileSize) - 2;
        int y1 = (int)Math.floor(top / tileSize) + 2;

        if (x0 < 0) x0 = 0;
        if (y0 < 0) y0 = 0;
        if (x1 >= map.width)  x1 = map.width  - 1;
        if (y1 >= map.height) y1 = map.height - 1;

        int cx0 = Math.floorDiv(x0, CHUNK_TILES);
        int cy0 = Math.floorDiv(y0, CHUNK_TILES);
        int cx1 = Math.floorDiv(x1, CHUNK_TILES);
        int cy1 = Math.floorDiv(y1, CHUNK_TILES);

        for (int cy = cy0; cy <= cy1; cy++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                ChunkEntry e = getOrCreateChunk(cx, cy);
                if (e.dirty) bakeChunk(ctx, map, e, zoom);
            }
        }

        // LRU eviction
        if (chunkLru.size() > MAX_CACHED_CHUNKS) {
            Iterator<Map.Entry<Long, ChunkEntry>> it = chunkLru.entrySet().iterator();
            while (chunkLru.size() > MAX_CACHED_CHUNKS && it.hasNext()) {
                Map.Entry<Long, ChunkEntry> ev = it.next();
                ev.getValue().dispose();
                it.remove();
            }
        }
    }

    private void renderBakedChunks(SpriteBatch batch, OrthographicCamera cam, TileGrid map) {
        float halfW = cam.viewportWidth * cam.zoom * 0.5f;
        float halfH = cam.viewportHeight * cam.zoom * 0.5f;

        float left   = cam.position.x - halfW;
        float right  = cam.position.x + halfW;
        float bottom = cam.position.y - halfH;
        float top    = cam.position.y + halfH;

        int x0 = (int)Math.floor(left / tileSize) - 2;
        int x1 = (int)Math.floor(right / tileSize) + 2;
        int y0 = (int)Math.floor(bottom / tileSize) - 2;
        int y1 = (int)Math.floor(top / tileSize) + 2;

        if (x0 < 0) x0 = 0;
        if (y0 < 0) y0 = 0;
        if (x1 >= map.width)  x1 = map.width  - 1;
        if (y1 >= map.height) y1 = map.height - 1;

        int cx0 = Math.floorDiv(x0, CHUNK_TILES);
        int cy0 = Math.floorDiv(y0, CHUNK_TILES);
        int cx1 = Math.floorDiv(x1, CHUNK_TILES);
        int cy1 = Math.floorDiv(y1, CHUNK_TILES);

        for (int cy = cy0; cy <= cy1; cy++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                ChunkEntry e = chunkLru.get(pack(cx, cy));
                if (e == null || e.reg == null) continue;

                float worldX = cx * (float)CHUNK_TILES * tileSize;
                float worldY = cy * (float)CHUNK_TILES * tileSize;

                batch.draw(e.reg, worldX, worldY,
                    CHUNK_TILES * (float)tileSize, CHUNK_TILES * (float)tileSize
                );
            }
        }
    }

    private ChunkEntry getOrCreateChunk(int cx, int cy) {
        long key = pack(cx, cy);
        ChunkEntry e = chunkLru.get(key);
        if (e != null) return e;

        e = new ChunkEntry(cx, cy, CHUNK_TILES * tileSize, CHUNK_TILES * tileSize);
        chunkLru.put(key, e);
        return e;
    }
    private static boolean isCleanZoom(float z) {
        // clean if z is near an integer (zooming OUT) OR 1/z is near an integer (zooming IN)
        float zi = Math.round(z);
        if (Math.abs(z - zi) <= 0.03f) return true;

        float inv = 1f / Math.max(0.000001f, z);
        float invi = Math.round(inv);
        return Math.abs(inv - invi) <= 0.03f;
    }
    private void bakeChunk(GameContext ctx, TileGrid map, ChunkEntry e, float zoom) {
        if (e.fbo == null) {
            e.fbo = new FrameBuffer(Pixmap.Format.RGBA8888, e.fboW, e.fboH, false);
            Texture tex = e.fbo.getColorBufferTexture();
            // Nearest always (no washout, ever)
            setupFboTexture(tex);

            e.reg = new TextureRegion(tex);
            e.reg.flip(false, true);
        }

        e.fbo.begin();
        Gdx.gl.glClearColor(0, 0, 0, 0);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        bakeBatch.getProjectionMatrix().setToOrtho2D(0, 0, e.fboW, e.fboH);
        bakeBatch.begin();

        // IMPORTANT: bake from the correct tile LOD for THIS zoom,
        // so we aren’t crushing 16px down to 2–5px.
        final int lodNow = pickTileLodForZoom(ctx, zoom);

        int tx0 = e.cx * CHUNK_TILES;
        int ty0 = e.cy * CHUNK_TILES;

        int tx1 = Math.min(map.width,  tx0 + CHUNK_TILES);
        int ty1 = Math.min(map.height, ty0 + CHUNK_TILES);

        for (int ty = ty0; ty < ty1; ty++) {
            for (int tx = tx0; tx < tx1; tx++) {
                float gx = (tx - tx0) * tileSize;
                float gy = (ty - ty0) * tileSize;

                int g = map.ground(tx, ty);
                if (g >= 0) {
                    TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(g), tileSize, 0, lodNow);
                    bakeBatch.draw(reg, gx, gy, tileSize, tileSize);
                }

                int o = map.obstacle(tx, ty);
                if (o >= 0) {
                    TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(o), tileSize, 0, lodNow);
                    bakeBatch.draw(reg, gx, gy, tileSize, tileSize);
                }
            }
        }

        bakeBatch.end();
        e.fbo.end();

        e.dirty = false;
    }

    // ------------------------------------------------------------
    // LOD2 (overview)
    // ------------------------------------------------------------

    private void ensureOverview(GameContext ctx, TileGrid map) {
        if (!overviewDirty && overviewReg != null) return;

        int ow = Math.max(1, (map.width  + OVERVIEW_TILES_PER_PIXEL - 1) / OVERVIEW_TILES_PER_PIXEL);
        int oh = Math.max(1, (map.height + OVERVIEW_TILES_PER_PIXEL - 1) / OVERVIEW_TILES_PER_PIXEL);

        if (overviewFbo == null || ow != overviewWpx || oh != overviewHpx) {
            if (overviewFbo != null) overviewFbo.dispose();

            overviewWpx = ow;
            overviewHpx = oh;

            overviewFbo = new FrameBuffer(Pixmap.Format.RGBA8888, overviewWpx, overviewHpx, false);
            Texture tex = overviewFbo.getColorBufferTexture();
            setupFboTexture(tex);

            overviewReg = new TextureRegion(tex);
            overviewReg.flip(false, true);
        }

        overviewFbo.begin();
        Gdx.gl.glClearColor(0, 0, 0, 0);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        bakeBatch.getProjectionMatrix().setToOrtho2D(0, 0, overviewWpx, overviewHpx);
        bakeBatch.begin();

        final int lodNow = ctx.worldSprites().maxLod();

        for (int py = 0; py < overviewHpx; py++) {
            int ty0 = py * OVERVIEW_TILES_PER_PIXEL;
            int ty = Math.min(map.height - 1, ty0 + OVERVIEW_TILES_PER_PIXEL / 2);

            for (int px = 0; px < overviewWpx; px++) {
                int tx0 = px * OVERVIEW_TILES_PER_PIXEL;
                int tx = Math.min(map.width - 1, tx0 + OVERVIEW_TILES_PER_PIXEL / 2);

                int g = map.ground(tx, ty);
                if (g >= 0) {
                    TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(g), tileSize, 0, lodNow);
                    bakeBatch.draw(reg, px, py, 1f, 1f);
                }

                int o = map.obstacle(tx, ty);
                if (o >= 0) {
                    TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(o), tileSize, 0, lodNow);
                    bakeBatch.draw(reg, px, py, 1f, 1f);
                }
            }
        }

        bakeBatch.end();
        overviewFbo.end();

        overviewDirty = false;
    }

    private void renderOverview(SpriteBatch batch, TileGrid map) {
        if (overviewReg == null) return;
        float worldW = map.width * (float)tileSize;
        float worldH = map.height * (float)tileSize;
        batch.draw(overviewReg, 0f, 0f, worldW, worldH);
    }

    // ------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------
// Transition bands (use your hysteresis ranges)
    private static float saturate(float v) { return Math.max(0f, Math.min(1f, v)); }
    private static float invLerp(float a, float b, float v) { return (v - a) / (b - a); }

    /**
     * Returns:
     *  - modeA, modeB, and t where t=0 => full A, t=1 => full B
     *  - modeB == modeA when not in a blend band
     */
    private static final class LodBlend {
        int a, b;
        float t;
        LodBlend(int a, int b, float t) { this.a=a; this.b=b; this.t=t; }
    }

    private static LodBlend computeBlend(float z) {
        if (z < 1f) return new LodBlend(0, 0, 0f);

        final boolean clean = isCleanZoom(z);
        if (!clean) {
            if (z >= LOD2_ENTER_ZOOM) return new LodBlend(2, 2, 0f);
            return new LodBlend(1, 1, 0f);
        }

        // Blend 0 -> 1 while zooming out (2.2 .. 3.0)
        if (z > LOD1_EXIT_ZOOM && z < LOD1_ENTER_ZOOM) {
            float t = saturate(invLerp(LOD1_EXIT_ZOOM, LOD1_ENTER_ZOOM, z));
            return new LodBlend(0, 1, t);
        }

        // Blend 1 -> 2 while zooming out (6.0 .. 7.0)
        if (z > LOD2_EXIT_ZOOM && z < LOD2_ENTER_ZOOM) {
            float t = saturate(invLerp(LOD2_EXIT_ZOOM, LOD2_ENTER_ZOOM, z));
            return new LodBlend(1, 2, t);
        }

        int m;
        if (z >= LOD2_ENTER_ZOOM) m = 2;
        else if (z >= LOD1_ENTER_ZOOM) m = 1;
        else m = 0;
        return new LodBlend(m, m, 0f);
    }
    private static int computeNextLodMode(int current, float z) {
        if (z < 1f) return 0;

        final boolean clean = isCleanZoom(z);

        return switch (current) {
            case 0 -> {
                if (!clean) {
                    if (z >= LOD2_ENTER_ZOOM) yield 2;
                    yield 1;
                }
                if (z >= LOD2_ENTER_ZOOM) yield 2;
                if (z >= LOD1_ENTER_ZOOM) yield 1;
                yield 0;
            }
            case 1 -> {
                if (z >= LOD2_ENTER_ZOOM) yield 2;
                if (z <= LOD1_EXIT_ZOOM && clean) yield 0;
                yield 1;
            }
            case 2 -> {
                if (z <= LOD2_EXIT_ZOOM) {
                    if (z >= LOD1_ENTER_ZOOM) yield 1;
                    yield clean ? 0 : 1;
                }
                yield 2;
            }
            default -> 0;
        };
    }
    private static long pack(int cx, int cy) {
        return (((long)cx) << 32) ^ (cy & 0xffffffffL);
    }

    private static final class ChunkEntry implements Disposable {
        final int cx, cy;
        final int fboW, fboH;
        boolean dirty = true;
        FrameBuffer fbo;
        TextureRegion reg;

        ChunkEntry(int cx, int cy, int fboW, int fboH) {
            this.cx = cx;
            this.cy = cy;
            this.fboW = fboW;
            this.fboH = fboH;
        }

        @Override
        public void dispose() {
            if (fbo != null) {
                fbo.dispose();
                fbo = null;
                reg = null;
            }
        }
    }
}
