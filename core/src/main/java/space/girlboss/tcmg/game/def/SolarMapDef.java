package space.girlboss.tcmg.game.def;

import space.girlboss.tcmg.registries.ResourceId;

import java.util.List;

public final class SolarMapDef {
    public String id;
    public String solarSystem;
    public String parent;
    public int index;
    public String uiIcon;

    public int size = 2048;

    public LocationDef.GeneratorDef generator;

    public BackgroundDef background;
    public List<BodyDef> bodies;

    public static final class BackgroundDef {
        public List<LocationDef.WeightedTile> groundPalette;
    }

    public static final class BodyDef {
        public String id;

        public String framesDir;
        public float fps = 8f;
        public int[] pivotOffsetPx;
        public float scale = 1f;

        public float spriteTiltDeg = 0f;

        public String uiIcon;
        public int[] uiIconSize;
        public float uiIconScale;
        public float iconTiltDeg = Float.NaN;

        public AnchorDef anchor;
        public OrbitDef orbit;
        public OnClickDef onClick;

        public List<DecorationDef> decorations;
        public ClusterDef cluster;
        public float[] beltDustColor;
        public Float beltDustAlphaMul;
    }

    public static final class StartDef {
        public String selectedBody; // e.g. "earth"
        public Boolean follow;      // default true
        public Float zoom;          // e.g. 2.0
    }

    public StartDef start; // nullable


    public static final class DecorationDef {
        public ClusterDef cluster;

        public boolean clickable = false;
        public boolean renderBehind = true;

        public int offsetX = 0;
        public int offsetY = 0;
        public Boolean forceBehindBody;
        public boolean wrap = true;
        public float behindAlpha = 0.85f;
        public float frontAlpha  = 1.0f;
        public int order = 0;
    }


    public static final class ClusterDef {
        public String type;

        public Integer count;
        public Integer maxCount;
        public Float densityPerMpx2;

        public float radiusPx;
        public float widthPx;
        public float lengthPx;

        public String spritesDir;
        public int maxFrames = 8;

        public float scaleMin = 1f;
        public float scaleMax = 1f;

        public float spinDegPerSecMin = 0f;
        public float spinDegPerSecMax = 0f;

        public float orbitDegPerSec = 0f;
        public float orbitPhaseDeg = 0f;

        public float tiltDeg = 0f;
        public float tiltDirDeg = 0f;

        public float spriteTiltDeg = 0f;
        public float wrapSplitDeg = 0f;

        public boolean wrap = false;
        public String layer;
        public int order = 0;

        public Boolean uniformArea;
        public Long seedSalt;

        public Boolean crispSprite;
        public Boolean allowLineTilt;
        public Boolean forceBehindBody;

        public String jetAttach;
        public float speedPxPerSec = 0f;
        public float jetTiltDeg = 0f;

        public boolean lensFarSide = false;
        public float lensStrength = 0f;
        public float lensK = 0f;
        public float lensBendMul = 0f;
        public float lensPullInMul = 0f;
        public float lensArcBoost = 0f;
        public float lensArcPower = 0f;
        public float lensArcCount = 0f;
        public float lensRadialBrighten = 0f;

        public float[] beltDustColor;
        public Float beltDustAlphaMul;

        public String renderMode; // "sprites" or "shader"

        public float[] shaderCoreColor;
        public float[] shaderHotColor;
        public float[] shaderWarmColor;
        public float[] shaderDustColor;
        public float[] shaderEdgeColor;

        public Float shaderGlow;
        public Float shaderSharpness;
        public Float shaderNoiseScaleA;
        public Float shaderNoiseScaleB;
        public Float shaderFlowSpeed;
        public Float shaderBandStrength;
        public Float shaderDetailStrength;
        public Float shaderEdgeSoftness;

        public Integer particleCount;
        public Float particleScaleMin;
        public Float particleScaleMax;
        public Float particleAlphaMin;
        public Float particleAlphaMax;
        public Float particleTangentialStretch;
        public Float particleClumpiness;
        public Integer particleLaneCount;
        public Float particleJitterPx;
        public Float particleBrightFraction;
    }




    public static final class AnchorDef {
        public String type; // "map_center"
        public int[] offsetPx; // [x,y]
    }

    public static final class OrbitDef {
        public String parent; // body id
        public float radiusPx;
        public float periodSeconds;
        public float phaseDeg;
    }

    public static final class OnClickDef {
        public String openLocation; // "earth_surface"

        public long seedSalt = 0;
    }
}
