package space.girlboss.tcmg.game.scene;

import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.utils.LongMap;
import space.girlboss.tcmg.core.debug.PerfProbe;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;

import java.util.IdentityHashMap;

public final class Clusters {

    private Clusters() {}

    public static final float DECOR_PAD = 128f;
    public static final float DECOR_CELL_PAD = 160f;

    public static final class VariantIndexCache {
        SolarMapRuntime.AsteroidRt[] astRef;
        int variantCount;
        int[][] idxByVariant;
    }

    public static final class DecoShadeCache {
        SolarMapRuntime.AsteroidRt[] astRef;

        int arcCount;
        float arcPower;
        float radius;
        float width;
        float radialBrighten;
        float arcBoost;

        float[] cosBaseN;
        float[] sinBaseN;
        float[] radialT;

        float[] powLut;
        int powLutSize;
    }

    public static final class DecoCellCache {
        SolarMapRuntime.AsteroidRt[] astRef;
        int variantCount;
        int cellShift;
        float cellSize;
        LongMap<int[][]> indicesByCellByVariant = new LongMap<>();
    }

    private static final class IntList {
        int[] a = new int[64];
        int n = 0;

        void add(int v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, a.length * 2);
            a[n++] = v;
        }
    }

    public static int[][] buildIdxByVariant(SolarMapRuntime.AsteroidRt[] ast, int variantCount) {
        if (ast == null || variantCount <= 0) return new int[0][0];

        int[] counts = new int[variantCount];
        for (int i = 0; i < ast.length; i++) {
            SolarMapRuntime.AsteroidRt a = ast[i];
            if (a == null) continue;
            int v = a.variant;
            if (v >= 0 && v < variantCount) counts[v]++;
        }

        int[][] idx = new int[variantCount][];
        for (int v = 0; v < variantCount; v++) idx[v] = new int[counts[v]];

        java.util.Arrays.fill(counts, 0);
        for (int i = 0; i < ast.length; i++) {
            SolarMapRuntime.AsteroidRt a = ast[i];
            if (a == null) continue;
            int v = a.variant;
            if (v >= 0 && v < variantCount) {
                idx[v][counts[v]++] = i;
            }
        }

        return idx;
    }

    public static int[][] decoIdxByVariant(
        SolarMapRuntime.DecorationRt d,
        IdentityHashMap<SolarMapRuntime.DecorationRt, VariantIndexCache> cacheMap
    ) {
        if (d == null || d.asteroids == null || d.variants == null) return null;

        VariantIndexCache c = cacheMap.get(d);
        int variantCount = d.variants.length;

        if (c == null) {
            c = new VariantIndexCache();
            cacheMap.put(d, c);
        }

        if (c.astRef != d.asteroids || c.variantCount != variantCount || c.idxByVariant == null) {
            c.astRef = d.asteroids;
            c.variantCount = variantCount;
            c.idxByVariant = buildIdxByVariant(d.asteroids, variantCount);
        }

        return c.idxByVariant;
    }

    public static DecoCellCache decoCells(
        SolarMapRuntime.DecorationRt d,
        IdentityHashMap<SolarMapRuntime.DecorationRt, DecoCellCache> cacheMap
    ) {
        if (d == null || d.asteroids == null || d.variants == null) return null;

        DecoCellCache c = cacheMap.get(d);
        if (c == null) {
            c = new DecoCellCache();
            c.cellShift = 9; // 512
            c.cellSize = (float)(1 << c.cellShift);
            cacheMap.put(d, c);
        }

        int variantCount = d.variants.length;
        if (c.astRef == d.asteroids && c.variantCount == variantCount && !c.indicesByCellByVariant.isEmpty()) {
            return c;
        }

        c.indicesByCellByVariant.clear();
        c.astRef = d.asteroids;
        c.variantCount = variantCount;

        LongMap<IntList[]> tmp = new LongMap<>();

        for (int i = 0; i < d.asteroids.length; i++) {
            SolarMapRuntime.AsteroidRt a = d.asteroids[i];
            if (a == null) continue;

            int v = a.variant;
            if (v < 0 || v >= variantCount) continue;

            float x = d.isJet ? a.ox : a.wx;
            float y = d.isJet ? a.oy : a.wy;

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

    public static DecoShadeCache decoShade(
        SolarMapRuntime.DecorationRt d,
        IdentityHashMap<SolarMapRuntime.DecorationRt, DecoShadeCache> cacheMap
    ) {
        if (d == null || d.asteroids == null) return null;

        boolean needArc = (d.lensStrength > 0f && d.lensArcBoost > 0f);
        boolean needRad = (d.lensStrength > 0f && d.lensRadialBrighten > 0f);
        if (!needArc && !needRad) return null;

        DecoShadeCache c = cacheMap.get(d);
        if (c == null) {
            c = new DecoShadeCache();
            cacheMap.put(d, c);
        }

        int n = Math.max(1, d.asteroids.length);
        int arcCount = Math.max(1, Math.round(d.lensArcCount));
        float arcPower = Math.max(0.01f, d.lensArcPower);

        boolean rebuild =
            (c.astRef != d.asteroids) ||
                (c.cosBaseN == null || c.cosBaseN.length != n) ||
                (c.sinBaseN == null || c.sinBaseN.length != n) ||
                (c.radialT == null || c.radialT.length != n) ||
                (c.arcCount != arcCount) ||
                (c.arcPower != arcPower) ||
                (c.radius != d.radius) ||
                (c.width != d.width) ||
                (c.radialBrighten != d.lensRadialBrighten) ||
                (c.arcBoost != d.lensArcBoost);

        if (!rebuild) return c;

        c.astRef = d.asteroids;
        c.arcCount = arcCount;
        c.arcPower = arcPower;
        c.radius = d.radius;
        c.width = d.width;
        c.radialBrighten = d.lensRadialBrighten;
        c.arcBoost = d.lensArcBoost;

        if (c.cosBaseN == null || c.cosBaseN.length != n) c.cosBaseN = new float[n];
        if (c.sinBaseN == null || c.sinBaseN.length != n) c.sinBaseN = new float[n];
        if (c.radialT == null || c.radialT.length != n) c.radialT = new float[n];

        c.powLutSize = 1024;
        c.powLut = new float[c.powLutSize];
        for (int k = 0; k < c.powLutSize; k++) {
            float arcRaw = k / (float)(c.powLutSize - 1);
            c.powLut[k] = (float)Math.pow(arcRaw, arcPower);
        }

        float band = Math.max(1f, d.width);

        for (int i = 0; i < n; i++) {
            SolarMapRuntime.AsteroidRt a = d.asteroids[i];
            if (a == null) {
                c.cosBaseN[i] = 1f;
                c.sinBaseN[i] = 0f;
                c.radialT[i] = 0f;
                continue;
            }

            float thN = a.baseTheta * arcCount;
            c.cosBaseN[i] = (float)Math.cos(thN);
            c.sinBaseN[i] = (float)Math.sin(thN);

            float rr = (float)Math.sqrt(a.wx * a.wx + a.wy * a.wy);
            float err = Math.abs(rr - d.radius);
            float t = 1f - Math.min(1f, err / band);
            c.radialT[i] = t;
        }

        return c;
    }

    public static void rebuildDecorRingOffsets(SolarMapRuntime.DecorationRt d) {
        if (d == null || d.isJet || d.asteroids == null) return;

        float halfW = Math.max(0.5f, d.width * 0.5f);
        float inner = d.radius - halfW;
        float outer = d.radius + halfW;

        if (outer < inner) { float t = inner; inner = outer; outer = t; }
        if (outer < 0f) outer = 0f;
        if (inner < 0f) inner = 0f;
        if (outer <= inner) outer = inner + 1e-3f;

        boolean uniformArea = true;
        float inner2 = inner * inner;
        float outer2 = outer * outer;

        for (int i = 0; i < d.asteroids.length; i++) {
            SolarMapRuntime.AsteroidRt a = d.asteroids[i];
            if (a == null) continue;

            float r = uniformArea
                ? (float)Math.sqrt(inner2 + (outer2 - inner2) * a.baseU)
                : (inner + (outer - inner) * a.baseU);

            a.wx = (float)Math.cos(a.baseTheta) * r;
            a.wy = (float)Math.sin(a.baseTheta) * r;
        }
    }

    public static long packCell(int cx, int cy) {
        return (((long)cx) << 32) ^ (cy & 0xffffffffL);
    }

    public static int mix32(int x) {
        x ^= (x >>> 16);
        x *= 0x7feb352d;
        x ^= (x >>> 15);
        x *= 0x846ca68b;
        x ^= (x >>> 16);
        return x;
    }

    public static boolean keepByLod(int asteroidIndex, int stride, int salt) {
        if (stride <= 1) return true;
        int h = mix32(asteroidIndex ^ salt);
        long u = h & 0xffff_ffffL;
        long threshold = (1L << 32) / (long) stride;
        return u < threshold;
    }

    public static void renderDecorationClusterPass(
        SpriteBatch batch,
        OrthographicCamera oc,
        PerfProbe perf,
        float timeSec,
        float camZoom,
        float cx,
        float cy,
        SolarMapRuntime.DecorationRt d,
        boolean frontPass,
        IdentityHashMap<SolarMapRuntime.DecorationRt, VariantIndexCache> decoVariantCache,
        IdentityHashMap<SolarMapRuntime.DecorationRt, DecoCellCache> decoCellCache,
        IdentityHashMap<SolarMapRuntime.DecorationRt, DecoShadeCache> decoShadeCache
    ) {
        if (d == null) return;

        if (d.shaderEnabled) {
            renderDecorationShaderPass(
                batch,
                oc,
                perf,
                timeSec,
                cx,
                cy,
                d,
                frontPass
            );

            if (!d.isJet && d.discParticlesEnabled && d.discParticles != null && d.discParticles.length > 0) {
                renderDecorationDiscParticlesPass(
                    batch,
                    oc,
                    perf,
                    timeSec,
                    camZoom,
                    cx,
                    cy,
                    d,
                    frontPass
                );
            }
            return;
        }

        if (d.asteroids == null || d.variants == null) return;
        if (d.asteroids.length == 0 || d.variants.length == 0) return;

        float halfW = oc.viewportWidth * oc.zoom * 0.5f;
        float halfH = oc.viewportHeight * oc.zoom * 0.5f;

        float left   = oc.position.x - halfW;
        float right  = oc.position.x + halfW;
        float bottom = oc.position.y - halfH;
        float top    = oc.position.y + halfH;

        final float orbitAng = d.orbitPhaseRad + (float)Math.toRadians(timeSec * d.orbitDegPerSec);
        final float oCa = (float)Math.cos(orbitAng);
        final float oSa = (float)Math.sin(orbitAng);

        final boolean isJet = d.isJet;
        final int stride = beltStrideForZoom(camZoom);
        final float lodBoost = lodSizeBoostForStride(stride);

        final int salt = mix32(
            (d.order * 1337) ^
                (d.wrap ? 0x51d7348d : 0x2a3f1b7c) ^
                System.identityHashCode(d)
        );

        final float eps = 1.0f;

        final float sCa = (float)Math.cos(-d.wrapSplitRad);
        final float sSa = (float)Math.sin(-d.wrapSplitRad);

        final float tCa = (float)Math.cos(-d.tiltDirRad);
        final float tSa = (float)Math.sin(-d.tiltDirRad);
        final float tCaInv = (float)Math.cos(d.tiltDirRad);
        final float tSaInv = (float)Math.sin(d.tiltDirRad);
        final float squash = Math.max(0.10f, d.tiltCos);

        final float jCa = (float)Math.cos(d.jetTiltRad);
        final float jSa = (float)Math.sin(d.jetTiltRad);

        final boolean doArc = (d.lensStrength > 0f && d.lensArcBoost > 0f);
        final boolean doRad = (d.lensStrength > 0f && d.lensRadialBrighten > 0f);
        final DecoShadeCache shade = (doArc || doRad) ? decoShade(d, decoShadeCache) : null;

        final float offN   = (doArc && shade != null) ? (orbitAng - d.wrapSplitRad) * shade.arcCount : 0f;
        final float offCos = (doArc && shade != null) ? (float)Math.cos(offN) : 1f;
        final float offSin = (doArc && shade != null) ? (float)Math.sin(offN) : 0f;

        final DecoCellCache cells = (!isJet) ? decoCells(d, decoCellCache) : null;

        if (cells != null) {
            renderDecorationRingCellsFast(
                batch, perf, timeSec,
                cx, cy, d, frontPass,
                left, right, bottom, top,
                d.variants, cells,
                stride, lodBoost, salt,
                oCa, oSa,
                sCa, sSa,
                tCa, tSa, tCaInv, tSaInv, squash,
                eps,
                doArc, doRad, shade,
                offCos, offSin
            );
            return;
        }

        int[][] idxByV = decoIdxByVariant(d, decoVariantCache);
        if (idxByV == null) return;

        renderDecorationJetsFast(
            batch, perf, timeSec,
            cx, cy, d, frontPass,
            left, right, bottom, top,
            d.variants, idxByV,
            stride, lodBoost, salt,
            sCa, sSa,
            tCa, tSa, tCaInv, tSaInv, squash,
            jCa, jSa,
            eps,
            doRad, shade
        );
    }
    private static void renderDecorationDiscParticlesPass(
        SpriteBatch batch,
        OrthographicCamera oc,
        PerfProbe perf,
        float timeSec,
        float camZoom,
        float cx,
        float cy,
        SolarMapRuntime.DecorationRt d,
        boolean frontPass
    ) {
        if (d.discParticles == null || d.discParticles.length == 0) return;

        float halfW = oc.viewportWidth * oc.zoom * 0.5f;
        float halfH = oc.viewportHeight * oc.zoom * 0.5f;

        float left   = oc.position.x - halfW;
        float right  = oc.position.x + halfW;
        float bottom = oc.position.y - halfH;
        float top    = oc.position.y + halfH;

        float paddedLeft   = left   - DECOR_CELL_PAD;
        float paddedRight  = right  + DECOR_CELL_PAD;
        float paddedBottom = bottom - DECOR_CELL_PAD;
        float paddedTop    = top    + DECOR_CELL_PAD;

        final float orbitAng = d.orbitPhaseRad + (float)Math.toRadians(timeSec * d.orbitDegPerSec);
        final float oCa = (float)Math.cos(orbitAng);
        final float oSa = (float)Math.sin(orbitAng);

        final float sCa = (float)Math.cos(-d.wrapSplitRad);
        final float sSa = (float)Math.sin(-d.wrapSplitRad);

        final float tCa = (float)Math.cos(-d.tiltDirRad);
        final float tSa = (float)Math.sin(-d.tiltDirRad);
        final float tCaInv = (float)Math.cos(d.tiltDirRad);
        final float tSaInv = (float)Math.sin(d.tiltDirRad);
        final float squash = Math.max(0.10f, d.tiltCos);

        final float eps = 1.0f;

        final int stride = beltStrideForZoom(camZoom);
        final int salt = mix32((d.order * 1337) ^ System.identityHashCode(d) ^ 0x5aa5123d);

        float lastAlpha = Float.NaN;

        for (int i = 0; i < d.discParticles.length; i++) {
            if (!keepByLod(i, stride, salt)) continue;

            SolarMapRuntime.DiscParticleRt p = d.discParticles[i];
            if (p == null) continue;

            float theta = p.baseTheta + (float)Math.toRadians(timeSec * p.orbitDegPerSec);
            float lx = (float)Math.cos(theta) * p.radius;
            float ly = (float)Math.sin(theta) * p.radius;

            float x1 = lx * oCa - ly * oSa;
            float y1 = lx * oSa + ly * oCa;

            boolean isFront = true;
            if (d.wrap) {
                float ys = x1 * sSa + y1 * sCa;
                if (ys <= -eps) isFront = true;
                else if (ys >= eps) isFront = false;
                else isFront = (mix32(i ^ salt) & 1) == 0;

                if (isFront != frontPass) continue;
            } else {
                if (frontPass) continue;
            }

            float xt = x1 * tCa - y1 * tSa;
            float yt = x1 * tSa + y1 * tCa;
            yt *= squash;

            float px = xt * tCaInv - yt * tSaInv;
            float py = xt * tSaInv + yt * tCaInv;

            float worldX = cx + px;
            float worldY = cy + py;

            if (worldX < paddedLeft || worldX > paddedRight || worldY < paddedBottom || worldY > paddedTop) {
                continue;
            }

            Texture tex;
            float stretch = 1f;

            if (p.variant == 1) {
                tex = DISC_STREAK_TEX;
                stretch = p.tangentialStretch;
            } else if (p.variant == 2) {
                tex = DISC_GLOW_TEX;
                stretch = 1.25f;
            } else {
                tex = DISC_DOT_TEX;
                stretch = 1f;
            }

            if (tex == null) continue;

            float baseSize = 48f * p.scale;
            float w = baseSize * stretch;
            float h = baseSize;

            float drawX = worldX - w * 0.5f;
            float drawY = worldY - h * 0.5f;

            if (drawX > right + DECOR_CELL_PAD || drawX + w < left - DECOR_CELL_PAD ||
                drawY > top + DECOR_CELL_PAD || drawY + h < bottom - DECOR_CELL_PAD) {
                continue;
            }

            float tangentialDeg = (float)Math.toDegrees(theta + Math.PI * 0.5);
            float rotDeg = tangentialDeg + d.spriteTiltDeg;

            float aMul = p.alpha;
            if (d.wrap && !isFront) aMul *= 0.80f;
            if (p.bright) aMul *= 1.20f;
            if (aMul > 1f) aMul = 1f;
            if (aMul <= 0.01f) continue;

            if (Float.isNaN(lastAlpha) || Math.abs(lastAlpha - aMul) > 0.0001f) {
                batch.setColor(1f, 1f, 1f, aMul);
                lastAlpha = aMul;
            }

            batch.draw(
                tex,
                drawX, drawY,
                w * 0.5f, h * 0.5f,
                w, h,
                1f, 1f,
                rotDeg,
                0, 0,
                tex.getWidth(), tex.getHeight(),
                false, false
            );

            perf.decoAsteroidsDrawn++;
        }

        batch.setColor(1f, 1f, 1f, 1f);
    }
    private static void renderDecorationJetsFast(
        SpriteBatch batch,
        PerfProbe perf,
        float timeSec,
        float cx,
        float cy,
        SolarMapRuntime.DecorationRt d,
        boolean frontPass,
        float left,
        float right,
        float bottom,
        float top,
        TextureRegion[] regs,
        int[][] idxByV,
        int stride,
        float lodBoost,
        int salt,
        float sCa,
        float sSa,
        float tCa,
        float tSa,
        float tCaInv,
        float tSaInv,
        float squash,
        float jCa,
        float jSa,
        float eps,
        boolean doRad,
        DecoShadeCache shade
    ) {
        final boolean wrap = d.wrap;
        final boolean crisp = d.crispSprite;
        final boolean doProjection = d.allowLineTilt;

        final float paddedLeft   = left   - DECOR_CELL_PAD;
        final float paddedRight  = right  + DECOR_CELL_PAD;
        final float paddedBottom = bottom - DECOR_CELL_PAD;
        final float paddedTop    = top    + DECOR_CELL_PAD;

        final float len = Math.max(1f, d.jetLen);
        final float half = d.jetHalfLen;

        float attachOffset = 0f;
        if (d.jetAttachMode == 1) attachOffset = +half;
        else if (d.jetAttachMode == 2) attachOffset = -half;

        float lastAlpha = Float.NaN;

        for (int vIdx = 0; vIdx < regs.length; vIdx++) {
            int[] idxArr = idxByV[vIdx];
            if (idxArr == null || idxArr.length == 0) continue;

            TextureRegion reg = regs[vIdx];
            if (reg == null) continue;

            final float tw = reg.getRegionWidth();
            final float th = reg.getRegionHeight();

            for (int p = 0; p < idxArr.length; p++) {
                final int i = idxArr[p];
                if (!keepByLod(i, stride, salt)) continue;

                final SolarMapRuntime.AsteroidRt a = d.asteroids[i];
                if (a == null) continue;

                float y = a.oy + timeSec * d.jetSpeed;
                if (len > 1f) {
                    y = (y + half) % len;
                    if (y < 0f) y += len;
                    y -= half;
                }
                y += attachOffset;

                final float x1 = a.ox * jCa - y * jSa;
                final float y1 = a.ox * jSa + y * jCa;

                boolean isFront = true;
                if (wrap) {
                    final float ys = x1 * sSa + y1 * sCa;
                    if (ys <= -eps) isFront = true;
                    else if (ys >= eps) isFront = false;
                    else isFront = (mix32(i ^ salt) & 1) == 0;

                    if (isFront != frontPass) continue;
                }

                float aMul = wrap ? (isFront ? d.frontAlpha : d.behindAlpha) : d.frontAlpha;
                if (shade != null && doRad) {
                    aMul *= (1f + d.lensRadialBrighten * shade.radialT[i]);
                }

                if (aMul <= 0f) continue;
                if (aMul > 1f) aMul = 1f;

                final float px;
                final float py;

                if (crisp || !doProjection) {
                    px = x1;
                    py = y1;
                } else {
                    float xt = x1 * tCa - y1 * tSa;
                    float yt = x1 * tSa + y1 * tCa;
                    yt *= squash;

                    px = xt * tCaInv - yt * tSaInv;
                    py = xt * tSaInv + yt * tCaInv;
                }

                final float worldX = cx + px;
                final float worldY = cy + py;

                if (worldX < paddedLeft || worldX > paddedRight || worldY < paddedBottom || worldY > paddedTop) {
                    continue;
                }

                final float w = tw * a.scale * lodBoost;
                final float h = th * a.scale * lodBoost;

                float drawX = worldX - w * 0.5f;
                float drawY = worldY - h * 0.5f;

                if (drawX > right + DECOR_CELL_PAD || drawX + w < left - DECOR_CELL_PAD ||
                    drawY > top + DECOR_CELL_PAD || drawY + h < bottom - DECOR_CELL_PAD) {
                    continue;
                }

                if (crisp) {
                    drawX = Math.round(drawX);
                    drawY = Math.round(drawY);
                }

                float rotDeg = crisp ? 0f : ((a.spinPhaseDeg + (timeSec * a.spinDegPerSec) + d.spriteTiltDeg) % 360f);

                if (Float.isNaN(lastAlpha) || Math.abs(lastAlpha - aMul) > 0.0001f) {
                    batch.setColor(1f, 1f, 1f, aMul);
                    lastAlpha = aMul;
                }

                batch.draw(
                    reg,
                    drawX, drawY,
                    w * 0.5f, h * 0.5f,
                    w, h,
                    1f, 1f,
                    rotDeg
                );

                perf.decoAsteroidsDrawn++;
            }
        }

        batch.setColor(1f, 1f, 1f, 1f);
    }

    private static void renderDecorationRingCellsFast(
        SpriteBatch batch,
        PerfProbe perf,
        float timeSec,
        float cx,
        float cy,
        SolarMapRuntime.DecorationRt d,
        boolean frontPass,
        float left,
        float right,
        float bottom,
        float top,
        TextureRegion[] regs,
        DecoCellCache cells,
        int stride,
        float lodBoost,
        int salt,
        float oCa,
        float oSa,
        float sCa,
        float sSa,
        float tCa,
        float tSa,
        float tCaInv,
        float tSaInv,
        float squash,
        float eps,
        boolean doArc,
        boolean doRad,
        DecoShadeCache shade,
        float offCos,
        float offSin
    ) {
        final float paddedLeft   = left   - DECOR_CELL_PAD;
        final float paddedRight  = right  + DECOR_CELL_PAD;
        final float paddedBottom = bottom - DECOR_CELL_PAD;
        final float paddedTop    = top    + DECOR_CELL_PAD;

        final boolean wrap = d.wrap;
        final boolean crisp = d.crispSprite;

        float lastAlpha = Float.NaN;

        float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;

        {
            float l = left - DECOR_CELL_PAD;
            float r = right + DECOR_CELL_PAD;
            float bt = bottom - DECOR_CELL_PAD;
            float tp = top + DECOR_CELL_PAD;

            float[] xs = { l, r, r, l };
            float[] ys = { bt, bt, tp, tp };

            for (int k = 0; k < 4; k++) {
                float wx = xs[k] - cx;
                float wy = ys[k] - cy;

                if (!d.crispSprite) {
                    float xt = wx * tCa - wy * tSa;
                    float yt = wx * tSa + wy * tCa;
                    yt /= squash;
                    wx = xt * tCaInv - yt * tSaInv;
                    wy = xt * tSaInv + yt * tCaInv;
                }

                float xL = wx * oCa + wy * oSa;
                float yL = wx * -oSa + wy * oCa;

                if (xL < minX) minX = xL;
                if (xL > maxX) maxX = xL;
                if (yL < minY) minY = yL;
                if (yL > maxY) maxY = yL;
            }
        }

        int cX0 = (int)Math.floor(minX / cells.cellSize);
        int cX1 = (int)Math.floor(maxX / cells.cellSize);
        int cY0 = (int)Math.floor(minY / cells.cellSize);
        int cY1 = (int)Math.floor(maxY / cells.cellSize);

        for (int cyCell = cY0; cyCell <= cY1; cyCell++) {
            for (int cxCell = cX0; cxCell <= cX1; cxCell++) {
                int[][] byV = cells.indicesByCellByVariant.get(packCell(cxCell, cyCell));
                if (byV == null) continue;

                for (int vIdx = 0; vIdx < regs.length; vIdx++) {
                    int[] idxArr = byV[vIdx];
                    if (idxArr == null || idxArr.length == 0) continue;

                    TextureRegion reg = regs[vIdx];
                    if (reg == null) continue;

                    final float tw = reg.getRegionWidth();
                    final float th = reg.getRegionHeight();

                    for (int p = 0; p < idxArr.length; p++) {
                        final int i = idxArr[p];
                        if (!keepByLod(i, stride, salt)) continue;

                        final SolarMapRuntime.AsteroidRt a = d.asteroids[i];
                        if (a == null) continue;

                        final float x1 = a.wx * oCa - a.wy * oSa;
                        final float y1 = a.wx * oSa + a.wy * oCa;

                        boolean isFront = true;
                        if (wrap) {
                            final float ys = x1 * sSa + y1 * sCa;
                            if (ys <= -eps) isFront = true;
                            else if (ys >= eps) isFront = false;
                            else isFront = (mix32(i ^ salt) & 1) == 0;

                            if (isFront != frontPass) continue;
                        }

                        float aMul = wrap ? (isFront ? d.frontAlpha : d.behindAlpha) : d.frontAlpha;

                        if (shade != null) {
                            if (doArc) {
                                float cosThetaN = shade.cosBaseN[i] * offCos - shade.sinBaseN[i] * offSin;
                                float arcRaw = 0.5f + 0.5f * cosThetaN;

                                int lutIdx = (int)(arcRaw * (shade.powLutSize - 1));
                                if (lutIdx < 0) lutIdx = 0;
                                else if (lutIdx >= shade.powLutSize) lutIdx = shade.powLutSize - 1;

                                float arc = shade.powLut[lutIdx];
                                aMul *= (1f + d.lensArcBoost * arc);

                                if (wrap && !isFront) aMul *= 0.80f;
                            }

                            if (doRad) {
                                aMul *= (1f + d.lensRadialBrighten * shade.radialT[i]);
                            }
                        }

                        if (aMul <= 0f) continue;
                        if (aMul > 1f) aMul = 1f;

                        final float px;
                        final float py;

                        if (crisp) {
                            px = x1;
                            py = y1;
                        } else {
                            float xt = x1 * tCa - y1 * tSa;
                            float yt = x1 * tSa + y1 * tCa;
                            yt *= squash;

                            px = xt * tCaInv - yt * tSaInv;
                            py = xt * tSaInv + yt * tCaInv;
                        }

                        final float worldX = cx + px;
                        final float worldY = cy + py;

                        if (worldX < paddedLeft || worldX > paddedRight || worldY < paddedBottom || worldY > paddedTop) {
                            continue;
                        }

                        final float w = tw * a.scale * lodBoost;
                        final float h = th * a.scale * lodBoost;

                        float drawX = worldX - w * 0.5f;
                        float drawY = worldY - h * 0.5f;

                        if (drawX > right + DECOR_CELL_PAD || drawX + w < left - DECOR_CELL_PAD ||
                            drawY > top + DECOR_CELL_PAD || drawY + h < bottom - DECOR_CELL_PAD) {
                            continue;
                        }

                        if (crisp) {
                            drawX = Math.round(drawX);
                            drawY = Math.round(drawY);
                        }

                        float rotDeg = crisp ? 0f : ((a.spinPhaseDeg + (timeSec * a.spinDegPerSec) + d.spriteTiltDeg) % 360f);

                        if (Float.isNaN(lastAlpha) || Math.abs(lastAlpha - aMul) > 0.0001f) {
                            batch.setColor(1f, 1f, 1f, aMul);
                            lastAlpha = aMul;
                        }

                        batch.draw(
                            reg,
                            drawX, drawY,
                            w * 0.5f, h * 0.5f,
                            w, h,
                            1f, 1f,
                            rotDeg
                        );

                        perf.decoAsteroidsDrawn++;
                    }
                }
            }
        }

        batch.setColor(1f, 1f, 1f, 1f);
    }

    public static int beltStrideForZoom(float zoom) {
        final float eps = 0.06f;
        float z = zoom - eps;

        if (z <= 1f)  return 1;
        if (z <= 2f)  return 2;
        if (z <= 4f)  return 4;
        if (z <= 8f)  return 8;
        if (z <= 16f) return 16;
        return 24;
    }

    public static float lodSizeBoostForStride(int stride) {
        if (stride <= 1)  return 1.0f;
        if (stride <= 2)  return 1.6f;
        if (stride <= 4)  return 2.4f;
        if (stride <= 8)  return 3.4f;
        if (stride <= 16) return 4.8f;
        return 6.5f;
    }

    private static ShaderProgram CLUSTER_SHADER;
    private static Texture WHITE_PIXEL;
    private static Texture DISC_DOT_TEX;
    private static Texture DISC_STREAK_TEX;
    private static Texture DISC_GLOW_TEX;
    private static final Matrix4 SHADER_MAT = new Matrix4();

    private static Texture makeDiscDotTex() {
        int s = 16;
        Pixmap pm = new Pixmap(s, s, Pixmap.Format.RGBA8888);
        pm.setColor(0f, 0f, 0f, 0f);
        pm.fill();

        float c = (s - 1) * 0.5f;
        float rMax = s * 0.28f;

        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float dx = x - c;
                float dy = y - c;
                float r = (float)Math.sqrt(dx * dx + dy * dy) / rMax;
                if (r >= 1f) continue;

                float a = 1f - r;
                a *= a;
                pm.setColor(1f, 1f, 1f, a);
                pm.drawPixel(x, y);
            }
        }

        Texture t = new Texture(pm);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pm.dispose();
        return t;
    }

    private static Texture makeDiscGlowTex() {
        int s = 24;
        Pixmap pm = new Pixmap(s, s, Pixmap.Format.RGBA8888);
        pm.setColor(0f, 0f, 0f, 0f);
        pm.fill();

        float c = (s - 1) * 0.5f;
        float rMax = s * 0.42f;

        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float dx = x - c;
                float dy = y - c;
                float r = (float)Math.sqrt(dx * dx + dy * dy) / rMax;
                if (r >= 1f) continue;

                float a = 1f - r;
                a = a * a * a;
                pm.setColor(1f, 1f, 1f, a);
                pm.drawPixel(x, y);
            }
        }

        Texture t = new Texture(pm);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pm.dispose();
        return t;
    }

    private static Texture makeDiscStreakTex() {
        int w = 32;
        int h = 12;
        Pixmap pm = new Pixmap(w, h, Pixmap.Format.RGBA8888);
        pm.setColor(0f, 0f, 0f, 0f);
        pm.fill();

        float cx = (w - 1) * 0.5f;
        float cy = (h - 1) * 0.5f;
        float rx = w * 0.42f;
        float ry = h * 0.28f;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float dx = (x - cx) / rx;
                float dy = (y - cy) / ry;
                float d = dx * dx + dy * dy;
                if (d >= 1f) continue;

                float a = 1f - d;
                a *= a;
                pm.setColor(1f, 1f, 1f, a);
                pm.drawPixel(x, y);
            }
        }

        Texture t = new Texture(pm);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pm.dispose();
        return t;
    }

    private static void ensureShaderResources() {
        if (WHITE_PIXEL == null) {
            Pixmap pm = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            pm.setColor(1f, 1f, 1f, 1f);
            pm.fill();
            WHITE_PIXEL = new Texture(pm);
            pm.dispose();
        }
        if (DISC_DOT_TEX == null) {
            DISC_DOT_TEX = makeDiscDotTex();
        }
        if (DISC_STREAK_TEX == null) {
            DISC_STREAK_TEX = makeDiscStreakTex();
        }
        if (DISC_GLOW_TEX == null) {
            DISC_GLOW_TEX = makeDiscGlowTex();
        }
        if (CLUSTER_SHADER == null) {
            ShaderProgram.pedantic = false;
            CLUSTER_SHADER = new ShaderProgram(VERT_SRC, FRAG_SRC);
            if (!CLUSTER_SHADER.isCompiled()) {
                throw new IllegalStateException("Cluster shader compile failed:\n" + CLUSTER_SHADER.getLog());
            }
        }
    }

    public static void disposeShaderResources() {
        if (CLUSTER_SHADER != null) {
            CLUSTER_SHADER.dispose();
            CLUSTER_SHADER = null;
        }
        if (WHITE_PIXEL != null) {
            WHITE_PIXEL.dispose();
            WHITE_PIXEL = null;
        }
        if (DISC_DOT_TEX != null) {
            DISC_DOT_TEX.dispose();
            DISC_DOT_TEX = null;
        }
        if (DISC_STREAK_TEX != null) {
            DISC_STREAK_TEX.dispose();
            DISC_STREAK_TEX = null;
        }
        if (DISC_GLOW_TEX != null) {
            DISC_GLOW_TEX.dispose();
            DISC_GLOW_TEX = null;
        }
    }
    private static void renderDecorationShaderPass(
        SpriteBatch batch,
        OrthographicCamera oc,
        PerfProbe perf,
        float timeSec,
        float cx,
        float cy,
        SolarMapRuntime.DecorationRt d,
        boolean frontPass
    ) {
        ensureShaderResources();

        float halfW = oc.viewportWidth * oc.zoom * 0.5f;
        float halfH = oc.viewportHeight * oc.zoom * 0.5f;

        float left   = oc.position.x - halfW;
        float right  = oc.position.x + halfW;
        float bottom = oc.position.y - halfH;
        float top    = oc.position.y + halfH;

        float alpha = d.wrap ? (frontPass ? d.frontAlpha : d.behindAlpha) : d.frontAlpha;
        if (alpha <= 0.001f) return;

        float quadX, quadY, quadW, quadH;

        if (d.isJet) {
            float pad = DECOR_PAD;
            float halfWidth = Math.max(1f, d.width * 0.5f) + pad;

            float forward;
            float backward;

            if (d.jetAttachMode == 1 || d.jetAttachMode == 2) {
                forward = Math.max(1f, d.jetLen) + pad;
                backward = pad;
            } else {
                forward = Math.max(1f, d.jetHalfLen) + pad;
                backward = Math.max(1f, d.jetHalfLen) + pad;
            }

            float ca = (float)Math.cos(d.jetTiltRad);
            float sa = (float)Math.sin(d.jetTiltRad);

            float minLocalX = -halfWidth;
            float maxLocalX = +halfWidth;
            float minLocalY = -backward;
            float maxLocalY = +forward;

            float[] xs = { minLocalX, maxLocalX, maxLocalX, minLocalX };
            float[] ys = { minLocalY, minLocalY, maxLocalY, maxLocalY };

            float minWX = Float.POSITIVE_INFINITY, maxWX = Float.NEGATIVE_INFINITY;
            float minWY = Float.POSITIVE_INFINITY, maxWY = Float.NEGATIVE_INFINITY;

            for (int i = 0; i < 4; i++) {
                float wx = cx + xs[i] * ca - ys[i] * sa;
                float wy = cy + xs[i] * sa + ys[i] * ca;

                if (wx < minWX) minWX = wx;
                if (wx > maxWX) maxWX = wx;
                if (wy < minWY) minWY = wy;
                if (wy > maxWY) maxWY = wy;
            }

            if (maxWX < left || minWX > right || maxWY < bottom || minWY > top) return;

            quadX = minWX;
            quadY = minWY;
            quadW = maxWX - minWX;
            quadH = maxWY - minWY;
        } else {
            float outer = d.radius + d.width + DECOR_PAD;
            if (cx + outer < left || cx - outer > right || cy + outer < bottom || cy - outer > top) return;

            quadX = cx - outer;
            quadY = cy - outer;
            quadW = outer * 2f;
            quadH = outer * 2f;
        }

        ShaderProgram old = batch.getShader();
        batch.flush();
        batch.setShader(CLUSTER_SHADER);

        ShaderProgram sh = CLUSTER_SHADER;

        sh.setUniformMatrix("u_projTrans", batch.getProjectionMatrix());
        sh.setUniformf("u_time", timeSec);
        sh.setUniformf("u_center", cx, cy);
        sh.setUniformf("u_alphaMul", alpha);

        sh.setUniformi("u_isJet", d.isJet ? 1 : 0);
        sh.setUniformi("u_wrap", d.wrap ? 1 : 0);
        sh.setUniformi("u_frontPass", frontPass ? 1 : 0);
        sh.setUniformi("u_jetAttachMode", d.jetAttachMode);
        sh.setUniformf("u_radius", d.radius);
        sh.setUniformf("u_width", d.width);
        sh.setUniformf("u_tiltCos", Math.max(0.10f, d.tiltCos));
        sh.setUniformf("u_tiltDirRad", d.tiltDirRad);
        sh.setUniformf("u_wrapSplitRad", d.wrapSplitRad);

        sh.setUniformf("u_jetLen", Math.max(1f, d.jetLen));
        sh.setUniformf("u_jetHalfLen", Math.max(1f, d.jetHalfLen));
        sh.setUniformf("u_jetTiltRad", d.jetTiltRad);
        sh.setUniformf("u_jetSpeed", d.jetSpeed);

        sh.setUniformf("u_coreColor", d.shaderCoreR, d.shaderCoreG, d.shaderCoreB, d.shaderCoreA);
        sh.setUniformf("u_hotColor",  d.shaderHotR,  d.shaderHotG,  d.shaderHotB,  d.shaderHotA);
        sh.setUniformf("u_warmColor", d.shaderWarmR, d.shaderWarmG, d.shaderWarmB, d.shaderWarmA);
        sh.setUniformf("u_dustColor", d.shaderDustR, d.shaderDustG, d.shaderDustB, d.shaderDustA);
        sh.setUniformf("u_edgeColor", d.shaderEdgeR, d.shaderEdgeG, d.shaderEdgeB, d.shaderEdgeA);

        sh.setUniformf("u_glow", d.shaderGlow);
        sh.setUniformf("u_sharpness", d.shaderSharpness);
        sh.setUniformf("u_noiseScaleA", d.shaderNoiseScaleA);
        sh.setUniformf("u_noiseScaleB", d.shaderNoiseScaleB);
        sh.setUniformf("u_flowSpeed", d.shaderFlowSpeed);
        sh.setUniformf("u_bandStrength", d.shaderBandStrength);
        sh.setUniformf("u_detailStrength", d.shaderDetailStrength);
        sh.setUniformf("u_edgeSoftness", d.shaderEdgeSoftness);

        sh.setUniformf("u_seed", (float)((d.order * 131) ^ System.identityHashCode(d)));

        batch.setColor(1f, 1f, 1f, 1f);
        batch.draw(WHITE_PIXEL, quadX, quadY, quadW, quadH);

        batch.flush();
        batch.setShader(old);
    }
    private static final String VERT_SRC = """
attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;

uniform mat4 u_projTrans;

varying vec4 v_color;
varying vec2 v_uv;
varying vec2 v_world;

void main() {
    v_color = a_color;
    v_uv = a_texCoord0;
    v_world = a_position.xy;
    gl_Position = u_projTrans * a_position;
}
""";
    private static final String FRAG_SRC = """
#ifdef GL_ES
precision mediump float;
#endif

varying vec4 v_color;
varying vec2 v_uv;
varying vec2 v_world;

uniform float u_time;
uniform vec2  u_center;
uniform float u_alphaMul;

uniform int   u_isJet;
uniform int   u_wrap;
uniform int   u_frontPass;

uniform float u_radius;
uniform float u_width;
uniform float u_tiltCos;
uniform float u_tiltDirRad;
uniform float u_wrapSplitRad;

uniform float u_jetLen;
uniform float u_jetHalfLen;
uniform float u_jetTiltRad;
uniform float u_jetSpeed;

uniform vec4 u_coreColor;
uniform vec4 u_hotColor;
uniform vec4 u_warmColor;
uniform vec4 u_dustColor;
uniform vec4 u_edgeColor;

uniform int u_jetAttachMode;

uniform float u_glow;
uniform float u_sharpness;
uniform float u_noiseScaleA;
uniform float u_noiseScaleB;
uniform float u_flowSpeed;
uniform float u_bandStrength;
uniform float u_detailStrength;
uniform float u_edgeSoftness;

uniform float u_seed;

float saturate(float x) {
    return clamp(x, 0.0, 1.0);
}

vec2 rot(vec2 p, float a) {
    float c = cos(a);
    float s = sin(a);
    return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
}

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);

    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));

    vec2 u = f * f * (3.0 - 2.0 * f);

    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    v += a * noise2(p); p *= 2.02; a *= 0.5;
    v += a * noise2(p); p *= 2.03; a *= 0.5;
    v += a * noise2(p); p *= 2.01; a *= 0.5;
    v += a * noise2(p);
    return v;
}

float ridge(float x) {
    x = abs(x * 2.0 - 1.0);
    return 1.0 - x;
}

void main() {
    vec2 p = v_world - u_center;

    // =========================================================
    // JET MODE
    // =========================================================
    if (u_isJet == 1) {
                 vec2 q = rot(p, -u_jetTiltRad);

                 float x = q.x;
                 float y = q.y;

                 float halfW = max(1.0, u_width * 0.5);
                 float halfL = max(1.0, u_jetHalfLen);
                 float len   = max(2.0, u_jetLen);

                 // IMPORTANT:
                 // The decoration center is the attachment/root point for attached jets.
                 // start  -> jet grows from center toward +Y in jet-local space
                 // end    -> jet grows from center toward -Y in jet-local space
                 // center -> jet is centered on the decoration center
                 float yAxis;
                 bool inside;

                 if (u_jetAttachMode == 1) {
                     // start-attached: valid range [0 .. len], root at y=0
                     yAxis = y;
                     inside = (yAxis >= 0.0 && yAxis <= len);
                 } else if (u_jetAttachMode == 2) {
                     // end-attached: valid range [0 .. len], root at y=0 but extending backward
                     yAxis = -y;
                     inside = (yAxis >= 0.0 && yAxis <= len);
                 } else {
                     // centered: valid range [-halfL .. +halfL]
                     yAxis = y + halfL;
                     inside = (y >= -halfL && y <= halfL);
                 }

                 if (!inside) discard;

                 float t = saturate(yAxis / len);

                 float lengthMask;
                 if (u_jetAttachMode == 0) {
                     float c = abs(t * 2.0 - 1.0);
                     lengthMask = 1.0 - smoothstep(0.82, 1.0, c);
                 } else {
                     float body = 1.0 - smoothstep(0.90, 1.0, t);
                     float rootBoost = mix(0.92, 1.10, 1.0 - smoothstep(0.0, 0.18, t));
                     lengthMask = body * rootBoost;
                 }

                 float widthGrow = mix(0.72, 1.15, pow(t, 0.85));
                 float localHalfW = halfW * widthGrow;

                 float r = abs(x) / max(1.0, localHalfW);

                 float coreMask = 1.0 - smoothstep(0.18, 0.52 + u_edgeSoftness * 0.25, r);
                 float hotMask  = 1.0 - smoothstep(0.35, 0.90 + u_edgeSoftness * 0.35, r);
                 float glowMask = 1.0 - smoothstep(0.75, 1.90 + u_glow * 0.90, r);

                 if (glowMask <= 0.001 || lengthMask <= 0.001) discard;

                 float flowDir = (u_jetAttachMode == 2) ? -1.0 : 1.0;
                 float flow = u_time * u_jetSpeed * u_flowSpeed * flowDir;

                 vec2 nUvA = vec2(yAxis * u_noiseScaleA + flow, x * u_noiseScaleA * 1.35);
                 vec2 nUvB = vec2(yAxis * u_noiseScaleB + flow * 0.55, x * u_noiseScaleB * 2.10);

                 vec2 warp;
                 warp.x = fbm(nUvA * 0.65 + vec2(u_seed, 1.7)) - 0.5;
                 warp.y = fbm(nUvB * 0.55 + vec2(3.1, u_seed)) - 0.5;
                 warp *= 0.75;

                 float n1 = fbm(nUvA + warp + vec2(u_seed, 0.0));
                 float n2 = fbm(nUvB - warp + vec2(0.0, u_seed));
                 float n3 = noise2(vec2(yAxis * 0.08 + flow * 0.22, x * 0.18 + u_seed * 0.13));

                 float streaks = ridge(fract(yAxis * 0.045 + n1 * 0.35 + flow * 0.08));
                 streaks = mix(0.72, 1.28, streaks);

                 float turbulence = mix(0.78, 1.22, n1);
                 float detail     = mix(0.80, 1.20, n2);
                 float breakup    = mix(0.85, 1.15, n3);

                 float axialVar = mix(0.92, 1.08, fbm(vec2(t * 5.0 + u_seed, x * 0.06)));

                 float core  = pow(saturate(coreMask), max(1.2, u_sharpness * 1.35));
                 float hot   = pow(saturate(hotMask),  max(1.0, u_sharpness * 0.95));
                 float shell = pow(saturate(glowMask), 0.78);

                 core *= turbulence * streaks;
                 hot  *= detail * axialVar;
                 shell *= breakup;

                 float alpha =
                       core * 0.95
                     + hot  * 0.42
                     + shell * 0.18;

                 alpha *= lengthMask;
                 alpha *= mix(0.90, 1.10, u_detailStrength);
                 alpha = saturate(alpha);

                 vec3 col = vec3(0.0);
                 col += u_dustColor.rgb * shell * 0.38;
                 col += u_warmColor.rgb * shell * 0.75;
                 col += u_hotColor.rgb  * hot   * 0.95;
                 col += u_coreColor.rgb * core  * 1.30;
                 col += u_edgeColor.rgb * smoothstep(0.35, 0.95, glowMask) * 0.14 * shell;

                 if (u_jetAttachMode != 0) {
                     float root = 1.0 - smoothstep(0.0, 0.22, t);
                     col *= mix(1.0, 1.12, root);
                 }

                 gl_FragColor = vec4(col, saturate(alpha * u_alphaMul));
                 return;
             }

   // =========================================================
   // RING MODE
   // =========================================================
   vec2 q = rot(p, -u_tiltDirRad);
   q.y /= max(0.10, u_tiltCos);
   q = rot(q, u_tiltDirRad);

   float r = length(q);

   float inner = max(0.0, u_radius - u_width * 0.5);
   float outer = u_radius + u_width * 0.5;
   float mid   = 0.5 * (inner + outer);
   float halfBand = max(1.0, outer - mid);

   float bandDist = abs(r - mid) / halfBand;
   float band = 1.0 - smoothstep(1.0 - u_edgeSoftness, 1.0, bandDist);
   if (band <= 0.001) discard;

   // normalized radial position across band
   float rt = clamp((r - inner) / max(1.0, outer - inner), 0.0, 1.0);

   float theta = atan(q.y, q.x);

           // soft front/back split
           vec2 s = rot(q, -u_wrapSplitRad);
           float ys = s.y;

           float splitSoftness = max(2.0, u_width * 0.00);

           float frontWeight = 1.0 - smoothstep(-splitSoftness, splitSoftness, ys);
           float backWeight  = 1.0 - frontWeight;

           float passWeight = 1.0;
           if (u_wrap == 1) {
               passWeight = (u_frontPass == 1) ? frontWeight : backWeight;
               if (passWeight <= 0.001) discard;
           }

           // base UVs
           vec2 uvA = q * u_noiseScaleA + vec2(u_time * u_flowSpeed * 0.10, u_seed);
           vec2 uvB = q * u_noiseScaleB + vec2(-u_time * u_flowSpeed * 0.05, u_seed * 0.37);

           // mild domain warp
           vec2 warp;
           warp.x = fbm(uvA * 0.50 + vec2(1.7, u_seed)) - 0.5;
           warp.y = fbm(uvB * 0.45 + vec2(u_seed, 2.3)) - 0.5;
           warp *= 0.55;

           // main breakup
           float nA = fbm(uvA + warp);
           float nB = fbm(uvB - warp);

           // angular structure using periodic angle signals
           float angA = cos(theta * 6.0  + nA * 1.8 + u_time * u_flowSpeed * 0.10);
           float angB = sin(theta * 11.0 - nB * 1.5 - u_time * u_flowSpeed * 0.06);
           float angC = cos(theta * 17.0 + nA * 0.9 - nB * 0.7);

           // lanes
           float laneA = 0.5 + 0.5 * cos(rt * 20.0 + angA * 2.4 + nA * 1.6);
           float laneB = 0.5 + 0.5 * cos(rt * 38.0 - angB * 2.0 + nB * 1.4);
           float laneC = 0.5 + 0.5 * cos(rt * 12.0 + angC * 1.5 + nA * 0.9);

           float lanes = mix(laneA, laneB, 0.34);
           lanes = mix(lanes, laneC, 0.22);

           // arcs / azimuthal breakup
           float arcA = 0.5 + 0.5 * cos(theta * 7.0  + u_time * u_flowSpeed * 0.55 + nA * 1.2);
           float arcB = 0.5 + 0.5 * sin(theta * 13.0 - u_time * u_flowSpeed * 0.30 + nB * 1.4);
           float arcs = mix(arcA, arcB, 0.42);
           arcs = mix(1.0, arcs, u_bandStrength);

           // coverage breakup
           float coverageNoise = fbm(vec2(theta * 4.5, rt * 6.5) + warp * 0.6 + vec2(u_seed, 0.0));
           float coverage = mix(0.86, 1.10, coverageNoise);

           // ---------------------------------------------------------
                   // cross-band dusty clumps (gives the disc vertical body)
                   // ---------------------------------------------------------
                   float bandCoord = rt * 2.0 - 1.0;   // -1 inner side .. +1 outer side
                   float absBand   = abs(bandCoord);

                   // broad puffs across disc thickness
                   float dustPuffA = fbm(vec2(theta * 2.2 + nA * 0.6, bandCoord * 3.6 + u_seed * 0.13));
                   float dustPuffB = fbm(vec2(theta * 5.4 - nB * 0.5, bandCoord * 7.5 - u_seed * 0.09));
                   float dustPuffs = mix(dustPuffA, dustPuffB, 0.45);

                   // make them read as clumps, not even fog
                   float dustClumps = smoothstep(0.42, 0.78, dustPuffs);

                   // stronger dusty body near the center of the band thickness,
                   // but still irregular
                   float thicknessCore = 1.0 - smoothstep(0.35, 0.95, absBand);

                   // patchy vertical-ish dust body
                   float dustyBody = mix(0.72, 1.26, dustClumps) * mix(0.78, 1.16, thicknessCore);

                   // thin turbulent sub-lanes across the band
                   float crossLaneA = 0.5 + 0.5 * cos(bandCoord * 10.0 + theta * 1.4 + nA * 2.0);
                   float crossLaneB = 0.5 + 0.5 * cos(bandCoord * 18.0 - theta * 2.1 + nB * 1.7);
                   float crossLanes = mix(crossLaneA, crossLaneB, 0.35);
                   crossLanes = mix(0.82, 1.18, crossLanes);

   // radial weighting
   float innerBias = 1.0 - smoothstep(0.0, 0.28, rt);
   float midBias   = 1.0 - abs(rt * 2.0 - 1.0);
   float outerBias = smoothstep(0.62, 1.0, rt);

   float radialProfile =
         innerBias * 0.92
       + midBias   * 1.08
       + outerBias * 0.88;

   // masks
   float coreMask = pow(saturate(band), max(1.0, u_sharpness * 1.12));
   float glowMask = pow(saturate(band), 0.72);
   float dustMask = pow(saturate(band), 0.46);

   // alpha
   float alpha = band;
           alpha *= mix(0.84, 1.16, lanes);
           alpha *= mix(0.86, 1.14, arcs);
           alpha *= mix(0.88, 1.12, nA);
           alpha *= mix(0.90, 1.10, nB);
           alpha *= coverage;
           alpha *= radialProfile;
           alpha *= mix(0.90, 1.10, dustyBody);
           alpha *= crossLanes;
           alpha *= mix(0.90, 1.10, u_detailStrength);
           alpha = saturate(alpha);

   if (alpha <= 0.001) discard;

   // color layering
   vec3 col = vec3(0.0);

           // broad dusty body
           col += u_dustColor.rgb * dustMask * 0.34 * mix(0.88, 1.18, coverageNoise);
           col += u_dustColor.rgb * dustMask * 0.20 * dustClumps * thicknessCore;

           // warm fill through the denser dusty regions
           col += u_warmColor.rgb * glowMask * 0.66 * mix(0.90, 1.12, lanes);
           col += u_warmColor.rgb * glowMask * 0.18 * dustClumps;

           // hotter structural accents
           col += u_hotColor.rgb  * coreMask * 0.82 * mix(0.92, 1.14, arcs);

           // brighter central response, but still patchy
           float coreBoost = mix(0.90, 1.16, innerBias * 0.35 + midBias * 0.65);
           col += u_coreColor.rgb * pow(saturate(band), max(1.0, u_sharpness * 1.40)) * 1.02 * coreBoost;

           // faint edge sheen
           col += u_edgeColor.rgb * smoothstep(0.40, 1.0, glowMask) * 0.09 * mix(0.92, 1.10, laneA);

   gl_FragColor = vec4(col, saturate(alpha * u_alphaMul * passWeight));
}
""";
}
