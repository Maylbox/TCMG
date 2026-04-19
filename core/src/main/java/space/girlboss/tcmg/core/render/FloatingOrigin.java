package space.girlboss.tcmg.core.render;

import java.util.function.BiConsumer;

/**
 * Floating origin for infinite worlds:
 * - Keeps local float coords near (0,0)
 * - Tracks absolute offset in double precision
 * - Recenters when camera drifts too far
 *
 * Convention:
 *   absolutePx = originPx + localPx
 *   localPx    = absolutePx - originPx
 */
public final class FloatingOrigin {

    // accumulated world offset (double precision, never recenters)
    private double originPxX = 0.0;
    private double originPxY = 0.0;

    // when camera center exceeds this (in local px), recenter
    private float recenterThresholdPx = 200_000f;

    // recenter in snapped steps (prevents tiny shifts every frame)
    private float recenterSnapPx = 4096f;

    public FloatingOrigin() {}

    public double originPxX() { return originPxX; }
    public double originPxY() { return originPxY; }

    public void setRecenterThresholdPx(float v) { this.recenterThresholdPx = Math.max(10_000f, v); }
    public void setRecenterSnapPx(float v) { this.recenterSnapPx = Math.max(256f, v); }

    public void reset() {
        originPxX = 0.0;
        originPxY = 0.0;
    }

    public void reset(double absOriginPxX, double absOriginPxY) {
        originPxX = absOriginPxX;
        originPxY = absOriginPxY;
    }

    /** Convert local->absolute (double) */
    public double toAbsX(float localX) { return originPxX + (double)localX; }
    public double toAbsY(float localY) { return originPxY + (double)localY; }

    /** Convert absolute->local (float) (safe because local stays small) */
    public float toLocalX(double absX) { return (float)(absX - originPxX); }
    public float toLocalY(double absY) { return (float)(absY - originPxY); }

    /**
     * Recenter camera + world when camera local center drifts too far from (0,0).
     *
     * @param cam camera in LOCAL space (float)
     * @param shiftWorldLocal callback that must shift ALL local world-space floats by (-sx, -sy)
     *                        where sx/sy are the recenter delta (local px) applied.
     *
     * We do:
     *   sx = snapped(camX)
     *   camX -= sx
     *   worldX -= sx
     *   originPxX += sx
     *
     * So absolute positions remain identical, but local floats stay near 0.
     */
    public boolean recenterIfNeeded(PixelCamera cam, BiConsumer<Float, Float> shiftWorldLocal) {
        float cx = cam.x();
        float cy = cam.y();

        if (Math.abs(cx) <= recenterThresholdPx && Math.abs(cy) <= recenterThresholdPx) {
            return false;
        }

        float sx = snap(cx, recenterSnapPx);
        float sy = snap(cy, recenterSnapPx);

        if (sx == 0f && sy == 0f) return false;

        // shift camera back toward origin
        cam.shiftLocal(-sx, -sy);   // NOTE: just adjusts logical values
        cam.applyLogical();         // update camera matrix

        // shift all world floats by the same amount so view does not change
        if (shiftWorldLocal != null) {
            shiftWorldLocal.accept(sx, sy); // caller must subtract sx/sy from all local world coords
        }

        // accumulate absolute origin
        originPxX += (double)sx;
        originPxY += (double)sy;

        return true;
    }

    private static float snap(float v, float snap) {
        if (snap <= 0f) return v;
        return Math.round(v / snap) * snap;
    }
}
