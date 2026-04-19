package space.girlboss.tcmg.lwjgl3;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import space.girlboss.tcmg.api.content.ProceduralTileDemo;

public final class ProceduralTileDemoDesktop {

    // pick what you want to generate
    private enum Mode { GRASS, WATER, CRATER }
    private static final Mode MODE = Mode.WATER;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration cfg = new Lwjgl3ApplicationConfiguration();
        cfg.setTitle("TileGen");
        cfg.setWindowedMode(64, 64);
        cfg.setResizable(false);
        cfg.setDecorated(false);
        cfg.useVsync(false);

        new Lwjgl3Application(new ApplicationAdapter() {
            @Override public void create() {
                long planetSeed = 0x1234ABCD5678EF01L;

                Pixmap tile;
                String outName;

                switch (MODE) {
                    case GRASS -> {
                        long salt = ProceduralTileDemo.fnv1a64("moon/surface/regolith/smooth");

                        var gp = new ProceduralTileDemo.GrassParams();

                        gp.roughness = 0.05f;   // very smooth curve
                        gp.contrast  = 1.05f;   // almost flat
                        gp.grain     = 0.90f;   // only fine noise remains
                        gp.speckle   = 0.00f;   // absolutely no sparkles
                        gp.lightDirX = -0.55f;
                        gp.lightDirY =  0.83f;

                        tile = ProceduralTileDemo.generateGrass16(planetSeed, salt, gp);

                        ProceduralTileDemo.applyTintOverGrayscale(
                            tile,
                            ProceduralTileDemo.Tint.fromHex("#7A7A7A", 0.48f)
                        );

                        outName = "regolith.png";
                    }

                    case WATER -> {
                        long salt = ProceduralTileDemo.fnv1a64("111222212");
                        var wp = new ProceduralTileDemo.WaterParams();

                        wp.sandFreq     = 0.60f;
                        wp.sandStrength = 0.25f;

                        wp.sandWarp = 0.65f;
                        wp.sandWarpFreq = 0.75f;

                        wp.duneRotateDeg = 90f;
                        wp.duneDirFreq = 90f;
                        wp.duneBendStrength = 1.0f;
                        wp.duneBendFreq = 1.52f;

                        wp.sandShadowTint    = ProceduralTileDemo.Tint.fromHex("#DDD2C2", 1.0f);
                        wp.sandHighlightTint = ProceduralTileDemo.Tint.fromHex("#FFF8EE", 1.0f);

                        wp.sandLightDirX = -0.35f;
                        wp.sandLightDirY =  0.94f;

                        wp.sandSlopeLightStrength = 0.75f;
                        wp.sandShadeMin = 0.82f;
                        wp.sandShadeMax = 1.18f;

                        wp.sandAoStrength = 0.45f;
                        wp.sandAoMax = 0.52f;

                        wp.sandTBase = 0.50f;
                        wp.sandHeightToT = 0.85f;
                        wp.sandSlopeToT  = 0.85f;
                        wp.sandAoToT     = 0.70f;
                        wp.duneWidthBase = 1.18f;
                        wp.duneWidthFromStrength = 0.42f;
                        wp.duneWidthMin = 5.40f;
                        wp.duneWidthMax = 10.75f;

                        wp.duneFeather = 0.02f;
                        wp.duneBodyMul = 2f;
                        wp.duneBodyFeather = 2.18f;

                        wp.bottom = 1.00f;
                        wp.roughness = 0.28f;
                        wp.contrast  = 1.02f;

                        wp.waveStrength = 0.90f;
                        wp.waveFreq     = 1.05f;
                        wp.warp         = 0.30f;
                        wp.warpFreq     = 1.25f;

                        wp.crest   = 0.75f;
                        wp.sparkle = 0.25f;

                        wp.waterShadeInfluence = 0.0f;

                        tile = ProceduralTileDemo.generateWater16(planetSeed, salt, wp);

                        ProceduralTileDemo.applyTranslucentWaterOverBottom(
                            tile,
                            wp,
                            ProceduralTileDemo.Tint.fromHex("#F4EBDD", 1.00f), // sand
                            ProceduralTileDemo.Tint.fromHex("#2aa9d9", 1.00f), // water
                            ProceduralTileDemo.Tint.fromHex("#bdf2ff", 0f), // highlights
                            0f,
                            0f
                        );
                        outName = "sand.png";
                    }






                    case CRATER -> {
                        long salt = ProceduralTileDemo.fnv1a64("moon/surface/crater/lunar");

                        var cp = new ProceduralTileDemo.CraterParams();
                        cp.centeredSingleCrater = true;
                        cp.centerX = 16.0f;
                        cp.centerY = 8.0f;
                        cp.radiusPx = 7f;

                        cp.rimWidthPx   = 1.6f;
                        cp.bowlStrength = 0.45f;
                        cp.rimStrength  = 1.00f;
                        cp.ejecta       = 5.18f;

                        cp.baseNoise = 0.08f;
                        cp.contrast  = 1.25f;

                        cp.lightDirX = -0.65f;
                        cp.lightDirY =  0.75f;

                        tile = ProceduralTileDemo.generateLunarCrater16(planetSeed, salt, cp);
                        ProceduralTileDemo.applyTintOverGrayscale(tile,
                            ProceduralTileDemo.Tint.fromHex("#7A7A7A", 0.48f)
                        );
                        outName = "crater.png";
                    }

                    default -> throw new IllegalStateException("Unhandled mode");
                }

                PixmapIO.writePNG(Gdx.files.local(outName), tile, -1, false);
                tile.dispose();
                Gdx.app.exit();
            }
        }, cfg);
    }

    private ProceduralTileDemoDesktop() {}
}
