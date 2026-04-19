package space.girlboss.tcmg.core.ui.action;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.JsonValue;
import space.girlboss.tcmg.core.build.BuildState;
import space.girlboss.tcmg.core.build.SolarMapUiState;
import space.girlboss.tcmg.registries.ResourceId;

public final class BaseUiActions {

    private BaseUiActions() {}

    public static void registerAll(UiActionRegistry reg) {

        // ---------------------------------------------------------------------
        // Scene navigation
        // ---------------------------------------------------------------------

        // base:open_scene { scene: "ns:path" }
        // Replaces the active scene (no stacking).
        reg.register(ResourceId.of("base", "open_scene"), (ctx, args) -> {
            if (args == null) throw new IllegalArgumentException("base:open_scene requires args");
            String sceneId = args.getString("scene", null);
            if (sceneId == null || sceneId.isBlank()) {
                throw new IllegalArgumentException("base:open_scene requires args.scene");
            }

            ResourceId sid = ResourceId.parse(sceneId);

            return () -> {
                var sceneFactories = ctx.game.registries().view(space.girlboss.tcmg.api.scene.SceneFactory.class);
                var factory = sceneFactories.get(sid);
                if (factory == null) throw new IllegalStateException("No SceneFactory registered for: " + sid);

                var newScene = factory.create(ctx.game);
                ctx.game.scenes().replaceActive(ctx.game, newScene);
                ctx.game.scenes().flushNow();
                ctx.game.rebuildInput();
            };
        });

        // base:push_scene { scene: "ns:path" }
        // Adds a scene and makes it active (stacking). Only use when you intend to stack scenes.
        reg.register(ResourceId.of("base", "push_scene"), (ctx, args) -> {
            if (args == null) throw new IllegalArgumentException("base:push_scene requires args");
            String sceneId = args.getString("scene", null);
            if (sceneId == null || sceneId.isBlank()) {
                throw new IllegalArgumentException("base:push_scene requires args.scene");
            }

            ResourceId sid = ResourceId.parse(sceneId);

            return () -> {
                var sceneFactories = ctx.game.registries().view(space.girlboss.tcmg.api.scene.SceneFactory.class);
                var factory = sceneFactories.get(sid);
                if (factory == null) throw new IllegalStateException("No SceneFactory registered for: " + sid);

                var newScene = factory.create(ctx.game);
                ctx.game.scenes().add(ctx.game, newScene);
                ctx.game.scenes().setActive(ctx.game, newScene);
                ctx.game.scenes().flushNow();
                ctx.game.rebuildInput();
            };
        });

        // ---------------------------------------------------------------------
        // UI navigation
        // ---------------------------------------------------------------------

        // base:open_screen { screen: "ns:path" }
        reg.register(ResourceId.of("base", "open_screen"), (ctx, args) -> {
            if (args == null) throw new IllegalArgumentException("base:open_screen requires args");
            String screen = args.getString("screen", null);
            if (screen == null || screen.isBlank()) {
                throw new IllegalArgumentException("base:open_screen requires args.screen");
            }
            ResourceId sid = ResourceId.parse(screen);
            return () -> ctx.navigator.openScreen(sid);
        });

        // base:close_screen { screen: "ns:path" }
        reg.register(ResourceId.of("base", "close_screen"), (ctx, args) -> {
            if (args == null) throw new IllegalArgumentException("base:close_screen requires args");
            String screen = args.getString("screen", null);
            if (screen == null || screen.isBlank()) {
                throw new IllegalArgumentException("base:close_screen requires args.screen");
            }
            ResourceId sid = ResourceId.parse(screen);
            return () -> ctx.navigator.closeScreen(sid);
        });

        // base:close {}
        reg.register(ResourceId.of("base", "close"), (ctx, args) -> ctx.navigator::closeTop);

        // ---------------------------------------------------------------------
        // Build flow
        // ---------------------------------------------------------------------

        // base:build_confirm_cancel {}
        reg.register(ResourceId.of("base", "build_confirm_cancel"), (ctx, args) -> () -> {
            BuildState bs = ctx.game.state(BuildState.class, BuildState::new);
            bs.requestCancel = true;
        });

        // base:build_confirm_accept {}
        reg.register(ResourceId.of("base", "build_confirm_accept"), (ctx, args) -> () -> {
            BuildState bs = ctx.game.state(BuildState.class, BuildState::new);
            bs.requestCommit = true;
        });

        // base:set_build_item { placeable: "ns:path" }
        reg.register(ResourceId.of("base", "set_build_item"), (ctx, args) -> {
            if (args == null) throw new IllegalArgumentException("base:set_build_item requires args");
            String pid = args.getString("placeable", null);
            if (pid == null || pid.isBlank()) {
                throw new IllegalArgumentException("base:set_build_item requires args.placeable");
            }
            ResourceId placeableId = ResourceId.parse(pid);

            return () -> {
                BuildState bs = ctx.game.state(BuildState.class, BuildState::new);
                bs.selectedPlaceable = placeableId;
                System.out.println("[Build] selected placeable = " + placeableId);
            };
        });

        // ---------------------------------------------------------------------
        // Solar map UI integration
        // ---------------------------------------------------------------------

        // base:cycle_map_planet { dir?: int }   (dir = +1 or -1)
        reg.register(ResourceId.of("base", "cycle_map_planet"), (ctx, args) -> new UiAction() {
            @Override
            public void run() {
                SolarMapUiState st = ctx.game.state(SolarMapUiState.class, SolarMapUiState::new);
                st.requestCycle(+1);
            }

            @Override
            public void runWithInt(String key, int value) {
                if (!"dir".equals(key)) { run(); return; }
                SolarMapUiState st = ctx.game.state(SolarMapUiState.class, SolarMapUiState::new);
                st.requestCycle(value);
            }
        });

        // ---------------------------------------------------------------------
        // Control flow helpers
        // ---------------------------------------------------------------------

        // base:sequence { actions: [ {type:"...", args:{...}}, ... ] }
        reg.register(ResourceId.of("base", "sequence"), (ctx, args) -> {
            if (args == null) throw new IllegalArgumentException("base:sequence requires args");
            JsonValue arr = args.get("actions");
            if (arr == null || !arr.isArray()) {
                throw new IllegalArgumentException("base:sequence requires args.actions (array)");
            }

            final var list = new java.util.ArrayList<space.girlboss.tcmg.core.ui.action.UiAction>();
            for (JsonValue it = arr.child; it != null; it = it.next) {
                String type = it.getString("type", null);
                if (type == null || type.isBlank()) {
                    throw new IllegalArgumentException("base:sequence action missing type");
                }
                JsonValue a = it.get("args"); // may be null
                list.add(reg.create(ResourceId.parse(type), ctx, a));
            }

            return () -> {
                for (var act : list) act.run();
            };
        });

        // ---------------------------------------------------------------------
        // App
        // ---------------------------------------------------------------------

        // base:exit_game {}
        reg.register(ResourceId.of("base", "exit_game"), (ctx, args) -> () -> Gdx.app.exit());
    }
}
