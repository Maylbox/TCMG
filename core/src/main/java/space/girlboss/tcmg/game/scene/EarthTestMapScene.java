package space.girlboss.tcmg.game.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.econ.EconHooks;
import space.girlboss.tcmg.core.econ.GalaxyEconRuntime;
import space.girlboss.tcmg.core.econ.PlanetEconRuntime;
import space.girlboss.tcmg.core.scene.LocationScene;
import space.girlboss.tcmg.core.scene.Scene;
import space.girlboss.tcmg.core.world.LocationWorld;
import space.girlboss.tcmg.registries.ResourceId;

/**
 * Top-level navigation scene representing a solar system.
 * Responsible for selecting planets and generating location scenes.
 */
public final class EarthTestMapScene implements Scene {

    private boolean generated;

    @Override
    public void tick(GameContext ctx) {
        if (!generated && Gdx.input.isButtonJustPressed(Input.Buttons.LEFT)) {
            generated = true;

            long seed = 12345L;
            int size = 256;

            LocationScene location =
                LocationSceneFactory.create(ctx, seed, "earth_surface");

            ctx.scenes().add(ctx, location);
            ctx.scenes().setActive(ctx, location);
        }
    }

    private static void spawnBorderGrid(GameContext ctx, LocationScene scene, ResourceId placeableId, int stepTiles) {
        LocationWorld world = scene.locationWorld();
        PlaceableDef def = ctx.registries().view(PlaceableDef.class).get(placeableId);

        // econ key for this debug location
        ResourceId planetId = ResourceId.of("base", "earth_surface");

        int w = world.tiles.width;
        int h = world.tiles.height;

        for (int x = 0; x < w; x += stepTiles) {
            tryPlace(ctx, planetId, world, placeableId, def, x, 0);
            tryPlace(ctx, planetId, world, placeableId, def, x, h - 4);
        }
        for (int y = 0; y < h; y += stepTiles) {
            tryPlace(ctx, planetId, world, placeableId, def, 0, y);
            tryPlace(ctx, planetId, world, placeableId, def, w - 4, y);
        }
    }


    private static void tryPlace(GameContext ctx, ResourceId planetId, LocationWorld world,
                                 ResourceId pid, PlaceableDef def, int ax, int ay) {
        if (world.placeables.canPlace(ax, ay, def)) {
            int rid = world.placeables.place(pid, def, ax, ay);

            GalaxyEconRuntime galaxy = ctx.state(GalaxyEconRuntime.class, GalaxyEconRuntime::new);
            PlanetEconRuntime econ = galaxy.planet(planetId);

            EconHooks.onPlaceablePlaced(ctx, econ, pid, rid);
        }
    }


    @Override
    public void render(GameContext ctx, float alpha) {
        // Later: draw solar system map and handle clicks
    }

    @Override
    public void onEnter(GameContext ctx) {
        System.out.println("[MapScene] entered EarthTestMapScene");

        ctx.rebuildInput();

        System.out.println("[MapScene] switching UI -> base:surface_menu");

        ctx.ui().clear();
        ctx.ui().openScreen(ResourceId.of("base", "surface_menu"));
    }


}
