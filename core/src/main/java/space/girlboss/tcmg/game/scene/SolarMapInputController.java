package space.girlboss.tcmg.game.scene;

import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.TimeUtils;
import com.badlogic.gdx.utils.viewport.Viewport;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.render.PixelCamera;
import space.girlboss.tcmg.core.scene.LocationScene;
import space.girlboss.tcmg.registries.ResourceId;

import static space.girlboss.tcmg.game.scene.SolarMapRuntime.BodyRt;

public final class SolarMapInputController extends InputAdapter {

    private final GameContext ctx;
    private final long seed;
    private final PixelCamera cam;
    private final Viewport viewport;
    private final SolarMapRuntime runtime;
    // --- drag-to-pan ---
    private boolean dragging = false;
    private boolean dragActivated = false; // once we crossed threshold
    private int dragStartScreenX = 0;
    private int dragStartScreenY = 0;
    private int lastDragScreenX = 0;
    private int lastDragScreenY = 0;

    // pixels of movement before we consider it a "drag" (not a click)
    private static final int DRAG_THRESHOLD_PX = 6;
    // selection / follow
    private BodyRt followTarget = null;
    private String selectedId = null;

    // double-click-ish behavior
    private long lastClickMs = 0L;
    private String lastClickBodyId = null;

    // knobs (keep same values as your scene)
    private final long openClickWindowMs;
    private final float[] zooms;

    // time source (so we don’t couple to the scene’s field)
    private float timeSec = 0f;

    public SolarMapInputController(
        GameContext ctx,
        long seed,
        PixelCamera cam,
        Viewport viewport,
        SolarMapRuntime runtime,
        long openClickWindowMs,
        float[] zooms
    ) {
        this.ctx = ctx;
        this.seed = seed;
        this.cam = cam;
        this.viewport = viewport;
        this.runtime = runtime;
        this.openClickWindowMs = openClickWindowMs;
        this.zooms = zooms;
    }
    private void applySelectionUi(BodyRt b) {
        var st = ctx.state(space.girlboss.tcmg.core.build.SolarMapUiState.class,
            space.girlboss.tcmg.core.build.SolarMapUiState::new);

        if (b == null) {
            st.setSelection(null, null, 0, 0, 1f, Float.NaN);
            return;
        }

        if (b.uiIconId == null || b.uiIconId.isBlank()) {
            st.setSelection(b.id, null, 0, 0, 1f, Float.NaN);
            return;
        }

        float tilt = Float.isNaN(b.uiIconTiltDeg) ? Float.NaN : b.uiIconTiltDeg;

        st.setSelection(
            b.id,
            space.girlboss.tcmg.registries.ResourceId.parse(b.uiIconId),
            b.uiIconW, b.uiIconH, b.uiIconScale,
            tilt
        );
    }
    public boolean isFollowing() {
        return followTarget != null;
    }
    public void selectAndFollowById(String id) {
        SolarMapRuntime.BodyRt b = runtime.byId.get(id);
        if (b == null) return;

        selectedId = b.id;

        // push icon/size into SolarMapUiState
        applySelectionUi(b);

        // follow
        followTarget = b;

        // SPECIAL: belts follow nearest ring point to the CURRENT camera position
        if (b.isAsteroidBelt) {
            float cx = b.x;
            float cy = b.y;

            float dx = cam.x() - cx;
            float dy = cam.y() - cy;

            float worldAng = (dx == 0f && dy == 0f) ? 0f : (float)Math.atan2(dy, dx);

            // convert world angle -> belt local angle (so it stays stable if belt rotates)
            float orbitAng = b.beltOrbitPhaseRad + (float)Math.toRadians(timeSec * b.beltOrbitDegPerSec);
            b.followRingLocalAngRad = worldAng - orbitAng;

            // follow at real belt radius (not 0)
            b.followRingRadius = (b.beltRadius > 0f) ? b.beltRadius : 0f;
            b.followRingPoint = true;
        } else {
            b.followRingPoint = false;
            b.followRingRadius = 0f;
        }

        // reset click timing so next click behaves like "first click"
        lastClickBodyId = b.id;
        lastClickMs = TimeUtils.millis();
    }




    public void setTimeSec(float timeSec) {
        this.timeSec = timeSec;
    }

    public BodyRt followTarget() { return followTarget; }
    public String selectedId() { return selectedId; }

    public void clearSelection() {
        followTarget = null;
        selectedId = null;
        lastClickBodyId = null;
        lastClickMs = 0L;

        var st = ctx.state(space.girlboss.tcmg.core.build.SolarMapUiState.class,
            space.girlboss.tcmg.core.build.SolarMapUiState::new);
        st.setSelection(null, null, 0, 0, 1f, Float.NaN);
    }

    private final Vector3 tmp = new Vector3();

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (button != com.badlogic.gdx.Input.Buttons.LEFT) return false;

        // start potential drag
        dragging = true;
        dragActivated = false;
        dragStartScreenX = lastDragScreenX = screenX;
        dragStartScreenY = lastDragScreenY = screenY;

        // --- your existing click logic continues below ---
        tmp.set(screenX, screenY, 0);
        viewport.unproject(tmp);

        BodyRt hit = pickBody(tmp.x, tmp.y);

        if (hit == null) {
            BodyRt orbitPick = pickOrbit(tmp.x, tmp.y);
            if (orbitPick != null) {
                selectAndFollowById(orbitPick.id);
                return true;
            }
            clearSelection();
            return false;
        }

        long now = TimeUtils.millis();

        boolean sameAsLast = (lastClickBodyId != null && lastClickBodyId.equals(hit.id));
        boolean withinWindow = (now - lastClickMs) <= openClickWindowMs;

        if (!sameAsLast || !withinWindow) {
            selectedId = hit.id;

            if (hit.isAsteroidBelt) {
                float dx = tmp.x - hit.x;
                float dy = tmp.y - hit.y;

                float dist = (float)Math.sqrt(dx*dx + dy*dy);
                hit.followRingRadius = dist;

                float clickAng = (float)Math.atan2(dy, dx);
                float orbitAng = hit.beltOrbitPhaseRad + (float)Math.toRadians(timeSec * hit.beltOrbitDegPerSec);
                hit.followRingLocalAngRad = clickAng - orbitAng;

                hit.followRingPoint = true;
            } else {
                hit.followRingPoint = false;
                hit.followRingRadius = 0f;
            }

            followTarget = hit;

            applySelectionUi(hit);

            lastClickBodyId = hit.id;
            lastClickMs = now;
            return true;
        }

        if (hit.openLocation != null && !hit.openLocation.isBlank()) {
            // (your existing open-location code unchanged)
            var econ = ctx.state(space.girlboss.tcmg.core.econ.EconActive.class,
                space.girlboss.tcmg.core.econ.EconActive::new);

            econ.setActivePlanet(planetRidFromBodyId(hit.id));

            long locSeed = seed ^ mix64(hit.seedSalt) ^ mix64(hashBody(hit.id));
            String key = "loc:" + hit.openLocation + ":" + locSeed;

            var cache = ctx.state(SceneCacheState.class, SceneCacheState::new);

            LocationScene location = (LocationScene) cache.byKey.get(key);
            if (location == null) {
                location = LocationSceneFactory.create(ctx, locSeed, hit.openLocation);
                cache.byKey.put(key, location);
            }

            ctx.scenes().add(ctx, location);
            ctx.scenes().setActive(ctx, location);

            return true;
        }

        return true;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (!dragging) return false;

        int dxs = screenX - dragStartScreenX;
        int dys = screenY - dragStartScreenY;

        if (!dragActivated) {
            if ((dxs * dxs + dys * dys) < (DRAG_THRESHOLD_PX * DRAG_THRESHOLD_PX)) {
                return true; // still a click (not yet a drag)
            }
            dragActivated = true;

            // break follow lock as soon as we begin dragging
            if (followTarget != null) {
                // If you want "drag unlock but keep UI selection", do NOT call clearSelection().
                // Just stop following:
                followTarget = null;
            }
        }

        // pan based on screen delta -> world delta
        int stepX = screenX - lastDragScreenX;
        int stepY = screenY - lastDragScreenY;

        if (stepX == 0 && stepY == 0) return true;

        // Convert "how much the cursor moved on screen" into "how much that is in world units".
        // We do it by unprojecting two points and subtracting.
        tmp.set(0f, 0f, 0f);
        viewport.unproject(tmp);
        float wx0 = tmp.x;
        float wy0 = tmp.y;

        tmp.set(stepX, stepY, 0f);
        viewport.unproject(tmp);
        float wx1 = tmp.x;
        float wy1 = tmp.y;

        float dWx = wx1 - wx0;
        float dWy = wy1 - wy0;

        // Dragging should move the world under the cursor:
        // if mouse moves right, camera should move left.
        cam.centerOn(cam.x() - dWx, cam.y() - dWy);

        lastDragScreenX = screenX;
        lastDragScreenY = screenY;
        return true;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (button != com.badlogic.gdx.Input.Buttons.LEFT) return false;

        boolean wasDrag = dragActivated;

        dragging = false;
        dragActivated = false;

        // If it was a drag, consume so it doesn't behave like a click
        return wasDrag;
    }

    private static ResourceId planetRidFromBodyId(String bodyId) {
        if (bodyId == null || bodyId.isBlank()) return null;

        // allow explicit "mod:planet_id"
        if (bodyId.indexOf(':') >= 0) return ResourceId.parse(bodyId);

        // otherwise assume base namespace (adjust if you want)
        return ResourceId.of("base", bodyId.trim().toLowerCase());
    }

    // ---------------- picking (moved from scene) ----------------
    private int orbitThicknessForZoom(float zoom) {
        int t = Math.round(2f * Math.max(1f, zoom));
        if (t < 2) t = 2;
        if (t > 96) t = 96;
        return t;
    }

    private BodyRt pickOrbit(float worldX, float worldY) {
        BodyRt best = null;
        float bestErr = Float.MAX_VALUE;

        float zoom = Math.max(0.01f, cam.zoom()); // or cam.camera().zoom
        int t = orbitThicknessForZoom(zoom);

        // orbit is drawn with thickness ~t world units
        float tol = (t * 0.5f) + 2f; // half thickness + small cushion

        for (BodyRt b : runtime.bodies) {
            if (b.orbitParent == null || b.orbitParent.isBlank()) continue;
            if (b.orbitRadiusPx <= 0.5f) continue;

            BodyRt p = runtime.byId.get(b.orbitParent);
            if (p == null) continue;

            float dx = worldX - p.x;
            float dy = worldY - p.y;

            float dist = (float)Math.sqrt(dx*dx + dy*dy);
            float err = Math.abs(dist - b.orbitRadiusPx);

            if (err <= tol && err < bestErr) {
                bestErr = err;
                best = b;
            }
        }
        return best;
    }


    private BodyRt pickBody(float worldX, float worldY) {
        BodyRt best = null;
        float bestScore = Float.MAX_VALUE;

        float z = Math.max(0.01f, cam.camera().zoom);
        float tol = 12f / z;

        for (BodyRt b : runtime.bodies) {

            if (b.isAsteroidBelt) {
                float dx = worldX - b.x;
                float dy = worldY - b.y;

                float dist = (float)Math.sqrt(dx*dx + dy*dy);
                float err = Math.abs(dist - b.beltRadius);

                float band = (b.beltWidth * 0.5f) + tol;

                if (err <= band) {
                    if (err < bestScore) {
                        best = b;
                        bestScore = err;
                    }
                }
                continue;
            }

            float dx = worldX - b.x;
            float dy = worldY - b.y;
            float d2 = dx*dx + dy*dy;

            float r = b.hitRadius;
            if (d2 <= r*r) {
                if (d2 < bestScore) {
                    best = b;
                    bestScore = d2;
                }
            }
        }

        return best;
    }

    private static long hashBody(String id) {
        long h = 1125899906842597L;
        for (int i = 0; i < id.length(); i++) h = 31L*h + id.charAt(i);
        return h;
    }

    private static long mix64(long z) {
        z ^= (z >>> 33);
        z *= 0xff51afd7ed558ccdL;
        z ^= (z >>> 33);
        z *= 0xc4ceb9fe1a85ec53L;
        z ^= (z >>> 33);
        return z;
    }
}
