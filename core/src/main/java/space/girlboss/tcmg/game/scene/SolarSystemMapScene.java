package space.girlboss.tcmg.game.scene;

import com.badlogic.gdx.*;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.LongMap;
import com.badlogic.gdx.utils.viewport.ExtendViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.debug.PerfProbe;
import space.girlboss.tcmg.core.render.PixelCamera;
import space.girlboss.tcmg.core.scene.Scene;
import space.girlboss.tcmg.game.def.SolarMapDef;
import space.girlboss.tcmg.game.def.SolarMapDefLoader;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.*;

import static space.girlboss.tcmg.game.scene.Clusters.*;

public final class SolarSystemMapScene implements Scene {

    private static final int TILE_SIZE = 16;
    private static final int VIEW_TILES_X = 80;
    private static final int VIEW_TILES_Y = 45;
    private static final float BELT_PAD = 96f;

    private final java.util.HashMap<String, Integer> cycleRouteIndexById = new java.util.HashMap<>();
    private int decoUsedStamp = 1;
    private final com.badlogic.gdx.math.Matrix4 hudProj = new com.badlogic.gdx.math.Matrix4();
    private int[] decoUsedMarks = new int[0];
    private int lastUiRevApplied = -1;
    private float mapCenterX = 0f;
    private float mapCenterY = 0f;
    private SolarMapRuntime.BodyRt lastFollowTarget;

    private final java.util.IdentityHashMap<SolarMapRuntime.BodyRt, com.badlogic.gdx.graphics.g2d.TextureRegion> beltDustCache =
        new java.util.IdentityHashMap<>();
    private final com.badlogic.gdx.math.Matrix4 tmpXform = new com.badlogic.gdx.math.Matrix4();
    private final com.badlogic.gdx.math.Matrix4 oldXform = new com.badlogic.gdx.math.Matrix4();

    private final space.girlboss.tcmg.core.debug.PerfProbe perf = new space.girlboss.tcmg.core.debug.PerfProbe();
    private space.girlboss.tcmg.core.debug.GpuTimerQuery gpuTimer; // optional
    private java.util.ArrayList<String> cycleRoute = new java.util.ArrayList<>();
    private final java.util.IdentityHashMap<SolarMapRuntime.DecorationRt, Clusters.VariantIndexCache> decoVariantCache =
        new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<SolarMapRuntime.BodyRt, Clusters.VariantIndexCache> beltVariantCache =
        new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<SolarMapRuntime.BodyRt, BeltCellCache> beltCellCache =
        new java.util.IdentityHashMap<>();
    private final com.badlogic.gdx.math.Vector2 tmpC0 = new com.badlogic.gdx.math.Vector2();
    private final com.badlogic.gdx.math.Vector2 tmpC1 = new com.badlogic.gdx.math.Vector2();
    private final com.badlogic.gdx.math.Vector2 tmpC2 = new com.badlogic.gdx.math.Vector2();
    private final com.badlogic.gdx.math.Vector2 tmpC3 = new com.badlogic.gdx.math.Vector2();


    private final space.girlboss.tcmg.core.debug.FrameStats stats = new space.girlboss.tcmg.core.debug.FrameStats();
    private com.badlogic.gdx.graphics.g2d.BitmapFont debugFont;
    private boolean showDebug = true;

    private static final float PAN_SPEED_UNITS_PER_SEC = 600f;
    private static final float[] ZOOMS = { 0.25f, 0.5f, 1f, 2f, 4f, 8f, 16f, 32f };

    private static float snapZoom(float z) {
        float best = ZOOMS[0];
        float bestD = Math.abs(best - z);
        for (float v : ZOOMS) {
            float d = Math.abs(v - z);
            if (d < bestD) { bestD = d; best = v; }
        }
        return best;
    }
    private final space.girlboss.tcmg.core.debug.ThreadCpuSampler threadHud =
        new space.girlboss.tcmg.core.debug.ThreadCpuSampler(6, 1.0f);



    private final long seed;
    private final float[] beltAabb4 = new float[4]; // minX,maxX,minY,maxY

    private SpriteBatch batch;
    private PixelCamera cam;
    private Viewport viewport;
    private InputMultiplexer multiplexer;
    private Texture px;
    private space.girlboss.tcmg.core.render.SimpleStarfieldRenderer starfield;
    private space.girlboss.tcmg.core.render.FloatingOrigin origin;

    // knobs
    private static final long OPEN_CLICK_WINDOW_MS = 900;  // max time between clicks to open
    private static final float FOLLOW_LERP = 0.48f;        // 0..1 (higher = snappier)
    private static final float FOLLOW_DEADZONE_PX = 0.25f; // ignore tiny jitter
    private final java.util.IdentityHashMap<SolarMapRuntime.BodyRt, com.badlogic.gdx.math.Vector2> homePos =
        new java.util.IdentityHashMap<>();

    private SolarMapDef def;

    private SolarMapRuntime runtime;
    private SolarMapInputController inputCtl;

    private float timeSec = 0f;

    private final space.girlboss.tcmg.core.debug.SolarTourController tour =
        new space.girlboss.tcmg.core.debug.SolarTourController();


    public SolarSystemMapScene() {
        this(12345L);
    }

    public SolarSystemMapScene(long seed) {
        this.seed = seed;
    }

    public InputProcessor inputProcessor() { return multiplexer; }

    // ---- belt render cache (pre-grouped + sorted, zero streams in render path) ----
    private SolarMapRuntime.BodyRt[] beltsBehindSorted = new SolarMapRuntime.BodyRt[0];
    private SolarMapRuntime.BodyRt[] beltsFrontSorted  = new SolarMapRuntime.BodyRt[0];

    // Only used for the "between" layer because it's rendered per-parent inside the bodies loop.
    private final java.util.HashMap<String, SolarMapRuntime.BodyRt[]> beltsBetweenByParent = new java.util.HashMap<>();

    // Small reusable comparator (no captures, no alloc)
    private static final java.util.Comparator<SolarMapRuntime.BodyRt> BELT_ORDER =
        (a, b) -> {
            int r = Integer.compare(a.clusterOrder, b.clusterOrder);
            if (r != 0) return r;
            // id should be non-null; if paranoid, handle nulls here
            return a.id.compareTo(b.id);
        };

    private void worldToBeltLocal_NoTilt(float wx, float wy, float cx, float cy, float orbitAng, com.badlogic.gdx.math.Vector2 out) {
        float dx = wx - cx;
        float dy = wy - cy;
        // inverse rotate by orbitAng: rot(dx,dy,-orbitAng)
        float ca = (float)Math.cos(-orbitAng);
        float sa = (float)Math.sin(-orbitAng);
        out.set(dx * ca - dy * sa, dx * sa + dy * ca);
    }
    private void computeBeltLocalAabb(SolarMapRuntime.BodyRt b,
                                      float left, float right, float bottom, float top,
                                      float orbitAng,
                                      boolean withTilt,
                                      float pad,
                                      float[] out4) {
        // corners (expanded by pad)
        float l = left - pad, r = right + pad, bt = bottom - pad, tp = top + pad;

        if (!withTilt) {
            worldToBeltLocal_NoTilt(l, bt, b.x, b.y, orbitAng, tmpC0);
            worldToBeltLocal_NoTilt(r, bt, b.x, b.y, orbitAng, tmpC1);
            worldToBeltLocal_NoTilt(r, tp, b.x, b.y, orbitAng, tmpC2);
            worldToBeltLocal_NoTilt(l, tp, b.x, b.y, orbitAng, tmpC3);
        } else {
            worldToBeltLocal_WithTilt(l, bt, b, orbitAng, tmpC0);
            worldToBeltLocal_WithTilt(r, bt, b, orbitAng, tmpC1);
            worldToBeltLocal_WithTilt(r, tp, b, orbitAng, tmpC2);
            worldToBeltLocal_WithTilt(l, tp, b, orbitAng, tmpC3);
        }

        float minX = Math.min(Math.min(tmpC0.x, tmpC1.x), Math.min(tmpC2.x, tmpC3.x));
        float maxX = Math.max(Math.max(tmpC0.x, tmpC1.x), Math.max(tmpC2.x, tmpC3.x));
        float minY = Math.min(Math.min(tmpC0.y, tmpC1.y), Math.min(tmpC2.y, tmpC3.y));
        float maxY = Math.max(Math.max(tmpC0.y, tmpC1.y), Math.max(tmpC2.y, tmpC3.y));

        out4[0] = minX; out4[1] = maxX; out4[2] = minY; out4[3] = maxY;
    }

    private void worldToBeltLocal_WithTilt(float wx, float wy, SolarMapRuntime.BodyRt b, float orbitAng, com.badlogic.gdx.math.Vector2 out) {
        float dx = wx - b.x;
        float dy = wy - b.y;

        // 1) inverse orbit rotation
        float ca = (float)Math.cos(-orbitAng);
        float sa = (float)Math.sin(-orbitAng);
        float x1 = dx * ca - dy * sa;
        float y1 = dx * sa + dy * ca;

        // 2) inverse tilt squash (matches your renderBeltPass path)
        rot2(x1, y1, -b.beltTiltDirRad, vtmp1);
        float squash = Math.max(0.10f, b.beltTiltCos);
        vtmp1.y /= squash; // inverse squash
        rot2(vtmp1.x, vtmp1.y, b.beltTiltDirRad, out);
    }

    private final java.util.IdentityHashMap<SolarMapRuntime.DecorationRt, Clusters.DecoShadeCache> decoShadeCache =
        new java.util.IdentityHashMap<>();

    private static int beltLodSalt(SolarMapRuntime.BodyRt b) {
        return (b.id == null) ? 0x1234abcd : mix32(b.id.hashCode());
    }

    private void rebuildBeltRenderCache() {
        beltsBetweenByParent.clear();
        beltsBehindSorted = new SolarMapRuntime.BodyRt[0];
        beltsFrontSorted  = new SolarMapRuntime.BodyRt[0];

        if (runtime == null || runtime.beltBodies == null || runtime.beltBodies.isEmpty()) {
            return;
        }

        // Temp lists only allocated when we rebuild (not per frame)
        java.util.ArrayList<SolarMapRuntime.BodyRt> behind = new java.util.ArrayList<>();
        java.util.ArrayList<SolarMapRuntime.BodyRt> front  = new java.util.ArrayList<>();
        java.util.HashMap<String, java.util.ArrayList<SolarMapRuntime.BodyRt>> betweenTmp = new java.util.HashMap<>();

        for (int i = 0; i < runtime.beltBodies.size(); i++) {
            SolarMapRuntime.BodyRt b = runtime.beltBodies.get(i);
            if (b == null) continue;

            String layer = b.clusterLayer;
            if (layer == null) layer = "";

            // normalize once here (avoid equalsIgnoreCase in render)
            // you can also force to lower-case once if you want:
            // layer = layer.toLowerCase(java.util.Locale.ROOT);
            if (layerEq(layer, "behind")) {
                behind.add(b);
            } else if (layerEq(layer, "front")) {
                front.add(b);
            } else {
                // treat everything else as "between"
                String parent = b.orbitParent;
                if (parent == null) parent = ""; // safe key

                java.util.ArrayList<SolarMapRuntime.BodyRt> list = betweenTmp.get(parent);
                if (list == null) {
                    list = new java.util.ArrayList<>();
                    betweenTmp.put(parent, list);
                }
                list.add(b);
            }
        }

        // Sort once
        behind.sort(BELT_ORDER);
        front.sort(BELT_ORDER);

        // Freeze into arrays for fast for-loops
        beltsBehindSorted = behind.toArray(new SolarMapRuntime.BodyRt[0]);
        beltsFrontSorted  = front.toArray(new SolarMapRuntime.BodyRt[0]);

        // Between-by-parent arrays (sorted once)
        for (java.util.Map.Entry<String, java.util.ArrayList<SolarMapRuntime.BodyRt>> e : betweenTmp.entrySet()) {
            java.util.ArrayList<SolarMapRuntime.BodyRt> list = e.getValue();
            list.sort(BELT_ORDER);
            beltsBetweenByParent.put(e.getKey(), list.toArray(new SolarMapRuntime.BodyRt[0]));
        }
    }
    private static boolean annulusIntersectsRect(
        float cx, float cy,
        float innerR, float outerR,
        float left, float right, float bottom, float top
    ) {
        if (outerR <= 0f) return false;
        if (innerR < 0f) innerR = 0f;
        if (innerR > outerR) { float t = innerR; innerR = outerR; outerR = t; }

        // Closest point on rect to center (distance from center to rect)
        float dx = 0f;
        if (cx < left) dx = left - cx;
        else if (cx > right) dx = cx - right;

        float dy = 0f;
        if (cy < bottom) dy = bottom - cy;
        else if (cy > top) dy = cy - top;

        float closestSq = dx * dx + dy * dy;

        // Farthest corner of rect from center
        float fx = Math.max(Math.abs(cx - left), Math.abs(cx - right));
        float fy = Math.max(Math.abs(cy - bottom), Math.abs(cy - top));
        float farthestSq = fx * fx + fy * fy;

        float innerSq = innerR * innerR;
        float outerSq = outerR * outerR;

        // Annulus intersects rect if:
        // - rect comes within outer radius, AND
        // - rect is not entirely inside the inner hole
        return closestSq <= outerSq && farthestSq >= innerSq;
    }
    /**
     * Shift ALL local world-space positions by (-sx, -sy).
     * This is called by FloatingOrigin when it recenters.
     */
    private void shiftSolarWorldLocal(float sx, float sy) {
        if (runtime == null || runtime.bodies == null) return;

        for (int i = 0, n = runtime.bodies.size(); i < n; i++) {
            SolarMapRuntime.BodyRt b = runtime.bodies.get(i);
            if (b == null) continue;
            b.x -= sx;
            b.y -= sy;
        }

        mapCenterX -= sx;
        mapCenterY -= sy;

        if (!homePos.isEmpty()) {
            for (com.badlogic.gdx.math.Vector2 v : homePos.values()) {
                if (v != null) v.sub(sx, sy);
            }
        }
    }

    @Override
    public void onEnter(GameContext ctx) {
        debugFont = new com.badlogic.gdx.graphics.g2d.BitmapFont();
        batch = new SpriteBatch();

        gpuTimer = new space.girlboss.tcmg.core.debug.GpuTimerQuery(3);

        float viewW = VIEW_TILES_X * TILE_SIZE;
        float viewH = VIEW_TILES_Y * TILE_SIZE;

        cam = new PixelCamera(viewW, viewH);
        viewport = new ExtendViewport(viewW, viewH, cam.camera());
        viewport.update(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight(), false);
        origin = new space.girlboss.tcmg.core.render.FloatingOrigin();
        origin.setRecenterThresholdPx(200_000f);
        origin.setRecenterSnapPx(4096f);
        origin.reset();
        // Load def
        def = SolarMapDefLoader.load("blackhole_2");

        // Build runtime (loads body textures etc.)
        runtime = SolarMapRuntimeBuilder.build(def, seed);
        Bodies.invalidate(runtime);
        homePos.clear();
        cycleRoute.clear();
        cycleRouteIndexById.clear();
        rebuildBeltRenderCache();
        // Infinite procedural space background
        starfield = new space.girlboss.tcmg.core.render.SimpleStarfieldRenderer();
        starfield.build(seed);

        cam.setZoomImmediate(2f, ZOOMS[0], ZOOMS[ZOOMS.length - 1], null);


        // INPUT
        multiplexer = new InputMultiplexer();
        multiplexer.addProcessor(new space.girlboss.tcmg.core.debug.DebugInput());
        multiplexer.addProcessor(new InputAdapter() {
            @Override public boolean keyDown(int keycode) {
                if (space.girlboss.tcmg.core.debug.DebugHooks.tweaks != null) {
                    return space.girlboss.tcmg.core.debug.DebugHooks.tweaks.keyDown(keycode);
                }
                return false;
            }
        });
        inputCtl = new SolarMapInputController(
            ctx,
            seed,
            cam,
            viewport,
            runtime,
            OPEN_CLICK_WINDOW_MS,
            ZOOMS
        );
        multiplexer.addProcessor(inputCtl);

        // zoom-to-cursor scroll
        // zoom-to-cursor scroll (smooth)
        multiplexer.addProcessor(new InputAdapter() {
            private final Vector3 tmp = new Vector3();

            @Override
            public boolean scrolled(float amountX, float amountY) {
                tmp.set(Gdx.input.getX(), Gdx.input.getY(), 0f);
                viewport.unproject(tmp);

                // step from TARGET, not current smoothed value
                float current = cam.zoomTarget();

                int i = closestZoomIndex(current);
                int next = (amountY > 0f)
                    ? Math.min(i + 1, ZOOMS.length - 1)
                    : Math.max(i - 1, 0);

                float target = ZOOMS[next];

                // If following a planet: don't zoom-to-cursor (prevents tug-of-war jitter).
                Vector3 anchor = (inputCtl != null && inputCtl.isFollowing()) ? null : tmp;

                cam.setZoomTarget(target, ZOOMS[0], ZOOMS[ZOOMS.length - 1], anchor);
                return true;
            }

            private int closestZoomIndex(float z) {
                int best = 0;
                float bestD = Math.abs(ZOOMS[0] - z);
                for (int i = 1; i < ZOOMS.length; i++) {
                    float d = Math.abs(ZOOMS[i] - z);
                    if (d < bestD) { bestD = d; best = i; }
                }
                return best;
            }
        });
        ctx.state(space.girlboss.tcmg.core.econ.EconActive.class,
                space.girlboss.tcmg.core.econ.EconActive::new)
            .setActivePlanet(null);
        // 1x1 white pixel texture for orbit stamping
        com.badlogic.gdx.graphics.Pixmap pm = new com.badlogic.gdx.graphics.Pixmap(1, 1, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
        pm.setColor(1f, 1f, 1f, 1f);
        pm.fill();
        px = new Texture(pm);
        pm.dispose();

        System.out.println("[SolarMapScene] entered id=" + def.id + " seed=" + seed);
        mapCenterX = 0f;
        mapCenterY = 0f;

        // Ensure input gets rebuilt when this scene becomes active
        ctx.ui().clear();
        ctx.ui().openScreen(ResourceId.of("base", "map_menu"));
        // --- Apply startup from JSON ---
        String startBody = null;
        boolean startFollow = true;
        Float startZoom = null;

        if (def.start != null) {
            startBody = def.start.selectedBody;
            if (def.start.follow != null) startFollow = def.start.follow.booleanValue();
            startZoom = def.start.zoom;
        }

// zoom first (so initial centering uses the correct zoom)
        if (startZoom != null) {
            float z = snapZoom(startZoom);
            cam.setZoomImmediate(z, ZOOMS[0], ZOOMS[ZOOMS.length - 1], null);
        }

// IMPORTANT: compute body positions once BEFORE first render
        Bodies.updateBodies(runtime, timeSec, mapCenterX, mapCenterY);

// center camera to start target immediately (no 1-frame origin flash)
        if (startBody != null && !startBody.isBlank()) {
            SolarMapRuntime.BodyRt b = runtime.byId.get(startBody);
            if (b != null) {
                // if you ever want belts as start targets, you can add special handling here,
                // but for planets this is perfect:
                cam.centerOn(b.x, b.y);
            }
        } else {
            // no start body -> default to map center
            cam.centerOn(0f, 0f);
        }

        cam.applyLogical();

// now establish selection/follow state (for future ticks)
        if (startBody != null && !startBody.isBlank()) {
            inputCtl.selectAndFollowById(startBody);

            if (!startFollow) {
                inputCtl.clearSelection(); // your current "no follow" behavior
            }
        }


        ctx.rebuildInput();
    }


    private static void rot2(float x, float y, float ang, com.badlogic.gdx.math.Vector2 out) {
        float ca = (float)Math.cos(ang);
        float sa = (float)Math.sin(ang);
        out.set(x * ca - y * sa, x * sa + y * ca);
    }
    private final java.util.IdentityHashMap<SolarMapRuntime.DecorationRt, Clusters.DecoCellCache> decoCellCache =
        new java.util.IdentityHashMap<>();

    private final com.badlogic.gdx.math.Vector2 vtmp1 = new com.badlogic.gdx.math.Vector2();

    private void rebuildCycleRouteIfNeeded() {
        if (runtime == null || def == null) return;
        if (!cycleRoute.isEmpty()) return;

        cycleRoute.clear();
        cycleRouteIndexById.clear();

        for (int i = 0; i < def.bodies.size(); i++) {
            var bd = def.bodies.get(i);
            if (bd == null || bd.id == null) continue;

            SolarMapRuntime.BodyRt b = runtime.byId.get(bd.id);
            if (b == null) continue;
            if (b.uiIconId == null || b.uiIconId.isBlank()) continue;

            cycleRouteIndexById.put(b.id, cycleRoute.size());
            cycleRoute.add(b.id);
        }
    }

    @Override
    public void onExit(GameContext ctx) {
        if (debugFont != null) debugFont.dispose();
        debugFont = null;

        if (batch != null) batch.dispose();

        if (starfield != null) {
            starfield.dispose();
            starfield = null;
        }
        Clusters.disposeShaderResources();
        beltVariantCache.clear();
        decoVariantCache.clear();
        decoShadeCache.clear();
        decoCellCache.clear();
        beltCellCache.clear();

        if (runtime != null) {
            runtime.disposeAllTextures();
            runtime.clear();
            runtime = null;
        }

        if (px != null) px.dispose();
        px = null;

        batch = null;
        cam = null;
        viewport = null;
        multiplexer = null;
        def = null;
        timeSec = 0f;
        cycleRoute.clear();
        cycleRouteIndexById.clear();
        homePos.clear();
        if (gpuTimer != null) gpuTimer.dispose();
        gpuTimer = null;
        for (var e : beltDustCache.values()) {
            if (e != null) {
                var t = e.getTexture();
                if (t != null) t.dispose();
            }
        }
        beltDustCache.clear();
    }


    @Override
    public void tick(GameContext ctx) {
        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK);

        long t0 = com.badlogic.gdx.utils.TimeUtils.nanoTime();

        stats.onTick();
        timeSec += (1f / 20f);
        if (inputCtl != null) inputCtl.setTimeSec(timeSec);

        SolarMapRuntime.BodyRt followTarget = (inputCtl == null) ? null : inputCtl.followTarget();

        // update body positions first (so camera follows the latest orbit position)
        Bodies.updateBodies(runtime, timeSec, mapCenterX, mapCenterY);

        // ---- UI planet button integration ----
        rebuildCycleRouteIfNeeded();

        var st = ctx.state(space.girlboss.tcmg.core.build.SolarMapUiState.class,
            space.girlboss.tcmg.core.build.SolarMapUiState::new);

        // 1) Cycle requested by UI button
        if (st.cycleDir != 0) {
            int dir = st.cycleDir;
            st.cycleDir = 0;

            if (!cycleRoute.isEmpty() && inputCtl != null) {
                int size = cycleRoute.size();

                Integer curIdx = (st.selectedBodyId == null) ? null : cycleRouteIndexById.get(st.selectedBodyId);
                int i;

                if (curIdx == null) {
                    i = (dir < 0) ? (size - 1) : 0;
                } else {
                    i = curIdx + dir;
                    if (i < 0) i += size;
                    else if (i >= size) i -= size;
                }

                inputCtl.selectAndFollowById(cycleRoute.get(i));
            }
        }

        // 2) Apply selection icon -> big hex widget (only when selection changes)
        if (st.revision != lastUiRevApplied) {
            lastUiRevApplied = st.revision;

                ctx.ui().setHexButtonIcon(
                    ResourceId.parse("base:map_menu"),
                    "btn_planet",
                    (st.selectedIcon == null) ? null : st.selectedIcon.toString(),
                    st.selectedIconW,
                    st.selectedIconH,
                    st.selectedIconScale,
                    st.selectedIconTiltDeg
                );
        }

        // tour override
        if (space.girlboss.tcmg.core.debug.DebugFlags.solarTour) {
            tour.tick(cam, runtime);
            cam.applyLogical();
            if (origin != null) {
                origin.recenterIfNeeded(cam, (sx, sy) -> {
                    shiftSolarWorldLocal(sx, sy);
                });
            }
            long t1 = com.badlogic.gdx.utils.TimeUtils.nanoTime();
            stats.setTickMsLast((t1 - t0) / 1_000_000f);

            perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK);
            perf.sampleJvm();
            return;
        }

        // If user pans manually, break the lock
        boolean wasd =
            Gdx.input.isKeyPressed(Input.Keys.W) ||
                Gdx.input.isKeyPressed(Input.Keys.A) ||
                Gdx.input.isKeyPressed(Input.Keys.S) ||
                Gdx.input.isKeyPressed(Input.Keys.D);

        if (followTarget == null || wasd) {
            if (wasd && inputCtl != null) inputCtl.clearSelection(); // unlock
            cam.handleWASD(PAN_SPEED_UNITS_PER_SEC);
            cam.applyLogical();
            if (origin != null) {
                origin.recenterIfNeeded(cam, (sx, sy) -> {
                    shiftSolarWorldLocal(sx, sy);
                });
            }
            long t1 = com.badlogic.gdx.utils.TimeUtils.nanoTime();
            stats.setTickMsLast((t1 - t0) / 1_000_000f);

            perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK);
            perf.sampleJvm();
            return;
        }
        lastFollowTarget = followTarget;
        // follow target (smooth)
        float tx, ty;

// choose how far ahead to aim (seconds)
        float z = Math.max(0.01f, cam.zoom());
// more lead when zoomed out (because screen motion looks “faster”)
        float leadTime = 0.08f + 0.08f * Math.min(1f, (z - 1f) / 15f); // ~80–160ms

        if (!followTarget.isAsteroidBelt) {
            tx = followTarget.x + followTarget.pivotOffX * followTarget.scale;
            ty = followTarget.y + followTarget.pivotOffY * followTarget.scale;
        } else {
            // keep your belt follow logic, but evaluate at (timeSec + leadTime)
            float t = timeSec + leadTime;

            tx = followTarget.x;
            ty = followTarget.y;

            if (followTarget.followRingPoint) {
                float orbitAng = followTarget.beltOrbitPhaseRad
                    + (float)Math.toRadians(t * followTarget.beltOrbitDegPerSec);

                float ang = orbitAng + followTarget.followRingLocalAngRad;

                float r = (followTarget.followRingRadius > 0f)
                    ? followTarget.followRingRadius
                    : followTarget.beltRadius;

                tx = followTarget.x + (float)Math.cos(ang) * r;
                ty = followTarget.y + (float)Math.sin(ang) * r;
            }
        }

        cam.centerOn(tx, ty);
        cam.applyLogical();

        if (origin != null) {
            origin.recenterIfNeeded(cam, (sx, sy) -> shiftSolarWorldLocal(sx, sy));
        }

        long t1 = com.badlogic.gdx.utils.TimeUtils.nanoTime();
        stats.setTickMsLast((t1 - t0) / 1_000_000f);

        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK);
        perf.sampleJvm();
    }




    private void followCameraTo(float targetX, float targetY) {
        float cx = cam.x();
        float cy = cam.y();

        float dx = targetX - cx;
        float dy = targetY - cy;

        // zoom-aware deadzone to avoid micro jitter when zoomed out
        float z = Math.max(0.01f, cam.zoom());
        float dead = FOLLOW_DEADZONE_PX / z;

        if (Math.abs(dx) < dead) dx = 0f;
        if (Math.abs(dy) < dead) dy = 0f;

        float dt = Gdx.graphics.getDeltaTime();
        float k = 1f - (float)Math.pow(1f - FOLLOW_LERP, dt * 60f);

        cam.centerOn(cx + dx * k, cy + dy * k);
    }

    private static boolean layerEq(String a, String b) {
        return a != null && a.equalsIgnoreCase(b);
    }

    private void renderBeltBody(SolarMapRuntime.BodyRt b, float left, float right, float bottom, float top) {
        if (b.asteroids == null || b.asteroidVariants == null) return;

        float orbitAng = b.beltOrbitPhaseRad + (float)Math.toRadians(timeSec * b.beltOrbitDegPerSec);

        float zoom = cam.zoom();
        final float astA = 0.95f;

        float baseDust = beltDustAlphaForZoom(zoom);
        float dustA = baseDust * b.beltDustAlphaMul;

        if (b.beltWrap) {
            // behind pass
            if (dustA > 0.001f) drawBeltDust(b, orbitAng, dustA * 0.55f);
            batch.setColor(1f, 1f, 1f, astA * 0.55f);
            renderBeltPass(b, false, left, right, bottom, top);

            // front pass
            if (dustA > 0.001f) drawBeltDust(b, orbitAng, dustA * 0.95f);
            batch.setColor(1f, 1f, 1f, astA * 0.95f);
            renderBeltPass(b, true, left, right, bottom, top);
        } else {
            if (dustA > 0.001f) drawBeltDust(b, orbitAng, dustA);
            batch.setColor(1f, 1f, 1f, astA);
            renderBeltAll(b, left, right, bottom, top);
        }
    }

    // --- helpers for smooth clumps (put anywhere in the class) ---

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private static float smoothstep(float e0, float e1, float x) {
        float t = (x - e0) / (e1 - e0);
        if (t < 0f) t = 0f;
        if (t > 1f) t = 1f;
        return t * t * (3f - 2f * t);
    }

    private static float hash01(int ix, int iy, int salt) {
        int h = mix32(ix * 0x1f123bb5 ^ iy * 0x5f356495 ^ salt);
        return (h & 0xffff) / 65535f;
    }

    /**
     * Interpolated value noise in [0..1], with cell size = 1<<cellShift.
     * cellShift 5 => 32px cells, 4 => 16px, 3 => 8px, etc.
     */
    private static float valueNoise2D(int x, int y, int cellShift, int salt) {
        int cs = 1 << cellShift;

        int x0 = (x >> cellShift);
        int y0 = (y >> cellShift);
        int x1 = x0 + 1;
        int y1 = y0 + 1;

        // fractional position within cell (0..1)
        float fx = (x - (x0 * cs)) / (float)cs;
        float fy = (y - (y0 * cs)) / (float)cs;

        // smooth weights
        float sx = fx * fx * (3f - 2f * fx);
        float sy = fy * fy * (3f - 2f * fy);

        float v00 = hash01(x0, y0, salt);
        float v10 = hash01(x1, y0, salt);
        float v01 = hash01(x0, y1, salt);
        float v11 = hash01(x1, y1, salt);

        float a = lerp(v00, v10, sx);
        float b = lerp(v01, v11, sx);
        return lerp(a, b, sy);
    }

// --- belt dust generator (drop-in replacement) ---

    private com.badlogic.gdx.graphics.g2d.TextureRegion getBeltDust(SolarMapRuntime.BodyRt b) {
        var reg = beltDustCache.get(b);
        if (reg != null) return reg;

        // 256 is plenty; it's scaled up + blurred (good for dust)
        final int size = 256;
        final float cx = (size - 1) * 0.5f;
        final float cy = (size - 1) * 0.5f;

        float halfW  = Math.max(0.5f, b.beltWidth * 0.5f);
        float innerR = Math.max(0f, b.beltRadius - halfW);
        float outerR = Math.max(innerR + 1f, b.beltRadius + halfW);

        // We draw the texture scaled to "outerR" -> normalized ring is innerR/outerR .. 1
        final float border = 0.04f;        // keep ring away from texture edge
        final float outerN = 1.0f - border;

        // Scale inner edge into the new outer radius domain
        final float innerN = (innerR / outerR) * outerN;

        // Feather should be smaller than border so it never bleeds into the texture edge
        final float feather = 0.03f;
        final float midN   = (innerN + outerN) * 0.5f;

        final float dustWidthMul = 1.45f;
        final float halfWn = Math.max(0.002f, (halfW / outerR) * outerN) * dustWidthMul;

        // stable per-belt salt
        int salt = beltLodSalt(b);

        // If this belt is wrap-tilted, it will be squashed in Y at draw time.
        // Compensate in the dust texture so thickness stays visually constant after squash.
        final float squashComp = b.beltWrap ? Math.max(0.10f, b.beltTiltCos) : 1f;

        // grain (sparkle) knobs
        final float grainLo = 0.65f, grainHi = 1.00f;

        // clump multiplier range (keep tight to avoid “alpha bands”)
        final float patchLo = 0.55f;
        final float patchHi = 1.10f;

        // clump shaping knobs
        final float clumpE0 = 0.35f;   // smoothstep low edge
        final float clumpE1 = 0.75f;   // smoothstep high edge
        final float clumpPow = 1.8f;   // tighter clumps: 1.2..2.5

        com.badlogic.gdx.graphics.Pixmap pm =
            new com.badlogic.gdx.graphics.Pixmap(size, size, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);

        // clear to transparent once
        pm.setColor(0f, 0f, 0f, 0f);
        pm.fill();

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {

                float dx = (x - cx) / cx;
                float dy = (y - cy) / cy;

                // IMPORTANT: radius in *post-squash* space
                float rPost = (float)Math.sqrt(dx * dx + (dy * squashComp) * (dy * squashComp));

                // hard band reject first (cheap)
                if (rPost < innerN - feather || rPost > outerN + feather) continue;
                if (rPost > 1.0f - 0.01f) continue;

                // band profile (smooth)
                float t = 1f - Math.abs(rPost - midN) / halfWn;
                if (t <= 0f) continue;
                t = t * t * (3f - 2f * t); // smoothstep(0..1)

                // high freq grain
                int h1 = mix32((x * 73856093) ^ (y * 19349663) ^ salt);
                float n1 = (h1 & 0xffff) / 65535f;
                float grain = grainLo + (grainHi - grainLo) * n1;

                // low freq clumps (SMOOTH): value-noise + 2 octaves (no hard cell edges)
                float n2 =
                    0.70f * valueNoise2D(x, y, 5, salt * 31) +   // big shapes (cell ~32px)
                        0.30f * valueNoise2D(x, y, 3, salt * 97);    // smaller breakup (cell ~8px)

                float patch = smoothstep(clumpE0, clumpE1, n2);
                patch = (float)Math.pow(patch, clumpPow);

                float clumpMul = patchLo + (patchHi - patchLo) * patch;

                float a = t * grain * clumpMul;
                if (a > 1f) a = 1f;

                pm.setColor(b.beltDustR, b.beltDustG, b.beltDustB, a);
                pm.drawPixel(x, y);
            }
        }

        com.badlogic.gdx.graphics.Texture tex = new com.badlogic.gdx.graphics.Texture(pm);
        tex.setFilter(
            com.badlogic.gdx.graphics.Texture.TextureFilter.Linear,
            com.badlogic.gdx.graphics.Texture.TextureFilter.Linear
        );
        tex.setWrap(
            com.badlogic.gdx.graphics.Texture.TextureWrap.ClampToEdge,
            com.badlogic.gdx.graphics.Texture.TextureWrap.ClampToEdge
        );
        pm.dispose();

        reg = new com.badlogic.gdx.graphics.g2d.TextureRegion(tex);
        beltDustCache.put(b, reg);
        return reg;
    }

// -------------------- Smooth LOD (stable + fade, no popping) --------------------

    private static final float[] LOD_Z = { 1f, 2f, 4f, 8f, 16f, 32f };
    private static final float[] LOD_S = { 1f, 2f, 4f, 8f, 16f, 24f }; // matches your current top stride
    private static final LodParams LOD_TMP = new LodParams();

    private static float log2(float v) {
        return (float)(Math.log(v) / Math.log(2.0));
    }

    private static final class LodParams {
        float density;     // 0..1  (fraction kept)
        float fadeWidth;   // 0..1  (probability band width)
        float sizeBoost;   // smoothly blended boost
    }

    /**
     * Continuous LOD mapping from zoom -> density (kept fraction) + fade band + size boost.
     * - density changes smoothly => no popping
     * - fadeWidth creates a dithered cross-fade around the boundary
     */
    private static LodParams lodForZoom(float zoom) {
        // Reuse one instance (render thread only)
        LodParams p = LOD_TMP;

        // Keep your epsilon behavior (avoids boundary thrash).
        final float eps = 0.06f;
        float z = Math.max(0.0001f, zoom - eps);

        // Clamp to table range
        if (z <= LOD_Z[0]) {
            float strideF = LOD_S[0];
            p.density   = 1f / strideF;
            p.fadeWidth = 0.02f;
            p.sizeBoost = lodSizeBoostForStride((int)LOD_S[0]);
            return p;
        }
        if (z >= LOD_Z[LOD_Z.length - 1]) {
            float strideF = LOD_S[LOD_S.length - 1];
            p.density   = 1f / strideF;
            p.fadeWidth = Math.min(0.05f, 0.01f + 0.04f * p.density);
            p.sizeBoost = lodSizeBoostForStride((int)LOD_S[LOD_S.length - 1]);
            return p;
        }

        // Find segment in zoom table (log-space interpolation feels nicest)
        int seg = 0;
        while (seg + 1 < LOD_Z.length && z > LOD_Z[seg + 1]) seg++;

        float z0 = LOD_Z[seg];
        float z1 = LOD_Z[seg + 1];
        float s0 = LOD_S[seg];
        float s1 = LOD_S[seg + 1];

        float t = (log2(z) - log2(z0)) / (log2(z1) - log2(z0));
        if (t < 0f) t = 0f;
        if (t > 1f) t = 1f;

        float strideF = s0 + (s1 - s0) * t;     // continuous stride
        p.density = 1f / strideF;

        p.fadeWidth = Math.min(0.05f, 0.01f + 0.04f * p.density);

        float b0 = lodSizeBoostForStride((int)s0);
        float b1 = lodSizeBoostForStride((int)s1);
        p.sizeBoost = b0 + (b1 - b0) * t;

        return p;
    }

    private static float smoothstep01(float x) {
        if (x <= 0f) return 0f;
        if (x >= 1f) return 1f;
        return x * x * (3f - 2f * x);
    }

    /**
     * Returns per-asteroid alpha in [0..1] for a continuous density.
     * Uses a stable hash u in [0..1). Alpha is 1 below (density - w), 0 above (density + w),
     * and smoothly fades across the band.
     */
    private static float lodAlpha(int asteroidIndex, int salt, float density, float fadeWidth) {
        // stable u in [0..1)
        int h = mix32(asteroidIndex ^ salt);
        long u32 = h & 0xffff_ffffL;
        float u = (u32) / 4294967296f; // 2^32

        float inner = density - fadeWidth;
        float outer = density + fadeWidth;

        if (inner < 0f) inner = 0f;
        if (outer > 1f) outer = 1f;

        if (u <= inner) return 1f;
        if (u >= outer) return 0f;

        float x = (u - inner) / Math.max(1e-6f, (outer - inner));
        // 1 -> 0 across band
        return 1f - smoothstep01(x);
    }

    private static float beltDustAlphaForZoom(float zoom) {
        // In your camera: bigger zoom => zoomed OUT.
        // Ramp dust from subtle -> strong across a useful zoom band.
        final float z0 = 1.5f;   // start showing dust
        final float z1 = 10.0f;  // full dust by here

        float t = (zoom - z0) / (z1 - z0);
        if (t < 0f) t = 0f;
        if (t > 1f) t = 1f;

        // smoothstep
        t = t * t * (3f - 2f * t);

        final float aMin = 0.40f;
        final float aMax = 0.40f;

        return aMin + (aMax - aMin) * t;
    }


    /**
     * Draw a single “dust ring” impostor under/over the belt.
     * Costs ~1 draw call and hides gaps when stride is big.
     */

    private void drawBeltDust(SolarMapRuntime.BodyRt b, float orbitAng, float alphaMul) {
        TextureRegion reg = getBeltDust(b);

        float outer = b.beltRadius + b.beltWidth * 0.5f;
        float diam = Math.max(64f, outer * 2f);

        diam *= (1.0f / (1.0f - 0.04f));

        float x = b.x - diam * 0.5f;
        float y = b.y - diam * 0.5f;

        // Save state
        oldXform.set(batch.getTransformMatrix());
        com.badlogic.gdx.graphics.Color old = batch.getColor();
        float or = old.r, og = old.g, ob = old.b, oa = old.a;

        // Build transform: orbit rotation + optional tilt squash (wrap belts)
        tmpXform.idt();
        tmpXform.translate(b.x, b.y, 0f);

        float orbitDeg = (float) Math.toDegrees(orbitAng);
        tmpXform.rotate(0f, 0f, 1f, orbitDeg);

        if (b.beltWrap) {
            float tiltDeg = (float) Math.toDegrees(b.beltTiltDirRad);
            tmpXform.rotate(0f, 0f, 1f, tiltDeg);
            tmpXform.scale(1f, Math.max(0.10f, b.beltTiltCos), 1f);
            tmpXform.rotate(0f, 0f, 1f, -tiltDeg);
        }

        tmpXform.translate(-b.x, -b.y, 0f);

        // Draw once under transform
        batch.flush();
        batch.setTransformMatrix(tmpXform);
        batch.setColor(1f, 1f, 1f, alphaMul);
        batch.draw(reg, x, y, diam, diam);
        batch.flush();

        // Restore state
        batch.setTransformMatrix(oldXform);
        batch.setColor(or, og, ob, oa);
    }

    private void renderBeltsStage(String layer, float left, float right, float bottom, float top) {
        if (runtime == null) return;

        SolarMapRuntime.BodyRt[] arr;
        if (layerEq(layer, "behind")) {
            arr = beltsBehindSorted;
        } else if (layerEq(layer, "front")) {
            arr = beltsFrontSorted;
        } else {
            // You currently don't need "between" in a full-stage pass;
            // between is rendered per-parent via renderBeltsStageForParent.
            return;
        }

        for (int i = 0; i < arr.length; i++) {
            SolarMapRuntime.BodyRt b = arr[i];
            if (b == null) continue;
            if (!beltVisible(b, left, right, bottom, top)) continue;
            renderBeltBody(b, left, right, bottom, top);
        }
    }



    private void renderBeltsStageForParent(String layer, String parentId,
                                           float left, float right, float bottom, float top) {
        if (runtime == null) return;
        if (!layerEq(layer, "between")) return;
        if (parentId == null) return;

        SolarMapRuntime.BodyRt[] arr = beltsBetweenByParent.get(parentId);
        if (arr == null || arr.length == 0) return;

        for (int i = 0; i < arr.length; i++) {
            SolarMapRuntime.BodyRt b = arr[i];
            if (b == null) continue;
            if (!beltVisible(b, left, right, bottom, top)) continue;
            renderBeltBody(b, left, right, bottom, top);
        }
    }

    private void renderDecorations(SolarMapRuntime.BodyRt b, boolean frontPass,
                                   float left, float right, float bottom, float top,
                                   boolean skipForcedBehind)
    {
        if (b.decorations == null || b.decorations.length == 0) return;

        int n = b.decorations.length;
        if (decoUsedMarks.length < n) {
            decoUsedMarks = new int[Math.max(n, decoUsedMarks.length * 2 + 8)];
        }
        int stamp = ++decoUsedStamp;
        if (stamp == Integer.MAX_VALUE) {
            Arrays.fill(decoUsedMarks, 0);
            decoUsedStamp = 1;
            stamp = 1;
        }

        for (int step = 0; step < n; step++) {
            int pick = -1;
            float pickR = 0f;

            for (int i = 0; i < n; i++) {
                if (decoUsedMarks[i] == stamp) continue;
                SolarMapRuntime.DecorationRt d = b.decorations[i];

                if (d.forceBehindBody) {
                    if (frontPass) continue; // NEVER draw in front pass
                } else if (!d.wrap) {
                    if (frontPass) continue;
                    if (!d.renderBehind) continue;
                }

                if (pick == -1) { pick = i; pickR = d.radius; }
                else {
                    if (!frontPass) { if (d.radius > pickR) { pick = i; pickR = d.radius; } }
                    else            { if (d.radius < pickR) { pick = i; pickR = d.radius; } }
                }
            }

            if (pick == -1) break;
            decoUsedMarks[pick] = stamp;

            SolarMapRuntime.DecorationRt d = b.decorations[pick];
            if (skipForcedBehind && frontPass && d.forceBehindBody) continue;

            float cx = b.x + b.pivotOffX * b.scale + d.offX;
            float cy = b.y + b.pivotOffY * b.scale + d.offY;

            float pad = DECOR_PAD;

            if (!d.isJet) {
                float inner = d.radius - pad;
                float outer = (d.radius + d.width) + pad;
                if (!annulusIntersectsRect(cx, cy, inner, outer, left, right, bottom, top)) continue;
            } else {
                // AABB cull for a tilted line “capsule” (approx)
                float halfW = d.width * 0.5f + pad;
                float halfL = d.jetHalfLen + pad;

                float ca = (float)Math.cos(d.jetTiltRad);
                float sa = (float)Math.sin(d.jetTiltRad);

                float extX = Math.abs(ca) * halfW + Math.abs(sa) * halfL;
                float extY = Math.abs(sa) * halfW + Math.abs(ca) * halfL;

                if (cx + extX < left || cx - extX > right || cy + extY < bottom || cy - extY > top) continue;
            }



            perf.decosDrawn++;

            Clusters.renderDecorationClusterPass(
                batch,
                cam.camera(),
                perf,
                timeSec,
                cam.zoom(),
                cx,
                cy,
                d,
                frontPass,
                decoVariantCache,
                decoCellCache,
                decoShadeCache
            );
        }
    }
    private static final class IntList {
        int[] a = new int[64];
        int n = 0;

        void add(int v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, a.length * 2);
            a[n++] = v;
        }
    }
    private BeltCellCache beltCells(SolarMapRuntime.BodyRt b) {
        if (b == null || b.asteroids == null || b.asteroidVariants == null) return null;

        BeltCellCache c = beltCellCache.get(b);
        if (c == null) {
            c = new BeltCellCache();
            c.cellShift = 9; // 512
            c.cellSize = (float)(1 << c.cellShift);
            beltCellCache.put(b, c);
        }

        int variantCount = b.asteroidVariants.length;
        if (c.astRef == b.asteroids && c.variantCount == variantCount && !c.indicesByCellByVariant.isEmpty()) return c;

        c.indicesByCellByVariant.clear();
        c.astRef = b.asteroids;
        c.variantCount = variantCount;

        // temp: key -> IntList[variant]
        LongMap<IntList[]> tmp = new LongMap<>();

        for (int i = 0; i < b.asteroids.length; i++) {
            SolarMapRuntime.AsteroidRt a = b.asteroids[i];
            if (a == null) continue;

            int v = a.variant;
            if (v < 0 || v >= variantCount) continue;

            float x = a.ox;
            float y = a.oy;

            int cx = (int)Math.floor(x / c.cellSize);
            int cy = (int)Math.floor(y / c.cellSize);

            long key = packCell(cx, cy);

            IntList[] lists = tmp.get(key);
            if (lists == null) {
                lists = new IntList[variantCount];
                tmp.put(key, lists);
            }
            IntList list = lists[v];
            if (list == null) list = (lists[v] = new IntList());
            list.add(i);
        }

        // freeze: key -> int[variant][]
        for (LongMap.Entry<IntList[]> e : tmp.entries()) {
            IntList[] lists = e.value;
            int[][] frozen = new int[variantCount][];
            for (int v = 0; v < variantCount; v++) {
                IntList list = lists[v];
                frozen[v] = (list == null) ? null : java.util.Arrays.copyOf(list.a, list.n);
            }
            c.indicesByCellByVariant.put(e.key, frozen);
        }

        return c;
    }


    private static final class BeltCellCache {
        SolarMapRuntime.AsteroidRt[] astRef;
        int variantCount;
        int cellShift;
        float cellSize;

        // key -> [variant] -> int[] asteroid indices
        LongMap<int[][]> indicesByCellByVariant = new LongMap<>();
    }

    @Override
    public void render(GameContext ctx, float alpha) {
        long r0 = com.badlogic.gdx.utils.TimeUtils.nanoTime();
        Gdx.gl.glClearColor(0f, 0f, 0f, 1f); // IMPORTANT alpha = 1
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        perf.resetPerFrameCounters();
        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.RENDER_TOTAL);

        stats.beginFrame();
        viewport.apply();

        OrthographicCamera oc = cam.camera();
        float halfW = oc.viewportWidth * oc.zoom * 0.5f;
        float halfH = oc.viewportHeight * oc.zoom * 0.5f;

        float left   = oc.position.x - halfW;
        float right  = oc.position.x + halfW;
        float bottom = oc.position.y - halfH;
        float top    = oc.position.y + halfH;

        // GPU timing (optional, safe)
        if (gpuTimer != null && gpuTimer.supported()) {
            gpuTimer.begin();
        }

        batch.setProjectionMatrix(cam.camera().combined);
        batch.begin();
        batch.enableBlending();

        // 1) build + draw infinite space background (CPU-side build first)
        perf.begin(PerfProbe.Stage.BG);

// draw fixed background in screen space
        batch.flush();
        hudProj.setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        batch.setProjectionMatrix(hudProj);
        starfield.renderScreen(batch, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());

// restore world projection
        batch.flush();
        batch.setProjectionMatrix(cam.camera().combined);

        perf.end(PerfProbe.Stage.BG);


        // 2) orbit lines
        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.ORBITS);
        renderOrbitLines();
        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.ORBITS);

        // 3) bodies + belts + decorations
        final com.badlogic.gdx.graphics.Color old = batch.getColor();
        final float oldR = old.r, oldG = old.g, oldB = old.b, oldA = old.a;

        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.BELTS_BEHIND);
        renderBeltsStage("behind", left, right, bottom, top);
        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.BELTS_BEHIND);

        perf.begin(PerfProbe.Stage.BODIES);

        for (int bi = 0, bn = runtime.normalBodies.size(); bi < bn; bi++) {
            SolarMapRuntime.BodyRt b = runtime.normalBodies.get(bi);
            if (b == null) continue;

            boolean visible = Bodies.isVisible(b, left, right, bottom, top);

            if (visible) {
                perf.begin(PerfProbe.Stage.DECOR_BEHIND);
                renderDecorations(b, false, left, right, bottom, top, false);
                perf.end(PerfProbe.Stage.DECOR_BEHIND);
            }

            perf.begin(PerfProbe.Stage.BELTS_BETWEEN);
            renderBeltsStageForParent("between", b.id, left, right, bottom, top);
            perf.end(PerfProbe.Stage.BELTS_BETWEEN);

            perf.begin(PerfProbe.Stage.PLANETS);

            if (visible) {
                batch.setColor(oldR, oldG, oldB, oldA);
                Bodies.renderBodySprite(batch, b, timeSec);
            }

            perf.end(PerfProbe.Stage.PLANETS);

            if (visible) {
                perf.begin(PerfProbe.Stage.DECOR_FRONT);
                renderDecorations(b, true, left, right, bottom, top, /*skipForcedBehind=*/true);
                perf.end(PerfProbe.Stage.DECOR_FRONT);
            }
        }


        perf.end(PerfProbe.Stage.BODIES);


        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.BELTS_FRONT);
        renderBeltsStage("front", left, right, bottom, top);
        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.BELTS_FRONT);

        batch.setColor(oldR, oldG, oldB, oldA);
        batch.end();

        // SpriteBatch counters
        perf.sampleSpriteBatch(batch);

        // End/resolve GPU timer (non-stalling read)
        if (gpuTimer != null && gpuTimer.supported()) {
            gpuTimer.end();
            gpuTimer.resolve();
        }
        // --- screenshot capture (world only, no HUD, no UI) ---
        if (space.girlboss.tcmg.core.debug.DebugScreenshot.consumeRequested()) {
            String bodyId = (lastFollowTarget == null) ? null : lastFollowTarget.id;

            // Force camera onto follow target for the capture (guaranteed framing)
            if (lastFollowTarget != null) {
                float tx = lastFollowTarget.x + lastFollowTarget.pivotOffX * lastFollowTarget.scale;
                float ty = lastFollowTarget.y + lastFollowTarget.pivotOffY * lastFollowTarget.scale;
                cam.centerOn(tx, ty);
                cam.applyLogical();
            }

            // IMPORTANT: capture after world has been drawn (batch.end already happened)
            space.girlboss.tcmg.core.debug.DebugScreenshot.captureNow(bodyId, cam.zoom(), viewport);
        }

        // --- debug overlay (instrumented) ---
        if (showDebug && debugFont != null && !space.girlboss.tcmg.core.debug.DebugFlags.hideDebugHudOnce) {
            perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.DEBUG_TEXT);

            hudProj.setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            batch.setProjectionMatrix(hudProj);


            batch.begin();
            threadHud.update(com.badlogic.gdx.utils.TimeUtils.nanoTime());

            // (see next section) call the new HUD drawing code here
            drawPerfHud();

            if (space.girlboss.tcmg.core.debug.DebugFlags.solarTour) {
                debugFont.draw(batch, tour.statusLine(), 10, Gdx.graphics.getHeight() - 30);
            }

            batch.end();

            perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.DEBUG_TEXT);
        }
        space.girlboss.tcmg.core.debug.DebugFlags.hideDebugHudOnce = false;

        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.RENDER_TOTAL);

        long r1 = com.badlogic.gdx.utils.TimeUtils.nanoTime();
        stats.setRenderMsLast((r1 - r0) / 1_000_000f);
    }

    private void drawPerfHud() {

        String gpuMs = "n/a";
        if (gpuTimer != null && gpuTimer.supported()) {
            float v = gpuTimer.lastGpuMs();
            if (v >= 0f) gpuMs = String.format(java.util.Locale.ROOT, "%.2fms", v);
        }

        int y = Gdx.graphics.getHeight() - 10;
        int x = 10;
        int lh = 16;
        if (origin != null) {
            debugFont.draw(batch,
                String.format(java.util.Locale.ROOT,
                    "Origin (%.0f, %.0f) | Cam (%.1f, %.1f) | Zoom %.2f",
                    origin.originPxX(), origin.originPxY(),
                    cam.x(), cam.y(),
                    cam.zoom()
                ),
                x, y
            );
            y -= lh;
        }
        // Line 1: headline
        debugFont.draw(batch,
            "FPS " + Gdx.graphics.getFramesPerSecond() +
                " | dtMax " + (int)(stats.getDtMax() * 1000f) + "ms" +
                " | ticks/s " + stats.getTicksLastSecond(),
            x, y
        );
        y -= lh;

        // Line 2: CPU totals
        debugFont.draw(batch,
            "CPU tick(avg) " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK) + "ms" +
                " | CPU render(avg) " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.RENDER_TOTAL) + "ms" +
                " | GPU " + gpuMs,
            x, y
        );
        y -= lh;

        // Line 3: stage breakdown
        debugFont.draw(batch,
            "BG " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.BG) + "ms" +
                " | Orbits " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.ORBITS) + "ms" +
                " | BeltsB " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.BELTS_BEHIND) + "ms" +
                " | Bodies " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.BODIES) + "ms" +
                " | BeltsF " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.BELTS_FRONT) + "ms" +
                " | HUD " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.DEBUG_TEXT) + "ms",
            x, y
        );
        y -= lh;
        debugFont.draw(batch,
            "DecorB " + (int)perf.avgMs(PerfProbe.Stage.DECOR_BEHIND) + "ms" +
                " | Between " + (int)perf.avgMs(PerfProbe.Stage.BELTS_BETWEEN) + "ms" +
                " | Planets " + (int)perf.avgMs(PerfProbe.Stage.PLANETS) + "ms" +
                " | DecorF " + (int)perf.avgMs(PerfProbe.Stage.DECOR_FRONT) + "ms",
            x, y
        );
        y -= lh;

        // Line 4: draw-call pressure & batching
        debugFont.draw(batch,
            "DrawCalls " + perf.drawCalls +
                " | MaxSpritesInBatch " + perf.spritesInBatchPeak,
            x, y
        );
        y -= lh;

        debugFont.draw(batch,
            "Planets " + perf.planetsDrawn +
                " | Decos " + perf.decosDrawn +
                " | DecoAst " + perf.decoAsteroidsDrawn +
                " | BeltAst " + perf.beltAsteroidsDrawn,
            x, y
        );
        y -= lh;

        // Line 5: memory/GC (desktop JVM only)
        debugFont.draw(batch,
            "Heap " + perf.usedHeapMB + "/" + perf.heapMaxMB + "MB" +
                " | GC +" + perf.gcCountDelta + " (" + perf.gcTimeDeltaMs + "ms)",
            x, y
        );
        y -= lh;
        debugFont.draw(batch,
            "Threads " + threadHud.liveThreads + " | (top CPU threads over ~1s):",
            x, y
        );
        y -= lh;

        for (int i = 0; i < threadHud.topLines.length; i++) {
            debugFont.draw(batch, "  " + threadHud.topLines[i], x, y);
            y -= lh;
        }
        var t = space.girlboss.tcmg.core.debug.DebugHooks.tweaks;
        if (t != null) {
            // Put it under your perf HUD
            float startX = 10;
            float startY = y;       // continue where perf HUD ended
            float lineH  = 16;
            t.render(batch, debugFont, startX, startY, lineH);
        }

    }
    private void renderOrbitLines() {
        Orbits.renderOrbitLines(runtime, batch, cam, px);
    }

    private void renderBeltAll(SolarMapRuntime.BodyRt b, float left, float right, float bottom, float top) {
        if (b == null || b.asteroids == null || b.asteroidVariants == null) return;

        final float cx = b.x, cy = b.y;

        final float orbitAng = b.beltOrbitPhaseRad + (float)Math.toRadians(timeSec * b.beltOrbitDegPerSec);

        // Orbit rotation precompute
        final float oCa = (float)Math.cos(orbitAng);
        final float oSa = (float)Math.sin(orbitAng);

        final float pad = BELT_PAD;
        final float L = left - pad, R = right + pad, B = bottom - pad, T = top + pad;

        BeltCellCache cells = beltCells(b);
        if (cells == null) return;

        // Non-wrap path => no tilt in view->local
        computeBeltLocalAabb(b, left, right, bottom, top, orbitAng, /*withTilt=*/false, pad, beltAabb4);

        int cX0 = (int)Math.floor(beltAabb4[0] / cells.cellSize);
        int cX1 = (int)Math.floor(beltAabb4[1] / cells.cellSize);
        int cY0 = (int)Math.floor(beltAabb4[2] / cells.cellSize);
        int cY1 = (int)Math.floor(beltAabb4[3] / cells.cellSize);

        // Smooth LOD params (NO popping)
        LodParams lp = lodForZoom(cam.zoom());
        final float lodBoost = lp.sizeBoost;
        final int salt = beltLodSalt(b);

        final TextureRegion[] variants = b.asteroidVariants;

        for (int cyCell = cY0; cyCell <= cY1; cyCell++) {
            for (int cxCell = cX0; cxCell <= cX1; cxCell++) {

                int[][] byV = cells.indicesByCellByVariant.get(packCell(cxCell, cyCell));
                if (byV == null) continue;

                for (int v = 0; v < variants.length; v++) {
                    int[] idxArr = byV[v];
                    if (idxArr == null || idxArr.length == 0) continue;

                    TextureRegion reg = variants[v];
                    if (reg == null) continue;

                    final float tw = reg.getRegionWidth();
                    final float th = reg.getRegionHeight();

                    for (int p = 0; p < idxArr.length; p++) {
                        final int aIdx = idxArr[p];

                        // smooth density alpha
                        final float aLod = lodAlpha(aIdx, salt, lp.density, lp.fadeWidth);
                        if (aLod <= 0f) continue;

                        final SolarMapRuntime.AsteroidRt a = b.asteroids[aIdx];
                        if (a == null) continue;

                        // orbit rotate into world-local
                        final float ox = a.ox * oCa - a.oy * oSa;
                        final float oy = a.ox * oSa + a.oy * oCa;

                        final float ax = cx + ox;
                        final float ay = cy + oy;

                        // cheap point cull (use center; sprite extents are small relative to pad)
                        if (ax < L || ax > R || ay < B || ay > T) continue;

                        final float w = tw * a.scale * lodBoost;
                        final float h = th * a.scale * lodBoost;

                        final float x = ax - w * 0.5f;
                        final float y = ay - h * 0.5f;

                        final float rotDeg =
                            (a.spinPhaseDeg + (timeSec * a.spinDegPerSec) + b.clusterSpriteTiltDeg) % 360f;

                        // Apply LOD fade via alpha without stomping other pipeline state permanently
                        // (If you prefer: pre-multiply existing batch alpha instead.)
                        com.badlogic.gdx.graphics.Color c = batch.getColor();
                        float or = c.r, og = c.g, ob = c.b, oa = c.a;

                        batch.setColor(or, og, ob, oa * aLod);
                        batch.draw(reg, x, y, w * 0.5f, h * 0.5f, w, h, 1f, 1f, rotDeg);
                        batch.setColor(or, og, ob, oa);

                        perf.beltAsteroidsDrawn++;
                    }
                }
            }
        }
    }

    private void renderBeltPass(SolarMapRuntime.BodyRt b, boolean frontPass,
                                float left, float right, float bottom, float top) {
        if (b.asteroids == null || b.asteroidVariants == null) return;

        final float cx = b.x, cy = b.y;
        final float orbitAng = b.beltOrbitPhaseRad + (float)Math.toRadians(timeSec * b.beltOrbitDegPerSec);

        final int stride = beltStrideForZoom(cam.zoom());
        final float lodBoost = lodSizeBoostForStride(stride);
        final int salt = beltLodSalt(b);

        final float pad = BELT_PAD;
        final float L = left - pad, R = right + pad, B = bottom - pad, T = top + pad;

        BeltCellCache cells = beltCells(b);
        if (cells == null) return;

        // WRAP path => include tilt in view->local AABB (inverse squash)
        computeBeltLocalAabb(b, left, right, bottom, top, orbitAng, /*withTilt=*/true, pad, beltAabb4);

        int cX0 = (int)Math.floor(beltAabb4[0] / cells.cellSize);
        int cX1 = (int)Math.floor(beltAabb4[1] / cells.cellSize);
        int cY0 = (int)Math.floor(beltAabb4[2] / cells.cellSize);
        int cY1 = (int)Math.floor(beltAabb4[3] / cells.cellSize);

        // Orbit rotation
        final float oCa = (float)Math.cos(orbitAng);
        final float oSa = (float)Math.sin(orbitAng);

        // Split-space rotation (by -wrapSplitRad)
        final float sCa = (float)Math.cos(-b.beltWrapSplitRad);
        final float sSa = (float)Math.sin(-b.beltWrapSplitRad);

        // Tilt projection: rotate by -tiltDirRad, squash Y, rotate back by +tiltDirRad
        final float tCa = (float)Math.cos(-b.beltTiltDirRad);
        final float tSa = (float)Math.sin(-b.beltTiltDirRad);
        final float tCaInv = (float)Math.cos(b.beltTiltDirRad);
        final float tSaInv = (float)Math.sin(b.beltTiltDirRad);
        final float squash = Math.max(0.10f, b.beltTiltCos);

        // Hysteresis band for split so it doesn't flip at ys≈0
        final float eps = 1.0f;

        final TextureRegion[] variants = b.asteroidVariants;

        for (int cyCell = cY0; cyCell <= cY1; cyCell++) {
            for (int cxCell = cX0; cxCell <= cX1; cxCell++) {

                int[][] byV = cells.indicesByCellByVariant.get(packCell(cxCell, cyCell));
                if (byV == null) continue;

                for (int v = 0; v < variants.length; v++) {
                    int[] idxArr = byV[v];
                    if (idxArr == null) continue;

                    TextureRegion reg = variants[v];
                    float tw = reg.getRegionWidth();
                    float th = reg.getRegionHeight();

                    for (int p = 0; p < idxArr.length; p++) {
                        int aIdx = idxArr[p];
                        if (!keepByLod(aIdx, stride, salt)) continue;

                        SolarMapRuntime.AsteroidRt a = b.asteroids[aIdx];
                        if (a == null) continue;

                        // sprite size
                        float w = tw * a.scale * lodBoost;
                        float h = th * a.scale * lodBoost;

                        // 1) orbit rotate (a.ox, a.oy) by orbitAng -> (x1, y1)
                        final float x1 = a.ox * oCa - a.oy * oSa;
                        final float y1 = a.ox * oSa + a.oy * oCa;

                        // 2) split-space rotate by -wrapSplitRad -> (xs, ys)
                        final float ys = x1 * sSa + y1 * sCa;

                        // front/back decision (stable)
                        boolean isFront;
                        if (ys <= -eps) isFront = true;
                        else if (ys >= eps) isFront = false;
                        else isFront = (mix32(aIdx ^ salt) & 1) == 0;

                        if (isFront != frontPass) continue;

                        // 3) tilt projection
                        // rotate by -tiltDirRad -> (xt, yt)
                        float xt = x1 * tCa - y1 * tSa;
                        float yt = x1 * tSa + y1 * tCa;

                        // squash
                        yt *= squash;

                        // rotate back by +tiltDirRad -> (x3, y3)
                        final float x3 = xt * tCaInv - yt * tSaInv;
                        final float y3 = xt * tSaInv + yt * tCaInv;

                        // world pos
                        final float ax = cx + x3;
                        final float ay = cy + y3;

                        // view cull
                        if (ax < L || ax > R || ay < B || ay > T) continue;

                        float x = ax - w * 0.5f;
                        float y = ay - h * 0.5f;

                        float rotDeg = (a.spinPhaseDeg + (timeSec * a.spinDegPerSec) + b.clusterSpriteTiltDeg) % 360f;

                        batch.draw(reg, x, y, w * 0.5f, h * 0.5f, w, h, 1f, 1f, rotDeg);
                        perf.beltAsteroidsDrawn++;
                    }
                }
            }
        }
    }

    private static boolean beltVisible(SolarMapRuntime.BodyRt b,
                                       float left, float right, float bottom, float top) {
        float inner = b.beltRadius - BELT_PAD;
        float outer = (b.beltRadius + b.beltWidth) + BELT_PAD;
        return annulusIntersectsRect(b.x, b.y, inner, outer, left, right, bottom, top);
    }

    @Override
    public void resize(GameContext ctx, int width, int height) {
        if (viewport != null) {
            viewport.update(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight(), false);
        }
    }
}
