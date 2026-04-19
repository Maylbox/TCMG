package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;

import java.util.Locale;

/**
 * Debug overlay: draws a ring (tilted ellipse) and animates TILT over time so you can see the projection.
 *
 * Tilt model:
 * - tiltDeg: 0   => face-on circle (no squash)
 * - tiltDeg: 90  => edge-on line (max squash)
 *
 * Implementation:
 * - squashY = cos(tiltDeg)
 * - ring plane rotated by tiltDirDeg
 */
public final class DebugTiltRing implements Disposable {

    private final ShapeRenderer shapes = new ShapeRenderer();
    private final BitmapFont font = new BitmapFont();

    // Visual knobs
    public float radiusPx = 180f;
    public int segments = 160;

    // Current tilt state (these get animated if enabled)
    public float tiltDeg = 0f;
    public float tiltDirDeg = 35f;

    // Animation controls
    public boolean animateTilt = true;
    public float tiltSpeedDegPerSec = 60f;   // how fast tilt moves
    public float tiltMinDeg = 0f;
    public float tiltMaxDeg = 89f;           // avoid exactly 90 if you don't want it to collapse fully
    private float tiltVel = +1f;             // internal direction

    public boolean animateTiltDir = false;   // optional: rotate the tilt axis too
    public float tiltDirSpeedDegPerSec = 20f;

    private float timeAccum = 0f;

    public void update(float dt) {
        timeAccum += dt;

        if (animateTilt) {
            tiltDeg += tiltVel * tiltSpeedDegPerSec * dt;

            if (tiltDeg >= tiltMaxDeg) {
                tiltDeg = tiltMaxDeg;
                tiltVel = -1f;
            } else if (tiltDeg <= tiltMinDeg) {
                tiltDeg = tiltMinDeg;
                tiltVel = +1f;
            }
        }

        if (animateTiltDir) {
            tiltDirDeg = (tiltDirDeg + tiltDirSpeedDegPerSec * dt) % 360f;
            if (tiltDirDeg < 0f) tiltDirDeg += 360f;
        }
    }

    /** Draw ring in WORLD space (ShapeRenderer). Call this when SpriteBatch is NOT in begin(). */
    public void renderWorld(OrthographicCamera cam, float centerX, float centerY) {
        shapes.setProjectionMatrix(cam.combined);
        shapes.begin(ShapeRenderer.ShapeType.Line);

        // center crosshair
        drawCross(centerX, centerY, 10f);

        // main ring outline
        drawTiltedRingOutline(centerX, centerY, radiusPx, tiltDeg, tiltDirDeg, segments);

        // show "edge-on axis" direction (major axis line)
        float[] axis = rotate2D(radiusPx * 1.05f, 0f, tiltDirDeg);
        shapes.line(centerX - axis[0], centerY - axis[1], centerX + axis[0], centerY + axis[1]);

        shapes.end();
    }

    /** Draw HUD text in SCREEN space (SpriteBatch). */
    public void renderHud(SpriteBatch batch) {
        float squashY = MathUtils.cosDeg(tiltDeg);
        squashY = Math.abs(squashY);

        batch.begin();
        font.draw(batch,
            "Debug Tilt Ring (tilt anim)\n" +
                "tiltDeg     = " + fmt1(tiltDeg) + "\n" +
                "tiltDirDeg  = " + fmt1(tiltDirDeg) + "\n" +
                "cos(tilt)   = " + fmt3(squashY) + "  (Y squash)\n" +
                "animateTilt = " + animateTilt + "  speed=" + fmt1(tiltSpeedDegPerSec) + "\n" +
                "animateDir  = " + animateTiltDir + " speed=" + fmt1(tiltDirSpeedDegPerSec),
            12f, Gdx.graphics.getHeight() - 12f
        );
        batch.end();
    }

    // ---------------- helpers ----------------

    private void drawTiltedRingOutline(float cx, float cy, float radius, float tiltDeg, float tiltDirDeg, int segments) {
        float squashY = MathUtils.cosDeg(tiltDeg);
        squashY = Math.max(0.02f, Math.abs(squashY)); // avoid total collapse

        float prevX = 0f, prevY = 0f;
        boolean hasPrev = false;

        for (int i = 0; i <= segments; i++) {
            float a = (i / (float) segments) * 360f;

            float x = MathUtils.cosDeg(a) * radius;
            float y = MathUtils.sinDeg(a) * radius;

            // "tilt" projection: squash Y
            y *= squashY;

            // rotate plane by tiltDir
            float[] r = rotate2D(x, y, tiltDirDeg);

            float wx = cx + r[0];
            float wy = cy + r[1];

            if (hasPrev) shapes.line(prevX, prevY, wx, wy);
            prevX = wx;
            prevY = wy;
            hasPrev = true;
        }
    }

    private float[] rotate2D(float x, float y, float deg) {
        float c = MathUtils.cosDeg(deg);
        float s = MathUtils.sinDeg(deg);
        return new float[] { x * c - y * s, x * s + y * c };
    }

    private void drawCross(float x, float y, float half) {
        shapes.line(x - half, y, x + half, y);
        shapes.line(x, y - half, x, y + half);
    }

    private String fmt1(float v) { return String.format(Locale.US, "%.1f", v); }
    private String fmt3(float v) { return String.format(Locale.US, "%.3f", v); }

    @Override public void dispose() {
        shapes.dispose();
        font.dispose();
    }
}
