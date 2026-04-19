package space.girlboss.tcmg.core.world;

import space.girlboss.tcmg.api.content.FootprintDef;
import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.Arrays;
import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Stores placed instances + occupancy in tile-space.
 * No LibGDX types here.
 *
 * Optimizations:
 * - Spatial bins (BIN_TILES x BIN_TILES) in a flat array (no HashMap keys/boxing).
 * - Dense instance table by runtimeId (no HashMap lookup in hot loops).
 * - Anchor index (anchorOcc) for neighbor queries.
 * - Live id list for fast allInstances() iteration (no scanning instById).
 */
public final class PlaceableLayer {
    public final int width, height;

    // tile -> runtimeId or -1 (only for blocking occupancy)
    private final int[] occ;

    // anchor tile (ax,ay) -> runtimeId or -1 (for ALL instances, blocking or not)
    private final int[] anchorOcc;

    // runtimeId -> instance (dense, grows as ids grow)
    private PlaceableInstance[] instById = new PlaceableInstance[1024];

    private int nextId = 1;

    // increments on any mutation affecting rendering / connectivity
    private int revision = 0;

    // -----------------------
    // Spatial binning (flat array)
    // -----------------------
    public static final int BIN_TILES = 32;

    private final int binsX;
    private final int binsY;
    private final IntList[] bins; // binIndex -> runtimeIds in that bin

    // runtimeId -> binIndex (or -1)
    private int[] runtimeToBinIndex = new int[1024];

    // live runtime ids (for allInstances iteration)
    private final IntList liveIds = new IntList(1024);

    // runtimeId -> index in liveIds (or -1)
    private int[] runtimeToLiveIndex = new int[1024];

    public PlaceableLayer(int width, int height) {
        this.width = width;
        this.height = height;

        this.occ = new int[width * height];
        this.anchorOcc = new int[width * height];
        Arrays.fill(occ, -1);
        Arrays.fill(anchorOcc, -1);

        this.binsX = Math.max(1, (width + BIN_TILES - 1) / BIN_TILES);
        this.binsY = Math.max(1, (height + BIN_TILES - 1) / BIN_TILES);
        this.bins = new IntList[binsX * binsY];

        Arrays.fill(runtimeToBinIndex, -1);
        Arrays.fill(runtimeToLiveIndex, -1);
    }

    private int idx(int x, int y) { return x + y * width; }

    /** Monotonic layer mutation counter (cheap change detection). */
    public int revision() { return revision; }

    private void bumpRevision() { revision++; }

    public int occupying(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) return -1;
        return occ[idx(x, y)];
    }

    /** Returns runtimeId whose ANCHOR is exactly at (ax,ay), or -1. */
    public int anchorRuntimeIdAt(int ax, int ay) {
        if (ax < 0 || ay < 0 || ax >= width || ay >= height) return -1;
        return anchorOcc[idx(ax, ay)];
    }

    /** Convenience: get instance anchored at (ax,ay), or null. */
    public PlaceableInstance anchorAt(int ax, int ay) {
        int id = anchorRuntimeIdAt(ax, ay);
        if (id <= 0) return null;
        return (id < instById.length) ? instById[id] : null;
    }

    public PlaceableInstance getInstance(int runtimeId) {
        if (runtimeId <= 0 || runtimeId >= instById.length) return null;
        return instById[runtimeId];
    }

    /** Iterates all live instances without scanning the whole id-space. */
    public Iterable<PlaceableInstance> allInstances() {
        return () -> new Iterator<>() {
            int i = 0;
            PlaceableInstance next;

            @Override public boolean hasNext() {
                while (next == null && i < liveIds.size) {
                    int id = liveIds.a[i++];
                    if (id > 0 && id < instById.length) next = instById[id];
                }
                return next != null;
            }

            @Override public PlaceableInstance next() {
                if (!hasNext()) throw new NoSuchElementException();
                PlaceableInstance out = next;
                next = null;
                return out;
            }
        };
    }

    // ------------------------------------------------------------
    // Visible iteration API (NO allocations in caller if used right)
    // ------------------------------------------------------------

    @FunctionalInterface
    public interface InstanceVisitor {
        void accept(PlaceableInstance inst);
    }

    /**
     * Visits instances whose ANCHOR tile lies in bins intersecting the given AABB (in tile coords).
     */
    public void forEachInTileAabb(int tx0, int ty0, int tx1, int ty1, InstanceVisitor visitor) {
        if (liveIds.size == 0) return;

        // clamp to world tiles
        if (tx0 < 0) tx0 = 0;
        if (ty0 < 0) ty0 = 0;
        if (tx1 >= width)  tx1 = width  - 1;
        if (ty1 >= height) ty1 = height - 1;
        if (tx1 < tx0 || ty1 < ty0) return;

        int bx0 = Math.floorDiv(tx0, BIN_TILES);
        int by0 = Math.floorDiv(ty0, BIN_TILES);
        int bx1 = Math.floorDiv(tx1, BIN_TILES);
        int by1 = Math.floorDiv(ty1, BIN_TILES);

        // clamp bins (in case of negative floorDiv weirdness)
        if (bx0 < 0) bx0 = 0;
        if (by0 < 0) by0 = 0;
        if (bx1 >= binsX) bx1 = binsX - 1;
        if (by1 >= binsY) by1 = binsY - 1;

        for (int by = by0; by <= by1; by++) {
            int row = by * binsX;
            for (int bx = bx0; bx <= bx1; bx++) {
                IntList list = bins[row + bx];
                if (list == null || list.size == 0) continue;

                for (int i = 0; i < list.size; i++) {
                    int id = list.a[i];
                    if (id <= 0 || id >= instById.length) continue;
                    PlaceableInstance inst = instById[id];
                    if (inst != null) visitor.accept(inst);
                }
            }
        }
    }

    // ------------------------------------------------------------
    // Placement / removal / move
    // ------------------------------------------------------------

    /** Placement test uses PlaceableDef.footprint. */
    public boolean canPlace(int ax, int ay, PlaceableDef def) {
        if (!def.blocks) return true; // non-blocking can overlap

        FootprintDef fp = def.footprint;

        for (int ly = 0; ly < fp.h; ly++) {
            for (int lx = 0; lx < fp.w; lx++) {
                if (!fp.filled(lx, ly)) continue;

                int tx = ax + fp.originX + lx;
                int ty = ay + fp.originY + ly;

                if (tx < 0 || ty < 0 || tx >= width || ty >= height) return false;
                if (occupying(tx, ty) != -1) return false;
            }
        }
        return true;
    }

    /** Places and returns runtimeId. Caller must ensure canPlace() first. */
    public int place(ResourceId defId, PlaceableDef def, int ax, int ay) {
        int id = nextId++;
        ensureIdCapacity(id);

        PlaceableInstance inst = new PlaceableInstance(id, defId, ax, ay);
        instById[id] = inst;

        // anchor occupancy (always)
        if (ax >= 0 && ay >= 0 && ax < width && ay < height) {
            anchorOcc[idx(ax, ay)] = id;
        }

        // live list add
        runtimeToLiveIndex[id] = liveIds.size;
        liveIds.add(id);

        // spatial bin insert
        int binIndex = binIndexForAnchor(ax, ay);
        binAdd(binIndex, id);
        runtimeToBinIndex[id] = binIndex;

        // blocking occupancy
        if (def.blocks) {
            FootprintDef fp = def.footprint;
            for (int ly = 0; ly < fp.h; ly++) {
                for (int lx = 0; lx < fp.w; lx++) {
                    if (!fp.filled(lx, ly)) continue;
                    int tx = ax + fp.originX + lx;
                    int ty = ay + fp.originY + ly;
                    occ[idx(tx, ty)] = id;
                }
            }
        }

        bumpRevision();
        return id;
    }

    public void remove(int runtimeId, PlaceableDef def) {
        if (runtimeId <= 0 || runtimeId >= instById.length) return;

        PlaceableInstance inst = instById[runtimeId];
        if (inst == null) return;

        instById[runtimeId] = null;

        // clear anchor occupancy
        if (inst.ax >= 0 && inst.ay >= 0 && inst.ax < width && inst.ay < height) {
            int i = idx(inst.ax, inst.ay);
            if (anchorOcc[i] == runtimeId) anchorOcc[i] = -1;
        }

        // spatial bin remove
        int bk = runtimeToBinIndex[runtimeId];
        runtimeToBinIndex[runtimeId] = -1;
        if (bk != -1) binRemove(bk, runtimeId);

        // live list remove (swap remove)
        int li = runtimeToLiveIndex[runtimeId];
        runtimeToLiveIndex[runtimeId] = -1;
        if (li != -1) {
            int swappedId = liveIds.removeAtSwap(li);
            if (swappedId != -1) runtimeToLiveIndex[swappedId] = li;
        }

        // clear blocking occupancy
        if (def.blocks) {
            FootprintDef fp = def.footprint;
            for (int ly = 0; ly < fp.h; ly++) {
                for (int lx = 0; lx < fp.w; lx++) {
                    if (!fp.filled(lx, ly)) continue;
                    int tx = inst.ax + fp.originX + lx;
                    int ty = inst.ay + fp.originY + ly;
                    if (tx < 0 || ty < 0 || tx >= width || ty >= height) continue;
                    int i = idx(tx, ty);
                    if (occ[i] == runtimeId) occ[i] = -1;
                }
            }
        }

        bumpRevision();
    }

    /**
     * Optional convenience: moves an existing instance.
     * This keeps bins + anchor index consistent.
     */
    public boolean move(int runtimeId, PlaceableDef def, int newAx, int newAy) {
        if (runtimeId <= 0 || runtimeId >= instById.length) return false;
        PlaceableInstance inst = instById[runtimeId];
        if (inst == null) return false;

        final int oldAx = inst.ax;
        final int oldAy = inst.ay;

        // remove blocking occupancy first
        if (def.blocks) {
            FootprintDef fp = def.footprint;
            for (int ly = 0; ly < fp.h; ly++) {
                for (int lx = 0; lx < fp.w; lx++) {
                    if (!fp.filled(lx, ly)) continue;
                    int tx = oldAx + fp.originX + lx;
                    int ty = oldAy + fp.originY + ly;
                    if (tx < 0 || ty < 0 || tx >= width || ty >= height) continue;
                    int i = idx(tx, ty);
                    if (occ[i] == runtimeId) occ[i] = -1;
                }
            }
        }

        // clear old anchor
        if (oldAx >= 0 && oldAy >= 0 && oldAx < width && oldAy < height) {
            int i = idx(oldAx, oldAy);
            if (anchorOcc[i] == runtimeId) anchorOcc[i] = -1;
        }

        // test new placement (after clearing old blocking occ)
        if (!canPlace(newAx, newAy, def)) {
            // restore old anchor
            if (oldAx >= 0 && oldAy >= 0 && oldAx < width && oldAy < height) {
                anchorOcc[idx(oldAx, oldAy)] = runtimeId;
            }

            // restore blocking occupancy
            if (def.blocks) {
                FootprintDef fp = def.footprint;
                for (int ly = 0; ly < fp.h; ly++) {
                    for (int lx = 0; lx < fp.w; lx++) {
                        if (!fp.filled(lx, ly)) continue;
                        int tx = oldAx + fp.originX + lx;
                        int ty = oldAy + fp.originY + ly;
                        if (tx < 0 || ty < 0 || tx >= width || ty >= height) continue;
                        occ[idx(tx, ty)] = runtimeId;
                    }
                }
            }
            return false;
        }

        // update bins if bin changed
        int oldBin = runtimeToBinIndex[runtimeId];
        int newBin = binIndexForAnchor(newAx, newAy);
        if (oldBin != newBin) {
            if (oldBin != -1) binRemove(oldBin, runtimeId);
            binAdd(newBin, runtimeId);
            runtimeToBinIndex[runtimeId] = newBin;
        }

        // apply new anchor coords
        inst.ax = newAx;
        inst.ay = newAy;

        // write new anchor
        if (newAx >= 0 && newAy >= 0 && newAx < width && newAy < height) {
            anchorOcc[idx(newAx, newAy)] = runtimeId;
        }

        // write new blocking occupancy
        if (def.blocks) {
            FootprintDef fp = def.footprint;
            for (int ly = 0; ly < fp.h; ly++) {
                for (int lx = 0; lx < fp.w; lx++) {
                    if (!fp.filled(lx, ly)) continue;
                    int tx = newAx + fp.originX + lx;
                    int ty = newAy + fp.originY + ly;
                    occ[idx(tx, ty)] = runtimeId;
                }
            }
        }

        bumpRevision();
        return true;
    }

    // ------------------------------------------------------------
    // Capacity / bin helpers
    // ------------------------------------------------------------

    private void ensureIdCapacity(int id) {
        if (id < instById.length) return;

        int newCap = instById.length;
        while (newCap <= id) newCap *= 2;

        instById = Arrays.copyOf(instById, newCap);

        int oldLen = runtimeToBinIndex.length;
        runtimeToBinIndex = Arrays.copyOf(runtimeToBinIndex, newCap);
        runtimeToLiveIndex = Arrays.copyOf(runtimeToLiveIndex, newCap);

        Arrays.fill(runtimeToBinIndex, oldLen, newCap, -1);
        Arrays.fill(runtimeToLiveIndex, oldLen, newCap, -1);
    }

    private int binCoord(int t) {
        return Math.floorDiv(t, BIN_TILES);
    }

    private int binIndex(int bx, int by) {
        if (bx < 0) bx = 0;
        if (by < 0) by = 0;
        if (bx >= binsX) bx = binsX - 1;
        if (by >= binsY) by = binsY - 1;
        return bx + by * binsX;
    }

    private int binIndexForAnchor(int ax, int ay) {
        return binIndex(binCoord(ax), binCoord(ay));
    }

    private void binAdd(int binIndex, int runtimeId) {
        IntList list = bins[binIndex];
        if (list == null) {
            list = new IntList(16);
            bins[binIndex] = list;
        }
        list.add(runtimeId);
    }

    private void binRemove(int binIndex, int runtimeId) {
        IntList list = bins[binIndex];
        if (list == null) return;

        int i = list.indexOf(runtimeId);
        if (i >= 0) list.removeAtSwap(i);

        if (list.size == 0) {
            // keep array slot null to skip later; frees list object for GC (rare)
            bins[binIndex] = null;
        }
    }

    // tiny int list to avoid boxing
    private static final class IntList {
        int[] a;
        int size;

        IntList(int cap) {
            this.a = new int[Math.max(1, cap)];
        }

        void add(int v) {
            if (size == a.length) a = Arrays.copyOf(a, a.length * 2);
            a[size++] = v;
        }

        int indexOf(int v) {
            for (int i = 0; i < size; i++) if (a[i] == v) return i;
            return -1;
        }

        /** swap-remove; returns swapped-in value if any, otherwise -1 */
        int removeAtSwap(int i) {
            int last = --size;
            if (last < 0) { size = 0; return -1; }
            int swapped = -1;
            if (i != last) {
                swapped = a[last];
                a[i] = swapped;
            }
            return swapped;
        }
    }
}
