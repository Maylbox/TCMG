package space.girlboss.tcmg.core.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;

/**
 * Smooth camera. For pixel-perfect rendering, use getSnappedCombined(out)
 * to set the batch projection matrix WITHOUT snapping the camera itself.
 */
public final class PixelCamera {

    private final OrthographicCamera camera;

    // logical (smooth) state
    private float lastZoom = 1f;
    private float logicalX;
    private float logicalY;
    private float logicalZoom = 1f;
    public float lastZoom() { return lastZoom; }
    public float zoomEpsilon() { return zoomEpsilon; }
    public boolean zoomSettled() { return Math.abs(logicalZoom - zoomTarget) <= zoomEpsilon; }
    // world bounds (in world pixels)
    private boolean hasBounds = false;
    private float minX, minY, maxX, maxY;

    // cached snapped matrix (no allocations per frame)
    private final Matrix4 snappedCombined = new Matrix4();

    // -------------------------
    // NEW: smooth stepped zoom
    // -------------------------
    private float zoomTarget = 1f;

    // While zoom is smoothing, we keep anchoring to a stable point (eg cursor world pos at wheel time).
    private boolean hasZoomTargetPoint = false;
    private final Vector3 zoomTargetPoint = new Vector3();

    // Exponential smoothing speed (bigger = snappier). 12-20 feels good.
    private float zoomSmoothness = 34f;

    // When close enough to target, snap to avoid endless tiny deltas.
    private float zoomEpsilon = 0.0015f;

    public PixelCamera(float viewportWidth, float viewportHeight) {
        this.camera = new OrthographicCamera(viewportWidth, viewportHeight);
        this.logicalX = viewportWidth * 0.5f;
        this.logicalY = viewportHeight * 0.5f;
        applyLogical(); // sets camera position/zoom + update()

        // NEW
        this.zoomTarget = this.logicalZoom;
    }

    public OrthographicCamera camera() { return camera; }
    public float zoom() { return logicalZoom; }
    public float x() { return logicalX; }
    public float y() { return logicalY; }

    // NEW (optional): tweak at runtime
    public void setZoomSmoothness(float smoothness) {
        this.zoomSmoothness = Math.max(0.01f, smoothness);
    }
    public void setZoomEpsilon(float epsilon) {
        this.zoomEpsilon = Math.max(0f, epsilon);
    }

    public void setViewport(float width, float height) {
        camera.setToOrtho(false, width, height);
        applyLogical();
    }

    public void setWorldBounds(float worldWidthPx, float worldHeightPx, float marginPx) {
        this.minX = -marginPx;
        this.minY = -marginPx;
        this.maxX = worldWidthPx + marginPx;
        this.maxY = worldHeightPx + marginPx;
        this.hasBounds = true;
    }

    public void clearWorldBounds() {
        this.hasBounds = false;
    }

    public void move(float dx, float dy) {
        logicalX += dx;
        logicalY += dy;
    }

    public void centerOn(float worldX, float worldY) {
        logicalX = worldX;
        logicalY = worldY;
    }

    /**
     * Immediate zoom set (kept for compatibility). If you call this, it will also
     * update the target so smoothing doesn't fight you.
     */
    public void setZoomImmediate(float newZoom, float minZoom, float maxZoom, Vector3 zoomToWorldPoint) {
        float oldZoom = logicalZoom;

        if (newZoom < minZoom) newZoom = minZoom;
        if (newZoom > maxZoom) newZoom = maxZoom;

        if (zoomToWorldPoint != null) {
            float ratio = newZoom / oldZoom;
            logicalX = zoomToWorldPoint.x + (logicalX - zoomToWorldPoint.x) * ratio;
            logicalY = zoomToWorldPoint.y + (logicalY - zoomToWorldPoint.y) * ratio;
        }

        logicalZoom = newZoom;

        zoomTarget = newZoom;
        if (zoomToWorldPoint != null) {
            hasZoomTargetPoint = true;
            zoomTargetPoint.set(zoomToWorldPoint);
        } else {
            hasZoomTargetPoint = false;
        }
    }
    public void setZoomTarget(float targetZoom, float minZoom, float maxZoom, Vector3 zoomToWorldPoint) {
        if (targetZoom < minZoom) targetZoom = minZoom;
        if (targetZoom > maxZoom) targetZoom = maxZoom;

        zoomTarget = targetZoom;

        if (zoomToWorldPoint != null) {
            hasZoomTargetPoint = true;
            zoomTargetPoint.set(zoomToWorldPoint);
        } else {
            hasZoomTargetPoint = false;
        }
    }
    // NEW: request a stepped zoom (mouse wheel, keys, etc.) and let it smooth toward it.
    // zoomStepMultiplier: e.g. 1.1f to zoom in one step, or 1f/1.1f to zoom out.
    public void queueZoomStep(float zoomStepMultiplier, float minZoom, float maxZoom, Vector3 zoomToWorldPoint) {
        float desired = zoomTarget * zoomStepMultiplier;

        if (desired < minZoom) desired = minZoom;
        if (desired > maxZoom) desired = maxZoom;

        zoomTarget = desired;

        if (zoomToWorldPoint != null) {
            hasZoomTargetPoint = true;
            zoomTargetPoint.set(zoomToWorldPoint);
        } else {
            hasZoomTargetPoint = false;
        }
    }

    /**
     * Call once per frame (tick or render) after you've changed logicalX/Y/Zoom.
     * Keeps camera smooth for input (unproject) and any logic that uses camera().
     *
     * Now also smooths logicalZoom toward zoomTarget.
     */
    public void applyLogical() {
        // NEW: smooth zoom toward target (exponential smoothing)
        float dt = Gdx.graphics.getDeltaTime();

        if (Math.abs(logicalZoom - zoomTarget) > zoomEpsilon) {
            float oldZoom = logicalZoom;

            // exponential approach: t = 1 - exp(-k*dt)
            float t = 1f - (float)Math.exp(-zoomSmoothness * dt);
            logicalZoom = oldZoom + (zoomTarget - oldZoom) * t;

            // Keep cursor/world anchor stable while zoom is moving
            if (hasZoomTargetPoint) {
                float ratio = logicalZoom / oldZoom;
                logicalX = zoomTargetPoint.x + (logicalX - zoomTargetPoint.x) * ratio;
                logicalY = zoomTargetPoint.y + (logicalY - zoomTargetPoint.y) * ratio;
            }
        } else {
            // snap when close
            logicalZoom = zoomTarget;
            hasZoomTargetPoint = false;
        }

        if (hasBounds) {
            // Clamp camera CENTER only (zoom-independent)
            logicalX = Math.max(minX, Math.min(maxX, logicalX));
            logicalY = Math.max(minY, Math.min(maxY, logicalY));
        }

        lastZoom = camera.zoom;
        camera.position.set(logicalX, logicalY, 0f);
        camera.zoom = logicalZoom;
        camera.update();
    }

    /**
     * Shift camera logical center in LOCAL space (used by FloatingOrigin).
     * This does NOT touch origin offsets (that's FloatingOrigin's job).
     */
    public void shiftLocal(float dx, float dy) {
        logicalX += dx;
        logicalY += dy;
    }
    public float zoomTarget() { return zoomTarget; }
    /**
     * Smooth WASD movement. Treat unitsPerSecond as world-units/sec (pixels/sec in your world).
     * If you want screen-constant speed, divide by zoom here.
     */
    public void handleWASD(float unitsPerSecond) {
        float dt = Gdx.graphics.getDeltaTime();

        float speedMultiplier =
            Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) ||
                Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)
                ? 2.5f
                : 1f;

        float speed = unitsPerSecond * speedMultiplier * dt;

        float dx = 0f, dy = 0f;
        if (Gdx.input.isKeyPressed(Input.Keys.A)) dx -= speed;
        if (Gdx.input.isKeyPressed(Input.Keys.D)) dx += speed;
        if (Gdx.input.isKeyPressed(Input.Keys.S)) dy -= speed;
        if (Gdx.input.isKeyPressed(Input.Keys.W)) dy += speed;

        if (dx != 0f || dy != 0f) move(dx, dy);
    }
}
