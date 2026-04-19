package space.girlboss.tcmg.game.scene;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.MathUtils;
import space.girlboss.tcmg.core.render.PixelCamera;

public final class Orbits {

    private Orbits() {}

    public static void renderOrbitLines(
        SolarMapRuntime runtime,
        SpriteBatch batch,
        PixelCamera cam,
        Texture px
    ) {
        if (runtime == null || batch == null || cam == null || px == null) return;

        OrthographicCamera oc = cam.camera();
        float halfW = oc.viewportWidth * oc.zoom * 0.5f;
        float halfH = oc.viewportHeight * oc.zoom * 0.5f;

        float left   = oc.position.x - halfW;
        float right  = oc.position.x + halfW;
        float bottom = oc.position.y - halfH;
        float top    = oc.position.y + halfH;

        float zoom = cam.zoom();
        int thickness = orbitThicknessForZoom(zoom);
        float alpha = orbitAlphaForZoom(zoom);

        com.badlogic.gdx.graphics.Color c = batch.getColor();
        float or = c.r, og = c.g, ob = c.b, oa = c.a;
        batch.setColor(0.85f, 0.85f, 0.90f, alpha);

        for (SolarMapRuntime.BodyRt b : runtime.bodies) {
            if (b == null) continue;
            if (b.orbitParent == null || b.orbitParent.isBlank()) continue;

            SolarMapRuntime.BodyRt p = runtime.byId.get(b.orbitParent);
            if (p == null) continue;

            float pcx = p.x + p.pivotOffX * p.scale;
            float pcy = p.y + p.pivotOffY * p.scale;

            float radius = b.orbitRadiusPx;
            if (radius <= 0.5f) continue;

            if (!circleAabbIntersects(pcx, pcy, radius + thickness + 2f, left, right, bottom, top)) continue;

            int orbitKey = mix32(
                (b.id != null ? b.id.hashCode() : 0x1234abcd) ^
                    ((p.id != null ? p.id.hashCode() : 0x51d7348d) * 31)
            );

            drawOrbitDottedCircleCulled(
                batch,
                px,
                cam,
                pcx,
                pcy,
                radius,
                thickness,
                left,
                right,
                bottom,
                top,
                orbitKey
            );
        }

        batch.setColor(or, og, ob, oa);
    }

    private static void drawOrbitDottedCircleCulled(
        SpriteBatch batch,
        Texture px,
        PixelCamera cam,
        float cx,
        float cy,
        float radius,
        int thickness,
        float left,
        float right,
        float bottom,
        float top,
        int orbitKey
    ) {
        if (radius <= 0.5f) return;

        float cL = cx - radius;
        float cR = cx + radius;
        float cB = cy - radius;
        float cT = cy + radius;

        if (cR < left || cL > right || cT < bottom || cB > top) return;

        IntervalList allowed = new IntervalList();

        addCosRange(allowed, (left - cx) / radius, (right - cx) / radius);

        IntervalList sinAllowed = new IntervalList();
        addSinRange(sinAllowed, (bottom - cy) / radius, (top - cy) / radius);

        allowed.intersectWith(sinAllowed);
        if (allowed.isEmpty()) return;

        float zoom = Math.max(0.0001f, cam.zoom());

        float dotSizePx =
            2.0f
                + thickness * 1.2f
                + zoom * 0.25f;

        float dotPitchPx = 12.0f;

        float stepWorld = dotPitchPx;
        float stepAng = stepWorld / Math.max(1f, radius);

        stepAng = Math.min(stepAng, 0.30f);

        float phaseAng = (mix32(orbitKey) & 1023) * 0.0006f;

        for (int k = 0; k < allowed.count; k++) {
            float a0 = allowed.a0[k];
            float a1 = allowed.a1[k];

            drawDottedArcInterval(
                batch,
                px,
                cx,
                cy,
                radius,
                thickness,
                dotSizePx,
                left,
                right,
                bottom,
                top,
                a0,
                a1,
                stepAng,
                phaseAng
            );
        }
    }

    private static void drawDottedArcInterval(
        SpriteBatch batch,
        Texture px,
        float cx,
        float cy,
        float radius,
        int thickness,
        float dotSizePx,
        float left,
        float right,
        float bottom,
        float top,
        float a0,
        float a1,
        float stepAng,
        float phaseAng
    ) {
        if (a1 <= a0) return;

        int firstIdx = (int)Math.ceil((a0 - phaseAng) / stepAng);
        int lastIdx  = (int)Math.floor((a1 - phaseAng) / stepAng);

        if (lastIdx < firstIdx) return;

        float drawSize = Math.max(dotSizePx, thickness);
        float pad = drawSize + 2f;

        for (int i = firstIdx; i <= lastIdx; i++) {
            float ang = phaseAng + i * stepAng;

            if (ang < a0 || ang > a1) continue;

            float x = cx + MathUtils.cos(ang) * radius;
            float y = cy + MathUtils.sin(ang) * radius;

            if (x < left - pad || x > right + pad || y < bottom - pad || y > top + pad) continue;

            drawDotStamp(batch, px, x, y, drawSize);
        }
    }

    private static void drawDotStamp(
        SpriteBatch batch,
        Texture px,
        float cx,
        float cy,
        float size
    ) {
        float half = size * 0.5f;
        batch.draw(px, cx - half, cy - half, size, size);
    }

    private static int orbitThicknessForZoom(float zoom) {
        int t = Math.round(1f + zoom * 0.75f);
        if (t < 1) t = 1;
        if (t > 10) t = 10;
        return t;
    }

    private static float orbitAlphaForZoom(float zoom) {
        float a = 0.30f + 0.02f * zoom;
        if (a > 0.70f) a = 0.70f;
        return a;
    }

    private static boolean aabbIntersects(
        float l0, float r0, float b0, float t0,
        float l1, float r1, float b1, float t1
    ) {
        return !(r0 < l1 || l0 > r1 || t0 < b1 || b0 > t1);
    }

    private static boolean circleAabbIntersects(
        float cx,
        float cy,
        float radius,
        float left,
        float right,
        float bottom,
        float top
    ) {
        float cL = cx - radius;
        float cR = cx + radius;
        float cB = cy - radius;
        float cT = cy + radius;
        return aabbIntersects(cL, cR, cB, cT, left, right, bottom, top);
    }

    private static int mix32(int x) {
        x ^= (x >>> 16);
        x *= 0x7feb352d;
        x ^= (x >>> 15);
        x *= 0x846ca68b;
        x ^= (x >>> 16);
        return x;
    }

    private static float clamp1(float v) {
        if (v < -1f) return -1f;
        if (v > 1f) return 1f;
        return v;
    }

    private static final class IntervalList {
        int count = 0;
        final float[] a0 = new float[8];
        final float[] a1 = new float[8];

        void add(float start, float end) {
            if (end <= start) return;
            if (count >= a0.length) return;
            a0[count] = start;
            a1[count] = end;
            count++;
        }

        boolean isEmpty() {
            return count == 0;
        }

        void clear() {
            count = 0;
        }

        void intersectWith(IntervalList other) {
            if (this.count == 0 || other.count == 0) {
                this.count = 0;
                return;
            }

            float[] na0 = new float[8];
            float[] na1 = new float[8];
            int n = 0;

            for (int i = 0; i < this.count; i++) {
                float s0 = this.a0[i];
                float e0 = this.a1[i];
                for (int j = 0; j < other.count; j++) {
                    float s1 = other.a0[j];
                    float e1 = other.a1[j];
                    float s = Math.max(s0, s1);
                    float e = Math.min(e0, e1);
                    if (e > s) {
                        if (n < na0.length) {
                            na0[n] = s;
                            na1[n] = e;
                            n++;
                        }
                    }
                }
            }

            this.count = n;
            for (int i = 0; i < n; i++) {
                this.a0[i] = na0[i];
                this.a1[i] = na1[i];
            }
        }
    }

    private static void addCosRange(IntervalList out, float c0, float c1) {
        out.clear();

        c0 = clamp1(c0);
        c1 = clamp1(c1);
        if (c0 > c1) {
            float t = c0;
            c0 = c1;
            c1 = t;
        }

        if (c0 <= -1f && c1 >= 1f) {
            out.add(0f, MathUtils.PI2);
            return;
        }

        float aMax = (float)Math.acos(c0);
        float aMin = (float)Math.acos(c1);

        if (aMin < aMax) {
            out.add(aMin, aMax);
            out.add(MathUtils.PI2 - aMax, MathUtils.PI2 - aMin);
        }
    }

    private static void addSinRange(IntervalList out, float s0, float s1) {
        out.clear();

        s0 = clamp1(s0);
        s1 = clamp1(s1);
        if (s0 > s1) {
            float t = s0;
            s0 = s1;
            s1 = t;
        }

        if (s0 <= -1f && s1 >= 1f) {
            out.add(0f, MathUtils.PI2);
            return;
        }

        float a0 = (float)Math.asin(s0);
        float a1 = (float)Math.asin(s1);

        addNormalized(out, a0, a1);
        addNormalized(out, (float)Math.PI - a1, (float)Math.PI - a0);
    }

    private static void addNormalized(IntervalList out, float s, float e) {
        final float TWO_PI = MathUtils.PI2;

        while (s < 0f) {
            s += TWO_PI;
            e += TWO_PI;
        }
        while (s >= TWO_PI) {
            s -= TWO_PI;
            e -= TWO_PI;
        }

        if (e <= TWO_PI) {
            out.add(s, e);
        } else {
            out.add(s, TWO_PI);
            out.add(0f, e - TWO_PI);
        }
    }
}
