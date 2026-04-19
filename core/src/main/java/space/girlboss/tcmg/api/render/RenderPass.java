package space.girlboss.tcmg.api.render;

import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.scene.Scene;

public interface RenderPass {
    /**
     * Lower runs first.
     */
    default int order() { return 0; }

    /**
     * Called every frame for the active scene.
     */
    void render(GameContext ctx, Scene active, SpriteBatch batch, float alpha);
}
