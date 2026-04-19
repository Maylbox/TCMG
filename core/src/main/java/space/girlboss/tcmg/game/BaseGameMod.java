package space.girlboss.tcmg.game;

import space.girlboss.tcmg.api.content.*;
import space.girlboss.tcmg.api.mod.Mod;
import space.girlboss.tcmg.api.render.RenderPass;
import space.girlboss.tcmg.api.scene.SceneFactory;
import space.girlboss.tcmg.api.world.gen.LocationGenerator;
import space.girlboss.tcmg.game.gen.NoiseBiomeGenerator;
import space.girlboss.tcmg.game.scene.EarthTestMapScene;
import space.girlboss.tcmg.game.scene.SceneCacheState;
import space.girlboss.tcmg.game.scene.SolarSystemMapScene;
import space.girlboss.tcmg.registries.RegistrySet;
import space.girlboss.tcmg.registries.ResourceId;
import space.girlboss.tcmg.api.econ.*;
import space.girlboss.tcmg.game.econ.BasicCycleFactoryLogic;
import space.girlboss.tcmg.game.econ.FixedBatchRouteLogic;

public final class BaseGameMod implements Mod {

    @Override public String id() { return "base"; }

    @Override
    public void register(RegistrySet registries) {

        // --- Generators ---
        registries.mutable(LocationGenerator.class)
            .register(ResourceId.of("base", "noise_biome_v1"), new NoiseBiomeGenerator());
        registries.mutable(LocationGenerator.class)
            .register(ResourceId.of("base", "space_bg_v1"), new space.girlboss.tcmg.game.gen.SpaceBackgroundGenerator());


        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "andesite"), new TileDef("textures/base/tile/andesite.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "bedrock"), new TileDef("textures/base/tile/bedrock.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "grass"), new TileDef("textures/base/tile/grass.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "dirt"), new TileDef("textures/base/tile/dirt.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "amethyst_block"), new TileDef("textures/base/tile/amethyst_block.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "lunar_regolith"), new TileDef("textures/base/tile/lunar_regolith.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "lunar_crater_1"), new TileDef("textures/base/tile/lunar_crater_1.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "lunar_crater_2"), new TileDef("textures/base/tile/lunar_crater_2.png"));

        registries.mutable(TileDef.class)
            .register(ResourceId.of("base", "space_black"), new TileDef("textures/base/tile/space_black.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base","space_star_a"), new TileDef("textures/base/tile/space_star_a.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base","space_star_b"), new TileDef("textures/base/tile/space_star_b.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base","space_star_c"), new TileDef("textures/base/tile/space_star_c.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base","space_star_d"), new TileDef("textures/base/tile/space_star_d.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base","space_nebula_a"), new TileDef("textures/base/tile/space_nebula_a.png"));
        registries.mutable(TileDef.class)
            .register(ResourceId.of("base","space_nebula_b"), new TileDef("textures/base/tile/space_nebula_b.png"));

// --- Econ: logic providers ---
        registries.mutable(FactoryLogicProvider.class)
            .register(ResourceId.of("base","logic/factory/basic_cycle"),
                ctx -> new BasicCycleFactoryLogic());

        registries.mutable(RouteLogicProvider.class)
            .register(ResourceId.of("base","logic/route/fixed_batch"),
                ctx -> new FixedBatchRouteLogic());

        registries.mutable(FactoryDef.class)
            .register(ResourceId.of("base","solar_panel"),
                new FactoryDef(
                    ResourceId.of("base","logic/factory/basic_cycle"),
                    200, // 1 second @ 20tps
                    java.util.List.of(), // no inputs
                    java.util.List.of(new ResStack(ResourceId.of("base","electricity"), 1))
                )
            );

        registries.mutable(FactoryDef.class)
            .register(ResourceId.of("base","big_solar_panel"),
                new FactoryDef(
                    ResourceId.of("base","logic/factory/basic_cycle"),
                    200, // 1 second @ 20tps (zelfde output cadence; pas aan als je wilt)
                    java.util.List.of(), // no inputs
                    java.util.List.of(new ResStack(ResourceId.of("base","electricity"), 2)) // bv. 2x output
                )
            );

// --- Econ: resources ---
        registries.mutable(ResourceDef.class)
            .register(ResourceId.of("base","electricity"), new ResourceDef("Electricity", 0)); // battery cap example
        registries.mutable(ResourceDef.class)
            .register(ResourceId.of("base","unobtainium"), new ResourceDef("Unobtainium", 0));
        registries.mutable(ResourceDef.class)
            .register(ResourceId.of("base","helium"), new ResourceDef("Helium", 0));
        registries.mutable(ResourceDef.class)
            .register(ResourceId.of("base","widget"), new ResourceDef("Widget", 0));

// --- Econ: factories (cycle-based) ---
        registries.mutable(FactoryDef.class)
            .register(ResourceId.of("base","assembler_widget"),
                new FactoryDef(
                    ResourceId.of("base","logic/factory/basic_cycle"),
                    600, // 30s @ 20 tps
                    java.util.List.of(
                        new ResStack(ResourceId.of("base","unobtainium"), 10),
                        new ResStack(ResourceId.of("base","helium"), 5)
                    ),
                    java.util.List.of(
                        new ResStack(ResourceId.of("base","widget"), 1)
                    )
                )
            );

// --- Econ: routes (fixed schedule, fixed batch) ---
// Planet ids can be whatever you already use (location ids etc). Using simple examples:
        registries.mutable(RouteDef.class)
            .register(ResourceId.of("base","route_type/fixed_batch"),
                new RouteDef(ResourceId.of("base","logic/route/fixed_batch")));

        var solarPanelPlaceable = new PlaceableDef(
            FootprintDef.rectangle(2, 1),
            SpriteDef.single(ResourceId.of("base","solar_panel")), // fallback, or unused if hideNonOwner=true
            true
        );

        solarPanelPlaceable.connect = ConnectDef.horizontalRun(
            "solar_panel",
            SpriteDef.singleSized(ResourceId.of("base","solar_panel_left"), 16, 32, 0, 0),
            SpriteDef.singleSized(ResourceId.of("base","solar_panel_mid"),  16, 32, 0, 0),
            SpriteDef.singleSized(ResourceId.of("base","solar_panel_right"),16, 32, 0, 0)
        );

        solarPanelPlaceable.econ = PlaceableEconDef.factoryAndCapacity(
            ResourceId.of("base","solar_panel"),
            java.util.List.of(new ResStack(ResourceId.of("base","electricity"), 10)) // internal battery
        );

        var bigSolarPanelPlaceable = new PlaceableDef(
            FootprintDef.rectangle(3, 1),
            SpriteDef.single(ResourceId.of("base","big_solar_panel")),
            true
        );
        bigSolarPanelPlaceable.connect = ConnectDef.horizontalRun(
            "big_solar_panel",
            SpriteDef.singleSized(ResourceId.of("base","big_solar_panel_left"), 16, 32, 0, 0),
            SpriteDef.singleSized(ResourceId.of("base","big_solar_panel_mid"),  16, 32, 0, 0),
            SpriteDef.singleSized(ResourceId.of("base","big_solar_panel_right"),16, 32, 0, 0)
        );

        bigSolarPanelPlaceable.econ = PlaceableEconDef.factoryAndCapacity(
            ResourceId.of("base","big_solar_panel"),
            java.util.List.of(new ResStack(ResourceId.of("base","electricity"), 20))
        );

        registries.mutable(PlaceableDef.class)
            .register(ResourceId.of("base","solar_panel"), solarPanelPlaceable);

        registries.mutable(PlaceableDef.class)
            .register(ResourceId.of("base","big_solar_panel"), bigSolarPanelPlaceable);

        registries.mutable(PlaceableDef.class)
            .register(ResourceId.of("base","tree2"),
                new PlaceableDef(
                    FootprintDef.rectangle(4, 2),
                    SpriteDef.single(ResourceId.of("base","tree2"), 0, 0),
                    true
                )
            );
        registries.mutable(PlaceableDef.class)
            .register(ResourceId.of("base","tree3"),
                new PlaceableDef(
                    FootprintDef.rectangle(3, 1),
                    SpriteDef.single(ResourceId.of("base","tree3"), 0, 0),
                    true
                )
            );
        registries.mutable(PlaceableDef.class)
            .register(ResourceId.of("base","fruit_tree"),
                new PlaceableDef(
                    FootprintDef.rectangle(3, 1),
                    SpriteDef.single(ResourceId.of("base","fruit_tree"), 0, 0),
                    true
                )
            );
        registries.mutable(PlaceableDef.class)
            .register(ResourceId.of("base","petals"),
                new PlaceableDef(
                    FootprintDef.rectangle(1, 1),
                    SpriteDef.single(ResourceId.of("base","petals"), 0, 0),
                    false
                )
            );

        // --- Scenes ---
        registries.mutable(SceneFactory.class)
            .register(ResourceId.of("base", "solar_map"), ctx -> {
                var cache = ctx.state(SceneCacheState.class, SceneCacheState::new);
                if (cache.solarMap == null) cache.solarMap = new SolarSystemMapScene();
                return cache.solarMap;
            });

        registries.mutable(SceneFactory.class)
            .register(ResourceId.of("base", "earth_test_map"), ctx -> new EarthTestMapScene());

        // --- Render passes (optional for now) ---
        registries.mutable(RenderPass.class)
            .register(ResourceId.of("base", "debug_pass"), new RenderPass() {
                @Override public int order() { return 1000; }
                @Override public void render(space.girlboss.tcmg.core.GameContext ctx,
                                             space.girlboss.tcmg.core.scene.Scene active,
                                             com.badlogic.gdx.graphics.g2d.SpriteBatch batch,
                                             float alpha) {
                    // empty for now; you can draw FPS/text here later
                }
            });
    }
}
