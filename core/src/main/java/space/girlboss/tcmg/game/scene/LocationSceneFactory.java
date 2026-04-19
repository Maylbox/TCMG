package space.girlboss.tcmg.game.scene;

import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.api.world.gen.LocationGenerator;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.scene.LocationScene;
import space.girlboss.tcmg.core.world.LocationWorld;
import space.girlboss.tcmg.core.world.TileGrid;
import space.girlboss.tcmg.game.def.LocationDef;
import space.girlboss.tcmg.game.def.LocationDefLoader;
import space.girlboss.tcmg.game.gen.NoiseBiomeGenerator;
import space.girlboss.tcmg.registries.ResourceId;

public final class LocationSceneFactory {

    public static LocationScene create(GameContext ctx, long seed, String locationId) {
        if (ctx == null) throw new IllegalArgumentException("ctx null");
        if (locationId == null || locationId.isBlank()) {
            throw new IllegalArgumentException("locationId blank");
        }

        LocationDef def = LocationDefLoader.load(locationId);
        if (def == null) {
            throw new IllegalStateException("LocationDefLoader returned null for " + locationId);
        }

        if (def.width <= 0 || def.height <= 0) {
            throw new IllegalArgumentException(
                "LocationDef missing width/height for " + locationId
            );
        }

        if (def.generator == null || def.generator.type == null || def.generator.type.isBlank()) {
            throw new IllegalArgumentException("LocationDef.generator.type missing for " + locationId);
        }

        ResourceId genId = ResourceId.parse(def.generator.type);
        LocationGenerator gen = ctx.registries()
            .view(LocationGenerator.class)
            .get(genId);

        TileGrid tiles = gen.generate(ctx, seed, def.width, def.height, def);
        LocationWorld world = new LocationWorld(tiles);

        if (gen instanceof NoiseBiomeGenerator nb) {
            nb.populatePlaceables(
                world,
                ctx.registries().view(PlaceableDef.class),
                seed,
                def
            );
        }

        return new LocationScene(seed, world, def);
    }

    private LocationSceneFactory() {}
}
