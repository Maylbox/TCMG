package space.girlboss.tcmg.core;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import space.girlboss.tcmg.api.content.BiomeDef;
import space.girlboss.tcmg.api.content.PlaceableDef;
import space.girlboss.tcmg.api.content.TilesetDef;
import space.girlboss.tcmg.api.content.TileDef;
import space.girlboss.tcmg.api.input.InputLayer;
import space.girlboss.tcmg.api.render.RenderPass;
import space.girlboss.tcmg.api.scene.SceneFactory;
import space.girlboss.tcmg.api.world.gen.GenerationContext;
import space.girlboss.tcmg.api.world.gen.LocationGenerator;
import space.girlboss.tcmg.core.scene.Scene;
import space.girlboss.tcmg.core.scene.SceneManager;
import space.girlboss.tcmg.core.sim.SimulationClock;
import space.girlboss.tcmg.registries.RegistrySet;
import space.girlboss.tcmg.registries.ResourceId;
import space.girlboss.tcmg.registries.SimpleRegistry;
import space.girlboss.tcmg.registries.TileRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class GameContext implements GenerationContext {

    private final SimulationClock clock = new SimulationClock();
    private final SceneManager scenes = new SceneManager();
    private final RegistrySet registries = new RegistrySet();

    private InputMultiplexer inputMux;

    private final java.util.Map<Class<?>, Object> state = new java.util.HashMap<>();

    // --- Global UI system (Option A) ---
    private final space.girlboss.tcmg.core.ui.runtime.UiSystem ui =
        new space.girlboss.tcmg.core.ui.runtime.UiSystem();

    public SimulationClock clock() { return clock; }
    public SceneManager scenes() { return scenes; }
    public RegistrySet registries() { return registries; }

    public space.girlboss.tcmg.core.ui.runtime.UiSystem ui() { return ui; }

    public void rebuildInput() {
        InputMultiplexer mux = new InputMultiplexer();

        // 0) UI FIRST (global overlay always gets first dibs)
        InputProcessor uiP = ui.inputProcessor(this);
        if (uiP != null) mux.addProcessor(uiP);

        // 1) Input layers (mods / systems)
        var reg = registries.view(InputLayer.class);
        List<InputLayer> layers = new ArrayList<>();
        for (ResourceId id : reg.ids()) layers.add(reg.get(id));
        layers.sort(Comparator.comparingInt(InputLayer::order).reversed());

        for (InputLayer layer : layers) {
            InputProcessor p = layer.create(this);
            if (p != null) mux.addProcessor(p);
        }

        // 2) Active scene input LAST (world gets input only if UI/layers didn't consume)
        Scene active = scenes.getActive();
        if (active != null) {
            InputProcessor sp = activeInputProcessor(active);
            if (sp != null) mux.addProcessor(sp);
        }

        inputMux = mux;
        Gdx.input.setInputProcessor(inputMux);

        System.out.println("[Input] Loaded " + layers.size() + " input layer(s).");
    }

    private InputProcessor activeInputProcessor(Scene active) {
        if (active instanceof space.girlboss.tcmg.core.scene.LocationScene ls) {
            return ls.inputProcessor();
        }
        if (active instanceof space.girlboss.tcmg.game.scene.SolarSystemMapScene sm) {
            return sm.inputProcessor();
        }
        return null;
    }

    public GameContext() {
        // --- Create registries (infrastructure) ---
        registries.add(LocationGenerator.class, new SimpleRegistry<>("generators"));
        registries.add(TilesetDef.class, new SimpleRegistry<>("tilesets"));
        registries.add(BiomeDef.class, new SimpleRegistry<>("biomes"));
        registries.add(SceneFactory.class, new SimpleRegistry<>("scenes"));
        registries.add(RenderPass.class, new SimpleRegistry<>("render_passes"));
        registries.add(TileDef.class, new TileRegistry("tiles"));
        registries.add(PlaceableDef.class, new SimpleRegistry<>("placeables"));
        registries.add(space.girlboss.tcmg.api.input.InputLayer.class, new SimpleRegistry<>("input_layers"));
// --- Econ registries ---
        registries.add(space.girlboss.tcmg.api.econ.ResourceDef.class, new SimpleRegistry<>("econ_resources"));
        registries.add(space.girlboss.tcmg.api.econ.FactoryDef.class, new SimpleRegistry<>("econ_factories"));
        registries.add(space.girlboss.tcmg.api.econ.RouteDef.class, new SimpleRegistry<>("econ_route_types"));

        registries.add(space.girlboss.tcmg.api.econ.FactoryLogicProvider.class, new SimpleRegistry<>("econ_factory_logic"));
        registries.add(space.girlboss.tcmg.api.econ.RouteLogicProvider.class, new SimpleRegistry<>("econ_route_logic"));

        // --- Load & register mods via ServiceLoader ---
        ModLoader.registerAll(registries);

        // --- Init UI after mods have registered (so mods can register UI actions/screens too) ---
        ui.init(this);

        // Build initial input stack (UI + layers + active scene)
        rebuildInput();

        // --- Boot the initial scene from registry ---
        SceneFactory boot = registries.view(SceneFactory.class).get(ResourceId.parse("base:solar_map"));
        Scene scene = boot.create(this);
        scenes.add(this, scene);
        scenes.setActive(this, scene);
        scenes.flushNow();

        ui.loadScreen(ResourceId.parse("base:map_menu"));
        ui.openScreen(ResourceId.parse("base:map_menu"));

        // Rebuild input once more now that we have an active scene
        rebuildInput();
    }

    @Override
    public TileRegistry tiles() {
        return (TileRegistry) registries.mutable(TileDef.class);
    }


    @SuppressWarnings("unchecked")
    public <T> T state(Class<T> type, java.util.function.Supplier<T> factory) {
        return (T) state.computeIfAbsent(type, k -> factory.get());
    }
    private final space.girlboss.tcmg.core.render.WorldSpriteCache worldSprites =
        new space.girlboss.tcmg.core.render.WorldSpriteCache();

    public space.girlboss.tcmg.core.render.WorldSpriteCache worldSprites() { return worldSprites; }
}
