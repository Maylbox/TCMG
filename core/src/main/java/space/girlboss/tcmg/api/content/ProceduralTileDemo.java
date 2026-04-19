package space.girlboss.tcmg.api.content;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.MathUtils;

import java.io.File;

/**
 * Procedural 16x16 tile generators:
 *  - grass (grayscale)
 *  - water (grayscale)
 *  - lunar crater (grayscale) with pixel-art-friendly rim + bowl + directional shading
 * Plus a simple tint-over-grayscale pass.
 */
public final class ProceduralTileDemo {

    // --- demo entry (pure Java, no backend required) ---
    public static void main(String[] args) {
        long planetSeed = 0x1234ABCD5678EF01L;

        // Grass demo
        long grassSalt = fnv1a64("earth/sea/island/grassy");
        GrassParams gp = new GrassParams();
        gp.roughness = 0.65f;
        gp.contrast  = 1.15f;
        gp.grain     = 0.55f;
        gp.speckle   = 0.18f;
        gp.lightDirX = -0.6f;
        gp.lightDirY =  0.8f;

        Pixmap grass = generateGrass16(planetSeed, grassSalt, gp);
        // tint: #139237 at 35% opacity
        applyTintOverGrayscale(grass, Tint.fromHex("#139237", 0.35f));
        writePng("procedural_grass.png", grass);
        grass.dispose();

        // Lunar crater demo
        long moonSalt = fnv1a64("moon/surface/crater/lunar");
        CraterParams cp = new CraterParams();
        cp.baseNoise    = 0.08f;  // keep low so crater reads
        cp.contrast     = 1.25f;
        cp.centeredSingleCrater = true;
        cp.radiusPx     = 6.2f;   // nice on 16x16
        cp.rimWidthPx   = 1.6f;   // pixel-y rim thickness
        cp.bowlStrength = 1.15f;
        cp.rimStrength  = 1.05f;
        cp.ejecta       = 0.18f;
        cp.lightDirX    = -0.65f;
        cp.lightDirY    =  0.75f;

        Pixmap crater = generateLunarCrater16(planetSeed, moonSalt, cp);
        // Moon regolith tint (subtle): #A9AEB6 @ 55%
        applyTintOverGrayscale(crater, Tint.fromHex("#A9AEB6", 0.55f));
        writePng("lunar_crater.png", crater);
        crater.dispose();

        System.out.println("Wrote procedural_grass.png and lunar_crater.png");
    }

    // --- params you'd later deserialize from JSON ---

    public static final class GrassParams {
        public float roughness = 0.6f;
        public float contrast  = 1.1f;
        public float grain     = 0.5f;   // fine noise
        public float speckle   = 0.15f;  // sparse bright pixels
        public float lightDirX = -0.5f;
        public float lightDirY =  0.8f;
    }

    public static final class WaterParams {
        // -------------------
        // WATER SURFACE (R/G)
        // -------------------
        public float roughness = 0.18f;
        public float contrast  = 1.05f;

        public float waveFreq = 1.25f;
        public float waveStrength = 1.00f;

        public float warp = 0.25f;
        public float warpFreq = 1.6f;

        public float crest = 0.45f;
        public float sparkle = 0.00f;

        public float bottom = 0.80f;
        public float lightDirX = -0.55f;
        public float lightDirY =  0.83f;

        // -------------------
        // SAND DUNES (B)
        // -------------------
        public float sandFreq = 2.10f;
        public float sandStrength = 0.55f;
        public float sandWarp = 0.35f;
        public float sandWarpFreq = 1.30f;

        public float duneDirFreq = 0.70f;
        public float duneBendStrength = 3.2f;
        public float duneBendFreq = 0.55f;

        public float duneEdgePower = 2.0f;
        public float duneEdgeMix = 1.0f;

        public float duneRotateDeg = 0f;
        public float duneWidthBase = 0.12f;        // was 0.10
        public float duneWidthFromStrength = 0.10f; // was 0.08
        public float duneWidthMin = 0.08f;
        public float duneWidthMax = 0.36f;         // was 0.30

        public float duneFeather = 0.06f;          // was 0.06
        public float duneBodyMul = 2.2f;           // was 2.2
        public float duneBodyFeather = 0.18f;      // was 0.18

        // ============================================================
        // BOTTOM SHADING / LOOK (THIS is what was hardcoded before)
        // ============================================================

        // Sand light direction (separate from water light if you want)
        public float sandLightDirX = -0.55f;
        public float sandLightDirY =  0.83f;

        // How much sand slope affects lighting
        public float sandSlopeLightStrength = 0.55f; // was *0.55f

        // Clamp range for duneShade
        public float sandShadeMin = 0.70f; // was 0.70
        public float sandShadeMax = 1.30f; // was 1.30

        // AO tuning (concavity -> occlusion)
        public float sandAoStrength = 0.65f; // concavity scale (was *0.65)
        public float sandAoMax = 0.20f;      // max occlusion (was 0.20)

        // How we combine height/slope/AO into t (0..1)
        public float sandTBase = 0.50f;     // starts at 0.5
        public float sandHeightToT = 0.60f; // was (sm - 0.5) * 0.60
        public float sandSlopeToT  = 0.55f; // was (duneShade - 1.0) * 0.55
        public float sandAoToT     = 0.55f; // was -(1-ao) * 0.55

        // Shadow/highlight palette around your base bottomTint
        // Defaults match your previous hardcoded (#6e3b23) and (#d78a55)
        public Tint sandShadowTint    = Tint.fromHex("#6E3B23", 1.0f);
        public Tint sandHighlightTint = Tint.fromHex("#D78A55", 1.0f);

        // Optional: how much the water overlay is affected by sand shade
        // (0 = water alpha independent, 1 = your old behavior-ish)
        public float waterShadeInfluence = 1.0f;
    }




    /**
     * Crater params tuned for 16x16 “pixel-art crater” look.
     * Defaults produce ONE centered crater (so you don't get wrap/edge ugliness).
     */
    public static final class CraterParams {
        public float baseNoise    = 0.10f; // background grain
        public float contrast     = 1.20f;

        public boolean centeredSingleCrater = true;

        public float centerX = 8.0f;   // only used if centeredSingleCrater=true
        public float centerY = 8.0f;
        public float radiusPx = 6.2f;

        public float bowlStrength = 1.10f;
        public float rimStrength  = 1.00f;

        // Rim thickness in pixels (not relative): looks better at 16x16
        public float rimWidthPx = 1.6f;

        public float ejecta = 0.15f;

        // Lighting direction (controls which side of rim is bright)
        public float lightDirX = -0.65f;
        public float lightDirY =  0.75f;
    }

    // --- tile generators (16x16 grayscale) ---

    public static Pixmap generateGrass16(long planetSeed, long seedSalt, GrassParams p) {
        final int S = 16;
        long seed = mixSeed(planetSeed, seedSalt);

        Pixmap pm = new Pixmap(S, S, Pixmap.Format.RGBA8888);

        // normalize light dir
        float lx = p.lightDirX, ly = p.lightDirY;
        float ll = (float)Math.sqrt(lx*lx + ly*ly);
        if (ll < 1e-6f) { lx = 0; ly = 1; ll = 1; }
        lx /= ll; ly /= ll;

        // clumps: big readable shapes at 16x16
        final float clumpFreq = 1.35f;

        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float clumps = fbmWrap(seed ^ 0xC6BC279692B5C323L, x, y, S, clumpFreq, 3, 0.55f);
                clumps = applyContrast(clumps, 1.25f);

                float mid   = fbmWrap(seed, x, y, S, 2.0f, 4, 0.55f);
                float grain = fbmWrap(seed ^ 0x9E3779B97F4A7C15L, x, y, S, 6.0f, 3, 0.5f);

                // blend (clumps drive the look)
                float base = lerp(mid, clumps, 0.55f);
                base = lerp(base, grain, p.grain * 0.30f);

                // lighting via slope sample
                float hx1 = fbmWrap(seed, (x + 1) & 15, y, S, 2.0f, 4, 0.55f);
                float hx0 = fbmWrap(seed, (x - 1) & 15, y, S, 2.0f, 4, 0.55f);
                float hy1 = fbmWrap(seed, x, (y + 1) & 15, S, 2.0f, 4, 0.55f);
                float hy0 = fbmWrap(seed, x, (y - 1) & 15, S, 2.0f, 4, 0.55f);

                float dx = (hx1 - hx0) * 0.5f;
                float dy = (hy1 - hy0) * 0.5f;
                float shade = 0.55f + (dx * lx + dy * ly) * 0.75f;
                base *= clamp01(shade);

                float v = remap01(base, p.roughness);
                v = applyContrast(v, p.contrast);

                // rarer tufts (avoid sparkle)
                float s = valueNoiseWrap(seed ^ 0xD1B54A32D192ED03L, x, y, S);
                if (s > 0.88f) {
                    float boost = (s - 0.88f) / (1.0f - 0.88f);
                    v = clamp01(v + boost * (p.speckle * 0.75f));
                }

                int g = (int)(clamp01(v) * 255.0f + 0.5f);
                pm.drawPixel(x, y, packGray(g));
            }
        }

        return pm;
    }


    public static Pixmap generateWater16(long planetSeed, long seedSalt, WaterParams p) {
        final int S = 16;
        long seed = mixSeed(planetSeed, seedSalt);

        Pixmap pm = new Pixmap(S, S, Pixmap.Format.RGBA8888);

        // normalize water light dir
        float lx = p.lightDirX, ly = p.lightDirY;
        float ll = (float)Math.sqrt(lx*lx + ly*ly);
        if (ll < 1e-6f) { lx = 0; ly = 1; ll = 1; }
        lx /= ll; ly /= ll;

        final float wstr = MathUtils.clamp(p.waveStrength, 0f, 2f);
        final float warpAmt = p.warp * wstr;


        // ---------------------------------------------------------
        // PASS 2: compute water (R/G) and pack RGB using welded dunes
        // ---------------------------------------------------------
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {

                // WATER SURFACE (ridged)
                float wx = (smoothNoiseWrap(seed ^ 0xA2BFE8A14F3C1D9BL, x, y, S, p.warpFreq) - 0.5f) * warpAmt;
                float wy = (smoothNoiseWrap(seed ^ 0xD6E8FEB86659FD93L, x, y, S, p.warpFreq) - 0.5f) * warpAmt;

                float xx = x + wx * 2.0f;
                float yy = y + wy * 2.0f;

                float u = (xx / S) * MathUtils.PI2;
                float v = (yy / S) * MathUtils.PI2;

                float a = (float)Math.sin(u * p.waveFreq);
                float b = (float)Math.sin((u * 0.65f + v * 0.85f) * (p.waveFreq * 0.95f));

                float ridged = 1f - Math.abs(a * 0.70f + b * 0.30f);
                ridged = clamp01(ridged);
                ridged = ridged * ridged * (3f - 2f * ridged);

                float drift = smoothNoiseWrap(seed ^ 0x5F3564955D2C1F3DL, x, y, S, 0.85f);
                ridged = lerp(ridged, drift, 0.08f);

                ridged = 0.5f + (ridged - 0.5f) * wstr;
                ridged = clamp01(ridged);

                float r_x1 = sampleRidged(seed, p, S, x + 1, y);
                float r_x0 = sampleRidged(seed, p, S, x - 1, y);
                float r_y1 = sampleRidged(seed, p, S, x, y + 1);
                float r_y0 = sampleRidged(seed, p, S, x, y - 1);

                float dx = (r_x1 - r_x0) * 0.5f;
                float dy = (r_y1 - r_y0) * 0.5f;

                float shade = 0.55f + (dx * lx + dy * ly) * 0.65f;
                shade = clamp01(shade);

                // DEPTH MASK (R)
                float depth = smoothNoiseWrap(seed ^ 0x6A09E667F3BCC909L, x, y, S, 0.55f);
                depth = lerp(depth, 0.65f, 0.70f);
                depth = lerp(depth, 0.55f, 1.0f - clamp01(p.bottom));
                depth = applyContrast(depth, p.contrast);
                depth = remap01(depth, p.roughness);

                depth = clamp01(0.35f + depth * 0.55f);
                depth *= lerp(0.85f, 1.05f, shade);
                depth = clamp01(depth);

                // HIGHLIGHTS (G)
                float surf = 0f;
                if (wstr > 0.001f && (p.crest > 0f || p.sparkle > 0f)) {
                    float crestMask = clamp01((ridged - 0.62f) / (1.0f - 0.62f));
                    crestMask = crestMask * crestMask;

                    surf += crestMask * MathUtils.clamp(p.crest, 0f, 2f);

                    if (p.sparkle > 0f) {
                        float s = valueNoiseWrap(seed ^ 0xE1B9C2D3A4F56789L, x, y, S);
                        if (s > 0.90f) {
                            float k = (s - 0.90f) / (1.0f - 0.90f);
                            surf += crestMask * k * MathUtils.clamp(p.sparkle, 0f, 2f);
                        }
                    }

                    surf *= MathUtils.clamp(wstr, 0f, 1f);
                }
                surf = clamp01(surf);

                float sand = sampleDuneLinesWrap(
                    seed ^ 0x9E3779B97F4A7C15L, p, S,
                    x + 0.5f, y + 0.5f,
                    1.0f
                );
                sand = clamp01(sand);


                int rch = (int)(depth * 255f + 0.5f);
                int gch = (int)(surf  * 255f + 0.5f);
                int bch = (int)(sand  * 255f + 0.5f);

                pm.drawPixel(x, y, packRgb(rch, gch, bch));
            }
        }

        return pm;
    }
    private static final class WaveVec {
        final int kx, ky;
        final float freq;     // effective (after snapping)
        final float angDeg;   // effective (after snapping)
        WaveVec(int kx, int ky) {
            this.kx = kx; this.ky = ky;
            this.freq = (float)Math.sqrt(kx * (float)kx + ky * (float)ky);
            this.angDeg = (float)Math.atan2(ky, kx) * MathUtils.radiansToDegrees;
        }
    }

    private static WaveVec snapWave(float desiredFreq, float desiredAngDeg) {
        float f = Math.max(0.01f, desiredFreq);
        float ang = desiredAngDeg * MathUtils.degreesToRadians;

        float tx = f * (float)Math.cos(ang);
        float ty = f * (float)Math.sin(ang);

        int kx = Math.round(tx);
        int ky = Math.round(ty);

        // avoid (0,0)
        if (kx == 0 && ky == 0) {
            // pick the dominant axis based on angle
            if (Math.abs(tx) >= Math.abs(ty)) kx = (tx >= 0 ? 1 : -1);
            else ky = (ty >= 0 ? 1 : -1);
        }

        // optional: cap how dense it can get on 16x16
        // (higher -> noisy aliased stripes)
        int maxK = 6;
        kx = MathUtils.clamp(kx, -maxK, maxK);
        ky = MathUtils.clamp(ky, -maxK, maxK);
        if (kx == 0 && ky == 0) kx = 1;

        return new WaveVec(kx, ky);
    }


    private static float sampleDuneLinesWrap(long seed, WaterParams p, int S, float x, float y, float shade01) {
        float u = (x / S); // 0..1
        float v = (y / S); // 0..1

        // Snap user inputs to seamless wavevector
        WaveVec w0 = snapWave(p.sandFreq, p.duneRotateDeg);

        // --- Periodic warp (also seamless): sum of integer-wave sines
        float A = MathUtils.clamp(p.sandWarp, 0f, 2f);
        float warp = 0f;

        // a couple of fixed integer warp directions (seamless by definition)
        // (phases come from seed so tiles differ between planets)
        float ph1 = hash01(seed ^ 0x1111111111111111L, 3, 7);
        float ph2 = hash01(seed ^ 0x2222222222222222L, 5, 11);
        float ph3 = hash01(seed ^ 0x3333333333333333L, 9, 13);

        // warp frequency knob: treat sandWarpFreq as “how wiggly”, snapped to integer-ish feel
        float wf = Math.max(0.25f, p.sandWarpFreq);

        // Use small integer vectors (2,1), (1,3), (3,2) etc.
        warp += (float)Math.sin(MathUtils.PI2 * ((2*u + 1*v) * wf + ph1)) * 0.55f;
        warp += (float)Math.sin(MathUtils.PI2 * ((1*u + 3*v) * wf + ph2)) * 0.35f;
        warp += (float)Math.sin(MathUtils.PI2 * ((3*u + 2*v) * wf + ph3)) * 0.25f;

        warp *= (A * 0.08f); // keep small; too big breaks “dune stripe” identity

        // --- Main dune phase (seamless)
        float phase = w0.kx * u + w0.ky * v + warp;

// Sine in [-1..1]
        // Base continuous ridged field (this is what gives you slope/shading)
        float s = (float)Math.sin(MathUtils.PI2 * phase);
        float ridged = 1f - Math.abs(s);                  // 1 at crest, 0 at trough
        ridged = clamp01(ridged);
        ridged = ridged * ridged * (3f - 2f * ridged);    // smoothstep-ish

        float strength = MathUtils.clamp(p.sandStrength, 0f, 2f);

// Keep your old “midtone-friendly” base so it’s not full black/white
        float base = lerp(0.35f, 0.65f, ridged);
        float height = lerp(0.5f, base, strength);

// Thickness knobs: turn “width” into a crest threshold IN RIDGED SPACE (not abs(sin))
        float width = p.duneWidthBase + strength * p.duneWidthFromStrength;
        width = MathUtils.clamp(width, p.duneWidthMin, p.duneWidthMax);

        float feather = Math.max(0.0001f, p.duneFeather);

// crest when ridged is high. Bigger width => crest starts earlier (thicker)
        float crestStart = MathUtils.clamp(1f - width, 0.02f, 0.98f);
        float crestMask  = smoothstep(crestStart, Math.min(1f, crestStart + feather), ridged);

// broader “body” under the crest
        float bodyWidth  = MathUtils.clamp(width * p.duneBodyMul, 0.02f, 0.98f);
        float bodyStart  = MathUtils.clamp(1f - bodyWidth, 0.02f, 0.98f);
        float bodyMask   = smoothstep(bodyStart, Math.min(1f, bodyStart + p.duneBodyFeather), ridged);

// Use masks to LIFT height (preserves slopes!), instead of replacing it with flat plateaus
        float lift = bodyMask * 0.12f + crestMask * 0.18f;
        height = clamp01(height + lift);

// Optional edge shaping (keep subtle; you already get nicer slopes now)
        float edgePow = MathUtils.clamp(p.duneEdgePower, 0.5f, 6f);
        float shaped = (float)Math.pow(height, edgePow);
        height = lerp(height, shaped, MathUtils.clamp(p.duneEdgeMix, 0f, 1f));

        return clamp01(height);

    }

    // helpers
    private static float frac(float x) { return x - (float)Math.floor(x); }
    private static float smoothstep(float a, float b, float x) {
        float t = clamp01((x - a) / (b - a + 1e-6f));
        return t * t * (3f - 2f * t);
    }

    public static void applyTranslucentWaterOverBottom(
        Pixmap pm,
        WaterParams p,         // <-- NEW
        Tint bottomTint,       // sand base color
        Tint waterTint,        // water tint (alpha scales overall water overlay)
        Tint highlightTint,    // surface highlight tint (alpha scales highlights)
        float waterMinAlpha,
        float waterMaxAlpha
    ) {
        final int w = pm.getWidth(), h = pm.getHeight();

        int br = (int)(clamp01(bottomTint.r) * 255f + 0.5f);
        int bg = (int)(clamp01(bottomTint.g) * 255f + 0.5f);
        int bb = (int)(clamp01(bottomTint.b) * 255f + 0.5f);

        int wr = (int)(clamp01(waterTint.r) * 255f + 0.5f);
        int wg = (int)(clamp01(waterTint.g) * 255f + 0.5f);
        int wb = (int)(clamp01(waterTint.b) * 255f + 0.5f);

        int hr = (int)(clamp01(highlightTint.r) * 255f + 0.5f);
        int hg = (int)(clamp01(highlightTint.g) * 255f + 0.5f);
        int hb = (int)(clamp01(highlightTint.b) * 255f + 0.5f);
        float ha = clamp01(highlightTint.a);

        // bottom palette
        int shR = (int)(clamp01(p.sandShadowTint.r) * 255f + 0.5f);
        int shG = (int)(clamp01(p.sandShadowTint.g) * 255f + 0.5f);
        int shB = (int)(clamp01(p.sandShadowTint.b) * 255f + 0.5f);

        int hiR = (int)(clamp01(p.sandHighlightTint.r) * 255f + 0.5f);
        int hiG = (int)(clamp01(p.sandHighlightTint.g) * 255f + 0.5f);
        int hiB = (int)(clamp01(p.sandHighlightTint.b) * 255f + 0.5f);

        // snapshot input once (prevents feedback artifacts)
        final int[] src = new int[w * h];
        for (int yy = 0; yy < h; yy++) {
            for (int xx = 0; xx < w; xx++) {
                src[yy * w + xx] = pm.getPixel(xx, yy);
            }
        }

        waterMinAlpha = clamp01(waterMinAlpha);
        waterMaxAlpha = clamp01(waterMaxAlpha);

        final float shadeInfluence = clamp01(p.waterShadeInfluence);

        // normalize sand light dir
        float slx = p.sandLightDirX, sly = p.sandLightDirY;
        float sll = (float)Math.sqrt(slx * slx + sly * sly);
        if (sll < 1e-6f) { slx = 0; sly = 1; sll = 1; }
        slx /= sll; sly /= sll;

        final float slopeStrength = p.sandSlopeLightStrength;
        final float shadeMin = p.sandShadeMin;
        final float shadeMax = p.sandShadeMax;

        final float aoStrength = p.sandAoStrength;
        final float aoMax = p.sandAoMax;

        final float tBase = p.sandTBase;
        final float tHeight = p.sandHeightToT;
        final float tSlope  = p.sandSlopeToT;
        final float tAo     = p.sandAoToT;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgba = src[y * w + x];
                int mask = chanR(rgba); // water depth mask
                int surf = chanG(rgba); // surface highlight mask
                int sand = chanB(rgba); // dune height mask

                int left  = src[y * w + ((x - 1 + w) % w)];
                int right = src[y * w + ((x + 1) % w)];
                int down  = src[((y - 1 + h) % h) * w + x];
                int up    = src[((y + 1) % h) * w + x];

                float hL = chanB(left)  / 255f;
                float hR = chanB(right) / 255f;
                float hD = chanB(down)  / 255f;
                float hU = chanB(up)    / 255f;

                float sm = sand / 255f;

                // slope from dune field
                float dx = (hR - hL) * 0.5f;
                float dy = (hU - hD) * 0.5f;

                // Lambert-ish lighting term
                float duneShade = 1.0f + (dx * slx + dy * sly) * slopeStrength;
                duneShade = MathUtils.clamp(duneShade, shadeMin, shadeMax);

                // Tiny AO for valleys
                float concavity = ((hL + hR + hU + hD) * 0.25f) - sm; // >0 means valley-ish
                float ao = 1.0f - MathUtils.clamp(concavity * aoStrength, 0f, aoMax);

                // ------------------------------------------------------------
                // Hue-stable sand shading (shadow -> base -> highlight)
                // ------------------------------------------------------------
                float t = tBase;
                t += (sm - 0.5f) * tHeight;
                t += (duneShade - 1.0f) * tSlope;
                t -= (1.0f - ao) * tAo;
                t = MathUtils.clamp(t, 0f, 1f);

                int outR, outG, outB;
                if (t < 0.5f) {
                    float k = t / 0.5f;
                    outR = (int)(shR + (br - shR) * k + 0.5f);
                    outG = (int)(shG + (bg - shG) * k + 0.5f);
                    outB = (int)(shB + (bb - shB) * k + 0.5f);
                } else {
                    float k = (t - 0.5f) / 0.5f;
                    outR = (int)(br + (hiR - br) * k + 0.5f);
                    outG = (int)(bg + (hiG - bg) * k + 0.5f);
                    outB = (int)(bb + (hiB - bb) * k + 0.5f);
                }

                // ------------------------------------------------------------
                // Water overlay (alpha from R mask)
                // ------------------------------------------------------------
                float m = mask / 255f;
                float wa = waterMinAlpha + (waterMaxAlpha - waterMinAlpha) * m;

                // tint alpha acts as global "enable"
                wa *= clamp01(waterTint.a);

                // Optional: couple water opacity to sand shade (as before), but controllable
                if (shadeInfluence > 0f) {
                    float shadeMul = lerp(0.85f, 1.05f, duneShade); // duneShade ~0.7..1.3
                    wa *= lerp(1.0f, shadeMul, shadeInfluence);
                }

                wa = clamp01(wa);

                outR = (int)(outR + (wr - outR) * wa + 0.5f);
                outG = (int)(outG + (wg - outG) * wa + 0.5f);
                outB = (int)(outB + (wb - outB) * wa + 0.5f);

                // ------------------------------------------------------------
                // Surface highlights (mask from G channel)
                // ------------------------------------------------------------
                float hm = (surf / 255f) * ha;
                outR = (int)(outR + (hr - outR) * hm + 0.5f);
                outG = (int)(outG + (hg - outG) * hm + 0.5f);
                outB = (int)(outB + (hb - outB) * hm + 0.5f);

                pm.drawPixel(x, y, packRgb(outR, outG, outB));
            }
        }
    }



    /** Same ridged wave field but sampled at integer coords (tileable). */
    /** Same ridged wave field but sampled at integer coords (tileable) and respects waveStrength. */
    private static float sampleRidged(long seed, WaterParams p, int S, int x, int y) {
        int xx = x & 15;
        int yy = y & 15;

        final float wstr = MathUtils.clamp(p.waveStrength, 0f, 2f);
        final float warpAmt = p.warp * wstr;

        float wx = (smoothNoiseWrap(seed ^ 0xA2BFE8A14F3C1D9BL, xx, yy, S, p.warpFreq) - 0.5f) * warpAmt;
        float wy = (smoothNoiseWrap(seed ^ 0xD6E8FEB86659FD93L, xx, yy, S, p.warpFreq) - 0.5f) * warpAmt;

        float fx = xx + wx * 2.0f;
        float fy = yy + wy * 2.0f;

        float u = (fx / S) * MathUtils.PI2;
        float v = (fy / S) * MathUtils.PI2;

        float a = (float)Math.sin(u * p.waveFreq);
        float b = (float)Math.sin((u * 0.65f + v * 0.85f) * (p.waveFreq * 0.95f));

        float ridged = 1f - Math.abs(a * 0.70f + b * 0.30f);
        ridged = clamp01(ridged);
        ridged = ridged * ridged * (3f - 2f * ridged);

        // match generateWater16(): waves off => flat 0.5
        ridged = 0.5f + (ridged - 0.5f) * wstr;
        return clamp01(ridged);
    }

    /** Ridged wave field in 0..1 without applying waveStrength (tileable). */
    private static float sampleRidgedRawNoStrength(long seed, WaterParams p, int S, int xx, int yy) {
        float wx = (smoothNoiseWrap(seed ^ 0xA2BFE8A14F3C1D9BL, xx, yy, S, p.warpFreq) - 0.5f) * p.warp;
        float wy = (smoothNoiseWrap(seed ^ 0xD6E8FEB86659FD93L, xx, yy, S, p.warpFreq) - 0.5f) * p.warp;

        float fx = xx + wx * 2.0f;
        float fy = yy + wy * 2.0f;

        float u = (fx / S) * MathUtils.PI2;
        float v = (fy / S) * MathUtils.PI2;

        float a = (float)Math.sin(u * p.waveFreq);
        float b = (float)Math.sin((u * 0.65f + v * 0.85f) * (p.waveFreq * 0.95f));

        float ridged = 1f - Math.abs(a * 0.70f + b * 0.30f);
        ridged = clamp01(ridged);
        ridged = ridged * ridged * (3f - 2f * ridged); // smoothstep
        return ridged;
    }


    private static int packRgb(int r, int g, int b) {
        r = MathUtils.clamp(r, 0, 255);
        g = MathUtils.clamp(g, 0, 255);
        b = MathUtils.clamp(b, 0, 255);
        return (r << 24) | (g << 16) | (b << 8) | 0xFF;
    }

    private static int chanR(int rgba) { return (rgba >>> 24) & 255; }
    private static int chanG(int rgba) { return (rgba >>> 16) & 255; }
    private static int chanB(int rgba) { return (rgba >>>  8) & 255; }

    public static void applyDualTint(Pixmap pm, Tint deepTint, Tint surfaceTint) {
        final int w = pm.getWidth();
        final int h = pm.getHeight();

        int dr = (int)(clamp01(deepTint.r) * 255f + 0.5f);
        int dg = (int)(clamp01(deepTint.g) * 255f + 0.5f);
        int db = (int)(clamp01(deepTint.b) * 255f + 0.5f);
        float da = clamp01(deepTint.a);

        int sr = (int)(clamp01(surfaceTint.r) * 255f + 0.5f);
        int sg = (int)(clamp01(surfaceTint.g) * 255f + 0.5f);
        int sb = (int)(clamp01(surfaceTint.b) * 255f + 0.5f);
        float sa = clamp01(surfaceTint.a);

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgba = pm.getPixel(x, y);

                int deep = chanR(rgba);  // 0..255
                int surf = chanG(rgba);  // 0..255

                // Start from deep/base layer
                int outR = (int)(deep + (dr - deep) * da + 0.5f);
                int outG = (int)(deep + (dg - deep) * da + 0.5f);
                int outB = (int)(deep + (db - deep) * da + 0.5f);

                // Then overlay surface highlights (use surf as mask)
                float m = (surf / 255f) * sa;
                outR = (int)(outR + (sr - outR) * m + 0.5f);
                outG = (int)(outG + (sg - outG) * m + 0.5f);
                outB = (int)(outB + (sb - outB) * m + 0.5f);

                pm.drawPixel(x, y, packRgb(outR, outG, outB));
            }
        }
    }


    /**
     * Lunar crater tile: background regolith + one crater that reads like pixel art.
     * No torus wrapping, no “random edge crater”.
     */
    public static Pixmap generateLunarCrater16(long planetSeed, long seedSalt, CraterParams p) {
        final int S = 16;
        long seed = mixSeed(planetSeed, seedSalt);

        Pixmap pm = new Pixmap(S, S, Pixmap.Format.RGBA8888);

        // background (subtle grain around mid gray)
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float n = fbmWrap(seed ^ 0xA7F1D92B3C4D5E6FL, x, y, S, 5.0f, 3, 0.55f);
                float v = 0.58f + (n - 0.5f) * p.baseNoise;
                v = applyContrast(clamp01(v), p.contrast);

                int g = (int)(v * 255f + 0.5f);
                pm.drawPixel(x, y, packGray(g));
            }
        }

        // crater (centered by default)
        float cx = p.centeredSingleCrater ? p.centerX : 8.0f;
        float cy = p.centeredSingleCrater ? p.centerY : 8.0f;
        float rr = MathUtils.clamp(p.radiusPx, 3.5f, 8.0f);

        stampCraterPixelArt(pm, seed, cx, cy, rr, p);

        return pm;
    }

    /**
     * Pixel-art-friendly crater:
     *  - bowl darkening (center -> rim)
     *  - rim bright ring
     *  - directional lighting across the bowl & rim (so it doesn't look like a symmetric blob)
     */
    private static void stampCraterPixelArt(Pixmap pm, long seed, float cx, float cy, float r, CraterParams p) {
        final int S = 16;

        // normalize light
        float lx = p.lightDirX, ly = p.lightDirY;
        float ll = (float)Math.sqrt(lx*lx + ly*ly);
        if (ll < 1e-6f) { lx = 0; ly = 1; ll = 1; }
        lx /= ll; ly /= ll;

        float rimW = MathUtils.clamp(p.rimWidthPx, 0.8f, 3.2f);
        float rimInner = r - rimW;
        float rimOuter = r + rimW * 0.65f;

        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float px = x + 0.5f;
                float py = y + 0.5f;

                float dx = px - cx;
                float dy = py - cy;
                float d  = (float)Math.sqrt(dx*dx + dy*dy);

                int rgba = pm.getPixel(x, y);
                int gray = (rgba >>> 24) & 255;
                float v  = gray / 255f;

                // inside: bowl + directional term
                if (d < r) {
                    float nd = d / r;       // 0..1
                    float t  = 1f - nd;     // 1 center, 0 rim
                    float bowl = t * t;

                    // bowl darken
                    v -= bowl * 0.30f * p.bowlStrength;

                    // lighting across bowl (light side slightly brighter)
                    float nx = dx / (d + 1e-6f);
                    float ny = dy / (d + 1e-6f);
                    float ndotl = nx * lx + ny * ly; // [-1..1]
                    v += ndotl * 0.11f * p.bowlStrength;
                }

                // rim ring: bright, with directional highlight/shadow
                if (d > rimInner && d < rimOuter) {
                    float t = 1f - Math.abs(d - r) / (rimOuter - r + 1e-6f);
                    t = clamp01(t);
                    float rim = t * t;

                    v += rim * 0.22f * p.rimStrength;

                    float nx = dx / (d + 1e-6f);
                    float ny = dy / (d + 1e-6f);
                    float ndotl = nx * lx + ny * ly;

                    // push contrast on rim: bright on lit side, slightly dark on shadow side
                    v += ndotl * 0.10f * p.rimStrength;
                    v -= Math.max(0f, -ndotl) * 0.05f * p.rimStrength;
                }

                // ejecta: subtle speckle outside
                if (p.ejecta > 0f && d >= r && d < r * 1.75f) {
                    float speck = valueNoiseWrap(seed ^ 0xD1B54A32D192ED03L, x, y, 16);
                    float falloff = 1f - (d - r) / (r * 0.75f);
                    falloff = clamp01(falloff);
                    if (speck > 0.86f) {
                        v += (speck - 0.86f) * 0.40f * p.ejecta * falloff;
                    }
                }

                v = clamp01(v);
                int g = (int)(v * 255f + 0.5f);
                pm.drawPixel(x, y, packGray(g));
            }
        }
    }

    // --- tinting ---

    /** Simple tint: RGB in 0..1, alpha is "how much to tint over grayscale" (0..1). */
    public static final class Tint {
        public float r = 1f, g = 1f, b = 1f, a = 0f;

        public Tint() {}
        public Tint(float r, float g, float b, float a) { this.r=r; this.g=g; this.b=b; this.a=a; }

        public static Tint fromHex(String hex, float alpha) {
            int rgb = parseHexRgb(hex);
            float r = ((rgb >>> 16) & 255) / 255f;
            float g = ((rgb >>>  8) & 255) / 255f;
            float b = ((rgb       ) & 255) / 255f;
            return new Tint(r, g, b, alpha);
        }
    }

    /**
     * Paint-style overlay lerp:
     * out = lerp(gray, tintColor, alpha)
     * (this matches "fill layer at opacity" in most editors)
     */
    public static void applyTintOverGrayscale(Pixmap pm, Tint tint) {
        final int w = pm.getWidth();
        final int h = pm.getHeight();

        int tr = (int)(clamp01(tint.r) * 255f + 0.5f);
        int tg = (int)(clamp01(tint.g) * 255f + 0.5f);
        int tb = (int)(clamp01(tint.b) * 255f + 0.5f);
        float ta = clamp01(tint.a);

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgba = pm.getPixel(x, y);
                int gray = (rgba >>> 24) & 255;

                int outR = MathUtils.clamp((int)(gray + (tr - gray) * ta + 0.5f), 0, 255);
                int outG = MathUtils.clamp((int)(gray + (tg - gray) * ta + 0.5f), 0, 255);
                int outB = MathUtils.clamp((int)(gray + (tb - gray) * ta + 0.5f), 0, 255);

                pm.drawPixel(x, y, (outR << 24) | (outG << 16) | (outB << 8) | 0xFF);
            }
        }
    }

    // --- tileable noise utilities (unchanged core) ---

    private static float valueNoiseWrap(long seed, int x, int y, int tilePeriod) {
        int xx = mod(x, tilePeriod);
        int yy = mod(y, tilePeriod);
        return hash01(seed, xx, yy);
    }
    private static int wrapPeriod(int tilePeriod, float frequency) {
        float f = Math.max(0.0001f, frequency);
        int p = (int)Math.floor(tilePeriod * f + 0.5f);
        return Math.max(1, p);
    }

    private static float smoothNoiseWrapF(long seed, float x, float y, int tilePeriod, float frequency) {
        int P = wrapPeriod(tilePeriod, frequency);

        float fx = (x / (float)tilePeriod) * P;
        float fy = (y / (float)tilePeriod) * P;

        int x0 = (int)Math.floor(fx);
        int y0 = (int)Math.floor(fy);
        int x1 = x0 + 1;
        int y1 = y0 + 1;

        float tx = fx - x0;
        float ty = fy - y0;

        int X0 = mod(x0, P), X1 = mod(x1, P);
        int Y0 = mod(y0, P), Y1 = mod(y1, P);

        float v00 = hash01(seed, X0, Y0);
        float v10 = hash01(seed, X1, Y0);
        float v01 = hash01(seed, X0, Y1);
        float v11 = hash01(seed, X1, Y1);

        tx = tx * tx * (3f - 2f * tx);
        ty = ty * ty * (3f - 2f * ty);

        float a = lerp(v00, v10, tx);
        float b = lerp(v01, v11, tx);
        return lerp(a, b, ty);
    }

    private static float smoothNoiseWrap(long seed, int x, int y, int tilePeriod, float frequency) {
        int P = wrapPeriod(tilePeriod, frequency);

        float fx = (x / (float)tilePeriod) * P;
        float fy = (y / (float)tilePeriod) * P;

        int x0 = (int)Math.floor(fx);
        int y0 = (int)Math.floor(fy);
        int x1 = x0 + 1;
        int y1 = y0 + 1;

        float tx = fx - x0;
        float ty = fy - y0;

        int X0 = mod(x0, P), X1 = mod(x1, P);
        int Y0 = mod(y0, P), Y1 = mod(y1, P);

        float v00 = hash01(seed, X0, Y0);
        float v10 = hash01(seed, X1, Y0);
        float v01 = hash01(seed, X0, Y1);
        float v11 = hash01(seed, X1, Y1);

        tx = tx * tx * (3f - 2f * tx);
        ty = ty * ty * (3f - 2f * ty);

        float a = lerp(v00, v10, tx);
        float b = lerp(v01, v11, tx);
        return lerp(a, b, ty);
    }

    private static float sampleDunes(long seed, WaterParams p, int S, float x, float y, float shade01) {
        // --- Domain warp (curvature). Tileable because noise is tileable.
        float wx = (smoothNoiseWrapF(seed ^ 0x6D2B79F5A3D1C9E1L, x, y, S, p.sandWarpFreq) - 0.5f) * p.sandWarp * 2.0f;
        float wy = (smoothNoiseWrapF(seed ^ 0xB3F1A2C4D5E69788L, x, y, S, p.sandWarpFreq) - 0.5f) * p.sandWarp * 2.0f;

        // Extra slow “meander” warp (this is what makes dunes look like dunes, not stripes)
        float bend = (smoothNoiseWrapF(seed ^ 0xC0FFEE1234ABCD99L, x, y, S, p.duneBendFreq) - 0.5f) * p.duneBendStrength;

        float px = x + wx;
        float py = y + wy;

        // Base direction (global), rotateable
        float ang = p.duneRotateDeg * MathUtils.degreesToRadians;
        float cs = (float)Math.cos(ang);
        float sn = (float)Math.sin(ang);

        // Project onto direction -> “band coordinate”
        float band = (px * cs + py * sn);

        // Ridged sine bands (0..1): 1 at crest, 0 at trough
        float u = (band / S) * MathUtils.PI2 * p.sandFreq + bend;
        float s = (float)Math.sin(u);
        float dunes = 1f - Math.abs(s);
        dunes = clamp01(dunes);
        dunes = dunes * dunes * (3f - 2f * dunes); // smoothstep

        // Apply strength around 0.5 so you get pixel-arty banding not full black/white
        dunes = lerp(0.5f, dunes, MathUtils.clamp(p.sandStrength, 0f, 2f));

        // Tiny lighting modulation so ridges “read”
        dunes *= lerp(0.92f, 1.08f, shade01);
        return clamp01(dunes);
    }

    private static float fbmWrap(long seed, int x, int y, int tilePeriod, float baseFreq, int octaves, float gain) {
        float sum = 0f;
        float amp = 0.5f;
        float freq = baseFreq;

        for (int i = 0; i < octaves; i++) {
            float n = smoothNoiseWrap(seed + i * 1013L, x, y, tilePeriod, freq);
            sum += n * amp;
            amp *= gain;
            freq *= 2.0f;
        }

        return clamp01(sum * 1.25f);
    }

    // --- mapping helpers ---

    private static float remap01(float v, float roughness01) {
        v = clamp01(v);
        float r = clamp01(roughness01);
        float smooth = (float)Math.sqrt(v);
        float rough  = (float)Math.pow(v, 1.8f);
        return lerp(smooth, rough, r);
    }

    private static float applyContrast(float v, float contrast) {
        float c = MathUtils.clamp(contrast, 0.2f, 3.0f);
        return clamp01((v - 0.5f) * c + 0.5f);
    }

    // --- deterministic seeding ---

    private static long mixSeed(long a, long b) {
        long x = a ^ (b + 0x9E3779B97F4A7C15L);
        x ^= (x >>> 30);
        x *= 0xBF58476D1CE4E5B9L;
        x ^= (x >>> 27);
        x *= 0x94D049BB133111EBL;
        x ^= (x >>> 31);
        return x;
    }

    public static long fnv1a64(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            h ^= (byte)s.charAt(i);
            h *= 0x100000001b3L;
        }
        return h;
    }

    private static float hash01(long seed, int x, int y) {
        long h = seed;
        h ^= (x * 0x9E3779B97F4A7C15L);
        h ^= (y * 0xC2B2AE3D27D4EB4FL);
        h ^= (h >>> 33);
        h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33);
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= (h >>> 33);

        int bits = (int)(h >>> 40); // 24 bits
        return bits / (float)(1 << 24);
    }

    // --- output without Gdx.files ---

    public static void writePng(String filename, Pixmap pixmap) {
        FileHandle fh = new FileHandle(new File(filename));
        PixmapIO.writePNG(fh, pixmap, -1, false);
    }

    // --- tiny helpers ---

    private static int packGray(int g) {
        g = MathUtils.clamp(g, 0, 255);
        return (g << 24) | (g << 16) | (g << 8) | 0xFF;
    }

    private static int parseHexRgb(String hex) {
        String s = hex.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) throw new IllegalArgumentException("Expected #RRGGBB, got: " + hex);
        return Integer.parseInt(s, 16);
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }
    private static int mod(int x, int m) { int r = x % m; return r < 0 ? r + m : r; }

    private ProceduralTileDemo() {}
}
