package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.TimeUtils;
import space.girlboss.tcmg.api.content.FootprintDef;
import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

public final class ChunkedVoidPlaceableCache implements Disposable {

    private final int chunkTiles;
    private final int chunkShift;

    private final Map<Long, Entry> chunks = new HashMap<>();
    private final ArrayDeque<Long> hiQueue = new ArrayDeque<>();
    private final ArrayDeque<Long> loQueue = new ArrayDeque<>();
    private final Map<Long, Boolean> queued = new HashMap<>();

    public ChunkedVoidPlaceableCache(int chunkTiles) {
        if (Integer.bitCount(chunkTiles) != 1) throw new IllegalArgumentException("chunkTiles must be power-of-two");
        this.chunkTiles = chunkTiles;
        this.chunkShift = Integer.numberOfTrailingZeros(chunkTiles);
    }

    public void clear() {
        chunks.clear();
        hiQueue.clear();
        loQueue.clear();
        queued.clear();
    }

    @Override
    public void dispose() {
        clear();
    }

    public void requestChunk(GameContext ctx,
                             LocationDef def,
                             long seed,
                             int mapW,
                             int mapH,
                             int cx,
                             int cy,
                             boolean highPriority) {

        // If this chunk is fully inside the map, it cannot have void anchors.
        if (!chunkHasVoidTiles(cx, cy, mapW, mapH)) return;

        long key = packKey(cx, cy);
        Entry e = chunks.get(key);
        if (e == null) {
            e = new Entry();
            chunks.put(key, e);
            e.dirty = true;
        }
        if (e.dirty) queueBuild(key, highPriority);
    }

    public List<VoidBiomeRenderer.VirtualVoidPlaceable> getChunkPlaceables(int cx, int cy) {
        Entry e = chunks.get(packKey(cx, cy));
        return (e == null || e.dirty) ? null : e.items;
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

            e.items = buildChunk(ctx, def, seed, mapW, mapH, cx, cy);
            e.dirty = false;
        }
    }

    // ---------------- build ----------------

    private List<VoidBiomeRenderer.VirtualVoidPlaceable> buildChunk(GameContext ctx,
                                                                    LocationDef def,
                                                                    long seed,
                                                                    int mapW,
                                                                    int mapH,
                                                                    int cx,
                                                                    int cy) {

        ArrayList<VoidBiomeRenderer.VirtualVoidPlaceable> out = new ArrayList<>();
        if (def == null || def.voidBiome == null) return out;

        double chance = def.voidBiome.objectChance;
        if (chance <= 0) return out;
        if (def.voidBiome.objectPalette == null || def.voidBiome.objectPalette.isEmpty()) return out;

        // margin big enough to make overlap decisions stable across borders
        int margin = estimateMaxFootprintMargin(ctx, def.voidBiome.objectPalette);

        int startTx = cx * chunkTiles;
        int startTy = cy * chunkTiles;
        int endTx = startTx + chunkTiles - 1;
        int endTy = startTy + chunkTiles - 1;

        // Extended area (halo) we *simulate*, but we only KEEP anchors inside the core chunk.
        int ox0 = startTx - margin;
        int ox1 = endTx + margin;
        int oy0 = startTy - margin;
        int oy1 = endTy + margin;

        // Occupancy inside this extended simulation (void-only tiles)
        HashSet<Long> occ = new HashSet<>(4096);

        // GLOBAL deterministic order: ty desc, tx asc
        for (int ty = oy1; ty >= oy0; ty--) {
            for (int tx = ox0; tx <= ox1; tx++) {

                // anchors must be void
                if (inBounds(tx, ty, mapW, mapH)) continue;

                // chance roll
                if (VoidBiomeRenderer.roll01Static(seed, tx, ty, 0xBADC0FFEE0DDF00DL) >= chance) continue;

                LocationDef.WeightedPlaceable wp =
                    VoidBiomeRenderer.pickWeightedStatic(def.voidBiome.objectPalette, seed, tx, ty, 0xC0DEC0DE1234L);
                if (wp == null || wp.placeable == null || wp.placeable.isBlank()) continue;

                ResourceId pid = ResourceId.parse(wp.placeable);
                PlaceableDef pdef = ctx.registries().view(PlaceableDef.class).get(pid);
                if (pdef == null || pdef.footprint == null) continue;

                // HARD RULE: no footprint cell may enter real map
                if (footprintTouchesRealWorld(tx, ty, pdef.footprint, mapW, mapH)) continue;

                // occupancy rule (void-vs-void)
                if (!canStampVoidOnly(occ, tx, ty, pdef.footprint)) continue;
                stampVoidOnly(occ, tx, ty, pdef.footprint);

                // KEEP only anchors inside core chunk
                if (tx >= startTx && tx <= endTx && ty >= startTy && ty <= endTy) {
                    out.add(new VoidBiomeRenderer.VirtualVoidPlaceable(pid, tx, ty));
                }
            }
        }

        return out;
    }

    // ---------------- helpers ----------------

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
        // fully inside => no void anchors possible
        return !(startTx >= 0 && startTy >= 0 && endTx < mapW && endTy < mapH);
    }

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

    // key layout: [ cy:32 signed ][ cx:32 signed ]
    private static long packKey(int cx, int cy) {
        return (((long) cy) << 32) ^ (cx & 0xffffffffL);
    }

    private static int unpackCx(long key) {
        return (int) (key & 0xffffffffL);
    }

    private static int unpackCy(long key) {
        return (int) (key >>> 32);
    }

    private static final class Entry {
        boolean dirty = true;
        List<VoidBiomeRenderer.VirtualVoidPlaceable> items = List.of();
    }
}
