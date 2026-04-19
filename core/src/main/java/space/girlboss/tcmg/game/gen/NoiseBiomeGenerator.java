package space.girlboss.tcmg.game.gen;

import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.api.world.gen.GenerationContext;
import space.girlboss.tcmg.api.world.gen.LocationGenerator;
import space.girlboss.tcmg.core.world.LocationWorld;
import space.girlboss.tcmg.core.world.TileGrid;
import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.registries.Registry;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.List;
import java.util.Random;

/**
 * Domain-warped fBm -> biome -> weighted palettes (tiles + optional placeables).
 *
 * Design notes:
 * - generate(...) remains tiles-only (LocationGenerator contract)
 * - populatePlaceables(...) is a second pass called from LocationSceneFactory
 *   (so GenerationContext can stay minimal and deterministic)
 * - Separate RNG streams:
 *    tileRng: used ONLY for tile picking + obstacle chance
 *    objRng: used ONLY for object placement
 */
public final class NoiseBiomeGenerator implements LocationGenerator {

    // --- Defaults (close to your original) ---
    private static final double DEFAULT_SCALE = 0.02;
    private static final int DEFAULT_OCTAVES = 4;
    private static final double DEFAULT_PERSISTENCE = 0.5;

    // fBm
    private static final double LACUNARITY = 2.0;

    // Domain warp
    private static final double DEFAULT_WARP_STRENGTH = 18.0;

    // Obstacle chance (tile obstacles)
    private static final double DEFAULT_OBSTACLE_CHANCE = 0.03;

    // RNG salts
    private static final long TILE_RNG_SALT = 0xD1B54A32D192ED03L;
    private static final long OBJ_RNG_SALT  = 0xA5A5A5A5A5A5A5A5L;

    // Noise seed salt
    private static final long WARP_SEED_SALT = 0x9E3779B97F4A7C15L;

    @Override
    public TileGrid generate(GenerationContext ctx, long seed, int width, int height, LocationDef def) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("bad size");

        TileGrid map = new TileGrid(width, height);

        // --- Noise config ---
        final double scale = (def.generator != null) ? def.generator.scale : DEFAULT_SCALE;
        final int octaves  = (def.generator != null) ? def.generator.octaves : DEFAULT_OCTAVES;
        final double gain  = (def.generator != null) ? def.generator.persistence : DEFAULT_PERSISTENCE;

        final double warpStrength = DEFAULT_WARP_STRENGTH;
        final double warpScale = scale * 0.75;

        final long baseSeed = seed;
        final long warpSeed = seed ^ WARP_SEED_SALT;

        // RNG for tiles only
        final Random tileRng = new Random(seed ^ TILE_RNG_SALT);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {

                // --- Domain warp ---
                double nx = x * warpScale;
                double ny = y * warpScale;

                double wx = OpenSimplex2.noise2_ImproveXY(warpSeed, nx, ny);
                double wy = OpenSimplex2.noise2_ImproveXY(warpSeed + 1337, nx + 19.7, ny - 11.3);

                double dx = x * scale + wx * warpStrength * scale;
                double dy = y * scale + wy * warpStrength * scale;

                // --- fBm elevation -> [0..1] ---
                double e = fbm(baseSeed, dx, dy, octaves, LACUNARITY, gain);
                double v01 = (e * 0.5) + 0.5;

                // --- Biome selection ---
                int biomeIndex = pickBiome(def, v01);
                map.setBiome(x, y, biomeIndex);

                LocationDef.BiomeDef biome = safeBiome(def, biomeIndex);

                // --- Ground tile ---
                int groundTile = pickGroundTile(ctx, biome.groundPalette, tileRng);
                map.setGround(x, y, groundTile);

                if (tileRng.nextDouble() < DEFAULT_OBSTACLE_CHANCE) {
                    int obstacleTile = pickObstacleTileOrNone(ctx, biome.obstaclePalette, tileRng);
                    if (obstacleTile >= 0) {
                        map.setObstacle(x, y, obstacleTile);
                    }
                }
            }
        }

        return map;
    }

    /**
     * Second pass: place footprinted objects based on biome palettes.
     * Called from LocationSceneFactory after LocationWorld creation.
     *
     * Requires LocationDef.BiomeDef to include:
     *   - List<WeightedPlaceable> objectPalette
     *   - double objectChance
     */
    public void populatePlaceables(LocationWorld world,
                                   Registry<PlaceableDef> placeables,
                                   long seed,
                                   LocationDef def) {
        if (world == null) throw new IllegalArgumentException("world null");
        if (placeables == null) throw new IllegalArgumentException("placeables null");
        if (def == null) throw new IllegalArgumentException("def null");
        if (def.biomes == null || def.biomes.isEmpty()) return;

        final Random objRng = new Random(seed ^ OBJ_RNG_SALT);
        final int w = world.tiles.width;
        final int h = world.tiles.height;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {


                int biomeIndex = world.tiles.biome(x, y);
                LocationDef.BiomeDef biome = safeBiome(def, biomeIndex);

                if (biome.objectPalette == null || biome.objectPalette.isEmpty()) continue;

                double chance = biome.objectChance;
                if (chance <= 0.0) continue;
                if (objRng.nextDouble() >= chance) continue;

                LocationDef.WeightedPlaceable wp =
                    pickWeighted(biome.objectPalette, p -> Math.max(1, p.weight), objRng);

                if (wp == null || wp.placeable == null || wp.placeable.isBlank()) continue;

                ResourceId pid = ResourceId.parse(wp.placeable);

                // SimpleRegistry.get throws; guard with contains
                if (!placeables.contains(pid)) continue;

                PlaceableDef pdef = placeables.get(pid);

                if (world.placeables.canPlace(x, y, pdef)) {
                    world.placeables.place(pid, pdef, x, y);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static LocationDef.BiomeDef safeBiome(LocationDef def, int biomeIndex) {
        if (def.biomes == null || def.biomes.isEmpty()) {
            // Minimal safe dummy
            LocationDef.BiomeDef b = new LocationDef.BiomeDef();
            b.id = "default";
            b.threshold = 1.0;
            return b;
        }
        if (biomeIndex < 0) biomeIndex = 0;
        if (biomeIndex >= def.biomes.size()) biomeIndex = def.biomes.size() - 1;
        return def.biomes.get(biomeIndex);
    }

    /**
     * Picks a runtime tile index from a weighted palette. If palette is missing/empty, falls back.
     * Fallback is random tile index from the TileRegistry (legacy migration behavior).
     */
    // Ground is REQUIRED. If missing, fail loudly (or swap to a debug tile if you prefer).
    private static int pickGroundTile(GenerationContext ctx,
                                      List<LocationDef.WeightedTile> palette,
                                      Random rng) {
        if (palette == null || palette.isEmpty()) {
            throw new IllegalStateException("[GEN] Missing groundPalette in LocationDef JSON");
        }
        return pickWeightedTileIndex(ctx, palette, rng);
    }

    // Obstacles are OPTIONAL. If missing, place nothing.
    private static int pickObstacleTileOrNone(GenerationContext ctx,
                                              List<LocationDef.WeightedTile> palette,
                                              Random rng) {
        if (palette == null || palette.isEmpty()) return -1;
        return pickWeightedTileIndex(ctx, palette, rng);
    }
    private static ResourceId parseTileRef(String s) {
        if (s == null) throw new IllegalArgumentException("tile ref null");

        // If someone passed an internal path like "textures/base/tile/grass.png"
        if (s.startsWith("textures/")) {
            // textures/<ns>/tile/<path>.png
            //            ^    ^-- remainder after "tile/"
            String rest = s.substring("textures/".length()); // "base/tile/grass.png"
            int slash = rest.indexOf('/');
            if (slash <= 0) throw new IllegalArgumentException("Bad texture path: " + s);

            String ns = rest.substring(0, slash);           // "base"
            String afterNs = rest.substring(slash + 1);     // "tile/grass.png"

            String prefix = "tile/";
            if (afterNs.startsWith(prefix)) afterNs = afterNs.substring(prefix.length());
            if (afterNs.endsWith(".png")) afterNs = afterNs.substring(0, afterNs.length() - 4);

            return ResourceId.of(ns, afterNs);              // "base:grass"
        }

        // Normal case: "base:grass"
        return ResourceId.parse(s);
    }


    private static int pickWeightedTileIndex(GenerationContext ctx,
                                             List<LocationDef.WeightedTile> palette,
                                             Random rng) {
        int total = 0;
        for (LocationDef.WeightedTile wt : palette) {
            int w = (wt == null) ? 0 : wt.weight;
            total += Math.max(1, w);
        }

        int r = rng.nextInt(Math.max(1, total));
        for (LocationDef.WeightedTile wt : palette) {
            int w = (wt == null) ? 0 : wt.weight;
            r -= Math.max(1, w);
            if (r < 0) {
                String idStr = (wt == null) ? null : wt.tile;
                if (idStr == null || idStr.isBlank()) break;
                return ctx.tiles().indexOf(parseTileRef(idStr));
            }
        }

        // Last valid entry
        for (int i = palette.size() - 1; i >= 0; i--) {
            LocationDef.WeightedTile wt = palette.get(i);
            if (wt != null && wt.tile != null && !wt.tile.isBlank()) {
                return ctx.tiles().indexOf(ResourceId.parse(wt.tile));
            }
        }

        // Absolute worst-case fallback
        int n = ctx.tiles().size();
        if (n <= 0) return 0;
        return rng.nextInt(n);
    }

    private static <T> T pickWeighted(List<T> items,
                                      java.util.function.ToIntFunction<T> weightFn,
                                      Random rng) {
        if (items == null || items.isEmpty()) return null;

        int total = 0;
        for (T it : items) total += Math.max(0, weightFn.applyAsInt(it));
        if (total <= 0) return null;

        int roll = rng.nextInt(total);
        int acc = 0;
        for (T it : items) {
            acc += Math.max(0, weightFn.applyAsInt(it));
            if (roll < acc) return it;
        }
        return items.get(items.size() - 1);
    }

    private static double fbm(long seed, double x, double y, int octaves, double lacunarity, double gain) {
        double sum = 0.0;
        double amp = 1.0;
        double freq = 1.0;

        double norm = 0.0;

        for (int i = 0; i < octaves; i++) {
            double n = OpenSimplex2.noise2_ImproveXY(seed + i * 1013L, x * freq, y * freq); // ~[-1..1]
            sum += n * amp;
            norm += amp;

            amp *= gain;
            freq *= lacunarity;
        }

        return (norm == 0.0) ? 0.0 : (sum / norm);
    }

    private static int pickBiome(LocationDef def, double v01) {
        if (def.biomes == null || def.biomes.isEmpty()) return 0;

        for (int i = 0; i < def.biomes.size(); i++) {
            if (v01 <= def.biomes.get(i).threshold) return i;
        }
        return def.biomes.size() - 1;
    }
}
