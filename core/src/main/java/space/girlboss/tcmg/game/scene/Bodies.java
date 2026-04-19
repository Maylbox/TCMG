package space.girlboss.tcmg.game.scene;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.WeakHashMap;

public final class Bodies {

    private Bodies() {}

    // -------------------------------------------------------------------------
    // cache
    // -------------------------------------------------------------------------

    private static final WeakHashMap<SolarMapRuntime, BodyCache> CACHE_BY_RUNTIME = new WeakHashMap<>();

    /**
     * Reusable per-thread chain scratch so computeBodyPosAtTime does not allocate.
     */
    private static final ThreadLocal<BodyChainScratch> CHAIN_SCRATCH =
        ThreadLocal.withInitial(BodyChainScratch::new);

    private static final class BodyCache {
        SolarMapRuntime runtime;
        SolarMapRuntime.BodyRt[] orderedBodies = new SolarMapRuntime.BodyRt[0];
        IdentityHashMap<SolarMapRuntime.BodyRt, BodyMeta> metaByBody = new IdentityHashMap<>();
    }

    private static final class BodyMeta {
        SolarMapRuntime.BodyRt body;
        SolarMapRuntime.BodyRt parentRef;
        boolean anchorToMapCenter;
        boolean anchoredWithoutParent;
        float orbitRadPerSec;
        int depth;
    }

    private static final class BodyChainScratch {
        SolarMapRuntime.BodyRt[] chain = new SolarMapRuntime.BodyRt[8];
        int size = 0;

        void clear() {
            size = 0;
        }

        void add(SolarMapRuntime.BodyRt body) {
            if (size == chain.length) {
                SolarMapRuntime.BodyRt[] next = new SolarMapRuntime.BodyRt[chain.length * 2];
                System.arraycopy(chain, 0, next, 0, chain.length);
                chain = next;
            }
            chain[size++] = body;
        }

        SolarMapRuntime.BodyRt get(int index) {
            return chain[index];
        }
    }

    /**
     * Call this whenever body structure changed:
     * - body added/removed
     * - id changed
     * - orbit parent changed
     * - anchor type changed
     */
    public static void invalidate(SolarMapRuntime runtime) {
        if (runtime != null) {
            CACHE_BY_RUNTIME.remove(runtime);
        }
    }

    public static void invalidateAll() {
        CACHE_BY_RUNTIME.clear();
    }

    // -------------------------------------------------------------------------
    // public hot-path methods
    // -------------------------------------------------------------------------

    public static void updateBodies(
        SolarMapRuntime runtime,
        float timeSec,
        float mapCenterX,
        float mapCenterY
    ) {
        if (runtime == null || runtime.bodies == null || runtime.bodies.isEmpty()) return;

        BodyCache cache = cache(runtime);
        SolarMapRuntime.BodyRt[] orderedBodies = cache.orderedBodies;
        IdentityHashMap<SolarMapRuntime.BodyRt, BodyMeta> metaByBody = cache.metaByBody;

        for (int i = 0, n = orderedBodies.length; i < n; i++) {
            SolarMapRuntime.BodyRt b = orderedBodies[i];
            if (b == null) continue;

            BodyMeta meta = metaByBody.get(b);
            if (meta == null) continue;

            if (meta.anchorToMapCenter || meta.anchoredWithoutParent || meta.parentRef == null) {
                b.x = mapCenterX + b.anchorOffX;
                b.y = mapCenterY + b.anchorOffY;
                continue;
            }

            SolarMapRuntime.BodyRt p = meta.parentRef;

            float ang = timeSec * meta.orbitRadPerSec + b.orbitPhaseRad;
            float pcx = p.x + p.pivotOffX * p.scale;
            float pcy = p.y + p.pivotOffY * p.scale;

            b.x = pcx + MathUtils.cos(ang) * b.orbitRadiusPx;
            b.y = pcy + MathUtils.sin(ang) * b.orbitRadiusPx;
        }
    }

    /**
     * Computes body position at arbitrary time.
     *
     * The scratch parameter is kept for compatibility with your current calls,
     * but is not relied on anymore.
     */
    public static void computeBodyPosAtTime(
        SolarMapRuntime runtime,
        SolarMapRuntime.BodyRt b,
        float t,
        float mapCenterX,
        float mapCenterY,
        Vector2 out,
        Vector2 scratch
    ) {
        if (out == null) return;

        if (runtime == null || b == null) {
            out.set(0f, 0f);
            return;
        }

        BodyCache cache = cache(runtime);
        IdentityHashMap<SolarMapRuntime.BodyRt, BodyMeta> metaByBody = cache.metaByBody;

        BodyMeta meta = metaByBody.get(b);
        if (meta == null) {
            out.set(b.x, b.y);
            return;
        }

        if (meta.anchorToMapCenter || meta.anchoredWithoutParent || meta.parentRef == null) {
            out.set(mapCenterX + b.anchorOffX, mapCenterY + b.anchorOffY);
            return;
        }

        BodyChainScratch chain = CHAIN_SCRATCH.get();
        chain.clear();

        SolarMapRuntime.BodyRt cur = b;

        while (cur != null) {
            chain.add(cur);

            BodyMeta curMeta = metaByBody.get(cur);
            if (curMeta == null) break;
            if (curMeta.anchorToMapCenter || curMeta.anchoredWithoutParent || curMeta.parentRef == null) break;

            cur = curMeta.parentRef;
        }

        SolarMapRuntime.BodyRt root = chain.get(chain.size - 1);
        BodyMeta rootMeta = metaByBody.get(root);

        if (rootMeta == null) {
            out.set(root.x, root.y);
            return;
        }

        if (rootMeta.anchorToMapCenter || rootMeta.anchoredWithoutParent || rootMeta.parentRef == null) {
            out.set(mapCenterX + root.anchorOffX, mapCenterY + root.anchorOffY);
        } else {
            out.set(root.x, root.y);
        }

        for (int i = chain.size - 2; i >= 0; i--) {
            SolarMapRuntime.BodyRt child = chain.get(i);
            BodyMeta childMeta = metaByBody.get(child);

            if (childMeta == null) {
                out.set(child.x, child.y);
                continue;
            }

            SolarMapRuntime.BodyRt parent = childMeta.parentRef;
            if (parent == null) {
                out.set(mapCenterX + child.anchorOffX, mapCenterY + child.anchorOffY);
                continue;
            }

            float pcx = out.x + parent.pivotOffX * parent.scale;
            float pcy = out.y + parent.pivotOffY * parent.scale;
            float ang = t * childMeta.orbitRadPerSec + child.orbitPhaseRad;

            out.set(
                pcx + MathUtils.cos(ang) * child.orbitRadiusPx,
                pcy + MathUtils.sin(ang) * child.orbitRadiusPx
            );
        }
    }

    /**
     * Returns home position at t=0.
     * Uses caller-provided memoization map.
     */
    public static Vector2 getHomePos(
        SolarMapRuntime runtime,
        SolarMapRuntime.BodyRt b,
        float mapCenterX,
        float mapCenterY,
        IdentityHashMap<SolarMapRuntime.BodyRt, Vector2> homePos
    ) {
        if (b == null) return new Vector2();

        Vector2 cached = homePos.get(b);
        if (cached != null) return cached;

        BodyCache cache = cache(runtime);
        IdentityHashMap<SolarMapRuntime.BodyRt, BodyMeta> metaByBody = cache.metaByBody;

        Vector2 out = new Vector2();
        homePos.put(b, out);

        BodyMeta meta = metaByBody.get(b);
        if (meta == null) {
            out.set(b.x, b.y);
            return out;
        }

        if (meta.anchorToMapCenter || meta.anchoredWithoutParent || meta.parentRef == null) {
            out.set(mapCenterX + b.anchorOffX, mapCenterY + b.anchorOffY);
            return out;
        }

        Vector2 parentHome = getHomePos(runtime, meta.parentRef, mapCenterX, mapCenterY, homePos);
        float ang0 = b.orbitPhaseRad;

        out.set(
            parentHome.x + MathUtils.cos(ang0) * b.orbitRadiusPx,
            parentHome.y + MathUtils.sin(ang0) * b.orbitRadiusPx
        );
        return out;
    }

    public static boolean isVisible(
        SolarMapRuntime.BodyRt b,
        float left,
        float right,
        float bottom,
        float top
    ) {
        if (b == null) return false;
        float rVis = Math.max(16f, b.hitRadius);
        return circleAabbIntersects(b.x, b.y, rVis, left, right, bottom, top);
    }

    public static void renderBodySprite(
        SpriteBatch batch,
        SolarMapRuntime.BodyRt b,
        float timeSec
    ) {
        if (batch == null || b == null) return;

        Texture[] frames = b.frames;
        if (frames == null || frames.length == 0) return;

        final int frameCount = frames.length;
        final int frame;

        if (frameCount == 1 || b.fps <= 0f) {
            frame = 0;
        } else {
            int f = (int)(timeSec * b.fps);
            f %= frameCount;
            if (f < 0) f += frameCount;
            frame = f;
        }

        Texture tex = frames[frame];
        if (tex == null) return;

        float scale = b.scale;
        float scaledPivotX = b.pivotOffX * scale;
        float scaledPivotY = b.pivotOffY * scale;
        float w = b.frameW * scale;
        float h = b.frameH * scale;

        float drawX = b.x - w * 0.5f + scaledPivotX;
        float drawY = b.y - h * 0.5f + scaledPivotY;

        batch.draw(
            tex,
            drawX, drawY,
            w * 0.5f, h * 0.5f,
            w, h,
            1f, 1f,
            b.spriteTiltDeg,
            0, 0,
            tex.getWidth(), tex.getHeight(),
            false, false
        );
    }

    // -------------------------------------------------------------------------
    // cache build
    // -------------------------------------------------------------------------

    private static BodyCache cache(SolarMapRuntime runtime) {
        BodyCache cache = CACHE_BY_RUNTIME.get(runtime);
        if (cache != null) return cache;

        cache = rebuildCache(runtime);
        CACHE_BY_RUNTIME.put(runtime, cache);
        return cache;
    }

    private static BodyCache rebuildCache(SolarMapRuntime runtime) {
        BodyCache cache = new BodyCache();
        cache.runtime = runtime;

        final int n = runtime.bodies.size();
        ArrayList<SolarMapRuntime.BodyRt> tmp = new ArrayList<>(n);

        for (int i = 0; i < n; i++) {
            SolarMapRuntime.BodyRt b = runtime.bodies.get(i);
            if (b != null) tmp.add(b);
        }

        IdentityHashMap<SolarMapRuntime.BodyRt, BodyMeta> metaByBody =
            new IdentityHashMap<>(tmp.size() * 2 + 1);

        for (int i = 0, size = tmp.size(); i < size; i++) {
            SolarMapRuntime.BodyRt b = tmp.get(i);

            BodyMeta meta = new BodyMeta();
            meta.body = b;
            meta.anchorToMapCenter = isMapCenter(b.anchorType);
            meta.parentRef = resolveParent(runtime, b);
            meta.anchoredWithoutParent = !meta.anchorToMapCenter && meta.parentRef == null;

            if (b.orbitPeriod > 0f && Float.isFinite(b.orbitPeriod)) {
                meta.orbitRadPerSec = MathUtils.PI2 / b.orbitPeriod;
            } else {
                meta.orbitRadPerSec = 0f;
            }

            metaByBody.put(b, meta);
        }

        for (int i = 0, size = tmp.size(); i < size; i++) {
            SolarMapRuntime.BodyRt b = tmp.get(i);
            BodyMeta meta = metaByBody.get(b);
            if (meta != null) {
                meta.depth = computeDepth(metaByBody, b);
            }
        }

        tmp.sort(Comparator
            .comparingInt((SolarMapRuntime.BodyRt b) -> {
                BodyMeta m = metaByBody.get(b);
                return (m == null) ? Integer.MAX_VALUE : m.depth;
            })
            .thenComparing(b -> b.id == null ? "" : b.id)
        );

        cache.orderedBodies = tmp.toArray(new SolarMapRuntime.BodyRt[0]);
        cache.metaByBody = metaByBody;
        return cache;
    }

    private static SolarMapRuntime.BodyRt resolveParent(SolarMapRuntime runtime, SolarMapRuntime.BodyRt b) {
        if (b == null) return null;
        String parentId = b.orbitParent;
        if (parentId == null || parentId.isBlank()) return null;
        if (runtime.byId == null) return null;
        return runtime.byId.get(parentId);
    }

    /**
     * Iterative depth calculation with loop guard.
     */
    private static int computeDepth(
        IdentityHashMap<SolarMapRuntime.BodyRt, BodyMeta> metaByBody,
        SolarMapRuntime.BodyRt body
    ) {
        int depth = 0;
        int guard = 0;

        SolarMapRuntime.BodyRt cur = body;

        while (cur != null && guard++ < 256) {
            BodyMeta meta = metaByBody.get(cur);
            if (meta == null) break;
            if (meta.anchorToMapCenter || meta.anchoredWithoutParent || meta.parentRef == null) break;

            depth++;
            cur = meta.parentRef;
        }

        return depth;
    }

    private static boolean isMapCenter(String anchorType) {
        return anchorType != null && anchorType.equalsIgnoreCase("map_center");
    }

    // -------------------------------------------------------------------------
    // visibility helpers
    // -------------------------------------------------------------------------

    private static boolean aabbIntersects(
        float l0, float r0, float b0, float t0,
        float l1, float r1, float b1, float t1
    ) {
        return !(r0 < l1 || l0 > r1 || t0 < b1 || b0 > t1);
    }

    private static boolean circleAabbIntersects(
        float cx, float cy, float radius,
        float left, float right, float bottom, float top
    ) {
        float cL = cx - radius;
        float cR = cx + radius;
        float cB = cy - radius;
        float cT = cy + radius;
        return aabbIntersects(cL, cR, cB, cT, left, right, bottom, top);
    }
}
