package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.world.TileGrid;

public final class ChunkedTileRenderer {

    private final int tileSize;
    private final int chunkTiles;
    private final int chunkShift;
    private final ChunkedTileCache cache;
    private int activeLod = -1;
    private boolean transitioning = false;
    private int wantLod = -1;
    private float wantReady = 1f;
    private float prevZoom = Float.NaN;
    public boolean isTransitioning() { return transitioning; }
    public float transitionReady() { return wantReady; }
    public int activeLod() { return activeLod; }
    public int wantLod() { return wantLod; }

    // remembers last rendered zoom (for zoom-direction decisions if you want it here too)
    private float lastZoom = Float.NaN;

    public ChunkedTileRenderer(int tileSize, int chunkTiles, ChunkedTileCache cache) {
        if (Integer.bitCount(chunkTiles) != 1) {
            throw new IllegalArgumentException("chunkTiles must be power-of-two");
        }
        this.tileSize = tileSize;
        this.chunkTiles = chunkTiles;
        this.chunkShift = Integer.numberOfTrailingZeros(chunkTiles);
        this.cache = cache;
    }

    /**
     * Queue chunk builds for the visible region (plus margin) for:
     * - lodNow (HIGH priority)
     * - lodNext (LOW priority)
     *
     * This does NOT draw anything; it only queues work for processBuildQueue().
     */
    public void prewarmForZoom(GameContext ctx,
                               OrthographicCamera cam,
                               TileGrid map,
                               float targetZoom,
                               int lodNow,
                               int lodTarget) {

        // compute view bounds as if zoom == targetZoom
        float halfW = cam.viewportWidth * targetZoom * 0.5f;
        float halfH = cam.viewportHeight * targetZoom * 0.5f;

        float left = cam.position.x - halfW;
        float right = cam.position.x + halfW;
        float bottom = cam.position.y - halfH;
        float top = cam.position.y + halfH;

        int x0 = (int) Math.floor(left / tileSize) - 1;
        int x1 = (int) Math.floor(right / tileSize) + 1;
        int y0 = (int) Math.floor(bottom / tileSize) - 1;
        int y1 = (int) Math.floor(top / tileSize) + 1;

        int cx0 = x0 >> chunkShift;
        int cx1 = x1 >> chunkShift;
        int cy0 = y0 >> chunkShift;
        int cy1 = y1 >> chunkShift;

        int margin = 2;

        for (int cy = cy0 - margin; cy <= cy1 + margin; cy++) {
            for (int cx = cx0 - margin; cx <= cx1 + margin; cx++) {

                boolean inCore = (cx >= cx0 && cx <= cx1 && cy >= cy0 && cy <= cy1);

                // current lod: core high, ring low
                cache.requestChunk(ctx, map, cx, cy, lodNow, inCore);

                // target lod: always low (optional)
                if (lodTarget != lodNow) {
                    cache.requestChunk(ctx, map, cx, cy, lodTarget, false);
                }
            }
        }
    }

    private float readyRatioForView(GameContext ctx, OrthographicCamera cam, TileGrid map, int lod, int margin) {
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

        int cx0 = x0 >> chunkShift;
        int cx1 = x1 >> chunkShift;
        int cy0 = y0 >> chunkShift;
        int cy1 = y1 >> chunkShift;

        int total = 0;
        int ready = 0;

        for (int cy = cy0 - margin; cy <= cy1 + margin; cy++) {
            for (int cx = cx0 - margin; cx <= cx1 + margin; cx++) {
                int startTx = cx * chunkTiles;
                int startTy = cy * chunkTiles;

                if (startTx >= map.width || startTy >= map.height) continue;
                if (startTx + chunkTiles <= 0 || startTy + chunkTiles <= 0) continue;

                total++;
                if (cache.getChunkTextureIfReady(cx, cy, lod) != null) ready++;
            }
        }

        if (total == 0) return 1f;
        return (float)ready / (float)total;
    }


    /**
         * Draw chunked tiles for current lod.
         * Assumes you have been calling cache.processBuildQueue() each frame.
         */
    public void render(GameContext ctx, SpriteBatch batch, OrthographicCamera cam, TileGrid map) {

        int lodWant = ctx.worldSprites().lodForZoom(cam.zoom);
        if (activeLod < 0) activeLod = lodWant;

        // Prewarm BOTH: keep active smooth + build want in background
        prewarmForZoom(ctx, cam, map, cam.zoom, activeLod, lodWant);

        // transition state BEFORE switching
        wantLod = lodWant;

        boolean zoomingOut = !Float.isNaN(prevZoom) && cam.zoom > prevZoom;
        prevZoom = cam.zoom;

        wantLod = lodWant;

        if (activeLod < 0) activeLod = lodWant;

        if (lodWant != activeLod) {

            if (zoomingOut && lodWant > activeLod) {
                // IMPORTANT: zooming out -> switch immediately to coarser LOD
                // Otherwise you'd try to fill a gigantic view with detailed chunks and hitch.
                activeLod = lodWant;
                transitioning = false;
                wantReady = 1f;
            } else {
                // zooming in -> keep old LOD until new is mostly ready
                wantReady = readyRatioForView(ctx, cam, map, lodWant, 2);
                transitioning = true;

                if (wantReady >= 0.85f) {
                    activeLod = lodWant;
                    transitioning = false;
                    wantReady = 1f;
                }
            }

        } else {
            transitioning = false;
            wantReady = 1f;
        }


        int lodNow = activeLod;

        // ---- draw only (NO extra request loops!) ----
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

        int cx0 = x0 >> chunkShift;
        int cx1 = x1 >> chunkShift;
        int cy0 = y0 >> chunkShift;
        int cy1 = y1 >> chunkShift;

        float chunkWorldSize = chunkTiles * tileSize;

        for (int cy = cy0; cy <= cy1; cy++) {
            for (int cx = cx0; cx <= cx1; cx++) {

                int startTx = cx * chunkTiles;
                int startTy = cy * chunkTiles;

                if (startTx >= map.width || startTy >= map.height) continue;
                if (startTx + chunkTiles <= 0 || startTy + chunkTiles <= 0) continue;

                Texture chunkTex = cache.getChunkTextureBestReady(cx, cy, lodNow);
                if (chunkTex == null) continue;

                float gx = startTx * tileSize;
                float gy = startTy * tileSize;

                batch.draw(
                    chunkTex,
                    gx, gy,
                    chunkWorldSize, chunkWorldSize,
                    0, 0,
                    chunkTex.getWidth(), chunkTex.getHeight(),
                    false, true
                );
            }
        }

        lastZoom = cam.zoom;
    }

}
