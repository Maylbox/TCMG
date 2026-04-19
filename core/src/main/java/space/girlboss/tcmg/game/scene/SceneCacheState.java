package space.girlboss.tcmg.game.scene;

import space.girlboss.tcmg.core.scene.Scene;

import java.util.HashMap;
import java.util.Map;

public final class SceneCacheState {

    // your existing cached solar map (keep this)
    public Scene solarMap;

    // NEW: generic per-location cache
    public final Map<String, Scene> byKey = new HashMap<>();
}
