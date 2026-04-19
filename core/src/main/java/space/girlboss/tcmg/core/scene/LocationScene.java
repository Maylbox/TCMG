package space.girlboss.tcmg.core.scene;

import com.badlogic.gdx.*;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.viewport.Viewport;
import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.build.BuildState;
import space.girlboss.tcmg.core.render.*;
import space.girlboss.tcmg.core.world.TileGrid;
import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.core.econ.*;
import space.girlboss.tcmg.registries.ResourceId;

public final class LocationScene implements Scene {

    private static final int TILE_SIZE = 16;
    private static final int VIEW_TILES_X = 80;
    private static final int VIEW_TILES_Y = 45;
    private int pruneTicker = 0;
    private static final float PAN_SPEED_UNITS_PER_SEC = 600f;
    private static final float[] ZOOMS = {
        0.25f,
        0.50f,
        1.00f,
        2.00f,
        4.00f,
        8.00f,
        16.00f
    };
    private float lastZoom = Float.NaN;
    private float lastCamX = Float.NaN, lastCamY = Float.NaN;
    private float maxZoomByWorld = 16f;
    private final long seed;
    private final space.girlboss.tcmg.core.world.LocationWorld world;
    private final LocationDef def;
    private static final ResourceId BUILD_CONFIRM = ResourceId.of("base", "build_confirm");

    private SpriteBatch batch;
    private PixelCamera cam;
    private Viewport viewport;
    private ResourceId planetId;
    private PlanetEconRuntime econ;
    private TileRenderer renderer;
    private InputMultiplexer multiplexer;
    private PlaceableRenderer placeableRenderer;
    private VoidBiomeRenderer voidRenderer;

    // --- debug / perf ---
    private final space.girlboss.tcmg.core.debug.PerfProbe perf = new space.girlboss.tcmg.core.debug.PerfProbe();
    private final space.girlboss.tcmg.core.debug.FrameStats stats = new space.girlboss.tcmg.core.debug.FrameStats();
    private final space.girlboss.tcmg.core.debug.ThreadCpuSampler threadHud =
        new space.girlboss.tcmg.core.debug.ThreadCpuSampler(6, 1.0f);

    private space.girlboss.tcmg.core.debug.GpuTimerQuery gpuTimer; // optional
    private com.badlogic.gdx.graphics.g2d.BitmapFont debugFont;
    private boolean showDebug = true;

    // if you don’t already have a HUD projection matrix in LocationScene:
    private final com.badlogic.gdx.math.Matrix4 hudProj = new com.badlogic.gdx.math.Matrix4();

    public OrthographicCamera camera() { return cam.camera(); }
    public Viewport viewport() { return viewport; }
    public int tileSize() { return 16; }
    public TileGrid world() { return world.tiles; }
    public InputProcessor inputProcessor() { return multiplexer; }
    public space.girlboss.tcmg.core.world.LocationWorld locationWorld() { return world; }


    public LocationScene(long seed, space.girlboss.tcmg.core.world.LocationWorld world, LocationDef def) {
        this.seed = seed;
        this.world = world;
        this.def = def;
    }

    @Override
    public void onEnter(GameContext ctx) {
        pruneTicker = 0;
        batch = new SpriteBatch();

        // --- debug init (same as SolarMap) ---
        debugFont = new com.badlogic.gdx.graphics.g2d.BitmapFont();
        gpuTimer = new space.girlboss.tcmg.core.debug.GpuTimerQuery(3);

        float viewW = VIEW_TILES_X * TILE_SIZE;
        float viewH = VIEW_TILES_Y * TILE_SIZE;

        cam = new PixelCamera(viewW, viewH);

        viewport = new com.badlogic.gdx.utils.viewport.ExtendViewport(viewW, viewH, cam.camera());
        viewport.update(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true);

        renderer = new TileRenderer(TILE_SIZE);
        voidRenderer = new VoidBiomeRenderer(TILE_SIZE);
        placeableRenderer = new PlaceableRenderer(TILE_SIZE);

        // --- center camera on map, not viewport ---
        float worldWpx = world.tiles.width * TILE_SIZE;
        float worldHpx = world.tiles.height * TILE_SIZE;

        // maximum zoom so the visible rect still fits in the world
        maxZoomByWorld = Math.min(worldWpx / viewW, worldHpx / viewH);

        // keep your designed cap too
        maxZoomByWorld = Math.min(maxZoomByWorld, ZOOMS[ZOOMS.length - 1]);

        // safety: if world is tiny, avoid 0/negative
        if (maxZoomByWorld < ZOOMS[0]) maxZoomByWorld = ZOOMS[0];

        cam.centerOn(worldWpx * 0.5f, worldHpx * 0.5f);
        float marginPx = 2f * TILE_SIZE;
        cam.setWorldBounds(worldWpx, worldHpx, marginPx);

        // INPUT
        multiplexer = new InputMultiplexer();

        // --- NEW: same debug input stack as SolarMap ---
        multiplexer.addProcessor(new space.girlboss.tcmg.core.debug.DebugInput());
        multiplexer.addProcessor(new InputAdapter() {
            @Override public boolean keyDown(int keycode) {
                if (space.girlboss.tcmg.core.debug.DebugHooks.tweaks != null) {
                    return space.girlboss.tcmg.core.debug.DebugHooks.tweaks.keyDown(keycode);
                }
                return false;
            }
        });

        // --- your existing processors (unchanged) ---
        multiplexer.addProcessor(new InputAdapter() {
            @Override
            public boolean keyDown(int keycode) {
                if (keycode != Input.Keys.ESCAPE) return false;

                BuildState bs = ctx.state(BuildState.class, BuildState::new);

                if (bs.selectedPlaceable != null) {
                    bs.selectedPlaceable = null;
                    bs.hoverTx = Integer.MIN_VALUE;
                    bs.hoverTy = Integer.MIN_VALUE;
                    bs.hoverValid = false;

                    System.out.println("[Build] canceled (ESC)");
                    return true; // consume ESC
                }

                return false;
            }

            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                // Optional: right click cancels build mode
                if (button != Input.Buttons.RIGHT) return false;

                BuildState bs = ctx.state(BuildState.class, BuildState::new);
                if (bs.selectedPlaceable == null) return false;

                bs.selectedPlaceable = null;
                bs.hoverTx = Integer.MIN_VALUE;
                bs.hoverTy = Integer.MIN_VALUE;
                bs.hoverValid = false;

                System.out.println("[Build] canceled (RMB)");
                return true;
            }
        });

        multiplexer.addProcessor(new InputAdapter() {
            private final Vector3 tmp = new Vector3();

            @Override
            public boolean mouseMoved(int screenX, int screenY) {
                tmp.set(screenX, screenY, 0f);
                viewport.unproject(tmp);

                BuildState bs = ctx.state(BuildState.class, BuildState::new);
                if (bs.selectedPlaceable == null) {
                    bs.hoverTx = Integer.MIN_VALUE;
                    bs.hoverTy = Integer.MIN_VALUE;
                    bs.hoverValid = false;
                    return false;
                }

                int tx = (int)Math.floor(tmp.x / TILE_SIZE);
                int ty = (int)Math.floor(tmp.y / TILE_SIZE);

                bs.hoverTx = tx;
                bs.hoverTy = ty;

                // bounds check
                if (tx < 0 || ty < 0 || tx >= world.tiles.width || ty >= world.tiles.height) {
                    bs.hoverValid = false;
                    return false;
                }

                PlaceableDef pdef = ctx.registries().view(PlaceableDef.class).get(bs.selectedPlaceable);
                if (pdef == null) {
                    bs.hoverValid = false;
                    return false;
                }

                bs.hoverValid = world.placeables.canPlace(tx, ty, pdef);
                return false;
            }
        });

        // (keep your big drag-selection adapter unchanged)
        multiplexer.addProcessor(new InputAdapter() {
            private final Vector3 tmp = new Vector3();

            private void screenToTile(int screenX, int screenY, BuildState bs) {
                tmp.set(screenX, screenY, 0f);
                viewport.unproject(tmp);

                int tx = (int)Math.floor(tmp.x / TILE_SIZE);
                int ty = (int)Math.floor(tmp.y / TILE_SIZE);

                bs.hoverTx = tx;
                bs.hoverTy = ty;
            }

            private void recomputeDragGhosts(GameContext ctx, BuildState bs) {
                bs.dragValidAnchors.clear();
                bs.dragInvalidAnchors.clear();

                if (bs.selectedPlaceable == null) return;

                PlaceableDef pdef = ctx.registries().view(PlaceableDef.class).get(bs.selectedPlaceable);
                if (pdef == null) return;

                int x0 = Math.min(bs.dragStartTx, bs.dragEndTx);
                int x1 = Math.max(bs.dragStartTx, bs.dragEndTx);
                int y0 = Math.min(bs.dragStartTy, bs.dragEndTy);
                int y1 = Math.max(bs.dragStartTy, bs.dragEndTy);

                // step so multi-tile placeables don’t overlap each other in the drag grid
                int stepX = Math.max(1, pdef.footprint.w);
                int stepY = Math.max(1, pdef.footprint.h);

                // optional: clamp to world bounds
                x0 = Math.max(0, x0);
                y0 = Math.max(0, y0);
                x1 = Math.min(world.tiles.width  - 1, x1);
                y1 = Math.min(world.tiles.height - 1, y1);

                for (int ty = y0; ty <= y1; ty += stepY) {
                    for (int tx = x0; tx <= x1; tx += stepX) {
                        boolean ok = world.placeables.canPlace(tx, ty, pdef);
                        if (ok) {
                            bs.dragValidAnchors.add(tx); bs.dragValidAnchors.add(ty);
                        } else {
                            bs.dragInvalidAnchors.add(tx); bs.dragInvalidAnchors.add(ty);
                        }
                    }
                }
            }

            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (button != Input.Buttons.LEFT) return false;

                BuildState bs = ctx.state(BuildState.class, BuildState::new);
                if (bs.selectedPlaceable == null) return false;

                // start drag selection
                bs.dragSelecting = true;
                bs.requestCommit = false;
                bs.requestCancel = false;

                screenToTile(screenX, screenY, bs);
                bs.dragStartTx = bs.dragEndTx = bs.hoverTx;
                bs.dragStartTy = bs.dragEndTy = bs.hoverTy;

                recomputeDragGhosts(ctx, bs);

                // show confirm UI once selection exists (we can open on touchUp too; up to you)
                return true;
            }

            @Override
            public boolean touchDragged(int screenX, int screenY, int pointer) {
                BuildState bs = ctx.state(BuildState.class, BuildState::new);
                if (!bs.dragSelecting) return false;

                screenToTile(screenX, screenY, bs);
                bs.dragEndTx = bs.hoverTx;
                bs.dragEndTy = bs.hoverTy;

                recomputeDragGhosts(ctx, bs);
                return true;
            }

            @Override
            public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                if (button != Input.Buttons.LEFT) return false;

                BuildState bs = ctx.state(BuildState.class, BuildState::new);
                if (!bs.dragSelecting) return false;

                bs.dragSelecting = false;

                // open confirm UI if there is at least 1 valid anchor
                if (bs.dragValidAnchors.size > 0) {
                    openConfirmUiNearSelection(ctx, bs);
                } else {
                    // nothing placeable -> no UI
                    closeConfirmUi(ctx, bs);
                }
                return true;
            }
            private final Vector3 tmpScr = new Vector3();
            private final com.badlogic.gdx.math.Vector2 tmpUi = new com.badlogic.gdx.math.Vector2();

            private void openConfirmUiNearSelection(GameContext ctx, BuildState bs) {
                if (!bs.confirmUiOpen) {
                    ctx.ui().openScreen(BUILD_CONFIRM);
                    bs.confirmUiOpen = true;
                }

                int x1 = Math.max(bs.dragStartTx, bs.dragEndTx);
                int y1 = Math.max(bs.dragStartTy, bs.dragEndTy);

                float worldRightPx = (x1 + 1) * TILE_SIZE;
                float worldTopPx   = (y1 + 1) * TILE_SIZE;

                // World -> SCREEN (libGDX screen coords, origin bottom-left)
                tmpScr.set(worldRightPx, worldTopPx, 0f);
                viewport.project(tmpScr);

                int winX = (int) tmpScr.x;

                // Convert to window coords with origin TOP-left for UI
                int winY = Gdx.graphics.getHeight() - (int) tmpScr.y;

                // Window -> UI design coords via actual UiOverlay viewport
                if (ctx.ui().screenToUi(BUILD_CONFIRM, winX, winY, tmpUi)) {

                    // These MUST match your UiScreenFactory config
                    final float UI_SCALE = 1.5f;
                    final float PIVOT_X  = 1280f * 0.5f;
                    final float PIVOT_Y  = 0f;

                    final float BTN_W = 64f;
                    final float BTN_H = 64f;
                    final float GAP   = 76f;

                    // desired final position in *design* space (after scaling)
                    float desiredX = tmpUi.x + 12f;
                    float desiredY = tmpUi.y + 12f;

                    // clamp so it stays visible (account for scaled size!)
                    float maxX = 1280f - (BTN_W * UI_SCALE) - (GAP);      // room for both buttons
                    float maxY = 720f  - (BTN_H * UI_SCALE);

                    if (desiredX < 0f) desiredX = 0f;
                    if (desiredY < 0f) desiredY = 0f;
                    if (desiredX > maxX) desiredX = maxX;
                    if (desiredY > maxY) desiredY = maxY;

                    // inverse-scale around pivot so HexButtonWidget scaling lands on desiredX/Y
                    float preX = (desiredX - PIVOT_X) / UI_SCALE + PIVOT_X;
                    float preY = (desiredY - PIVOT_Y) / UI_SCALE + PIVOT_Y;

                    ctx.ui().setHexButtonPos(BUILD_CONFIRM, "btn_cancel", preX, preY);
                    ctx.ui().setHexButtonPos(BUILD_CONFIRM, "btn_accept", preX + (GAP / UI_SCALE), preY);

                } else {
                    ctx.ui().setHexButtonPos(BUILD_CONFIRM, "btn_cancel", 100f, 100f);
                    ctx.ui().setHexButtonPos(BUILD_CONFIRM, "btn_accept", 176f, 100f);
                }
            }

            private void closeConfirmUi(GameContext ctx, BuildState bs) {
                if (!bs.confirmUiOpen) return;

                ctx.ui().closeScreen(BUILD_CONFIRM);
                bs.confirmUiOpen = false;
            }
        });

        // Smooth zoom-to-cursor scroll (stepped target, smooth transition)
        multiplexer.addProcessor(new InputAdapter() {
            private final Vector3 tmp = new Vector3();

            @Override
            public boolean scrolled(float amountX, float amountY) {
                tmp.set(Gdx.input.getX(), Gdx.input.getY(), 0f);
                viewport.unproject(tmp);

                // Step from TARGET (stable while easing)
                float z = cam.zoomTarget();
                int i = closestZoomIndex(z);

                int dir = (amountY > 0f) ? +1 : -1;
                int next = clamp(i + dir, 0, ZOOMS.length - 1);

                float target = ZOOMS[next];
                if (target > maxZoomByWorld) target = maxZoomByWorld;

                cam.setZoomTarget(target, ZOOMS[0], maxZoomByWorld, tmp);
                return true;
            }

            private static int clamp(int v, int lo, int hi) {
                return Math.max(lo, Math.min(hi, v));
            }

            private static int closestZoomIndex(float z) {
                int best = 0;
                float bestD = Math.abs(ZOOMS[0] - z);
                for (int i = 1; i < ZOOMS.length; i++) {
                    float d = Math.abs(ZOOMS[i] - z);
                    if (d < bestD) { bestD = d; best = i; }
                }
                return best;
            }
        });

        ctx.ui().clear();
        ctx.ui().openScreen(space.girlboss.tcmg.registries.ResourceId.of("base", "surface_menu"));
        ctx.rebuildInput();

        System.out.println("[LocationScene] entered seed=" + seed + " location=" + def.id);
        planetId = def.id.contains(":")
            ? ResourceId.parse(def.id)
            : ResourceId.of("base", def.id);

        GalaxyEconRuntime galaxy = ctx.state(GalaxyEconRuntime.class, GalaxyEconRuntime::new);
        econ = galaxy.planet(planetId);

        System.out.println("[Econ] LocationScene bound planetId=" + planetId + " factories=" + econ.factories.size());
    }


    @Override
    public void onExit(GameContext ctx) {
        if (debugFont != null) debugFont.dispose();
        debugFont = null;

        if (gpuTimer != null) gpuTimer.dispose();
        gpuTimer = null;

        if (batch != null) batch.dispose();
        if (renderer != null) renderer.dispose();
        if (voidRenderer != null) voidRenderer.dispose();

        multiplexer = null;
        batch = null;
        renderer = null;
        viewport = null;
        cam = null;
        placeableRenderer = null;
    }

    @Override
    public void tick(GameContext ctx) {
        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK);
        long t0 = com.badlogic.gdx.utils.TimeUtils.nanoTime();

        stats.onTick();

        BuildState bs = ctx.state(BuildState.class, BuildState::new);

        // always allow cancel even if econ isn't ready
        if (bs.requestCancel) {
            bs.requestCancel = false;
            bs.requestCommit = false;
            bs.clearDrag();

            if (bs.confirmUiOpen) {
                ctx.ui().closeScreen(BUILD_CONFIRM);
                bs.confirmUiOpen = false;
            }
        }

        // econ work
        if (econ == null) {
            long t1 = com.badlogic.gdx.utils.TimeUtils.nanoTime();
            stats.setTickMsLast((t1 - t0) / 1_000_000f);
            perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK);
            perf.sampleJvm();
            return;
        }

        long now = ctx.clock().nowTick();

        // If catch-up is heavy, this will show up in TICK avg immediately.
        EconCatchUp.catchUpPlanet(ctx, econ, now);

        if (bs.requestCommit) {
            bs.requestCommit = false;

            if (bs.selectedPlaceable != null) {
                PlaceableDef pdef = ctx.registries().view(PlaceableDef.class).get(bs.selectedPlaceable);
                if (pdef != null) {

                    int count = bs.dragValidAnchors.size / 2;

                    boolean canAfford = true;

                    if (canAfford) {
                        for (int i = 0; i < bs.dragValidAnchors.size; i += 2) {
                            int tx = bs.dragValidAnchors.get(i);
                            int ty = bs.dragValidAnchors.get(i + 1);

                            if (!world.placeables.canPlace(tx, ty, pdef)) continue;

                            int rid = world.placeables.place(bs.selectedPlaceable, pdef, tx, ty);
                            EconHooks.onPlaceablePlaced(ctx, econ, bs.selectedPlaceable, rid);
                        }

                        bs.clearDrag();
                        if (bs.confirmUiOpen) {
                            ctx.ui().closeScreen(BUILD_CONFIRM);
                            bs.confirmUiOpen = false;
                        }
                    } else {
                        System.out.println("[Build] cannot afford placement x" + count);
                    }
                }
            }
        }

        // debug: print electricity every 20 ticks (1s) so it’s not spammy
        if (now % 20 == 0) {
            long e = econ.inv.get(ResourceId.of("base","electricity"));
            System.out.println("[Econ] t=" + now + " electricity=" + e + " (planet=" + planetId + ")");
        }

        long t1 = com.badlogic.gdx.utils.TimeUtils.nanoTime();
        stats.setTickMsLast((t1 - t0) / 1_000_000f);

        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK);
        perf.sampleJvm();
    }



    @Override
    public void render(GameContext ctx, float alpha) {
        long r0 = com.badlogic.gdx.utils.TimeUtils.nanoTime();

        perf.resetPerFrameCounters();
        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.RENDER_TOTAL);

        stats.beginFrame();

        // camera
        cam.handleWASD(PAN_SPEED_UNITS_PER_SEC);
        cam.applyLogical();

        viewport.apply();
        OrthographicCamera oc = cam.camera();

        // IMPORTANT: never swap projection matrices based on zoom state.
        // This removes the "step" that looks like shaking.
        batch.setProjectionMatrix(oc.combined);

        // GPU timing (optional, safe)
        if (gpuTimer != null && gpuTimer.supported()) {
            gpuTimer.begin();
        }

        voidRenderer.prepVoidGround(ctx, oc, seed, def, world.tiles.width, world.tiles.height);
        renderer.prep(ctx, oc, world.tiles);

        batch.begin();

        // --- per-component timings ---
        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_VOID_GROUND);
        voidRenderer.renderVoidGround(ctx, batch, oc, seed, def, world.tiles.width, world.tiles.height);
        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_VOID_GROUND);

        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_TILES);
        renderer.render(ctx, batch, oc, world.tiles, cam.lastZoom());
        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_TILES);

        BuildState bs = ctx.state(BuildState.class, BuildState::new);

        // --- build ghosts timing ---
        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_GHOSTS);

        if (bs.selectedPlaceable != null) {
            PlaceableDef pdef = ctx.registries().view(PlaceableDef.class).get(bs.selectedPlaceable);

            if (pdef != null) {
                if (bs.dragValidAnchors.size > 0 || bs.dragInvalidAnchors.size > 0) {
                    placeableRenderer.setBuildGhosts(pdef, bs.dragValidAnchors, bs.dragInvalidAnchors);
                } else if (bs.hoverTx != Integer.MIN_VALUE) {
                    com.badlogic.gdx.utils.IntArray valid = new com.badlogic.gdx.utils.IntArray(2);
                    com.badlogic.gdx.utils.IntArray invalid = new com.badlogic.gdx.utils.IntArray(2);
                    boolean ok = world.placeables.canPlace(bs.hoverTx, bs.hoverTy, pdef);
                    if (ok) { valid.add(bs.hoverTx); valid.add(bs.hoverTy); }
                    else    { invalid.add(bs.hoverTx); invalid.add(bs.hoverTy); }
                    placeableRenderer.setBuildGhosts(pdef, valid, invalid);
                } else {
                    placeableRenderer.clearBuildGhosts();
                }
            } else {
                placeableRenderer.clearBuildGhosts();
            }
        } else {
            placeableRenderer.clearBuildGhosts();
        }

        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_GHOSTS);

        // --- placeables timing ---
        perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_PLACEABLES);

        placeableRenderer.render(ctx, batch, oc, world.placeables, feeder -> {
            voidRenderer.forEachVoidPlaceableInView(
                ctx, oc, seed, def,
                world.tiles.width, world.tiles.height,
                2,
                feeder
            );
        });

        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_PLACEABLES);

        batch.end();

        // SpriteBatch counters
        perf.sampleSpriteBatch(batch);

        // End/resolve GPU timer
        if (gpuTimer != null && gpuTimer.supported()) {
            perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_GPU_RESOLVE);
            gpuTimer.end();
            gpuTimer.resolve();
            perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_GPU_RESOLVE);
        }

        // --- debug overlay ---
        if (showDebug && debugFont != null && !space.girlboss.tcmg.core.debug.DebugFlags.hideDebugHudOnce) {
            perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.DEBUG_TEXT);
            perf.begin(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_HUD);

            hudProj.setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            batch.setProjectionMatrix(hudProj);

            batch.begin();
            threadHud.update(com.badlogic.gdx.utils.TimeUtils.nanoTime());
            drawPerfHud_Location();

            var t = space.girlboss.tcmg.core.debug.DebugHooks.tweaks;
            if (t != null) {
                t.render(batch, debugFont, 10, Gdx.graphics.getHeight() - 10 - 16 * 10, 16);
            }

            batch.end();

            perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_HUD);
            perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.DEBUG_TEXT);
        }
        space.girlboss.tcmg.core.debug.DebugFlags.hideDebugHudOnce = false;

        perf.end(space.girlboss.tcmg.core.debug.PerfProbe.Stage.RENDER_TOTAL);

        long r1 = com.badlogic.gdx.utils.TimeUtils.nanoTime();
        stats.setRenderMsLast((r1 - r0) / 1_000_000f);
    }
    private void drawPerfHud_Location() {
        String gpuMs = "n/a";
        if (gpuTimer != null && gpuTimer.supported()) {
            float v = gpuTimer.lastGpuMs();
            if (v >= 0f) gpuMs = String.format(java.util.Locale.ROOT, "%.2fms", v);
        }

        int x = 10;
        int y = Gdx.graphics.getHeight() - 10;
        int lh = 16;

        debugFont.draw(batch,
            "FPS " + Gdx.graphics.getFramesPerSecond() +
                " | dtMax " + (int)(stats.getDtMax() * 1000f) + "ms" +
                " | ticks/s " + stats.getTicksLastSecond(),
            x, y
        );
        y -= lh;

        debugFont.draw(batch,
            "CPU tick(avg) " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.TICK) + "ms" +
                " | CPU render(avg) " + (int)perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.RENDER_TOTAL) + "ms" +
                " | GPU " + gpuMs,
            x, y
        );
        y -= lh;

        debugFont.draw(batch,
            "DrawCalls " + perf.drawCalls +
                " | MaxSpritesInBatch " + perf.spritesInBatchPeak,
            x, y
        );
        y -= lh;

        debugFont.draw(batch,
            "Heap " + perf.usedHeapMB + "/" + perf.heapMaxMB + "MB" +
                " | GC +" + perf.gcCountDelta + " (" + perf.gcTimeDeltaMs + "ms)",
            x, y
        );
        y -= lh;

        // --- per-component breakdown (avg ms) ---
        debugFont.draw(batch,
            "LOC void " + String.format(java.util.Locale.ROOT, "%.2f", perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_VOID_GROUND)) + "ms" +
                " | tiles " + String.format(java.util.Locale.ROOT, "%.2f", perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_TILES)) + "ms" +
                " | ghosts " + String.format(java.util.Locale.ROOT, "%.2f", perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_GHOSTS)) + "ms",
            x, y
        );
        y -= lh;

        debugFont.draw(batch,
            "LOC placeables " + String.format(java.util.Locale.ROOT, "%.2f", perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_PLACEABLES)) + "ms" +
                " | gpuResolve " + String.format(java.util.Locale.ROOT, "%.2f", perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_GPU_RESOLVE)) + "ms" +
                " | hud " + String.format(java.util.Locale.ROOT, "%.2f", perf.avgMs(space.girlboss.tcmg.core.debug.PerfProbe.Stage.LOC_HUD)) + "ms",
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
    }


    @Override
    public void resize(GameContext ctx, int width, int height) {
        if (viewport != null) {
            viewport.update(width, height, true);
        }
    }
}
