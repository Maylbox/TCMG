package space.girlboss.tcmg.game.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import space.girlboss.tcmg.game.def.SolarMapDef;
import com.badlogic.gdx.files.FileHandle;

import java.util.Comparator;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

import java.util.ArrayList;

import static space.girlboss.tcmg.game.scene.SolarMapRuntime.*;

public final class SolarMapRuntimeBuilder {

    private SolarMapRuntimeBuilder() {}
    private static float sampleBandRadius(float inner, float outer,
                                          com.badlogic.gdx.math.RandomXS128 rng,
                                          boolean uniformArea) {
        // Clamp to valid radii
        if (outer < inner) { float t = inner; inner = outer; outer = t; }
        if (outer < 0f) return 0f;          // whole band is invalid
        if (inner < 0f) inner = 0f;         // IMPORTANT: allow band to include the center
        if (outer <= inner) outer = inner + 1e-3f;

        float u = rng.nextFloat(); // 0..1

        if (!uniformArea) {
            return inner + u * (outer - inner);
        }

        float in2  = inner * inner;
        float out2 = outer * outer;
        return (float)Math.sqrt(in2 + u * (out2 - in2));
    }
    @FunctionalInterface
    private interface ColorSetter {
        void set(float r, float g, float b, float a);
    }

    private static void applyColor(float[] rgba, ColorSetter setter) {
        if (rgba == null || rgba.length < 3 || setter == null) return;

        float r = clamp01(rgba[0]);
        float g = clamp01(rgba[1]);
        float b = clamp01(rgba[2]);
        float a = (rgba.length >= 4) ? clamp01(rgba[3]) : 1f;

        setter.set(r, g, b, a);
    }
    private static float randRange(com.badlogic.gdx.math.RandomXS128 rng, float min, float max) {
        return min + (max - min) * rng.nextFloat();
    }
    private static DiscParticleRt[] buildDiscParticles(
        DecorationRt d,
        long seedSalt
    ) {
        int count = Math.max(0, d.discParticleCount);
        if (count == 0) return new DiscParticleRt[0];

        com.badlogic.gdx.math.RandomXS128 rng =
            new com.badlogic.gdx.math.RandomXS128(seedSalt ^ 0x6e624eb7d14f23a1L);

        DiscParticleRt[] out = new DiscParticleRt[count];

        float halfW = Math.max(1f, d.width * 0.5f);
        float inner = Math.max(0f, d.radius - halfW);
        float outer = Math.max(inner + 1f, d.radius + halfW);

        int laneCount = Math.max(1, d.discParticleLaneCount);
        float laneStep = (outer - inner) / laneCount;

        for (int i = 0; i < count; i++) {

            DiscParticleRt p = new DiscParticleRt();

            int lane = rng.nextInt(laneCount);

            float laneCenter = inner + (lane + 0.5f) * laneStep;
            float jitter = randRange(rng, -d.discParticleJitterPx, d.discParticleJitterPx);

            float clumpBias = d.discParticleClumpiness;
            float u = rng.nextFloat();

            if (clumpBias > 0f) {
                u = (u + rng.nextFloat() * clumpBias) / (1f + clumpBias);
            }

            float laneOffset = (u - 0.5f) * laneStep;

            float radius = laneCenter + laneOffset + jitter;

            if (radius < inner) radius = inner;
            if (radius > outer) radius = outer;

            p.radius = radius;

            p.baseTheta = rng.nextFloat() * (float)(Math.PI * 2.0);

            p.scale = randRange(rng, d.discParticleScaleMin, d.discParticleScaleMax);
            p.alpha = randRange(rng, d.discParticleAlphaMin, d.discParticleAlphaMax);

            p.phaseDeg = rng.nextFloat() * 360f;

            p.tangentialStretch = d.discParticleTangentialStretch;

            p.bright = rng.nextFloat() < d.discParticleBrightFraction;

            float radiusT = (radius - inner) / Math.max(1f, (outer - inner));
            float shear = 1.25f + (0.78f - 1.25f) * radiusT;

            p.orbitDegPerSec = d.orbitDegPerSec * shear;

            float styleRoll = rng.nextFloat();

            if (styleRoll < 0.60f) p.variant = 0;
            else if (styleRoll < 0.88f) p.variant = 1;
            else p.variant = 2;

            out[i] = p;
        }

        return out;
    }
    public static SolarMapRuntime build(SolarMapDef def, long worldSeed) {
        SolarMapRuntime rt = new SolarMapRuntime();

        if (def.bodies == null) return rt;

        for (var bd : def.bodies) {
            BodyRt b = new BodyRt();
            b.id = bd.id;
            b.uiIconId = (bd.uiIcon == null || bd.uiIcon.isBlank()) ? null : bd.uiIcon.trim();
            // ui icon sizing (optional)
            if (bd.uiIconSize != null && bd.uiIconSize.length > 0) {
                b.uiIconW = bd.uiIconSize[0];
                b.uiIconH = (bd.uiIconSize.length > 1) ? bd.uiIconSize[1] : b.uiIconW;
            }
            b.uiIconScale = (bd.uiIconScale > 0f) ? bd.uiIconScale : 1f;
            b.uiIconTiltDeg = bd.iconTiltDeg;

            b.frames = loadFrames(bd.framesDir);
            b.fps = bd.fps;

            b.scale = (bd.scale <= 0f) ? 1f : bd.scale;
            b.spriteTiltDeg = bd.spriteTiltDeg;
            if (bd.pivotOffsetPx != null && bd.pivotOffsetPx.length > 0) {
                b.pivotOffX = bd.pivotOffsetPx[0];
                b.pivotOffY = (bd.pivotOffsetPx.length > 1) ? bd.pivotOffsetPx[1] : 0;
            }
            b.frameW = b.frames[0].getWidth();
            b.frameH = b.frames[0].getHeight();

            if (bd.anchor != null) {
                b.anchorType = safe(bd.anchor.type);
                b.anchorOffX = (bd.anchor.offsetPx != null && bd.anchor.offsetPx.length > 0) ? bd.anchor.offsetPx[0] : 0;
                b.anchorOffY = (bd.anchor.offsetPx != null && bd.anchor.offsetPx.length > 1) ? bd.anchor.offsetPx[1] : 0;
            }

            if (bd.orbit != null) {
                b.orbitParent = bd.orbit.parent;
                b.orbitRadiusPx = bd.orbit.radiusPx;
                b.orbitPeriod = Math.max(0.01f, bd.orbit.periodSeconds);
                b.orbitPhaseRad = (float) Math.toRadians(bd.orbit.phaseDeg);
            }

            if (bd.onClick != null) {
                b.openLocation = bd.onClick.openLocation;
                b.seedSalt = bd.onClick.seedSalt;
            }


            // default hit radius for normal bodies
            b.hitRadius = Math.max(b.frameW, b.frameH) * 0.5f * b.scale;

            // -------------------------
            // CLUSTER SUPPORT (asteroid belt)
            // -------------------------
            if (bd.cluster != null && "asteroid_belt".equalsIgnoreCase(bd.cluster.type)) {
                b.isAsteroidBelt = true;
                b.beltWrap = bd.cluster.wrap;
                b.clusterLayer = (bd.cluster.layer == null) ? "between" : bd.cluster.layer.trim().toLowerCase();
                b.clusterOrder = bd.cluster.order;
                b.clusterSpriteTiltDeg = bd.cluster.spriteTiltDeg;
                b.beltWrapSplitRad = (float) Math.toRadians(bd.cluster.wrapSplitDeg);

                b.beltRadius = bd.cluster.radiusPx;
                b.beltWidth  = bd.cluster.widthPx;

                b.beltOrbitDegPerSec = bd.cluster.orbitDegPerSec;
                b.beltOrbitPhaseRad = (float) Math.toRadians(bd.cluster.orbitPhaseDeg);
                b.beltTiltDirRad = (float) Math.toRadians(bd.cluster.tiltDirDeg);
                b.beltTiltCos = (float) Math.cos((float) Math.toRadians(bd.cluster.tiltDeg));
                // dust color / alpha (these live on the cluster in your JSON)
                if (bd.cluster.beltDustColor != null && bd.cluster.beltDustColor.length >= 3) {
                    b.beltDustR = clamp01(bd.cluster.beltDustColor[0]);
                    b.beltDustG = clamp01(bd.cluster.beltDustColor[1]);
                    b.beltDustB = clamp01(bd.cluster.beltDustColor[2]);
                } else {
                    // optional default so you see something even if JSON omits it
                    b.beltDustR = 0.78f;
                    b.beltDustG = 0.82f;
                    b.beltDustB = 0.92f;
                }

                if (bd.cluster.beltDustAlphaMul != null) {
                    b.beltDustAlphaMul = Math.max(0f, bd.cluster.beltDustAlphaMul.floatValue());
                } else {
                    b.beltDustAlphaMul = 1f;
                }

                Texture[] raw = loadVariants(bd.cluster.spritesDir, bd.cluster.maxFrames);
                PackedVariants packed = packToMiniAtlas(raw, false,
                    Texture.TextureFilter.Nearest,
                    Texture.TextureFilter.Nearest);

// dispose raw textures (we only keep atlas)
                for (Texture t : raw) if (t != null) t.dispose();

                b.asteroidAtlasTex = packed.atlas;
                b.asteroidVariants = packed.regions;


                long beltSeed = worldSeed
                    ^ mix64(bd.cluster.seedSalt)
                    ^ mix64(hashBody(b.id));

                com.badlogic.gdx.math.RandomXS128 rng = new com.badlogic.gdx.math.RandomXS128(beltSeed);

                int count = effectiveCount(bd.cluster, 500);
                b.asteroids = new AsteroidRt[count];

                final float inner = b.beltRadius - b.beltWidth * 0.5f;
                final float outer = b.beltRadius + b.beltWidth * 0.5f;

                final boolean uniformArea = (bd.cluster.uniformArea != null && bd.cluster.uniformArea.booleanValue());


                for (int i = 0; i < count; i++) {
                    AsteroidRt a = new AsteroidRt();

                    float theta = rng.nextFloat() * (float)(Math.PI * 2.0);
                    float r = sampleBandRadius(inner, outer, rng, uniformArea);

                    a.ox = (float)Math.cos(theta) * r;
                    a.oy = (float)Math.sin(theta) * r;

                    a.variant = rng.nextInt(b.asteroidVariants.length);

                    float t = rng.nextFloat();
                    a.scale = bd.cluster.scaleMin + t * (bd.cluster.scaleMax - bd.cluster.scaleMin);

                    float sMin = bd.cluster.spinDegPerSecMin;
                    float sMax = bd.cluster.spinDegPerSecMax;
                    a.spinDegPerSec = sMin + rng.nextFloat() * (sMax - sMin);
                    a.spinPhaseDeg = rng.nextFloat() * 360f;

                    b.asteroids[i] = a;
                }

                // ring-test in picker
                b.hitRadius = 0f;
            }

            // -------------------------
            // DECORATIONS (your current asteroid_belt-only decorations)
            // -------------------------
            if (bd.decorations != null && !bd.decorations.isEmpty()) {
                ArrayList<DecorationRt> list = new ArrayList<>();

                for (var dec : bd.decorations) {
                    if (dec == null || dec.cluster == null) continue;

                    var c = dec.cluster;
                    if (c.type == null) continue;
                    if (!"asteroid_belt".equalsIgnoreCase(c.type) && !"quasar_jet".equalsIgnoreCase(c.type)) continue;

                    DecorationRt d = new DecorationRt();

                    d.shaderEnabled = "shader".equalsIgnoreCase(c.renderMode);

                    d.discParticlesEnabled = (c.particleCount != null && c.particleCount > 0);

                    if (c.particleCount != null) d.discParticleCount = c.particleCount;
                    if (c.particleScaleMin != null) d.discParticleScaleMin = c.particleScaleMin;
                    if (c.particleScaleMax != null) d.discParticleScaleMax = c.particleScaleMax;
                    if (c.particleAlphaMin != null) d.discParticleAlphaMin = c.particleAlphaMin;
                    if (c.particleAlphaMax != null) d.discParticleAlphaMax = c.particleAlphaMax;
                    if (c.particleTangentialStretch != null) d.discParticleTangentialStretch = c.particleTangentialStretch;
                    if (c.particleClumpiness != null) d.discParticleClumpiness = c.particleClumpiness;
                    if (c.particleLaneCount != null) d.discParticleLaneCount = c.particleLaneCount;
                    if (c.particleJitterPx != null) d.discParticleJitterPx = c.particleJitterPx;
                    if (c.particleBrightFraction != null) d.discParticleBrightFraction = c.particleBrightFraction;
                    applyColor(c.shaderCoreColor, (r, g, b2, a2) -> {
                        d.shaderCoreR = r; d.shaderCoreG = g; d.shaderCoreB = b2; d.shaderCoreA = a2;
                    });
                    applyColor(c.shaderHotColor, (r, g, b2, a2) -> {
                        d.shaderHotR = r; d.shaderHotG = g; d.shaderHotB = b2; d.shaderHotA = a2;
                    });
                    applyColor(c.shaderWarmColor, (r, g, b2, a2) -> {
                        d.shaderWarmR = r; d.shaderWarmG = g; d.shaderWarmB = b2; d.shaderWarmA = a2;
                    });
                    applyColor(c.shaderDustColor, (r, g, b2, a2) -> {
                        d.shaderDustR = r; d.shaderDustG = g; d.shaderDustB = b2; d.shaderDustA = a2;
                    });
                    applyColor(c.shaderEdgeColor, (r, g, b2, a2) -> {
                        d.shaderEdgeR = r; d.shaderEdgeG = g; d.shaderEdgeB = b2; d.shaderEdgeA = a2;
                    });

                    if (c.shaderGlow != null) d.shaderGlow = c.shaderGlow;
                    if (c.shaderSharpness != null) d.shaderSharpness = c.shaderSharpness;
                    if (c.shaderNoiseScaleA != null) d.shaderNoiseScaleA = c.shaderNoiseScaleA;
                    if (c.shaderNoiseScaleB != null) d.shaderNoiseScaleB = c.shaderNoiseScaleB;
                    if (c.shaderFlowSpeed != null) d.shaderFlowSpeed = c.shaderFlowSpeed;
                    if (c.shaderBandStrength != null) d.shaderBandStrength = c.shaderBandStrength;
                    if (c.shaderDetailStrength != null) d.shaderDetailStrength = c.shaderDetailStrength;
                    if (c.shaderEdgeSoftness != null) d.shaderEdgeSoftness = c.shaderEdgeSoftness;

                    d.wrap = dec.wrap;
                    d.behindAlpha = dec.behindAlpha;
                    d.frontAlpha  = dec.frontAlpha;
                    d.order = dec.order;

                    d.renderBehind = dec.renderBehind;
                    boolean forced =
                        (dec.forceBehindBody != null && dec.forceBehindBody.booleanValue()) ||
                            (c.forceBehindBody   != null && c.forceBehindBody.booleanValue());

                    d.forceBehindBody = forced;

                    d.offX = dec.offsetX;
                    d.offY = dec.offsetY;

                    d.radius = c.radiusPx;
                    d.width  = c.widthPx;
                    if ("quasar_jet".equalsIgnoreCase(c.type)) {
                        d.isJet = true;
                        d.jetLen = Math.max(1f, c.lengthPx);
                        d.jetHalfLen = d.jetLen * 0.5f;
                        d.jetTiltRad = (float)Math.toRadians(c.jetTiltDeg);
                        d.jetSpeed = c.speedPxPerSec;

                        d.radius = 0f;
                        d.wrap = false;
                        d.lensStrength = 0f;
                        String att = (c.jetAttach == null) ? "center" : c.jetAttach.trim().toLowerCase();
                        d.jetAttachMode = att.equals("start") ? 1 : (att.equals("end") ? 2 : 0);
                    }

                    d.orbitDegPerSec = c.orbitDegPerSec;
                    d.orbitPhaseRad  = (float)Math.toRadians(c.orbitPhaseDeg);

                    d.tiltRad = (float)Math.toRadians(c.tiltDeg);
                    d.tiltDirRad = (float)Math.toRadians(c.tiltDirDeg);
                    d.tiltCos = (float)Math.cos(d.tiltRad);
                    d.allowLineTilt = (c.allowLineTilt != null && c.allowLineTilt.booleanValue());
                    d.spriteTiltDeg = c.spriteTiltDeg;
                    d.wrapSplitRad = (float)Math.toRadians(c.wrapSplitDeg);

                    d.lensFarSide = c.lensFarSide;
                    d.lensStrength = c.lensStrength;

                    d.lensK = c.lensK;
                    d.lensBendMul = c.lensBendMul;
                    d.lensPullInMul = c.lensPullInMul;

                    d.lensArcBoost = c.lensArcBoost;
                    d.lensArcPower = c.lensArcPower;
                    d.lensArcCount = c.lensArcCount;
                    d.lensRadialBrighten = c.lensRadialBrighten;

                    d.crispSprite = Boolean.TRUE.equals(c.crispSprite);

                    if (!d.shaderEnabled) {
                        Texture[] raw = loadVariants(c.spritesDir, c.maxFrames);
                        PackedVariants packed = packToMiniAtlas(raw, false,
                            Texture.TextureFilter.Nearest,
                            Texture.TextureFilter.Nearest);

                        for (Texture t : raw) if (t != null) t.dispose();

                        d.atlasTex = packed.atlas;
                        d.variants = packed.regions;
                    }
                    if (d.shaderEnabled && !d.isJet && d.discParticlesEnabled) {

                        long decoSeed =
                            worldSeed ^
                                mix64(c.seedSalt) ^
                                mix64(hashBody(b.id)) ^
                                0x4F1BBCDCBFA54071L;

                        d.discParticles = buildDiscParticles(d, decoSeed);
                    }

                    long decoSeed =
                        worldSeed ^
                            mix64(c.seedSalt) ^
                            mix64(hashBody(b.id)) ^
                            0x9E3779B97F4A7C15L;

                    com.badlogic.gdx.math.RandomXS128 rng = new com.badlogic.gdx.math.RandomXS128(decoSeed);

                    int count = d.shaderEnabled ? 0 : effectiveCount(c, 500);
                    d.asteroids = new AsteroidRt[count];

                    if (!d.shaderEnabled) {
                        for (int i = 0; i < count; i++) {
                            AsteroidRt a = new AsteroidRt();

                            if ("quasar_jet".equalsIgnoreCase(c.type)) {
                                float halfLen = c.lengthPx * 0.5f;
                                float halfW   = c.widthPx  * 0.5f;

                                float y = (rng.nextFloat() * 2f - 1f) * halfLen;

                                float x = (float) rng.nextGaussian() * (halfW * 0.35f);
                                x = Math.max(-halfW, Math.min(halfW, x));

                                a.ox = x;
                                a.oy = y;

                                a.variant = rng.nextInt(d.variants.length);
                                float t = rng.nextFloat();
                                a.scale = c.scaleMin + t * (c.scaleMax - c.scaleMin);
                                a.spinDegPerSec = 0f;
                                a.spinPhaseDeg = 0f;

                                d.asteroids[i] = a;
                                continue;
                            }

                            float ang = rng.nextFloat() * (float)(Math.PI * 2.0);

                            float inner = c.radiusPx - c.widthPx * 0.5f;
                            float outer = c.radiusPx + c.widthPx * 0.5f;

                            boolean uniformArea = Boolean.TRUE.equals(c.uniformArea);

                            float r = sampleBandRadius(inner, outer, rng, uniformArea);

                            a.ox = (float)Math.cos(ang) * r;
                            a.oy = (float)Math.sin(ang) * r;

                            a.variant = rng.nextInt(d.variants.length);
                            float t = rng.nextFloat();
                            a.scale = c.scaleMin + t * (c.scaleMax - c.scaleMin);

                            float sMin = c.spinDegPerSecMin;
                            float sMax = c.spinDegPerSecMax;
                            a.spinDegPerSec = sMin + rng.nextFloat() * (sMax - sMin);
                            a.spinPhaseDeg = rng.nextFloat() * 360f;

                            d.asteroids[i] = a;
                        }

                        if (!d.isJet) {
                            bakeWarp(d);
                        } else {
                            for (AsteroidRt a : d.asteroids) {
                                a.wx = a.ox;
                                a.wy = a.oy;
                            }
                        }
                    }
                    list.add(d);

                }

                if (!list.isEmpty()) {
                    list.sort((a, b2) -> {
                        int r = Float.compare(a.radius, b2.radius);
                        return (r != 0) ? r : Integer.compare(a.order, b2.order);
                    });
                    b.decorations = list.toArray(new DecorationRt[0]);
                }
            }

            rt.bodies.add(b);
            rt.byId.put(b.id, b);

            if (b.isAsteroidBelt) rt.beltBodies.add(b);
            else rt.normalBodies.add(b);
        }

        return rt;
    }

    // ---------------- helpers copied from your scene ----------------

    private static void bakeWarp(DecorationRt d) {
        if (d == null || d.asteroids == null) return;

        for (AsteroidRt a : d.asteroids) {
            float x0 = a.ox;
            float y0 = a.oy;

            float x = x0;
            float y = y0;

            float r = (float)Math.sqrt(x*x + y*y);
            float ang = (float)Math.atan2(y, x);

            if (d.lensStrength != 0f) {
                float s = d.lensStrength;

                float k = Math.max(0.0001f, d.radius * d.lensK);
                float t = 1f / (1f + (r / k));

                float pull = t * d.lensPullInMul * s;
                r *= (1f - pull);

                float ca = (float)Math.cos(ang);
                float sa = (float)Math.sin(ang);
                x = ca * r;
                y = sa * r;

                float bend = t * (d.radius * d.lensBendMul) * s;

                x += -sa * bend;
                y +=  ca * bend;

                if (d.lensFarSide) {
                    float bias = t * bend * 0.08f;
                    x += ca * bias;
                    y += sa * bias;
                }
            }

            a.wx = x;
            a.wy = y;
        }
    }
    private static int clampInt(long v) {
        if (v < 0) return 0;
        if (v > Integer.MAX_VALUE) return Integer.MAX_VALUE;
        return (int) v;
    }

    /** Area of an annulus (ring) based on radius + width (both in px). */
    private static double annulusAreaPx2(float radiusPx, float widthPx) {
        double r = Math.max(0.0, (double) radiusPx);
        double halfW = Math.max(0.0, (double) widthPx) * 0.5;

        double ri = Math.max(0.0, r - halfW);
        double ro = Math.max(0.0, r + halfW);

        return Math.PI * (ro * ro - ri * ri);
    }

    /**
     * Returns how many sprites to spawn.
     * Priority:
     *   1) legacy "count" if present
     *   2) densityPerMpx2 * ringArea (in Mpx^2)
     *   3) fallback default
     * Then applies an optional cap.
     */
    private static int effectiveCount(SolarMapDef.ClusterDef c, int fallbackDefault) {
        if (c == null) return fallbackDefault;

        int count;
        if (c.count != null) {
            count = Math.max(0, c.count.intValue());
        } else if (c.densityPerMpx2 != null) {
            double areaPx2 = annulusAreaPx2(c.radiusPx, c.widthPx);
            double areaMpx2 = areaPx2 / 1_000_000.0;
            double dens = Math.max(0.0, (double) c.densityPerMpx2.floatValue());
            count = clampInt((long) Math.floor(areaMpx2 * dens));
        } else {
            count = fallbackDefault;
        }

        // safety cap (highly recommended)
        int cap = (c.maxCount != null) ? Math.max(0, c.maxCount.intValue()) : Integer.MAX_VALUE;
        if (count > cap) count = cap;

        return count;
    }


    private static final Pattern FRAME_INDEX = Pattern.compile("(\\d+)\\.png$", Pattern.CASE_INSENSITIVE);

    private static Texture[] loadNumberedPngsAnyPrefix(String dir, int maxFrames, boolean allowZero) {
        if (dir == null || dir.isBlank()) throw new IllegalArgumentException("dir missing");
        FileHandle folder = Gdx.files.internal(dir);
        if (!folder.exists() || !folder.isDirectory()) {
            throw new IllegalArgumentException("Missing folder: " + dir);
        }

        final class Entry {
            final int index;
            final FileHandle file;
            Entry(int index, FileHandle file) { this.index = index; this.file = file; }
        }

        ArrayList<Entry> list = new ArrayList<>();
        for (FileHandle f : folder.list()) {
            if (f.isDirectory()) continue;
            String name = f.name();
            if (!name.toLowerCase().endsWith(".png")) continue;

            Matcher m = FRAME_INDEX.matcher(name);
            if (!m.find()) continue;

            int idx;
            try { idx = Integer.parseInt(m.group(1)); }
            catch (Exception e) { continue; }

            if (!allowZero && idx == 0) continue;
            if (idx < 0) continue;
            list.add(new Entry(idx, f));
        }

        if (list.isEmpty()) throw new IllegalStateException("No numbered .png frames found in " + dir);

        list.sort(Comparator.comparingInt(e -> e.index));
        if (maxFrames > 0 && list.size() > maxFrames) list.subList(maxFrames, list.size()).clear();

        ArrayList<Texture> out = new ArrayList<>(list.size());
        for (Entry e : list) {
            // IMPORTANT: generateMipMaps = true
            Texture t = new Texture(e.file, true);

            // Minification: use mipmaps. Magnification: pick what you like.
            // If you want belts to stay crisp-ish but stable:
            t.setFilter(Texture.TextureFilter.MipMapNearestNearest, Texture.TextureFilter.Nearest);

            // If you prefer smoother belts (often looks nicer when zoomed out):
            // t.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);

            t.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
            out.add(t);
        }

        return out.toArray(new Texture[0]);
    }
    static final class PackedVariants {
        Texture atlas;
        com.badlogic.gdx.graphics.g2d.TextureRegion[] regions;
    }

    static PackedVariants packToMiniAtlas(Texture[] variants,
                                          boolean generateMipMaps,
                                          Texture.TextureFilter min,
                                          Texture.TextureFilter mag) {
        int n = variants.length;
        int cellW = variants[0].getWidth();
        int cellH = variants[0].getHeight();

        final int pad = 2;
        int stepW = cellW + pad * 2;
        int stepH = cellH + pad * 2;

        int cols = (int)Math.ceil(Math.sqrt(n));
        int rows = (int)Math.ceil((double)n / cols);

        com.badlogic.gdx.graphics.Pixmap atlasPm =
            new com.badlogic.gdx.graphics.Pixmap(cols * stepW, rows * stepH,
                com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);

        for (int i = 0; i < n; i++) {
            Texture t = variants[i];
            t.getTextureData().prepare();
            com.badlogic.gdx.graphics.Pixmap pm = t.getTextureData().consumePixmap();

            int baseX = (i % cols) * stepW + pad;
            int baseY = (i / cols) * stepH + pad;

            atlasPm.drawPixmap(pm, baseX, baseY);

            // edge extrude (keep as you had)
            atlasPm.drawPixmap(pm, 0, 0, 1, 0, baseX - 1, baseY, 1, cellH);
            atlasPm.drawPixmap(pm, cellW - 1, 0, 1, 0, baseX + cellW, baseY, 1, cellH);
            atlasPm.drawPixmap(pm, 0, 0, 0, 1, baseX, baseY - 1, cellW, 1);
            atlasPm.drawPixmap(pm, 0, cellH - 1, 0, 1, baseX, baseY + cellH, cellW, 1);
            atlasPm.drawPixmap(pm, 0, 0, 1, 1, baseX - 1, baseY - 1, 1, 1);
            atlasPm.drawPixmap(pm, cellW - 1, 0, 1, 1, baseX + cellW, baseY - 1, 1, 1);
            atlasPm.drawPixmap(pm, 0, cellH - 1, 1, 1, baseX - 1, baseY + cellH, 1, 1);
            atlasPm.drawPixmap(pm, cellW - 1, cellH - 1, 1, 1, baseX + cellW, baseY + cellH, 1, 1);

            pm.dispose();
        }

        Texture atlasTex = new Texture(atlasPm, generateMipMaps);
        atlasPm.dispose();

        atlasTex.setFilter(min, mag);
        atlasTex.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);

        TextureRegion[] regs = new TextureRegion[n];
        for (int i = 0; i < n; i++) {
            int baseX = (i % cols) * stepW + pad;
            int baseY = (i / cols) * stepH + pad;
            regs[i] = new TextureRegion(atlasTex, baseX, baseY, cellW, cellH);
        }

        PackedVariants out = new PackedVariants();
        out.atlas = atlasTex;
        out.regions = regs;
        return out;
    }




    private static Texture[] loadFrames(String dir) {
        return loadNumberedPngsAnyPrefix(dir, 0, true); // unlimited
    }

    private static Texture[] loadVariants(String dir, int maxFrames) {
        // variants: same rule
        return loadNumberedPngsAnyPrefix(dir, maxFrames, true);
    }


    private static String safe(String s) { return (s == null) ? "" : s.trim().toLowerCase(); }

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
    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }

}
