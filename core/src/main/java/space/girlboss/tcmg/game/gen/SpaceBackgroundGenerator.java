package space.girlboss.tcmg.game.gen;

import space.girlboss.tcmg.api.world.gen.GenerationContext;
import space.girlboss.tcmg.api.world.gen.LocationGenerator;
import space.girlboss.tcmg.core.world.TileGrid;
import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.game.def.SolarMapDef;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.List;

public final class SpaceBackgroundGenerator implements LocationGenerator {

    // deterministic hash mix (same family as your void renderer)
    private static long mix(long z) {
        z ^= (z >>> 33);
        z *= 0xff51afd7ed558ccdL;
        z ^= (z >>> 33);
        z *= 0xc4ceb9fe1a85ec53L;
        z ^= (z >>> 33);
        return z;
    }

    /**
     * Not used for SolarMap directly (SolarScene calls generateSpaceTiles).
     * But we keep this class in the generator registry so it “fits your system”.
     */
    @Override
    public TileGrid generate(GenerationContext ctx, long seed, int width, int height, LocationDef def) {
        // If someone accidentally uses it as a Location generator, just make black.
        TileGrid map = new TileGrid(width, height);

        int black = ctx.tiles().indexOf(ResourceId.parse("base:space_black"));

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                map.setGround(x, y, black);
                map.setBiome(x, y, 0);
                map.setObstacle(x, y, -1);
            }
        }

        return map;
    }


    public TileGrid generateSpaceTiles(GenerationContext ctx, long seed, SolarMapDef def) {
        int size = Math.max(1, def.size);
        TileGrid map = new TileGrid(size, size);

        List<LocationDef.WeightedTile> palette =
            (def.background == null) ? null : def.background.groundPalette;

        if (palette == null || palette.isEmpty()) {
            throw new IllegalStateException("[SolarMap] Missing background.groundPalette");
        }

        int total = 0;
        for (var wt : palette) total += Math.max(1, wt.weight);
        if (total <= 0) total = 1;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {

                long h = mix(seed ^ 0x51ED270B3A9C1E55L ^ (x * 341873128712L) ^ (y * 132897987541L));
                int pick = (int)(Math.floorMod(h, total));

                int chosenIdx = -1;
                for (var wt : palette) {
                    pick -= Math.max(1, wt.weight);
                    if (pick < 0) {
                        chosenIdx = ctx.tiles().indexOf(ResourceId.parse(wt.tile));
                        break;
                    }
                }
                if (chosenIdx < 0) {
                    chosenIdx = ctx.tiles().indexOf(ResourceId.parse(palette.get(palette.size()-1).tile));
                }

                map.setGround(x, y, chosenIdx);
                map.setBiome(x, y, 0);
                map.setObstacle(x, y, -1);
            }
        }

        return map;
    }
}
