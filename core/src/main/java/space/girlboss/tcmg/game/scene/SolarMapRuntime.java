package space.girlboss.tcmg.game.scene;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;

import java.util.*;

public final class SolarMapRuntime {

    public final List<BodyRt> bodies = new ArrayList<>();
    public final List<BodyRt> normalBodies = new ArrayList<>();
    public final List<BodyRt> beltBodies = new ArrayList<>();
    public final Map<String, BodyRt> byId = new HashMap<>();

    public void clear() {
        bodies.clear();
        normalBodies.clear();
        beltBodies.clear();
        byId.clear();
    }

    public void disposeAllTextures() {
        for (BodyRt b : bodies) {
            if (b.frames != null) {
                for (Texture t : b.frames) if (t != null) t.dispose();
                b.frames = null;
            }

            // dispose belt atlas (ONLY ONE texture now)
            if (b.asteroidAtlasTex != null) {
                b.asteroidAtlasTex.dispose();
                b.asteroidAtlasTex = null;
            }
            b.asteroidVariants = null;

            if (b.decorations != null) {
                for (DecorationRt d : b.decorations) {
                    if (d == null) continue;

                    if (d.atlasTex != null) {
                        d.atlasTex.dispose();
                        d.atlasTex = null;
                    }
                    d.variants = null;
                    d.asteroids = null;
                    d.discParticles = null;
                }
                b.decorations = null;
            }

            b.asteroids = null;
        }
    }


    // ---------------- runtime structs ----------------

    public static final class AsteroidRt {
        public float ox, oy;   // base (belt-local) offsets
        public float wx, wy;   // warped offsets (decorations)
        public float scale;
        public int variant;
        public float baseTheta; // angle (radians)
        public float baseU;     // 0..1 radial sample

        public float spinDegPerSec;
        public float spinPhaseDeg;
    }
    public static final class DiscParticleRt {
        public float baseTheta;       // radians
        public float radius;          // local ring radius
        public float scale;           // base scale
        public float alpha;           // base alpha
        public float orbitDegPerSec;  // local speed
        public float phaseDeg;        // local spin offset for shimmer
        public float tangentialStretch;
        public boolean bright;
        public int variant;           // 0=dot, 1=streak, 2=glow
    }
    public static final class DecorationRt {
        public boolean renderBehind;
        public float offX, offY;

        public boolean shaderEnabled;

        public float shaderCoreR = 1f, shaderCoreG = 1f, shaderCoreB = 1f, shaderCoreA = 1f;
        public float shaderHotR = 1f, shaderHotG = 0.8f, shaderHotB = 0.4f, shaderHotA = 1f;
        public float shaderWarmR = 0.8f, shaderWarmG = 0.3f, shaderWarmB = 0.1f, shaderWarmA = 1f;
        public float shaderDustR = 0.2f, shaderDustG = 0.1f, shaderDustB = 0.05f, shaderDustA = 1f;
        public float shaderEdgeR = 1f, shaderEdgeG = 1f, shaderEdgeB = 0.9f, shaderEdgeA = 1f;

        public float shaderGlow = 1f;
        public float shaderSharpness = 2f;
        public float shaderNoiseScaleA = 0.003f;
        public float shaderNoiseScaleB = 0.012f;
        public float shaderFlowSpeed = 0.25f;
        public float shaderBandStrength = 0.5f;
        public float shaderDetailStrength = 0.35f;
        public float shaderEdgeSoftness = 0.1f;

        public boolean discParticlesEnabled = false;

        public int discParticleCount = 0;
        public float discParticleScaleMin = 0.02f;
        public float discParticleScaleMax = 0.08f;
        public float discParticleAlphaMin = 0.10f;
        public float discParticleAlphaMax = 0.50f;
        public float discParticleTangentialStretch = 1.8f;
        public float discParticleClumpiness = 0.5f;
        public int discParticleLaneCount = 8;
        public float discParticleJitterPx = 10f;
        public float discParticleBrightFraction = 0.10f;

        public DiscParticleRt[] discParticles = null;

        public boolean lensFarSide;
        public float lensStrength;
        public boolean isJet = false;
        public float jetHalfLen = 0f;
        public float jetLen = 0f;
        public float jetTiltRad = 0f;
        public float jetSpeed = 0f;
        public int jetAttachMode = 0; // 0=center, 1=start, 2=end
        public float lensK;
        public float lensBendMul;
        public float lensPullInMul;

        public float lensArcBoost;
        public float lensArcPower;
        public float lensArcCount;
        public float lensRadialBrighten;

        public boolean wrap;
        public float behindAlpha;
        public float frontAlpha;
        public int order;
        public boolean forceBehindBody = false;
        // --- packed variants ---
        public Texture atlasTex;                 // <- keep atlas texture
        public TextureRegion[] variants;         // <- regions inside atlas

        public AsteroidRt[] asteroids;
        public float radius;
        public float width;
        public boolean crispSprite = false;
        public boolean allowLineTilt = false;

        public float orbitDegPerSec;
        public float orbitPhaseRad;

        public float tiltRad;
        public float tiltDirRad;
        public float tiltCos;

        public float spriteTiltDeg = 0f;
        public float wrapSplitRad = 0f;
    }

    public static final class BodyRt {
        public String id;

        public Texture[] frames;
        public float fps;
        public String uiIconId;

        public float scale = 1f;
        public float pivotOffX = 0f;
        public float pivotOffY = 0f;
        public float spriteTiltDeg = 0f;
        public float beltWrapSplitRad = 0f;

        public float uiIconW = 0f;
        public float uiIconH = 0f;
        public float uiIconScale = 1f;
        public float uiIconTiltDeg = Float.NaN;

        public float x, y;
        public float hitRadius;

        public int frameW, frameH;

        // anchor
        public String anchorType = "";
        public int anchorOffX = 0, anchorOffY = 0;

        // orbit
        public String orbitParent = "";
        public float orbitRadiusPx = 0f;
        public float orbitPeriod = 1f;
        public float orbitPhaseRad = 0f;

        // click
        public String openLocation = null;
        public long seedSalt = 0;

        // --- cluster (asteroid belt) ---
        public boolean isAsteroidBelt = false;
        public float beltDustR = 0f;
        public float beltDustG = 0f;
        public float beltDustB = 0f;

        public float beltDustAlphaMul = 1f;

        // --- packed variants ---
        public Texture asteroidAtlasTex = null;      // <- keep atlas texture
        public TextureRegion[] asteroidVariants = null; // <- regions inside atlas

        public AsteroidRt[] asteroids = null;
        public DecorationRt[] decorations = null;

        public float beltRadius = 0f;
        public float beltWidth  = 0f;
        public float beltOrbitDegPerSec = 0f;
        public float beltOrbitPhaseRad = 0f;
        public boolean beltWrap = false;

        public float beltTiltDirRad = 0f;
        public float beltTiltCos = 1f;

        public float clusterSpriteTiltDeg = 0f;

        // follow “ring point”
        public boolean followRingPoint = false;
        public float followRingLocalAngRad = 0f;
        public float followRingRadius = 0f;

        // ordering
        public String clusterLayer = "between";
        public int clusterOrder = 0;
    }
}
