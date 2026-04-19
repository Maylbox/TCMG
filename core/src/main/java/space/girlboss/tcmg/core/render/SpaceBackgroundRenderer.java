package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.game.def.SolarMapDef;

import java.util.List;

public final class SpaceBackgroundRenderer {

    private final int tileSize;
    private final ChunkedProceduralTileCache cache;

    public SpaceBackgroundRenderer(int tileSize) {
        this.tileSize = tileSize;
        this.cache = new ChunkedProceduralTileCache(tileSize, 64, 3);
    }

    public void dispose() {
        cache.dispose();
    }

    public void setPalette(GameContext ctx, List<LocationDef.WeightedTile> palette) {
        cache.setPalette(ctx, palette);
    }

    public void processBuilds(GameContext ctx, long seed, float budgetMs) {
        cache.processBuildQueue(ctx, seed, budgetMs);
    }

    public void render(GameContext ctx,
                       SpriteBatch batch,
                       OrthographicCamera cam,
                       long seed,
                       double originPxX,
                       double originPxY) {

        final int lodNow = ctx.worldSprites().lodForZoom(cam.zoom);
        final int effectiveTileSize = tileSize << lodNow;

        float halfW = cam.viewportWidth * cam.zoom * 0.5f;
        float halfH = cam.viewportHeight * cam.zoom * 0.5f;

        // LOCAL view rect (float)
        float leftL   = cam.position.x - halfW;
        float rightL  = cam.position.x + halfW;
        float bottomL = cam.position.y - halfH;
        float topL    = cam.position.y + halfH;

        // ABS view rect (double) for deterministic procedural sampling
        double leftA   = originPxX + (double)leftL;
        double rightA  = originPxX + (double)rightL;
        double bottomA = originPxY + (double)bottomL;
        double topA    = originPxY + (double)topL;

        // ABS tile coords in LOD space
        int x0 = (int) Math.floor(leftA  / (double)effectiveTileSize) - 1;
        int x1 = (int) Math.floor(rightA / (double)effectiveTileSize) + 1;
        int y0 = (int) Math.floor(bottomA / (double)effectiveTileSize) - 1;
        int y1 = (int) Math.floor(topA    / (double)effectiveTileSize) + 1;

        final int chunkTiles = cache.chunkTiles();
        final int chunkShift = cache.chunkShift();

        int cx0 = x0 >> chunkShift;
        int cx1 = x1 >> chunkShift;
        int cy0 = y0 >> chunkShift;
        int cy1 = y1 >> chunkShift;

        int margin = 2;
        for (int cy = cy0 - margin; cy <= cy1 + margin; cy++) {
            for (int cx = cx0 - margin; cx <= cx1 + margin; cx++) {
                cache.requestChunk(ctx, seed, cx, cy, lodNow, true);
            }
        }

        float chunkWorldSize = chunkTiles * (float)effectiveTileSize;

        // Draw in LOCAL space, but using ABS chunk coords for cache keys & content
        for (int cy = cy0; cy <= cy1; cy++) {
            for (int cx = cx0; cx <= cx1; cx++) {

                int absStartTx = cx * chunkTiles;
                int absStartTy = cy * chunkTiles;

                // local = absPx - originPx
                float gx = (float)((double)absStartTx * (double)effectiveTileSize - originPxX);
                float gy = (float)((double)absStartTy * (double)effectiveTileSize - originPxY);

                drawChunkFallback(ctx, batch, seed, cx, cy, lodNow, gx, gy, chunkWorldSize);
            }
        }
    }

    private void drawChunkFallback(GameContext ctx,
                                   SpriteBatch batch,
                                   long seed,
                                   int cx, int cy, int lod,
                                   float gx, float gy,
                                   float sizeWorld) {

        // 1) if the requested LOD chunk is ready, draw it
        Texture tex = cache.getChunkTextureIfReady(cx, cy, lod);
        if (tex != null) {
            batch.draw(
                tex,
                gx, gy,
                sizeWorld, sizeWorld,
                0, 0,
                tex.getWidth(), tex.getHeight(),
                false, true
            );
            return;
        }

        // 2) otherwise fallback to lower LOD by drawing its 2x2 children
        if (lod <= 0) {
            return; // nothing else we can do
        }

        int childLod = lod - 1;

        // One parent chunk at lod covers the area of 2x2 chunks at lod-1
        int childCx0 = cx << 1;
        int childCy0 = cy << 1;

        float half = sizeWorld * 0.5f;

        // IMPORTANT: ensure those child chunks are requested (low prio is fine)
        cache.requestChunk(ctx, seed, childCx0 + 0, childCy0 + 0, childLod, false);
        cache.requestChunk(ctx, seed, childCx0 + 1, childCy0 + 0, childLod, false);
        cache.requestChunk(ctx, seed, childCx0 + 0, childCy0 + 1, childLod, false);
        cache.requestChunk(ctx, seed, childCx0 + 1, childCy0 + 1, childLod, false);

        // Draw 2x2 children covering the same world quad
        drawChunkFallback(ctx, batch, seed, childCx0 + 0, childCy0 + 0, childLod, gx,         gy,         half);
        drawChunkFallback(ctx, batch, seed, childCx0 + 1, childCy0 + 0, childLod, gx + half,  gy,         half);
        drawChunkFallback(ctx, batch, seed, childCx0 + 0, childCy0 + 1, childLod, gx,         gy + half,  half);
        drawChunkFallback(ctx, batch, seed, childCx0 + 1, childCy0 + 1, childLod, gx + half,  gy + half,  half);
    }

    public void prune(GameContext ctx,
                      OrthographicCamera cam,
                      int keepMarginChunks,
                      double originPxX,
                      double originPxY) {

        final int lodNow = ctx.worldSprites().lodForZoom(cam.zoom);
        final int effectiveTileSize = tileSize << lodNow;

        final int chunkShift = cache.chunkShift();

        float halfW = cam.viewportWidth * cam.zoom * 0.5f;
        float halfH = cam.viewportHeight * cam.zoom * 0.5f;

        float leftL   = cam.position.x - halfW;
        float rightL  = cam.position.x + halfW;
        float bottomL = cam.position.y - halfH;
        float topL    = cam.position.y + halfH;

        double leftA   = originPxX + (double)leftL;
        double rightA  = originPxX + (double)rightL;
        double bottomA = originPxY + (double)bottomL;
        double topA    = originPxY + (double)topL;

        int x0 = (int) Math.floor(leftA  / (double)effectiveTileSize) - 1;
        int x1 = (int) Math.floor(rightA / (double)effectiveTileSize) + 1;
        int y0 = (int) Math.floor(bottomA / (double)effectiveTileSize) - 1;
        int y1 = (int) Math.floor(topA    / (double)effectiveTileSize) + 1;

        int cx0 = x0 >> chunkShift;
        int cx1 = x1 >> chunkShift;
        int cy0 = y0 >> chunkShift;
        int cy1 = y1 >> chunkShift;

        cx0 -= keepMarginChunks;
        cx1 += keepMarginChunks;
        cy0 -= keepMarginChunks;
        cy1 += keepMarginChunks;

        int keepPad = 6;
        cache.pruneAroundChunks(cx0 - keepPad, cx1 + keepPad, cy0 - keepPad, cy1 + keepPad);
    }
}
