package space.girlboss.tcmg.api.scene;

import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.scene.Scene;

@FunctionalInterface
public interface SceneFactory {
    Scene create(GameContext ctx);
}
