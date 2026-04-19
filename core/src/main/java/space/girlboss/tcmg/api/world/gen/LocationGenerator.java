package space.girlboss.tcmg.api.world.gen;

import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.core.world.TileGrid;

public interface LocationGenerator {
    TileGrid generate(
        GenerationContext ctx,
        long seed,
        int width,
        int height,
        LocationDef def
    );
}

