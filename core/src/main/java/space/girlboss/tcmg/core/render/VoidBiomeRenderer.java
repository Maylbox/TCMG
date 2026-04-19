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
import space.girlboss.tcmg.api.content.FootprintDef;
import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * VoidBiomeRenderer with TileRenderer-matching LOD pipeline for "expanded rectangle".
 *
 * Key "seamless" changes:
 * - next-mode prewarm when entering per-tile (covers LOD2->LOD0 jump).
 * - no glGenerateMipmap on FBO textures (chunk + overview) to avoid driver stalls.
 * - uses outer-class bucket arrays safely (VoidGroundRenderer is non-static inner class).
 */
public final class VoidBiomeRenderer implements Disposable {

    private final int tileSize;

    // --- LOD0 batching buckets (reduces SpriteBatch flushes) ---
    private com.badlogic.gdx.utils.IntArray[] bucketVoid;
    private final com.badlogic.gdx.utils.IntArray bucketUsed = new com.badlogic.gdx.utils.IntArray(false, 128);
    private int bucketTileCount = -1;

    private void ensureBuckets(GameContext ctx) {
        int tileCount = ctx.tiles().size();
        if (tileCount <= 0) return;
        if (bucketVoid != null && bucketTileCount == tileCount) return;

        bucketTileCount = tileCount;
        bucketVoid = new com.badlogic.gdx.utils.IntArray[tileCount];
        for (int i = 0; i < tileCount; i++) {
            bucketVoid[i] = new com.badlogic.gdx.utils.IntArray(false, 256);
        }
    }

    // existing async/build caches (kept)
    private final ChunkedVoidCache voidCache;
    private final ChunkedVoidPlaceableCache voidPlaceableCache = new ChunkedVoidPlaceableCache(64);

    // ground renderer (rewritten)
    private final VoidGroundRenderer voidGround;

    public VoidBiomeRenderer(int tileSize) {
        this.tileSize = tileSize;
        this.voidCache = new ChunkedVoidCache(tileSize, 64, 3);
        this.voidGround = new VoidGroundRenderer(tileSize);
    }

    @Override
    public void dispose() {
        voidCache.dispose();
        voidPlaceableCache.dispose();
        voidGround.dispose();
    }

    public void processVoidBuilds(GameContext ctx, LocationDef def, long seed, int mapW, int mapH, float budgetMs) {
        voidCache.processBuildQueue(ctx, def, seed, mapW, mapH, budgetMs);
    }

    public void processVoidPlaceableBuilds(GameContext ctx, LocationDef def, long seed, int mapW, int mapH, float budgetMs) {
        voidPlaceableCache.processBuildQueue(ctx, def, seed, mapW, mapH, budgetMs);
    }

    /** Call BEFORE your main world batch.begin(). */
    public void prepVoidGround(GameContext ctx,
                               OrthographicCamera cam,
                               long seed,
                               LocationDef def,
                               int mapW,
                               int mapH) {
        if (def == null || def.voidBiome == null) return;
        voidGround.prep(ctx, cam, def, seed, mapW, mapH);
    }

    /** Safe to call during main batch rendering. */
    public void renderVoidGround(GameContext ctx,
                                 SpriteBatch batch,
                                 OrthographicCamera cam,
                                 long seed,
                                 LocationDef def,
                                 int mapW,
                                 int mapH) {
        if (def == null || def.voidBiome == null) return;

        float oldR = batch.getColor().r;
        float oldG = batch.getColor().g;
        float oldB = batch.getColor().b;
        float oldA = batch.getColor().a;

        batch.setColor(1f, 1f, 1f, 1f);
        batch.enableBlending();
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        voidGround.render(ctx, batch, cam, def, seed, mapW, mapH);

        batch.setColor(oldR, oldG, oldB, oldA);
    }

    public void forEachVoidPlaceableInView(GameContext ctx,
                                           OrthographicCamera cam,
                                           long seed,
                                           LocationDef def,
                                           int mapW,
                                           int mapH,
                                           int marginChunks,
                                           java.util.function.Consumer<VirtualVoidPlaceable> consumer) {

        if (def == null || def.voidBiome == null) return;

        float halfW = cam.viewportWidth * cam.zoom * 0.5f;
        float halfH = cam.viewportHeight * cam.zoom * 0.5f;

        float left = cam.position.x - halfW;
        float right = cam.position.x + halfW;
        float bottom = cam.position.y - halfH;
        float top = cam.position.y + halfH;

        int x0 = (int) Math.floor(left / tileSize) - 1;
        int x1 = (int) Math.floor(right / tileSize) + 1;
        int y0 = (int) Math.floor(bottom / tileSize) - 1;
        int y1 = (int) Math.floor(top / tileSize) + 1;

        final int chunkTiles = 64;
        final int chunkShift = Integer.numberOfTrailingZeros(chunkTiles);

        int cx0 = x0 >> chunkShift;
        int cx1 = x1 >> chunkShift;
        int cy0 = y0 >> chunkShift;
        int cy1 = y1 >> chunkShift;

        for (int cy = cy0 - marginChunks; cy <= cy1 + marginChunks; cy++) {
            for (int cx = cx0 - marginChunks; cx <= cx1 + marginChunks; cx++) {
                voidPlaceableCache.requestChunk(ctx, def, seed, mapW, mapH, cx, cy, true);
            }
        }

        for (int cy = cy0 - marginChunks; cy <= cy1 + marginChunks; cy++) {
            for (int cx = cx0 - marginChunks; cx <= cx1 + marginChunks; cx++) {
                List<VirtualVoidPlaceable> list = voidPlaceableCache.getChunkPlaceables(cx, cy);
                if (list == null || list.isEmpty()) continue;
                for (int i = 0; i < list.size(); i++) consumer.accept(list.get(i));
            }
        }
    }

    public static final class VirtualVoidPlaceable {
        public final ResourceId defId;
        public final int ax, ay;

        public VirtualVoidPlaceable(ResourceId defId, int ax, int ay) {
            this.defId = defId;
            this.ax = ax;
            this.ay = ay;
        }
    }

    // ======================================================================
    // Void ground renderer (TileRenderer-style LOD0/LOD1/LOD2) for expanded rect
    // ======================================================================

    private final class VoidGroundRenderer implements Disposable {

        private final int tileSize;

        private static final float LOD1_ENTER_ZOOM = 3.0f;   // per-tile -> chunk
        private static final float LOD1_EXIT_ZOOM  = 2.2f;   // chunk -> per-tile
        // chunk -> overview (kick in earlier)
        private static final float LOD2_ENTER_ZOOM = 3.5f;
        private static final float LOD2_EXIT_ZOOM  = 3.4f;   // hysteresis (must be < ENTER)

        private int lodMode = 0;

        private static final int CHUNK_TILES = 32;
        private static final int MAX_CACHED_CHUNKS = 128;

        private static final int OVERVIEW_TILES_PER_PIXEL = 4;

        private static final int VOID_PAD_TILES = 768;
        private static final int OVERVIEW_MAX_PX = 4096;

        private final SpriteBatch bakeBatch = new SpriteBatch();

        private final LinkedHashMap<Long, ChunkEntry> chunkLru =
            new LinkedHashMap<>(256, 0.75f, true);

        private boolean overviewDirty = true;
        private FrameBuffer overviewFbo;
        private TextureRegion overviewReg;
        private int overviewWpx, overviewHpx;

        private int lastMapW = -1, lastMapH = -1;
        private long lastSeed = Long.MIN_VALUE;
        private int lastPaletteHash = 0;

        // expanded rect bounds in tiles
        private int minTx, minTy, maxTx, maxTy;

        VoidGroundRenderer(int tileSize) {
            this.tileSize = tileSize;
        }

        void prep(GameContext ctx,
                  OrthographicCamera cam,
                  LocationDef def,
                  long seed,
                  int mapW,
                  int mapH) {

            int paletteHash = paletteHash(def);
            computeExpandedBounds(mapW, mapH);

            boolean changed =
                (mapW != lastMapW) ||
                    (mapH != lastMapH) ||
                    (seed != lastSeed) ||
                    (paletteHash != lastPaletteHash);

            if (changed) {
                lastMapW = mapW;
                lastMapH = mapH;
                lastSeed = seed;
                lastPaletteHash = paletteHash;
                invalidateAll();
                lodMode = 0;
            }

            float z = cam.zoom;

            int prev = lodMode;
            int next = computeNextLodMode(prev, z);

            // prewarm when entering per-tile (covers overview->per-tile jump)
            if (prev != 0 && next == 0) {
                int lodPerTile = ctx.worldSprites().lodForZoom(z);
                prewarmVisibleVoidTiles(ctx, cam, def, seed, mapW, mapH, lodPerTile);
            }

            lodMode = next;

            if (lodMode == 2) {
                ensureOverview(ctx, def, seed, mapW, mapH);
                return;
            }
            if (lodMode == 1) {
                bakeVisibleChunks(ctx, cam, def, seed, mapW, mapH);
            }
        }

        void render(GameContext ctx,
                    SpriteBatch batch,
                    OrthographicCamera cam,
                    LocationDef def,
                    long seed,
                    int mapW,
                    int mapH) {

            computeExpandedBounds(mapW, mapH);

            // If prep() wasn't called, compute a mode here too (safe fallback)
            lodMode = computeNextLodMode(lodMode, cam.zoom);

            if (lodMode == 2) {
                if (overviewReg == null) ensureOverview(ctx, def, seed, mapW, mapH);
                renderOverview(batch);
                return;
            }
            if (lodMode == 1) {
                renderBakedChunks(batch, cam);
                return;
            }

            renderPerTile(ctx, batch, cam, def, seed);
        }

        private void computeExpandedBounds(int mapW, int mapH) {
            minTx = -VOID_PAD_TILES;
            minTy = -VOID_PAD_TILES;
            maxTx = (mapW - 1) + VOID_PAD_TILES;
            maxTy = (mapH - 1) + VOID_PAD_TILES;
        }

        private static int paletteHash(LocationDef def) {
            if (def == null || def.voidBiome == null || def.voidBiome.groundPalette == null) return 0;
            int h = 1;
            for (var wt : def.voidBiome.groundPalette) {
                if (wt == null) continue;
                h = 31 * h + (wt.tile == null ? 0 : wt.tile.hashCode());
                h = 31 * h + Math.max(1, wt.weight);
            }
            return h;
        }

        // ------------------------------------------------------------
        // LOD0 (per-tile outside the map)
        // ------------------------------------------------------------

        private void renderPerTile(GameContext ctx,
                                   SpriteBatch batch,
                                   OrthographicCamera cam,
                                   LocationDef def,
                                   long seed) {

            final int lodNow = ctx.worldSprites().lodForZoom(cam.zoom);

            ensureBuckets(ctx);
            bucketUsed.clear();

            float halfW = cam.viewportWidth * cam.zoom * 0.5f;
            float halfH = cam.viewportHeight * cam.zoom * 0.5f;

            float left = cam.position.x - halfW;
            float right = cam.position.x + halfW;
            float bottom = cam.position.y - halfH;
            float top = cam.position.y + halfH;

            int x0 = (int) Math.floor(left / tileSize) - 1;
            int x1 = (int) Math.floor(right / tileSize) + 1;
            int y0 = (int) Math.floor(bottom / tileSize) - 1;
            int y1 = (int) Math.floor(top / tileSize) + 1;

            if (x0 < minTx) x0 = minTx;
            if (y0 < minTy) y0 = minTy;
            if (x1 > maxTx) x1 = maxTx;
            if (y1 > maxTy) y1 = maxTy;

            // bucket by tile index
            for (int ty = y0; ty <= y1; ty++) {
                for (int tx = x0; tx <= x1; tx++) {
                    int tileIndex = pickVoidGroundTileIndexStatic(ctx, def.voidBiome.groundPalette, seed, tx, ty);
                    if (tileIndex < 0 || tileIndex >= ctx.tiles().size()) tileIndex = 0;

                    if (bucketVoid[tileIndex].size == 0) bucketUsed.add(tileIndex);
                    bucketVoid[tileIndex].add(tx);
                    bucketVoid[tileIndex].add(ty);
                }
            }

            // draw grouped
            for (int i = 0; i < bucketUsed.size; i++) {
                int tileIndex = bucketUsed.get(i);
                var pts = bucketVoid[tileIndex];
                if (pts.size == 0) continue;

                TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(tileIndex), tileSize, 0, lodNow);
                for (int p = 0; p < pts.size; p += 2) {
                    int tx = pts.get(p);
                    int ty = pts.get(p + 1);
                    batch.draw(reg, tx * (float)tileSize, ty * (float)tileSize, tileSize, tileSize);
                }
            }

            for (int i = 0; i < bucketUsed.size; i++) {
                bucketVoid[bucketUsed.get(i)].clear();
            }
        }

        private void prewarmVisibleVoidTiles(GameContext ctx,
                                             OrthographicCamera cam,
                                             LocationDef def,
                                             long seed,
                                             int mapW,
                                             int mapH,
                                             int lodToWarm) {

            float halfW = cam.viewportWidth * cam.zoom * 0.5f;
            float halfH = cam.viewportHeight * cam.zoom * 0.5f;

            float left = cam.position.x - halfW;
            float right = cam.position.x + halfW;
            float bottom = cam.position.y - halfH;
            float top = cam.position.y + halfH;

            int x0 = (int)Math.floor(left / tileSize) - 2;
            int x1 = (int)Math.floor(right / tileSize) + 2;
            int y0 = (int)Math.floor(bottom / tileSize) - 2;
            int y1 = (int)Math.floor(top / tileSize) + 2;

            if (x0 < minTx) x0 = minTx;
            if (y0 < minTy) y0 = minTy;
            if (x1 > maxTx) x1 = maxTx;
            if (y1 > maxTy) y1 = maxTy;

            for (int ty = y0; ty <= y1; ty++) {
                for (int tx = x0; tx <= x1; tx++) {
                    int tileIndex = pickVoidGroundTileIndexStatic(ctx, def.voidBiome.groundPalette, seed, tx, ty);
                    if (tileIndex < 0 || tileIndex >= ctx.tiles().size()) tileIndex = 0;
                    ctx.worldSprites().tile(ctx.tiles().idOf(tileIndex), tileSize, 0, lodToWarm);
                }
            }
        }

        // ------------------------------------------------------------
        // LOD1 (chunk baking)
        // ------------------------------------------------------------

        private void bakeVisibleChunks(GameContext ctx,
                                       OrthographicCamera cam,
                                       LocationDef def,
                                       long seed,
                                       int mapW,
                                       int mapH) {

            float halfW = cam.viewportWidth * cam.zoom * 0.5f;
            float halfH = cam.viewportHeight * cam.zoom * 0.5f;

            float left = cam.position.x - halfW;
            float right = cam.position.x + halfW;
            float bottom = cam.position.y - halfH;
            float top = cam.position.y + halfH;

            int x0 = (int) Math.floor(left / tileSize) - 2;
            int x1 = (int) Math.floor(right / tileSize) + 2;
            int y0 = (int) Math.floor(bottom / tileSize) - 2;
            int y1 = (int) Math.floor(top / tileSize) + 2;

            if (x0 < minTx) x0 = minTx;
            if (y0 < minTy) y0 = minTy;
            if (x1 > maxTx) x1 = maxTx;
            if (y1 > maxTy) y1 = maxTy;

            int cx0 = Math.floorDiv(x0, CHUNK_TILES);
            int cy0 = Math.floorDiv(y0, CHUNK_TILES);
            int cx1 = Math.floorDiv(x1, CHUNK_TILES);
            int cy1 = Math.floorDiv(y1, CHUNK_TILES);

            for (int cy = cy0; cy <= cy1; cy++) {
                for (int cx = cx0; cx <= cx1; cx++) {
                    ChunkEntry e = getOrCreateChunk(cx, cy);
                    if (e.dirty) bakeChunk(ctx, def, seed, e);
                }
            }

            if (chunkLru.size() > MAX_CACHED_CHUNKS) {
                Iterator<Map.Entry<Long, ChunkEntry>> it = chunkLru.entrySet().iterator();
                while (chunkLru.size() > MAX_CACHED_CHUNKS && it.hasNext()) {
                    Map.Entry<Long, ChunkEntry> ev = it.next();
                    ev.getValue().dispose();
                    it.remove();
                }
            }
        }

        private void renderBakedChunks(SpriteBatch batch, OrthographicCamera cam) {
            float halfW = cam.viewportWidth * cam.zoom * 0.5f;
            float halfH = cam.viewportHeight * cam.zoom * 0.5f;

            float left = cam.position.x - halfW;
            float right = cam.position.x + halfW;
            float bottom = cam.position.y - halfH;
            float top = cam.position.y + halfH;

            int x0 = (int) Math.floor(left / tileSize) - 2;
            int x1 = (int) Math.floor(right / tileSize) + 2;
            int y0 = (int) Math.floor(bottom / tileSize) - 2;
            int y1 = (int) Math.floor(top / tileSize) + 2;

            if (x0 < minTx) x0 = minTx;
            if (y0 < minTy) y0 = minTy;
            if (x1 > maxTx) x1 = maxTx;
            if (y1 > maxTy) y1 = maxTy;

            int cx0 = Math.floorDiv(x0, CHUNK_TILES);
            int cy0 = Math.floorDiv(y0, CHUNK_TILES);
            int cx1 = Math.floorDiv(x1, CHUNK_TILES);
            int cy1 = Math.floorDiv(y1, CHUNK_TILES);

            float worldW = CHUNK_TILES * (float) tileSize;
            float worldH = CHUNK_TILES * (float) tileSize;

            for (int cy = cy0; cy <= cy1; cy++) {
                for (int cx = cx0; cx <= cx1; cx++) {
                    ChunkEntry e = chunkLru.get(pack(cx, cy));
                    if (e == null || e.reg == null) continue;

                    float worldX = cx * worldW;
                    float worldY = cy * worldH;
                    batch.draw(e.reg, worldX, worldY, worldW, worldH);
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

        private void bakeChunk(GameContext ctx,
                               LocationDef def,
                               long seed,
                               ChunkEntry e) {

            if (e.fbo == null) {
                e.fbo = new FrameBuffer(Pixmap.Format.RGBA8888, e.fboW, e.fboH, false);
                Texture tex = e.fbo.getColorBufferTexture();
                setupFboTexture(tex);
                e.reg = new TextureRegion(tex);
                e.reg.flip(false, true);
            }

            e.fbo.begin();
            Gdx.gl.glClearColor(0, 0, 0, 0);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

            bakeBatch.getProjectionMatrix().setToOrtho2D(0, 0, e.fboW, e.fboH);
            bakeBatch.begin();

            final int lodNow = ctx.worldSprites().lodForZoom(4f);

            int baseTx = e.cx * CHUNK_TILES;
            int baseTy = e.cy * CHUNK_TILES;

            for (int ty = baseTy; ty < baseTy + CHUNK_TILES; ty++) {
                for (int tx = baseTx; tx < baseTx + CHUNK_TILES; tx++) {
                    if (tx < minTx || ty < minTy || tx > maxTx || ty > maxTy) continue;

                    int tileIndex = pickVoidGroundTileIndexStatic(ctx, def.voidBiome.groundPalette, seed, tx, ty);
                    if (tileIndex < 0 || tileIndex >= ctx.tiles().size()) tileIndex = 0;

                    TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(tileIndex), tileSize, 0, lodNow);

                    float gx = (tx - baseTx) * (float) tileSize;
                    float gy = (ty - baseTy) * (float) tileSize;
                    bakeBatch.draw(reg, gx, gy, tileSize, tileSize);
                }
            }

            bakeBatch.end();
            e.fbo.end();

            e.dirty = false;
        }

        // ------------------------------------------------------------
        // LOD2 (overview)
        // ------------------------------------------------------------

        private void ensureOverview(GameContext ctx,
                                    LocationDef def,
                                    long seed,
                                    int mapW,
                                    int mapH) {

            if (!overviewDirty && overviewReg != null) return;

            int voidWtiles = (maxTx - minTx + 1);
            int voidHtiles = (maxTy - minTy + 1);

            int tpp = OVERVIEW_TILES_PER_PIXEL;
            int ow = Math.max(1, (voidWtiles + tpp - 1) / tpp);
            int oh = Math.max(1, (voidHtiles + tpp - 1) / tpp);

            while ((ow > OVERVIEW_MAX_PX || oh > OVERVIEW_MAX_PX) && tpp < 256) {
                tpp *= 2;
                ow = Math.max(1, (voidWtiles + tpp - 1) / tpp);
                oh = Math.max(1, (voidHtiles + tpp - 1) / tpp);
            }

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

            final int lodNow = ctx.worldSprites().lodForZoom(16f);

            for (int py = 0; py < overviewHpx; py++) {
                int ty0 = minTy + py * tpp;
                int ty = ty0 + (tpp / 2);
                if (ty > maxTy) ty = maxTy;

                for (int px = 0; px < overviewWpx; px++) {
                    int tx0 = minTx + px * tpp;
                    int tx = tx0 + (tpp / 2);
                    if (tx > maxTx) tx = maxTx;

                    int tileIndex = pickVoidGroundTileIndexStatic(ctx, def.voidBiome.groundPalette, seed, tx, ty);
                    if (tileIndex < 0 || tileIndex >= ctx.tiles().size()) tileIndex = 0;

                    TextureRegion reg = ctx.worldSprites().tile(ctx.tiles().idOf(tileIndex), tileSize, 0, lodNow);
                    bakeBatch.draw(reg, px, py, 1f, 1f);
                }
            }

            bakeBatch.end();
            overviewFbo.end();

            overviewDirty = false;
        }

        private void renderOverview(SpriteBatch batch) {
            if (overviewReg == null) return;

            float worldX = minTx * (float) tileSize;
            float worldY = minTy * (float) tileSize;

            float worldW = (maxTx - minTx + 1) * (float) tileSize;
            float worldH = (maxTy - minTy + 1) * (float) tileSize;

            batch.draw(overviewReg, worldX, worldY, worldW, worldH);
        }

        // ------------------------------------------------------------
        // invalidation / disposal
        // ------------------------------------------------------------

        void invalidateAll() {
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

        // ------------------------------------------------------------
        // helpers
        // ------------------------------------------------------------

        private static int computeNextLodMode(int current, float z) {
            return switch (current) {
                case 0 -> {
                    if (z >= LOD2_ENTER_ZOOM) yield 2;
                    if (z >= LOD1_ENTER_ZOOM) yield 1;
                    yield 0;
                }
                case 1 -> {
                    if (z >= LOD2_ENTER_ZOOM) yield 2;
                    if (z <= LOD1_EXIT_ZOOM) yield 0;
                    yield 1;
                }
                case 2 -> {
                    if (z <= LOD2_EXIT_ZOOM) yield (z >= LOD1_ENTER_ZOOM) ? 1 : 0;
                    yield 2;
                }
                default -> 0;
            };
        }

        private static void setupFboTexture(Texture tex) {
            tex.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
            tex.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        }

        private static long pack(int cx, int cy) {
            return (((long) cx) << 32) ^ (cy & 0xffffffffL);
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

    // ======================================================================
    // Existing deterministic helpers (kept as-is)
    // ======================================================================

    private static boolean inBounds(int x, int y, int w, int h) {
        return x >= 0 && y >= 0 && x < w && y < h;
    }

    private static boolean footprintTouchesRealWorld(int ax, int ay, FootprintDef fp, int mapW, int mapH) {
        for (int ly = 0; ly < fp.h; ly++) {
            for (int lx = 0; lx < fp.w; lx++) {
                if (!fp.filled(lx, ly)) continue;
                int tx = ax + fp.originX + lx;
                int ty = ay + fp.originY + ly;
                if (inBounds(tx, ty, mapW, mapH)) return true;
            }
        }
        return false;
    }

    private static boolean canStampVoidOnly(HashSet<Long> occ, int ax, int ay, FootprintDef fp) {
        for (int ly = 0; ly < fp.h; ly++) {
            for (int lx = 0; lx < fp.w; lx++) {
                if (!fp.filled(lx, ly)) continue;
                int tx = ax + fp.originX + lx;
                int ty = ay + fp.originY + ly;
                if (occ.contains(key(tx, ty))) return false;
            }
        }
        return true;
    }

    private static void stampVoidOnly(HashSet<Long> occ, int ax, int ay, FootprintDef fp) {
        for (int ly = 0; ly < fp.h; ly++) {
            for (int lx = 0; lx < fp.w; lx++) {
                if (!fp.filled(lx, ly)) continue;
                int tx = ax + fp.originX + lx;
                int ty = ay + fp.originY + ly;
                occ.add(key(tx, ty));
            }
        }
    }

    private static long key(int x, int y) {
        return (((long) x) << 32) ^ (y & 0xffffffffL);
    }

    private static int estimateMaxFootprintMargin(GameContext ctx, List<LocationDef.WeightedPlaceable> palette) {
        int max = 0;
        for (var wp : palette) {
            if (wp == null || wp.placeable == null || wp.placeable.isBlank()) continue;
            PlaceableDef pdef = ctx.registries().view(PlaceableDef.class).get(ResourceId.parse(wp.placeable));
            if (pdef == null || pdef.footprint == null) continue;
            max = Math.max(max, Math.max(pdef.footprint.w, pdef.footprint.h));
        }
        return Math.max(1, max + 1);
    }

    static double roll01Static(long seed, int x, int y, long salt) {
        return roll01(seed, x, y, salt);
    }

    static LocationDef.WeightedPlaceable pickWeightedStatic(List<LocationDef.WeightedPlaceable> items,
                                                            long seed, int x, int y, long salt) {
        return pickWeighted(items, seed, x, y, salt);
    }

    private static double roll01(long seed, int x, int y, long salt) {
        long h = mix(seed ^ salt ^ (x * 341873128712L) ^ (y * 132897987541L));
        return ((h >>> 11) * (1.0 / (1L << 53)));
    }

    private static long mix(long z) {
        z ^= (z >>> 33);
        z *= 0xff51afd7ed558ccdL;
        z ^= (z >>> 33);
        z *= 0xc4ceb9fe1a85ec53L;
        z ^= (z >>> 33);
        return z;
    }

    static int pickVoidGroundTileIndexStatic(GameContext ctx,
                                             List<LocationDef.WeightedTile> palette,
                                             long seed,
                                             int x, int y) {
        return pickVoidGroundTileIndex(ctx, palette, seed, x, y);
    }

    private static int pickVoidGroundTileIndex(GameContext ctx,
                                               List<LocationDef.WeightedTile> palette,
                                               long seed,
                                               int x, int y) {
        if (palette == null || palette.isEmpty()) return 0;

        int total = 0;
        for (var wt : palette) total += Math.max(1, wt.weight);

        int r = (int) (mix(seed ^ 0x13579BDF2468ACE0L ^ (x * 31L) ^ (y * 9973L)) & 0x7fffffff);
        int pick = r % total;

        for (var wt : palette) {
            pick -= Math.max(1, wt.weight);
            if (pick < 0) {
                int idx = ctx.tiles().indexOf(ResourceId.parse(wt.tile));
                return (idx >= 0) ? idx : 0;
            }
        }

        int idx = ctx.tiles().indexOf(ResourceId.parse(palette.get(palette.size() - 1).tile));
        return (idx >= 0) ? idx : 0;
    }

    private static LocationDef.WeightedPlaceable pickWeighted(List<LocationDef.WeightedPlaceable> items,
                                                              long seed, int x, int y, long salt) {
        if (items == null || items.isEmpty()) return null;

        int total = 0;
        for (var it : items) total += Math.max(1, it.weight);
        long r = mix(seed ^ salt ^ (x * 99991L) ^ (y * 271828L));
        int pick = (int) (Math.abs(r) % total);

        for (var it : items) {
            pick -= Math.max(1, it.weight);
            if (pick < 0) return it;
        }
        return items.get(items.size() - 1);
    }
}
