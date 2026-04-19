package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.Pool;
import space.girlboss.tcmg.api.content.ConnectDef;
import space.girlboss.tcmg.api.content.FootprintDef;
import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.api.content.SpriteDef;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.world.PlaceableInstance;
import space.girlboss.tcmg.core.world.PlaceableLayer;
import space.girlboss.tcmg.registries.Registry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.Consumer;

/**
 * Renders placeables with correct z-sort, build ghosts, hover fade, and stitched horizontal runs.
 *
 * Optimizations included:
 * - ViewRect reused (no per-frame alloc).
 * - Entry pooled (no per-frame Entry alloc).
 * - SpriteDraw cached per-frame (region + stable world draw sizes + offsets).
 * - Anchor map rebuilt only when PlaceableLayer.revision() changes (or layer instance changes).
 * - Footprint sort extents cached per FootprintDef (no O(w*h) scan per entry).
 * - Ghosts rendered in a separate pass (not in sorted list).
 * - Stitched runs drawn as left + mid loop + right (no per-segment branch).
 */
public final class PlaceableRenderer {

    private final int tileSize;

    private int hoverRuntimeId = -1;
    private boolean hoverOnFootprint = false;

    // Reused view rect
    private final ViewRect vr = new ViewRect();

    // Ghosts are stored/pool-managed, but NOT sorted with entries.
    private final ArrayList<Ghost> tmpGhosts = new ArrayList<>(256);

    // Sorted entries (real + virtual only)
    private final ArrayList<Entry> tmpEntries = new ArrayList<>(1024);

    private final Pool<Entry> entryPool = new Pool<>(1024, 8192) {
        @Override protected Entry newObject() { return new Entry(); }
    };

    private final Pool<Ghost> ghostPool = new Pool<>(256, 2048) {
        @Override protected Ghost newObject() { return new Ghost(); }
    };

    // Per-frame sprite cache
    private final ObjectMap<SpriteDef, SpriteDraw> spriteCache = new ObjectMap<>(256);

    // Footprint sort cache (persistent; footprint defs are stable content)
    private final ObjectMap<FootprintDef, FootSort> fpSortCache = new ObjectMap<>(128);

    // Sort: sortY desc, then sortX asc
    private static final Comparator<Entry> SORT_ENTRY = (a, b) -> {
        if (a.sortY != b.sortY) return (b.sortY - a.sortY);
        return (a.sortX - b.sortX);
    };

    public PlaceableRenderer(int tileSize) {
        this.tileSize = tileSize;
    }

    // ---------------------------------------------------------------------
    // Public API
    // ---------------------------------------------------------------------

    public void setHover(int runtimeId, boolean onFootprint) {
        this.hoverRuntimeId = runtimeId;
        this.hoverOnFootprint = onFootprint;
    }

    public void setBuildGhosts(PlaceableDef def, IntArray validAnchors, IntArray invalidAnchors) {
        clearBuildGhosts();
        if (def == null) return;

        if (validAnchors != null) {
            for (int i = 0; i < validAnchors.size; i += 2) {
                Ghost g = obtainGhost();
                g.set(validAnchors.get(i), validAnchors.get(i + 1), def, 0.85f, 1.00f, 0.85f, 0.60f);
                tmpGhosts.add(g);
            }
        }

        if (invalidAnchors != null) {
            for (int i = 0; i < invalidAnchors.size; i += 2) {
                Ghost g = obtainGhost();
                g.set(invalidAnchors.get(i), invalidAnchors.get(i + 1), def, 1.00f, 0.65f, 0.65f, 0.35f);
                tmpGhosts.add(g);
            }
        }
    }

    public void clearBuildGhosts() {
        for (int i = 0; i < tmpGhosts.size(); i++) ghostPool.free(tmpGhosts.get(i));
        tmpGhosts.clear();
    }

    public void render(GameContext ctx,
                       SpriteBatch batch,
                       OrthographicCamera cam,
                       PlaceableLayer layer,
                       Consumer<Consumer<VoidBiomeRenderer.VirtualVoidPlaceable>> voidFeeder) {

        final int lod = ctx.worldSprites().lodForZoom(cam.zoom);
        final Registry<PlaceableDef> placeables = ctx.registries().view(PlaceableDef.class);

        // per-frame caches
        spriteCache.clear();

        // view rect (reused object)
        computeViewRect(cam, vr);

        // pad so sprites slightly outside still render (offsets/anim)
        final float pad = tileSize * 2f;
        final float vL = vr.left - pad, vR = vr.right + pad, vB = vr.bottom - pad, vT = vr.top + pad;

// Convert view rect to tile AABB for bin query
        int tx0 = (int)Math.floor(vL / tileSize) - 1;
        int ty0 = (int)Math.floor(vB / tileSize) - 1;
        int tx1 = (int)Math.floor(vR / tileSize) + 1;
        int ty1 = (int)Math.floor(vT / tileSize) + 1;

// free entries from last frame
        freeEntries();

// --- real entries (sorted), BUT ONLY FROM VISIBLE BINS ---
        layer.forEachInTileAabb(tx0, ty0, tx1, ty1, inst -> {
            PlaceableDef def = placeables.get(inst.defId);
            if (def == null) return;

            // stitched horizontal run owner logic
            if (def.connect != null && def.connect.mode == ConnectDef.Mode.HORIZONTAL_RUN) {

                final int stepTilesX = Math.max(1, def.footprint != null ? def.footprint.w : 1);

                PlaceableInstance west = layer.anchorAt(inst.ax - stepTilesX, inst.ay);
                boolean westSame = (west != null) && sameGroup(placeables, def, inst, west);

                // If the west neighbor is ALSO visible in our query, let it render the run.
                // This prevents duplicates and fixes "owner offscreen" issues.
                if (westSame && inTileAabb(west.ax, west.ay, tx0, ty0, tx1, ty1)) {
                    return;
                }

                // Count to the east, but DO NOT scan forever.
                // Hard cap: only scan a bit beyond current query (keeps huge farms cheap).
                int maxScanAx = tx1 + (PlaceableLayer.BIN_TILES * 2);

                int runCount = 1;
                int nx = inst.ax + stepTilesX;
                while (nx <= maxScanAx) {
                    PlaceableInstance east = layer.anchorAt(nx, inst.ay);
                    if (east == null) break;
                    if (!sameGroup(placeables, def, inst, east)) break;
                    runCount++;
                    nx += stepTilesX;
                }

                // Cull stitched run BEFORE adding (conservative bounds)
                if (!stitchedRunIntersectsView(ctx, lod, def, inst.ax, inst.ay, runCount, stepTilesX, vL, vB, vR, vT)) {
                    return;
                }

                // NOTE: we start at inst (which may be mid-run), so caps must adapt:
                // - start uses LEFT only if no westSame, else MID
                // - end uses RIGHT only if no east neighbor (within scan), else MID
                boolean startIsLeftCap = !westSame;

                // We stopped at first non-matching or end; check if run continues beyond our scanned range:
                boolean continuesBeyondScan = (nx > maxScanAx);
                boolean endIsRightCap = !continuesBeyondScan; // if we hit a true end within scan, right cap is ok; otherwise draw mid at the far end

                Entry e = obtainEntry();
                e.setStitchedRun(inst.runtimeId, inst.ax, inst.ay, def,
                    sortBaseTileY_fast(inst.ax, inst.ay, def.footprint),
                    sortBaseTileX_fast(inst.ax, inst.ay, def.footprint),
                    runCount, stepTilesX
                );

                // add two flags to Entry (see below)
                e.runStartLeftCap = startIsLeftCap;
                e.runEndRightCap = endIsRightCap;

                tmpEntries.add(e);
                return;
            }

            // normal instance cull (only if it has a sprite)
            if (def.sprite != null) {
                SpriteDraw d = spriteDraw(ctx, def.sprite, lod);

                float x = inst.ax * tileSize + d.offX;
                float y = inst.ay * tileSize + d.offY;

                if (!rectIntersects(x, y, x + d.w, y + d.h, vL, vB, vR, vT)) {
                    return;
                }

                Entry e = obtainEntry();
                e.setReal(inst.runtimeId, inst.ax, inst.ay, def,
                    sortBaseTileY_fast(inst.ax, inst.ay, def.footprint),
                    sortBaseTileX_fast(inst.ax, inst.ay, def.footprint)
                );
                tmpEntries.add(e);
            }
        });

        // --- virtual entries (sorted) ---
        if (voidFeeder != null) {
            voidFeeder.accept(v -> {
                PlaceableDef def = placeables.get(v.defId);
                if (def == null || def.sprite == null) return;

                SpriteDraw d = spriteDraw(ctx, def.sprite, lod);

                float x = v.ax * tileSize + d.offX;
                float y = v.ay * tileSize + d.offY;

                if (!rectIntersects(x, y, x + d.w, y + d.h, vL, vB, vR, vT)) {
                    return;
                }

                Entry e = obtainEntry();
                e.setVirtual(v.ax, v.ay, def,
                    sortBaseTileY_fast(v.ax, v.ay, def.footprint),
                    sortBaseTileX_fast(v.ax, v.ay, def.footprint)
                );
                tmpEntries.add(e);
            });
        }

        // sort only visible-ish set (real + virtual)
        tmpEntries.sort(SORT_ENTRY);

        // base batch color
        final Color c = batch.getColor();
        final float baseR = c.r, baseG = c.g, baseB = c.b, baseA = c.a;

        final boolean hasHoverFade = (hoverRuntimeId != -1) && !hoverOnFootprint;

        // --- draw sorted entries ---
        for (int i = 0; i < tmpEntries.size(); i++) {
            Entry e = tmpEntries.get(i);

            if (hasHoverFade && e.isReal && e.runtimeId == hoverRuntimeId) {
                batch.setColor(baseR, baseG, baseB, 0.7f);
                if (e.isStitchedRun) drawStitchedRun(ctx, batch, lod, e);
                else drawNormal(ctx, batch, lod, e);
                batch.setColor(baseR, baseG, baseB, baseA);
            } else {
                if (e.isStitchedRun) drawStitchedRun(ctx, batch, lod, e);
                else drawNormal(ctx, batch, lod, e);
            }
        }

        // --- draw ghosts (UNSORTED pass, after everything) ---
        if (!tmpGhosts.isEmpty()) {
            for (int i = 0; i < tmpGhosts.size(); i++) {
                Ghost g = tmpGhosts.get(i);
                if (g.def == null || g.def.sprite == null) continue;

                SpriteDraw d = spriteDraw(ctx, g.def.sprite, lod);

                float x = g.ax * tileSize + d.offX;
                float y = g.ay * tileSize + d.offY;

                if (!rectIntersects(x, y, x + d.w, y + d.h, vL, vB, vR, vT)) continue;

                batch.setColor(baseR * g.tintR, baseG * g.tintG, baseB * g.tintB, g.alpha);
                batch.draw(d.reg, x, y, d.w, d.h);
            }
            batch.setColor(baseR, baseG, baseB, baseA);
        }
    }

    private void drawNormal(GameContext ctx, SpriteBatch batch, int lod, Entry e) {
        SpriteDraw d = spriteDraw(ctx, e.def.sprite, lod);
        float drawX = e.ax * tileSize + d.offX;
        float drawY = e.ay * tileSize + d.offY;
        batch.draw(d.reg, drawX, drawY, d.w, d.h);
    }

    // ---------------------------------------------------------------------
    // Stitched runs (left / mid / right segments)
    // ---------------------------------------------------------------------

    private boolean stitchedRunIntersectsView(GameContext ctx,
                                              int lod,
                                              PlaceableDef def,
                                              int ax,
                                              int ay,
                                              int runCount,
                                              int stepTilesX,
                                              float vL, float vB, float vR, float vT) {

        if (def == null || def.connect == null) return true;
        final ConnectDef cd = def.connect;
        if (cd.left == null || cd.mid == null || cd.right == null) return true;

        final float baseX = ax * tileSize;
        final float baseY = ay * tileSize;

        final int tilesPerPlaceable = Math.max(1, stepTilesX);
        final int totalSegments = Math.max(1, runCount * tilesPerPlaceable);

        SpriteDraw L = spriteDraw(ctx, cd.left, lod);
        SpriteDraw M = spriteDraw(ctx, cd.mid, lod);
        SpriteDraw R = spriteDraw(ctx, cd.right, lod);

        final int maxH = Math.max(L.h, Math.max(M.h, R.h));
        final int maxW = Math.max(L.w, Math.max(M.w, R.w));

        final int minOffX = Math.min(L.offX, Math.min(M.offX, R.offX));
        final int minOffY = Math.min(L.offY, Math.min(M.offY, R.offY));

        final float runPixelWidth = (totalSegments * tileSize) + maxW;

        final float l = baseX + minOffX;
        final float b = baseY + minOffY;
        final float r = l + runPixelWidth;
        final float t = b + maxH;

        return rectIntersects(l, b, r, t, vL, vB, vR, vT);
    }

    private void drawStitchedRun(GameContext ctx, SpriteBatch batch, int lod, Entry e) {
        final PlaceableDef def = e.def;
        if (def.connect == null) return;

        final ConnectDef cd = def.connect;

        SpriteDraw L = spriteDraw(ctx, cd.left, lod);
        SpriteDraw M = spriteDraw(ctx, cd.mid, lod);
        SpriteDraw R = spriteDraw(ctx, cd.right, lod);

        final float baseX = e.ax * tileSize;
        final float baseY = e.ay * tileSize;

        final int tilesPerPlaceable = Math.max(1, e.stepTilesX);
        final int total = Math.max(1, e.runCount * tilesPerPlaceable);

        // segment 0 (start)
        if (e.runStartLeftCap) {
            batch.draw(L.reg, baseX + L.offX, baseY + L.offY, L.w, L.h);
        } else {
            batch.draw(M.reg, baseX + M.offX, baseY + M.offY, M.w, M.h);
        }

        // middle segments
        for (int s = 1; s < total - 1; s++) {
            float x = baseX + s * tileSize;
            batch.draw(M.reg, x + M.offX, baseY + M.offY, M.w, M.h);
        }

        // last segment
        if (total > 1) {
            float x = baseX + (total - 1) * tileSize;
            if (e.runEndRightCap) {
                batch.draw(R.reg, x + R.offX, baseY + R.offY, R.w, R.h);
            } else {
                batch.draw(M.reg, x + M.offX, baseY + M.offY, M.w, M.h);
            }
        }
    }

    // ---------------------------------------------------------------------
    // Sprite cache (per-frame)
    // ---------------------------------------------------------------------

    private static final class SpriteDraw {
        TextureRegion reg;
        int w, h;
        int offX, offY;

        void set(TextureRegion reg, int w, int h, int offX, int offY) {
            this.reg = reg;
            this.w = w;
            this.h = h;
            this.offX = offX;
            this.offY = offY;
        }
    }

    private SpriteDraw spriteDraw(GameContext ctx, SpriteDef spr, int lod) {
        SpriteDraw d = spriteCache.get(spr);
        if (d != null) return d;

        d = new SpriteDraw();
        spriteCache.put(spr, d);

        TextureRegion reg = ctx.worldSprites().sprite(spr, 0, lod);

        // stable world draw sizes (do NOT use LOD region size for world sizing)
        int w = (spr.drawW > 0) ? spr.drawW :
            (spr.frameW > 0 ? spr.frameW : ctx.worldSprites().sprite(spr, 0, 0).getRegionWidth());
        int h = (spr.drawH > 0) ? spr.drawH :
            (spr.frameH > 0 ? spr.frameH : ctx.worldSprites().sprite(spr, 0, 0).getRegionHeight());

        d.set(reg, w, h, spr.offsetPxX, spr.offsetPxY);
        return d;
    }

    // ---------------------------------------------------------------------
    // Footprint sort cache (BIG win)
    // ---------------------------------------------------------------------

    private static final class FootSort {
        int minFilledY;
        int maxFilledX;
        boolean computed;
    }

    private FootSort footSort(FootprintDef fp) {
        FootSort s = fpSortCache.get(fp);
        if (s == null) {
            s = new FootSort();
            fpSortCache.put(fp, s);
        }
        if (!s.computed) {
            s.minFilledY = computeMinFilledLocalY(fp);
            s.maxFilledX = computeMaxFilledLocalX(fp);
            s.computed = true;
        }
        return s;
    }

    private int sortBaseTileY_fast(int ax, int ay, FootprintDef fp) {
        if (fp == null) return ay;
        FootSort s = footSort(fp);
        return (ay + fp.originY) + s.minFilledY;
    }

    private int sortBaseTileX_fast(int ax, int ay, FootprintDef fp) {
        if (fp == null) return ax;
        FootSort s = footSort(fp);
        return (ax + fp.originX) + s.maxFilledX;
    }

    private static int computeMinFilledLocalY(FootprintDef fp) {
        int min = fp.h - 1;
        boolean any = false;

        for (int y = 0; y < fp.h; y++) {
            for (int x = 0; x < fp.w; x++) {
                if (fp.filled(x, y)) {
                    any = true;
                    if (y < min) min = y;
                }
            }
        }
        return any ? min : 0;
    }

    private static int computeMaxFilledLocalX(FootprintDef fp) {
        int max = 0;
        boolean any = false;

        for (int y = 0; y < fp.h; y++) {
            for (int x = 0; x < fp.w; x++) {
                if (fp.filled(x, y)) {
                    any = true;
                    if (x > max) max = x;
                }
            }
        }
        return any ? max : 0;
    }

    // ---------------------------------------------------------------------
    // Pools
    // ---------------------------------------------------------------------

    private Entry obtainEntry() {
        Entry e = entryPool.obtain();
        e.reset();
        return e;
    }

    private void freeEntries() {
        for (int i = 0; i < tmpEntries.size(); i++) entryPool.free(tmpEntries.get(i));
        tmpEntries.clear();
    }

    private Ghost obtainGhost() {
        Ghost g = ghostPool.obtain();
        g.reset();
        return g;
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private static final class ViewRect {
        float left, right, bottom, top;
    }

    private static void computeViewRect(OrthographicCamera cam, ViewRect out) {
        float halfW = cam.viewportWidth * cam.zoom * 0.5f;
        float halfH = cam.viewportHeight * cam.zoom * 0.5f;

        out.left   = cam.position.x - halfW;
        out.right  = cam.position.x + halfW;
        out.bottom = cam.position.y - halfH;
        out.top    = cam.position.y + halfH;
    }

    private static boolean rectIntersects(float l1, float b1, float r1, float t1,
                                          float l2, float b2, float r2, float t2) {
        return r1 > l2 && r2 > l1 && t1 > b2 && t2 > b1;
    }

    private static boolean sameConnectGroup(PlaceableDef a, PlaceableDef b) {
        if (a == null || b == null) return false;
        if (a.connect == null || b.connect == null) return false;
        if (a.connect.mode != b.connect.mode) return false;
        return a.connect.group != null && a.connect.group.equals(b.connect.group);
    }
    private static boolean inTileAabb(int ax, int ay, int tx0, int ty0, int tx1, int ty1) {
        return ax >= tx0 && ax <= tx1 && ay >= ty0 && ay <= ty1;
    }

    private static boolean sameGroup(Registry<PlaceableDef> placeables, PlaceableDef def, PlaceableInstance inst, PlaceableInstance other) {
        if (other == null) return false;
        PlaceableDef od = placeables.get(other.defId);
        return sameConnectGroup(def, od);
    }    // ---------------------------------------------------------------------
    // Data (pooled)
    // ---------------------------------------------------------------------

    private static final class Ghost implements Pool.Poolable {
        int ax, ay;
        PlaceableDef def;
        float tintR, tintG, tintB, alpha;

        void set(int ax, int ay, PlaceableDef def, float tr, float tg, float tb, float a) {
            this.ax = ax;
            this.ay = ay;
            this.def = def;
            this.tintR = tr;
            this.tintG = tg;
            this.tintB = tb;
            this.alpha = a;
        }

        @Override public void reset() {
            ax = ay = 0;
            def = null;
            tintR = tintG = tintB = 1f;
            alpha = 1f;
        }
    }

    private static final class Entry implements Pool.Poolable {
        boolean isReal;
        boolean isStitchedRun;
        boolean runStartLeftCap;
        boolean runEndRightCap;
        int runtimeId; // only for real
        int ax, ay;
        PlaceableDef def;
        int sortY, sortX;

        // stitched
        int runCount;
        int stepTilesX;

        void setReal(int runtimeId, int ax, int ay, PlaceableDef def, int sortY, int sortX) {
            this.isReal = true;
            this.isStitchedRun = false;

            this.runtimeId = runtimeId;
            this.ax = ax;
            this.ay = ay;
            this.def = def;
            this.sortY = sortY;
            this.sortX = sortX;

            this.runCount = 0;
            this.stepTilesX = 0;
        }

        void setStitchedRun(int runtimeId, int ax, int ay, PlaceableDef def, int sortY, int sortX, int runCount, int stepTilesX) {
            this.isReal = true;
            this.isStitchedRun = true;

            this.runtimeId = runtimeId;
            this.ax = ax;
            this.ay = ay;
            this.def = def;
            this.sortY = sortY;
            this.sortX = sortX;

            this.runCount = runCount;
            this.stepTilesX = stepTilesX;
        }

        void setVirtual(int ax, int ay, PlaceableDef def, int sortY, int sortX) {
            this.isReal = false;
            this.isStitchedRun = false;

            this.runtimeId = -1;
            this.ax = ax;
            this.ay = ay;
            this.def = def;
            this.sortY = sortY;
            this.sortX = sortX;

            this.runCount = 0;
            this.stepTilesX = 0;
        }

        @Override public void reset() {
            isReal = false;
            isStitchedRun = false;
            runStartLeftCap = false;
            runEndRightCap = false;
            runtimeId = -1;
            ax = ay = 0;
            def = null;
            sortY = sortX = 0;
            runCount = stepTilesX = 0;
        }
    }
}
